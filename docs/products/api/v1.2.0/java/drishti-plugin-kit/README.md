<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti API. Proprietary: see LICENSE. -->
# drishti-plugin-kit

**Implementation kit, outside the 1.0 promise.** The versioned helpers a plugin or connector author can use without depending on the framework. They may
change in any release; the frozen contract is `drishti-plugin-api`.

| Class | What it is |
|---|---|
| `HitIndex` | the in-memory type-ahead index of a source's entity ids |
| `DatedHitIndex`, `DaySegment`, `DayIndexSettings` | the per-day index with its disk tier and its settings; `DatedHitIndex` implements the contract's `TypeAheadIndex` |
| `Roots`, `DataDir`, `ChannelIo`, `FileReplace` | what the day index needs and every plugin shares: the install, site, config and data folders and the write guard (`Roots`, `DataDir`); pooled channel reads and writes (`ChannelIo`); the guarded atomic file replace (`FileReplace`) |
| `DrishtiTools` | Drishti's names handed to Drishti Tools: the settings file, TLS material, the outbound proxy, the load guard |

Package `com.ash.drishtiplatform.api.pluginkit`. Dependencies: the JDK, `drishti-plugin-api`, `tools-settings`, `tools-net`, `tools-time`, `tools-files`. No framework
artefact (the pom's enforcer rule bans them). Import `drishti-api-bom` and name the artefact without a version.
