# F5ConfigFileConsumer Refactor — CSV-Based Approach

## Objective

Refactor `F5ConfigFileConsumer` to consume F5 inventory data from a CSV file rather than
parsing raw F5 config-file syntax.  The refactored consumer uses `CsvReader` directly
(the same `AConsumer`-extends pattern as `CSVInventoryConsumer`) and builds four F5
inventory object types from the de-normalized CSV rows before passing them through the
existing OINormalizer pipeline.  `CSVInventoryConsumer` is left untouched.

---

## Background

### Existing classes involved

| Class | Role |
|---|---|
| `FilePayloadConsumer` | Base class for log/JSON file consumers — not used by the refactored F5 consumer |
| `F5ConfigFileConsumer` | Current consumer: parses F5 proprietary block syntax; to be rewritten |
| `CSVInventoryConsumer` | New (untested) generic CSV consumer; kept as-is, used as a design reference |
| `CsvReader` | Utility that reads a CSV header row then returns each data row as an `ObjectNode` |

### Why not subclass `CSVInventoryConsumer`?

`CSVInventoryConsumer` assumes a single `mdrtype` for the whole file with no
de-duplication.  The F5 CSV requires four `mdrtype`s, de-duplication of VIPs/pools/
virtual-addresses, and member accumulation on pools.  The two consumers share `CsvReader`
usage but diverge almost everywhere else, making inheritance more burden than benefit.

---

## New Requirements

- The upstream data source has changed from raw F5 `.conf` files to a tabular CSV export.
- The CSV is **de-normalised**: each row represents one pool→member relationship, so the
  same VIP and pool name appear on multiple rows (one per pool member).
- We create **four F5 inventory object types** from a single CSV file:

  | Source `mdrtype` | OI type (via f5conf.yml) | Key source column(s) |
  |---|---|---|
  | `virtual` | F5LTMVIP | VIP Name |
  | `virtual-address` | VIPaddress | VIP Destination |
  | `pool` | F5LTMPool | Pool Name |
  | `node` | HOST | Pool Members + Server IP |

- `f5conf.yml` normalization rules stay as the mapping layer (may need minor additions for
  new port fields — ask before changing anything else).
- `pollTopology()` relationship-building is preserved unchanged.

---

## CSV File Structure

Column headers (exactly as they appear in the file):

| # | Column Header | Description |
|---|---|---|
| 1 | `VIP Name` | Full VIP path: `<partition>/<env>-<num>-<vip-name>` |
| 2 | `VIP Destination` | Destination path: `<partition>/<ip-address>` |
| 3 | `VIP Port` | Port (numeric or named, e.g. `http`, `https`) |
| 4 | `Pool Name` | Full pool path: `<partition>/<env>-<num>-<pool-name>` |
| 5 | `Pool Members` | Node name or IP address (pool member identity) |
| 6 | `Server IP` | IP address of the pool member node |
| 7 | `Server Port` | Port of the pool member (numeric or named) |

### De-duplication rules

- **VIPs** (`virtual`): one entry per unique `VIP Name`.
- **Virtual addresses** (`virtual-address`): one entry per unique `VIP Destination`.
- **Pools** (`pool`): one entry per unique `Pool Name`; pool members are accumulated
  across rows — no duplicate members within the same pool.
- **Nodes** (`node`): NOT de-duplicated across pools.  If the same host is a member of
  two different pools, two separate `node` inventory items are created.

---

## Implementation Plan

### 1. Rewrite `F5ConfigFileConsumer.java`

Replace the current class body entirely.  New structure:

```
extends AConsumer  (same as CSVInventoryConsumer)
```

#### `initialize()`

- Read `inputfile` from consumer settings.
- Validate file exists.
- Load `dsConfig` via `config.getCollectorConfig()`.
- Load `MdrDataProcessorConfig` for `DataCategory.INVENTORY`.
- Get `NormalizeConfig`.

#### `run()` — CSV processing loop

Open `CsvReader` on the file.  For each row:

1. **Parse VIP Name** using regex `^(.*?)/([A-Z])-(\d+)-(.+)$`:
   - `partition` = group 1
   - `app_env` = group 2 (`P`→`Prod`, `D`→`Dev`, `Q`→`OTH`)
   - `app_id` = `"APP-"` + group 3
   - `name` = everything after partition (i.e. `D-123-myvip`)
   - `id` = full VIP Name string

2. **Parse VIP Destination** using regex `^(.*?)/(.+)$`:
   - `partition` = group 1 (may differ from VIP partition)
   - `address` (IP) = group 2
   - `id` = full VIP Destination string

3. **Convert VIP Port** — see port conversion table below.

4. **Parse Pool Name** — same regex as VIP Name: `^(.*?)/([A-Z])-(\d+)-(.+)$`

5. **Build in-memory maps** (keyed by `id`):
   - `virtuals: Map<String, ObjectNode>` — add entry only if `VIP Name` not yet seen;
     set `pool` attribute = `Pool Name` (needed by `pollTopology()`).
   - `virtualAddresses: Map<String, ObjectNode>` — add entry only if `VIP Destination`
     not yet seen; include `port` (converted VIP Port).
   - `pools: Map<String, ObjectNode>` — add entry if `Pool Name` not yet seen; on every
     row add `Pool Members` value as a key in the pool's `members` sub-`ObjectNode`
     (skip if key already present).
   - `nodes: List<ObjectNode>` — always add one node per row (de-dup is only within a
     pool, handled by the members map above; separate pools may reference the same host).
     Node attributes: `id`/`name` = `Pool Members` value, `address` = `Server IP`,
     `port` = converted `Server Port`.

6. After all rows: enqueue `PolledPayload` for every object in all four collections.
   Use the same queue-offer-with-backpressure pattern as `CSVInventoryConsumer`.

7. Sleep 5 s then call `pollTopology()` if topology category is enabled.

#### `pollTopology()`

Copy from the existing `F5ConfigFileConsumer` verbatim — no changes required provided
the object attributes above are built correctly:

- Pools need a `members` `ObjectNode` sub-field with member names as keys.
- Virtuals need a `pool` string attribute (full Pool Name used as the inventory key).
- Virtuals need a `destination` string attribute (full VIP Destination path).
- Virtual-address `id` must equal the `destination` value on the virtual object.

#### Port conversion helper

```java
private static final Map<String, String> WELL_KNOWN_PORTS = Map.of(
    "http",  "80",
    "https", "443",
    "snmp",  "162",
    "ftp",   "21",
    "ssh",   "22",
    "telnet","23",
    "smtp",  "25",
    "dns",   "53"
);

private String resolvePort( String raw ) {
    if ( raw == null || raw.isBlank() ) return null;
    return WELL_KNOWN_PORTS.getOrDefault( raw.toLowerCase(), raw );
}
```

#### `getSettings()`

```java
@Override
public JsonObject getSettings() { return config.getSettings(); }
```

---

### 2. Update `f5conf.yml`

Add `port` to the `copylist` for the `vipaddr` (virtual-address) and `nodes` rules.
**Ask for confirmation before making any other changes to this file.**

```yaml
# vipaddr rule — add port to copylist
copylist: id, partition, port

# nodes rule — add port to copylist
copylist: id, partition, port

# vips rule — remove description from copylist
copylist: id,app_id,app_env,destination,partition,ipAddress
```

---

### 3. Update `connector-config.yml`

Add an F5 consumer entry.  No entry currently exists.

```yaml
- id: f5ltm
  type: file
  active: true
  configfile: f5conf.yml
  datacategories:
    inventory:
      enabled: yes
    topology:
      enabled: yes
  settings:
    inputfile: /path/to/f5export.csv
    informat: f5config
```

`informat: f5config` preserves the existing `OIIntegrator.java` dispatch — no change
needed there.

---

## Files Changed

| File | Change |
|---|---|
| `F5ConfigFileConsumer.java` | Full rewrite — extends `AConsumer`, reads CSV, builds 4 object types |
| `f5conf.yml` | Add `port` to `copylist` in `vipaddr` and `nodes` rules |
| `connector-config.yml` | Add `f5ltm` consumer entry |
| `OIIntegrator.java` | No change |
| `CSVInventoryConsumer.java` | No change |

---

## Outstanding Questions

- [x] Which implementation option — rewrite F5ConfigFileConsumer using CsvReader directly (agreed)
- [x] Topology logic — keep `pollTopology()` as-is
- [x] Single CSV file per run — directory scanning not needed.  Future enhancement: retrieve the CSV via REST call rather than reading a local file.
- [x] Derived attributes (app_id, app_env, partition) — computed from column parsing
- [x] Port fields — add to `f5conf.yml` normalize rules for `virtual-address` and `node`
- [x] `description` field — remove from the `virtual` rule `copylist` in `f5conf.yml` (no source column in the CSV).

---

## Tasks

- [ ] Rewrite `F5ConfigFileConsumer.java` — `initialize()`, `run()`, port helper, `pollTopology()` copy
- [ ] Update `f5conf.yml` — add `port` to `vipaddr` and `nodes` `copylist`
- [ ] Add F5 consumer entry to `connector-config.yml`
- [ ] Smoke-test with a sample CSV — verify all four object types created and queued
- [ ] Verify `pollTopology()` fires and produces correct relationships
