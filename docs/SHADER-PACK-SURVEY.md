# Shader pack survey (2026-12-15)

Two real packs fetched from GitHub's main branches that day: **Photon** (sixthsurge/photon) and **Complementary Reimagined**.
Reproduce with `bash tools/shader-pack-survey/survey.sh` (see its README for what it can and cannot prove).

## Static readiness (includes resolve, stage interfaces match), every program
| Pack | programs | ready before this change | ready now |
|---|---|---|---|
| Photon | 234 | 227 | **234** |
| Complementary Reimagined | 108 | 108 | 108 |

The seven Photon programs were rejected by mistake: the include expander followed both sides of `#if defined IS_IRIS ... #include A #else #include B #endif`, and the
interface scanner counted declarations from branches a compiler never sees (and from the second pass through an include guard). Both now evaluate preprocessor
conditionals (`ShaderConditionals`, three-valued: anything undecidable is kept, so nothing is dropped that might be live). Decisions use the standard macros for
Minecraft 1.20.1 and the pack's own defines; they do not follow the user's option overrides.

## Does it compile? glslangValidator on every program as OptiCore would give it to the compiler
| Pack | stages | with `#version` | compile | note |
|---|---|---|---|---|
| Photon | 468 | 404 | 356 (88%) | 64 stages have no `#version`: the pack relies on the loader, not judged |
| Complementary Reimagined | 216 | 216 | 189 (87%) | |

The 75 stages that do not compile, by first error: Colorwheel hook `clrwl_computeFragment` (27), Distant Horizons names `dh*` (18), Iris-only `MC_RENDER_STAGE_*` (9),
a pack library struct `RayJob` that is declared nowhere in the pack (6), a program that deliberately `#error`s when its feature is off (3), a stray `#endif` in
`program/c3_taau_prep.fsh` (a pack defect: one `#endif`, no `#if` in the file) (3), a sampler the DH program never declares (3), others.
None of these is an include or macro problem of OptiCore's; they are pack-or-loader-specific. This is glslang, not a GPU driver, and not Minecraft.

## Found and not fixed: `program.<name>.enabled`
Photon has 78 lines like `program.world0/composite3.enabled = TAAU`. OptiCore does not read them, so a program the pack switches off is treated as enabled.
Several of the failures above (the `#error`, the stray `#endif`) are exactly such programs. Implementing it means evaluating the expression over the pack's option macros
(the evaluator exists now) and skipping disabled programs in the program selection. Not done.

## Not covered by this survey
Rendering. Nothing here shows that a pack draws correctly in the game, that its buffers, `shaders.properties` blocks, textures or custom uniforms are supported, or that
the world pass can run its full composite chain. Do not read "ready" or "compiles" as "works".
