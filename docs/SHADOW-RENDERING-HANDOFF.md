# Shadow rendering handoff (Forge 1.20.1)

This is a follow-up audit of the implementation at base commit `cf424d823a210bbbf695626189960d5f9e29b5ec`. It supersedes the initial checklist below: the terrain depth draw and built-in shadow sampling are now implemented in source. Do not reimplement those systems without first checking the current code.

## Verified in source at the base commit

- `ShadowRuntime` owns the per-frame depth target, derives sun direction, gathers terrain candidates, executes the pass, publishes sampling inputs, and releases resources on disable/world unload/resource reload/resolution change.
- `ShadowTerrainSectionSource` scans loaded view-area sections rather than only the player-visible sections.
- `ShadowTerrainRenderer` draws existing vanilla chunk buffers with the cutout-mipped terrain shader and section-relative offsets.
- `ShadowPass` binds the depth target, clears depth, runs the caster callback, and restores the GL state it explicitly changes.
- `FullscreenCompositePass` accepts optional shadow inputs; the built-in composite shader performs depth comparison and 3x3 PCF.
- The software-GL harness validates the fragment shader against an independent ray test.
- CI compiles Forge 47.0.0, 47.2.0, and 47.4.29.

See `docs/SHADOWS-STATUS.md` for the detailed source-level status and exact reproduction steps.

## Actual remaining blocker: live Minecraft client validation

The latest shadow status explicitly says the pass has **not** been run in a Minecraft client. Compilation and Mesa/llvmpipe shader tests do not prove that Minecraft's chunk VertexBuffers, vanilla shader state, or real GPU drivers behave correctly.

Run the following acceptance test on Forge 1.20.1 with a real client:

1. Enable `experimentalShadows` and `experimentalWorldPass` in the client config/settings. Use the Overworld in daylight.
2. Confirm the log reports a successful allocation and `Shadow pass #1: N sections / M buffers drawn`, with both N and M greater than zero.
3. Stand near a tree/building. Confirm the ground receives a directional shadow, and that leaves/grass retain cutout silhouettes rather than casting solid cubes.
4. Walk and rotate the camera. Shadows must remain attached to world geometry without severe swimming, flicker, or abrupt popping.
5. Observe the sun moving. Shadows must point away from it; verify the east/west convention visually.
6. Repeat after teleporting at least 10,000 blocks from spawn to catch precision errors.
7. Disable the experimental world pass while leaving shadow generation enabled. The rendered scene must remain visually identical to vanilla because no composite should sample the map.
8. Toggle shadows off/on, press F3+T, leave/rejoin the world, and change resolution. Confirm no GL errors, stale texture use, framebuffer leaks, or broken subsequent vanilla rendering.
9. Record GPU/driver, Forge version, resolution, shadow settings, average frame time and 1% low frame time with shadows off/on, plus relevant `latest.log` lines.

Do not mark shadows as client-verified until this test is completed and its evidence is attached to the issue/PR.

## Code-review items before or during the client test

- Audit the interaction between raw OpenGL calls and Minecraft's `RenderSystem` cached shader/texture state. `ShadowTerrainRenderer` applies the vanilla cutout-mipped shader and changes texture/sampler state; verify the next vanilla terrain pass always rebinds all required state on supported Forge builds.
- Confirm `ShadowPass.GlState` restores every state it changes and that `ShadowDepthTarget.Binding` restores framebuffer bindings and viewport on both success and failure.
- Confirm cutout-mipped alpha discard is correct for all three collected layers (solid, cutout-mipped, cutout), not only leaves.
- Confirm the 64 MiB depth budget and GL maximum texture-size handling on lower-end integrated/mobile GPUs.
- Keep the feature disabled by default until live validation passes. Preserve the three-failure fallback.

## Explicitly out of scope for this validation slice

- Entity and block-entity shadow casters.
- Full OptiFine shadow shader-pack compatibility and all pack-specific uniforms/samplers.
- Additional filtering modes beyond the current built-in 3x3 PCF.
- Performance claims without recorded measurements.

## Rule for future status updates

Use three separate labels: **implemented in source**, **automated/software-GL verified**, and **verified in a Minecraft client**. Never collapse these into one "complete" status.
