# Water rendering: source audit and implementation plan

## Audit result (2026-12-06)

The current source tree has no dedicated water renderer, fluid render-type hook, water material pass, reflection pass, or water-specific shader inputs. The existing fullscreen composite is a post-process over a captured scene color/depth pair. It already has a render-thread GL program, a fullscreen triangle, typed uniforms, and scoped restoration for the composite pass; those are useful foundations, but they do not by themselves identify water pixels or provide a valid reflection source.

The existing scene composite and shadow map must not be described as water rendering. No water reflections, refraction, water normals, or water-specific material handling are currently verified.

## Important finding from the current render hook

The existing `ShaderWorldPassPrototype` runs at `RenderLevelStageEvent.Stage.AFTER_LEVEL`. It copies the main render target only after the level render has completed. That is useful for the current final-image color composite, but it is too late to serve as an opaque-only pre-water capture: the water/translucent content may already be present in the copied image. Reusing this target as the reflection source would risk reflecting already-rendered water and producing feedback-like artifacts.

Therefore, the water feature needs a separate capture at a verified pre-translucent stage, not a small extension of the current `AFTER_LEVEL` composite. Forge 47.2.0 exposes `AFTER_BLOCK_ENTITIES` as a candidate point before the translucent-block stage; this is the first stage to investigate for an opaque scene containing terrain, entities, and block entities. `AFTER_TRANSLUCENT_BLOCKS` is too late for an opaque-only source, and Forge's Javadocs warn that this stage can behave poorly with transparency sorting. The exact framebuffer contents and event ordering must still be confirmed in a launched client. The current post-process should remain unchanged until the earlier capture boundary and water mask are proven.

Forge 47.2.0 stage reference: https://mcstreetguy.github.io/ForgeJavaDocs/1.20.1-47.2.0/net/minecraftforge/client/event/RenderLevelStageEvent.Stage.html

## Design constraints

- Keep vanilla Forge 1.20.1 fluid geometry and transparency as the fallback. Do not replace the vanilla water render layer as the first step.
- Do not depend on Embeddium, Oculus, Sodium, or Iris.
- Keep the feature opt-in and fail open: if a target, shader, or input is unavailable, render the original vanilla frame.
- Avoid sampling from the same framebuffer that is being written.
- Preserve draw/read framebuffer bindings, viewport, active texture and texture bindings, program, VAO, blend/depth/cull state, and color/depth masks on every exit path.
- Bound all render-target dimensions and memory; resize/reload/world-unload must release resources on the render thread.
- Do not claim OptiFine shader-pack water compatibility. That requires a broader material and multi-pass interface.

## Recommended implementation sequence

### 1. Establish the water capture boundary

Use Forge 1.20.1 render-stage hooks to identify a reliable point after opaque terrain and before translucent fluid rendering. Capture opaque scene color and depth into a dedicated, size-matched target at that point. Verify the event ordering in a real client before adding shading. If the stage cannot provide stable inputs, stop and retain vanilla water rather than guessing.

Acceptance: a debug mode can display the captured opaque color/depth without changing the normal frame; resizing, F3+T, dimension changes, and exceptions leave vanilla rendering intact.

### 2. Identify water surfaces without guessing from color

Add a narrow, opt-in water mask/material input sourced from the actual vanilla fluid draw boundary (or a dedicated supported hook). Do not infer water solely from blue/transparent pixel color: biome tint, stained glass, ice, fog, and other translucent blocks make that unreliable.

Acceptance: mask aligns with visible water surfaces across rivers, oceans, shallow water, underwater camera, and different biome water tints. Non-water translucent blocks must not be classified as water.

### 3. Add conservative screen-space reflection

Only after the mask and opaque capture are verified, add a bounded screen-space reflection lookup using opaque scene color/depth. Use a low sample count and short maximum ray distance first; fade to vanilla water where the ray leaves the screen, hits invalid depth, or misses. No recursive reflections and no expensive full-resolution ray marching in the first version.

Acceptance: reflection appears only on masked water, degrades smoothly at screen edges and missing data, does not create bright/black flashes, and can be disabled instantly.

### 4. Add refraction and quality controls later

Refraction/distortion, animated normals, roughness, underwater fog integration, and quality presets are later slices. They must each have independent toggles and measurable GPU cost. Keep a low-end preset that disables screen-space reflection.

## Current blockers

- No dedicated water-specific material hook or mask is present; the current prototype heuristically identifies horizontal translucent pixels from depth and reconstructed normals.
- The exact capture stage and availability of pre-translucent depth must be confirmed against Forge 47.2.0 in a launched client; the current software-GL harness cannot establish runtime event ordering.
- There is no water normal/roughness source.
- No in-game visual or performance validation has been performed.

## Required client test matrix

Test an unmodified vanilla-water baseline against the feature enabled, on Forge 1.20.1 / 47.2.0:
- river, ocean, shallow water, waterfall, and underwater camera;
- multiple biome water tints, rain, day/night, and different view distances;
- glass and other translucent blocks adjacent to water;
- resize, resource reload (F3+T), dimension change, world leave/rejoin;
- low-end integrated GPU and a stronger GPU;
- frame time and GPU memory with feature off/on.

A build or software-GL shader test is not a substitute for these client checks.

## Forge stage verification notes (47.2.0)

The Forge 47.2.0 API reference confirms that:

- `AFTER_BLOCK_ENTITIES` is a real `RenderLevelStageEvent.Stage` and is intended for custom block-like geometry.
- `AFTER_TRANSLUCENT_BLOCKS` is associated with `RenderType.translucent()`; its Javadoc explicitly warns that transparency sorting can make this stage unreliable and that it runs within a Fabulous graphics target that does not function properly in many cases.
- `AFTER_LEVEL` is explicitly after `LevelRenderer.renderLevel(...)` has finished.

These API descriptions support keeping `AFTER_BLOCK_ENTITIES` as the first candidate and rejecting `AFTER_LEVEL` for an opaque pre-water capture. They do **not**, by themselves, prove the exact contents of Minecraft's active framebuffer at that instant, nor do they prove identical behavior in Fabulous and non-Fabulous modes. In particular, the event documentation is not a guarantee that every opaque render layer, entity, and block entity has already been composited into the same readable target.

### Required proof before enabling a capture

1. Add a temporary, opt-in stage probe that records the stage sequence for one frame without changing GL state.
2. In a launched Forge 47.2.0 client, record the active draw/read framebuffer IDs and viewport at `AFTER_BLOCK_ENTITIES`, `AFTER_TRANSLUCENT_BLOCKS`, and `AFTER_LEVEL`.
3. Compare a debug copy of color and depth at the candidate stage with the final frame in both Fabulous and non-Fabulous graphics modes. Use a scene containing terrain, a moving entity, a block entity, water, glass, and other translucent blocks.
4. Confirm that the candidate capture excludes water while retaining the expected opaque scene and depth. Repeat after resize, F3+T, dimension change, and world re-entry.
5. Only then promote the candidate stage from “candidate” to “verified” and connect it to a water material mask.

Do not interpret the existence of the stage constant or a successful compile as proof of framebuffer contents. Update after source audit: the base development branch now contains an opt-in screen-space reflection prototype (`WaterReflectionRuntime` plus the fullscreen composite shader). It uses the pre-translucent depth snapshot and a depth-difference + reconstructed-normal heuristic rather than a dedicated fluid material mask. The software-GL harness and CI validate the shader path, but the exact Forge framebuffer boundary and the visuals/performance in a launched Minecraft client are still unverified. Therefore, describe this as an experimental prototype—not as a verified water renderer. Vanilla water remains the underlying fluid rendering path.

API references:
- Forge 47.2.0 Stage Javadoc: https://mcstreetguy.github.io/ForgeJavaDocs/1.20.1-47.2.0/net/minecraftforge/client/event/RenderLevelStageEvent.Stage.html
- Forge 47.2.0 RenderLevelStageEvent Javadoc: https://mcstreetguy.github.io/ForgeJavaDocs/1.20.1-47.2.0/net/minecraftforge/client/event/RenderLevelStageEvent.html
