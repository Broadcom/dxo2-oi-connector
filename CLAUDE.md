# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Status: legacy, in a 2-year EOL/support window

ConnAccel is **currently deployed** and has been given a 2-year end-of-life
window, during which it needs to stay supportable and maintainable enough to
fix real customer bugs. It is not under active feature development, and a
separate modernization effort (the successor project, `IMS/connaccel-3` /
"OIIntegrator") is where new investment goes.

What just landed here (a `pom.xml`, `vendor-repo/`, CI, and this file) made the
project **buildable and testable outside the original developer's Eclipse
workspace** — it did not change the app's own architecture, which predates
Maven entirely and has real rough edges documented below. Treat this as the
floor, not the target: the goal for the EOL window is stability and
minimal-footprint bug fixes, not refactoring toward what a from-scratch design
would look like. See `SPEC.md` for the full archaeology behind these
decisions, and open issues (starting with
#2) for known,
un-actioned cleanup.

**Urgent, independent of any of the above**: every file under `resources/*.xml`
and `resources/derms.properties` contains what appears to be a live,
unredacted credential for a real named customer (several with `_old`/`-orig`
duplicates carrying the same pattern), and `connaccel-config-customer-6-prod.xml` has
`postok="true"`, meaning it's wired to post to a real production tenant. This
has not been remediated as part of this modernization pass — flag it for
credential rotation if that hasn't already happened, and never paste a literal
secret value from these files into an issue, commit message, or chat.

## Toolchain

| | Requirement |
|---|---|
| JDK (build) | 8 or newer — any JDK that supports the `--release` compiler flag. |
| Maven | 3.6.3 or newer (`maven-dependency-plugin:3.8.0` requires it). |

`maven.compiler.release` is **8**, matching the original developer's Eclipse
JRE (`1.8.0_281`/`1.8.0_333`, recovered from backed-up workspace metadata) and
the presumed deployment host. CI builds with JDK 17 and cross-compiles down to
8 via `--release`, same reasoning as connaccel-3.

Dependencies resolve from Maven Central plus an in-repo file-based repository,
**`vendor-repo/`**, for ~12 dependencies with no public Maven coordinate: five
CA SOI/UCF SDK jars (`core-api`, `core-impl`, `catalyst-usm`,
`ca-sam-connector-framework`, `ssa2ucf`), five 2007-vintage Eclipse EMF/XSD OSGi
bundles, `ojdbc6` at an exact old pinned version, `snmp4j` 2.2.4, an `oncrpc`
build that includes `jportmap` (the public jar lacks it), and `kafkaconsumer`.
No VPN, private repository or credentials are needed to build.

## Build & Run

```bash
# Build: produces target/ConnAccel-<version>.jar, target/lib/ (runtime deps
# only), target/lib-standalone/ (runtime + provided deps, for local/manual
# runs), and a bundle at target/ConnAccel-<version>/ (plus .zip)
mvn clean package
mvn clean package
```

**How this actually runs in production is not the same as how you'd run it
locally.** The one real deployed instance recovered during Phase 0 archaeology
(`eclipse-workspaces-2/ConnAccel_v2/deploy/ConnAccel/lib/` in the backup
resources) shows a `lib/` set that excludes every CA SOI framework jar
(`core-api`, `core-impl`, `catalyst-usm`, the Tuscany SDO/Eclipse EMF jars) —
and a `Silo` XML registration file was also found alongside it
(`ConnAccel_MORJE10.xml`, see issue #2), which is how a CA SOI/USM Manager
process actually discovers and hosts a connector plugin. That means real
production deployment is: **register the Silo XML with a live CA SOI Manager,
which loads `ConnectorAccelerator` as a plugin inside its own JVM and supplies
the framework classes itself** — not a bare `java -cp ... main()` invocation.
This repo's Phase-0 work could not fully confirm the Silo-loading mechanics
(no live CA SOI Manager available to test against); treat the above as the
best evidence found, not a verified fact.

What *is* directly runnable, and is exactly what `tools/smoke-test.sh` does,
is launching standalone for local testing/debugging, using the broader
`lib-standalone/` classpath (`compile` + `provided` scope) since there's no
live SOI Manager to supply the `provided` jars outside a real deployment:

```bash
java -cp "ConnAccel-<version>.jar:lib-standalone/*" \
  com.ca.field.connector.ConnectorAccelerator [config-file.xml]
```

- Default config if no argument given: `resources/connaccel-config.xml`
  (relative to the working directory) — use
  `resources/connaccel-config-base.xml` for a safe, no-customer-data config to
  test against locally.
- Log config: `resources/Configurations/log4j/ConnAccel_log4j.xml` must exist
  relative to the working directory, or the app falls back to log4j's silent
  no-appenders default. Logs land under `./logs/` (`ConnectorAccelerator.log`,
  `dumplog.log`, `EIFListener.log`).
- There are **six** `public static void main` entry points, not one — do not
  assume the other five are dead/scratch code:

  | Class | File |
  |---|---|
  | `ConnectorAccelerator` | `src/com/ca/field/connector/ConnectorAccelerator.java` |
  | `EIFListener` | `src/com/ca/integration/eif/EIFListener.java` |
  | `SNMPListener` | `src/com/ca/field/connector/snmp/SNMPListener.java` |
  | `SMTPListener` | `src/com/ca/field/connector/smtp/SMTPListener.java` |
  | `ScriptRunnerPool` | `src/com/ca/field/connector/command/ScriptRunnerPool.java` |
  | `TimeoutExecutorService` | `src/com/broadcom/aiops/field/utils/TimeoutExecutorService.java` |

  `ConnectorAccelerator` is assumed to be the primary entry point (it matches
  the project name, and the CI smoke test is built around it), but this has
  **not been confirmed** with whoever owns the real deployment — the other
  five may be separate standalone listener processes meant to run alongside
  it, not alternates to it. Confirm before assuming otherwise.

## Testing

There is **no unit test suite** — no JUnit dependency, and none of the six
`main()`s are test scaffolding. The offline smoke test is the real functional
check:

```bash
tools/smoke-test.sh                  # build + run ConnectorAccelerator standalone,
                                      # POST sample alarm JSON to its /dump endpoint
SKIP_BUILD=1 tools/smoke-test.sh     # reuse the existing target/ build
```

It launches against `resources/connaccel-config-base.xml` (a bare HTTP
listener, no real `<Destination>`) and POSTs the three sample alarms under
`demo/` to the app's `/dump` HTTP endpoint — a real feature added specifically
"for payload testing" (see `ConnectorAccelerator.java`'s revision history,
Rev 2.7), which only logs what it receives and never posts anywhere. It fails
if the HTTP listener never comes up, if any `ERROR` is logged, or if not all
three payloads land in `logs/dumplog.log`. This exercises real startup
(`USMBaseConnector.initialize` → `BaseMdrProcessor`'s `HttpServer`) and the
JSON parsing path real client requests hit — the fastest way to reproduce an
HTTP-listener or startup bug.

It deliberately refuses to run against a config with an active (non-commented)
`<Destination>` element, so it can never post to a real customer/tenant.

To well-formedness-check the XML configs with the same JDOM2 `SAXBuilder`
`ConnectorAccelerator.initialize()` itself uses:

```bash
java -cp "target/lib-standalone/*" tools/ValidateConfigs.java resources/connaccel-config*.xml
```

This is a syntax check only, not a schema check — there's no DTD/XSD for this
format, and `ConnectorConfig` only validates structure at runtime.

**`tools/e2e-test.sh`** is different from everything above: it's the one test
in this repo that actually posts to a real (test/lab, never customer) DX OI
tenant over the network, to confirm the real outbound-posting code path
genuinely works rather than just compiles. It launches `ConnectorAccelerator`
against a config generated from
`config/samples/connaccel-config-e2e.xml.template` (four placeholders filled
in from environment variables — see `.env.e2e.local.example`), then POSTs
`demo/e2e-test-alert.json` to `/postAlertOnly`, which drives the real
`BaseMdrProcessor.postAlert()` → `ConnectorInstance.publishToDXOI()` →
`JarvisConnection.callAPI("/ingestion", ...)` path:

```bash
cp .env.e2e.local.example .env.e2e.local   # fill in real test-tenant values
set -a; source .env.e2e.local; set +a
tools/e2e-test.sh
```

**Known gap, empirically resolved (see issue #14)**: read directly in
`JarvisConnection.java`/`RESTConnection.java`/`TASConnection.java` — the
`taskey` bearer token is only ever attached via `TASConnection.addHeaders()`.
`RESTConnection.addHeaders()` is an empty no-op by default, and
`JarvisConnection` never overrides it — there is no token field, no header,
nothing. Every `api_endpoint`/`/ingestion` POST goes out with only a
`Content-Type` header. Confirmed by an actual `tools/e2e-test.sh` run against
a real test tenant that this is accepted, not rejected — "working as
designed" for at least that tenant, not a silent failure. See issue #14 for
the exact request shape and the caveat that this doesn't necessarily cover
every possible `api_endpoint` environment (e.g. PG&E's own self-hosted
gateway is untested).

**`tools/post-test-alarms.py`** is a separate, standalone utility: unlike
`tools/e2e-test.sh`, it talks directly to `<endpoint>/ingestion`, bypassing
ConnAccel entirely, to bulk-generate N synthetic alarms against a real
tenant (e.g. for populating a test tenant with volume for UI/dashboard
testing). Accepts a `cohort_id` in either link format (32 hex chars, no
dashes) or GUID format, normalizing link format to GUID automatically:

```bash
tools/post-test-alarms.py --cohort-id 0123456789abcdef0123456789abcdef --count 10
tools/post-test-alarms.py --cohort-id <id> --count 5 --dry-run   # preview without sending
```

Defaults to the same shared production SaaS endpoint
(`https://api.dxi-na1.saas.broadcom.com`) most customer configs use; prompts
for confirmation before sending real alarms unless `--yes` is passed. Never
point it at a real customer tenant.

## CI

No CI workflows are included in this copy; set up your own pipeline. A minimal
gate is: `mvn clean package`, validate the configs (see Testing), then
`tools/smoke-test.sh`. `./mvnw` is provided if the build host has no Maven.

Only `resources/connaccel-config-base.xml` and
`resources/Configurations/log4j/` are in `src/assembly/deploy.xml`'s output;
customer configs are never bundled.

## Architecture

Four package roots, each with a distinct role — this is a much more
heterogeneous connector than a from-scratch design would be, since it grew
protocol-by-protocol over ~10 years (see the revision history in
`ConnectorAccelerator.java`, Rev 1.0 in 2014 through Rev 2.10.2):

| Package | Purpose |
|---|---|
| `com.ca.field.connector.*` | The bulk of it: `ConnectorAccelerator` (extends `USMBaseConnector`, the CA SOI/UCF plugin base class), the HTTP listener/handler, an SNMP trap listener, JDBC polling (Oracle/`ojdbc6`, SQL Server/`jtds`), an SMTP listener, script execution as a data source (`command/ScriptRunner*` — this executes arbitrary scripts, worth a security look), and a Kafka processor. |
| `com.ca.integration.eif.*` | A hand-rolled implementation of CA's legacy EIF (Event Integration Facility) protocol, including an embedded ONC-RPC portmapper (`EIFListener`, vendored as `org.acplt:oncrpc` — the equivalent public jar on Maven Central is missing the specific class this needs, see `pom.xml`). |
| `com.broadcom.aiops.dxoi.*` | The DX OI / TAS output path (`TASConnection`, `RESTConnection`, `JarvisConnection`) — functionally the direct ancestor of connaccel-3's `oiconn.connect.*` classes of the same names. Worth diffing the two once both build, since bug fixes may exist on one side and not the other. |
| `com.broadcom.aiops.field.utils.*` | Shared utilities (`OIUtils`, `Utils`, `CsvReader`), likely closely related to connaccel-3's `utils`/`datautils` packages. |

**HTTP listener** (`com.ca.field.connector.http.ConnAccelHttpHandler`,
registered by `BaseMdrProcessor` when a config has `<Listener type="http">`):
routes on URL path — `/postAlert`, `/postAlertOnly`, `/clearAlertSB`,
`/postCI`, `/health`, `/dump`, `/shutdown`, `/test`, `/delete`, `/encrypt`,
`/jeffd`, `/stoptest`, `/runscript` (see `BaseMdrProcessor`'s
`createContext` calls for the authoritative list; some of these, e.g.
`/jeffd`, look like undocumented developer debug endpoints, not
externally-documented API). `/dump` is the one built for testing — see
Testing above. `/postAlert` and friends parse either `application/xml` (via
JDOM2 `SAXBuilder`) or `application/json` (via Jackson `ObjectMapper`) and
forward into the same normalization/posting path as any other data source.

**Config format is XML**, root element `<ConnAccel>`, parsed with a plain
`new SAXBuilder().build(file)` in `ConnectorAccelerator.initialize()` — this
predates connaccel-3's YAML-based config entirely.

## Known issues / tech debt

Beyond the urgent credential exposure noted at the top:

- The Eclipse `.classpath`'s `org.eclipse.jdt.USER_LIBRARY/ca - soi` reference
  (an Eclipse User Library whose contents were never in version control) was
  the single hardest unknown going into this modernization — turned out to be
  a non-issue: every CA SOI/UCF symbol the code actually touches already
  resolves from jars individually listed elsewhere in `.classpath`. Confirmed
  by a real trial compile against every recovered jar. Documented here so
  nobody re-investigates it from scratch.
- Issue #2:
  `resources/` mixes live customer configs, one generic template, and
  deployment/dev-scratch files that don't belong in version control
  (`resources/Scripts/`, `resources/save/`, a host-specific Silo registration
  file). `config/samples/` and `config/local/` exist as candidate homes for
  anything here that turns out to be generic/reusable rather than
  customer- or host-specific, but nothing has been migrated yet.
- `resources/connaccel-config_old.xml`, `resources/connaccel-config-customer-2_old.xml`,
  `resources/connaccel-config-customer-6-orig.xml` are `_old`/`-orig` duplicates of
  live configs — never asked whether they're safe to remove.
- Never confirmed whether the ~20 customer-named configs represent still-live
  integrations or historical/decommissioned ones — affects how aggressively
  any of the above can be cleaned up.
