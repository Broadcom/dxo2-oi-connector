# Spec: bring connaccel-2 up to the same standard as connaccel-3

## Context for whoever picks this up

This repo (`IMS/connaccel-2` on `github.gwd.broadcom.net`, "Connector Accelerator v2")
is a sister project to `IMS/connaccel-3` ("OIIntegrator"), written by the same author
(`jm612437`), who has since left. `connaccel-3` was just taken through this exact
process in a previous session: fix the build, scrub secrets, add CI, add a weekly
audit, add GA/beta release mechanics via GitHub Releases. This spec asks for the same
outcome here, generalized to a harder starting point. Read this whole spec before
touching anything — several findings below change how you should sequence the work.

**This will be harder than connaccel-3 was.** connaccel-3's blocker was "the compiler
plugin config is wrong and Artifactory credentials expired" — real problems, but both
fully solvable with `pom.xml` edits and a credential refresh, no dependency was ever in
doubt. Here there is no `pom.xml` at all, no CI, and critically: **the Eclipse project
metadata that built this on the original developer's machine references dependencies
that may not exist in any repository you have access to.** Budget real investigation
time for Phase 0 before attempting to write a POM — do not assume this converts as
cleanly as connaccel-3 did.

## Urgent, independent of this project's timeline

Every one of the 22 files under `resources/*.xml` and `resources/derms.properties`
contains what appears to be a live, unredacted credential (bearer tokens, an Azure AD
OAuth client secret with tenant/client IDs, etc.) for real named customers —
`connaccel-config-customer-6-prod.xml`, `-customer-2-prod.xml`, `-customer-1.xml`, `-customer-3.xml`,
`-customer-4.xml`, and others, several with `_old`/`-orig` duplicates carrying the same
pattern. `connaccel-config-customer-6-prod.xml` in particular has `postok="true"` on one
connector block, meaning it's wired to actively post to a real production DX OI
tenant, and `derms.properties` has an Azure OAuth client secret tied to what looks
like a grid/DERMS integration. This is a materially bigger exposure than what was
found in `connaccel-3` (one lab-tenant JWT and one lab password) — this looks like
live production access for at least one utility customer. Recommend flagging this for
credential rotation immediately, independent of when the rest of this spec gets
worked. Do not paste the literal secret values into any new artifact (issues, chat,
docs) while handling this — reference file/line locations instead.

## What the codebase actually is

77 Java files, ~11,200 LOC, four package roots:

- `com.ca.field.connector.*` — the bulk of it. A much more heterogeneous connector
  than `connaccel-3`: SNMP trap listener (`snmp/SNMPListener.java`), a hand-rolled EIF
  (CA's legacy event-integration protocol) NIO socket server
  (`com.ca.integration.eif.nio.*`), JDBC polling against Oracle and SQL Server
  (`data/JdbcDataSource.java`, `ojdbc6.jar`/`jtds.jar`), external command/script
  execution as a data source (`command/ScriptRunner*.java` — note this executes
  arbitrary scripts, worth a security look once it compiles), an SMTP listener, and a
  Kafka processor (`KafkaProcessor.java`).
- `com.broadcom.aiops.dxoi.*` — the DX OI / TAS output path. `TASConnection`,
  `RESTConnection`, `JarvisConnection` here are functionally the direct ancestors of
  `connaccel-3`'s `oiconn.connect.*` classes of the same names — worth diffing against
  `connaccel-3`'s versions once both build, since bug fixes may exist on one side and
  not the other.
- `com.broadcom.aiops.field.utils.*` — `OIUtils`, `Utils`, `CsvReader` — same names,
  likely closely related to `connaccel-3`'s `utils`/`datautils` packages.
- `com.ca.integration.eif.*` — the standalone EIF protocol implementation.

Config format is **XML**, not YAML (`resources/connaccel-config-*.xml`, root element
`<ConnAccel>`) — this predates `connaccel-3`'s YAML-based config entirely; `OIIntegrator`'s
`OldOIConfiguration.java` is presumably the leftover bridge from when that migration
happened. Don't assume YAML tooling/patterns from `connaccel-3` transfer directly.

Six classes declare `public static void main`: `ConnectorAccelerator` (almost
certainly the real entry point, matching the project name), plus standalone mains in
`EIFListener`, `SNMPListener`, `SMTPListener`, `ScriptRunnerPool`, and
`TimeoutExecutorService`. **Do not assume these are dev scratch code** the way
`connaccel-3`'s `src/test/java` mains were (`TestYaml`, `TestLog4j`, `TestDSConfig`) —
read each one before deciding. They may be legitimate standalone listener processes
meant to run as separate deployables alongside `ConnectorAccelerator`.

`docs/Connector Accelerator v2 User Documentation.pdf` exists and is likely worth
extracting (needs `poppler-utils`/`pdftoppm` or similar, not installed on this
machine) — read it before writing architecture docs, since the git history here is
thin (5 commits, terse messages) and won't substitute.

`demo/*.json` (`aws_cloudwatch_alarm.json`, `aws_generic_alarm.json`, `uc4_alarm.json`)
and `data/pagerduty.csv` look like sample/fixture data, not customer data — good
candidates for an offline smoke test in the same spirit as `connaccel-3`'s
`tools/smoke-test.sh` (which drives the F5 file consumer over `data/pools.csv`). Do
not build the smoke test against any of the customer-named files in `resources/`.

## Phase 0 — dependency archaeology (do this before writing a POM)

`.classpath` is the only record of what this project depends on, and it's an Eclipse
project file full of absolute Windows paths from one developer's machine
(`C:/opt/...`, `C:/BCM/...`, `C:/Users/jm612437/.m2/...`). Go through every entry and
classify it:

**Likely resolvable from Broadcom Artifactory or its Central proxy** (same repos
`connaccel-3` uses — `apm-third-party` et al., confirm on this repo too):
`jdom-2.0.5.jar`, `jackson-{annotations,core,databind}-2.5.x`, `commons-httpclient-3.1`
(same EOL library already flagged for replacement in `connaccel-3` issue #4 — worth
linking these two efforts), `commons-codec-1.3`, `commons-logging-1.1.1`,
`commons-lang-2.4`, `commons-cli-1.2`, `httpcore-4.0-beta1` (obscure/ancient, verify it
actually exists), `reload4j-1.2.25` + `slf4j-reload4j-1.7.36` + `slf4j-api-1.7.36`
(same slf4j version `connaccel-3` already uses successfully), `kafka-clients-3.3.1`
(standard Maven Central coordinate, just happened to be sitting in the original dev's
local repo).

**Ambiguous version, needs a decision**: `jtds.jar`, `snmp4j.jar` — filenames carry no
version. Pick a specific version and document why.

**No filename version, and only found on the developer's own machine**:
`javax.mail.jar` — will need a modern coordinate decision (e.g.
`com.sun.mail:javax.mail` or `jakarta.mail`) since the original version is unknown.

**Likely proprietary, may not exist in any repository you have access to** — treat
these as a real go/no-go risk, not a solvable-with-enough-searching problem:
- `ojdbc6.jar` — Oracle's JDBC driver has historically not been on Maven Central due
  to Oracle's license; may need Oracle's own repo (requires an Oracle account) or
  manual `install:install-file`.
- Everything under `C:/opt/CA/SOI/lib/` and `C:/opt/CA/SOI/lib/ivy/` —
  `ca-sam-connector-framework.jar`, `ssa2ucf.jar`, `catalyst.usm.jar`, the Tuscany SDO
  jars, and several Eclipse EMF/Ecore jars (`org.eclipse.xsd.jar`, `ecore-2.2.3.jar`,
  etc. — these specific ones are plausibly recoverable since EMF is open-source, but
  confirm exact versions). These look like CA Service Operations Insight SDK
  artifacts, bundled with a CA product install, not published to any public or
  Artifactory Maven repo.
- `lib/jtds.jar`, `lib/commons-cli-1.2.jar`, `lib/portmap.jar` — referenced as
  *relative* paths under a `lib/` directory that is gitignored and was never
  committed. `portmap.jar` in particular has no obvious public Maven coordinate at
  all; may be small enough to have been hand-written or vendored from an
  unremembered source.
- `C:/BCM/code/ews/kafkaconsumer/target/kafkaconsumer-1.1.jar` — build output from a
  *different* internal Broadcom project, not this one. Find that sibling repo, or
  find out if it's published anywhere internally, or ask the team that owns it.
- The single hardest unknown: `org.eclipse.jdt.USER_LIBRARY/ca - soi` in
  `.classpath`. This is an Eclipse **User Library** — a named jar collection defined
  in the original developer's personal Eclipse workspace preferences, never stored in
  version control. Its contents are currently completely unknown. Do not guess. If
  nobody can produce this developer's Eclipse workspace metadata or a running
  deployment of this app (whose `lib/` directory would reveal the real jar set), this
  may be a genuine blocker for full compilation — say so plainly rather than
  papering over it with a best-guess substitute.

**Recommended first move**: ask around (whoever inherited this developer's
responsibilities, ops/deployment teams, anyone who might have a running instance of
this app) for either a deployed instance's `lib/` directory or a backup of the
original Eclipse workspace. That single artifact would resolve most of the "no
coordinate" and "unknown User Library contents" problems at once. Don't spend more
than 30–60 minutes trying to reverse-engineer versions before asking a human.

## Recommended sequence

1. **Phase 0** above — produce a dependency table (artifact → resolvable /
   needs-version-decision / blocked-proprietary / blocked-unknown) before writing any
   Maven config. If something is genuinely blocked, report that clearly rather than
   guessing a substitute — a wrong substitute jar compiling successfully but behaving
   differently is worse than an honest "cannot build this part yet."
2. **Write `pom.xml`**, modeled on `connaccel-3`'s (same repo, `pom.xml` at root) —
   `maven.compiler.release=17` or whatever JRE target is confirmed, same plugin
   choices where they apply (`maven-compiler-plugin:3.13.0`, `maven-jar-plugin:3.4.1`
   with `Implementation-Version` in the manifest, `maven-dependency-plugin:3.8.0`
   copying runtime deps to `target/lib`, `maven-assembly-plugin` bound to `package`
   with a `src/assembly/deploy.xml` producing a zip bundle). Only wire in
   dependencies Phase 0 actually confirmed; stub or flag the rest.
3. **Get it compiling.** Resolve the multiple-`main()` question — decide whether this
   is one launcher or several deployables — before designing CI around it.
4. **Credential scrub** (see Urgent section above) — likely worth doing early/in
   parallel rather than last, given the severity. Mirror `connaccel-3`'s approach:
   placeholder values (e.g. `<insert TAS token here>`, matching the convention already
   used in one of `connaccel-3`'s configs), not deletion, unless the user says
   otherwise — but given this repo's exposure is worse, explicitly ask the user
   whether they want the same "placeholders only" treatment or something stronger
   here, don't assume the precedent carries over unchanged.
5. **Repo hygiene** — identify unreferenced duplicate configs (`_old`, `-orig`
   suffixes, same pattern as `connaccel-3`'s `config/old/` sprawl) and ask the user
   what to do with them. Do not delete anything without asking first.
6. **CI** (`.github/workflows/ci.yml`) — build, an XML-config validator equivalent to
   `connaccel-3`'s `tools/ValidateConfigs.java` (same idea: parse every config with
   whatever XML library the app itself uses, so a pass means the app's own parser
   accepts it — not a generic XML linter), and an offline smoke test built from the
   `demo/`/`data/` sample fixtures.
7. **Weekly audit** (`.github/workflows/weekly-audit.yml`) — cold-build canary +
   dependency-update report + auto-filed issue on failure, same rationale as
   `connaccel-3`'s (a warm cache hides an expired Artifactory credential; report
   dependency updates, never auto-apply them, since there's no test suite here either
   to catch a bad bump).
8. **Release mechanics** — reusable `release.yml` + `release-ga.yml` (manual, from
   `main`) + `release-beta.yml` (manual, from a `beta/<version>` branch, version
   derived from the branch name). GitHub Releases only, no Artifactory publish. Apply
   the two bugs already found and fixed on `connaccel-3` from the start (see checklist
   below) instead of rediscovering them.
9. **`CLAUDE.md`** documenting all of the above, same structure as `connaccel-3`'s
   (Toolchain, Build & Run, Testing, CI, Releasing, Architecture).

Do all of this via PRs into `main`, never direct pushes — same as the `connaccel-3`
session did throughout.

## Mirror these decisions from connaccel-3 exactly — don't rediscover them

- `runs-on: rad-runners`, never the bare `self-hosted` label. Every self-hosted
  runner in the org carries that label, so a job lands on whichever is free — one
  early run landed on a box with no Maven installed.
- Every single `./mvnw ...` invocation needs `-s ci/settings.xml`, including
  one-off goals like `versions:set` — not just `clean package`. Missing it on
  `versions:set` was a real bug found live: Maven fell back to its default settings,
  tried resolving a plugin from Maven Central directly, and failed after 8 minutes
  hitting Central's rate limit (429).
- `ci/settings.xml` needs a `<mirrors>` entry pinning `central` → `apm-third-party` (or
  whatever the Artifactory Central-proxying repo is called here — confirm it exists on
  this org's Artifactory the same way). Without it, any artifact not in an `apm-*` repo
  falls back to `repo.maven.apache.org`, and on hosts without reliable Central egress
  that doesn't fail fast — it hangs, because Maven sets no default connect timeout.
- Generate the Maven Wrapper with `-Dtype=only-script` (no `maven-wrapper.jar`
  committed) and point `distributionUrl` at the Artifactory proxy, not
  `repo.maven.apache.org` — same reasoning as the mirror above. The ARC runner
  containers ship no Maven at all.
- `actions-brcm/upload-artifact` must be pinned to **v3**. v4+ depends on
  `@actions/artifact` v2, which throws `GHESNotSupportedError` on this GHES instance.
- For creating GitHub Releases: use `actions-brcm/github-script@v7` calling
  `github.rest.repos.createRelease` directly (confirmed to bundle a recent-enough
  octokit) rather than the unmaintained `actions-brcm/create-release`/
  `upload-release-asset` mirrors, which still declare `runs: using: node12`.
- **Critical, non-obvious bug already found and fixed on `connaccel-3`**: do NOT use
  `github.rest.repos.uploadReleaseAsset()`. Its URL template hardcodes
  `uploads.github.com` — GitHub.com's production upload host — regardless of what
  GHES instance the client is actually configured against. On real GHES, this sends
  the asset upload to the wrong server entirely with a token that's invalid there,
  producing a confusing `401 Bad credentials`. Instead, use `release.upload_url` from
  the `createRelease` response (always host-correct) and issue the POST via
  `github.request()` with that explicit URL, stripping the trailing
  `{?name,label}` URI template suffix.
- The version is never committed to `pom.xml`. A release run stamps it in with
  `versions:set -DgenerateBackupPoms=false` in the ephemeral CI checkout only; the git
  tag (created by the Release API against the exact commit built) and the GitHub
  Release are the only durable record.
- Beta branches are named `beta/<target-version>` (e.g. `beta/1.6.0`); the release
  workflow derives `<target>-beta.<run_number>` from the branch name rather than
  taking a typed input, so re-running against the same branch never collides.
- Only `actions-brcm/*` actions are permitted on this repo (confirmed same org-wide
  policy as `connaccel-3`) — GitHub-owned actions will be rejected.
- This repo's branch-protection ruleset (`main-protect-rule`, id 4471) **already has
  `required_approving_review_count: 0`** — unlike `connaccel-3`, which needed that
  fixed mid-session. No ruleset change needed here for that reason; just confirm it
  still blocks direct pushes/force-push/deletion, which it does per Phase-0 checking.
- 0 repo secrets currently exist on `connaccel-2` — will need
  `ARTIFACTORY_USW1_USERNAME`/`ARTIFACTORY_USW1_PASSWORD` granted the same way they
  were on `connaccel-3`.

## Things to ask the user rather than assume

- **Is this application still actively deployed anywhere?** Given it looks like the
  direct predecessor of `connaccel-3`/OIIntegrator, it's possible this has been fully
  superseded and the right outcome is a clean archive rather than a revived,
  actively-developed project. This materially changes scope and urgency — ask early.
- Which of the six `main()` classes is the real production entry point, and whether
  the others are meant to run as separate standalone processes.
- Whether the ~20 customer-named configs in `resources/` represent still-live
  integrations that must keep working, or historical/decommissioned ones — affects
  how aggressively they can be cleaned up versus just placeholder-scrubbed.
- What JRE the actual deployment host(s) run, before picking `maven.compiler.release`
  (same question `connaccel-3` had to answer; the answer there was 17).
- Whether "placeholders only, no deletions" (the `connaccel-3` precedent) is still the
  right call given this repo's higher-severity exposure, or whether the user wants
  something stronger (e.g. actually removing the customer-specific configs from the
  working tree, understanding that git history still retains them either way).

## Deliverable

Same shape as `connaccel-3`'s outcome: a working `mvn clean package` (or, if Phase 0
turns up a genuine blocker, a clear written report of exactly what's blocked and why,
rather than a fragile workaround), an offline smoke test, `ci.yml`, `weekly-audit.yml`,
`release.yml`/`release-ga.yml`/`release-beta.yml`, and a `CLAUDE.md` documenting all of
it — landed via PRs into `main`, never pushed directly.
