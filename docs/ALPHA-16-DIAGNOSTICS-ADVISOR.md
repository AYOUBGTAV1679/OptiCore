# Alpha 16 — Diagnostics report and settings advisor (logic only)

`dev.opticore.diagnostics` (no Minecraft types, tested standalone):
- `HardwareProfile`: heap, OpenGL version, vendor/renderer, texture units; string-based heuristics for
  software renderers, mobile/translation layers (PojavLauncher/Android style), and integrated GPUs.
- `SettingsAdvisor`: recommended cache budget (≈ heap/32, clamped 8–128 MiB, always inside the 8–512 config range),
  world-pass advice (UNSUPPORTED / NOT_RECOMMENDED / OPTIONAL), conflicts with the project-excluded mods
  (embeddium, oculus), and missing required mods.
- `DiagnosticsReport`: builds INFO/WARN/ERROR lines (versions, GL, shader baseline, missing dependencies,
  conflicts, rendering errors, performance settings, advice).

All thresholds are the author's heuristics. They are not benchmarked and not a compatibility certification.

NOT done: the screen does not use this yet. Wiring needs a Forge-side adapter that collects
`Runtime.maxMemory()`, `GlShaderCapabilities.query()` (render thread), `ModList`, `FMLLoader` versions and the
shader runtime's error list, then draws the lines in `OptiCoreCompatibilityScreen`. That adapter has not been
written because it cannot be compiled in the authoring environment.
