# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Toolchain

| | Requirement |
|---|---|
| JDK (build) | 8 or newer — any JDK that supports the `--release` compiler flag. |
| Maven | 3.6.3 or newer (`maven-dependency-plugin:3.8.0` requires it). |

`maven.compiler.release` is **8**, per customer requirement — deployment hosts run
JRE 8, so the built jar must run there unmodified. This does not mean the build
itself needs an old JDK: `--release 8` lets any modern `javac` (CI builds with 17)
emit Java-8-compatible bytecode and reject any API added after 8, so the toolchain
stays current while the output stays compatible.

Dependencies resolve from Maven Central; no private repository, VPN or credentials
are needed to build. `./mvnw` is provided for hosts without Maven.

## Build & Run

```bash
# Build: produces target/OIIntegrator-<version>.jar, target/lib/,
# and a self-contained bundle at target/OIIntegrator-<version>/ (plus .zip)
mvn clean package

# Stage the bundle straight to a deployment directory instead of target/
mvn clean package -Ddeploy.bundle.dir=/opt/OIIntegrator

# Run (from the bundle / deployment directory)
java -cp "OIIntegrator-1.5-beta2.jar:lib/*" com.broadcom.aiops.field.oiconn.OIIntegrator [config-file.yml]
```

- Default config: `./connector-config.yml` in the working directory
- Log config: `./config/log4j2.xml` must exist relative to the launch directory
- Required at launch: `./logs/`, `./logs/metrics/`, `./logs/consumers/` directories —
  the generated bundle already contains them
- `postok: false` in the OI config enables dry-run mode (no data posted to OI)

## Testing

There is **no unit test suite**. `src/test/java` holds three `main()`-based scratch
programs (`TestYaml`, `TestLog4j`, `TestDSConfig`) with no JUnit dependency, so
`mvn test` runs zero tests. Historically the project was verified only against live
data sources.

For a fast local check that needs no network, no OI tenant and no credentials:

```bash
tools/smoke-test.sh                  # build + dry-run the F5 file consumer over data/pools.csv
SKIP_BUILD=1 tools/smoke-test.sh     # reuse the existing target/ bundle
```

It exercises all four pipeline stages and fails (non-zero exit) if no data reaches the
ingestor or any `ERROR` is logged. It refuses to run against a config with `postok: true`.
The TAS JSON that *would* have been posted lands in `target/smoke-test/logs/tasingestor.log`.
This is the fastest way to reproduce a customer bug in the normalization/topology path.

To syntax-check the YAML configs with the same Jackson parser the app uses:

```bash
java -cp "target/lib/*" tools/ValidateConfigs.java config/*.yml connector-config*.yml
```

## CI

No CI workflows are included in this copy; set up your own pipeline. A minimal gate
is: `mvn clean package`, validate the configs (see Testing), then
`tools/smoke-test.sh`.

## Design Philosophy

The overarching goal is that new integrations should be controllable and modifiable primarily through YAML configuration — collector definitions, normalization rules, data-category settings, filters — rather than new Java code. Custom code is still added when a source's shape genuinely requires it (e.g. `AriaOpsConsumer`'s hand-rolled vCenter/cluster/host traversal, `F5ConfigFileConsumer`'s row-to-multiple-object transform), but even then, downstream behavior like filtering or field mapping should stay config-driven wherever feasible rather than being reimplemented in the custom code path.

## Architecture

OIIntegrator is a multi-threaded data pipeline that polls inventory/topology/metrics/alerts from external systems (REST APIs, config files) and ingests them into Broadcom OpsInsights (OI) via the TAS graph API.

**4-stage producer-consumer pipeline with blocking queues:**

```
[Consumer Threads] --(normalizeQ)--> [OINormalizer] --(processQ)--> [NormalizedInventoryProcessor] --(tasIngestQ)--> [OITASIngestor]
  poll raw data        cap=1000        apply rules      cap=1000         build TAS graph docs          cap=50           POST to OI
```

- **OIIntegrator** (`oiconn/OIIntegrator.java`) — main entry point; reads `MasterConfig`, instantiates and starts all pipeline threads
- **Consumers** extend `AConsumer` (abstract); each runs on its own thread and pushes `PolledPayload` objects onto `normalizeQ`
- **OINormalizer** (`oiconn/normalize/OINormalizer.java`) — transforms raw payloads using declarative YAML rules (field mapping, regex, format templates, value lookups); outputs `TASQPayload`
- **NormalizedInventoryProcessor** (`oiconn/NormalizedInventoryProcessor.java`) — batches into TAS graph vertices/edges (500 items/batch), outputs `TASDocument`
- **OITASIngestor** (`oiconn/OITASIngestor.java`) — POSTs `TASDocument` JSON to `/tas/graph/store`; handles OAuth token via `TASConnection`

## Key Packages

| Package | Purpose |
|---------|---------|
| `oiconn` | Core pipeline orchestration |
| `oiconn.config` | YAML config deserialization (`MasterConfig`, `ConsumerConfig`, `DataSourceConfig`) |
| `oiconn.data` | Data models: `PolledPayload`, `TASDocument`, `TASVertex`, `TASRelationship`, `DataCategory` enum |
| `oiconn.data.nass` | Metrics sub-model: `Metric`, `MetricBundle`, `MetricFactory`, `MetricRepository` |
| `oiconn.normalize` | Normalization engine and rule model (`NormalizationRule`, `FormatRule`, `Mapping`, `ValueMap`) |
| `oiconn.rest` | REST consumers and pluggable authentication (`RESTConsumer`, `IAuthenticate` and impls, pagination) |
| `oiconn.file` | File-based consumers: `FileConsumer` (abstract base), `FilePayloadConsumer`, `CSVFileConsumer`, `F5ConfigFileConsumer` |
| `oiconn.connect` | OI/TAS connectivity (`TASConnection`, `TASQuery`) |
| `datautils` | Low-level data wrappers (`JsonObject`, `WritableJsonObject`, `CsvReader`) |
| `utils` | Shared utilities, `OIUtils`, `InvalidConfigurationException` |

## Adding a New Consumer

1. Extend `AConsumer` (or `RESTConsumer` for REST sources, `FileConsumer` for file sources)
2. Implement `poll()` — wrap results in `PolledPayload` and push to `normalizeQ`
3. Register the new `ConsumerType` enum value in `ConsumerType.java`
4. Wire it up in `OIIntegrator.java` where consumers are instantiated by type
5. Add a consumer config YAML under `config/` with normalization rules for the data source

## Configuration Structure

`connector-config.yml` drives everything:
- `oiconfig:` — TAS endpoint URL, Bearer token, cohort ID, `postok` flag
- `settings:` — global TTL and batch tuning
- `consumers:` — array of consumer definitions; each points to a `configfile:` with source-specific REST URLs and normalization rules

Per-consumer config files (e.g., `config/ariaops.yml`) contain `datacategories:` sections with REST query definitions and `normalizationrules:` that map source fields to OI schema fields.

## Logging

Logs are split by pipeline stage and consumer — see `config/log4j2.xml`:
- `logs/oiconnector.log` — main application log (DEBUG, rolling)
- `logs/tasingestor.log` — full TAS JSON payloads
- `logs/consumers/invpayload-<id>.log` — raw inventory payloads per consumer
- `logs/metrics/metrics-<id>.log` — metrics data per consumer

Log level is monitored every 60 seconds and can be changed without restart.
