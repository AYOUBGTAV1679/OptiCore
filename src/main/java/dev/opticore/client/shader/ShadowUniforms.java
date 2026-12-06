package dev.opticore.client.shader;

/**
 * Matrices a shader pack samples shadows with, under the names shader packs use
 * (shadowModelView, shadowProjection, and their inverses). Matrices are column-major.
 *
 * <p>Pure data on purpose: it must compile without Minecraft or LWJGL so it stays covered by
 * the standalone regression tests. GPU upload lives in {@link SceneUniformBinder#uploadShadow}.</p>
 */
public record ShadowUniforms(float[] shadowModelView, float[] shadowProjection,
                             float[] shadowModelViewInverse, float[] shadowProjectionInverse) {
    public ShadowUniforms {
        shadowModelView = copyMatrix(shadowModelView, "shadowModelView");
        shadowProjection = copyMatrix(shadowProjection, "shadowProjection");
        shadowModelViewInverse = copyMatrix(shadowModelViewInverse, "shadowModelViewInverse");
        shadowProjectionInverse = copyMatrix(shadowProjectionInverse, "shadowProjectionInverse");
    }

    private static float[] copyMatrix(float[] matrix, String name) {
        if (matrix == null || matrix.length != 16) {
            throw new IllegalArgumentException(name + " must contain 16 values");
        }
        float[] copy = matrix.clone();
        for (float value : copy) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException(name + " contains a non-finite value");
            }
        }
        return copy;
    }

    /** Builds the four matrices from an explicit view and projection (for example a camera-relative view). */
    public static ShadowUniforms of(float[] view, float[] projection) {
        return new ShadowUniforms(view, projection, Matrix4Inverse.invert(view), Matrix4Inverse.invert(projection));
    }

    public static ShadowUniforms from(DirectionalShadowCamera.Camera camera) {
        float[] view = camera.viewMatrix();
        float[] projection = camera.projectionMatrix();
        return new ShadowUniforms(view, projection, Matrix4Inverse.invert(view), Matrix4Inverse.invert(projection));
    }

    @Override public float[] shadowModelView() { return shadowModelView.clone(); }
    @Override public float[] shadowProjection() { return shadowProjection.clone(); }
    @Override public float[] shadowModelViewInverse() { return shadowModelViewInverse.clone(); }
    @Override public float[] shadowProjectionInverse() { return shadowProjectionInverse.clone(); }
}
