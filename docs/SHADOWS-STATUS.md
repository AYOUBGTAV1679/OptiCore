# Shadows: honest status

## There are NO visible shadows yet
No world geometry is drawn into a shadow map in the game. `ShadowPass`, `ShadowDepthTarget` and `DirectionalShadowCamera` exist
and are tested/compiled, but nothing calls them (checked: no references outside their own files), and no shadow uniform or
sampler (`shadowModelView`, `shadowProjection`, `shadowtex0`, ...) is bound to any shader program.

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
1. **Drawing terrain into the shadow map.** The natural route is to reuse vanilla's chunk-layer draw with the light's matrices. That method is private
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
