# LB-to-App Mapping

## Overview

Three additions to the existing F5 pipeline:

1. **F5Device vertices** — one per unique Device column value → oitype `LoadBalancer`
2. **App→VIP `dependson` relationships** — from a pre-existing `Application` vertex to each VIP vertex (source externalId is computed from VIP data, not a local repo lookup)
3. **LB→VIP `contains` relationships** — from the new `LoadBalancer` vertex to each of its VIPs (both endpoints are local vertices)

---

## Key Files

- `OIIntegrator/config/f5conf.yml` — drives all type/attribute mapping
- `OIIntegrator/src/main/java/.../file/F5ConfigFileConsumer.java` — CSV processing and topology

---

## externalId Conventions

All F5 vertices follow the pattern `CUSTOM:F5LTM:<oitype>:<key>`, generated automatically by the framework when oitype and id/name are set correctly.

| Vertex type | Example externalId |
|---|---|
| LoadBalancer (F5Device) | `CUSTOM:F5LTM:LoadBalancer:bigip1.corp.com` |
| F5LTMVIP (virtual) | `CUSTOM:F5LTM:F5LTMVIP:Common/P-1234-myvip` |
| F5LTMPool (pool) | `CUSTOM:F5LTM:F5LTMPool:Common/P-1234-mypool` |
| VIPaddress | `CUSTOM:F5LTM:VIPaddress:Common/10.1.2.3` |
| HOST (node) | `CUSTOM:F5LTM:HOST:myserver` |

Application vertices (pre-existing, external to this consumer):

| Vertex type | Format |
|---|---|
| Application | `CUSTOM:Application:<app_id>:<env>` e.g. `CUSTOM:Application:APP-1234:Prod` |

---

## Change 1 — `f5conf.yml`

### Add `F5Device` to `mdrtypes`

```yaml
- { typename: F5Device, keyattr: id, nameattr: name }
```

### Add normalize rule for `F5Device`

```yaml
- ruleName: devices
  matchCriteria:
  - { attr: mdrtype, oper: equals, value: F5Device }
  setattr:
    oitype: LoadBalancer
  copylist: id
  mapattr:
    hostname: name
```

`name` (= device name) is carried into `hostname` declaratively. No Java attribute derivation needed.

---

## Change 2 — `F5ConfigFileConsumer.java`: collect devices during `processRow()`

Add a fifth collection in `run()`:

```java
Map<String, ObjectNode> devices = new LinkedHashMap<String, ObjectNode>();
```

Pass it into `processRow()` and add the device block inside that method:

```java
// --- F5Device (one per unique Device name) ---
if ( device != null && !devices.containsKey( device ) ) {
    ObjectNode d = nf.objectNode();
    d.put( "id",   device );
    d.put( "name", device );
    devices.put( device, d );
}
```

In `run()`, add the enqueue call after the existing four:

```java
queued += enqueueAll( "F5Device", devices.values() );
```

---

## Change 3 — `F5ConfigFileConsumer.java`: two new loops in `pollTopology()`

### Loop A — LB→VIP `contains`

After the existing VIP-to-pool/VIPaddress loops:

```java
// Map LoadBalancer (F5Device) to its VIPs (contains)
for ( TASRepoItem repoItem : tasRepo.getItemsByMdrType( "virtual" ) ) {
    invItem = repoItem.getPolledItem();
    TASVertex vipVertex = invItem.getVertex();
    if ( vipVertex == null ) continue;

    String deviceName = invItem.getPayload().get( "Device" );
    if ( deviceName == null ) continue;

    PolledInvItem lbItem = invRepo.getItem( "F5Device", deviceName );
    if ( lbItem == null ) {
        logger.debug( "F5Device not found for: " + deviceName );
        continue;
    }
    TASVertex lbVertex = lbItem.getVertex();
    if ( lbVertex == null ) continue;

    rels.add( new TASRelationship( lbVertex, vipVertex, "contains" ) );
}
```

### Loop B — App→VIP `dependson`

```java
// Map pre-existing Application vertices to their VIPs (dependson)
for ( TASRepoItem repoItem : tasRepo.getItemsByMdrType( "virtual" ) ) {
    invItem = repoItem.getPolledItem();
    TASVertex vipVertex = invItem.getVertex();
    if ( vipVertex == null ) continue;

    String appId  = invItem.getPayload().get( "app_id" );   // APP-1234
    String appEnv = invItem.getPayload().get( "app_env" );  // Prod | Dev | OTH
    if ( appId == null || appEnv == null || "OTH".equals( appEnv ) ) continue;

    String appExternalId = "CUSTOM:Application:" + appId + ":" + appEnv;
    rels.add( new TASRelationship( appExternalId, vipVertex.getId(), "DependsOn" ) );
}
```

`TASRelationship(String, String, String)` produces the correct `sourceExternalId`/`targetExternalId`/`attributes.semantic` JSON. The Application source is a string reference to a pre-existing external vertex; no local repo lookup is needed.

---

## Relationship JSON Output Examples

**LB → VIP**
```json
{ "sourceExternalId": "CUSTOM:F5LTM:LoadBalancer:bigip1.corp.com",
  "targetExternalId": "CUSTOM:F5LTM:F5LTMVIP:Common/P-1234-myvip",
  "attributes": { "semantic": "contains" } }
```

**App → VIP**
```json
{ "sourceExternalId": "CUSTOM:Application:APP-1234:Prod",
  "targetExternalId": "CUSTOM:F5LTM:F5LTMVIP:Common/P-1234-myvip",
  "attributes": { "semantic": "DependsOn" } }
```

---

## Assumptions

- **env derivation** — `Prod`/`Dev` is derived from the env letter immediately after the `/` in the VIP name (`P`→Prod, `D`→Dev), consistent with the existing `app_env` computation. OTH VIPs are skipped for App relationships.
- **Application externalId format** — `CUSTOM:Application:<app_id>:<env>` with all colons. Application vertices are pre-existing; we emit a dangling-ref relationship that TAS resolves when the vertex exists.
- **F5 externalId** — generated automatically by the framework from product + oitype + key; both topology loops use `vertex.getId()` so no F5 externalId strings are hardcoded.

---

## Change 4 — `F5ConfigFileConsumer.java`: LB→Application relationships in `pollTopology()`

For each LoadBalancer, collect the distinct set of Application externalIds served by its VIPs, then emit one `IsUsedBy` relationship per Application.

```java
// Build device → distinct Application externalId mapping
Map<String, Set<String>> lbToApps = new LinkedHashMap<String, Set<String>>();
for ( TASRepoItem repoItem : tasRepo.getItemsByMdrType( "virtual" ) ) {
    invItem = repoItem.getPolledItem();
    String deviceName    = invItem.getPayload().get( "Device" );
    String appId         = invItem.getPayload().get( "app_id" );
    String appEnv        = invItem.getPayload().get( "app_env" );
    if ( deviceName == null || appId == null || appEnv == null || "OTH".equals( appEnv ) ) continue;
    String appExternalId = "CUSTOM:Application:" + appId + ":" + appEnv;
    Set<String> appSet   = lbToApps.get( deviceName );
    if ( appSet == null ) {
        appSet = new LinkedHashSet<String>();
        lbToApps.put( deviceName, appSet );
    }
    appSet.add( appExternalId );
}

// Emit LoadBalancer → Application (IsUsedBy)
for ( Map.Entry<String, Set<String>> entry : lbToApps.entrySet() ) {
    PolledInvItem lbItem = invRepo.getItem( "F5Device", entry.getKey() );
    if ( lbItem == null ) continue;
    TASVertex lbVertex = lbItem.getVertex();
    if ( lbVertex == null ) continue;
    for ( String appExternalId : entry.getValue() ) {
        rels.add( new TASRelationship( lbVertex.getId(), appExternalId, "IsUsedBy" ) );
    }
}
```

**Example output:**
```json
{ "sourceExternalId": "CUSTOM:F5LTM:LoadBalancer:bigip1.corp.com",
  "targetExternalId": "CUSTOM:Application:APP-1234:Prod",
  "attributes": { "semantic": "IsUsedBy" } }
```

---

## Files Changed

| File | Change |
|---|---|
| `OIIntegrator/config/f5conf.yml` | Add `F5Device` mdrtype entry + `devices` normalize rule |
| `OIIntegrator/src/main/java/.../file/F5ConfigFileConsumer.java` | Device collection in `processRow()`/`run()`; LB→VIP, App→VIP, and LB→App loops in `pollTopology()` |

---

## Tasks

- [x] Add `F5Device` mdrtype and `devices` normalize rule to `f5conf.yml`
- [x] Add `devices` map collection to `processRow()` and `run()` in `F5ConfigFileConsumer.java`
- [x] Add LB→VIP `contains` loop in `pollTopology()`
- [x] Add App→VIP `DependsOn` loop in `pollTopology()`
- [x] Add LB→App `IsUsedBy` loop in `pollTopology()`
