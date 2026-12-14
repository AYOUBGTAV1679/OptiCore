# Dynamic lighting: status

Implementation is split between a Minecraft-independent core (`dev.opticore.light`) and a client layer
(`DynamicLightController`, `LevelRendererDynamicLightMixin`). Feature is OFF by default (`experimentalDynamicLights`).

## Flow
1. `DynamicLightController.tick` (client tick) periodically scans `level.entitiesForRendering()`.
   Sources: main/off-hand and dropped items whose block has `getLightEmission() > 0`, burning entities (15), and Blazes (10).
2. Candidate sources are filtered to the controller's 48-block influence range and passed through
   `DynamicLightSelector.select(...)`, which ranks by brightness/distance and avoids multiple entries for one entity.
   The selected set is bounded by `dynamicLightMaxSources` (default 64).
3. `DynamicLightScheduler` marks affected 16^3 sections when a source changes block cell or level and publishes an immutable,
   lock-free `DynamicLightSnapshot`.
4. Each tick at most `dynamicLightRebuildBudget` sections (default 4) go to
   `LevelRenderer.setSectionDirty(sectionX, sectionY, sectionZ)`.
5. `LevelRendererDynamicLightMixin` hooks the RETURN of both `LevelRenderer.getLightColor` overloads and raises only the
   block-light nibble from the snapshot. The hot path reads no config and no singletons, and returns immediately when no source is active.

## Fixes made while reviewing this code
- CI failed on Forge 47.0.0, 47.2.0 and 47.4.29 (run 46502445835): `setSectionDirty(int, int, int, boolean)` is not callable.
  Replaced by the public 3-argument overload, and section coordinates are passed as section coordinates (not multiplied by 16).
- Sections outside the level's height range are skipped (the renderer's view area would wrap them onto unrelated sections).
- `lightAt` reads an immutable snapshot without locking; it is called frequently from chunk-compile threads.
- Both 2-argument and 3-argument `getLightColor` overloads are hooked; injectors are optional (`require = 0`) so a missing target
  cannot stop the game from starting.
- The hot path does not call `OptiCoreConfig.get()` or `Minecraft.getInstance()` per light sample.
- Controller selection now uses `DynamicLightSelector`; the earlier note that it was not wired in is obsolete.

## Verified
- Standalone tests: scheduler/snapshot tests include comparison against an independently written reference on 24,000 random queries,
  snapshot immutability, bounded selection, selector ranking, deterministic selection, and concurrency stress.
- Static checks: `scripts/check-mixin-config.py` checks descriptors, optional injectors, fast-path ordering, block-light nibble handling,
  and section-coordinate usage.
- Forge CI run #1273 succeeded on 47.0.0, 47.2.0 and 47.4.29 and produced JAR/release ZIP artifacts.
  Run #1274 is a documentation-only follow-up; check its final status in Actions.

## NOT verified
- No live in-game behaviour has been confirmed: Mixin application, visible terrain brightening around held/dropped torches,
  source movement/removal, rebuild responsiveness, frame-time cost, or spikes with many moving lights.
- Which `getLightColor` overload chunk meshing actually calls in the shipped client has not been confirmed (both are hooked defensively).
- Item and mob models themselves are not brightened: their entity-render light path (`EntityRenderer.getBlockLightLevel`) is not hooked.
- Shader-pack and other-mod interaction is not verified.
- No performance claim is made. Keep the option disabled by default until a live client test passes.

## Entity lighting (added 2026-12-14)
`EntityRendererDynamicLightMixin` hooks `EntityRenderer.getBlockLightLevel(Entity, BlockPos)`, the method entities are lit through (mobs, players, dropped items, and the
hand in first person). Before this, only block and block-entity light went through `LevelRenderer.getLightColor`, so a mob beside a held torch stayed dark while the ground
around it was lit. The hook follows the same rules as the other one, and `scripts/check-mixin-config.py` now enforces them: client-only, optional injector (`require = 0`),
returns before any work when no source is active, reads no config or Minecraft singleton, only ever raises the value (`DynamicLightBlend.blockLightLevel`, 1,155 checks).

**Not covered:** particles, and any entity renderer that computes its own light instead of calling `getBlockLightLevel`.

**Not verified in a client.** Because the injector is optional, a wrong method descriptor would not crash anything, it would simply do nothing. In-game check: enable dynamic lighting,
at night hold a torch next to a cow or a dropped item. The animal and the item should brighten as the torch gets closer and go dark again when it leaves. If they stay dark while the
ground is lit, the descriptor did not match and the hook did not apply.

