# CTM integration with Minecraft's block rendering (status: written, NOT compiled, NOT run)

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

## NOT verified (nothing below has been done)
- Compilation against Forge (CI has not run on this code). CI result for the first push: the only compile error was that `SpriteSources.register` is private in 1.20.1 (fixed by signature-based reflection); the remaining Forge-side CTM code compiled on all three Forge versions.
- Any in-game behaviour: model wrapping, atlas stitching, correct tile choice on screen, resource reload, world re-entry.
- Interaction with other mods that replace block models, with Embeddium-style renderers, or with OptiFine.
- Performance; no claim is made.

## HIGH-RISK PART: the atlas source
`blocks.json` is always loaded and names the type `opticore:ctm_tiles`. If registration in the mod constructor fails (it is reflective, see above) or runs too late,
OptiCore's own `blocks.json` fails to parse. As far as I know vanilla parses each pack's atlas definition separately and only logs
an error for the broken one, so vanilla's atlas should survive; this has NOT been verified. Do not release before a live launch test (title screen, world,
F3+T) with and without `experimentalConnectedTextures`. If problems appear, delete `blocks.json` and the `register()` call; the model
path then simply finds no tile sprites and leaves faces vanilla.

## How to test in a client
1. Put OptiCore in `mods`, set `experimentalConnectedTextures = true`, start Minecraft 1.20.1 + Forge 47.2.0.
2. Use a resource pack with `assets/minecraft/optifine/ctm/glass/glass.properties` (`method=ctm`, `tiles=0-46`, `matchBlocks=glass`)
   and tiles `0.png`..`46.png` next to it. Press F3+T. Place a 3x3 wall and a line of glass.
3. Check `latest.log` for the `OptiCore CTM:` lines.
