package dev.opticore.client.shader;

import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;

/**
 * Matrices a shader pack samples shadows with, under the names shader packs use
 * (shadowModelView, shadowProjection, and their inverses). Matrices are column-major.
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

    public static ShadowUniforms from(DirectionalShadowCamera.Camera camera) {
        float[] view = camera.viewMatrix();
        float[] projection = camera.projectionMatrix();
        return new ShadowUniforms(view, projection, Matrix4Inverse.invert(view), Matrix4Inverse.invert(projection));
    }

    /**
     * Uploads all four shadow matrices to the currently bound shader program.
     * The target program must already be active; missing uniforms are ignored
     * by GlShaderProgram, allowing packs to declare only the matrices they use.
     */
    public void uploadTo(GlShaderProgram program) {
        if (program == null) throw new NullPointerException("program");
        program.setUniformMatrix4("shadowModelView", buffer(shadowModelView));
        program.setUniformMatrix4("shadowProjection", buffer(shadowProjection));
        program.setUniformMatrix4("shadowModelViewInverse", buffer(shadowModelViewInverse));
        program.setUniformMatrix4("shadowProjectionInverse", buffer(shadowProjectionInverse));
    }

    private static FloatBuffer buffer(float[] matrix) {
        FloatBuffer buffer = BufferUtils.createFloatBuffer(16);
        buffer.put(matrix).flip();
        return buffer;
    }

    @Override public float[] shadowModelView() { return shadowModelView.clone(); }
    @Override public float[] shadowProjection() { return shadowProjection.clone(); }
    @Override public float[] shadowModelViewInverse() { return shadowModelViewInverse.clone(); }
    @Override public float[] shadowProjectionInverse() { return shadowProjectionInverse.clone(); }
}
