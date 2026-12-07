package dev.opticore.ctm;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hands out a small stable integer per name so that equal names compare equal as connection groups. Safe to call from
 * many chunk-compile threads at once: every name gets exactly one id and no two names ever share one.
 */
public final class GroupIds {
    private final ConcurrentHashMap<String, Integer> ids = new ConcurrentHashMap<>();
    private final AtomicInteger next = new AtomicInteger();

    public int idFor(String name) {
        Integer existing = ids.get(name);
        if (existing != null) return existing;
        // computeIfAbsent runs the function at most once per key; the counter (not the map size) makes the ids unique
        // even when different names are interned concurrently.
        return ids.computeIfAbsent(name, key -> next.getAndIncrement());
    }

    public int size() { return ids.size(); }
}
