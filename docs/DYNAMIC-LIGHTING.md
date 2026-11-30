# Dynamic lighting: status

Implementation is split between a Minecraft-independent core (`dev.opticore.light`) and a client layer
(`DynamicLightController`, `LevelRendererDynamicLightMixin`). Feature is OFF by default (`experimentalDynamicLights`).

## Flow
1. `DynamicLightController.tick` (client tick): every `dynamicLightScanIntervalTicks` it scans `level.entitiesForRendering()`.
   Sources: main/off-hand and dropped items whose block has `getLightEmission() > 0`, burning entities (15), Blazes (10).
2. `DynamicLightScheduler` keeps a bounded source set (`dynamicLightMaxSources`), marks the affected 16^3 sections when a source changes
   block cell or level, and publishes an immutable lock-free `DynamicLightSnapshot`.
3. Each tick at most `dynamicLightRebuildBudget` sections go to `LevelRenderer.setSectionDirty(sectionX, sectionY, sectionZ)`.
4. `LevelRendererDynamicLightMixin` hooks the RETURN of both `LevelRenderer.getLightColor` overloads and raises only the block-light nibble
   from the snapshot. It reads no config and no singletons, and returns immediately when no source is active.

## Fixes made while reviewing this code (all found by reading it / by CI)
- CI failed on Forge 47.0.0, 47.2.0 and 47.4.29 (run 46502445835): `setSectionDirty(int, int, int, boolean)` is not callable. Replaced by the public
  3-argument overload, and the section coordinates are no longer multiplied by 16 (the old call would also have targeted the wrong sections).
- Sections outside the level's height range are skipped (the renderer's view area would wrap them onto unrelated sections).
- `lightAt` was `synchronized` and was called for every light sample from several chunk-compile threads; it now reads an immutable snapshot with no locking.
- The Mixin targeted only the 2-argument `getLightColor`; chunk meshing most likely uses the 3-argument form. Both are hooked now.
  The injectors are optional (`require = 0`) so a missing target cannot stop the game from starting.
- The hot path no longer calls `OptiCoreConfig.get()` / `Minecraft.getInstance()` per light sample.

## Verified
- Standalone tests: 51 checks (`DynamicLightSchedulerSelfTest`, `DynamicLightSnapshotSelfTest`) including a comparison of the snapshot against an independently written reference on 24,000 random queries, snapshot immutability, bounded selection, and a concurrency stress run.
- Static checks: `scripts/check-mixin-config.py` (descriptors, optional injectors, fast path before any work, only the block-light nibble is touched, no `<< 4` on section coordinates).
- CI compile and JAR content: see the run links in `docs/DEVELOPMENT-PROGRESS.md`.

## NOT verified
- Any in-game behaviour: whether the Mixin applies, whether terrain brightens around a held torch, whether rebuilds keep up, frame-time cost, rebuild spikes with many moving lights. No performance claim is made.
- Which `getLightColor` overload chunk meshing really calls in the shipped game (both are hooked because this was not confirmed).
- Entities themselves (item entities, mobs) are not brightened: their light comes from `EntityRenderer.getBlockLightLevel`, which is not hooked.
- Source ranking: `DynamicLightSelector` (distance filter, brightness/distance ranking, one source per entity) exists and is tested but the controller does not use it yet, so far-away light holders can fill the source cap.
- Shader-pack and other-mod interaction.
