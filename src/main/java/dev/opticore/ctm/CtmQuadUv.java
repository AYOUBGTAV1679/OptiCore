package dev.opticore.ctm;

import dev.opticore.ctm.CtmUvRemapper.SpriteUv;

/**
 * Rewrites the UV coordinates inside a baked quad's packed vertex array (4 vertices x 8 ints in the BLOCK vertex
 * format: x y z color u v light normal). Never mutates its input and returns null on any problem, in which case the
 * caller must keep the original quad.
 */
public final class CtmQuadUv {
    public static final int VERTEX_COUNT = 4;
    public static final int STRIDE = 8;
    public static final int U_OFFSET = 4;
    public static final int V_OFFSET = 5;

    private CtmQuadUv() {}

    public static int[] remapVertices(int[] vertices, SpriteUv from, SpriteUv to) {
        if (vertices == null || vertices.length != VERTEX_COUNT * STRIDE) return null;
        float[] uv = new float[8];
        for (int i = 0; i < VERTEX_COUNT; i++) {
            uv[i * 2] = Float.intBitsToFloat(vertices[i * STRIDE + U_OFFSET]);
            uv[i * 2 + 1] = Float.intBitsToFloat(vertices[i * STRIDE + V_OFFSET]);
        }
        float[] mapped = new float[8];
        if (!CtmUvRemapper.remapQuad(uv, from, to, mapped)) return null;
        int[] out = vertices.clone();
        for (int i = 0; i < VERTEX_COUNT; i++) {
            out[i * STRIDE + U_OFFSET] = Float.floatToRawIntBits(mapped[i * 2]);
            out[i * STRIDE + V_OFFSET] = Float.floatToRawIntBits(mapped[i * 2 + 1]);
        }
        return out;
    }
}
