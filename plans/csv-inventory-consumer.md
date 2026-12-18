# CSV Consumer + Option B Config Refactor

## Summary

Two related changes:

1. **Option B refactor**: strip `CollectorConfig` / `getCollectors()` out of `MdrDataProcessorConfig`, move that logic entirely into `RestDataSourceConfig`. `MdrDataProcessorConfig` becomes purely MDR-type registration + `NormalizeConfig`.
2. **New `CSVInventoryConsumer`**: a `file`-type consumer in the `file` package that uses `CsvReader` to iterate rows and push a `PolledPayload` per row onto `normalizeQ`.

---

## Part 1 — Option B Refactor

### `MdrDataProcessorConfig.java`

- Remove `collectors` field, `collectorFields` constant, the collector-parsing loop, and `getCollectors()`.
- Remove the null guard (`if (collectArr != null)`); the class no longer touches `collect:` at all.
- Result: constructor only does MDR-type registration + `new NormalizeConfig(normalizeObj)`.

### `DataSourceConfig.java`

- In `loadConfig()`, remove lines 58-60 (the `coll.initFilter(consCfg)` loop over `dpCfg.getCollectors()`).
- No other changes — file consumers use this class as-is.

### `RestDataSourceConfig.java`

- Add a `Map<DataCategory, List<CollectorConfig>> collectorsByCategory` field.
- In `loadConfig()`, after `super.loadConfig()`, add a second pass over the data-category nodes to parse each `collect:` array and populate `collectorsByCategory`. Also call `coll.initFilter(consCfg)` here.
- Add `getCollectorsForCategory(DataCategory cat)` — returns `List<CollectorConfig>`.

### `RESTConsumer.java`

- In `pollInventory()` (line 291), replace:

```java
List<CollectorConfig> collectors = invPollConfig.getCollectors();
```

with:

```java
List<CollectorConfig> collectors = dsConfig.getCollectorsForCategory(DataCategory.INVENTORY);
```

- `dsConfig` is already typed as `RestDataSourceConfig` (line 41), so no cast needed.

### `CollectorConfig.java` — no changes.

---

## Part 2 — `CSVInventoryConsumer`

### New file: `CSVInventoryConsumer.java` (in `file` package)

Extends `AConsumer` directly (not `FilePayloadConsumer`, which is log/JSON-oriented).

Key behavior:

- `initialize()`: reads `inputfile` from consumer settings; gets `dsConfig` from `config.getCollectorConfig()`; reads `mdrtype` from the data-source YAML `settings:` block; loads `MdrDataProcessorConfig` for `DataCategory.INVENTORY`; gets `NormalizeConfig`.
- `run()`: opens `CsvReader` on the file; calls `readNextAsJson()` in a loop; for each `ObjectNode` calls `invRepo.addItem(mdrType, node)` to create a `PolledInvItem`; wraps it in a `PolledPayload` and offers it to `normalizeQ`.
- After all rows, optionally waits briefly then calls `pollTopology()` (consistent with other file consumers).

Constructor signature:

```java
public CSVInventoryConsumer(ConsumerConfig cfg, BlockingQueue<PolledPayload> normalizeQ)
```

### `OIIntegrator.java`

- In the `file` consumer dispatch block (lines 136-143), add a check:

```java
else if ("csv".equals(inputFormat))
    consumer = new CSVInventoryConsumer(cfg, normalizeQ);
```

### Sample YAML data-source config (e.g. `mydevices.yml`)

```yaml
id: mydevices
product: MyProduct

settings:
  mdrtype: Device

inventory:
  mdrtypes:
  - typename: Device
    keyattr: hostname
    nameattr: hostname
  normalize:
    # ... mapping rules ...
```

### Sample `connector-config.yml` consumer entry

```yaml
- id: csv-devices
  type: file
  active: true
  configfile: mydevices.yml
  datacategories:
    inventory:
      enabled: yes
  settings:
    inputfile: /path/to/devices.csv
    informat: csv
```

---

## Files Changed

| File | Change |
|------|--------|
| `MdrDataProcessorConfig.java` | Remove collector fields/logic |
| `DataSourceConfig.java` | Remove `initFilter` loop |
| `RestDataSourceConfig.java` | Add collector parsing + `getCollectorsForCategory()` |
| `RESTConsumer.java` | Call `dsConfig.getCollectorsForCategory()` instead of `invPollConfig.getCollectors()` |
| `OIIntegrator.java` | Add `csv` dispatch case |
| **NEW** `CSVInventoryConsumer.java` | New file-type consumer |

## Tasks

- [ ] Strip collector fields/logic from `MdrDataProcessorConfig.java`
- [ ] Remove `initFilter` collector loop from `DataSourceConfig.loadConfig()`
- [ ] Add `collectorsByCategory` map and `getCollectorsForCategory()` to `RestDataSourceConfig.java`
- [ ] Update `RESTConsumer.pollInventory()` to call `dsConfig.getCollectorsForCategory()`
- [ ] Create `CSVInventoryConsumer.java` in the `file` package
- [ ] Add `csv` dispatch case in `OIIntegrator.java`
