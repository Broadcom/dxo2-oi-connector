# Inventory Filtering — Design Plan

## Objective

Add a single, config-driven mechanism for filtering the items a consumer collects —
JSON array entries from a REST payload, or rows from a CSV file — before they become
inventory items. Immediate driver is `F5ConfigFileConsumer` (needs to filter CSV rows),
but the design generalizes to any consumer that goes through the common collection path.

No new Java code should be required to add or change a filter on an existing consumer —
only YAML.

---

## Background — what already exists today

Three overlapping, half-built filtering mechanisms already exist. None of them cover the
CSV/file case generally, and the configuration placement is inconsistent.

| Mechanism | Where wired in | Match type | Config location | Status |
|---|---|---|---|---|
| `InvFilter` / `CollectorConfig.matchFilter()` | `RESTConsumer.processInvResults()`, per `collect:` entry | Include-only, exact case-insensitive match | Filter *name+attr* in the data-source YAML's `collect:` block (e.g. `ariaops.yml`'s `vcenters` filter); filter *values* pulled from the generic top-level consumer `settings:` block in `connector-config.yml` (the "hack" referenced in requirements) | Live, used by generic REST consumers (e.g. `SpectrumConsumer`) |
| `PayloadFilter` | `MasterConfig.inputFilterMap` | Include/exclude flag, regex (`RegexFilter`, substring `find()`), JDOM/XML-configured | Never wired up — `inputFilterMap` is declared but never populated | Dead code |
| `filterattr`/`filtervals` | `FilePayloadConsumer.initialize()`/`run()` | Exact match only, single attribute | Ad hoc fields in the file consumer's `settings:` block | Live, but only used by the JSON/log `FilePayloadConsumer` path — not `CSVFileConsumer`/`F5ConfigFileConsumer` |

Key reusable fact: `JsonObject.get(path)` (in `datautils`) already resolves dot-notation
paths against an `ObjectNode`, and `CsvReader.readNextAsJson()` already turns each CSV row
into a flat `ObjectNode` keyed by column header. That means **one filter engine, driven by
`JsonObject.get()`, works unmodified for both REST JSON entries and CSV rows** — a CSV
column name is just a (non-nested) attribute path.

`AriaOpsConsumer` overrides `pollInventory()` entirely with hand-written code and does not
go through `CollectorConfig`/`InvFilter` at all — its `vcenters` setting is a separate,
unrelated hand-rolled filter. Per discussion, **ariaops is left untouched** — it's already
identified as a future candidate for its own config-driven refactor, out of scope here.

---

## Decisions

1. **Precedence**: if both an inclusion and exclusion filter are configured for the same
   category, **exclude wins**. An item is included only if it satisfies the inclusion
   filter (or no inclusion filter is configured) **and** does not match the exclusion
   filter.
2. **Relationship to the existing per-collector `InvFilter`**: kept as-is, untouched, for
   now. The new filter is an **additive** layer applied at the data-category level (see
   below), independent of the per-collector filter. For consumers where both apply (e.g.
   `SpectrumConsumer`), an item must pass both to be included. `ariaops.yml`'s custom flow
   is unaffected either way since it doesn't use the generic collection path.
3. **Value matching**: each value in a filter's value list is a **full-string regex**
   (`Pattern.matches()` against the entire attribute value), not a substring search. A
   plain literal like `HOST` still matches only `HOST` exactly; a caller who wants
   substring/contains behavior writes `.*HOST.*` explicitly. This avoids the surprising
   over-matching of the old `find()`-based `RegexFilter`.
4. **Filter shape**: `inclfilter` and `exclfilter` are each a **list of clauses**, where
   each clause is `{ attr, values }`. Within a clause, `values` are OR'd (item matches the
   clause if it matches *any* value). Across clauses in the same filter, they're AND'd
   (item matches the filter only if it matches *every* clause). This supports filtering on
   multiple attributes at once (e.g. `type` AND `region`) without inventing a second config
   shape later.
5. **Config location**: filters live under `datacategories.<category>` in the consumer's
   entry in the main `connector-config.yml` — the same place `pollinterval_mins`,
   `ttl_days`, and (for metrics) `configfile`/`polltypes` already live — **not** in the
   generic top-level consumer `settings:` block, which is where the prototype hacked it in.
6. **Granularity for multi-item payloads**: `F5ConfigFileConsumer` turns one CSV row into
   up to five items (`virtual`, `virtual-address`, `pool`, `node`, `F5Device`). For now, the
   filter operates at the **row level only** — a clause is evaluated against the raw row,
   and a failing match drops every item derived from that row together. Per-derived-type
   scoping (e.g. dropping only the `pool` item while keeping the VIP/node from the same row)
   was discussed and intentionally deferred — see "Out of scope / noted for later".
7. **`reqattrs` convenience**: rejecting a payload/row because a required attribute is
   missing or blank is common enough to deserve its own knob rather than requiring every
   config author to know the `.*\S.*` regex trick. `reqattrs` is a **sibling key** to
   `inclfilter`/`exclfilter` under `datacategories.<category>`, taking either a YAML array
   or a comma-separated string of attribute names (dot-notation supported, same as any other
   `attr`). It is pure sugar: at parse time, each name becomes an implicit `inclfilter`
   clause (`values: [ ".*\S.*" ]`) folded into the same `inclClauses` list — no new runtime
   matching logic. A blank (empty/whitespace-only) value counts as missing, matching the
   "missing or empty" motivation for this feature — this is stricter than key-presence-only.

---

## Config Schema

```yaml
consumers:
- id: f5ltm
  type: file
  active: true
  configfile: f5conf.yml
  datacategories:
    inventory:
      enabled: yes
      reqattrs: [ "VIP Name", "Server IP" ]     # or: reqattrs: "VIP Name, Server IP"
      inclfilter:
      - attr: "VIP Name"
        values: [ ".*-P-.*" ]           # only Prod-env VIPs (see F5 name pattern)
      exclfilter:
      - attr: "Pool Name"
        values: [ ".*-test-.*", ".*-decom-.*" ]
    topology:
      enabled: yes
  settings:
    inputfile: /path/to/f5export.csv
    informat: f5config
```

REST example (applies to any consumer using the generic `RESTConsumer.pollInventory()`
path, e.g. `SpectrumConsumer`):

```yaml
consumers:
- id: spectrum
  ...
  datacategories:
    inventory:
      enabled: yes
      inclfilter:
      - attr: resourceKey.resourceKind
        values: [ "VMWareAdapter Instance" ]
```

Absent `inclfilter`/`exclfilter` (the common case) means no filtering — fully backward
compatible with every existing config.

---

## Implementation Plan

### 1. New class `oiconn.config.AttrFilterClause`

One `{attr, values}` clause.

```java
public class AttrFilterClause {
    private final String attr;
    private final List<Pattern> patterns;   // compiled from "values"

    AttrFilterClause( ObjectNode clauseNode ) throws InvalidConfigurationException;

    // Programmatic constructor used to synthesize a clause from `reqattrs`
    AttrFilterClause( String attr, List<String> values ) throws InvalidConfigurationException;

    boolean matches( JsonObject data ) {
        // attr missing -> false
        // else true if any pattern.matches( attrVal ) (full-string)
    }
}
```

### 2. New class `oiconn.config.InvFilterSet`

Holds the parsed `inclfilter`/`exclfilter` clause lists for one data-category settings
block; exposes the combined include/exclude decision.

```java
public class InvFilterSet {
    private static final String REQ_ATTR_PATTERN = ".*\\S.*";  // "contains a non-whitespace char"

    private final List<AttrFilterClause> inclClauses;  // AND'd; empty/null => always true
    private final List<AttrFilterClause> exclClauses;  // AND'd; empty/null => always false

    public static InvFilterSet parse( JsonObject categorySettings ) throws InvalidConfigurationException {
        List<AttrFilterClause> inclClauses = parseClauseList( categorySettings, "inclfilter" );
        List<AttrFilterClause> exclClauses = parseClauseList( categorySettings, "exclfilter" );

        for ( String attrName : parseReqAttrs( categorySettings.getNode().get( "reqattrs" ) ) )
            inclClauses.add( new AttrFilterClause( attrName, List.of( REQ_ATTR_PATTERN ) ) );

        return new InvFilterSet( inclClauses, exclClauses );
    }

    /** Accepts a YAML array of names, or a single scalar string of comma-separated names. */
    private static List<String> parseReqAttrs( JsonNode node ) {
        List<String> names = new ArrayList<String>();
        if ( node == null )
            return names;

        if ( node instanceof ArrayNode ) {
            for ( JsonNode n : (ArrayNode) node )
                names.add( n.asText().trim() );
        }
        else {
            for ( String tok : node.asText().split( "," ) ) {
                tok = tok.trim();
                if ( !tok.isEmpty() )
                    names.add( tok );
            }
        }
        return names;
    }

    public boolean isIncluded( JsonObject data ) {
        boolean incl = inclClauses.isEmpty() || allMatch( inclClauses, data );
        boolean excl = !exclClauses.isEmpty() && allMatch( exclClauses, data );
        return incl && !excl;
    }
}
```

`reqattrs` clauses land in the same `inclClauses` list as explicit `inclfilter` entries — by
the time `isIncluded()` runs, there's no distinction between "the user wrote this clause"
and "this clause was synthesized from `reqattrs`." That's the entire point of treating it as
sugar rather than a parallel mechanism.

### 3. Wire into `DataCategoryPollConfig`

Parse the filter set once in the constructor (it already receives the category's
`ObjectNode _settings`), expose a getter:

```java
private InvFilterSet filterSet;
// in constructor: filterSet = InvFilterSet.parse( settings );
public InvFilterSet getFilterSet() { return filterSet; }
```

### 4. Apply in `RESTConsumer.processInvResults()`

Alongside the existing `coll.matchFilter( node )` check (line ~404), fetch
`config.getPollConfig( DataCategory.INVENTORY ).getFilterSet()` once per call and check
`filterSet.isIncluded( new JsonObject( (ObjectNode) node ) )`. Track a separate filtered
counter in the existing log line so the two filtering layers are distinguishable in logs.

### 5. Apply in `CSVFileConsumer.collectRows()`

This is the single collection point shared by the default `CSVFileConsumer.pollInventory()`
and by `F5ConfigFileConsumer.pollInventory()` (which calls `collectRows()` and then builds
four object types per row) — filtering here means "filter the data that is collected"
exactly as requested, before any row is turned into VIP/pool/node/etc. objects.

- Cache the `InvFilterSet` in `initialize()` (same place `normCfg`/`dpCfg` are resolved):
  `filterSet = dsConfig.getDPConfigForType( DataCategory.INVENTORY ) ... ` — actually the
  filter set now lives on `ConsumerConfig`'s `DataCategoryPollConfig`, i.e.
  `config.getPollConfig( DataCategory.INVENTORY ).getFilterSet()`.
- In `collectRows()`, skip adding a row to the returned `ArrayNode` when
  `!filterSet.isIncluded( new JsonObject( row ) )`; log a filtered-row count.

### 6. No changes needed to `F5ConfigFileConsumer`

It inherits `collectRows()` unchanged, so it gets row filtering for free once step 5 lands.

---

## Files Changed

| File | Change |
|---|---|
| `oiconn/config/AttrFilterClause.java` | New — one attr/values clause, full-string regex match; second constructor for programmatic (`reqattrs`-synthesized) clauses |
| `oiconn/config/InvFilterSet.java` | New — parses `inclfilter`/`exclfilter`/`reqattrs`, combined include decision |
| `oiconn/config/DataCategoryPollConfig.java` | Parse and expose `InvFilterSet` from category settings |
| `oiconn/rest/RESTConsumer.java` | Apply category-level filter in `processInvResults()`, alongside existing per-collector filter |
| `oiconn/file/CSVFileConsumer.java` | Apply category-level filter in `collectRows()` |
| `F5ConfigFileConsumer.java` | No change — inherits filtering via `collectRows()` |
| `InvFilter.java`, `CollectorConfig.java`, `ariaops.yml` | No change — left as-is per decision #2 |

---

## Out of scope / noted for later

- Retiring the dead `PayloadFilter` / `MasterConfig.inputFilterMap` code, and the ad hoc
  `filterattr`/`filtervals` fields in `FilePayloadConsumer` — candidates for cleanup once
  the new mechanism is proven, not part of this change.
- Refactoring `AriaOpsConsumer` onto the generic, config-driven collection path — separate
  effort per prior discussion.
- Per-derived-type (`mdrtype`-scoped) filtering for consumers like `F5ConfigFileConsumer`
  that produce multiple item types from one row — e.g. excluding only the `pool` item from
  a row while keeping its VIP/node. Discussed and deferred; row-level filtering (decision
  #6) covers the immediate need. If this comes up, the natural extension is an optional
  `mdrtype` field on a clause, checked against the specific item type being built, with
  unscoped clauses continuing to act as a row-level veto.

---

## Outstanding Questions

- [ ] Confirm a real F5 filtering use case (which column, which values) to validate the
      schema against actual data before implementing.
- [ ] Should filtered-row/item counts be logged at INFO (visible by default) or DEBUG?

---

## Tasks

- [ ] Add `AttrFilterClause` and `InvFilterSet` (`oiconn.config`), including `reqattrs`
      parsing (array or comma-separated string — check for an existing comma-list parsing
      utility before writing a new one; see decision #7)
- [ ] Wire `InvFilterSet` into `DataCategoryPollConfig`
- [ ] Apply filter in `RESTConsumer.processInvResults()`
- [ ] Apply filter in `CSVFileConsumer.collectRows()`
- [ ] Add `inclfilter`/`exclfilter`/`reqattrs` example to `connector-config.yml` for `f5ltm`
- [ ] Smoke-test: F5 CSV with an exclude filter dropping known test/decom rows
- [ ] Smoke-test: F5 CSV with `reqattrs` dropping rows missing a required column value
- [ ] Smoke-test: existing REST consumer (e.g. Spectrum) config with no filter configured — confirm unchanged behavior
