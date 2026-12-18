#!/usr/bin/env bash
#
# ConnAccel live-tenant end-to-end test.
#
# Unlike tools/smoke-test.sh (which is deliberately offline-only and never
# posts anywhere), this launches ConnectorAccelerator against a real DX OI
# tenant and confirms a synthetic alert actually reaches it over the network.
# Requires four environment variables identifying that tenant -- see
# .env.e2e.local.example. Never point this at a real customer tenant; use a
# dedicated test/lab tenant/cohort.
#
# The tenant identity is entirely env-var-driven (git-ignored .env.e2e.local
# locally, GitHub secrets in CI via .github/workflows/e2e-live-tenant.yml), so
# this script itself has no knowledge of which real environment it's hitting.
#
# Known gap this test may surface rather than work around: JarvisConnection
# (the api_endpoint/"/ingestion" path this test exercises) never attaches the
# taskey bearer token anywhere in this codebase -- confirmed by reading
# JarvisConnection.java/RESTConnection.java directly, see CLAUDE.md. If the
# test tenant rejects the request for that reason, this test will report a
# clean, informative FAIL (a real finding), not a script bug.
#
# Usage:
#   set -a; source .env.e2e.local; set +a
#   tools/e2e-test.sh                  # build, then run
#   SKIP_BUILD=1 tools/e2e-test.sh     # reuse the existing target/ build
#   DEBUG_WIRE=1 tools/e2e-test.sh     # also log the literal HTTP request/
#                                      # response bytes (see below)
#
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PORT=7777
STARTUP_TIMEOUT=30
REQUIRED_VARS="DXOI_E2E_API_ENDPOINT DXOI_E2E_TAS_ENDPOINT DXOI_E2E_COHORT_ID DXOI_E2E_TASKEY"

cd "$REPO_ROOT"

# --- preflight: required env vars -------------------------------------------
missing=0
for var in $REQUIRED_VARS; do
  if [ -z "${!var:-}" ]; then
    echo "ERROR: $var is not set. See .env.e2e.local.example." >&2
    missing=1
  fi
done
[ "$missing" = "0" ] || exit 1

# --- build ------------------------------------------------------------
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

# See tools/smoke-test.sh's identical comment: running standalone via main()
# needs the "provided"-scope CA SOI framework jars a real host would normally
# supply.
STANDALONE_LIB="$REPO_ROOT/target/lib-standalone"
if [ ! -d "$STANDALONE_LIB" ]; then
  echo "ERROR: $STANDALONE_LIB not found. Run without SKIP_BUILD=1." >&2
  exit 1
fi

# --- generate the real config from the template -----------------------------
TEMPLATE="config/samples/connaccel-config-e2e.xml.template"
GENERATED="$REPO_ROOT/target/e2e-test-config.xml"
mkdir -p "$(dirname "$GENERATED")"
sed \
  -e "s|\${DXOI_E2E_API_ENDPOINT}|$DXOI_E2E_API_ENDPOINT|g" \
  -e "s|\${DXOI_E2E_TAS_ENDPOINT}|$DXOI_E2E_TAS_ENDPOINT|g" \
  -e "s|\${DXOI_E2E_COHORT_ID}|$DXOI_E2E_COHORT_ID|g" \
  -e "s|\${DXOI_E2E_TASKEY}|$DXOI_E2E_TASKEY|g" \
  "$TEMPLATE" > "$GENERATED"

# --- isolated run dir ------------------------------------------------------
RUN_DIR="$(mktemp -d)"
trap 'rm -rf "$RUN_DIR"' EXIT
cp -R "$BUNDLE"/. "$RUN_DIR"/
mkdir -p "$RUN_DIR/logs"
cp "$GENERATED" "$RUN_DIR/e2e-test-config.xml"

# --- optional: full HTTP wire logging ---------------------------------------
# DEBUG_WIRE=1 enables commons-httpclient's built-in wire logger, which logs
# the literal bytes sent/received -- every header HttpClient itself adds
# (Host, User-Agent, Content-Length) as well as ones the app code sets
# explicitly, plus the raw request/response body. commons-logging
# auto-detects reload4j on the classpath (org.apache.log4j.Priority is
# present) and routes straight through this same log4j config file, so no
# separate logging setup is needed -- just add the categories.
# Useful for diffing this app's real outbound request against another
# client's (e.g. tools/post-test-alarms.py) when both report success but only
# one's alarm actually appears in the tenant: a payload/field difference is
# easy to compare via app-level debug logs, but a header or wire-format
# difference (Content-Type charset, User-Agent, etc.) is not visible any
# other way.
if [ "${DEBUG_WIRE:-0}" = "1" ]; then
  echo "==> DEBUG_WIRE=1: enabling commons-httpclient wire logging"
  python3 - "$RUN_DIR/resources/Configurations/log4j/ConnAccel_log4j.xml" <<'PYEOF'
import sys

path = sys.argv[1]
with open(path) as f:
    content = f.read()

extra = """
    <logger name="httpclient.wire" additivity="false">
        <level value="DEBUG" />
        <appender-ref ref="console" />
        <appender-ref ref="CONNACCEL" />
    </logger>

    <logger name="org.apache.commons.httpclient" additivity="false">
        <level value="DEBUG" />
        <appender-ref ref="console" />
        <appender-ref ref="CONNACCEL" />
    </logger>

"""

marker = "</log4j:configuration>"
if marker not in content:
    sys.exit("ERROR: could not find " + marker + " in " + path)
content = content.replace(marker, extra + marker)

with open(path, "w") as f:
    f.write(content)
PYEOF
fi

echo "==> Running $(basename "$JAR") against a real DX OI tenant (api_endpoint: $DXOI_E2E_API_ENDPOINT)"
cd "$RUN_DIR"
set +e
java -cp "$(basename "$JAR"):$STANDALONE_LIB/*" \
  com.ca.field.connector.ConnectorAccelerator e2e-test-config.xml \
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

# --- drive the real publish path: POST to /postAlertOnly --------------------
# Unlike /dump (which only logs), /postAlertOnly drives
# BaseMdrProcessor.postAlert() -> ConnectorInstance.publishToDXOI(alertMap, null)
# -> the real JarvisConnection.callAPI("/ingestion", ...) outbound HTTP call --
# synchronously, in the same request thread: by the time curl below gets a
# response, the outbound call to the tenant has already fully resolved.
# A generous timeout here on purpose: RESTConnection retries up to 5 times
# with a 30s connect timeout each on a real network failure, so a slow but
# real tenant response can legitimately take a while -- this script's own
# timeout should never be what causes a false failure.
#
# Record the log's line count *before* posting: the app can have other,
# unrelated background REST activity (confirmed during development -- a
# stray "Successfully executed REST request" from a different thread/pool at
# startup, unrelated to DXOI, produced a false PASS before this was added).
# Only lines appended after this point are considered.
LINES_BEFORE="$(wc -l < stdout.log | tr -d ' ')"

echo "==> POST demo/e2e-test-alert.json -> /postAlertOnly"
HTTP_CODE="$(curl -s -o /dev/null -w '%{http_code}' -m 90 \
  -X POST -H 'Content-Type: application/json' \
  --data-binary "@demo/e2e-test-alert.json" "http://localhost:$PORT/postAlertOnly")"
echo "    HTTP $HTTP_CODE (from ConnAccel's own /postAlertOnly response, not the tenant)"

sleep 1 # let the log writer flush to disk

kill "$APP_PID" 2>/dev/null
wait "$APP_PID" 2>/dev/null
set -e

# --- report ------------------------------------------------------------
# Only the lines appended since the POST, and only RESTConnection's own log
# lines for the JarvisConnection instance specifically (log4j's %c{2} pattern
# renders the *runtime* class -- getClass() on a JarvisConnection instance --
# as "connect.JarvisConnection", even though the logging call itself is in
# RESTConnection.java; JarvisConnection never overrides these methods). Two
# distinct failure log shapes exist: "Error in REST request, statusline=..."
# (got a non-2xx HTTP response) and "REST request failure ..." (an exception,
# e.g. DNS/connection failure, before any HTTP response existed).
echo
echo "=== result ==="
LOG="stdout.log"
NEW_LINES="$(tail -n "+$((LINES_BEFORE + 1))" "$LOG" | grep 'connect\.JarvisConnection' || true)"

if echo "$NEW_LINES" | grep -q 'Successfully executed REST request'; then
  RESULT="PASS"
  DETAIL="$(echo "$NEW_LINES" | grep 'Successfully executed REST request' | tail -1)"
elif echo "$NEW_LINES" | grep -qE 'Error in REST request|REST request failure'; then
  RESULT="FAIL"
  DETAIL="$(echo "$NEW_LINES" | grep -E 'Error in REST request|REST request failure' | tail -1)"
else
  RESULT="FAIL"
  DETAIL="Neither a success nor failure marker was found in the app log for JarvisConnection -- the outbound call may never have been attempted. Check postok=\"true\" is actually in the generated config and that publishToDXOI's postok check passed."
fi
echo "$DETAIL"

# Keep artifacts for inspection. Config is regenerated from the template each
# run and contains the real taskey, so it must never be copied into the
# artifacts directory (which gets uploaded in CI) or committed anywhere.
OUT="$REPO_ROOT/target/e2e-test"
rm -rf "$OUT"; mkdir -p "$OUT"
cp stdout.log "$OUT/" 2>/dev/null || true
cp -R logs "$OUT/logs" 2>/dev/null || true
echo "Artifacts:          target/e2e-test/stdout.log"
if [ "${DEBUG_WIRE:-0}" = "1" ]; then
  echo "Wire log:           grep 'httpclient.wire' target/e2e-test/stdout.log"
fi

if [ "$RESULT" = "FAIL" ]; then
  echo; echo "FAIL: alert was not successfully posted to the tenant." >&2
  exit 1
fi
echo; echo "PASS: alert reached the tenant at $DXOI_E2E_API_ENDPOINT"
