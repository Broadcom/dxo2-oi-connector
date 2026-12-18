#!/usr/bin/env bash
#
# ConnAccel offline smoke test.
#
# Builds the deployment bundle, runs ConnectorAccelerator in a throwaway
# directory against the safe base config (a bare HTTP listener with no real
# customer/tenant destination), and POSTs the sample alarm JSON fixtures in
# demo/ to its /dump endpoint. Requires no network, no CA SOI host and no
# customer credentials: connaccel-config-base.xml's only <Destination> is
# commented out, and /dump only logs the payload it receives, it never posts
# anywhere (see ConnAccelHttpHandler.dumpJson).
#
# This is the fast loop for reproducing a startup or HTTP-listener bug. It
# exercises real startup (USMBaseConnector.initialize -> BaseMdrProcessor's
# HttpServer) and the JSON parsing path client requests actually hit.
#
# There is no unit test suite (only six standalone main()s, no JUnit
# dependency, so `mvn test` runs zero tests). This smoke test is the real
# functional check.
#
# Usage:
#   tools/smoke-test.sh                  # default: resources/connaccel-config-base.xml
#   tools/smoke-test.sh <config.xml>     # a different config
#   SKIP_BUILD=1 tools/smoke-test.sh     # reuse the existing target/ bundle
#
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONFIG="${1:-resources/connaccel-config-base.xml}"
PORT=7777
STARTUP_TIMEOUT=30

cd "$REPO_ROOT"

# --- build --------------------------------------------------------------
if [ "${SKIP_BUILD:-0}" != "1" ]; then
  echo "==> Building (mvn clean package)"
  mvn -B -q clean package
fi

BUNDLE="$(find target -maxdepth 1 -type d -name 'ConnAccel-*' | head -1)"
if [ -z "$BUNDLE" ]; then
  echo "ERROR: no deployment bundle in target/. Run without SKIP_BUILD=1." >&2
  exit 1
fi
JAR="$(find "$BUNDLE" -maxdepth 1 -name 'ConnAccel-*.jar' | head -1)"

# target/lib-standalone (compile+provided scope) rather than the bundle's own
# lib/ (runtime scope only): running via main() outside a real CA SOI host
# needs the "provided" CA SOI framework jars (core-api/core-impl etc.) that a
# live host would normally supply. See pom.xml's copy-dependencies-for-smoke-test.
STANDALONE_LIB="$REPO_ROOT/target/lib-standalone"
if [ ! -d "$STANDALONE_LIB" ]; then
  echo "ERROR: $STANDALONE_LIB not found. Run without SKIP_BUILD=1." >&2
  exit 1
fi

# --- dry-run guard --------------------------------------------------------
# Never let this harness point at a config with a live Destination. Strip XML
# comments first (a <Destination> block may be legitimately commented out, as
# in connaccel-config-base.xml) so this only fires on an ACTIVE element.
if ! [ -f "$CONFIG" ]; then
  echo "ERROR: config not found: $CONFIG" >&2; exit 1
fi
if perl -0777 -pe 's/<!--.*?-->//gs' "$CONFIG" | grep -qE '<Destination\b'; then
  echo "ERROR: $CONFIG has an active <Destination> element. This harness is dry-run only." >&2
  echo "       Use resources/connaccel-config-base.xml, or comment out the Destination." >&2
  exit 1
fi

# --- isolated run dir ------------------------------------------------------
RUN_DIR="$(mktemp -d)"
trap 'rm -rf "$RUN_DIR"' EXIT
cp -R "$BUNDLE"/. "$RUN_DIR"/
mkdir -p "$RUN_DIR/logs"
# Copy explicitly to a fixed name, since resolving the config again from
# inside RUN_DIR after `cd` would break for anything but the exact path the
# bundle happens to already contain at that same relative location.
cp "$CONFIG" "$RUN_DIR/smoke-test-config.xml"

echo "==> Running $(basename "$JAR") against $CONFIG"
cd "$RUN_DIR"
CONFIG="smoke-test-config.xml"
set +e
java -cp "$(basename "$JAR"):$STANDALONE_LIB/*" \
  com.ca.field.connector.ConnectorAccelerator "$CONFIG" \
  > stdout.log 2>&1 &
APP_PID=$!

# --- wait for the HTTP listener, not a fixed sleep --------------------------
UP=0
for _ in $(seq 1 "$STARTUP_TIMEOUT"); do
  if ! kill -0 "$APP_PID" 2>/dev/null; then
    break # exited early
  fi
  if curl -s -o /dev/null -m 2 "http://localhost:$PORT/health"; then
    UP=1
    break
  fi
  sleep 1
done

if [ "$UP" != "1" ]; then
  kill "$APP_PID" 2>/dev/null; wait "$APP_PID" 2>/dev/null
  set -e
  echo "FAIL: HTTP listener on :$PORT never came up within ${STARTUP_TIMEOUT}s." >&2
  echo "--- stdout.log ---" >&2
  cat stdout.log >&2
  exit 1
fi

# --- drive the pipeline: POST each sample alarm to /dump --------------------
# /dump only logs what it receives (dumplog -> ./logs/dumplog.log per
# ConnAccel_log4j.xml); it never posts to OI or any customer endpoint.
for fixture in demo/aws_cloudwatch_alarm.json demo/aws_generic_alarm.json demo/uc4_alarm.json; do
  echo "==> POST $fixture -> /dump"
  curl -s -o /dev/null -w '    HTTP %{http_code}\n' -m 5 \
    -X POST -H 'Content-Type: application/json' \
    --data-binary "@$fixture" "http://localhost:$PORT/dump"
done

sleep 1 # let the async HttpServer worker threads finish writing the log

kill "$APP_PID" 2>/dev/null
wait "$APP_PID" 2>/dev/null
set -e

# --- report ------------------------------------------------------------
echo
echo "=== result ==="
# Matches the app's own PatternLayout (a line starting with a yyyy-MM-dd
# timestamp) containing ERROR, not log4j's own "log4j: ..." bootstrap/debug
# trace (enabled via debug="true" in ConnAccel_log4j.xml), which can otherwise
# false-positive by describing configured level names, e.g.
# "log4j: Level value for root is [ERROR]".
ERRORS="$( (grep -hE '^[0-9]{4}-[0-9]{2}-[0-9]{2}.*ERROR' stdout.log logs/ConnectorAccelerator.log 2>/dev/null || true) | wc -l | tr -d ' ')"
DUMPED="$(grep -c 'received:' logs/dumplog.log 2>/dev/null || true)"
echo "ERROR lines:        $ERRORS"
echo "Payloads received:  $DUMPED (expected 3)"

# Keep artifacts for inspection.
OUT="$REPO_ROOT/target/smoke-test"
rm -rf "$OUT"; mkdir -p "$OUT"
cp stdout.log "$OUT/" 2>/dev/null || true
cp -R logs "$OUT/logs" 2>/dev/null || true
echo "Artifacts:          target/smoke-test/stdout.log"
echo "                    target/smoke-test/logs/dumplog.log"

if [ "$ERRORS" != "0" ]; then
  echo; echo "FAIL: $ERRORS ERROR line(s) logged." >&2; exit 1
fi
if [ "$DUMPED" != "3" ]; then
  echo; echo "FAIL: expected 3 payloads in dumplog.log, got $DUMPED." >&2; exit 1
fi
echo; echo "PASS"
