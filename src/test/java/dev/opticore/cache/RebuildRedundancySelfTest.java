package dev.opticore.cache;

import dev.opticore.cache.RebuildRedundancyTracker.Outcome;
import dev.opticore.cache.RebuildRedundancyTracker.SectionKey;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.util.List;

public final class RebuildRedundancySelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }
    static ByteBuffer buf(int n, long seed) { byte[] b = new byte[n]; new Random(seed).nextBytes(b); return ByteBuffer.wrap(b); }

    public static void main(String[] args) throws Exception {
        // ---- hash
        ByteBuffer a = buf(1000, 1);
        check("same bytes give the same hash", ContentHash64.of(a) == ContentHash64.of(buf(1000, 1)));
        boolean everyBit = true;
        long base = ContentHash64.of(buf(257, 3));
        for (int i = 0; i < 257; i++) for (int bit = 0; bit < 8; bit++) {
            byte[] copy = buf(257, 3).array().clone(); copy[i] ^= (byte) (1 << bit);
            everyBit &= ContentHash64.of(ByteBuffer.wrap(copy)) != base;
        }
        check("flipping any single bit of 257 bytes changes the hash", everyBit);
        Set<Long> seen = new HashSet<>();
        for (int n = 0; n < 5000; n++) seen.add(ContentHash64.of(buf(40 + n % 9, n)));
        check("5000 distinct random buffers give 5000 distinct hashes", seen.size() == 5000);
        check("length is part of the hash (zero padding differs)", ContentHash64.of(ByteBuffer.wrap(new byte[8])) != ContentHash64.of(ByteBuffer.wrap(new byte[16])));
        check("empty buffer hashes without error and differs from a zero byte",
                ContentHash64.of(ByteBuffer.allocate(0)) != ContentHash64.of(ByteBuffer.wrap(new byte[1])));
        ByteBuffer split1 = ByteBuffer.wrap(new byte[]{1, 2, 3, 4}), split2 = ByteBuffer.wrap(new byte[]{5, 6, 7, 8});
        check("buffer boundaries matter ([1234][5678] != [12345678])",
                ContentHash64.of(split1, split2) != ContentHash64.of(ByteBuffer.wrap(new byte[]{1, 2, 3, 4, 5, 6, 7, 8})));
        ByteBuffer positioned = buf(100, 9); positioned.position(10).limit(90);
        int pos = positioned.position(), lim = positioned.limit();
        long h1 = ContentHash64.of(positioned);
        check("hashing does not move the caller's position or limit", positioned.position() == pos && positioned.limit() == lim);
        ByteBuffer sliced = positioned.slice();
        check("a slice with the same remaining bytes hashes the same", ContentHash64.of(sliced) == h1);
        ByteBuffer big = ByteBuffer.wrap(buf(64, 11).array()).order(ByteOrder.BIG_ENDIAN);
        check("caller's byte order does not change the result", ContentHash64.of(big) == ContentHash64.of(buf(64, 11)));
        ByteBuffer ro = buf(64, 12).asReadOnlyBuffer();
        check("read-only buffers are accepted", ContentHash64.of(ro) == ContentHash64.of(buf(64, 12)));
        long acc1 = ContentHash64.accumulate(ContentHash64.accumulate(0, 1, 111), 2, 222);
        long acc2 = ContentHash64.accumulate(ContentHash64.accumulate(0, 2, 222), 1, 111);
        check("layer accumulation is order independent", acc1 == acc2);
        check("layer accumulation depends on which layer has which hash",
                acc1 != ContentHash64.accumulate(ContentHash64.accumulate(0, 1, 222), 2, 111));

        // ---- tracker
        var t = new RebuildRedundancyTracker(3);
        SectionKey k = new SectionKey("minecraft:overworld", 1, 2, 3);
        check("first sighting", t.observe(k, 42) == Outcome.FIRST);
        check("same output again is identical", t.observe(k, 42) == Outcome.IDENTICAL);
        check("different output is changed", t.observe(k, 43) == Outcome.CHANGED);
        check("the latest output is the new baseline", t.observe(k, 43) == Outcome.IDENTICAL);
        var s = t.stats();
        check("counters add up", s.observed() == 4 && s.first() == 1 && s.identical() == 2 && s.changed() == 1);
        check("identical ratio is over repeat rebuilds only (2 of 3)", Math.abs(s.identicalRatio() - 2.0 / 3.0) < 1e-9);
        check("no repeats gives ratio 0", new RebuildRedundancyTracker(2).stats().identicalRatio() == 0.0);
        check("sections are independent", t.observe(new SectionKey("minecraft:overworld", 1, 2, 4), 42) == Outcome.FIRST
                && t.observe(new SectionKey("minecraft:the_nether", 1, 2, 3), 42) == Outcome.FIRST);
        SectionKey worldA = new SectionKey("minecraft:overworld", 101L, 8, 4, 9);
        SectionKey worldB = new SectionKey("minecraft:overworld", 202L, 8, 4, 9);
        check("same dimension and section in a different world session starts a fresh baseline",
                t.observe(worldA, 77) == Outcome.FIRST
                        && t.observe(worldB, 77) == Outcome.FIRST
                        && t.observe(worldA, 77) == Outcome.IDENTICAL
                        && t.observe(worldB, 78) == Outcome.CHANGED);

        var lru = new RebuildRedundancyTracker(2);
        SectionKey a1 = new SectionKey("d", 1, 0, 0), a2 = new SectionKey("d", 2, 0, 0), a3 = new SectionKey("d", 3, 0, 0);
        lru.observe(a1, 1); lru.observe(a2, 2); lru.observe(a1, 1); // a2 is now least recently used
        lru.observe(a3, 3);
        check("tracking is bounded", lru.stats().trackedSections() == 2);
        check("least recently used section was forgotten", lru.observe(a2, 2) == Outcome.FIRST);
        check("recently used section was kept", lru.observe(a3, 3) == Outcome.IDENTICAL || lru.observe(a1, 1) == Outcome.IDENTICAL);

        var f = new RebuildRedundancyTracker(4);
        f.observe(k, 1); f.observe(k, 1);
        f.forgetHashes();
        check("forgetHashes keeps counters but not baselines", f.stats().identical() == 1 && f.stats().trackedSections() == 0 && f.observe(k, 1) == Outcome.FIRST);
        f.resetAll();
        check("resetAll clears everything", f.stats().observed() == 0 && f.stats().trackedSections() == 0);
        boolean rejected = false;
        try { new RebuildRedundancyTracker(0); } catch (IllegalArgumentException e) { rejected = true; }
        check("zero capacity rejected", rejected);

        // concurrency: totals stay consistent, never exceed capacity
        var shared = new RebuildRedundancyTracker(64);
        ExecutorService ex = Executors.newFixedThreadPool(8);
        List<Future<?>> fs = new ArrayList<>();
        for (int th = 0; th < 8; th++) { final int seed = th; fs.add(ex.submit(() -> {
            Random r = new Random(seed);
            for (int i = 0; i < 40_000; i++) shared.observe(new SectionKey("d", r.nextInt(200), r.nextInt(4), r.nextInt(200)), r.nextInt(3));
        })); }
        for (Future<?> fu : fs) fu.get(60, TimeUnit.SECONDS);
        ex.shutdown();
        var cs = shared.stats();
        check("concurrent use: every observation counted exactly once", cs.observed() == 8L * 40_000 && cs.first() + cs.identical() + cs.changed() == cs.observed());
        check("concurrent use: capacity respected", cs.trackedSections() <= 64);

        System.out.println("RebuildRedundancySelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
