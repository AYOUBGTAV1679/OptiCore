package dev.opticore.client.shader;

/**
 * Conservative test for "can this world-space box cast a shadow into the shadow map's volume?".
 *
 * Shadow map volume: an orthographic box (x,y in [-halfExtent, halfExtent]) from the shadow camera, extruded toward the light.
 * Anything between the volume and the light still shades it, so the only depth rejection is geometry beyond the far plane.
 * Works relative to the camera centre in double precision, so large world coordinates do not lose precision in float matrices.
 * Never rejects a box that could shade the volume (false positives are allowed, false negatives are not).
 */
public final class ShadowCasterCulling {
    private ShadowCasterCulling() {}

    public static boolean mayCastShadow(DirectionalShadowCamera.Camera camera, double halfExtent, double near, double far,
                                        double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (!(minX <= maxX) || !(minY <= maxY) || !(minZ <= maxZ)) return false; // also rejects NaN
        float[] v = camera.viewMatrix();
        double mid = near + (far - near) * 0.5; // the focus point sits at this depth in view space
        double lowX = Double.POSITIVE_INFINITY, highX = Double.NEGATIVE_INFINITY;
        double lowY = lowX, highY = highX, highZ = highX;
        for (int corner = 0; corner < 8; corner++) {
            double dx = ((corner & 1) == 0 ? minX : maxX) - camera.centerX();
            double dy = ((corner & 2) == 0 ? minY : maxY) - camera.centerY();
            double dz = ((corner & 4) == 0 ? minZ : maxZ) - camera.centerZ();
            // column-major rotation rows: x = (m0,m4,m8), y = (m1,m5,m9), z = (m2,m6,m10)
            double x = v[0] * dx + v[4] * dy + v[8] * dz;
            double y = v[1] * dx + v[5] * dy + v[9] * dz;
            double z = v[2] * dx + v[6] * dy + v[10] * dz - mid;
            if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z)) return true; // unknown: keep (never wrongly cull)
            lowX = Math.min(lowX, x); highX = Math.max(highX, x);
            lowY = Math.min(lowY, y); highY = Math.max(highY, y);
            highZ = Math.max(highZ, z);
        }
        if (highX < -halfExtent || lowX > halfExtent) return false;
        if (highY < -halfExtent || lowY > halfExtent) return false;
        return highZ >= -far; // some part is not entirely behind the far plane
    }
}
