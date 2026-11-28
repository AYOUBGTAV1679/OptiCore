package dev.opticore.ctm;

import java.util.Arrays;
import java.util.TreeSet;

/**
 * 8-neighbour connection mask for one block face, and its reduction to the 47 distinct
 * visual cases of a "full connected" texture set.
 *
 * Bit layout (clockwise from "up"): 0=N 1=NE 2=E 3=SE 4=S 5=SW 6=W 7=NW.
 * A corner only changes the picture when both adjacent edges are connected, so
 * {@link #canonical} clears unreachable corner bits. That yields exactly 47 classes.
 *
 * NOT implemented: mapping class numbers to OptiFine's CTM tile numbering. {@link #classIndex}
 * is a stable index 0..46 of this project's own ordering; a resource-pack layout table must map it.
 */
public final class ConnectionMask {
    public static final int N = 1, NE = 2, E = 4, SE = 8, S = 16, SW = 32, W = 64, NW = 128;
    public static final int CLASS_COUNT = 47;

    private static final int[] CLASS_OF = new int[256];

    static {
        TreeSet<Integer> canon = new TreeSet<>();
        for (int m = 0; m < 256; m++) canon.add(canonical(m));
        Integer[] sorted = canon.toArray(new Integer[0]);
        Arrays.fill(CLASS_OF, -1);
        for (int m = 0; m < 256; m++) CLASS_OF[m] = Arrays.binarySearch(sorted, canonical(m));
    }

    private ConnectionMask() {}

    public static int canonical(int mask) {
        int m = mask & 0xFF;
        if ((m & NE) != 0 && ((m & N) == 0 || (m & E) == 0)) m &= ~NE;
        if ((m & SE) != 0 && ((m & S) == 0 || (m & E) == 0)) m &= ~SE;
        if ((m & SW) != 0 && ((m & S) == 0 || (m & W) == 0)) m &= ~SW;
        if ((m & NW) != 0 && ((m & N) == 0 || (m & W) == 0)) m &= ~NW;
        return m;
    }

    /** Stable class index in [0, 47) for any 8-bit mask. */
    public static int classIndex(int mask) {
        return CLASS_OF[mask & 0xFF];
    }
}
