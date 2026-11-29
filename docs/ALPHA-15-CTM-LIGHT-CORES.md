# Alpha 15 — Connected Textures and Dynamic Light foundations

## Connected Textures (dev.opticore.ctm)
- CtmFace: per-face world-space right/up axes (checked: right × up = outward normal).
- ConnectedTextureMatcher: builds the 8-neighbour mask of a block face from a WorldView.
- CtmProperties: parses/validates the documented rule subset; duplicate recognized keys and empty
  values are rejected; # and ! comment lines are accepted.
- ConnectionMask: reduces masks to the 47 distinct visual cases.
- CtmRuleCatalog: bounded deterministic parser catalog with immutable snapshots and per-rule issues.
- CtmRuleRepository: client resource reload adapter discovers files under optifine/ctm and refreshes
  the catalog when resource packs reload.

Important boundary: this is rule discovery and parsing only. It does not yet resolve block selectors,
texture atlas entries, OptiFine tile numbering, or rewrite baked-quad UVs. A rule accepted by the
current parser subset is not yet rendered by Minecraft. CTM semantics and face UV orientation still
need verification against real packs and a live client.

## Dynamic Light (dev.opticore.light)
- DynamicLightScheduler: bounded source set, strongest-source falloff, per-section dirty tracking,
  budgeted drain, source cap, and thread-safe state.

Not done: reading held items/entities, converting dirty sections into chunk rebuild requests, lightmap
or mesh integration, and configuration options. No visible dynamic lighting is active in-game.

## Tests
bash scripts/run-cache-tests.sh (JDK 17). The CTM catalog tests cover deterministic ordering, rule-path
filtering, invalid/unsupported rules, unreadable and oversized resources, and bounded catalog size.
These tests exercise the Minecraft-independent catalog; the Forge resource-manager adapter is checked
by the Forge build but still needs a live resource-pack reload test.
