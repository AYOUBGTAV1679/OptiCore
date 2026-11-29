package dev.opticore.ctm;

import dev.opticore.ctm.CtmUvRemapper.SpriteUv;

import java.util.Arrays;

public final class CtmUvRemapperSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-6f; }
    static boolean near(float[] a, float[] b) { for (int i = 0; i < a.length; i++) if (!near(a[i], b[i])) return false; return true; }

    // 256x256 atlas: sprite A = 16x16 at pixel (16,32); sprite B = 16x16 at pixel (48,0)
    static final SpriteUv A = new SpriteUv(16 / 256f, 32 / 256f, 32 / 256f, 48 / 256f);
    static final SpriteUv B = new SpriteUv(48 / 256f, 0f, 64 / 256f, 16 / 256f);

    static float[] fullQuad(SpriteUv s) { return new float[]{ s.u0(), s.v0(), s.u0(), s.v1(), s.u1(), s.v1(), s.u1(), s.v0() }; }

    public static void main(String[] args) {
        float[] out = new float[8];
        check("full face moves exactly onto the target sprite", CtmUvRemapper.remapQuad(fullQuad(A), A, B, out) && near(out, fullQuad(B)));

        float[] half = { A.u0(), A.v0(), A.u0(), (A.v0() + A.v1()) / 2, A.u1(), (A.v0() + A.v1()) / 2, A.u1(), A.v0() };
        float[] expectHalf = { B.u0(), B.v0(), B.u0(), (B.v0() + B.v1()) / 2, B.u1(), (B.v0() + B.v1()) / 2, B.u1(), B.v0() };
        check("partial quad keeps its relative position", CtmUvRemapper.remapQuad(half, A, B, out) && near(out, expectHalf));

        float[] id = fullQuad(A);
        check("same sprite is the identity", CtmUvRemapper.remapQuad(id, A, A, out) && near(out, id));

        float[] inPlace = fullQuad(A);
        check("in-place remap works", CtmUvRemapper.remapQuad(inPlace, A, B, inPlace) && near(inPlace, fullQuad(B)));

        float[] back = new float[8];
        float[] q = { 0.07f, 0.13f, 0.07f, 0.17f, 0.11f, 0.17f, 0.11f, 0.13f };
        CtmUvRemapper.remapQuad(q, A, B, out);
        check("A->B->A round-trips", CtmUvRemapper.remapQuad(out, B, A, back) && near(back, q));

        SpriteUv flipped = new SpriteUv(B.u1(), B.v0(), B.u0(), B.v1());
        check("flipped target mirrors u", CtmUvRemapper.remapQuad(fullQuad(A), A, flipped, out) && near(out[0], B.u1()) && near(out[4], B.u0()));

        SpriteUv bigTarget = new SpriteUv(0f, 0f, 0.5f, 0.5f);
        check("different target size scales", CtmUvRemapper.remapQuad(fullQuad(A), A, bigTarget, out) && near(out, fullQuad(bigTarget)));

        // refusals leave the output untouched
        float[] sentinel = new float[8]; Arrays.fill(sentinel, 7f);
        float[] bad = fullQuad(A); bad[3] = Float.NaN;
        float[] copy = sentinel.clone();
        check("NaN input refused, output untouched", !CtmUvRemapper.remapQuad(bad, A, B, copy) && Arrays.equals(copy, sentinel));
        bad = fullQuad(A); bad[0] = Float.POSITIVE_INFINITY;
        check("infinite input refused", !CtmUvRemapper.remapQuad(bad, A, B, copy));
        float[] outside = fullQuad(A); outside[0] = A.u0() - 0.01f;
        check("vertex outside the source sprite refused", !CtmUvRemapper.remapQuad(outside, A, B, copy) && Arrays.equals(copy, sentinel));
        float[] edge = fullQuad(A); edge[0] = A.u0() - 0.0005f * (A.u1() - A.u0());
        check("tiny overshoot within tolerance accepted", CtmUvRemapper.remapQuad(edge, A, B, out));
        check("degenerate source refused", !CtmUvRemapper.remapQuad(fullQuad(A), new SpriteUv(0.1f, 0.1f, 0.1f, 0.2f), B, copy));
        check("degenerate target refused", !CtmUvRemapper.remapQuad(fullQuad(A), A, new SpriteUv(0.1f, 0.2f, 0.3f, 0.2f), copy));
        check("NaN sprite bounds refused", !CtmUvRemapper.remapQuad(fullQuad(A), new SpriteUv(Float.NaN, 0, 1, 1), B, copy));
        check("wrong array length refused", !CtmUvRemapper.remapQuad(new float[6], A, B, copy) && !CtmUvRemapper.remapQuad(fullQuad(A), A, B, new float[4]));
        check("null arguments refused", !CtmUvRemapper.remapQuad(null, A, B, copy) && !CtmUvRemapper.remapQuad(fullQuad(A), null, B, copy));
        check("a failing partial remap never half-writes the output", !CtmUvRemapper.remapQuad(
                new float[]{ A.u0(), A.v0(), A.u0(), A.v1(), A.u1(), A.v1(), 99f, 99f }, A, B, copy) && Arrays.equals(copy, sentinel));

        System.out.println("CtmUvRemapperSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
