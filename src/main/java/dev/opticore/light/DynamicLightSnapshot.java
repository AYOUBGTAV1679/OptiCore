package dev.opticore.light;

/**
 * Immutable, lock-free view of the dynamic light sources at one moment. Chunk-compile threads call
 * {@link #lightAt} very often, so it must not take locks or allocate: it rejects positions outside the combined
 * influence box first, then scans the (small, bounded) source arrays.
 *
 * Falloff is the same as {@link DynamicLightScheduler#lightAt}: level - floor(distance from the block centre to the source),
 * strongest single source wins.
 */
public final class DynamicLightSnapshot {
    public static final DynamicLightSnapshot EMPTY = new DynamicLightSnapshot(new double[0], new double[0], new double[0], new int[0]);

    private final double[] xs, ys, zs;
    private final int[] levels;
    private final double minX, minY, minZ, maxX, maxY, maxZ;

    DynamicLightSnapshot(double[] xs, double[] ys, double[] zs, int[] levels) {
        this.xs = xs.clone();
        this.ys = ys.clone();
        this.zs = zs.clone();
        this.levels = levels.clone();
        double loX = Double.POSITIVE_INFINITY, loY = loX, loZ = loX, hiX = Double.NEGATIVE_INFINITY, hiY = hiX, hiZ = hiX;
        for (int i = 0; i < levels.length; i++) {
            loX = Math.min(loX, xs[i] - levels[i]); hiX = Math.max(hiX, xs[i] + levels[i]);
            loY = Math.min(loY, ys[i] - levels[i]); hiY = Math.max(hiY, ys[i] + levels[i]);
            loZ = Math.min(loZ, zs[i] - levels[i]); hiZ = Math.max(hiZ, zs[i] + levels[i]);
        }
        this.minX = loX; this.minY = loY; this.minZ = loZ; this.maxX = hiX; this.maxY = hiY; this.maxZ = hiZ;
    }

    public boolean isEmpty() { return levels.length == 0; }
    public int sourceCount() { return levels.length; }

    /** Extra light 0..15 for the block at (bx,by,bz). */
    public int lightAt(int bx, int by, int bz) {
        if (levels.length == 0) return 0;
        double cx = bx + 0.5, cy = by + 0.5, cz = bz + 0.5;
        if (cx < minX || cx > maxX || cy < minY || cy > maxY || cz < minZ || cz > maxZ) return 0;
        int best = 0;
        for (int i = 0; i < levels.length; i++) {
            double dx = cx - xs[i], dy = cy - ys[i], dz = cz - zs[i];
            int value = levels[i] - (int) Math.floor(Math.sqrt(dx * dx + dy * dy + dz * dz));
            if (value > best) best = value;
        }
        return best;
    }
}
