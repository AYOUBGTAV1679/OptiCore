package dev.opticore.light;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;

public final class DynamicLightSchedulerSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    public static void main(String[] a) throws Exception {
        levels(); dirtyTracking(); limits(); drain(); keys(); concurrency();
        System.out.println("DynamicLightSchedulerSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void levels() {
        var s = new DynamicLightScheduler(8);
        s.update(1, 0.5, 64.5, 0.5, 14);
        check("light at the source block equals its level", s.lightAt(0, 64, 0) == 14);
        check("light falls off with distance", s.lightAt(5, 64, 0) < s.lightAt(2, 64, 0));
        check("light is zero at and beyond the radius", s.lightAt(20, 64, 0) == 0);
        check("light never exceeds 15", s.lightAt(0, 64, 0) <= 15);
        s.update(2, 10.5, 64.5, 0.5, 14);
        // block x=5 is 5.0 from both sources: each gives 14-5=9; a sum would give 18 (clamped 15)
        check("two sources take the max, not the sum (expect 9)", s.lightAt(5, 64, 0) == 9);
        s.update(3, 0.5, 64.5, 0.5, 99);
        check("level is clamped to 15", s.lightAt(0, 64, 0) == 15);
        check("combine never lowers vanilla light", DynamicLightScheduler.combine(12, 5) == 12);
        check("combine raises light when dynamic is brighter", DynamicLightScheduler.combine(3, 9) == 9);
        check("combine clamps inputs", DynamicLightScheduler.combine(-4, 40) == 15);
    }

    static void dirtyTracking() {
        var s = new DynamicLightScheduler(8);
        s.update(1, 8.5, 8.5, 8.5, 10);
        List<Long> first = s.drainDirtySections(1000);
        check("new source marks sections", !first.isEmpty());
        check("source level 15 marks at most 27 sections", sectionCount(15) <= 27);
        s.update(1, 8.9, 8.2, 8.1, 10); // same cell, same level
        check("sub-block movement causes no re-light", s.pendingSections() == 0);
        s.update(1, 100.5, 8.5, 8.5, 10); // far move: old + new regions
        Set<Long> d = new HashSet<>(s.drainDirtySections(1000));
        check("move marks both old and new regions",
                d.contains(DynamicLightScheduler.sectionKey(0, 0, 0)) && d.contains(DynamicLightScheduler.sectionKey(6, 0, 0)));
        s.update(1, 100.5, 8.5, 8.5, 0);
        check("level 0 removes the source and marks its region", s.sourceCount() == 0 && s.pendingSections() > 0);
        check("removed source gives no light", s.lightAt(100, 8, 8) == 0);
        s.drainDirtySections(1000);
        s.update(5, 0, 0, 0, 6); s.remove(5); s.remove(5);
        check("remove is idempotent and marks region once", s.pendingSections() > 0 && s.sourceCount() == 0);
    }

    static int sectionCount(int level) {
        var s = new DynamicLightScheduler(1);
        s.update(1, 15.99, 15.99, 15.99, level); // corner of a section: worst case
        return s.pendingSections();
    }

    static void limits() {
        var s = new DynamicLightScheduler(2);
        check("first two sources accepted", s.update(1, 0, 0, 0, 5) && s.update(2, 50, 0, 0, 5));
        check("third new source rejected", !s.update(3, 90, 0, 0, 5) && s.sourceCount() == 2);
        check("existing source can still move at the cap", s.update(1, 3, 0, 0, 5));
        s.setMaxSources(1);
        check("lowering the cap drops sources", s.sourceCount() == 1);
        boolean threw = false;
        try { s.update(9, Double.NaN, 0, 0, 5); } catch (IllegalArgumentException e) { threw = true; }
        check("non-finite position rejected", threw);
        s.clear();
        check("clear removes all sources", s.sourceCount() == 0);
    }

    static void drain() {
        var s = new DynamicLightScheduler(64);
        for (int i = 0; i < 10; i++) s.update(i, i * 200.5, 0, 0, 3);
        int total = s.pendingSections();
        List<Long> b = s.drainDirtySections(4);
        check("drain respects the budget", b.size() == 4 && s.pendingSections() == total - 4);
        check("zero budget drains nothing", s.drainDirtySections(0).isEmpty() && s.pendingSections() == total - 4);
        Set<Long> all = new HashSet<>(b);
        all.addAll(s.drainDirtySections(10_000));
        check("remaining sections are delivered, without duplicates", s.pendingSections() == 0 && all.size() == total);
    }

    static void keys() {
        int[][] cases = { {0,0,0}, {-1,-1,-1}, {1000,5,-1000}, {-2000000,-20,2000000}, {2097151,19,-2097152} };
        boolean ok = true;
        for (int[] c : cases) {
            long k = DynamicLightScheduler.sectionKey(c[0], c[1], c[2]);
            ok &= DynamicLightScheduler.sectionX(k) == c[0] && DynamicLightScheduler.sectionY(k) == c[1] && DynamicLightScheduler.sectionZ(k) == c[2];
        }
        check("section key round-trips including negatives", ok);
    }

    static void concurrency() throws Exception {
        var s = new DynamicLightScheduler(16);
        ExecutorService ex = Executors.newFixedThreadPool(4);
        java.util.List<Future<?>> fs = new java.util.ArrayList<>();
        for (int t = 0; t < 4; t++) fs.add(ex.submit(() -> {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            for (int i = 0; i < 50_000; i++) {
                int op = r.nextInt(10);
                if (op < 6) s.update(r.nextInt(40), r.nextDouble(-300, 300), r.nextDouble(-60, 300), r.nextDouble(-300, 300), r.nextInt(17));
                else if (op < 7) s.remove(r.nextInt(40));
                else if (op < 9) s.drainDirtySections(r.nextInt(30));
                else s.lightAt(r.nextInt(100), r.nextInt(100), r.nextInt(100));
                if (s.sourceCount() > 16) throw new IllegalStateException("cap exceeded");
            }
            return null;
        }));
        boolean ok = true;
        for (var f : fs) { try { f.get(60, TimeUnit.SECONDS); } catch (Exception e) { ok = false; System.out.println(e); } }
        ex.shutdown();
        check("concurrent use: no exception, source cap never exceeded", ok && s.sourceCount() <= 16);
    }
}
