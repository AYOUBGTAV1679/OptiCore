package dev.opticore.ctm;

import java.util.HashSet;
import java.util.Set;

public final class ConnectedTextureSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    /** Sparse world: a set of "x,y,z" -> group, plus opaque set. */
    static final class W implements ConnectedTextureMatcher.WorldView {
        final java.util.Map<String, Integer> g = new java.util.HashMap<>();
        final Set<String> opaque = new HashSet<>();
        void put(int x, int y, int z, int grp) { g.put(x + "," + y + "," + z, grp); }
        public int groupAt(int x, int y, int z) { return g.getOrDefault(x + "," + y + "," + z, -1); }
        public boolean isOpaqueFullBlock(int x, int y, int z) { return opaque.contains(x + "," + y + "," + z); }
    }

    public static void main(String[] a) {
        faceBasis(); classes(); equivalence(); matcher();
        System.out.println("ConnectedTextureSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static int[] cross(int[] p, int[] q) {
        return new int[] { p[1]*q[2]-p[2]*q[1], p[2]*q[0]-p[0]*q[2], p[0]*q[1]-p[1]*q[0] };
    }
    static int dot(int[] p, int[] q) { return p[0]*q[0] + p[1]*q[1] + p[2]*q[2]; }

    static void faceBasis() {
        for (CtmFace f : CtmFace.values()) {
            int[] n = {f.nx, f.ny, f.nz}, r = {f.rx, f.ry, f.rz}, u = {f.ux, f.uy, f.uz};
            check(f + " right is perpendicular to normal", dot(n, r) == 0);
            check(f + " up is perpendicular to normal", dot(n, u) == 0);
            check(f + " right perpendicular to up", dot(r, u) == 0);
            int[] c = cross(r, u);
            check(f + " right x up == outward normal", c[0] == n[0] && c[1] == n[1] && c[2] == n[2]);
        }
    }

    static void classes() {
        Set<Integer> classes = new HashSet<>();
        for (int m = 0; m < 256; m++) {
            int c = ConnectionMask.classIndex(m);
            check("class index in range for mask " + m, c >= 0 && c < ConnectionMask.CLASS_COUNT);
            classes.add(c);
            int cm = ConnectionMask.canonical(m);
            check("canonical is idempotent for " + m, ConnectionMask.canonical(cm) == cm);
            check("same class for mask and its canonical " + m, ConnectionMask.classIndex(cm) == c);
        }
        check("exactly 47 distinct classes", classes.size() == 47);
        check("lone corner is dropped", ConnectionMask.canonical(ConnectionMask.NE) == 0);
        check("corner with both edges kept", ConnectionMask.canonical(ConnectionMask.N | ConnectionMask.E | ConnectionMask.NE)
                == (ConnectionMask.N | ConnectionMask.E | ConnectionMask.NE));
        check("corner with one edge dropped", ConnectionMask.canonical(ConnectionMask.N | ConnectionMask.NE) == ConnectionMask.N);
        check("full mask is its own class distinct from empty", ConnectionMask.classIndex(255) != ConnectionMask.classIndex(0));
    }

    /** Proves that the 47 ids are exactly the canonical-mask equivalence classes. */
    static void equivalence() {
        int[] canonical = new int[256];
        for (int m = 0; m < 256; m++) canonical[m] = ConnectionMask.canonical(m);
        for (int a = 0; a < 256; a++) {
            for (int b = 0; b < 256; b++) {
                boolean sameCanonical = canonical[a] == canonical[b];
                boolean sameClass = ConnectionMask.classIndex(a) == ConnectionMask.classIndex(b);
                check("class equivalence " + a + "/" + b, sameCanonical == sameClass);
            }
        }
    }

    static void matcher() {
        W w = new W();
        w.put(0, 0, 0, 1);
        check("isolated block mask 0", ConnectedTextureMatcher.mask(w, CtmFace.SOUTH, 0, 0, 0) == 0);
        check("non-group block has no class", ConnectedTextureMatcher.classFor(w, CtmFace.SOUTH, 5, 5, 5) == -1);

        // 3x3 wall facing SOUTH in the XY plane (z = 0), centre block (0,0,0)
        W wall = new W();
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) wall.put(x, y, 0, 7);
        check("surrounded block on a wall has all 8 neighbours", ConnectedTextureMatcher.mask(wall, CtmFace.SOUTH, 0, 0, 0) == 255);

        // row along +X: middle block sees E and W (SOUTH face: right=+X)
        W row = new W();
        for (int x = -1; x <= 1; x++) row.put(x, 0, 0, 3);
        int m = ConnectedTextureMatcher.mask(row, CtmFace.SOUTH, 0, 0, 0);
        check("row middle connects E and W only (SOUTH)", m == (ConnectionMask.E | ConnectionMask.W));
        // same row seen from NORTH: right=-X, so +X neighbour is on the LEFT (W)
        W row2 = new W(); row2.put(0, 0, 0, 3); row2.put(1, 0, 0, 3);
        check("NORTH face: +X neighbour is on the left", ConnectedTextureMatcher.mask(row2, CtmFace.NORTH, 0, 0, 0) == ConnectionMask.W);
        check("SOUTH face: +X neighbour is on the right", ConnectedTextureMatcher.mask(row2, CtmFace.SOUTH, 0, 0, 0) == ConnectionMask.E);

        // vertical neighbour above: N on side faces, and on UP face the "up" axis is -Z
        W col = new W(); col.put(0, 0, 0, 3); col.put(0, 1, 0, 3);
        check("block above connects N on a side face", ConnectedTextureMatcher.mask(col, CtmFace.EAST, 0, 0, 0) == ConnectionMask.N);
        W top = new W(); top.put(0, 0, 0, 3); top.put(0, 0, -1, 3);
        check("UP face: neighbour at -Z is N", ConnectedTextureMatcher.mask(top, CtmFace.UP, 0, 0, 0) == ConnectionMask.N);

        // different group never connects
        W other = new W(); other.put(0, 0, 0, 3); other.put(1, 0, 0, 4);
        check("different group does not connect", ConnectedTextureMatcher.mask(other, CtmFace.SOUTH, 0, 0, 0) == 0);

        // covered neighbour face does not connect
        W cov = new W(); cov.put(0, 0, 0, 3); cov.put(1, 0, 0, 3); cov.opaque.add("1,0,1");
        check("neighbour whose face is covered does not connect", ConnectedTextureMatcher.mask(cov, CtmFace.SOUTH, 0, 0, 0) == 0);
        check("uncovered other face of same neighbour still connects", ConnectedTextureMatcher.mask(cov, CtmFace.NORTH, 0, 0, 0) == ConnectionMask.W);
    }
}
