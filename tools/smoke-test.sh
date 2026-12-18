#!/usr/bin/env bash
#
# OIIntegrator offline smoke test.
#
# Builds the deployment bundle, runs it in a throwaway directory against the
# sample CSV in data/, and reports whether data flowed all the way through the
# pipeline.  Requires no network, no OI tenant and no credentials: the F5 file
# consumer reads from disk, and postok:false stops anything being posted to OI.
#
# This is the fast loop for reproducing a customer bug. It exercises all four
# pipeline stages: consumer -> OINormalizer -> NormalizedInventoryProcessor ->
# OITASIngestor. The exact JSON that *would* have been posted to OI is written
# to logs/tasingestor.log in the run directory.
#
# Usage:
#   tools/smoke-test.sh                        # default: config/connector-config.yml
#   tools/smoke-test.sh <config.yml>           # a different master config
#   tools/smoke-test.sh <config.yml> <seconds> # longer run (default 25s)
#   SKIP_BUILD=1 tools/smoke-test.sh           # reuse the existing target/ bundle
#
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONFIG="${1:-config/connector-config.yml}"
RUN_SECS="${2:-25}"

cd "$REPO_ROOT"

# --- build ------------------------------------------------------------------
if [ "${SKIP_BUILD:-0}" != "1" ]; then
  echo "==> Building (mvn clean package)"
  mvn -B -q clean package
fi

BUNDLE="$(find target -maxdepth 1 -type d -name 'OIIntegrator-*' ! -name '*.zip' | head -1)"
if [ -z "$BUNDLE" ]; then
  echo "ERROR: no deployment bundle in target/. Run without SKIP_BUILD=1." >&2
  exit 1
fi
JAR="$(find "$BUNDLE" -maxdepth 1 -name 'OIIntegrator-*.jar' | head -1)"

# --- dry-run guard ----------------------------------------------------------
# Never let this harness post to a real OI tenant.
if ! [ -f "$CONFIG" ]; then
  echo "ERROR: config not found: $CONFIG" >&2; exit 1
fi
if grep -qiE '^[[:space:]]*postok:[[:space:]]*(true|yes)' "$CONFIG"; then
  echo "ERROR: $CONFIG has postok enabled. This harness is dry-run only." >&2
  echo "       Set 'postok: false' under oiconfig:, or point at another config." >&2
  exit 1
fi

# --- isolated run dir -------------------------------------------------------
RUN_DIR="$(mktemp -d)"
trap 'rm -rf "$RUN_DIR"' EXIT
cp -R "$BUNDLE"/. "$RUN_DIR"/
cp "$CONFIG" "$RUN_DIR/connector-config.yml"
mkdir -p "$RUN_DIR/logs/metrics" "$RUN_DIR/logs/consumers"

echo "==> Running $(basename "$JAR") for ${RUN_SECS}s against $CONFIG"
cd "$RUN_DIR"
set +e
java -cp "$(basename "$JAR"):lib/*" \
  com.broadcom.aiops.field.oiconn.OIIntegrator connector-config.yml \
  > stdout.log 2>&1 &
APP_PID=$!
SECS=0
while [ "$SECS" -lt "$RUN_SECS" ] && kill -0 "$APP_PID" 2>/dev/null; do
  sleep 1; SECS=$((SECS + 1))
done
# Exited early on its own means a startup failure worth surfacing.
EARLY_EXIT=0
kill -0 "$APP_PID" 2>/dev/null || EARLY_EXIT=1
kill "$APP_PID" 2>/dev/null
wait "$APP_PID" 2>/dev/null
set -e

# --- report -----------------------------------------------------------------
echo
echo "=== pipeline milestones ==="
grep -E "Starting OI Integrator|Polling inventory|scan complete|Enqueued|Publishing batch|Posting to OI|Generating topology" \
  stdout.log || echo "(none — pipeline produced nothing)"

ERRORS="$(grep -c '\[ERROR\]' stdout.log || true)"
BATCHES="$(grep -c 'Publishing batch' stdout.log || true)"

echo
echo "=== result ==="
echo "ERROR lines:      $ERRORS"
echo "Batches produced: $BATCHES"

# Keep artifacts for inspection: copy out before the trap wipes RUN_DIR.
OUT="$REPO_ROOT/target/smoke-test"
rm -rf "$OUT"; mkdir -p "$OUT"
cp stdout.log "$OUT/" 2>/dev/null || true
cp -R logs "$OUT/logs" 2>/dev/null || true
echo "Artifacts:        target/smoke-test/stdout.log"
echo "                  target/smoke-test/logs/tasingestor.log  (TAS JSON payloads)"

if [ "$EARLY_EXIT" = "1" ]; then
  echo; echo "FAIL: process exited before the ${RUN_SECS}s window elapsed." >&2; exit 1
fi
if [ "$ERRORS" != "0" ]; then
  echo; echo "FAIL: $ERRORS ERROR line(s) logged." >&2; exit 1
fi
if [ "$BATCHES" = "0" ]; then
  echo; echo "FAIL: no batches reached the ingestor — no data flowed." >&2; exit 1
fi
echo; echo "PASS"
