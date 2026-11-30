package dev.opticore.light;

import dev.opticore.light.DynamicLightSelector.Candidate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public final class DynamicLightSnapshotSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    /** Reference implementation written independently: strongest source, level - floor(distance). */
    static int naive(List<double[]> sources, int bx, int by, int bz) {
        int best = 0;
        for (double[] s : sources) {
            double dx = bx + 0.5 - s[0], dy = by + 0.5 - s[1], dz = bz + 0.5 - s[2];
            best = Math.max(best, (int) s[3] - (int) Math.floor(Math.sqrt(dx * dx + dy * dy + dz * dz)));
        }
        return Math.max(0, best);
    }

    public static void main(String[] args) {
        check("empty snapshot is empty and gives no light", DynamicLightSnapshot.EMPTY.isEmpty() && DynamicLightSnapshot.EMPTY.lightAt(0, 0, 0) == 0);

        // property test against the reference implementation
        Random r = new Random(42);
        boolean same = true;
        for (int round = 0; round < 60; round++) {
            var s = new DynamicLightScheduler(8);
            List<double[]> list = new ArrayList<>();
            int n = 1 + r.nextInt(8);
            for (int i = 0; i < n; i++) {
                double[] src = { r.nextDouble() * 80 - 40, r.nextDouble() * 80 - 40, r.nextDouble() * 80 - 40, 1 + r.nextInt(15) };
                list.add(src);
                s.update(i, src[0], src[1], src[2], (int) src[3]);
            }
            var snap = s.snapshot();
            for (int q = 0; q < 400; q++) {
                int bx = r.nextInt(100) - 50, by = r.nextInt(100) - 50, bz = r.nextInt(100) - 50;
                same &= snap.lightAt(bx, by, bz) == naive(list, bx, by, bz);
            }
        }
        check("snapshot matches the independent reference on 24000 random queries", same);

        var s = new DynamicLightScheduler(4);
        s.update(1, 0.5, 0.5, 0.5, 10);
        var before = s.snapshot();
        s.update(1, 30.5, 0.5, 0.5, 10);
        var after = s.snapshot();
        check("old snapshot is unaffected by later updates (immutable)", before.lightAt(0, 0, 0) == 10 && before.lightAt(30, 0, 0) == 0);
        check("new snapshot reflects the move", after.lightAt(0, 0, 0) == 0 && after.lightAt(30, 0, 0) == 10);

        var t = new DynamicLightScheduler(4);
        t.update(1, 0.2, 0.2, 0.2, 10);
        int a = t.snapshot().lightAt(3, 0, 0);
        t.update(1, 0.9, 0.2, 0.2, 10); // same block cell, different exact position: no dirty sections, but light must follow
        check("sub-block movement publishes a new snapshot without scheduling a rebuild",
                t.pendingSections() > 0 && t.drainDirtySections(1000).size() > 0 && t.pendingSections() == 0
                        && t.snapshot().lightAt(3, 0, 0) >= a);
        t.update(1, 0.9, 0.3, 0.2, 10);
        check("still no new rebuild work for further sub-block movement", t.pendingSections() == 0);

        t.reset();
        check("reset drops sources and pending sections", t.sourceCount() == 0 && t.pendingSections() == 0 && t.snapshot().isEmpty());
        t.update(2, 0, 0, 0, 5); t.clear();
        check("clear drops sources but schedules rebuilds of the lit areas", t.snapshot().isEmpty() && t.pendingSections() > 0);

        var u = new DynamicLightScheduler(8);
        u.update(1, 0.5, 100.5, 0.5, 15);
        check("far positions are rejected by the influence box", u.snapshot().lightAt(500, 0, 500) == 0 && u.snapshot().lightAt(0, 100, 0) == 15);
        check("box edge: just inside the radius lights, at the radius does not", u.snapshot().lightAt(14, 100, 0) == 1 && u.snapshot().lightAt(15, 100, 0) == 0);
        u.setMaxSources(0);
        check("lowering the cap republishes the snapshot", u.snapshot().isEmpty());

        // selector
        List<Candidate> in = List.of(
                new Candidate(1, 5, 0, 0, 14), new Candidate(2, 1, 0, 0, 10), new Candidate(3, 200, 0, 0, 15),
                new Candidate(4, 0, 0, 0, 0), new Candidate(5, Double.NaN, 0, 0, 15), new Candidate(6, 2, 0, 0, 99),
                new Candidate(2, 1, 0, 0, 12));
        var picked = DynamicLightSelector.select(in, 0, 0, 0, 48, 10);
        Set<Long> ids = new HashSet<>(); picked.forEach(c -> ids.add(c.id()));
        check("out of range, level 0 and non-finite candidates are dropped", ids.equals(Set.of(1L, 2L, 6L)));
        check("duplicate id keeps the brighter candidate", picked.stream().filter(c -> c.id() == 2).findFirst().get().level() == 12);
        check("level above 15 is clamped", picked.stream().filter(c -> c.id() == 6).findFirst().get().level() == 15);
        check("ranking: level minus half distance, best first", picked.get(0).id() == 6 && picked.get(1).id() == 1);
        check("maxCount bounds the result", DynamicLightSelector.select(in, 0, 0, 0, 48, 2).size() == 2);
        check("non-positive maxCount or distance gives nothing", DynamicLightSelector.select(in, 0, 0, 0, 48, 0).isEmpty()
                && DynamicLightSelector.select(in, 0, 0, 0, 0, 5).isEmpty() && DynamicLightSelector.select(in, 0, 0, 0, Double.NaN, 5).isEmpty());
        check("selection is deterministic regardless of input order", DynamicLightSelector.select(in, 0, 0, 0, 48, 10)
                .equals(DynamicLightSelector.select(reversed(in), 0, 0, 0, 48, 10)));
        List<Candidate> tie = List.of(new Candidate(9, 3, 0, 0, 8), new Candidate(7, 3, 0, 0, 8));
        check("ties are broken by id", DynamicLightSelector.select(tie, 0, 0, 0, 48, 2).get(0).id() == 7);

        // sync
        var sched = new DynamicLightScheduler(2);
        Set<Long> tracked = DynamicLightSelector.sync(sched, DynamicLightSelector.select(in, 0, 0, 0, 48, 10), Set.of());
        check("sync tracks only what the scheduler accepted (cap 2)", tracked.size() == 2 && sched.sourceCount() == 2);
        sched.drainDirtySections(10_000);
        Set<Long> t2 = DynamicLightSelector.sync(sched, List.of(new Candidate(6, 2, 0, 0, 15)), tracked);
        check("sources that are no longer selected are removed", t2.equals(Set.of(6L)) && sched.sourceCount() == 1 && sched.pendingSections() > 0);
        sched.drainDirtySections(10_000);
        Set<Long> t3 = DynamicLightSelector.sync(sched, List.of(new Candidate(6, 2, 0, 0, 15)), t2);
        check("an unchanged source causes no rebuild work", t3.equals(Set.of(6L)) && sched.pendingSections() == 0);
        Set<Long> t4 = DynamicLightSelector.sync(sched, List.of(), t3);
        check("empty selection removes everything and lights nothing", t4.isEmpty() && sched.sourceCount() == 0 && sched.snapshot().isEmpty());
        DynamicLightSelector.sync(sched, List.of(new Candidate(8, 0, 0, 0, 14)), Set.of());
        sched.drainDirtySections(10_000);
        DynamicLightSelector.sync(sched, List.of(new Candidate(8, 0, 0, 0, 6)), Set.of(8L)); // item swapped for a dimmer one
        check("a changed light level re-lights the area", sched.pendingSections() > 0 && sched.snapshot().lightAt(0, 0, 0) == 6);

        System.out.println("DynamicLightSnapshotSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static List<Candidate> reversed(List<Candidate> l) { var c = new ArrayList<>(l); java.util.Collections.reverse(c); return c; }
}
