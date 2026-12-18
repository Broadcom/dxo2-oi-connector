# OIIntegrator — Troubleshooting Guide

**Product**: OIIntegrator  
**Version**: 1.5  
**Author**: Broadcom Field Engineering  
**Date**: June 2026

---

## Table of Contents

1. [Overview](#1-overview)
2. [Log File Reference](#2-log-file-reference)
3. [Application Startup Failures](#3-application-startup-failures)
4. [Cannot Connect to OpsInsights (TAS Endpoint)](#4-cannot-connect-to-opsinsights-tas-endpoint)
5. [Consumer Initialization or Polling Failures](#5-consumer-initialization-or-polling-failures)
6. [Inventory Not Appearing in OI](#6-inventory-not-appearing-in-oi)
7. [Normalization Issues](#7-normalization-issues)
8. [REST API Errors from Data Source](#8-rest-api-errors-from-data-source)
9. [Metric Data Not Flowing](#9-metric-data-not-flowing)
10. [Log File Is Empty or Not Written](#10-log-file-is-empty-or-not-written)
11. [Adjusting Log Verbosity](#11-adjusting-log-verbosity)
12. [Quick Reference Tables](#12-quick-reference-tables)

---

## 1. Overview

OIIntegrator is a multi-threaded Java application that polls inventory, topology, alert, and metric data from external systems (REST APIs, configuration files) and ingests it into Broadcom OpsInsights via the TAS graph API.

The processing pipeline has four main stages, each running as a separate thread:

```
[Consumer Threads]  →  [OINormalizer]  →  [NormalizedInventoryProcessor]  →  [OITASIngestor]
 (poll data)           (apply rules)       (build TAS documents)              (POST to OI)
```

Each stage has its own logging output. Understanding which log covers which stage is the fastest way to isolate a problem.

---

## 2. Log File Reference

All log paths are relative to the **working directory** from which OIIntegrator is launched.
The logging configuration is defined in `config/log4j2.xml`.

### 2.1 Main Application Log

| Property | Value |
|----------|-------|
| **File** | `logs/oiconnector.log` |
| **Rolled files** | `logs/oiconnector-1.log`, `logs/oiconnector-2.log`, … (up to 10) |
| **Roll policy** | Size-based: rolls at 20 MB |
| **Log level** | DEBUG (for all `com.broadcom.*` classes) |

**When to check**: Always. This is the primary diagnostic log and captures output from all components — startup, consumers, normalizer, inventory processor, and TAS ingestor.

**Log entry format**:
```
YYYY-MM-DD HH:mm:ss.SSS [LEVEL] [ThreadName] [ClassName] - Message
```

Example:
```
2026-06-02 08:15:43.210 [INFO] [Consumer ariaops] [rest.RESTConsumer] - Polling inventory
2026-06-02 08:15:44.001 [ERROR] [Consumer ariaops] [rest.RESTConsumer] - Error in REST request, statusline = HTTP/1.1 401 Unauthorized
```

> **Tip**: The `[ThreadName]` field makes it easy to filter log output for a specific consumer. Consumer threads are named `Consumer <consumerid>`, where `<consumerid>` matches the `id:` field in `connector-config.yml`.

---

### 2.2 TAS Ingestor Log

| Property | Value |
|----------|-------|
| **File** | `logs/tasingestor.log` |
| **Rolled files** | `logs/tasingestor-1.log`, `logs/tasingestor-2.log`, … (up to 20) |
| **Roll policy** | Size-based: rolls at 20 MB |

**When to check**: When data is collected but not showing up in OI, or to confirm what JSON payloads are being submitted to the TAS graph store endpoint.

This log contains the full JSON body of every document bundle (vertices + edges) that the ingestor attempts to POST to OI. It is useful for verifying the exact payload structure and for reproducing failed submissions manually.

---

### 2.3 Per-Consumer Inventory Payload Logs

| Property | Value |
|----------|-------|
| **File** | `logs/consumers/invpayload-<consumerid>.log` |
| **Rolled files** | `logs/invpayload-<consumerid>-1.log`, … (up to 20) |
| **Roll policy** | Size-based: rolls at 20 MB |

**When to check**: When specific inventory items are missing from OI. These logs contain the raw normalized payload for each item before it is bundled into a TAS document.

---

### 2.4 Per-Consumer Metrics Logs

| Property | Value |
|----------|-------|
| **File** | `logs/metrics/metrics-<consumerid>.log` |
| **Rolled files** | `logs/metrics/metrics-<consumerid>-YYYY-MM-DD-1.log`, … (up to 10) |
| **Roll policy** | Daily and size-based (50 MB) |

**When to check**: When metric time-series data is not flowing for a specific consumer.

---

### 2.5 Per-Consumer Metric Registration Logs

| Property | Value |
|----------|-------|
| **File** | `logs/metricmeta-<consumerid>.log` |
| **Rolled files** | `logs/metricmeta-<consumerid>-1.log`, … (up to 10) |
| **Roll policy** | Size-based: rolls at 20 MB |

**When to check**: When metrics appear in the raw polling data but are not registered (visible as metric definitions) in OI. This log captures the metric registration payloads.

---

## 3. Application Startup Failures

**Symptom**: The process exits immediately or within a few seconds of launch, before any polling begins.

**Where to look**: `logs/oiconnector.log` and the console (stdout).

> **Note**: Log entries written before log4j2 is fully initialized (very early startup errors) will only appear on the console (stdout), not in the log file. Always check console output first if the log file is empty or absent.

### Key Error Messages

| Message | Meaning |
|---------|---------|
| `"Error loading/parsing config <message>"` | The main YAML configuration file (`connector-config.yml`, or a file passed as a command-line argument) could not be read or parsed. |
| `"No 'consumers' found - nothing to do"` | The `consumers:` section is missing from the main config. |
| `"Error loading data source configuration <message>"` | A consumer's data source config file (e.g., `ariaops.yml`) could not be loaded or parsed. |
| `"Unable to establish connection to OI"` | The TAS endpoint connectivity test failed at startup. The connector will exit if this check fails. |
| `"Error initializing connector"` | A general initialization failure; look at the lines immediately before this for the specific cause. |

### Checklist

1. Verify the config file specified (default: `connector-config.yml`) exists in the working directory.
2. Check for YAML syntax errors — indentation errors and mismatched colons are common.
3. Confirm all `configfile:` references within each consumer block point to files that exist in the `config/` directory.
4. Ensure `oiconfig.tasEndpoint` is reachable from the host running OIIntegrator (network connectivity, firewall rules).
5. Confirm `oiconfig.tasToken` is a valid, non-expired Bearer token.

---

## 4. Cannot Connect to OpsInsights (TAS Endpoint)

**Symptom**: Consumers collect data, but nothing appears in OI. The application may log connectivity errors.

**Where to look**: `logs/oiconnector.log`

### Key Error Messages

| Message | Meaning |
|---------|---------|
| `"Unable to establish connection to OI - skipping ingestion temporarily"` | Connectivity test to the TAS API endpoint failed. |
| `"TAS post failed, status = <response>"` | An HTTP POST to `/tas/graph/store` returned an error. The response body (which may contain more detail) is included. |
| `"Posting to OI not enabled"` | `postok: false` is set in `oiconfig:` — data is processed but deliberately not posted. This is the expected behavior in test/dry-run mode. |
| `"Error connecting to <url> <exception>"` | A low-level network error (DNS resolution failure, connection refused, timeout). |
| `"TAS Query failed, status = <code>"` | A TAS graph query returned a non-2xx HTTP status. |

### Checklist

1. **Check `postok` setting**: In `connector-config.yml`, confirm `oiconfig.postok: true`. If `postok: false`, data will be collected and logged but never posted to OI. This is intentional for testing.
2. **Verify endpoint URL**: `oiconfig.tasEndpoint` must be the full base URL, e.g., `https://apmgw.dxi-na1.saas.broadcom.com`.
3. **Check token validity**: Bearer tokens expire. Generate and paste a new token if a 401 Unauthorized status is logged.
4. **Proxy configuration**: If outbound HTTPS traffic requires a proxy, set the proxy host and port in the `settings:` section of `connector-config.yml` or via JVM system properties.
5. **TLS/certificate issues**: RESTConsumer connections to data sources use a "trust all certificates" mode to handle self-signed certs. The TAS connection does not — ensure the OI endpoint's TLS certificate is trusted by the JVM's trust store.

---

## 5. Consumer Initialization or Polling Failures

**Symptom**: A specific consumer does not produce data, or the log shows it terminated early.

**Where to look**: `logs/oiconnector.log`, filtered on thread name `Consumer <consumerid>`.

### Key Error Messages

| Message | Meaning |
|---------|---------|
| `"Consumer <id> not active - skipping"` | The consumer has `active: false` in the config. Not an error; it is intentionally disabled. |
| `"Error during initialization - terminating consumer"` | Consumer setup failed. Look at the lines immediately before this message for the specific error. |
| `"'endpoint' and one of 'login.uri' and 'login.token' are required"` | The consumer block in `connector-config.yml` is missing mandatory fields. |
| `"Authenticated: false"` | Login to the data source failed. |
| `"Error loading metric polling config: <message>"` | The metric configuration file referenced in the consumer's `settings.configfile` could not be loaded. |
| `"Missing 'configfile' in metrics configuration"` | No `configfile:` entry under the `metrics:` data category settings. |
| `"Inventory poll config not found - stopping consumer"` | The `datacategories.inventory:` section is absent from the consumer config block. |
| `"Unchecked exception polling inventory: <message>"` | An unexpected runtime error during an inventory poll cycle. A full stack trace follows. |

### Checklist

1. Confirm the consumer's `active:` field is `true`.
2. Verify `endpoint:`, `login.user:`, `login.pw:` (or `login.token:`) are correctly set for the data source.
3. Confirm the `configfile:` referenced in the consumer block exists and is valid YAML.
4. For REST consumers, test the endpoint URL and credentials independently (e.g., using curl or Postman) to rule out data source issues.

---

## 6. Inventory Not Appearing in OI

**Symptom**: Consumers run without errors, but inventory items are missing or incomplete in OI.

**Where to look**: `logs/oiconnector.log` and `logs/tasingestor.log`.

### Key Log Messages — Collection Phase

| Message | Meaning |
|---------|---------|
| `"X total results processed, Y pages"` | Shows how many items were received from the data source. If X is 0, the source returned no data. |
| `"No results returned from '<urlId>'"` | The REST API call returned no data for the configured URL. |
| `"Result attribute <attr> not found"` | The `resultsattr:` path configured in the data source YAML doesn't match the API response structure. |
| `"Url '<urlId>' not found"` | A collector references a URL ID that is not defined in the data source config. |
| `"Error resolving tokens in url: <url>"` | A `{variable}` placeholder in a URL template could not be resolved from settings or loop data. |
| `"Stopping at maxRecs = <n>"` | The `maxrecs:` setting is limiting results to N items. Increase or remove it if this is unexpected. |

### Key Log Messages — Normalization and Ingestion Phase

| Message | Meaning |
|---------|---------|
| `"Required attributes '<list>' missing from normalized payload"` | One or more fields declared as required in the normalizer rules were empty after applying transforms. The item is **dropped** and will not appear in OI. |
| `"Incomplete format evaluation for '<attr>'"` | A `format:` expression referenced an attribute not found in the payload; the attribute is not set. |
| `"Publishing batch containing X vertices and Y edges"` | A batch is being sent to OI — confirms ingestion is running. |
| `"Publish to OI complete"` | The POST to OI succeeded. |
| `"TAS post failed, status = ..."` | The POST to OI failed. Check the status code and response for details. |
| `"Posting to OI not enabled"` | `postok: false` — data is not being posted. |
| `"Waiting for processor queue"` (repeated) | The normalization or ingestion pipeline is backed up. May indicate a slow OI endpoint or large data volumes. |

### Checklist

1. Search `oiconnector.log` for `WARN` and `ERROR` level entries from the normalizer thread (named `OINormalizer`) to find dropped items.
2. Confirm `postok: true` in `oiconfig:`.
3. Verify `resultsattr:` in the data source config matches the actual JSON field name in the API response. Add `TRACE`-level logging to see the full raw response.
4. Check whether `maxrecs:` is set to an unexpectedly low value.

---

## 7. Normalization Issues

**Symptom**: Items appear in OI but field values are wrong, missing, or default to type names instead of friendly values.

**Where to look**: `logs/oiconnector.log` (filter on thread `OINormalizer`).

### Key Log Messages

| Message | Meaning |
|---------|---------|
| `"Required attributes '<list>' missing from normalized payload"` | Listed fields are declared required in the normalization rules but were not populated. Item is dropped. |
| `"Incomplete format evaluation for '<attr>': '<result>'"` | A `format:` expression had unresolved tokens, shown as `<'tokenname'> not found` in the result. |
| `"getVarSubst: Unable to resolve attribute '<name>'"` | An attribute referenced in a `format:` or `mapattr:` rule is not present in the source payload. |
| `"Value '<val>' does not match pattern ..."` | A `mapattr:` regex pattern did not match the source data; the destination attribute is not set. |
| `"Unchecked exception performing normalization of <name>"` | An unexpected error; full stack trace follows. |

### Checklist

1. Enable `TRACE` logging (see [Section 11](#11-adjusting-log-verbosity)) to see each normalization step and the full payload before and after transforms.
2. Verify attribute names in `copylist:`, `mapattr:`, and `format:` rules exactly match the field names returned by the data source API (case-sensitive).
3. Check that all `required:` attributes are reachable through the configured transform rules.

---

## 8. REST API Errors from Data Source

**Symptom**: Consumer polls log HTTP errors when calling the data source.

**Where to look**: `logs/oiconnector.log` (filter on thread `Consumer <consumerid>`).

### Key Log Messages

| Message | Meaning |
|---------|---------|
| `"Error in REST request, statusline = HTTP/1.1 4xx/5xx ..."` | The data source returned an HTTP error. Common codes: 401 (token expired), 403 (insufficient permissions), 404 (wrong URL), 500 (data source error). |
| `"REST request failure <exception message>"` | A network-level error: connection refused, timeout, DNS failure. |
| `"Error parsing XML response <message>"` | The data source returned malformed XML (relevant for XML-format consumers such as Spectrum). |
| `"Error resolving tokens in url: <url with placeholder>"` | A URL template variable could not be resolved. |

### Common HTTP Status Codes and Their Typical Causes

| HTTP Status | Likely Cause |
|-------------|--------------|
| 401 Unauthorized | Credentials are wrong or the session token has expired. |
| 403 Forbidden | The account used for authentication lacks the required permissions. |
| 404 Not Found | The API URL path is incorrect; check the `url:` entries in the data source config. |
| 429 Too Many Requests | The data source is rate-limiting requests. Increase the poll interval. |
| 500 / 503 | The data source itself has an error or is unavailable. |

---

## 9. Metric Data Not Flowing

**Symptom**: Inventory appears in OI but metric values are absent or not being registered.

**Where to look**:
- `logs/oiconnector.log` — for configuration and polling errors
- `logs/metrics/metrics-<consumerid>.log` — for raw metric data
- `logs/metricmeta-<consumerid>.log` — for metric registration payloads

### Key Log Messages (in `oiconnector.log`)

| Message | Meaning |
|---------|---------|
| `"Error loading metric polling config: <message>"` | The metric config file cannot be loaded. |
| `"Missing 'configfile' in metrics configuration"` | No metric config file is specified under `datacategories.metrics.settings`. |
| `"No metric poll config found for type"` | The metric config file does not define polling config for one of the inventory types. |
| `"X total items, Y need registration, Z missing vertex"` | Summary of metric registration. Items with `missing vertex` have not yet been resolved in TAS and cannot have metrics registered. |
| `"Polling Metrics..."` | Metric poll cycle has started. |

### Checklist

1. Confirm `datacategories.metrics.enabled: yes` in the consumer block.
2. Verify `settings.configfile:` points to a valid metric config YAML.
3. If `missing vertex` count is high, the inventory poll may not have completed or OI may not have resolved the vertex — allow a full poll cycle to complete before expecting metric data.
4. Check that the consumer's `settings.postdata: true` is set (or not explicitly set to `false`) to allow metric posting.

---

## 10. Log File Is Empty or Not Written

**Symptom**: The `logs/` directory is empty, or log output only appears on the console.

### Possible Causes and Fixes

| Cause | Fix |
|-------|-----|
| OIIntegrator is not being launched from the correct working directory | The log config path is hardcoded as `./config/log4j2.xml`. Launch the application from the OIIntegrator installation directory, not from a different location. |
| The `logs/` directory does not exist | Create the `logs/` and `logs/metrics/` and `logs/consumers/` subdirectories manually before first run. |
| Insufficient write permissions | Confirm the OS user running OIIntegrator has write access to the `logs/` directory. |
| `config/log4j2.xml` is missing or malformed | Restore the file from a backup. Any logging before log4j2 initializes will go to stdout only. |

---

## 11. Adjusting Log Verbosity

The default log level for all OIIntegrator classes (`com.broadcom.*`) is `DEBUG`.

To enable full `TRACE` logging (which includes HTTP request/response details and full payload contents), edit `config/log4j2.xml` and change:

```xml
<Logger name="com.broadcom" level="DEBUG" additivity="false">
```

to:

```xml
<Logger name="com.broadcom" level="TRACE" additivity="false">
```

To enable `TRACE` only for the REST connection layer (to see full HTTP headers and responses without flooding other logs):

```xml
<Logger name="com.broadcom.aiops.field.oiconn.rest.RESTConnection" level="TRACE" additivity="false">
    <AppenderRef ref="stdout" />
    <AppenderRef ref="mainlog" />
</Logger>
```

> **Note**: The log configuration file is monitored for changes every 60 seconds (`monitorInterval="60"` in `log4j2.xml`). A restart is not required for level changes to take effect.

> **Warning**: `TRACE` logging can produce very large log files quickly, especially if inventory datasets are large. Revert to `DEBUG` or `INFO` once troubleshooting is complete.

---

## 12. Quick Reference Tables

### 12.1 Symptom → Log File Mapping

| Symptom | Primary Log File | Secondary Log File |
|---------|-----------------|-------------------|
| Application won't start | `logs/oiconnector.log`, console | — |
| Cannot reach OI endpoint | `logs/oiconnector.log` | — |
| Consumer not running | `logs/oiconnector.log` | — |
| No inventory data in OI | `logs/oiconnector.log` | `logs/tasingestor.log` |
| Specific inventory items missing | `logs/oiconnector.log` | `logs/consumers/invpayload-<id>.log` |
| Field values wrong in OI | `logs/oiconnector.log` | — |
| HTTP errors from data source | `logs/oiconnector.log` | — |
| Metric data missing | `logs/oiconnector.log` | `logs/metrics/metrics-<id>.log` |
| Metrics not registered | `logs/metricmeta-<id>.log` | `logs/oiconnector.log` |

### 12.2 Key Search Terms by Problem Area

| Problem Area | Search Term in Log |
|-------------|-------------------|
| Config loading | `"Error loading"`, `"InvalidConfiguration"` |
| OI connectivity | `"Unable to establish connection"`, `"TAS post failed"` |
| Authentication | `"Authenticated: false"`, `"401"` |
| Missing inventory | `"No results returned"`, `"Required attributes"` |
| Normalization | `"normalization"`, `"format evaluation"`, `"getVarSubst"` |
| Ingestion pipeline | `"Publishing batch"`, `"Publish to OI"` |
| REST errors | `"Error in REST request"`, `"statusline"`, `"REST request failure"` |
| Metric polling | `"Polling Metrics"`, `"Error loading metric"`, `"missing vertex"` |

### 12.3 All Log Files at a Glance

| Log File | Contents | Rolls At |
|----------|----------|----------|
| `logs/oiconnector.log` | Main application log — all components | 20 MB (10 files) |
| `logs/tasingestor.log` | Full JSON payloads posted to OI | 20 MB (20 files) |
| `logs/consumers/invpayload-<id>.log` | Raw normalized inventory per consumer | 20 MB (20 files) |
| `logs/metrics/metrics-<id>.log` | Metric time-series data per consumer | Daily + 50 MB (10 files) |
| `logs/metricmeta-<id>.log` | Metric registration payloads per consumer | 20 MB (10 files) |

---

## Converting This Document to PDF

This document is written in Markdown for easy maintenance and version control. To produce a professionally formatted PDF for distribution, the following options are recommended:

**Option 1 — Pandoc (recommended)**

Pandoc is a free, open-source document converter available at [pandoc.org](https://pandoc.org). It requires a LaTeX distribution (e.g., MiKTeX on Windows) for PDF output.

```bash
pandoc troubleshooting-guide.md -o troubleshooting-guide.pdf \
  --pdf-engine=xelatex \
  -V geometry:margin=1in \
  -V fontsize=11pt \
  --toc
```

**Option 2 — Visual Studio Code**

Install the [Markdown PDF](https://marketplace.visualstudio.com/items?itemName=yzane.markdown-pdf) extension, then right-click the `.md` file and select **Markdown PDF: Export (pdf)**.

**Option 3 — Browser Print**

Open the Markdown file in a browser (or via GitHub / a Markdown viewer), then use **File → Print → Save as PDF**.

---

*End of Document*
