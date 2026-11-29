# Alpha 15 — Connected Textures and Dynamic Light cores (logic only)

Two Minecraft-independent cores with dependency-free tests. **Neither is connected to the game yet.**

## Connected Textures (dev.opticore.ctm)
- CtmFace: per-face world-space right/up axes (checked: right × up = outward normal).
- ConnectedTextureMatcher: builds the 8-neighbour mask of a block face from a WorldView
  (same texture group connects; a neighbour whose front face is covered by an opaque block does not).
- CtmProperties: parses/validates a pack's CTM rule text (method, tiles incl. ranges, matchBlocks,
  matchTiles, faces, connect) with bounds on size; duplicate recognized keys and empty values are
  rejected rather than silently taking the last value. Lines beginning with # or ! are comments.
- ConnectionMask: reduces masks to the 47 distinct visual cases (verified by test: exactly 47).

Not done: reading rule files from resource packs (file discovery), texture/atlas lookup, baked-quad UV
remapping, mapping our class index to OptiFine's tile numbering, any BlockGetter adapter, or any config.
Whether the UP/DOWN "up" axis matches vanilla UV orientation is unverified. Rule semantics have not
been checked against real packs or OptiFine itself.

## Dynamic Light (dev.opticore.light)
- DynamicLightScheduler: bounded source set, strongest-source light falloff, per-section dirty
  tracking (≤27 sections per source), budgeted drain, source cap, thread-safe.

Not done: reading held items/entities, converting dirty sections into chunk rebuild requests, lightmap/mesh
integration, config options. No visible lighting exists in-game from this change.

## Tests
bash scripts/run-cache-tests.sh (JDK 17). Added parser hardening checks for duplicate keys, empty values,
bang-prefixed comments, and null input. These are parser-only checks, not Minecraft integration tests.
