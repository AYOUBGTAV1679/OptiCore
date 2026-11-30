package dev.opticore.light;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Chooses which candidate light sources are worth tracking and keeps a scheduler in step with them.
 * Pure logic: the game layer only has to turn entities into {@link Candidate}s.
 */
public final class DynamicLightSelector {
    public record Candidate(long id, double x, double y, double z, int level) {}

    private DynamicLightSelector() {}

    /**
     * Keeps candidates with a usable level, finite position and within maxDistance of the camera, one per id (the
     * brighter wins), ranked by (level - 0.5 * distance) with ties broken by id, at most maxCount of them.
     */
    public static List<Candidate> select(List<Candidate> candidates, double camX, double camY, double camZ,
                                         double maxDistance, int maxCount) {
        if (maxCount <= 0 || !(maxDistance > 0)) return List.of();
        double maxSq = maxDistance * maxDistance;
        Map<Long, Candidate> bestById = new HashMap<>();
        for (Candidate c : candidates) {
            if (c.level() < 1 || !Double.isFinite(c.x()) || !Double.isFinite(c.y()) || !Double.isFinite(c.z())) continue;
            double dx = c.x() - camX, dy = c.y() - camY, dz = c.z() - camZ;
            if (dx * dx + dy * dy + dz * dz > maxSq) continue;
            Candidate clamped = c.level() > DynamicLightScheduler.MAX_LEVEL
                    ? new Candidate(c.id(), c.x(), c.y(), c.z(), DynamicLightScheduler.MAX_LEVEL) : c;
            bestById.merge(c.id(), clamped, (a, b) -> b.level() > a.level() ? b : a);
        }
        List<Candidate> ranked = new ArrayList<>(bestById.values());
        ranked.sort(Comparator
                .comparingDouble((Candidate c) -> -(c.level() - 0.5 * distance(c, camX, camY, camZ)))
                .thenComparingLong(Candidate::id));
        return ranked.size() <= maxCount ? ranked : new ArrayList<>(ranked.subList(0, maxCount));
    }

    /**
     * Pushes the selected candidates into the scheduler and removes sources that are no longer selected.
     * @return the ids now tracked (pass it back in on the next call)
     */
    public static Set<Long> sync(DynamicLightScheduler scheduler, List<Candidate> selected, Set<Long> previouslyTracked) {
        Set<Long> now = new HashSet<>();
        for (Candidate c : selected) {
            if (scheduler.update(c.id(), c.x(), c.y(), c.z(), c.level())) now.add(c.id());
        }
        for (Long id : previouslyTracked) {
            if (!now.contains(id)) scheduler.remove(id);
        }
        return now;
    }

    private static double distance(Candidate c, double x, double y, double z) {
        double dx = c.x() - x, dy = c.y() - y, dz = c.z() - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
