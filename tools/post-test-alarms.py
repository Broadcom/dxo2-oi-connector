#!/usr/bin/env python3
"""
Post N synthetic test alarms directly to a DX OI tenant's ingestion endpoint.

Unlike tools/e2e-test.sh (which launches ConnectorAccelerator and exercises
its own code), this talks straight to the real ingestion API, bypassing
ConnAccel entirely -- useful for populating a test tenant with volume (e.g.
UI/dashboard testing, load testing), independent of testing this app's code.

Sends a POST to <endpoint>/ingestion with Content-Type: application/json and
NO other headers -- no authentication is attached or required on this path,
confirmed empirically against a real test tenant (see JarvisConnection.java,
RESTConnection.java, and issue #14).

The alarm body's exact field set was reverse-engineered by comparing a
tools/e2e-test.sh DEBUG_WIRE=1 capture of a real, tenant-visible alarm against
this tool's own (silently-dropped, despite a 202) output. The gap wasn't
headers or JSON structure -- it's that a real alert passes through
BaseMdrProcessor.postAlert() -> translateAlertToDXOI() -> trimAlertMap()
before it ever reaches Jarvis: fields like "title"/"source" get silently
dropped (they're not in BaseMdrProcessor.alarmAttrs, the allowlist
trimAlertMap filters against), while alarm_unique_id/ci_unique_id/product/
alarmType/NumOccur/timestamp/host/name get computed and added even though
they're never in the raw input. This tool replicates that computed shape
directly, bypassing ConnAccel's pipeline but matching its output.

Usage:
  tools/post-test-alarms.py --cohort-id <id> --count <n> [options]

Examples:
  tools/post-test-alarms.py --cohort-id 0123456789abcdef0123456789abcdef --count 10
  tools/post-test-alarms.py --cohort-id 01234567-89AB-CDEF-0123-456789ABCDEF --count 5 --dry-run
  tools/post-test-alarms.py --cohort-id <id> --count 100 --endpoint https://<YOUR_TEST_TENANT_API_ENDPOINT> --delay 0.2 --yes

--cohort-id accepts either format:
  - "link" format (32 hex chars, no dashes): 0123456789abcdef0123456789abcdef
  - GUID format: 01234567-89AB-CDEF-0123-456789ABCDEF
  Link format is automatically converted to GUID format (standard 8-4-4-4-12
  grouping, uppercased) before sending.

Never point this at a real customer tenant -- it creates real alarms.
"""
import argparse
import http.client
import json
import re
import sys
import time
import urllib.error
import urllib.request
import uuid
from datetime import datetime, timezone

DEFAULT_ENDPOINT = "https://api.dxi-na1.saas.broadcom.com"

LINK_RE = re.compile(r"^[0-9a-fA-F]{32}$")
GUID_RE = re.compile(
    r"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
)


def normalize_cohort_id(raw):
    if GUID_RE.match(raw):
        return raw.upper()
    if LINK_RE.match(raw):
        return "{}-{}-{}-{}-{}".format(
            raw[0:8], raw[8:12], raw[12:16], raw[16:20], raw[20:32]
        ).upper()
    raise ValueError(
        "'{}' is neither a 32-char link-format cohort ID "
        "(e.g. 0123456789abcdef0123456789abcdef) nor a GUID-format one "
        "(e.g. 01234567-89AB-CDEF-0123-456789ABCDEF)".format(raw)
    )


def build_ingestion_url(endpoint):
    endpoint = endpoint.rstrip("/")
    return endpoint if endpoint.endswith("/ingestion") else endpoint + "/ingestion"


def build_alarm_body(cohort_id, run_id, index, total):
    """Matches the field set BaseMdrProcessor.postAlert() actually produces
    for a new (first-occurrence) alert on the DX OI path, not just
    JarvisDocument's envelope -- see the module docstring for how this was
    derived. "title"/"source" are deliberately omitted: they're not in
    BaseMdrProcessor.alarmAttrs, so a real alert never carries them past
    trimAlertMap() either.
    """
    alert_guid = str(uuid.uuid4())
    hostname = "connaccel-load-test-host-{}-{}".format(run_id, index)

    alarm = {
        "severity": "MINOR",
        "message": "Load-test alarm {}/{} from tools/post-test-alarms.py (run {}). "
        "Synthetic, safe to ignore/delete.".format(index, total, run_id),
        "status": "open",
        "external_ids": ["connaccel-load-test-{}-{}".format(run_id, index)],
        "hostname": hostname,
        "host": hostname,
        "name": hostname,
        "ci_unique_id": "HOST:{}".format(hostname),
        # Matches BaseMdrProcessor.postAlert()'s MdrElementID -> alarm_unique_id
        # rename: "cacc_" + alertGUID (no product infix, since "product" isn't
        # set yet at that point in the real code unless the input supplies it).
        "alarm_unique_id": "cacc_{}".format(alert_guid),
        "alertGUID": alert_guid,
        "product": "ConnAccel",
        "alarmType": "Alarm",
        "NumOccur": "1",
        # ConnUtils.formatUTCTime: SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ") in UTC.
        "timestamp": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S+0000"),
    }
    return {
        "documents": [
            {
                "header": {
                    "product_id": "ao",
                    "tenant_id": cohort_id,
                    "doc_type_id": "itoa_alarms_custom",
                    "doc_type_version": "1",
                },
                "body": [alarm],
            }
        ]
    }


def post_alarm(url, body, timeout, user_agent=None):
    data = json.dumps(body).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    if user_agent:
        headers["User-Agent"] = user_agent
    req = urllib.request.Request(url, data=data, method="POST", headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return resp.status, resp.read().decode("utf-8", errors="replace")
    except urllib.error.HTTPError as ex:
        return ex.code, ex.read().decode("utf-8", errors="replace")
    except urllib.error.URLError as ex:
        return None, str(ex.reason)


def main():
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument(
        "--cohort-id", required=True, help="Tenant cohort ID, link or GUID format"
    )
    parser.add_argument(
        "--count", type=int, required=True, help="Number of alarms to create"
    )
    parser.add_argument(
        "--endpoint",
        default=DEFAULT_ENDPOINT,
        help="API endpoint base URL (default: {})".format(DEFAULT_ENDPOINT),
    )
    parser.add_argument(
        "--delay",
        type=float,
        default=0.0,
        help="Seconds to sleep between requests (default: 0)",
    )
    parser.add_argument(
        "--timeout", type=float, default=30.0, help="Per-request timeout in seconds"
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Print what would be sent without POSTing anything",
    )
    parser.add_argument(
        "--debug-wire",
        action="store_true",
        help=(
            "Print the literal HTTP request/response bytes (via "
            "http.client's debuglevel), including headers urllib adds "
            "automatically (Host, User-Agent, etc.) that aren't visible "
            "any other way. Useful for diffing against tools/e2e-test.sh's "
            "DEBUG_WIRE=1 output when this tool's alarms don't show up in "
            "the tenant but ConnAccel's own do."
        ),
    )
    parser.add_argument(
        "--user-agent",
        default=None,
        help=(
            "Override the User-Agent header (default: Python-urllib's own). "
            "Some gateways/WAFs accept but silently drop requests from "
            "known scripting-library User-Agents -- try matching "
            "ConnAccel's real one (see DEBUG_WIRE=1 output from "
            "tools/e2e-test.sh, commons-httpclient 3.x's default is "
            "typically 'Jakarta Commons-HttpClient/3.1') to test that "
            "theory."
        ),
    )
    parser.add_argument(
        "-y",
        "--yes",
        action="store_true",
        help="Skip the confirmation prompt (for scripted use)",
    )
    args = parser.parse_args()

    if args.count < 1:
        parser.error("--count must be at least 1")

    try:
        cohort_id = normalize_cohort_id(args.cohort_id)
    except ValueError as ex:
        parser.error(str(ex))

    if args.debug_wire:
        http.client.HTTPConnection.debuglevel = 1

    url = build_ingestion_url(args.endpoint)

    print("Target:    {}".format(url))
    print("Cohort ID: {}".format(cohort_id))
    print("Count:     {}".format(args.count))
    if args.dry_run:
        print("(dry run -- nothing will be sent)")
    print()

    if not args.dry_run and not args.yes:
        answer = input(
            "About to POST {} real alarm(s) to cohort {} at {}. Continue? [y/N] ".format(
                args.count, cohort_id, url
            )
        )
        if answer.strip().lower() not in ("y", "yes"):
            print("Aborted.")
            sys.exit(1)

    run_id = uuid.uuid4().hex[:8]
    succeeded = 0
    failed = 0

    for i in range(1, args.count + 1):
        body = build_alarm_body(cohort_id, run_id, i, args.count)

        if args.dry_run:
            print("[{}/{}] would POST:".format(i, args.count))
            print(json.dumps(body, indent=2))
            succeeded += 1
            continue

        status, detail = post_alarm(url, body, args.timeout, args.user_agent)
        if status is not None and 200 <= status < 300:
            print("[{}/{}] HTTP {}".format(i, args.count, status))
            succeeded += 1
        else:
            print(
                "[{}/{}] FAILED: {} - {}".format(
                    i, args.count, status if status is not None else "connection error", detail
                ),
                file=sys.stderr,
            )
            failed += 1

        if args.delay and i < args.count:
            time.sleep(args.delay)

    print()
    print("Done: {} succeeded, {} failed (of {})".format(succeeded, failed, args.count))
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
