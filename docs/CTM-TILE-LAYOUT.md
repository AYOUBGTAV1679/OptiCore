# CTM 47-tile layout: provenance and verification

`CtmTileLayout` maps an 8-neighbour `ConnectionMask` to a tile number 0..46 of the standard `method=ctm` template.

## Reference used
- Continuity (PepperCode1/Continuity, branch `1.20.1/dev`, LGPL-3.0): `CtmSpriteProvider.SPRITE_INDEX_MAP` (256 entries) and `DirectionMaps`.
- Public format documentation: OptiFine docs (optifine.readthedocs.io/ctm.html), MCPatcher CTM docs (the layout itself is defined by an image there).
- The reference table is **not copied**. OptiCore stores only the 47 canonical-mask -> tile pairs (data about the file format) and keeps a SHA-256 fingerprint of the reference 256-entry expansion in `CtmTileLayoutSelfTest`.

## What was verified (by running tests, 571 checks)
- OptiCore's corner-reduction rule agrees with the reference for **all 256 masks**.
- The 47 canonical classes map one-to-one onto tiles 0..46; tile 0 = isolated, tile 26 = fully surrounded.
- The full 256-mask expansion reproduces the reference fingerprint; swapping two table entries makes the test fail (mutation-checked).
- Mirroring and 90-degree rotation commute with canonicalization.
- `CtmFace` in-plane axes agree with the reference `DirectionMaps` for all six faces (texture "up" = north for top, south for bottom, up for sides; left/right from the face handedness). Checked by reading the reference code, not by a rendered scene.
- End-to-end with `ConnectedTextureMatcher`: a horizontal strip gives tiles 1 / 2 / 3 (left end / middle / right end); the centre of a 3x3 wall gives tile 26.

## What is NOT verified
- Agreement with OptiFine's own (closed-source) implementation. Continuity claims OptiFine parity but that was not independently checked.
- Appearance against a real resource pack or in a live client.
- Alternate orientations (the reference supports rotated/mirrored orientation modes used by some methods); only the default orientation is covered.
- OptiFine's docs say one of the 47 tiles is "unused" in the template picture; the reference maps all 47 classes onto 47 distinct indices, so this was left as an open interpretation question.
- Nothing is connected to baked-model rendering yet; no UV remapping exists.
