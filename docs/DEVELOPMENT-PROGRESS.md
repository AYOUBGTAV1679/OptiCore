# OptiCore development progress

## Current branch
- Branch: `development/lighting-ctm-core`.
- Current source commit: `b23fd39196945f00fa1fdda390caa494e30e74a4` (correct CTM catalog test paths).
- Branch is pushed to GitHub and has not been merged into `main`.
- Base branch: `development/shader-option-controls` at `5673375`.

## Work already present before this session's latest commits
- CTM face axes, 8-neighbour matching core, 47 visual-mask classes, and CTM properties parser.
- Dynamic-light source scheduler core with bounded source set, falloff, section dirty tracking, and budgeted drain.
- Diagnostics report/settings advisor and a diagnostics screen reachable from the compatibility screen.
- English/Arabic UI localization changes and language consistency checks.
- CI workflow builds Forge variants, runs regression/Mixin checks, and uploads JAR and release ZIP artifacts.

The CTM and dynamic-light logic cores are not equivalent to completed rendering features. The dynamic-light scheduler is not yet connected to entity/item light sources or actual world lighting. CTM is not yet connected to baked model quads or UV remapping.

## Work completed in this session

### 1. CTM parser hardening
Commit: `f1bc6472c0f252ed717240401bfe02e7e816ac3b`
- Reject duplicate recognized CTM keys instead of silently accepting the last value.
- Reject empty recognized values.
- Accept both `#` and `!` comment lines.
- Return a validation error for null input instead of throwing.
- Add regression checks for these cases.

### 2. CTM resource discovery and reload snapshot
Commit: `645788f5b8275447c7b016f8a6160fd636526888`
- Add a bounded, deterministic, Minecraft-independent `CtmRuleCatalog`.
- Add immutable per-rule snapshots with parser issues and catalog diagnostics.
- Add client-side `CtmRuleRepository` to discover `optifine/ctm/*.properties` through Minecraft's active `ResourceManager`.
- Bound catalog size to 512 rules and each rule file to 32 KiB.
- Refresh the CTM catalog on client resource reload alongside existing render-cache invalidation.
- Add tests for deterministic ordering, path filtering, invalid/unsupported rules, unreadable/oversized resources, and catalog limits.
- Explicit boundary: this discovers and parses rule files only. It does not yet resolve block selectors, atlas textures, OptiFine tile ordering, or rewrite baked-quad UVs.

### 3. CI test-script correction
The first CI attempt for resource discovery failed before compilation because two existing test source paths in `scripts/run-cache-tests.sh` incorrectly pointed to `src/main/java`. The paths were corrected to `src/test/java` in commit `b23fd39196945f00fa1fdda390caa494e30e74a4`.

## Verified GitHub Actions

### CTM parser hardening
Run `46275944867` completed successfully:
- Forge 47.0.0: success.
- Forge 47.2.0: success.
- Forge 47.4.29: success.
- Regression tests, Mixin configuration check, packaged-Mixin checker tests, Forge build, packaged-Mixin verification, JAR upload, and release ZIP upload all passed.

### CTM resource discovery
Run `46276351179` failed at the regression-test step due to the test-source path typo described above. No Forge build ran in that attempt.

After correcting the paths, run `46276455875` completed successfully:
- Forge 47.0.0: success.
- Forge 47.2.0: success.
- Forge 47.4.29: success.
- Regression tests, Mixin configuration check, packaged-Mixin checker tests, Forge build, packaged-Mixin verification, JAR upload, and release ZIP upload all passed.
- The build-error annotation step was skipped because no build error occurred.

Artifacts from run `46276455875` (unexpired when checked):
- Forge JAR artifacts: `15316486833` (47.0.0), `15316910524` (47.2.0), `15316655743` (47.4.29).
- Release ZIP artifacts: `15316920426` (47.0.0), `15316975292` (47.2.0), `15316905055` (47.4.29).

The 47.2.0 JAR artifact was downloaded and inspected. It contains `META-INF/mods.toml`, `opticore.mixins.json`, `dev/opticore/OptiCore.class`, `dev/opticore/client/CtmRuleRepository.class`, and `dev/opticore/ctm/CtmRuleCatalog.class`. The packaged JAR size is 302,782 bytes.

This proves the source compiles and the CTM discovery adapter is packaged. It does not prove resource reload behavior in a live Minecraft client or actual CTM texture rendering.

## Remaining work — honest status

### CTM
- [x] Minecraft-independent neighbour-mask core.
- [x] Bounded CTM rule parser and regression tests.
- [x] Client resource-pack rule discovery and reload snapshot.
- [ ] Resolve block selectors and matchTiles against actual registries/models.
- [x] Standard 47-tile mapping verified against the Continuity reference for all 256 masks (`CtmTileLayout`, see `docs/CTM-TILE-LAYOUT.md`). Still unverified against OptiFine itself and against a real resource pack.
- [ ] Resolve atlas texture entries.
- [x] UV remap math (`CtmUvRemapper`: pure, refuses non-finite/out-of-sprite input so callers keep the vanilla quad). Tested standalone only.
- [x] Pure layers for the model hook (rule compiler, block index, six-face resolver checked against a reference orientation oracle, quad-vertex UV rewriting): tested standalone.
- [~] Forge-side model hook (`dev.opticore.client.ctm`, see `docs/CTM-INTEGRATION.md`): WRITTEN, NOT COMPILED against Forge, NOT RUN in a client. Needs a CI run, then a live test.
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

## Validation boundary
- CI confirms standalone regression tests, Mixin metadata checks, and Forge compilation for 47.0.0, 47.2.0, and 47.4.29.
- CI does not prove Mixins apply correctly in a live client, the resource listener runs correctly with actual packs, CTM visuals work, mods are compatible, or FPS improves.
- Live-client validation requires launching Minecraft 1.20.1 with Forge, loading a test resource pack/world, and inspecting logs and visuals.

## Next implementation sequence
1. Verify CTM tile-number mapping with a reference implementation and test pack.
2. Implement baked-quad UV remapping with strict vanilla fallback.
3. Add real block selector and matchTiles resolution.
4. Implement the dynamic-light entity/item source adapter and chunk invalidation path.
5. Connect mesh cache to vanilla chunk compilation only after cache identity and fallback are proven.
6. Continue to world passes, real shadows, and water reflections.
7. Run CI after each milestone and do not mark a visual feature complete without live-client evidence.

## CI results added by the CTM layout session
| Commit | Run | Result |
|---|---|---|
| `46d53d7` (CTM 47-tile layout + reference-fingerprint tests) | 46301260099 | success on Forge 47.0.0 / 47.2.0 / 47.4.29 |

## CTM integration session (token expired mid-session)
- The first token expired mid-session (HTTP 401); after a new token was supplied the commits were pushed (no force) and built by CI.
- Commits after `4fff7d1`: pure CTM layers + tests (suite exit 0), Forge model hook (A, config-gated), atlas sprite source (B, high-risk, see doc).
- Exact next action: push the branch, read the three Forge job results, fix compile errors in `dev.opticore.client.ctm` and `OptiCore.java`, then do a live in-game test using the steps in `docs/CTM-INTEGRATION.md` before enabling anything by default.

### CI results for the CTM integration (confirmed through the Actions API)
| Commit | Run | Result |
|---|---|---|
| `d47a33a` (CTM model hook + atlas source) | 46364760861 | FAILED on all three Forge versions: one compile error, `SpriteSources.register` is private in 1.20.1 (everything else in `dev.opticore.client.ctm` compiled) |
| `1b35c30` (reflective registration) | 46365180626 | success on Forge 47.0.0 / 47.2.0 / 47.4.29 |
| `b01779b` (JAR contents check added to CI) | 46365518910 | success on all three, including the new JAR-contents step |

Status: CTM Forge code COMPILES and is packaged. It has NOT been executed in Minecraft (see `docs/CTM-INTEGRATION.md`).
Next action: live test of CTM (resource pack steps in that document), then Dynamic Lighting.

## Dynamic lighting review (this session)
- Another session pushed a parallel dynamic-lighting implementation (`DynamicLightController`, `LevelRendererDynamicLightMixin`) while this session was working. To avoid a double hook and duplicate config keys, this session's own Forge glue was NOT pushed (kept locally on `local/my-dynamic-light-attempt`); only its pure, tested core (lock-free snapshot, selector) was ported.
- That implementation failed CI on all three Forge versions (run 46502445835, `setSectionDirty` call). Fixed in the next commit; see `docs/DYNAMIC-LIGHTING.md`.

### CI results for dynamic lighting (confirmed through the Actions API)
| Commit | Run | Result |
|---|---|---|
| `d07364a` (parallel session's dynamic light) | 46502445835 | FAILED on Forge 47.0.0 / 47.2.0 / 47.4.29: `setSectionDirty` called with an unavailable 4-argument signature |
| `a9a904c` (fixes + lock-free snapshot + both overloads hooked) | 46503476038 | success on all three; tests, mixin config, Gradle build, packaged-Mixin and JAR-contents steps all green |

Dynamic light compiles and is packaged. It has NOT been run in Minecraft.

## Mesh cache step: measurement first
- No mesh reuse was enabled (the gate in `docs/RENDERER-CACHE-LIFECYCLE.md` is unchanged). Added observation-only rebuild-redundancy telemetry (`ContentHash64`, `RebuildRedundancyTracker`, HUD line). Details and limits: `docs/MESH-REDUNDANCY-TELEMETRY.md`.
- Next for the cache: play-test the telemetry, then design a complete input fingerprint; only if the identical share is high and the fingerprint is cheap, prototype a reuse path with a vanilla fallback.

### CI results for the mesh-redundancy telemetry
| Commit | Run | Result |
|---|---|---|
| `0ea30f0` | 46576304489 | FAILED on all three: HUD used `snapshot.redundancyHashMillis()` but it is a field (compile error) |
| `af365cb` | 46576645465 | success on Forge 47.0.0 / 47.2.0 / 47.4.29 (tests, Gradle build, packaged-Mixin and JAR-contents checks) |

## Shadows step
- Audit: the shadow primitives are not used anywhere in the game; no shadow uniforms exist. See `docs/SHADOWS-STATUS.md` for the exact blockers.
- Added tested foundations: `ShadowCasterCulling`, `ShadowQualityPlan`, `ShadowUniforms` (21 checks). No visible shadow exists.
- Next: needs a human in-game test of CTM/dynamic light/telemetry first; then the first shadow slice would be terrain depth into the shadow target behind a default-off option, with its own visibility pass.

### CI results for the shadow foundations
| Commit | Run | Result |
|---|---|---|
| `4ab8c53` (caster culling, quality plan, shadow uniforms; on top of the other session's atlas-source fix `247fe51`) | 46625343764 | success on Forge 47.0.0 / 47.2.0 / 47.4.29 |
Two sessions independently reverted the failed stitch-event approach to the reflective atlas source; this session's duplicate revert was discarded (kept locally as `local/my-revert-duplicate`).

## Shader step: standard macros
- Gap found by comparing with OptiFine's public docs: no predefined `MC_*` macros. Added `ShaderStandardMacros` (33 checks) and applied it in `ShaderPackRuntime.compileProgram`. Details/limits: `docs/SHADER-STANDARD-MACROS.md`.

### CI result for the standard macros
| Commit | Run | Result |
|---|---|---|
| `55538d3` | 46866271104 | success on Forge 47.0.0 / 47.2.0 / 47.4.29 (tests, Gradle build, packaged-Mixin and JAR-contents steps) |

## Session: shadows, water, CTM methods (2026-12-12) on `development/claude-fix-shaderpack-ci`
Branch built on `development/shaderpack-root-include-compat` and merged with `development/lighting-ctm-core`; not merged into `main`.

| Commit | What | CI (Forge 47.0.0 / 47.2.0 / 47.4.29) |
|---|---|---|
| `dbdf921` | Fix the failing standalone regression step (GL code in `ShadowUniforms`, include-test fixture) | success |
| `fa344a8`..`650bc9a` | Shadow depth pass, shadow sampling in the composite shader, fix of the absolute-vs-relative view bug | success (`fb76571`) |
| `532cee7` | Merge of `lighting-ctm-core` (standard shader macros) | success |
| `cf424d8` | Shadows settings screen (en/ar) | success |
| `81253e7`, `14983b7` | Screen-space water reflections, Water settings screen, `.gitignore` | success |
| `d476865` | ctm/fixed/horizontal/vertical/top/random/repeat, `matchTiles`, `connect=tile`, rule weight, thread-safe texture group ids (rebased on the other session's cache commits up to `d6dff89`) | success (run 49141979731 on `90f8f8b`) |

### Honest status per subsystem
| Subsystem | State | Verified | Not verified |
|---|---|---|---|
| Shader engine | Standard macros, includes, options, fallbacks from the other sessions | Standalone tests, CI compile | Real shader packs in a client |
| Shadows | Depth pass, sampling, settings, en/ar | Tests; real shader on software GL vs an independent ray test; CI compile | In-game look, GL-state leaks, cost; entity/block-entity casters missing |
| Water | Screen-space reflections on flat translucent surfaces | Tests; real shader on software GL (box reflection 47/6812 differ, no change off-water); CI compile | In-game look, stage order, cost; no waves, screen-space only |
| CTM | 7 methods, texture matching, texture connection | 13,265 + existing suites; 83/83 real rule files accepted (2 non-OptiFine keys removed), 3,287 tile PNGs present | The Minecraft layer (model wrapping, sprite lookup, stitching) compiles on Forge in CI but has never run in a client or been seen on screen; ctm_compact and combined methods missing |
| Dynamic lighting | Sources, selection, scheduler, mixin (other session) | Standalone tests, mixin config check, CI compile | Any in-game behaviour; item/mob models are not brightened (EntityRenderer path not hooked) |
| Chunk mesh cache | **No reuse exists.** Bounded cache owner, invalidation, redundancy telemetry | Standalone tests | Real identical-rebuild ratios (needs a play session with Chunk Diagnostics on); a complete input fingerprint does not exist |
| Settings / language | Shadows and Water screens, footer, en/ar keys, language test | Language consistency test | Layout on small GUI scales, Arabic rendering in game |

Overall: roughly a third of the mission by effort; the live-client verification the completion criteria require has not started.
Mesh reuse is deliberately not started: the repository's own rules forbid skipping vanilla compilation before reuse is proven safe, and the measurements that would justify it have not been taken.

### Next
1. (Done) CTM commit pushed and compiled in CI.
2. Human in-game pass for shadows, water, CTM, dynamic light (procedures in the matching docs).
3. Then, in order: entity shadow casters; entity-light path for dynamic lighting; mesh-cache fingerprint only after the telemetry ratios are known.

### Update: entity and block-entity shadow casters (approximate boxes)
Added `ShadowEntityPass`, `ShadowBoxMesh`, `ShadowEntityShaders`, `ShadowCasterBudget`, the `shadowEntities` option and settings toggle. Verified by 47,641 standalone checks and the GL harness (real shader and mesh);
Minecraft-side collection and drawing compile in CI only if the CI run for the commit is green, and have never run in a client. The Shadows row above still applies, minus "entity/block-entity casters missing" (now boxes only).

### Update: entity lighting for dynamic lighting
`EntityRendererDynamicLightMixin` (entities and dropped items now take dynamic light), `DynamicLightBlend`, mixin-check assertions with three failure controls. Dynamic lighting row above: the
"item/mob models are not brightened" gap is closed in code; it is unverified in a client, and a wrong descriptor would be silent (see docs/DYNAMIC-LIGHTING.md for the check).

### Update: conditional-aware shader includes, real shader pack survey
`ShaderConditionals` evaluates `#if/#ifdef/#elif/#else/#endif` and `#define/#undef` (three-valued, bounded nesting). The include expander skips includes in dead branches and the interface scanner ignores dead text.
On Photon this removed seven false rejections (227 to 234 of 234 programs). `tools/shader-pack-survey` compiles every program of two real packs with glslang: 88% and 87% of the stages that carry a `#version` compile; the rest are
loader-specific or pack defects (docs/SHADER-PACK-SURVEY.md). Gap found, not fixed: `program.<name>.enabled` in `shaders.properties` is ignored (78 lines in Photon).

