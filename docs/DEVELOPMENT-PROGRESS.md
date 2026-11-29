# OptiCore development progress

## Current branch
- Branch: `development/lighting-ctm-core`
- Latest implementation commit: `f1bc6472c0f252ed717240401bfe02e7e816ac3b` (CTM rule parser validation hardening).
- The branch is pushed to GitHub. It has not been merged into `main`.
- Base branch: `development/shader-option-controls` at `5673375`.

## Work already present before the latest commit
- CTM face axes, 8-neighbour matching core, 47 visual-mask classes, and CTM properties parser.
- Dynamic-light source scheduler core with bounded source set, falloff, section dirty tracking, and budgeted drain.
- Diagnostics report and settings advisor core; diagnostics screen wiring was added in a prior commit.
- English/Arabic UI localization changes and language consistency checks.
- CI workflow that runs regression and Mixin checks, builds Forge variants, and uploads JAR and release ZIP artifacts.

These CTM and dynamic-light classes are still Minecraft-independent foundations. They are not yet connected to block model baking, chunk rebuild requests, lightmaps, or live world rendering.

## Latest implementation commit
Commit: `f1bc6472c0f252ed717240401bfe02e7e816ac3b` — `Harden CTM rule parser validation`

Files changed:
- `src/main/java/dev/opticore/ctm/CtmProperties.java`
- `src/test/java/dev/opticore/ctm/CtmPropertiesSelfTest.java`
- `docs/ALPHA-15-CTM-LIGHT-CORES.md`

Changes:
- Reject duplicate recognized CTM keys rather than silently accepting the last value.
- Reject empty values for recognized keys.
- Accept both `#` and `!` comment lines.
- Return a validation error for null input instead of throwing.
- Add regression checks for these cases.
- Keep the documentation explicit that this parser is not a live CTM renderer.

## Verification for the latest implementation commit
GitHub Actions run `46275944867` completed successfully on 2026-11-29:
- Forge 1.20.1 / 47.0.0: success.
- Forge 1.20.1 / 47.2.0: success.
- Forge 1.20.1 / 47.4.29: success.

All three jobs passed:
- Cache regression tests.
- Client Mixin configuration validation.
- Packaged-Mixin checker self-tests.
- Forge mod build.
- Packaged Mixin registration verification.
- Release ZIP assembly and upload.
- Mod JAR upload.

The `Surface build errors as annotations` step was skipped because no build error occurred.

Artifacts created by that run:
- Forge JAR artifact IDs: `15316286322` (47.0.0), `15316610562` (47.2.0), `15316775127` (47.4.29).
- Release ZIP artifact IDs: `15316610586` (47.0.0), `15315913117` (47.2.0), `15316331221` (47.4.29).
- All six artifacts were reported as unexpired when checked.

The 47.2.0 JAR artifact ZIP was downloaded and inspected. It contains `OptiCore-0.9.0-alpha.jar` (295,337 bytes). This confirms a real packaged Forge JAR exists; it does not confirm in-game CTM, lighting, shader, or Mixin runtime behavior.

## Remaining work — honest status

### CTM
- [x] Minecraft-independent neighbour-mask core.
- [x] Bounded rule parser and parser regression tests.
- [ ] Client resource-pack rule discovery and reload lifecycle.
- [ ] Block/model selector resolution against actual registries and textures.
- [ ] Verified OptiFine CTM tile-order mapping.
- [ ] Baked-quad UV remapping and model integration.
- [ ] Live in-game CTM test with a known resource pack.

### Dynamic lighting
- [x] Minecraft-independent source scheduler core and tests.
- [ ] Read held-item, dropped-item, and entity light sources.
- [ ] Convert dirty sections into safe chunk rebuild/light updates.
- [ ] Integrate lighting into actual rendered scene or chunk data.
- [ ] Live visual and performance test.

### Other renderer work
- [ ] Connect mesh cache to chunk compilation with complete cache identity and vanilla fallback.
- [ ] Implement terrain/entity/block-entity rendering passes.
- [ ] Render and sample real shadow maps.
- [ ] Implement water reflection pass.
- [ ] Expand shader-pack interfaces beyond the experimental fullscreen contract.
- [ ] Test supported mod combinations in a live client.
- [ ] Record FPS and frame-time benchmarks; no performance improvement is currently claimed.

## Environment and validation boundary
- GitHub Actions can compile the mod and run the standalone tests.
- The current CI success proves compilation, regression checks, and packaged Mixin metadata checks for the three Forge variants.
- It does not prove Minecraft launches successfully, Mixins apply at runtime, visual features work, mods are compatible, or FPS improves.
- Live-client validation still requires launching Minecraft 1.20.1 with Forge and inspecting actual logs and rendering.

## Next implementation sequence
1. Add a client-side resource reload listener that discovers CTM rule files and stores a bounded immutable rule snapshot.
2. Add tests for resource-path parsing, duplicate resource precedence, malformed files, and reload replacement.
3. Implement and verify the standard CTM tile-order mapping before touching baked quads.
4. Add the model/quad UV remapping adapter with a safe vanilla fallback.
5. Then implement the dynamic-light Minecraft hooks and chunk invalidation path.
6. Keep each milestone isolated, run CI, and only mark features complete after live-client evidence.
