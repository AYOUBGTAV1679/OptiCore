# Shadow rendering handoff (Forge 1.20.1)

This note is an implementation handoff for the next shadow-rendering slice. It deliberately does not claim that visible shadows are implemented.

## Verified repository state at the base commit

- `DirectionalShadowCamera`, `ShadowCameraMatrices`, `ShadowCasterCulling`, `ShadowQualityPlan`, `ShadowDepthTarget`, and `ShadowPass` provide foundations.
- `ShadowTerrainSectionSource` discovers loaded chunk-section caster buffers for solid, cutout-mipped, and cutout layers. It returns candidates; it does not issue draw calls.
- `SceneUniformBinder.uploadShadow` can upload the four shadow camera matrices to an already-bound OptiCore program.
- The standalone regression script is intended to compile selected pure-Java classes without Minecraft/LWJGL. Keep GPU/Minecraft imports out of those pure data/math classes.
- The current `docs/SHADOWS-STATUS.md` is the source of truth for limitations. Recheck it whenever implementation changes.

## Next implementation slice: terrain depth draw

Do this before entities, block entities, filtering, or shader-pack parity.

1. **Confirm the actual Forge 47.x / Minecraft 1.20.1 vertex contract.**
   Inspect the compiled chunk layer vertex format and the exact shader inputs used by vanilla for solid and cutout terrain. Do not assume all three caster layers share an identical vertex layout without checking.
2. **Implement a dedicated depth-only chunk program.**
   It must consume the actual chunk vertex attributes, apply the section/world origin transform correctly, and write depth only. Cutout layers must sample the correct block-atlas texture and apply alpha discard; otherwise leaves and plants become solid rectangles in the shadow map.
3. **Draw the discovered candidate buffers into `ShadowDepthTarget`.**
   Use the directional light view-projection matrix and the per-section origin. Keep the player camera frustum out of caster selection; the existing source intentionally scans the loaded view-area grid and culls against the shadow volume.
4. **Make GL state restoration exception-safe.**
   Capture and restore framebuffer, viewport, depth test/function/write mask, color mask, culling, polygon offset, blend, active texture, bound textures, and current shader program as applicable. Use try/finally or scoped state objects. A failure must not poison vanilla's following world pass.
5. **Validate target lifecycle.**
   Recreate on resolution changes; release on world unload, resource reload, disable, and failed allocation. Respect the quality plan's texture-size and memory limits. If allocation or drawing fails repeatedly, disable the experimental pass for the session and preserve the vanilla frame.
6. **Only then bind and sample the map in the composite pass.**
   Upload `shadowModelView`, `shadowProjection`, inverse matrices, and explicit shadow-map sampler/texture-unit bindings. Avoid claiming shader-pack compatibility until the expected OptiFine uniform names and coordinate conventions are verified against real packs.

## Required automated checks

- Pure math tests: camera matrices, culling oracle, quality-plan limits, and matrix inversion.
- Static/API checks: exact Forge 1.20.1 method and field names used by the render integration.
- Packaged-JAR checks: required mixin config/classes/shaders/resources are present.
- CI matrix: Forge 47.0.0, 47.2.0, and 47.4.29.
- No test should label the feature "working" based only on successful compilation.

## Required in-game acceptance test

Use a real client/GPU with the experimental feature explicitly enabled:

- A block casts a visible shadow onto a nearby surface.
- A mountain behind the player still casts into the map when it is outside the player camera frustum but inside the light frustum.
- Leaves and other cutout blocks retain their silhouette rather than casting full cubes.
- Moving the camera by a fraction of a block does not cause severe shadow swimming.
- Changing resolution/distance takes effect and does not leak framebuffer/texture resources.
- Toggle off, reload resources, leave the world, and re-enter; vanilla rendering remains correct each time.
- Record GPU, driver, resolution, shadow settings, frame-time cost, and `latest.log`.

## Scope guard

Do not mark entities, block entities, translucent casters, PCF filtering, or complete OptiFine shadow-pack parity as done in this slice. Ship terrain-only shadows as experimental only after the acceptance test passes. Keep defaults conservative/off until then.
