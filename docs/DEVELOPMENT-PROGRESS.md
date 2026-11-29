# OptiCore development progress (session hand-off)

Base: `development/shader-option-controls` @ `5673375` (GitHub Actions Run 1229 shown as successful on the public Actions page; per-job detail not inspected).
Work branch: `development/lighting-ctm-core` (pushed to origin, no force; not merged into `main`).

## Environment limits in the authoring sandbox (verified, not assumed)
- No access to maven.minecraftforge.net, services.gradle.org, Maven Central, Mojang hosts: **no Gradle/Forge build, no JAR, no Mixin runtime check, no Minecraft launch.**
- No GitHub credentials: nothing was pushed; GitHub Actions has not run on these changes.
- JDK 17 compiler available: standalone Java tests and Python checks run.

## Commits in this session
| Commit | Subject |
|---|---|
| `f05ff17` | Add connected-texture neighbour matching core with tests |
| `5650ba4` | Add dynamic-light source scheduler core with tests |
| `809cf99` | Run CTM and dynamic-light tests in the regression script; document scope |
| `47cf35d` | Add CTM rule-file parser and validator with tests |
| `6b061bc` | CI: keep unit-test report and upload a release ZIP per Forge version |
| `ce7ae95` | CI: fail the test step when tests fail even when output is tee'd |
| `1c24192` | Add diagnostics report and settings advisor cores with tests |
| `db8012e` | Docs: correct stale 'read-only shader options' claim; record branch/PR audit |
| `f4a710e` | Localize remaining hardcoded shader/compat UI strings (en/ar) and add language consistency test |

## Checks executed (this tree, JDK 17)
- `bash scripts/run-cache-tests.sh`: exit code **0** (javac `-Xlint:all -Werror` clean).
- `python3 scripts/check-mixin-config.py`: OK (static config check only).
- `python3 scripts/test-packaged-mixin.py`: 7 tests OK (checker's own unit tests, synthetic JARs).
- `python3 scripts/check-packaged-mixin.py`: **not run** - requires a built JAR (none exists).
- `./gradlew clean build`, Forge 47.0.0/47.2.0/47.4.29 builds: **not run.**

## Implemented and tested in isolation (NOT connected to the game)
- `dev.opticore.ctm`: face axes, 8-neighbour mask, 47 visual classes, rule-file parser/validator.
- `dev.opticore.light`: bounded source set, falloff, per-section dirty tracking, budgeted drain.
- `dev.opticore.diagnostics`: hardware heuristics, settings advisor, diagnostics report lines.
- Language consistency check (en_us/ar_sa) and localization of 10 previously hard-coded UI strings (Forge-side edits: syntax-checked only, never compiled against Forge).
- CI workflow now keeps test reports and uploads a release ZIP per Forge version (YAML parses; never executed).

## Not done (all require a compile/run loop)
Terrain/entity/block-entity world passes, shadow map rendering, water reflections, mesh-cache integration with chunk compilation, dynamic-light and CTM integration into meshing/lightmaps, diagnostics-screen adapter, OptiFine pack compatibility, benchmarks (none exist; no performance claim is made), live compatibility tests for the 39 listed mods (every row stays "not tested").

## Exact next action
1. Push this branch (`git am` the exported patches or merge the bundle) and let GitHub Actions run; read the three Forge job logs and fix any compile error in the Forge-side edits first.
2. Download the produced JAR, run `python3 scripts/check-packaged-mixin.py` against it.
3. Only then start Forge-side integration, in this order: diagnostics-screen adapter (smallest), CTM model-quad remapping, dynamic-light hook, mesh-cache hook with vanilla fallback.


## GitHub Actions results (confirmed through the Actions API, not assumed)
| Commit | Run | Result |
|---|---|---|
| `4c4fa17` (Alpha 16 cores, CTM parser, localization, CI report/ZIP steps) | 46274959729 | success on Forge 47.0.0, 47.2.0, 47.4.29; all steps incl. regression tests, Mixin checks, Gradle build, packaged-Mixin check, release ZIP |
| `be00208` (diagnostics screen wiring - first Forge-side integration) | 46275341097 | success on all three; every step green; `Surface build errors` skipped (no failure) |

CI produced JARs and release ZIPs per Forge version (artifacts `OptiCore-Forge-1.20.1-<ver>`, `OptiCore-release-<ver>`).
Still unverified: running the JAR in Minecraft (Mixin application at runtime, screens, rendering). Download artifacts from the run page; they cannot be fetched from the authoring sandbox.

## Updated next action
Remaining order: CTM model-quad remapping, dynamic-light hook, mesh-cache hook with vanilla fallback, then world pass / shadows. Each step: push, read the CI result, fix, repeat.
