# Shadow and water shader GL harness

Runs OptiCore's **real** composite fragment shader (`FullscreenCompositeSources.FRAGMENT`) on a software OpenGL
context and checks the shadows it draws against an independent calculation. It is not part of CI (it needs Mesa).

## What it verifies
- the shader compiles and links on a real GL 3.3+ driver (Mesa llvmpipe);
- the matrices produced by `DirectionalShadowCamera.viewRelativeTo`, `ShadowCameraMatrices` and `Matrix4Inverse` put every
  surface point at the right shadow-map texel and depth, including with view-bob translation, a snapped shadow centre,
  and player positions at the origin, ~1,200 blocks away and ~300,000 blocks away;
- bias, normal offset and 3x3 PCF leave no acne on the lit ground and do not leak light into the shadow.

Each visible ground pixel is compared with a ray-vs-box test in double precision; pixels within 0.4 blocks of a shadow
edge are excluded. Current result: about 139 of 177,472 pixels differ (0.08%), all on shadow edges.

## What it does NOT verify
Minecraft itself: the chunk `VertexBuffer` draw, vanilla GL state, the real depth buffer format, the real `ChunkOffset`
path, entities, drivers other than llvmpipe, or performance. Those need a live client (see docs/SHADOWS-STATUS.md).

## Run
```
sudo apt-get install -y libegl1 libgl1-mesa-dri libglx-mesa0 libegl-mesa0 libgbm1
pip install moderngl numpy
bash scripts/run-cache-tests.sh          # builds build/cache-test-classes
python3 tools/shadow-gl-harness/run_shadow_harness.py
```

## Failure controls (the harness must FAIL on these; this proves it can detect errors)
- `MUTATE=shift`: shifts the sampling matrix by one block -> thousands of wrong pixels.
- `MUTATE=absolute`: feeds camera-relative positions through the camera's absolute-coordinate view matrix. This is the defect
  that existed in the first terrain depth pass (commit fa344a8) and was found by this kind of check.

## Water reflections
`python3 tools/shadow-gl-harness/run_water_harness.py` checks the reflection code in the same shader (see docs/WATER-REFLECTIONS-STATUS.md). It compares each
visible water pixel with an independent mirrored-ray test against a box, and requires that no non-water pixel changes. `SAVE_PNG=/tmp/water` writes
before/after images. Controls that must fail: `MUTATE=nopre` (no pre-water depth) and `MUTATE=badvp` (view matrix missing from the view-projection).

## Entity casters
`ENTITY_PATH=1 python3 tools/shadow-gl-harness/run_shadow_harness.py` draws the occluder box into the shadow map through `ShadowEntityShaders` and `ShadowBoxMesh` (via `DumpMesh.java`)
with front-face culling enabled, then runs the same ground-pixel comparison. Control: `MUTATE=nobox` (box not drawn) must fail.

