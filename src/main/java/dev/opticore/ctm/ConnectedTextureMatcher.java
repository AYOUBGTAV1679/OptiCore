package dev.opticore.ctm;

/**
 * Computes the connection mask of a block face from a world view. Pure logic: no Minecraft types.
 *
 * A neighbour connects when it belongs to the same non-negative texture group as the block and the
 * cell in front of the neighbour's face is not an opaque full block (a covered face is not visible,
 * so it must not connect).
 */
public final class ConnectedTextureMatcher {
    /** World access supplied by the integration layer (e.g. backed by a BlockGetter). */
    public interface WorldView {
        /** Texture group id at a position (same id = connect). Negative = never connects (air, other blocks). */
        int groupAt(int x, int y, int z);

        /** True if the block at the position fully hides adjacent faces. */
        boolean isOpaqueFullBlock(int x, int y, int z);
    }

    // clockwise from up: N, NE, E, SE, S, SW, W, NW as (right, up)
    private static final int[][] RU = { {0, 1}, {1, 1}, {1, 0}, {1, -1}, {0, -1}, {-1, -1}, {-1, 0}, {-1, 1} };

    private ConnectedTextureMatcher() {}

    /** Raw 8-bit mask for the given face of the block at (x,y,z). Returns 0 if the block itself is not in a group. */
    public static int mask(WorldView w, CtmFace face, int x, int y, int z) {
        int group = w.groupAt(x, y, z);
        if (group < 0) return 0;
        int mask = 0;
        for (int bit = 0; bit < 8; bit++) {
            int[] o = face.offset(RU[bit][0], RU[bit][1]);
            int px = x + o[0], py = y + o[1], pz = z + o[2];
            if (w.groupAt(px, py, pz) != group) continue;
            if (w.isOpaqueFullBlock(px + face.nx, py + face.ny, pz + face.nz)) continue;
            mask |= 1 << bit;
        }
        return mask;
    }

    /** Convenience: class index 0..46, or -1 if the block is not in a group (use the base texture). */
    public static int classFor(WorldView w, CtmFace face, int x, int y, int z) {
        if (w.groupAt(x, y, z) < 0) return -1;
        return ConnectionMask.classIndex(mask(w, face, x, y, z));
    }
}
