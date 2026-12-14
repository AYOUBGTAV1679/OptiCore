package dev.opticore.client.shader;

import java.util.Random;

/** Geometry, winding, precision and budget checks for the entity shadow casters. */
public final class ShadowEntityCastersSelfTest {
    private static int checks;

    public static void main(String[] args) {
        mesh();
        winding();
        precision();
        rejects();
        budget();
        shaders();
        System.out.println("ShadowEntityCastersSelfTest: " + checks + " checks passed");
    }

    private static void mesh() {
        float[] out = new float[ShadowBoxMesh.FLOATS_PER_BOX * 2];
        int end = ShadowBoxMesh.appendBox(out, 0, -1, 2, 3, 1, 5, 4, 0, 0, 0);
        check(end == ShadowBoxMesh.FLOATS_PER_BOX, "one box writes 12 triangles of 3 vertices of 3 floats");
        check(ShadowBoxMesh.FLOATS_PER_BOX == 108, "108 floats per box");
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = minX, maxY = maxX, minZ = minX, maxZ = maxX;
        for (int i = 0; i < end; i += 3) {
            minX = Math.min(minX, out[i]); maxX = Math.max(maxX, out[i]);
            minY = Math.min(minY, out[i + 1]); maxY = Math.max(maxY, out[i + 1]);
            minZ = Math.min(minZ, out[i + 2]); maxZ = Math.max(maxZ, out[i + 2]);
        }
        check(minX == -1 && maxX == 1 && minY == 2 && maxY == 5 && minZ == 3 && maxZ == 4, "vertices span exactly the box");
        int second = ShadowBoxMesh.appendBox(out, end, 0, 0, 0, 1, 1, 1, 0, 0, 0);
        check(second == 2 * ShadowBoxMesh.FLOATS_PER_BOX, "boxes append one after another");
        // Every one of the 8 corners is used.
        java.util.Set<String> corners = new java.util.HashSet<>();
        for (int i = 0; i < end; i += 3) corners.add(out[i] + "," + out[i + 1] + "," + out[i + 2]);
        check(corners.size() == 8, "a box has 8 distinct corners");
    }

    /** Each triangle's normal must point away from the box centre: that is what front-face culling relies on. */
    private static void winding() {
        Random random = new Random(7);
        for (int round = 0; round < 200; round++) {
            double cx = random.nextDouble() * 100 - 50, cy = random.nextDouble() * 100 - 50, cz = random.nextDouble() * 100 - 50;
            double w = 0.1 + random.nextDouble() * 4, h = 0.1 + random.nextDouble() * 4, d = 0.1 + random.nextDouble() * 4;
            float[] out = new float[ShadowBoxMesh.FLOATS_PER_BOX];
            ShadowBoxMesh.appendBox(out, 0, cx, cy, cz, cx + w, cy + h, cz + d, cx, cy, cz);
            double mx = w / 2, my = h / 2, mz = d / 2; // box centre relative to the origin used for the vertices
            for (int t = 0; t < 12; t++) {
                int i = t * 9;
                double ux = out[i + 3] - out[i], uy = out[i + 4] - out[i + 1], uz = out[i + 5] - out[i + 2];
                double vx = out[i + 6] - out[i], vy = out[i + 7] - out[i + 1], vz = out[i + 8] - out[i + 2];
                double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
                double outX = out[i] - mx, outY = out[i + 1] - my, outZ = out[i + 2] - mz;
                check(nx * outX + ny * outY + nz * outZ > 0, "triangle " + t + " faces outward (round " + round + ")");
                check(Math.sqrt(nx * nx + ny * ny + nz * nz) > 1e-9, "no degenerate triangles");
            }
        }
    }

    private static void precision() {
        // Far from the origin the subtraction must happen in double precision.
        double x = 29_999_000.25, y = 70.5, z = -29_998_000.75;
        float[] out = new float[ShadowBoxMesh.FLOATS_PER_BOX];
        ShadowBoxMesh.appendBox(out, 0, x, y, z, x + 0.6, y + 1.8, z + 0.6, x + 0.1, y, z - 0.2);
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (int i = 0; i < out.length; i += 3) { min = Math.min(min, out[i]); max = Math.max(max, out[i]); }
        check(Math.abs(min - (-0.1f)) < 1e-6f && Math.abs(max - 0.5f) < 1e-6f, "x extent is exact next to the centre at 30 million blocks: " + min + " " + max);
    }

    private static void rejects() {
        float[] out = new float[ShadowBoxMesh.FLOATS_PER_BOX];
        expectFailure(() -> ShadowBoxMesh.appendBox(out, 0, 1, 0, 0, 0, 1, 1, 0, 0, 0), "inverted box");
        expectFailure(() -> ShadowBoxMesh.appendBox(out, 0, Double.NaN, 0, 0, 1, 1, 1, 0, 0, 0), "NaN");
        expectFailure(() -> ShadowBoxMesh.appendBox(out, 0, 0, 0, 0, 1, 1, Double.POSITIVE_INFINITY, 0, 0, 0), "infinite");
        expectFailure(() -> ShadowBoxMesh.appendBox(out, 0, 0, 0, 0, 1, 1, 1, Double.NaN, 0, 0), "NaN centre");
        expectFailure(() -> ShadowBoxMesh.appendBox(out, 1, 0, 0, 0, 1, 1, 1, 0, 0, 0), "buffer too small for the offset");
        expectFailure(() -> ShadowBoxMesh.appendBox(out, -1, 0, 0, 0, 1, 1, 1, 0, 0, 0), "negative offset");
        // A degenerate (flat) box is allowed: a sign has almost no thickness.
        ShadowBoxMesh.appendBox(out, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0);
        check(true, "flat box allowed");
    }

    private static void budget() {
        check(ShadowCasterBudget.nearest(new double[] {5, 1, 3}, 2).length == 2, "limit is respected");
        check(java.util.Arrays.equals(ShadowCasterBudget.nearest(new double[] {5, 1, 3}, 2), new int[] {1, 2}), "nearest first");
        check(java.util.Arrays.equals(ShadowCasterBudget.nearest(new double[] {5, 1, 3}, 10), new int[] {1, 2, 0}), "limit above count keeps all, ordered");
        check(ShadowCasterBudget.nearest(new double[] {1, 2}, 0).length == 0, "zero limit keeps none");
        check(ShadowCasterBudget.nearest(new double[0], 5).length == 0, "empty input");
        check(java.util.Arrays.equals(ShadowCasterBudget.nearest(new double[] {2, 2, 2}, 2), new int[] {0, 1}), "ties keep their original order");
        check(java.util.Arrays.equals(ShadowCasterBudget.nearest(new double[] {Double.NaN, 4, Double.POSITIVE_INFINITY, 1}, 5), new int[] {3, 1}), "NaN and infinite distances are never selected");
        Random random = new Random(11);
        for (int round = 0; round < 200; round++) {
            int n = random.nextInt(300);
            double[] d = new double[n];
            for (int i = 0; i < n; i++) d[i] = random.nextInt(50);
            int limit = random.nextInt(320);
            int[] picked = ShadowCasterBudget.nearest(d, limit);
            check(picked.length == Math.min(limit, n), "kept count");
            double[] sorted = d.clone();
            java.util.Arrays.sort(sorted);
            for (int i = 0; i < picked.length; i++) check(d[picked[i]] == sorted[i], "kept distances are the smallest ones");
            java.util.Set<Integer> unique = new java.util.HashSet<>();
            for (int p : picked) check(unique.add(p), "no index twice");
        }
    }

    private static void shaders() {
        check(ShadowEntityShaders.VERTEX.startsWith("#version 150") && ShadowEntityShaders.FRAGMENT.startsWith("#version 150"), "GLSL 150 like the other shaders");
        check(ShadowEntityShaders.VERTEX.contains("in vec3 Position;") && ShadowEntityShaders.VERTEX.contains("uniform mat4 uShadowViewProjection;"), "names the renderer binds");
        check(!ShadowEntityShaders.FRAGMENT.contains("out "), "the fragment stage writes no colour");
    }

    private static void expectFailure(Runnable action, String label) {
        try { action.run(); } catch (IllegalArgumentException expected) { check(true, label); return; }
        throw new AssertionError("expected IllegalArgumentException: " + label);
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
