package dev.opticore.light;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Minecraft-independent core of a dynamic-light system: tracks moving light sources, computes the extra
 * light each block receives, and schedules which 16^3 sections need a re-light, within a per-call budget.
 *
 * Design decisions:
 *  - Visual only. This class holds positions and levels, never world or gameplay state, and never lowers
 *    vanilla light ({@link #combine}).
 *  - Dirty marking is per section, not per block: a level-15 source touches at most 27 sections.
 *  - Bounded: at most {@code maxSources} sources; sections are handed out at most {@code budget} per drain,
 *    so a crowd of moving entities cannot cause an unbounded rebuild burst. Pending work is deduplicated.
 *  - A source that stays in the same block cell with the same level causes no work.
 *  - All methods are synchronized; intended callers are the client thread and, optionally, one worker.
 *
 * The client adapter reads held/dropped items and supported entities, then the LevelRenderer mixin
 * consumes the immutable snapshot during vanilla packed-light sampling. This remains a visual client-side
 * approximation: it does not modify saved/server block-light data and still requires live-client validation.
 */
public final class DynamicLightScheduler {
    public static final int MAX_LEVEL = 15;

    private record Source(double x, double y, double z, int level) {
        int cellX() { return (int) Math.floor(x); }
        int cellY() { return (int) Math.floor(y); }
        int cellZ() { return (int) Math.floor(z); }
    }

    private final Map<Long, Source> sources = new HashMap<>();
    private final LinkedHashSet<Long> dirty = new LinkedHashSet<>();
    private int maxSources;
    private volatile DynamicLightSnapshot snapshot = DynamicLightSnapshot.EMPTY;

    public DynamicLightScheduler(int maxSources) {
        if (maxSources < 0) throw new IllegalArgumentException("maxSources < 0");
        this.maxSources = maxSources;
    }

    /** Adds or moves a source. Level is clamped to [0,15]; level 0 removes it. Returns false only if the source limit rejected a new source. */
    public synchronized boolean update(long id, double x, double y, double z, int level) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("non-finite position");
        }
        int lv = Math.max(0, Math.min(MAX_LEVEL, level));
        Source old = sources.get(id);
        if (lv == 0) {
            if (old != null) { sources.remove(id); markRegion(old); publish(); }
            return true;
        }
        if (old == null && sources.size() >= maxSources) return false;
        Source now = new Source(x, y, z, lv);
        if (old != null && old.level == lv && old.cellX() == now.cellX()
                && old.cellY() == now.cellY() && old.cellZ() == now.cellZ()) {
            sources.put(id, now); // sub-block movement: keep exact position, no re-light needed
            publish();
            return true;
        }
        sources.put(id, now);
        if (old != null) markRegion(old);
        markRegion(now);
        publish();
        return true;
    }

    public synchronized void remove(long id) {
        Source old = sources.remove(id);
        if (old != null) { markRegion(old); publish(); }
    }

    /** Lowers or raises the source cap; sources over the new cap are dropped (arbitrary ones) and their regions marked dirty. */
    public synchronized void setMaxSources(int newMax) {
        if (newMax < 0) throw new IllegalArgumentException("maxSources < 0");
        maxSources = newMax;
        Iterator<Source> it = sources.values().iterator();
        while (sources.size() > maxSources && it.hasNext()) { markRegion(it.next()); it.remove(); }
        publish();
    }

    public synchronized void clear() {
        for (Source s : sources.values()) markRegion(s);
        sources.clear();
        publish();
    }

    /** Drops every source AND every pending section without marking anything (use when the world itself is gone). */
    public synchronized void reset() {
        sources.clear();
        dirty.clear();
        publish();
    }

    /** Lock-free view for render threads; replaced as a whole after every change. */
    public DynamicLightSnapshot snapshot() {
        return snapshot;
    }

    /** Extra light (0..15) that dynamic sources give the block at (bx,by,bz): the strongest single source, never a sum. */
    public int lightAt(int bx, int by, int bz) {
        return snapshot.lightAt(bx, by, bz);
    }

    /** Dynamic light never reduces vanilla light. */
    public static int combine(int vanilla, int dynamic) {
        return Math.max(Math.max(0, Math.min(MAX_LEVEL, vanilla)), Math.max(0, Math.min(MAX_LEVEL, dynamic)));
    }

    /** Removes and returns up to {@code budget} pending section keys in the order they became dirty. */
    public synchronized List<Long> drainDirtySections(int budget) {
        List<Long> out = new ArrayList<>(Math.max(0, Math.min(budget, dirty.size())));
        Iterator<Long> it = dirty.iterator();
        while (out.size() < budget && it.hasNext()) { out.add(it.next()); it.remove(); }
        return out;
    }

    public synchronized int sourceCount()     { return sources.size(); }
    public synchronized int pendingSections() { return dirty.size(); }

    /** Rebuilds the immutable snapshot from the current sources. Caller holds the lock. */
    private void publish() {
        int n = sources.size();
        if (n == 0) { snapshot = DynamicLightSnapshot.EMPTY; return; }
        double[] xs = new double[n], ys = new double[n], zs = new double[n];
        int[] levels = new int[n];
        int i = 0;
        for (Source s : sources.values()) { xs[i] = s.x(); ys[i] = s.y(); zs[i] = s.z(); levels[i] = s.level(); i++; }
        snapshot = new DynamicLightSnapshot(xs, ys, zs, levels);
    }

    // ---- section keys ----
    public static long sectionKey(int sx, int sy, int sz) {
        return ((long) (sx & 0x3FFFFF) << 42) | ((long) (sz & 0x3FFFFF) << 20) | (sy & 0xFFFFF);
    }
    public static int sectionX(long k) { return (int) (k >> 42); }                 // arithmetic shift sign-extends 22 bits
    public static int sectionZ(long k) { return (int) ((k << 22) >> 42); }
    public static int sectionY(long k) { return (int) ((k << 44) >> 44); }

    /** Marks every section a source could light (radius = level, +1 block for rounding safety). Caller holds the lock. */
    private void markRegion(Source s) {
        int r = s.level + 1;
        int x0 = Math.floorDiv(s.cellX() - r, 16), x1 = Math.floorDiv(s.cellX() + r, 16);
        int y0 = Math.floorDiv(s.cellY() - r, 16), y1 = Math.floorDiv(s.cellY() + r, 16);
        int z0 = Math.floorDiv(s.cellZ() - r, 16), z1 = Math.floorDiv(s.cellZ() + r, 16);
        for (int sx = x0; sx <= x1; sx++)
            for (int sy = y0; sy <= y1; sy++)
                for (int sz = z0; sz <= z1; sz++)
                    dirty.add(sectionKey(sx, sy, sz));
    }
}
