# OptiFine standard macros in shader programs

OptiFine documents that "the standard macros are automatically included after the `#version` declaration in every shader file"
(public doc `OptiFineDoc/doc/shaders.txt`, section "Standard Macros"). Packs rely on them, e.g. `#if MC_VERSION >= 11300`.
Before this change OptiCore defined none, so such conditions silently took the "false" branch (undefined macros are 0 in GLSL).

## Now defined (in `ShaderStandardMacros`, applied in `ShaderPackRuntime.compileProgram` to every vertex and fragment stage)
`MC_VERSION` (1.20.1 -> 12001), `MC_GL_VERSION` (3.2 -> 320), `MC_GLSL_VERSION` (1.50 -> 150), one of `MC_OS_*`, one of `MC_GL_VENDOR_*`,
one of `MC_GL_RENDERER_*`, and `MC_GL_<extension>` for extensions that are referenced AND supported (OptiCore currently passes an empty
extension set, so these are never defined, which makes packs take their "extension missing" paths).
Option macros with neutral values because OptiCore has no matching settings: `MC_RENDER_QUALITY 1.0`, `MC_SHADOW_QUALITY 1.0`, `MC_HAND_DEPTH 0.125`.
A macro a pack already defines itself is not defined again (a conflicting redefinition is a GLSL error).

## Deliberately NOT defined (feature not provided)
`MC_NORMAL_MAP`, `MC_SPECULAR_MAP`, `MC_FXAA_LEVEL`, `MC_OLD_HAND_LIGHT`, `MC_OLD_LIGHTING`, `MC_ANISOTROPIC_FILTERING`, `MC_TEXTURE_FORMAT_*`,
and the `MC_RENDER_STAGE_*` constants (they belong to the `renderStage` uniform, which does not exist).

## Verified
33 standalone checks (`ShaderStandardMacrosSelfTest`): version parsing against the documented examples, vendor/renderer classification, placement after `#version`
(comments, spaced `#  version`, CRLF, no trailing newline, no `#version`, `#version` inside a comment, unterminated comment), no double definition,
idempotence, extension handling. CI compile/packaging: see `docs/DEVELOPMENT-PROGRESS.md`.

## NOT verified
- That a driver accepts the result for any real pack (no GL context was available), or how any specific pack behaves with these values.
- Vendor/renderer precedence when a string matches several names (e.g. "Mesa Intel"); OptiFine's own precedence was not checked, the most specific name wins here.
- Compiler messages now carry line numbers shifted by the inserted lines (reported in the diagnostics); they are not remapped.
- Compatibility with any shader pack is still not claimed.
