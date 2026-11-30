package dev.opticore.ctm;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/**
 * Face-orientation oracle: left/up vectors per face come from the reference implementation's DirectionMaps
 * (textureUp: top=north, bottom=south, sides=up; left derived by rotation), written here independently of CtmFace.
 */
public final class CtmFaceTileResolverSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    //                      face          left vector   up vector
    static final Object[][] ORACLE = {
            { CtmFace.DOWN,  new int[]{-1, 0, 0}, new int[]{0, 0, 1} },
            { CtmFace.UP,    new int[]{-1, 0, 0}, new int[]{0, 0, -1} },
            { CtmFace.NORTH, new int[]{1, 0, 0},  new int[]{0, 1, 0} },
            { CtmFace.SOUTH, new int[]{-1, 0, 0}, new int[]{0, 1, 0} },
            { CtmFace.WEST,  new int[]{0, 0, -1}, new int[]{0, 1, 0} },
            { CtmFace.EAST,  new int[]{0, 0, 1},  new int[]{0, 1, 0} },
    };

    static final class W implements ConnectedTextureMatcher.WorldView {
        final Set<String> blocks = new HashSet<>(), opaque = new HashSet<>();
        void add(int x, int y, int z) { blocks.add(x + "," + y + "," + z); }
        public int groupAt(int x, int y, int z) { return blocks.contains(x + "," + y + "," + z) ? 1 : -1; }
        public boolean isOpaqueFullBlock(int x, int y, int z) { return opaque.contains(x + "," + y + "," + z); }
    }

    static int[] add(int[] a, int[] b, int ka, int kb) { return new int[]{ a[0]*ka + b[0]*kb, a[1]*ka + b[1]*kb, a[2]*ka + b[2]*kb }; }

    public static void main(String[] args) {
        int[] expectedBits = { ConnectionMask.W, ConnectionMask.E, ConnectionMask.N, ConnectionMask.S, ConnectionMask.NW, ConnectionMask.NE, ConnectionMask.SW, ConnectionMask.SE };
        // (left k, up k) multipliers for W, E, N, S, NW, NE, SW, SE
        int[][] k = { {1,0}, {-1,0}, {0,1}, {0,-1}, {1,1}, {-1,1}, {1,-1}, {-1,-1} };
        Set<CtmFace> all = EnumSet.allOf(CtmFace.class);

        for (Object[] row : ORACLE) {
            CtmFace face = (CtmFace) row[0]; int[] left = (int[]) row[1], up = (int[]) row[2];
            check(face + " right vector is opposite of reference left", face.rx == -left[0] && face.ry == -left[1] && face.rz == -left[2]);
            check(face + " up vector equals reference up", face.ux == up[0] && face.uy == up[1] && face.uz == up[2]);

            // each single neighbour sets exactly the matching bit (two-step corners need their edges, so test raw mask)
            for (int i = 0; i < 8; i++) {
                W w = new W(); w.add(0, 0, 0);
                int[] off = add(left, up, k[i][0], k[i][1]);
                w.add(off[0], off[1], off[2]);
                int mask = ConnectedTextureMatcher.mask(w, face, 0, 0, 0);
                check(face + " neighbour " + i + " sets exactly its bit", mask == expectedBits[i]);
            }

            // 3x3 plane perpendicular to the face -> centre tile 26, every face
            W plane = new W();
            for (int l = -1; l <= 1; l++) for (int u = -1; u <= 1; u++) { int[] o = add(left, up, l, u); plane.add(o[0], o[1], o[2]); }
            int[] tiles = CtmFaceTileResolver.resolve(plane, all, 0, 0, 0);
            check(face + " centre of a plane resolves to tile 26", tiles[face.ordinal()] == 26);

            // strip along the face's right axis: left end 1, middle 2, right end 3
            W strip = new W();
            for (int s = -1; s <= 1; s++) { int[] o = add(left, up, -s, 0); strip.add(o[0], o[1], o[2]); }
            int[] lo = add(left, up, 1, 0), mid = {0, 0, 0}, hi = add(left, up, -1, 0);
            check(face + " strip: end with neighbour on the right = tile 1", CtmFaceTileResolver.resolve(strip, all, lo[0], lo[1], lo[2])[face.ordinal()] == 1);
            check(face + " strip: middle = tile 2", CtmFaceTileResolver.resolve(strip, all, mid[0], mid[1], mid[2])[face.ordinal()] == 2);
            check(face + " strip: end with neighbour on the left = tile 3", CtmFaceTileResolver.resolve(strip, all, hi[0], hi[1], hi[2])[face.ordinal()] == 3);

            // a covered neighbour face does not connect
            W cov = new W(); cov.add(0, 0, 0);
            int[] nb = add(left, up, 1, 0); cov.add(nb[0], nb[1], nb[2]);
            cov.opaque.add((nb[0] + face.nx) + "," + (nb[1] + face.ny) + "," + (nb[2] + face.nz));
            check(face + " covered neighbour is ignored", ConnectedTextureMatcher.mask(cov, face, 0, 0, 0) == 0);
        }

        // restricting faces and non-members
        W w = new W(); w.add(0, 0, 0);
        int[] t = CtmFaceTileResolver.resolve(w, EnumSet.of(CtmFace.NORTH), 0, 0, 0);
        check("faces outside the rule stay -1", t[CtmFace.NORTH.ordinal()] == 0 && t[CtmFace.UP.ordinal()] == -1 && t[CtmFace.EAST.ordinal()] == -1);
        int[] none = CtmFaceTileResolver.resolve(w, EnumSet.allOf(CtmFace.class), 5, 5, 5);
        check("block that is not in the group changes nothing", !CtmFaceTileResolver.anyChange(none));
        check("isolated block uses tile 0 on every selected face", CtmFaceTileResolver.anyChange(CtmFaceTileResolver.resolve(w, all, 0, 0, 0))
                && java.util.Arrays.stream(CtmFaceTileResolver.resolve(w, all, 0, 0, 0)).allMatch(x -> x == 0));
        check("face order matches Direction.get3DDataValue (down, up, north, south, west, east)",
                CtmFace.DOWN.ordinal() == 0 && CtmFace.UP.ordinal() == 1 && CtmFace.NORTH.ordinal() == 2
                        && CtmFace.SOUTH.ordinal() == 3 && CtmFace.WEST.ordinal() == 4 && CtmFace.EAST.ordinal() == 5);

        System.out.println("CtmFaceTileResolverSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
