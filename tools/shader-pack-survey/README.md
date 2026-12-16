# Shader pack survey

`survey.sh` downloads two real open-source packs (Photon, Complementary Reimagined) from GitHub, runs OptiCore's program analysis over every
program (`FullSurvey`), writes each program exactly as OptiCore would hand it to the compiler (`DumpPrograms`: includes expanded, standard macros
injected) and compiles every stage with `glslangValidator`.

What the numbers mean and do not mean:
- "ready for compiler" is static: includes resolve, the stage interfaces match. It is not a rendering test.
- glslang is stricter than GPU drivers about backslash line continuation, so the script adds `GL_ARB_shading_language_420pack` after `#version` for this check only.
- glslang is not a Minecraft client: programs that depend on a loader (Iris, Distant Horizons, Colorwheel) report undeclared identifiers.
- Stages with no `#version` line (the pack expects the loader to add one) are counted and not judged.

See docs/SHADER-PACK-SURVEY.md for the latest results and their classification.
