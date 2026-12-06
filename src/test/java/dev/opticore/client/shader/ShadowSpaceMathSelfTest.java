package dev.opticore.client.shader;

/**
 * Verifies the coordinate chain the composite shader relies on: a camera-relative world position,
 * multiplied by the shadow camera's view-projection, lands at the right texture coordinate and
 * depth. A wrong sign, scale or space here would not fail compilation but would put every shadow in
 * the wrong place, so it is checked against first principles instead.
 */
public final class ShadowSpaceMathSelfTest {
    private static final double[][] LIGHTS = {
            {0.0, 1.0, 0.0}, {0.3, 0.9, 0.1}, {-0.6, 0.7, 0.2}, {0.8, 0.5, -0.4}, {-0.2, 0.35, 0.9}};
    private static final double[][] CENTERS = {{0, 70, 0}, {1234.5, 64, -987.25}, {-300000.75, 90, 250000.5}};
    private static int checks;

    private ShadowSpaceMathSelfTest() {}

    public static void main(String[] args) {
        double half = 96.0, near = 1.0, far = 1.0 + 2.0 * half + 384.0;
        int resolution = 2048;
        double range = far - near;

        for (double[] center : CENTERS) {
            for (double[] light : LIGHTS) {
                DirectionalShadowCamera.Camera camera = DirectionalShadowCamera.create(
                        center[0], center[1], center[2], light[0], light[1], light[2], half, near, far, resolution);
                double length = Math.sqrt(light[0] * light[0] + light[1] * light[1] + light[2] * light[2]);
                double[] toSun = {light[0] / length, light[1] / length, light[2] / length};
                float[] projection = camera.projectionMatrix();
                // What the shader uses: positions relative to the player camera (the requested centre).
                float[] playerView = DirectionalShadowCamera.viewRelativeTo(camera, near, far, center[0], center[1], center[2]);
                float[] vp = ShadowCameraMatrices.multiply(projection, playerView);
                // What the depth pass uses: positions relative to the snapped centre.
                float[] snappedView = DirectionalShadowCamera.viewRelativeTo(camera, near, far,
                        camera.centerX(), camera.centerY(), camera.centerZ());
                float[] snappedVp = ShadowCameraMatrices.multiply(projection, snappedView);

                // The player camera sits within about a texel of the map centre and at mid depth.
                double[] focus = project(vp, 0, 0, 0);
                check(Math.abs(focus[0] - 0.5) < 1.0 / resolution && Math.abs(focus[1] - 0.5) < 1.0 / resolution,
                        "player position is within a texel of the map centre: " + focus[0] + "," + focus[1]);
                check(Math.abs(focus[2] - 0.5) < 1.0e-6, "player position is at mid depth: " + focus[2]);
                double[] snappedFocus = project(snappedVp, 0, 0, 0);
                check(Math.abs(snappedFocus[0] - 0.5) < 1.0e-6 && Math.abs(snappedFocus[1] - 0.5) < 1.0e-6
                        && Math.abs(snappedFocus[2] - 0.5) < 1.0e-6, "snapped centre is exactly the map centre");

                // The same world point must land on the same texture coordinate through both paths:
                // relative to the player (q) or relative to the snapped centre (q + player - snapped).
                double[] world = {7.25, -4.5, 11.75};
                double[] viaPlayer = project(vp, world[0], world[1], world[2]);
                double[] viaSnapped = project(snappedVp,
                        world[0] + (center[0] - camera.centerX()),
                        world[1] + (center[1] - camera.centerY()),
                        world[2] + (center[2] - camera.centerZ()));
                for (int i = 0; i < 3; i++) {
                    check(Math.abs(viaPlayer[i] - viaSnapped[i]) < 2.0e-6, "player-relative and snapped-relative paths agree");
                }

                // Moving a point toward the sun by d blocks must reduce its stored depth by d / depthRange.
                double d = 20.0;
                double[] base = {3.0, -2.0, 5.0};
                double[] a = project(vp, base[0], base[1], base[2]);
                double[] b = project(vp, base[0] + toSun[0] * d, base[1] + toSun[1] * d, base[2] + toSun[2] * d);
                check(Math.abs((a[2] - b[2]) - d / range) < 2.0e-5, "depth is linear in blocks toward the sun: expected "
                        + d / range + " got " + (a[2] - b[2]));
                check(Math.abs(a[0] - b[0]) < 1.0e-5 && Math.abs(a[1] - b[1]) < 1.0e-5,
                        "moving along the light direction does not change the texture coordinate");

                // Moving one texel's worth of world units across the map moves the coordinate by exactly one texel.
                double texel = camera.worldUnitsPerTexel();
                check(Math.abs(texel - 2.0 * half / resolution) < 1.0e-9, "worldUnitsPerTexel matches 2*half/resolution");
                double[] right = anyPerpendicular(toSun);
                double[] up = cross(toSun, right);
                // Both vectors are perpendicular to the light, so they span the map plane: one texel of
                // world movement along either must move the texture coordinate by exactly one texel.
                double[] c = project(vp, base[0] + right[0] * texel, base[1] + right[1] * texel, base[2] + right[2] * texel);
                double[] e = project(vp, base[0] + up[0] * texel, base[1] + up[1] * texel, base[2] + up[2] * texel);
                check(Math.abs(Math.hypot(c[0] - a[0], c[1] - a[1]) - 1.0 / resolution) < 2.0e-6,
                        "one texel of world movement along one map axis is one texel of texture movement");
                check(Math.abs(Math.hypot(e[0] - a[0], e[1] - a[1]) - 1.0 / resolution) < 2.0e-6,
                        "one texel of world movement along the other map axis is one texel of texture movement");
                check(Math.abs(c[2] - a[2]) < 1.0e-6 && Math.abs(e[2] - a[2]) < 1.0e-6,
                        "movement across the map does not change depth");

                // Points beyond the coverage fall outside [0,1] so the shader treats them as lit.
                double[] far1 = project(vp, right[0] * (half * 1.5), right[1] * (half * 1.5), right[2] * (half * 1.5));
                double[] far2 = project(vp, up[0] * (half * 1.5), up[1] * (half * 1.5), up[2] * (half * 1.5));
                check(outside(far1) || outside(far2), "far points are outside the shadow map");
            }
        }

        // Inverting the scene's view matrix recovers camera-relative world positions, including view bobbing.
        double yaw = Math.toRadians(37.0), pitch = Math.toRadians(-12.0), roll = Math.toRadians(1.5);
        float[] view = multiply(multiply(rotationZ(roll), rotationX(pitch)), rotationY(yaw));
        view[12] += 0.21f; view[13] -= 0.37f; view[14] += 0.05f; // bob translation
        float[] inverse = Matrix4Inverse.invert(view);
        double[] relWorld = {12.5, -3.25, -40.0};
        double[] viewSpace = transform(view, relWorld);
        double[] recovered = transform(inverse, viewSpace);
        for (int i = 0; i < 3; i++) {
            check(Math.abs(recovered[i] - relWorld[i]) < 1.0e-3, "view inverse recovers the camera-relative position");
        }
        System.out.println("ShadowSpaceMathSelfTest: " + checks + " checks passed");
    }

    /** Projects a camera-relative world position; returns {u, v, depth01} as the shader would read them. */
    private static double[] project(float[] m, double x, double y, double z) {
        double[] clip = transform4(m, x, y, z);
        return new double[] {clip[0] / clip[3] * 0.5 + 0.5, clip[1] / clip[3] * 0.5 + 0.5, clip[2] / clip[3] * 0.5 + 0.5};
    }

    private static boolean outside(double[] coord) {
        return coord[0] <= 0 || coord[0] >= 1 || coord[1] <= 0 || coord[1] >= 1;
    }

    private static double[] transform4(float[] m, double x, double y, double z) {
        double[] out = new double[4];
        for (int row = 0; row < 4; row++) {
            out[row] = m[row] * x + m[4 + row] * y + m[8 + row] * z + m[12 + row];
        }
        return out;
    }

    private static double[] transform(float[] m, double[] v) {
        double[] r = transform4(m, v[0], v[1], v[2]);
        return new double[] {r[0], r[1], r[2]};
    }

    private static double[] anyPerpendicular(double[] v) {
        double[] axis = Math.abs(v[1]) < 0.9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
        double[] p = cross(v, axis);
        double n = Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
        return new double[] {p[0] / n, p[1] / n, p[2] / n};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static float[] rotationX(double a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[] {1, 0, 0, 0, 0, c, s, 0, 0, -s, c, 0, 0, 0, 0, 1};
    }

    private static float[] rotationY(double a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[] {c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1};
    }

    private static float[] rotationZ(double a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[] {c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    private static float[] multiply(float[] l, float[] r) { return ShadowCameraMatrices.multiply(l, r); }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
