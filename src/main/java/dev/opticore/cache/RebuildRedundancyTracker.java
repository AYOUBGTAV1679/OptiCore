package dev.opticore.cache;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Measures how often a chunk-section rebuild reproduces exactly the output of that section's previous rebuild.
 * That ratio is an UPPER BOUND on what any mesh cache could save, and it is measured without touching rendering:
 * only a content hash of each finished compile is recorded.
 *
 * Bounded (LRU over sections), thread-safe (compile workers call it concurrently), cleared on world/resource changes
 * by the caller. Exact hash comparison means a changed world can never be reported as identical (up to 64-bit collisions).
 */
public final class RebuildRedundancyTracker {
    public record SectionKey(String dimension, long worldSession, int x, int y, int z) {
        public SectionKey { Objects.requireNonNull(dimension, "dimension"); }

        /** Compatibility constructor for callers without a world-session identity. */
        public SectionKey(String dimension, int x, int y, int z) {
            this(dimension, 0L, x, y, z);
        }
    }

    public enum Outcome { FIRST, IDENTICAL, CHANGED }

    public record Stats(long observed, long first, long identical, long changed, int trackedSections) {
        /** Share of repeat rebuilds (identical + changed) whose output was identical; 0 when there are none. */
        public double identicalRatio() {
            long repeats = identical + changed;
            return repeats == 0 ? 0.0 : (double) identical / (double) repeats;
        }
    }

    private final int capacity;
    private final LinkedHashMap<SectionKey, Long> hashes;
    private long first, identical, changed;

    public RebuildRedundancyTracker(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity < 1");
        this.capacity = capacity;
        this.hashes = new LinkedHashMap<>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<SectionKey, Long> eldest) {
                return size() > RebuildRedundancyTracker.this.capacity;
            }
        };
    }

    /** Records one finished compile of a section and says how it compares with the previous one. */
    public synchronized Outcome observe(SectionKey key, long contentHash) {
        Long previous = hashes.put(key, contentHash);
        if (previous == null) { first++; return Outcome.FIRST; }
        if (previous == contentHash) { identical++; return Outcome.IDENTICAL; }
        changed++;
        return Outcome.CHANGED;
    }

    /** Drops remembered hashes (world left, resources reloaded) but keeps the counters. */
    public synchronized void forgetHashes() {
        hashes.clear();
    }

    public synchronized void resetAll() {
        hashes.clear();
        first = identical = changed = 0;
    }

    public synchronized Stats stats() {
        return new Stats(first + identical + changed, first, identical, changed, hashes.size());
    }
}
