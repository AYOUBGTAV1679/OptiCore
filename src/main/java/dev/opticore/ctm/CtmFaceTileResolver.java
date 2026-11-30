package dev.opticore.ctm;

import java.util.Set;

/** Computes, for one block, the tile number of each of its six faces (-1 = leave the face unchanged). */
public final class CtmFaceTileResolver {
    private CtmFaceTileResolver() {}

    /**
     * @param faces faces the rule applies to
     * @return array indexed by {@link CtmFace#ordinal()} (same order as Minecraft's Direction.get3DDataValue():
     *         down, up, north, south, west, east)
     */
    public static int[] resolve(ConnectedTextureMatcher.WorldView world, Set<CtmFace> faces, int x, int y, int z) {
        int[] tiles = new int[CtmFace.values().length];
        java.util.Arrays.fill(tiles, -1);
        if (world.groupAt(x, y, z) < 0) return tiles;
        for (CtmFace face : CtmFace.values()) {
            if (!faces.contains(face)) continue;
            tiles[face.ordinal()] = CtmTileLayout.tileFor(ConnectedTextureMatcher.mask(world, face, x, y, z));
        }
        return tiles;
    }

    public static boolean anyChange(int[] tiles) {
        for (int t : tiles) if (t >= 0) return true;
        return false;
    }
}
