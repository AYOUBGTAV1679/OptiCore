package dev.opticore.ctm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;

/** Concurrency checks for texture group ids: a name always maps to one id and different names never collide. */
public final class GroupIdsSelfTest {
    public static void main(String[] args) throws Exception {
        GroupIds simple = new GroupIds();
        int a = simple.idFor("minecraft:block/stone");
        int b = simple.idFor("minecraft:block/dirt");
        check(a != b, "different names get different ids");
        check(simple.idFor("minecraft:block/stone") == a && simple.idFor("minecraft:block/dirt") == b, "a name keeps its id");
        check(simple.size() == 2, "two names, two ids");

        // Many threads intern overlapping names at the same moment, repeatedly, on fresh maps.
        int checks = 0;
        for (int round = 0; round < 3000; round++) {
            GroupIds ids = new GroupIds();
            int threads = 8, names = 300;
            ConcurrentHashMap<String, Set<Integer>> seen = new ConcurrentHashMap<>();
            CountDownLatch start = new CountDownLatch(1), done = new CountDownLatch(threads);
            List<Throwable> failures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int offset = t * 37;
                Thread thread = new Thread(() -> {
                    try {
                        start.await();
                        for (int i = 0; i < names; i++) {
                            String name = "mod:block/tex" + ((i + offset) % names);
                            seen.computeIfAbsent(name, k -> ConcurrentHashMap.newKeySet()).add(ids.idFor(name));
                        }
                    } catch (Throwable failure) {
                        synchronized (failures) { failures.add(failure); }
                    } finally { done.countDown(); }
                });
                thread.start();
            }
            start.countDown();
            done.await();
            check(failures.isEmpty(), "no thread failed: " + failures);
            Map<Integer, String> owner = new HashMap<>();
            for (Map.Entry<String, Set<Integer>> entry : seen.entrySet()) {
                check(entry.getValue().size() == 1, entry.getKey() + " always resolved to the same id");
                int id = entry.getValue().iterator().next();
                check(owner.put(id, entry.getKey()) == null, "id " + id + " was given to two different names");
                checks += 2;
            }
            check(ids.size() == names, "every name interned exactly once");
            Set<Integer> distinct = new HashSet<>(owner.keySet());
            check(distinct.size() == names, "ids are distinct");
            checks += 2;
        }
        System.out.println("GroupIdsSelfTest: " + checks + " checks passed");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
