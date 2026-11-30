# CTM integration with Minecraft's block rendering (status: compiled in CI, NOT runtime-verified)

## Path (checked against Forge 1.20.1 sources on GitHub)
Forge's chunk compiler (`ChunkRenderDispatcher$RenderChunk$RebuildTask.compile` patch) calls, on the compile thread,
`model.getModelData(renderChunkRegion, pos, state, ...)`, then `model.getRenderTypes(...)`, then
`renderBatched(..., modelData, renderType)` which reaches `getQuads(state, side, rand, modelData, renderType)`.

OptiCore uses exactly that hook:
1. `CtmModelEvents` (`ModelEvent.ModifyBakingResult`): reloads rules for the current resource stack and wraps the baked
   block-state models of blocks that have a usable rule in `CtmBakedModel` (item/"inventory" models are never wrapped).
2. `CtmBakedModel.getModelData`: `CtmLevelView` adapts the region to `ConnectedTextureMatcher`; `CtmFaceTileResolver`
   returns a tile per face; `CtmTileLayout` picks the tile number; the result travels in `ModelData` (`CtmModelData.FACE_TILES`).
3. `CtmBakedModel.getQuads`: for faces with a tile, `CtmQuadUv` + `CtmUvRemapper` move the UVs from the quad's own sprite
   to the tile sprite and a new `BakedQuad` is built (tint, direction, shade and AO flags preserved). Vanilla's list is never mutated.
4. `CtmTilesSpriteSource` (+ `assets/minecraft/atlases/blocks.json`) stitches the referenced tile PNGs into the block atlas.
5. `CtmRuntime` holds rules and a sprite cache as one state object replaced on every reload, so no sprite from an old
   resource stack is kept. Wrappers hold only the block id.

## Fallback behaviour (design)
No rule, rule not supported, tile missing from the atlas, UV outside the source sprite, non-finite data, any exception:
the vanilla quad is kept. The first failure after a reload is logged once.

## Supported subset
`method=ctm`, 47 tiles, `matchBlocks` only, `connect=block|state`, `faces=`. Anything else (including unknown keys) makes the
whole rule unsupported (listed in the log). Rule precedence: lexical resource id, first rule wins per block.
Tiles are looked up relative to the rule file (`<dir>/<n>.png`).

## Off by default
Config `experimentalConnectedTextures` (default `false`). Needs a resource reload (F3+T) after changing.

## Validation status (2026-11-30)
- Forge CI build and packaged-JAR checks passed for Minecraft 1.20.1 / Forge 47.0.0, 47.2.0, and 47.4.29 (workflow run `46365518910`; the follow-up run `46365837746` also completed successfully on all three matrix jobs).
- The atlas registration issue was addressed by signature-based reflection because `SpriteSources.register` is private in 1.20.1; the integrated source now compiles in the Forge matrix.
- No in-game behaviour has been verified yet: model wrapping, atlas stitching, correct tile choice on screen, resource reload, or world re-entry remain untested.
- Compatibility with other mods that replace block models, Embeddium-style renderers, and OptiFine remains untested.
- Performance has not been measured; no performance claim is made.

## HIGH-RISK PART: the atlas source
`blocks.json` is always loaded and names the type `opticore:ctm_tiles`. If registration in the mod constructor fails (it is reflective, see above) or runs too late,
OptiCore's own `blocks.json` fails to parse. Atlas source registration and error handling are version-sensitive and must be tested in a real client. The current CI build passing does not prove that atlas parsing, stitching, or vanilla fallback works at runtime. Do not release before a live launch test (title screen, world,
F3+T) with and without `experimentalConnectedTextures`. If problems appear, delete `blocks.json` and the `register()` call; the model
path then simply finds no tile sprites and leaves faces vanilla.

## How to test in a client
1. Put OptiCore in `mods`, set `experimentalConnectedTextures = true`, start Minecraft 1.20.1 + Forge 47.2.0.
2. Use a resource pack with `assets/minecraft/optifine/ctm/glass/glass.properties` (`method=ctm`, `tiles=0-46`, `matchBlocks=glass`)
   and tiles `0.png`..`46.png` next to it. Press F3+T. Place a 3x3 wall and a line of glass.
3. Check `latest.log` for the `OptiCore CTM:` lines.
