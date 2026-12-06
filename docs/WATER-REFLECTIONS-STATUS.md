# Water reflections: status

**Implemented, verified on software OpenGL, NOT yet run in Minecraft. Experimental and off by default.**

## What it does
Screen-space reflections on horizontal translucent surfaces (still water, ice, glass floors), drawn by the built-in composite pass.
Enable `experimentalWaterReflections` **and** `experimentalWorldPass` (client config or Settings > Water (Exp.)).

How a water pixel is found, with no custom terrain shader:
1. At `RenderLevelStageEvent.AFTER_BLOCK_ENTITIES` (just before vanilla draws translucent terrain) `WaterReflectionRuntime` copies the scene depth
   into a private target (`GlRenderTarget.copyDepthFrom`, depth only).
2. In the composite pass a pixel is a translucent surface when its final depth is clearly in front of that copy
   (`preDistance - viewDistance > max(0.03, 0.002 * distance)`), and a reflective one when its screen-space normal also points up (`n.y > 0.92`).
   Waterfalls, flowing slopes and glass walls fail the normal test and are left alone.
3. The view ray is mirrored about the horizontal plane and marched through the depth buffer (`traceReflection`: 16/32/48 steps for quality 1/2/3, five
   binary-search refinements at the hit, screen-edge fade). A hit samples the scene colour; a miss falls back to the sky/fog colour.
4. Blend weight = strength x 2 x Schlick Fresnel (F0 = 0.04), so water reflects little when seen from above and strongly at grazing angles.
   The factor 2 is an artistic gain, not physics.

Safe fallbacks: skipped with Fabulous graphics, while the camera is inside a fluid, when the world pass is off, and for water farther than 128 blocks
(sky colour only, no march). Three consecutive capture failures disable it until it is toggled or the world changes. Strength 0 writes
`uReflectParams.x = 0` every frame because uniform values persist.

## What is verified
- `tools/shadow-gl-harness/run_water_harness.py` runs the real fragment shader on Mesa llvmpipe: opaque ground, a tall red box, and a translucent water plane
  drawn after the pre-water depth snapshot. For about 94,000 water pixels at the origin, ~1,200 and ~300,000 blocks away: pixels whose mirrored ray hits the box turn
  red (6,812 pixels, 47 differ, 0.7%), pixels whose ray reaches the sky take the sky colour (87,479 pixels, 0 differ), and **nothing that is not water changes** (max change 0.00000).
- Failure controls the harness must fail: no pre-water depth (all 6,812 box pixels fail) and a missing view matrix (all fail).
- `FullscreenCompositeSourcesSelfTest`: contract accepts the three new optional uniforms with the right types, rejects wrong types, the work is skipped at strength 0,
  distant water skips the march, and the loop is bounded. CI compiles the Java on Forge 47.0.0, 47.2.0 and 47.4.29.

## What is NOT verified, and known limits
- Anything in a client: that AFTER_BLOCK_ENTITIES really precedes translucent terrain in Fast and Fancy modes, the real depth blit, frame cost, and how it looks on real water.
- Reflections are screen-space: only what is on screen can be reflected (nothing behind the camera, nothing hidden behind other geometry). Everything else shows the sky colour,
  including the real sky, clouds and the sun; there is no planar reflection and no cubemap.
- Water is flat in the reflection: no wave normals, so no ripple distortion. Surface normals come from depth derivatives and can be noisy at the waterline.
- Ice and glass floors reflect too (anything translucent and horizontal). Underwater views are not handled.
- Memory: the pre-water target is a full-resolution `GlRenderTarget`, which also allocates an unused colour attachment (about 8 MB at 1080p). The shared target budget
  is 16.7 million pixels, which a 4K window nearly fills together with the scene capture.
- Shader packs get reflections only if their composite declares `uPreWaterDepth`, `uViewProjection` and `uReflectParams` (all optional, types checked by the contract).

## Reproducible checks
1. `bash scripts/run-cache-tests.sh`
2. `python3 tools/shadow-gl-harness/run_water_harness.py` (setup in that folder's README); `MUTATE=nopre` and `MUTATE=badvp` must fail.
3. In a client (still owed): enable both options, Fast or Fancy graphics, stand beside a lake at dawn or dusk looking along the water with trees or a hill on the far shore.
   Expect the shore mirrored in the water, fainter when you look straight down. Check: no reflection on waterfalls or in boats' hulls, no flicker when moving the camera,
   nothing changes when you switch to Fabulous (it must simply turn off), stepping into the water turns it off, and compare frame time with the option off and on.
