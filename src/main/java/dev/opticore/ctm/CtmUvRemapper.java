package dev.opticore.ctm;

/**
 * Pure math for moving a quad's atlas UVs from one sprite to another (the step that swaps a block face's
 * texture for a connected-texture tile). Knows nothing about Minecraft types; callers pass the sprites'
 * atlas-space bounds (u0, v0, u1, v1).
 *
 * Safety contract: {@link #remapQuad} refuses (returns false, writes nothing) when any input is non-finite, a
 * sprite is degenerate, or a vertex lies outside the source sprite beyond a small tolerance. That means the quad
 * is not actually using that sprite, so the caller must keep the vanilla quad unchanged.
 */
public final class CtmUvRemapper {
    /** Allowed overshoot outside the source sprite, as a fraction of the sprite's UV extent. */
    public static final float TOLERANCE = 1.0e-3f;

    /** Atlas-space bounds of a sprite. Extents may be negative (flipped) but never zero. */
    public record SpriteUv(float u0, float v0, float u1, float v1) {
        public boolean isValid() {
            return finite(u0) && finite(v0) && finite(u1) && finite(v1) && u1 != u0 && v1 != v0;
        }
    }

    private CtmUvRemapper() {}

    /**
     * Remaps four vertices. {@code uv} holds u,v pairs (length 8). On success the result is written to
     * {@code out} (length 8; may be the same array as {@code uv}) and true is returned.
     */
    public static boolean remapQuad(float[] uv, SpriteUv from, SpriteUv to, float[] out) {
        if (uv == null || out == null || uv.length != 8 || out.length != 8) return false;
        if (from == null || to == null || !from.isValid() || !to.isValid()) return false;
        float du = from.u1() - from.u0(), dv = from.v1() - from.v0();
        float[] tmp = new float[8];
        for (int i = 0; i < 8; i += 2) {
            float u = uv[i], v = uv[i + 1];
            if (!finite(u) || !finite(v)) return false;
            float tu = (u - from.u0()) / du, tv = (v - from.v0()) / dv;
            if (tu < -TOLERANCE || tu > 1 + TOLERANCE || tv < -TOLERANCE || tv > 1 + TOLERANCE) return false;
            tmp[i] = to.u0() + tu * (to.u1() - to.u0());
            tmp[i + 1] = to.v0() + tv * (to.v1() - to.v0());
        }
        System.arraycopy(tmp, 0, out, 0, 8);
        return true;
    }

    private static boolean finite(float f) {
        return !Float.isNaN(f) && !Float.isInfinite(f);
    }
}
