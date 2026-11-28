# Repository Import Status

## Present on this development branch

- ForgeGradle project configuration for Minecraft 1.20.1 / Forge 47.2.0 / Java 17.
- Mod entry point and client configuration.
- Client key mappings, settings and compatibility screens.
- Read-only chunk dispatcher diagnostics HUD.
- Mod presence scanner.
- Forge mod metadata and English UI strings.
- Bounded, thread-safe, Minecraft-independent LRU cache implementation:
  - `SmartChunkCache`
  - `CacheEntry`
  - `RenderCacheKey`
- Dependency-free cache regression and concurrency self-tests.
- `scripts/run-cache-tests.sh` test runner.
- GitHub Actions workflow runs cache tests, then builds the Forge mod and uploads the resulting JAR artifact.

## Scope and limitations

The cache is a standalone data structure only. It is not connected to Minecraft's chunk mesh compilation, GPU buffers, or the renderer. The diagnostics HUD reads dispatcher counters; it does not itself improve FPS or change chunk scheduling.

The branch now contains the previously missing cache implementation and test files from the Alpha 09 source snapshot. A successful Forge build and in-game test are still required before calling this a working mod release.

## CI verification

The workflow runs on pushes to `main` and `development/**`, pull requests targeting `main`, and manual dispatch. It first runs the standalone Java cache regression tests, then runs the ForgeGradle build and uploads the JAR if successful. Check the Actions run result before distributing a build.

## Branch and pull-request audit (Alpha 16 session)
- `development/shader-option-controls` already contains every commit of `development/alpha-07-cache-hardening` and `feature/shader-option-controls` (it is behind neither), so it is the single consolidated development branch.
- `main` holds only an old Alpha 06 source archive and one document; it has no source tree or CI, and was not changed.
- PR #1 (alpha-07-cache-hardening -> main, open, 594 commits) and PR #2 ("Add functional shader option sliders and nested screens") are both fully contained in the development branch. Do not merge unfinished work into `main`; open a single PR from the development branch when a stable build exists.
