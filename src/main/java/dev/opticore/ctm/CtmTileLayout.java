package dev.opticore.ctm;

/**
 * Maps a {@link ConnectionMask} to the tile number (0..46) of the standard 47-tile "ctm" template.
 *
 * Provenance: the pairing of the 47 visual cases with tile numbers is a file-format convention used by
 * MCPatcher/OptiFine resource packs. It was derived from, and is checked against, the open-source
 * Continuity mod (PepperCode1/Continuity, branch 1.20.1/dev, CtmSpriteProvider.SPRITE_INDEX_MAP, LGPL-3.0):
 * all 256 masks agree. The reference table itself is not copied; only this 47-entry pairing is stored, and the
 * test keeps a SHA-256 fingerprint of the reference expansion. It has NOT been compared with OptiFine's own
 * (closed) implementation or with a rendered resource pack.
 *
 * Tile semantics worth knowing: tile 0 = no neighbours, tile 26 = all eight neighbours.
 */
public final class CtmTileLayout {
    public static final int TILE_COUNT = 47;

    /** Canonical {@link ConnectionMask} value of each tile, indexed by tile number. */
    private static final int[] CANONICAL_MASK_OF_TILE = {
            0, 4, 68, 64, 20, 80, 21, 84, 87, 93, 245, 215, 16, 28, 124, 112,
            5, 65, 69, 81, 213, 117, 125, 95, 17, 31, 255, 241, 29, 116, 23, 92,
            247, 223, 119, 221, 1, 7, 199, 193, 71, 209, 197, 113, 253, 127, 85
    };

    private static final int[] TILE_OF_MASK = new int[256];

    static {
        java.util.Arrays.fill(TILE_OF_MASK, -1);
        for (int tile = 0; tile < TILE_COUNT; tile++) {
            int canon = CANONICAL_MASK_OF_TILE[tile];
            for (int m = 0; m < 256; m++) {
                if (ConnectionMask.canonical(m) == canon) TILE_OF_MASK[m] = tile;
            }
        }
        for (int m = 0; m < 256; m++) {
            if (TILE_OF_MASK[m] < 0) throw new ExceptionInInitializerError("CTM layout does not cover mask " + m);
        }
    }

    private CtmTileLayout() {}

    /** Tile number 0..46 for any 8-bit connection mask (corners that cannot show are ignored). */
    public static int tileFor(int mask) {
        return TILE_OF_MASK[mask & 0xFF];
    }

    /** The canonical connection mask a tile depicts. */
    public static int canonicalMask(int tile) {
        if (tile < 0 || tile >= TILE_COUNT) throw new IllegalArgumentException("tile " + tile);
        return CANONICAL_MASK_OF_TILE[tile];
    }
}
