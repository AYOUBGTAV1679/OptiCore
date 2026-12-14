package dev.opticore.client.shader;

/**
 * Triangle mesh for axis-aligned boxes drawn into the shadow map as approximate entity and block-entity casters.
 *
 * <p>Vertices are written relative to the shadow camera's snapped centre, with the subtraction done in double
 * precision, because the depth pass works in centre-relative coordinates (see
 * {@link DirectionalShadowCamera#viewRelativeTo}). Winding is counter-clockwise seen from outside, so the pass's
 * front-face culling keeps the faces pointing away from the light, like it does for terrain. No Minecraft or GL
 * dependency, so the geometry is covered by the standalone tests.</p>
 */
public final class ShadowBoxMesh {
    public static final int TRIANGLES_PER_BOX = 12;
    public static final int FLOATS_PER_BOX = TRIANGLES_PER_BOX * 3 * 3;

    private ShadowBoxMesh() {}

    /**
     * Appends one box to {@code out} starting at {@code offset} and returns the offset after it.
     *
     * @throws IllegalArgumentException for non-finite or inverted extents, or when {@code out} is too small
     */
    public static int appendBox(float[] out, int offset,
                                double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                                double centerX, double centerY, double centerZ) {
        if (!(minX <= maxX) || !(minY <= maxY) || !(minZ <= maxZ)
                || !Double.isFinite(minX) || !Double.isFinite(minY) || !Double.isFinite(minZ)
                || !Double.isFinite(maxX) || !Double.isFinite(maxY) || !Double.isFinite(maxZ)
                || !Double.isFinite(centerX) || !Double.isFinite(centerY) || !Double.isFinite(centerZ)) {
            throw new IllegalArgumentException("Box extents must be finite with min <= max");
        }
        if (offset < 0 || out.length - offset < FLOATS_PER_BOX) {
            throw new IllegalArgumentException("Output buffer has no room for another box");
        }
        float x0 = (float) (minX - centerX), x1 = (float) (maxX - centerX);
        float y0 = (float) (minY - centerY), y1 = (float) (maxY - centerY);
        float z0 = (float) (minZ - centerZ), z1 = (float) (maxZ - centerZ);
        int o = offset;
        // Each face is a quad (a, b, c, d) split into (a, b, c) and (a, c, d), counter-clockwise seen from outside.
        o = quad(out, o, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1); // +X
        o = quad(out, o, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0); // -X
        o = quad(out, o, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0); // +Y
        o = quad(out, o, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1); // -Y
        o = quad(out, o, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1); // +Z
        o = quad(out, o, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0); // -Z
        return o;
    }

    private static int quad(float[] out, int o,
                            float ax, float ay, float az, float bx, float by, float bz,
                            float cx, float cy, float cz, float dx, float dy, float dz) {
        o = vertex(out, o, ax, ay, az); o = vertex(out, o, bx, by, bz); o = vertex(out, o, cx, cy, cz);
        o = vertex(out, o, ax, ay, az); o = vertex(out, o, cx, cy, cz); o = vertex(out, o, dx, dy, dz);
        return o;
    }

    private static int vertex(float[] out, int o, float x, float y, float z) {
        out[o] = x; out[o + 1] = y; out[o + 2] = z;
        return o + 3;
    }
}
