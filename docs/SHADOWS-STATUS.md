# Shadows: honest status

## Current status: shadows are implemented end to end, verified on software GL, NOT yet run in Minecraft
With `experimentalShadows` **and** `experimentalWorldPass` enabled, OptiCore renders the sun's terrain depth map every frame and the built-in
composite pass darkens sun-shadowed surfaces (strength `shadowStrength`, fading out as the sun nears the horizon and in rain).
Entities and block entities can cast **approximate** shadows (bounding boxes, option `shadowEntities`, off by default; see the end of this file). Not done: real entity-model shadows; shader packs only get shadows if their composite declares the optional
`uShadowMap`/`uShadowViewProjection`/`uViewInverse`/`uSunDirection`/`uShadowParams` uniforms; settings are in the Shadows (Experimental) screen opened from the main OptiCore settings (English and Arabic; the live status line comes from `ShadowRuntime.status()`).

What is verified, and how (details at the end of this file):
- Standalone tests (CI): sun direction, coordinate chain incl. 300,000-block coordinates, shader/contract agreement.
- `tools/shadow-gl-harness`: the real fragment shader on Mesa llvmpipe against an independent ray test, 3 world positions, ~0.08% edge-pixel error.
- CI compile on Forge 47.0.0, 47.2.0 and 47.4.29.

What is NOT verified: anything that needs Minecraft. The chunk `VertexBuffer` draw, vanilla GL state after the pass, real depth-buffer format,
frame cost, and the east/west sun convention have never been seen in a client.

**Known defect found and fixed after the first depth-pass commit (fa344a8):** `DirectionalShadowCamera.Camera.viewMatrix()` carries the eye's absolute world
translation, but the depth pass positions sections relative to the shadow centre. Fed that way, the terrain would have been drawn in the wrong place
everywhere except near the world origin. Compilation and CI could not show this; the coordinate test and the GL harness did. The pass now uses
`DirectionalShadowCamera.viewRelativeTo`.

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
- Config (client config): `experimentalShadows` (false), `shadowResolution` (2048), `shadowDistance` (96), `shadowStrength` (0.5); all four are also editable in the in-game Shadows screen.

### Reproducible in-game check (needs a real client and GPU)
1. Set `experimentalShadows = true`, start a world in the Overworld in daylight, and open `latest.log`.
2. Expect `[OptiCore] Allocated 2048x2048 shadow depth map` and then `Shadow pass #1: N sections / M buffers drawn` with N > 0.
   N == 0 with terrain around you means the section source or draw loop is wrong.
3. With `experimentalWorldPass` OFF the picture must be identical to vanilla (nothing samples the map). Any visual change, flicker, or black terrain is a GL-state leak: report it.
4. Let night fall: the log must stop reporting passes while the sun is near or below the horizon. If passes continue at night, or stop at midday, the sun direction maths is wrong.
5. Toggle the option off and on, press F3+T, and leave and rejoin the world: no errors, and the next pass reallocates cleanly.
6. Compare frame time with the option off and on; the pass costs one extra terrain draw per frame, so expect a real cost on weak GPUs.
7. The map's contents are now visible through the composite pass when `experimentalWorldPass` is also on; see the sampling section below.

## Sampling (composite shader) and verification tooling
- `FullscreenCompositeSources`: the composite GLSL. For each pixel with scene depth below 1 it rebuilds the camera-relative world position
  (`uViewInverse * (uInverseProjection * clip)`), derives a surface normal from screen-space derivatives, offsets the receiver along the normal,
  projects it with `uShadowViewProjection`, and compares depth against the map with 3x3 PCF and a texel-scaled bias. Positions outside the map
  are lit, with a short fade at the map edge. Faces turned away from the sun are not darkened further (vanilla already shades them).
- The shadow sampling matrix is `projection * viewRelativeTo(camera, near, far, playerX, playerY, playerZ)`. The depth pass uses the same
  rotation relative to the *snapped* centre. The camera snaps its centre to the texel grid in light space, which is why the two differ by under a texel.
- `FullscreenShaderContract` accepts the five shadow uniforms as optional with fixed types; unknown uniforms are still rejected.
- Strength 0 (or no valid map this frame) writes `uShadowParams.w = 0`, because uniform values persist between frames.

### Reproducible checks
1. `bash scripts/run-cache-tests.sh` (JDK 17+): standalone suite, including `ShadowSpaceMathSelfTest` and `FullscreenCompositeSourcesSelfTest`.
2. `python3 tools/shadow-gl-harness/run_shadow_harness.py`: shader on software GL; see its README for setup and the two failure controls.
3. In a real client (the part still owed): set both options to true, stand on grass near a tree or building in daylight. Expect darker areas on the
   ground opposite the sun that follow the sun through the day and stay fixed in the world when you walk (no swimming or shimmering). Check at the
   spawn, and again after teleporting 10,000+ blocks away. Report: wrong-side shadows (sun convention), light leaking under blocks, acne/stripes, flicker, cost.

## Entity and block-entity shadows (approximate, off by default)
Option `shadowEntities` (also in the Shadows screen). After the terrain, `ShadowEntityPass` draws bounding boxes into the same depth map:
- Entities: `entitiesForRendering()`, skipping removed, invisible and spectator entities and anything smaller than 0.1 in every axis; the box is interpolated with the
  partial tick. Nearest 256 inside the shadow volume (`ShadowCasterCulling`, `ShadowCasterBudget`).
- Block entities: loaded chunks around the camera, only those with their own renderer (chests, signs, beds, banners, heads, enchanting tables...), as their block cell.
  Nearest 128. Block entities without a renderer are already in the terrain mesh.
- Geometry: `ShadowBoxMesh` (12 outward counter-clockwise triangles per box, written relative to the shadow centre in double precision) drawn with `ShadowEntityShaders`
  (position only) through a small VAO/VBO; program, vertex array and array buffer bindings are restored. Three consecutive failures switch only this pass off.

**Limits, by design:** a mob casts a box, not its shape; rotated or large entities (boats, ender dragons) are coarse; held items, armour and entity animations are ignored.
Real entity-model shadows would need the entity render pipeline inside a depth pass and were not attempted.

**Verified:** standalone tests (`ShadowEntityCastersSelfTest`: mesh extents, outward winding of all 12 triangles over 200 random boxes, centre-relative precision at 30 million blocks,
rejection of bad input, nearest-N budget); `ENTITY_PATH=1 python3 tools/shadow-gl-harness/run_shadow_harness.py` draws the occluder through the real shader and mesh with
front-face culling on (325 of 177,472 ground pixels differ, all on shadow edges, at the three world positions; `MUTATE=nobox` must fail and does: 17,414 wrong); CI compile.
**Not verified:** anything in a client: entity iteration, block-entity lookup, GL state afterwards, frame cost with many entities.

In-game check: enable `shadowEntities` with the other two options, stand beside a chest, a sign and a pig in daylight. Expect a block-shaped shadow under each, moving smoothly with the pig;
no flicker, nothing else changing, and frame time not collapsing in a farm with hundreds of animals (only the nearest 256 are drawn).

