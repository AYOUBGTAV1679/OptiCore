# Alpha 15 — Connected Textures and Dynamic Light

## Connected Textures (CTM)

The current development branch contains more than the original parser foundation:

- `CtmProperties` parses a deliberately limited OptiFine-style rule subset and reports unsupported constructs.
- `CtmRuleCatalog` discovers and bounds rule resources; `CtmRuleCompiler` compiles supported definitions.
- `CtmBlockIndex` indexes compiled rules by block.
- `CtmFaceTileResolver` computes per-face tile selections using the 47 canonical connection-mask classes.
- `CtmLevelView` adapts Minecraft's client world/region data to the matcher.
- `CtmBakedModel` wraps baked models, attaches face tile data, and remaps quad UVs to atlas sprites.
- `CtmTilesSpriteSource` contributes CTM tile resources to the block atlas.
- `CtmRuntime` and `CtmModelEvents` connect resource reload and model-bake lifecycle.

The feature is experimental and disabled by default. CI compiles the integration on Forge 1.20.1 builds 47.0.0, 47.2.0, and 47.4.29, and checks packaged JAR contents. This is not proof that the feature works visually in a running client.

### Not yet verified in-game

- Custom sprite-source registration and atlas stitching on each supported Forge build.
- Correct tile appearance and face orientation with real OptiFine CTM packs.
- Resource reload, world re-entry, and interaction with other model/atlas mods.
- Rendering performance and memory behavior in a populated world.

Supported rule semantics are intentionally narrower than full OptiFine CTM. In particular, unsupported methods/selectors are reported rather than silently treated as compatible. See [CTM integration notes](CTM-INTEGRATION.md) for the current validation boundary.

## Dynamic Lighting (dev.opticore.light)

`DynamicLightScheduler` is currently a Minecraft-independent core. It provides a bounded source set, strongest-source falloff, dirty-section tracking, and budgeted draining.

It is not yet connected to live held items, dropped items, players, or other entities. Dirty sections are not yet converted into Minecraft relight/rebuild requests, and there is no verified lightmap/render hook. Therefore no visible dynamic lighting is currently claimed.

Tracking work is specified in [Issue #4](https://github.com/AYOUBGTAV1679/OptiCore/issues/4). The intended implementation must remain client-side, bounded, disabled by default until verified, and must not alter saved/server world lighting.

## Validation

The Forge CI matrix compiles the mod and runs the repository's automated checks for all three supported Forge versions. The CI artifacts are build outputs, not evidence of successful in-game behavior. A launched-client test is still required for CTM atlas/model behavior and dynamic lighting.
