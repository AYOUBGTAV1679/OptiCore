# Mesh-cache measurement: rebuild redundancy telemetry

## Why
The renderer-cache docs forbid skipping vanilla chunk compilation until reuse is proven correct AND worth its cost. Before
building a reuse path, this measures the opportunity: when a chunk section is rebuilt, how often is the finished output
bit-identical to that section's previous rebuild? That ratio is an UPPER BOUND on what any mesh cache could avoid.

## What it does (observation only; rendering is untouched)
- Active only while **Chunk Diagnostics** is on (same gate as the existing mesh observation).
- `ChunkRebuildCaptureMixin` already calls `ChunkMeshCapture.observeCompilation` at the end of `RebuildTask.compile`.
  `observeRedundancy` hashes each finished layer's vertex+index bytes through read-only duplicates (no copy), combines layers
  order-independently (`ContentHash64.accumulate`) and records the result in `RebuildRedundancyTracker` (bounded LRU, 8192 sections, thread-safe).
- Outcomes per section: FIRST (never seen), IDENTICAL (same output as last time), CHANGED.
- Empty sections are counted separately and excluded (they are trivially identical and would inflate the ratio). Compiles over 16 MiB are skipped and counted.
- Baselines are forgotten when a world closes and when resources reload (counters are kept). Because the comparison is on exact output, a changed world can
  never be reported as identical (up to 64-bit hash collisions; the hash is for telemetry, NOT a safe key for reuse on its own).
- HUD line (Chunk Diagnostics): rebuilds observed, identical count and percentage of repeats, changed count, cumulative hash cost in ms. Translated (en/ar).

## How to read it
- A high identical share of repeats (after walking around, re-entering areas, toggling things) suggests reuse could help; a low one means a mesh cache would mostly miss.
- IDENTICAL is only a ceiling: a real cache must know the output is unchanged BEFORE compiling, which needs a cheap, complete input fingerprint
  (neighbouring block states, light, model data, resource generation, render settings). That fingerprint does not exist yet.
- The hash cost is shown so its overhead is visible. Compile time is NOT measured, so no saving can be computed yet.

## Verified
- 28 standalone checks (`RebuildRedundancySelfTest`): hash determinism, single-bit sensitivity over 257 bytes, 5000 distinct buffers -> 5000 hashes,
  buffer boundaries and lengths, caller position/limit/byte order untouched, order-independent layer accumulation, tracker outcomes/ratio/LRU bound/forgetting,
  8-thread stress with exact accounting.
- CI compile/packaging: see `docs/DEVELOPMENT-PROGRESS.md`.

## NOT verified
- Real-world identical ratios (needs a play session with Chunk Diagnostics on), the hash overhead on real hardware, and that the Mixin observes every compile.
- Compile time per section (not instrumented), so there is no claim about savings or FPS.
