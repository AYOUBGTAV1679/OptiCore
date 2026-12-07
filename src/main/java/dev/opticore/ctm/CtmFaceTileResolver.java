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
        for (CtmFace face : CtmFace.values()) {
            if (!faces.contains(face) || world.groupAt(x, y, z, face) < 0) continue;
            tiles[face.ordinal()] = CtmTileLayout.tileFor(ConnectedTextureMatcher.mask(world, face, x, y, z));
        }
        return tiles;
    }

    /**
     * Tile index (into the rule's tile list) for each face, for any implemented method; -1 leaves the face vanilla.
     * The block itself must belong to the rule's group, otherwise every face is -1.
     *
     * <p>Face-local directions follow {@link CtmFace}: "right" and "up" are as seen when looking at the face from
     * outside, with up = north on the top face and south on the bottom face.</p>
     */
    public static int[] resolve(ConnectedTextureMatcher.WorldView world, CtmRuleCompiler.CompiledRule rule,
                                int x, int y, int z) {
        return resolve(world, rule, rule.faces(), x, y, z);
    }

    /**
     * As {@link #resolve(ConnectedTextureMatcher.WorldView, CtmRuleCompiler.CompiledRule, int, int, int)} but only for
     * {@code faces}, the faces on which this block really shows the rule's texture (texture rules).
     */
    public static int[] resolve(ConnectedTextureMatcher.WorldView world, CtmRuleCompiler.CompiledRule rule,
                                Set<CtmFace> faces, int x, int y, int z) {
        if (rule.method() == CtmMethod.CTM) return resolve(world, faces, x, y, z);
        int[] tiles = new int[CtmFace.values().length];
        java.util.Arrays.fill(tiles, -1);
        for (CtmFace face : CtmFace.values()) {
            if (!faces.contains(face) || !rule.faces().contains(face) || world.groupAt(x, y, z, face) < 0) continue;
            tiles[face.ordinal()] = tileForFace(world, rule, face, x, y, z);
        }
        return tiles;
    }

    /** Index by (lower-or-left connected ? 1 : 0) | (upper-or-right connected ? 2 : 0): none 3, one side 2 or 0, both 1. */
    private static final int[] TWO_SIDED_TILE = {3, 2, 0, 1};

    private static int tileForFace(ConnectedTextureMatcher.WorldView world, CtmRuleCompiler.CompiledRule rule,
                                   CtmFace face, int x, int y, int z) {
        switch (rule.method()) {
            case FIXED:
                return 0;
            case HORIZONTAL: {
                int connections = (ConnectedTextureMatcher.connects(world, face, x, y, z, -1, 0) ? 1 : 0)
                        | (ConnectedTextureMatcher.connects(world, face, x, y, z, 1, 0) ? 2 : 0);
                return TWO_SIDED_TILE[connections];
            }
            case VERTICAL: {
                int connections = (ConnectedTextureMatcher.connects(world, face, x, y, z, 0, -1) ? 1 : 0)
                        | (ConnectedTextureMatcher.connects(world, face, x, y, z, 0, 1) ? 2 : 0);
                return TWO_SIDED_TILE[connections];
            }
            case TOP:
                // Only side faces: the block above joins them, the top and bottom faces never change.
                if (face == CtmFace.UP || face == CtmFace.DOWN) return -1;
                return ConnectedTextureMatcher.connects(world, face, x, y, z, 0, 1) ? 0 : -1;
            case RANDOM:
                return randomIndex(rule, face, x, y, z);
            case REPEAT:
                return repeatIndex(rule, face, x, y, z);
            default:
                throw new IllegalStateException("method " + rule.method() + " is resolved elsewhere");
        }
    }

    private static int randomIndex(CtmRuleCompiler.CompiledRule rule, CtmFace face, int x, int y, int z) {
        int count = rule.tileIds().size();
        if (count == 1) return 0;
        CtmFace shared = rule.symmetry().apply(face);
        long hash = mix64(((long) x * 0x9E3779B97F4A7C15L) ^ ((long) y * 0xC2B2AE3D27D4EB4FL)
                ^ ((long) z * 0x165667B19E3779F9L) ^ ((long) (shared.ordinal() + 1) * 0xD6E8FEB86659FD93L));
        for (int i = 0; i < rule.randomLoops(); i++) hash = mix64(hash + 0x9E3779B97F4A7C15L * (i + 1));
        java.util.List<Integer> weights = rule.weights();
        if (weights.isEmpty()) return (int) Long.remainderUnsigned(hash, count);
        long total = 0;
        for (int weight : weights) total += weight;
        long pick = Long.remainderUnsigned(hash, total);
        for (int i = 0; i < count; i++) {
            pick -= weights.get(i);
            if (pick < 0) return i;
        }
        return count - 1;
    }

    /** SplitMix64 finaliser: a fast, well-distributed 64-bit mix; the same inputs always give the same output. */
    private static long mix64(long value) {
        long z = value;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /**
     * Position of the block within the repeating pattern, using OptiFine's per-face axes: the pattern is laid out so
     * that it reads continuously across a wall (north and east faces run against the x/z axes).
     */
    private static int repeatIndex(CtmRuleCompiler.CompiledRule rule, CtmFace face, int x, int y, int z) {
        CtmFace shared = rule.symmetry().apply(face);
        int column;
        int row;
        switch (shared) {
            case DOWN -> { column = x; row = -z - 1; }
            case UP -> { column = x; row = z; }
            case NORTH -> { column = -x - 1; row = -y; }
            case SOUTH -> { column = x; row = -y; }
            case WEST -> { column = z; row = -y; }
            case EAST -> { column = -z - 1; row = -y; }
            default -> throw new IllegalStateException("face " + shared);
        }
        return Math.floorMod(row, rule.height()) * rule.width() + Math.floorMod(column, rule.width());
    }

    public static boolean anyChange(int[] tiles) {
        for (int t : tiles) if (t >= 0) return true;
        return false;
    }
}
