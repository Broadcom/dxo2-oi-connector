# Config Layer Refactoring Plan
## Background

The original design of the config layer assumed all consumers were REST-based, meaning every
data source config always had a `collect:` block (list of URL-based collectors) and a `normalize:`
block. When file-based consumers (FilePayloadConsumer, F5ConfigFileConsumer) were introduced in
v1.5, they broke this assumption: file consumers have no `collect:` block because they read data
from a file rather than polling REST URLs.

The v1.5 fix was minimal:
- Removed `collect` from `MdrDataProcessorConfig.rootFields` (no longer required).
- Added a null guard around the collector loop (`if (collectArr != null)`).

This works but leaves collector-related code (`CollectorConfig`, `getCollectors()`) in
`MdrDataProcessorConfig`, which is shared by both REST and file consumers — even though
collectors are only meaningful for REST.

## Problem

`MdrDataProcessorConfig` currently owns:
- MDR type registration (shared — both REST and file need this)
- Normalize config parsing (shared — both REST and file need this)
- Collector config parsing (REST-only — file consumers don't use this)

This means file consumers carry dead collector logic, and REST consumers share a class
with weakened validation (collect is no longer required at the class level).

## Proposed Refactoring

### Option A: Subclass MdrDataProcessorConfig (preferred)

Create a `RestDataProcessorConfig extends MdrDataProcessorConfig` that adds collector parsing,
and keep `MdrDataProcessorConfig` as the shared base with only MDR type registration and
normalize config.

```
MdrDataProcessorConfig          (base)
  - MDR type registration
  - NormalizeConfig parsing
  - getCollectors() removed / moved to subclass

RestDataProcessorConfig         (extends MdrDataProcessorConfig)
  - Collector parsing (collect: block required here)
  - getCollectors()
```

- `RestDataSourceConfig.loadConfig()` creates `RestDataProcessorConfig` for its data categories.
- `DataSourceConfig.loadConfig()` (used by file consumers) creates plain `MdrDataProcessorConfig`.
- `collect` can be made required again in `RestDataProcessorConfig.rootFields`.

### Option B: Move collector parsing into RestDataSourceConfig

Rather than subclassing `MdrDataProcessorConfig`, move `CollectorConfig` parsing entirely
into `RestDataSourceConfig.loadConfig()`, keeping `MdrDataProcessorConfig` purely for
normalize config and MDR type registration.

This is a larger change but results in a cleaner separation: `CollectorConfig` is only
ever referenced from `RestDataSourceConfig` and `RESTConsumer`.

## Files Affected

| File | Change |
|------|--------|
| `MdrDataProcessorConfig.java` | Remove collector fields/logic (Option A: move to subclass; Option B: move to RestDataSourceConfig) |
| `RestDataSourceConfig.java` | Add `RestDataProcessorConfig` creation (A) or inline collector parsing (B) |
| `DataSourceConfig.java` | Confirm it uses base `MdrDataProcessorConfig` only |
| `RESTConsumer.java` | Update `dsConfig.getDPConfigForType()` cast if needed |
| `CollectorConfig.java` | No change required |

## Validation

After refactoring:
- REST consumers (Aveva, Spectrum, AriaOps) should behave identically to today.
- File consumers (FilePayloadConsumer, F5ConfigFileConsumer) should parse configs without
  a `collect:` block cleanly, with no null guards needed in shared code.
- `collect:` should be enforced as required for REST data source configs.
