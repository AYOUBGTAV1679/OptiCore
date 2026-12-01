package dev.opticore.client.shader;

import java.util.Random;

public final class ShadowFoundationsSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    static float[] transform(float[] m, double x, double y, double z) { // column-major, w = 1
        return new float[]{
                (float) (m[0] * x + m[4] * y + m[8] * z + m[12]), (float) (m[1] * x + m[5] * y + m[9] * z + m[13]),
                (float) (m[2] * x + m[6] * y + m[10] * z + m[14]), (float) (m[3] * x + m[7] * y + m[11] * z + m[15])};
    }

    /** Independent oracle: build the light basis in the test and measure a point in light space. */
    static double[] lightSpace(double[] light, double[] center, double[] p) {
        double len = Math.sqrt(light[0] * light[0] + light[1] * light[1] + light[2] * light[2]);
        double[] l = {light[0] / len, light[1] / len, light[2] / len};
        double[] fwd = {-l[0], -l[1], -l[2]};
        double[] up = Math.abs(fwd[1]) > 0.95 ? new double[]{0, 0, 1} : new double[]{0, 1, 0};
        double[] right = {fwd[1] * up[2] - fwd[2] * up[1], fwd[2] * up[0] - fwd[0] * up[2], fwd[0] * up[1] - fwd[1] * up[0]};
        double rl = Math.sqrt(right[0] * right[0] + right[1] * right[1] + right[2] * right[2]);
        for (int i = 0; i < 3; i++) right[i] /= rl;
        double[] tu = {right[1] * fwd[2] - right[2] * fwd[1], right[2] * fwd[0] - right[0] * fwd[2], right[0] * fwd[1] - right[1] * fwd[0]};
        double[] d = {p[0] - center[0], p[1] - center[1], p[2] - center[2]};
        return new double[]{d[0] * right[0] + d[1] * right[1] + d[2] * right[2],
                d[0] * tu[0] + d[1] * tu[1] + d[2] * tu[2],
                d[0] * l[0] + d[1] * l[1] + d[2] * l[2]}; // x, y, distance toward the light
    }

    public static void main(String[] args) {
        double half = 64, near = 1, far = 400;
        double[][] lights = {{0.3, 0.8, 0.2}, {1, 0.1, 0}, {-0.5, 0.6, 0.6}, {0, 1, 0}, {0.2, -0.9, 0.1}};
        Random r = new Random(7);
        boolean noFalseNegative = true, trueRejectsHappen = false, someAccepted = false;
        for (double[] light : lights) {
            for (double[] center : new double[][]{{0, 70, 0}, {12345.5, 64, -9876.25}, {-2_000_000.7, 90, 2_000_000.3}}) {
                var cam = DirectionalShadowCamera.create(center[0], center[1], center[2], light[0], light[1], light[2], half, near, far, 2048);
                double[] c = {cam.centerX(), cam.centerY(), cam.centerZ()};
                for (int i = 0; i < 400; i++) {
                    double[] lo = {c[0] + r.nextDouble() * 500 - 250, c[1] + r.nextDouble() * 500 - 250, c[2] + r.nextDouble() * 500 - 250};
                    double[] hi = {lo[0] + r.nextDouble() * 20, lo[1] + r.nextDouble() * 20, lo[2] + r.nextDouble() * 20};
                    boolean verdict = ShadowCasterCulling.mayCastShadow(cam, half, near, far, lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]);
                    boolean sampledHit = false;
                    for (int s = 0; s < 60 && !sampledHit; s++) {
                        double[] p = {lo[0] + (hi[0] - lo[0]) * r.nextDouble(), lo[1] + (hi[1] - lo[1]) * r.nextDouble(), lo[2] + (hi[2] - lo[2]) * r.nextDouble()};
                        double[] q = lightSpace(light, c, p); // q[2] = distance toward the light (positive = light side)
                        sampledHit = Math.abs(q[0]) <= half && Math.abs(q[1]) <= half && q[2] >= -(far - (near + (far - near) / 2));
                    }
                    if (sampledHit && !verdict) noFalseNegative = false;
                    if (!verdict) trueRejectsHappen = true; else someAccepted = true;
                }
            }
        }
        check("never rejects a box that has a point shading the volume (5 lights x 3 distant centres x 400 boxes)", noFalseNegative);
        check("it does reject boxes that cannot shade the volume", trueRejectsHappen && someAccepted);

        var cam = DirectionalShadowCamera.create(0, 64, 0, 0, 1, 0, 32, 1, 200, 1024);
        check("box at the focus point is a caster", ShadowCasterCulling.mayCastShadow(cam, 32, 1, 200, -1, 63, -1, 1, 65, 1));
        check("box high above the focus (light side) still casts", ShadowCasterCulling.mayCastShadow(cam, 32, 1, 200, -1, 150, -1, 1, 160, 1));
        check("box far to the side does not", !ShadowCasterCulling.mayCastShadow(cam, 32, 1, 200, 500, 64, 0, 510, 70, 10));
        check("box far below the far plane does not", !ShadowCasterCulling.mayCastShadow(cam, 32, 1, 200, -1, -500, -1, 1, -490, 1));
        check("inverted or NaN box is rejected", !ShadowCasterCulling.mayCastShadow(cam, 32, 1, 200, 5, 0, 0, 1, 1, 1)
                && !ShadowCasterCulling.mayCastShadow(cam, 32, 1, 200, Double.NaN, 0, 0, 1, 1, 1));

        // quality plan
        var p = ShadowQualityPlan.plan(2048, 96, 16384, 64L << 20, 384);
        check("normal request is kept", p.resolution() == 2048 && !p.degraded() && p.halfExtent() == 96);
        check("texel size and depth range are consistent", Math.abs(p.worldUnitsPerTexel() - 192.0 / 2048) < 1e-12 && p.far() > p.near() + 2 * 96);
        check("non power-of-two request rounds down", ShadowQualityPlan.plan(3000, 64, 16384, 1L << 30, 384).resolution() == 2048);
        check("texture size limit lowers the resolution", ShadowQualityPlan.plan(8192, 64, 2048, 1L << 30, 384).resolution() == 2048
                && ShadowQualityPlan.plan(8192, 64, 2048, 1L << 30, 384).degraded());
        var tight = ShadowQualityPlan.plan(4096, 64, 16384, 8L << 20, 384);
        check("memory budget lowers the resolution until it fits", tight.resolution() == 1024 && tight.estimatedDepthBytes() <= 8L << 20 && tight.degraded());
        var impossible = ShadowQualityPlan.plan(4096, 64, 16384, 1000, 384);
        check("impossible budget disables shadows instead of returning an allocatable target",
                !impossible.enabled() && impossible.resolution() == 0 && impossible.estimatedDepthBytes() == 0
                        && impossible.notes().stream().anyMatch(n -> n.contains("memory budget")));
        var undersizedTexture = ShadowQualityPlan.plan(1024, 64, 128, 1L << 30, 384);
        check("hardware texture limits below the minimum disable shadows",
                !undersizedTexture.enabled() && undersizedTexture.resolution() == 0
                        && undersizedTexture.notes().stream().anyMatch(n -> n.contains("Maximum texture size")));
        check("distance is clamped to the supported range", ShadowQualityPlan.plan(1024, 5, 4096, 1L << 30, 384).halfExtent() == 16
                && ShadowQualityPlan.plan(1024, 99999, 4096, 1L << 30, 384).halfExtent() == 512 && ShadowQualityPlan.plan(1024, Double.NaN, 4096, 1L << 30, 384).halfExtent() == 16);
        check("blocky shadows are called out", ShadowQualityPlan.plan(256, 512, 4096, 1L << 30, 384).notes().stream().anyMatch(n -> n.contains("blocky")));
        check("tiny and zero requests are clamped", ShadowQualityPlan.plan(0, 64, 0, 1L << 30, 384).resolution() == 256 && ShadowQualityPlan.plan(-5, 64, 0, 1L << 30, 0).far() > 0);
        check("estimate is 4 bytes per texel", ShadowQualityPlan.depthBytes(1024) == 4L * 1024 * 1024);

        // uniforms
        var u = ShadowUniforms.from(cam);
        boolean inverses = true;
        for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
            double mv = 0, pr = 0;
            for (int k = 0; k < 4; k++) { mv += u.shadowModelView()[k * 4 + j] * u.shadowModelViewInverse()[i * 4 + k];
                pr += u.shadowProjection()[k * 4 + j] * u.shadowProjectionInverse()[i * 4 + k]; }
            inverses &= Math.abs(mv - (i == j ? 1 : 0)) < 1e-4 && Math.abs(pr - (i == j ? 1 : 0)) < 1e-4;
        }
        check("model-view and projection inverses multiply back to identity", inverses);
        float[] clip = transform(u.shadowProjection(), 0, 0, 0);
        float[] eye = transform(u.shadowModelView(), cam.centerX(), cam.centerY(), cam.centerZ());
        float[] ndc = transform(u.shadowProjection(), eye[0], eye[1], eye[2]);
        check("the focus point lands at the middle of the shadow map in x/y and mid depth", Math.abs(ndc[0]) < 1e-4 && Math.abs(ndc[1]) < 1e-4 && Math.abs(ndc[2]) < 1e-3 && clip.length == 4);
        float[] edge = transform(u.shadowProjection(), 32, 0, eye[2]);
        check("a point one half-extent to the side lands on the map edge", Math.abs(edge[0] - 1.0f) < 1e-4);
        float[] a = u.shadowModelView(); a[0] = 99f;
        check("accessors return copies", u.shadowModelView()[0] != 99f);
        boolean rejectsBadShadowMatrices = false;
        try {
            new ShadowUniforms(new float[15], new float[16], new float[16], new float[16]);
        } catch (IllegalArgumentException expected) {
            rejectsBadShadowMatrices = true;
        }
        check("shadow uniforms reject matrices with the wrong size", rejectsBadShadowMatrices);
        boolean rejectsNonFiniteShadowMatrices = false;
        float[] invalidShadowMatrix = ShadowCameraMatrices.identity();
        invalidShadowMatrix[7] = Float.NaN;
        try {
            new ShadowUniforms(invalidShadowMatrix, ShadowCameraMatrices.identity(),
                    ShadowCameraMatrices.identity(), ShadowCameraMatrices.identity());
        } catch (IllegalArgumentException expected) {
            rejectsNonFiniteShadowMatrices = true;
        }
        check("shadow uniforms reject non-finite matrix values", rejectsNonFiniteShadowMatrices);

        System.out.println("ShadowFoundationsSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
