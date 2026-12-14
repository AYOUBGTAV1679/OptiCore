package dev.opticore.client.shader;

import java.util.Arrays;

/** Keeps the nearest casters when there are more than the per-frame budget allows. */
public final class ShadowCasterBudget {
    private ShadowCasterBudget() {}

    /**
     * Indices of the {@code limit} smallest finite distances, nearest first; ties keep their original order. Entries
     * that are NaN or infinite are never selected.
     */
    public static int[] nearest(double[] distancesSquared, int limit) {
        if (limit <= 0) return new int[0];
        int valid = 0;
        for (double d : distancesSquared) if (Double.isFinite(d)) valid++;
        Integer[] order = new Integer[valid];
        int n = 0;
        for (int i = 0; i < distancesSquared.length; i++) if (Double.isFinite(distancesSquared[i])) order[n++] = i;
        Arrays.sort(order, (a, b) -> {
            int byDistance = Double.compare(distancesSquared[a], distancesSquared[b]);
            return byDistance != 0 ? byDistance : Integer.compare(a, b);
        });
        int keep = Math.min(limit, valid);
        int[] result = new int[keep];
        for (int i = 0; i < keep; i++) result[i] = order[i];
        return result;
    }
}
