package dev.opticore.ctm;

import dev.opticore.ctm.CtmUvRemapper.SpriteUv;

import java.util.Arrays;
import java.util.Random;

public final class CtmQuadUvSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    static final SpriteUv A = new SpriteUv(0.0625f, 0.125f, 0.125f, 0.1875f);
    static final SpriteUv B = new SpriteUv(0.1875f, 0f, 0.25f, 0.0625f);

    static int[] quad(SpriteUv s, long seed) {
        Random r = new Random(seed); int[] v = new int[32];
        float[][] uv = { {s.u0(), s.v0()}, {s.u0(), s.v1()}, {s.u1(), s.v1()}, {s.u1(), s.v0()} };
        for (int i = 0; i < 4; i++) {
            v[i * 8] = Float.floatToRawIntBits(r.nextFloat());      // x
            v[i * 8 + 1] = Float.floatToRawIntBits(r.nextFloat());  // y
            v[i * 8 + 2] = Float.floatToRawIntBits(r.nextFloat());  // z
            v[i * 8 + 3] = r.nextInt();                              // color
            v[i * 8 + 4] = Float.floatToRawIntBits(uv[i][0]);        // u
            v[i * 8 + 5] = Float.floatToRawIntBits(uv[i][1]);        // v
            v[i * 8 + 6] = r.nextInt();                              // light
            v[i * 8 + 7] = r.nextInt();                              // normal
        }
        return v;
    }

    public static void main(String[] args) {
        for (int seed = 0; seed < 6; seed++) { // one synthetic quad per face direction
            int[] in = quad(A, seed), copy = in.clone();
            int[] out = CtmQuadUv.remapVertices(in, A, B);
            check("quad " + seed + ": remap succeeds", out != null && out.length == 32);
            check("quad " + seed + ": input is never mutated", Arrays.equals(in, copy));
            boolean otherFieldsSame = true, uvOk = true;
            for (int i = 0; i < 4; i++) for (int f = 0; f < 8; f++) {
                if (f == 4 || f == 5) continue;
                otherFieldsSame &= out[i * 8 + f] == in[i * 8 + f];
            }
            float[][] exp = { {B.u0(), B.v0()}, {B.u0(), B.v1()}, {B.u1(), B.v1()}, {B.u1(), B.v0()} };
            for (int i = 0; i < 4; i++) {
                uvOk &= Math.abs(Float.intBitsToFloat(out[i * 8 + 4]) - exp[i][0]) < 1e-6f;
                uvOk &= Math.abs(Float.intBitsToFloat(out[i * 8 + 5]) - exp[i][1]) < 1e-6f;
            }
            check("quad " + seed + ": position/colour/light/normal untouched", otherFieldsSame);
            check("quad " + seed + ": UVs land on the target sprite corners", uvOk);
            check("quad " + seed + ": result is a new array", out != in);
        }
        check("wrong vertex count refused", CtmQuadUv.remapVertices(new int[24], A, B) == null);
        check("null vertices refused", CtmQuadUv.remapVertices(null, A, B) == null);
        int[] nan = quad(A, 9); nan[4] = Float.floatToRawIntBits(Float.NaN);
        check("NaN UV refused", CtmQuadUv.remapVertices(nan, A, B) == null);
        int[] stray = quad(A, 10); stray[13] = Float.floatToRawIntBits(0.9f);
        check("vertex outside its sprite refused (quad does not use that sprite)", CtmQuadUv.remapVertices(stray, A, B) == null);
        check("quad from another sprite refused", CtmQuadUv.remapVertices(quad(B, 11), A, B) == null);
        check("degenerate target refused", CtmQuadUv.remapVertices(quad(A, 12), A, new SpriteUv(0.1f, 0.1f, 0.1f, 0.2f)) == null);
        int[] id = CtmQuadUv.remapVertices(quad(A, 13), A, A);
        check("remap onto the same sprite is the identity", id != null && Arrays.equals(id, quad(A, 13)));
        int[] round = CtmQuadUv.remapVertices(CtmQuadUv.remapVertices(quad(A, 14), A, B), B, A);
        boolean rt = round != null;
        if (rt) for (int i = 0; i < 4; i++) rt &= Math.abs(Float.intBitsToFloat(round[i*8+4]) - Float.intBitsToFloat(quad(A, 14)[i*8+4])) < 1e-6f;
        check("A -> B -> A round-trips", rt);

        System.out.println("CtmQuadUvSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
