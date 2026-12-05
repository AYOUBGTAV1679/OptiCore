# Shadows: honest status

## Current status: the terrain depth map is rendered, but there are STILL NO visible shadows
`ShadowRuntime` now runs the shadow pass every frame when `experimentalShadows` is enabled (off by default): it builds the sun camera, collects
all loaded terrain sections that can cast into the map, and draws them depth-only into a `ShadowDepthTarget` before vanilla draws terrain.
**Nothing samples that depth map yet** (no shadow uniforms/samplers are bound to any shader that draws the world), so turning the option on
does not change the picture. Entities and block entities are not casters yet.

Verification level of the new code: it compiles on all three Forge CI builds, and the sun-direction maths is covered by a standalone test.
It has **never been run in a Minecraft client**. See "Terrain depth pass" at the end of this file for what to check in game.

## What exists and is verified (standalone tests, CI compile)
- `DirectionalShadowCamera`: orthographic sun camera, texel-snapped to reduce shimmering.
- `ShadowCasterCulling` (new): conservative "can this box shade the volume?" test; box coordinates are measured relative to the camera
  centre in double precision, so far-from-origin worlds do not lose precision. Verified against an independently written light-space oracle
  (5 light directions x 3 centres up to 2,000,000 blocks away x 400 random boxes: never rejects a box that can shade the volume; also rejects
  boxes that cannot). A mutation (narrowing the X test) is caught.
- `ShadowQualityPlan` (new): requested resolution/distance -> safe values (power of two, GL max texture size, memory budget, distance limits,
  "blocky" warning), with notes about what was changed. Depth memory is estimated at 4 bytes per texel.
- `ShadowUniforms` (new): `shadowModelView`, `shadowProjection` and their inverses from the camera (inverses verified to multiply back to identity;
  focus point lands at the map centre and mid depth).
- Standalone suite: `ShadowFoundationsSelfTest`, 21 checks.

## What is missing before a shadow can appear (exact blockers)
1. **(Done, compile-checked only; see 'Terrain depth pass' at the end.)** Drawing terrain into the shadow map. The natural route was to reuse vanilla's chunk-layer draw with the light's matrices. That method is private
   in `LevelRenderer`, its exact signature in the shipped 1.20.1 jar was not confirmed, and it only iterates sections visible from the PLAYER camera, so casters
   outside the player's view (a mountain behind you) would be missing. A correct version needs its own visibility pass for the shadow volume.
2. **Entity and block-entity casters.** Needs a hook that renders them with the light's matrices and a depth-only state, filtered with `ShadowCasterCulling`.
3. **Shadow program execution.** Shader packs provide `shadow.vsh/fsh`; OptiCore executes only fullscreen composite programs today.
4. **Uniform/sampler binding** for the composite programs (the matrices above, `shadowtex0/1`, `shadowcolor0`).
5. **Sampling quality and bias in the pack's shader** (shader packs bring their own filtering; OptiCore's pass only applies a fixed polygon offset).
6. **Config, settings UI and lifecycle**: option keys, resource cleanup on reload, fallback when the target cannot be created.
7. **Any GL test**: needs a real client; none was possible in this environment.

## NOT verified
Everything that touches the GPU: depth-target creation on real drivers, GL state restoration, frame cost, and visual correctness.
No performance claim is made.


## Terrain caster discovery slice (in progress)
- A client accessor now exposes the active `LevelRenderer.viewArea` without reflection.
- `ShadowTerrainSectionSource` enumerates the complete loaded `ViewArea.chunks` grid, not only the player's `visibleSections`.
- Candidate sections are filtered to compiled solid, cutout-mipped, and cutout geometry. Each candidate retains every valid caster-layer `VertexBuffer`; `solidBuffer` remains the primary-buffer compatibility accessor and falls back to the first available cutout buffer when a section has no solid layer. Candidates are culled conservatively against the directional shadow volume and bounded to 8,192 sections. The result reports truncation rather than silently claiming complete coverage.
- This is the terrain-caster discovery stage only. It does **not** draw the candidates into the depth target. A depth-only chunk shader, alpha-test handling for cutout layers, correct section-origin transform, and verified GL/render-layer state integration remain required before shadows can be enabled.
- API audit references: Forge 1.20.1 `LevelRenderer.viewArea` is private; `ViewArea.chunks` is public; `ChunkRenderDispatcher.RenderChunk.getBoundingBox()`, `getBuffer(RenderType)`, and `getCompiledChunk()` are public; `ChunkRenderDispatcher.CompiledChunk.isEmpty(RenderType)` is public.

## Terrain depth pass (implemented, NOT yet run in a client)
- `ShadowLightDirection` (pure, tested): sun angle -> world-space direction toward the sun, `(-sin a, cos a, 0)`, derived from how vanilla rotates the
  sky (Y by -90 degrees, then X by the time-of-day angle). Directions with elevation below about 5.7 degrees are reported unusable and skip the pass.
  The east/west sign convention is derived from vanilla's sky code and must be confirmed visually in game (step 4 below).
- `ShadowTerrainRenderer`: draws each candidate's existing vanilla `VertexBuffer`s with the vanilla cutout-mipped terrain program using the light's
  view/projection matrices and `ChunkOffset = sectionOrigin - shadowCentre`, following the sequence of `LevelRenderer.renderChunkLayer`. It creates,
  mutates and frees no buffers. Cut-out blocks (leaves, grass) cast cut-out shadows through the program's alpha discard (threshold 0.5).
- `ShadowRuntime`: runs at `RenderLevelStageEvent.Stage.AFTER_SKY`; sizes the map with `ShadowQualityPlan` (64 MiB budget); releases the map when the option is off,
  the world unloads, resources reload, or the resolution changes; after three consecutive failures it disables itself for the session and leaves the vanilla frame alone.
- Config (client config): `experimentalShadows` (false), `shadowResolution` (2048), `shadowDistance` (96). No settings-screen entries yet.

### Reproducible in-game check (needs a real client and GPU)
1. Set `experimentalShadows = true`, start a world in the Overworld in daylight, and open `latest.log`.
2. Expect `[OptiCore] Allocated 2048x2048 shadow depth map` and then `Shadow pass #1: N sections / M buffers drawn` with N > 0.
   N == 0 with terrain around you means the section source or draw loop is wrong.
3. The picture must be identical to vanilla (nothing samples the map). Any visual change, flicker, or black terrain is a GL-state leak: report it.
4. Let night fall: the log must stop reporting passes while the sun is near or below the horizon. If passes continue at night, or stop at midday, the sun direction maths is wrong.
5. Toggle the option off and on, press F3+T, and leave and rejoin the world: no errors, and the next pass reallocates cleanly.
6. Compare frame time with the option off and on; the pass costs one extra terrain draw per frame, so expect a real cost on weak GPUs.
7. Not checkable yet: that the map's *contents* are correct. That needs the sampling step (or a depth-map debug view) to be built first.
