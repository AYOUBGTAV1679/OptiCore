package dev.opticore.ctm;

import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;

public final class CtmTileLayoutSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    /** SHA-256 of the 256-entry expansion of Continuity's SPRITE_INDEX_MAP (reference bit order). */
    static final String REFERENCE_FINGERPRINT = "c29da77baebd2f6db96768c0868b6ea6a42b8cf71f0cf0313750959b0fcbdd2f";

    // Reference bit order: 1=W 2=SW 4=S 8=SE 16=E 32=NE 64=N 128=NW. Ours: N=1 NE=2 E=4 SE=8 S=16 SW=32 W=64 NW=128.
    static int refBitsToOurs(int r) {
        int o = 0;
        if ((r & 1) != 0) o |= ConnectionMask.W;   if ((r & 2) != 0) o |= ConnectionMask.SW;
        if ((r & 4) != 0) o |= ConnectionMask.S;   if ((r & 8) != 0) o |= ConnectionMask.SE;
        if ((r & 16) != 0) o |= ConnectionMask.E;  if ((r & 32) != 0) o |= ConnectionMask.NE;
        if ((r & 64) != 0) o |= ConnectionMask.N;  if ((r & 128) != 0) o |= ConnectionMask.NW;
        return o;
    }
    static int mirrorLeftRight(int m) {
        int o = m & (ConnectionMask.N | ConnectionMask.S);
        if ((m & ConnectionMask.E) != 0) o |= ConnectionMask.W;   if ((m & ConnectionMask.W) != 0) o |= ConnectionMask.E;
        if ((m & ConnectionMask.NE) != 0) o |= ConnectionMask.NW; if ((m & ConnectionMask.NW) != 0) o |= ConnectionMask.NE;
        if ((m & ConnectionMask.SE) != 0) o |= ConnectionMask.SW; if ((m & ConnectionMask.SW) != 0) o |= ConnectionMask.SE;
        return o;
    }
    static int rotate90(int m) { return ((m << 2) | (m >>> 6)) & 0xFF; } // clockwise: N->E->S->W in our bit order

    public static void main(String[] a) throws Exception {
        Set<Integer> tiles = new HashSet<>();
        for (int m = 0; m < 256; m++) {
            int t = CtmTileLayout.tileFor(m);
            check("tile in range for mask " + m, t >= 0 && t < CtmTileLayout.TILE_COUNT);
            tiles.add(t);
            check("mask " + m + " has same tile as its canonical form", t == CtmTileLayout.tileFor(ConnectionMask.canonical(m)));
        }
        check("all 47 tiles are reachable", tiles.size() == 47);
        for (int t = 0; t < 47; t++) {
            int c = CtmTileLayout.canonicalMask(t);
            check("tile " + t + " round-trips through its canonical mask", CtmTileLayout.tileFor(c) == t && ConnectionMask.canonical(c) == c);
        }
        check("tile 0 is the isolated case", CtmTileLayout.tileFor(0) == 0);
        check("tile 26 is the fully surrounded case", CtmTileLayout.tileFor(255) == 26);
        boolean badTile = false;
        try { CtmTileLayout.canonicalMask(47); } catch (IllegalArgumentException e) { badTile = true; }
        check("out-of-range tile rejected", badTile);

        // Fingerprint of the full 256-entry mapping expressed in the reference bit order.
        byte[] expansion = new byte[256];
        for (int r = 0; r < 256; r++) expansion[r] = (byte) CtmTileLayout.tileFor(refBitsToOurs(r));
        String hex = hex(MessageDigest.getInstance("SHA-256").digest(expansion));
        check("256-mask expansion matches the reference fingerprint (" + hex + ")", hex.equals(REFERENCE_FINGERPRINT));

        // Intrinsic symmetry: mirroring/rotating a case must give another valid case, and mirroring twice is the identity.
        boolean mirrorOk = true, rotOk = true;
        for (int m = 0; m < 256; m++) {
            mirrorOk &= mirrorLeftRight(mirrorLeftRight(m)) == m;
            mirrorOk &= ConnectionMask.canonical(mirrorLeftRight(m)) == mirrorLeftRight(ConnectionMask.canonical(m));
            rotOk &= ConnectionMask.canonical(rotate90(m)) == rotate90(ConnectionMask.canonical(m));
        }
        check("canonicalization commutes with left-right mirroring", mirrorOk);
        check("canonicalization commutes with 90-degree rotation", rotOk);

        // End-to-end with the neighbour matcher: a horizontal strip on a SOUTH face (+X is to the right).
        var w = new ConnectedTextureSelfTest.W();
        for (int x = -1; x <= 1; x++) w.put(x, 0, 0, 3);
        check("strip left end (neighbour to the right only) = tile 1", CtmTileLayout.tileFor(ConnectedTextureMatcher.mask(w, CtmFace.SOUTH, -1, 0, 0)) == 1);
        check("strip middle (both sides) = tile 2", CtmTileLayout.tileFor(ConnectedTextureMatcher.mask(w, CtmFace.SOUTH, 0, 0, 0)) == 2);
        check("strip right end (neighbour to the left only) = tile 3", CtmTileLayout.tileFor(ConnectedTextureMatcher.mask(w, CtmFace.SOUTH, 1, 0, 0)) == 3);
        var wall = new ConnectedTextureSelfTest.W();
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) wall.put(x, y, 0, 7);
        check("centre of a 3x3 wall = tile 26", CtmTileLayout.tileFor(ConnectedTextureMatcher.mask(wall, CtmFace.SOUTH, 0, 0, 0)) == 26);
        var lone = new ConnectedTextureSelfTest.W();
        lone.put(0, 0, 0, 1);
        check("isolated block = tile 0", CtmTileLayout.tileFor(ConnectedTextureMatcher.mask(lone, CtmFace.SOUTH, 0, 0, 0)) == 0);

        System.out.println("CtmTileLayoutSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
}
