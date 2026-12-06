package dev.opticore.client.shader;

/** Checks the built-in composite shader against the fullscreen interface contract. */
public final class FullscreenCompositeSourcesSelfTest {
    private FullscreenCompositeSourcesSelfTest() {}

    public static void main(String[] args) {
        FullscreenShaderContract.Result builtIn = FullscreenShaderContract.validate(
                FullscreenCompositeSources.VERTEX, FullscreenCompositeSources.FRAGMENT);
        check(builtIn.supported(), "built-in composite satisfies its own contract: " + builtIn.diagnostics());

        // The optional shadow uniforms are accepted with the right type and rejected with a wrong one.
        String wrongType = FullscreenCompositeSources.FRAGMENT.replace(
                "uniform vec4 uShadowParams;", "uniform vec3 uShadowParams;");
        check(!wrongType.equals(FullscreenCompositeSources.FRAGMENT), "test setup: replacement applied");
        FullscreenShaderContract.Result wrong = FullscreenShaderContract.validate(
                FullscreenCompositeSources.VERTEX, wrongType);
        check(!wrong.supported() && String.join(";", wrong.diagnostics()).contains("uShadowParams"),
                "wrongly typed optional uniform is rejected: " + wrong.diagnostics());

        // A program without any shadow uniforms is still valid (shader packs written before shadows).
        String withoutShadows = FullscreenCompositeSources.FRAGMENT
                .replace("uniform sampler2D uShadowMap;", "")
                .replace("uniform mat4 uShadowViewProjection;", "")
                .replace("uniform mat4 uViewInverse;", "")
                .replace("uniform vec3 uSunDirection;", "")
                .replace("uniform vec4 uShadowParams;", "");
        check(FullscreenShaderContract.validate(FullscreenCompositeSources.VERTEX, withoutShadows).supported(),
                "shadow uniforms are optional");

        // Unknown uniforms are still rejected.
        String unknown = FullscreenCompositeSources.FRAGMENT.replace("in vec2 vUv;", "uniform float uMystery;\nin vec2 vUv;");
        check(!FullscreenShaderContract.validate(FullscreenCompositeSources.VERTEX, unknown).supported(),
                "unknown uniform is still rejected");

        // Strength zero must short-circuit: the shadow block is guarded by uShadowParams.w.
        check(FullscreenCompositeSources.FRAGMENT.contains("uShadowParams.w > 0.0"),
                "shadow work is skipped when strength is 0");
        // Reflection uniforms follow the same rules as the shadow ones.
        String wrongReflectType = FullscreenCompositeSources.FRAGMENT.replace(
                "uniform vec4 uReflectParams;", "uniform float uReflectParams;");
        check(!wrongReflectType.equals(FullscreenCompositeSources.FRAGMENT)
                && !FullscreenShaderContract.validate(FullscreenCompositeSources.VERTEX, wrongReflectType).supported(),
                "wrongly typed reflection uniform is rejected");
        check(FullscreenCompositeSources.FRAGMENT.contains("uReflectParams.x > 0.0"),
                "reflection work is skipped when strength is 0");
        check(FullscreenCompositeSources.FRAGMENT.contains("viewDistance < 128.0"),
                "distant water skips the ray march");
        check(FullscreenCompositeSources.FRAGMENT.contains("i >= steps"),
                "the ray march loop is bounded by the configured step count");
        System.out.println("FullscreenCompositeSourcesSelfTest: OK");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
