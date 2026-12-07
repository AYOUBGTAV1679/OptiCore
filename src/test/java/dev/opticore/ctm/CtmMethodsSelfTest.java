package dev.opticore.ctm;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Behaviour of the fixed, horizontal, vertical, top, random and repeat methods, and of rule validation. */
public final class CtmMethodsSelfTest {
    private static int checks;

    /** A sparse world: blocks in the group, and blocks that fully hide neighbouring faces. */
    private static final class Grid implements ConnectedTextureMatcher.WorldView {
        final Set<String> blocks = new HashSet<>(), opaque = new HashSet<>();
        static String key(int x, int y, int z) { return x + "," + y + "," + z; }
        Grid add(int x, int y, int z) { blocks.add(key(x, y, z)); return this; }
        Grid wall(int x, int y, int z) { opaque.add(key(x, y, z)); return this; }
        @Override public int groupAt(int x, int y, int z) { return blocks.contains(key(x, y, z)) ? 1 : -1; }
        @Override public boolean isOpaqueFullBlock(int x, int y, int z) { return opaque.contains(key(x, y, z)); }
    }

    private static CtmRuleCompiler.CompiledRule rule(CtmMethod method, int tiles, List<Integer> weights, int loops,
                                                     CtmSymmetry symmetry, int width, int height) {
        List<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < tiles; i++) ids.add("minecraft:optifine/ctm/t/" + i);
        return new CtmRuleCompiler.CompiledRule("minecraft:optifine/ctm/t/t.properties", Set.of("minecraft:glass"),
                CtmRuleCompiler.Connect.BLOCK, EnumSet.allOf(CtmFace.class), ids, method, weights, loops, symmetry,
                width, height, 0);
    }

    private static int[] tiles(ConnectedTextureMatcher.WorldView world, CtmRuleCompiler.CompiledRule rule, int x, int y, int z) {
        return CtmFaceTileResolver.resolve(world, rule, x, y, z);
    }

    private static int at(int[] tiles, CtmFace face) { return tiles[face.ordinal()]; }

    public static void main(String[] args) {
        horizontal();
        vertical();
        top();
        fixed();
        random();
        repeat();
        textureConnection();
        properties();
        System.out.println("CtmMethodsSelfTest: " + checks + " checks passed");
    }

    private static void horizontal() {
        CtmRuleCompiler.CompiledRule rule = rule(CtmMethod.HORIZONTAL, 4, List.of(), 0, CtmSymmetry.NONE, 0, 0);
        // A row along +x. Seen from the north the viewer's right is -x, so a neighbour at +x is on the LEFT.
        Grid row = new Grid().add(0, 0, 0).add(1, 0, 0).add(2, 0, 0);
        check(at(tiles(row, rule, 1, 0, 0), CtmFace.NORTH) == 1, "middle of a row uses the both-sides tile (north)");
        check(at(tiles(row, rule, 1, 0, 0), CtmFace.SOUTH) == 1, "middle of a row uses the both-sides tile (south)");
        check(at(tiles(row, rule, 0, 0, 0), CtmFace.NORTH) == 2, "north face, neighbour on the left -> tile 2");
        check(at(tiles(row, rule, 0, 0, 0), CtmFace.SOUTH) == 0, "south face, neighbour on the right -> tile 0");
        check(at(tiles(row, rule, 2, 0, 0), CtmFace.NORTH) == 0, "north face, neighbour on the right -> tile 0");
        check(at(tiles(row, rule, 2, 0, 0), CtmFace.SOUTH) == 2, "south face, neighbour on the left -> tile 2");
        check(at(tiles(new Grid().add(5, 5, 5), rule, 5, 5, 5), CtmFace.NORTH) == 3, "a lone block uses the no-connection tile");
        check(at(tiles(row, rule, 1, 0, 0), CtmFace.UP) == 1, "horizontal also applies to the top face (right = east there)");
        // A neighbour whose own face is covered does not connect.
        Grid covered = new Grid().add(0, 0, 0).add(1, 0, 0).wall(1, 0, -1);
        check(at(tiles(covered, rule, 0, 0, 0), CtmFace.NORTH) == 3, "a covered neighbour face does not connect");
        check(at(tiles(covered, rule, 0, 0, 0), CtmFace.SOUTH) == 0, "the same neighbour still connects on the uncovered face");
        // The block must itself be in the group; other blocks never get a tile.
        for (int tile : tiles(row, rule, 9, 9, 9)) check(tile == -1, "a block outside the group is untouched");
        // Face selection is honoured.
        CtmRuleCompiler.CompiledRule onlyNorth = new CtmRuleCompiler.CompiledRule(rule.resourceId(), rule.blocks(), rule.connect(),
                EnumSet.of(CtmFace.NORTH), rule.tileIds(), CtmMethod.HORIZONTAL, List.of(), 0, CtmSymmetry.NONE, 0, 0, 0);
        int[] north = tiles(row, onlyNorth, 1, 0, 0);
        check(at(north, CtmFace.NORTH) == 1 && at(north, CtmFace.SOUTH) == -1 && at(north, CtmFace.UP) == -1, "faces= limits the rule");
    }

    private static void vertical() {
        CtmRuleCompiler.CompiledRule rule = rule(CtmMethod.VERTICAL, 4, List.of(), 0, CtmSymmetry.NONE, 0, 0);
        Grid column = new Grid().add(0, 0, 0).add(0, 1, 0).add(0, 2, 0);
        for (CtmFace side : new CtmFace[] {CtmFace.NORTH, CtmFace.SOUTH, CtmFace.EAST, CtmFace.WEST}) {
            check(at(tiles(column, rule, 0, 1, 0), side) == 1, "middle of a column uses the both tile on " + side);
            check(at(tiles(column, rule, 0, 0, 0), side) == 0, "bottom of a column (neighbour above) uses tile 0 on " + side);
            check(at(tiles(column, rule, 0, 2, 0), side) == 2, "top of a column (neighbour below) uses tile 2 on " + side);
            check(at(tiles(new Grid().add(0, 0, 0), rule, 0, 0, 0), side) == 3, "a lone block uses tile 3 on " + side);
        }
        // On the top face "up" is north (-z).
        Grid line = new Grid().add(0, 0, 0).add(0, 0, -1);
        check(at(tiles(line, rule, 0, 0, 0), CtmFace.UP) == 0, "top face: neighbour to the north is 'above' -> tile 0");
        check(at(tiles(line, rule, 0, 0, -1), CtmFace.UP) == 2, "top face: neighbour to the south is 'below' -> tile 2");
    }

    private static void top() {
        CtmRuleCompiler.CompiledRule rule = rule(CtmMethod.TOP, 1, List.of(), 0, CtmSymmetry.NONE, 0, 0);
        Grid column = new Grid().add(0, 0, 0).add(0, 1, 0).add(0, 2, 0);
        for (CtmFace side : new CtmFace[] {CtmFace.NORTH, CtmFace.SOUTH, CtmFace.EAST, CtmFace.WEST}) {
            check(at(tiles(column, rule, 0, 0, 0), side) == 0, "block with a block above uses the top tile on " + side);
            check(at(tiles(column, rule, 0, 1, 0), side) == 0, "middle block uses the top tile on " + side);
            check(at(tiles(column, rule, 0, 2, 0), side) == -1, "topmost block stays vanilla on " + side);
        }
        for (int y = 0; y <= 2; y++) {
            check(at(tiles(column, rule, 0, y, 0), CtmFace.UP) == -1 && at(tiles(column, rule, 0, y, 0), CtmFace.DOWN) == -1,
                    "top and bottom faces never change with method top");
        }
    }

    private static void fixed() {
        CtmRuleCompiler.CompiledRule rule = rule(CtmMethod.FIXED, 1, List.of(), 0, CtmSymmetry.NONE, 0, 0);
        int[] all = tiles(new Grid().add(3, 4, 5), rule, 3, 4, 5);
        for (CtmFace face : CtmFace.values()) check(at(all, face) == 0, "fixed gives tile 0 on " + face);
        for (int tile : tiles(new Grid(), rule, 3, 4, 5)) check(tile == -1, "fixed leaves blocks outside the group alone");
    }

    private static void random() {
        CtmRuleCompiler.CompiledRule equal = rule(CtmMethod.RANDOM, 4, List.of(), 0, CtmSymmetry.NONE, 0, 0);
        int[] counts = new int[4];
        Grid world = new Grid();
        int samples = 0;
        for (int x = -40; x < 40; x++) for (int z = -40; z < 40; z++) {
            world.add(x, 0, z);
        }
        for (int x = -40; x < 40; x++) for (int z = -40; z < 40; z++) {
            int tile = at(tiles(world, equal, x, 0, z), CtmFace.UP);
            check(tile >= 0 && tile < 4, "random stays in range");
            counts[tile]++;
            samples++;
        }
        for (int i = 0; i < 4; i++) {
            double share = counts[i] / (double) samples;
            check(share > 0.21 && share < 0.29, "equal weights give roughly equal shares, tile " + i + " got " + share);
        }
        // Deterministic: the same inputs always give the same answer, with a fresh world object.
        check(at(tiles(world, equal, 7, 0, -3), CtmFace.UP) == at(tiles(new Grid().add(7, 0, -3), equal, 7, 0, -3), CtmFace.UP),
                "random depends only on position and face");
        // Weights 1:3 give about 25% / 75%.
        CtmRuleCompiler.CompiledRule weighted = rule(CtmMethod.RANDOM, 2, List.of(1, 3), 0, CtmSymmetry.NONE, 0, 0);
        int heavy = 0, total = 0;
        for (int x = -40; x < 40; x++) for (int z = -40; z < 40; z++) {
            heavy += at(tiles(world, weighted, x, 0, z), CtmFace.UP) == 1 ? 1 : 0;
            total++;
        }
        double heavyShare = heavy / (double) total;
        check(heavyShare > 0.71 && heavyShare < 0.79, "weights 1:3 give about 75% for the heavy tile, got " + heavyShare);
        // A single tile is just that tile.
        check(at(tiles(world, rule(CtmMethod.RANDOM, 1, List.of(), 0, CtmSymmetry.NONE, 0, 0), 2, 0, 2), CtmFace.UP) == 0, "one tile -> tile 0");
        // Symmetry.
        CtmRuleCompiler.CompiledRule all = rule(CtmMethod.RANDOM, 4, List.of(), 0, CtmSymmetry.ALL, 0, 0);
        CtmRuleCompiler.CompiledRule opposite = rule(CtmMethod.RANDOM, 4, List.of(), 0, CtmSymmetry.OPPOSITE, 0, 0);
        boolean noneDiffers = false;
        for (int x = -10; x < 10; x++) for (int z = -10; z < 10; z++) {
            int[] a = tiles(world, all, x, 0, z);
            int first = a[0];
            for (int t : a) check(t == first, "symmetry=all gives all faces the same tile");
            int[] o = tiles(world, opposite, x, 0, z);
            check(at(o, CtmFace.UP) == at(o, CtmFace.DOWN) && at(o, CtmFace.NORTH) == at(o, CtmFace.SOUTH)
                    && at(o, CtmFace.EAST) == at(o, CtmFace.WEST), "symmetry=opposite pairs opposing faces");
            int[] n = tiles(world, equal, x, 0, z);
            if (at(n, CtmFace.UP) != at(n, CtmFace.NORTH)) noneDiffers = true;
        }
        check(noneDiffers, "symmetry=none lets faces differ");
        // randomLoops changes the pattern but stays deterministic.
        CtmRuleCompiler.CompiledRule looped = rule(CtmMethod.RANDOM, 4, List.of(), 3, CtmSymmetry.NONE, 0, 0);
        int different = 0, same = 0;
        for (int x = -20; x < 20; x++) for (int z = -20; z < 20; z++) {
            int a = at(tiles(world, equal, x, 0, z), CtmFace.UP), b = at(tiles(world, looped, x, 0, z), CtmFace.UP);
            if (a != b) different++; else same++;
            check(b == at(tiles(world, looped, x, 0, z), CtmFace.UP), "randomLoops stays deterministic");
        }
        check(different > same / 2, "randomLoops=3 gives a clearly different pattern (" + different + " differ, " + same + " same)");
        // Large and negative coordinates are fine.
        for (int[] p : new int[][] {{Integer.MAX_VALUE, 0, Integer.MIN_VALUE}, {-30000000, 255, 30000000}, {0, -64, 0}}) {
            Grid far = new Grid().add(p[0], p[1], p[2]);
            int tile = at(tiles(far, equal, p[0], p[1], p[2]), CtmFace.UP);
            check(tile >= 0 && tile < 4, "extreme coordinates stay in range");
        }
    }

    private static void repeat() {
        CtmRuleCompiler.CompiledRule rule = rule(CtmMethod.REPEAT, 6, List.of(), 0, CtmSymmetry.NONE, 2, 3);
        Grid world = new Grid();
        for (int x = -6; x <= 6; x++) for (int y = -6; y <= 6; y++) for (int z = -6; z <= 6; z++) world.add(x, y, z);
        // Frozen layout: UP uses (x, z); NORTH uses (-x-1, -y); SOUTH uses (x, -y); WEST (z, -y); EAST (-z-1, -y); DOWN (x, -z-1).
        check(at(tiles(world, rule, 0, 0, 0), CtmFace.UP) == 0, "UP (0,0,0) -> column 0 row 0");
        check(at(tiles(world, rule, 1, 0, 0), CtmFace.UP) == 1, "UP (1,0,0) -> column 1");
        check(at(tiles(world, rule, 0, 0, 1), CtmFace.UP) == 2, "UP (0,0,1) -> row 1");
        check(at(tiles(world, rule, 0, 0, 0), CtmFace.NORTH) == 1, "NORTH (0,0,0): column -1 mod 2 = 1, row 0");
        check(at(tiles(world, rule, 0, -1, 0), CtmFace.SOUTH) == 2, "SOUTH (0,-1,0): column 0, row 1 -> tile 2");
        check(at(tiles(world, rule, 0, 0, 0), CtmFace.DOWN) == 4, "DOWN (0,0,0): row -1 mod 3 = 2 -> tile 4");
        check(at(tiles(world, rule, 1, 0, 0), CtmFace.WEST) == 0 && at(tiles(world, rule, 0, 0, 1), CtmFace.WEST) == 1, "WEST runs along z");
        check(at(tiles(world, rule, 0, 0, 0), CtmFace.EAST) == 1, "EAST (0,0,0): column -1 mod 2 = 1");
        // The pattern repeats with its own size on every face.
        for (CtmFace face : CtmFace.values()) {
            for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
                int base = at(tiles(world, rule, x, y, z), face);
                check(base >= 0 && base < 6, "repeat index in range");
                int alongX = at(tiles(world, rule, x + 2, y, z), face);
                int alongZ = at(tiles(world, rule, x, y, z + 2), face);
                int alongY = at(tiles(world, rule, x, y + 3, z), face);
                boolean xPeriodic = face == CtmFace.UP || face == CtmFace.DOWN || face == CtmFace.NORTH || face == CtmFace.SOUTH;
                boolean zPeriodic = face == CtmFace.WEST || face == CtmFace.EAST;
                if (xPeriodic) check(alongX == base, "pattern repeats every width along x on " + face);
                if (zPeriodic) check(alongZ == base, "pattern repeats every width along z on " + face);
                if (face != CtmFace.UP && face != CtmFace.DOWN) check(alongY == base, "pattern repeats every height along y on " + face);
            }
        }
        // symmetry=opposite: opposing faces use the same table.
        CtmRuleCompiler.CompiledRule opposite = rule(CtmMethod.REPEAT, 6, List.of(), 0, CtmSymmetry.OPPOSITE, 2, 3);
        for (int x = -3; x <= 3; x++) for (int y = -3; y <= 3; y++) for (int z = -3; z <= 3; z++) {
            int[] t = tiles(world, opposite, x, y, z);
            check(at(t, CtmFace.UP) == at(t, CtmFace.DOWN) && at(t, CtmFace.NORTH) == at(t, CtmFace.SOUTH)
                    && at(t, CtmFace.EAST) == at(t, CtmFace.WEST), "repeat symmetry=opposite pairs opposing faces");
        }
    }

    /** A world where each block shows a texture id per face (-1 = none); connection is by that id. */
    private static final class TexturedGrid implements ConnectedTextureMatcher.WorldView {
        final java.util.Map<String, int[]> faces = new java.util.HashMap<>();
        TexturedGrid put(int x, int y, int z, int down, int up, int north, int south, int west, int east) {
            faces.put(Grid.key(x, y, z), new int[] {down, up, north, south, west, east});
            return this;
        }
        @Override public int groupAt(int x, int y, int z) { return faces.containsKey(Grid.key(x, y, z)) ? 1 : -1; }
        @Override public int groupAt(int x, int y, int z, CtmFace face) {
            int[] f = faces.get(Grid.key(x, y, z));
            return f == null ? -1 : f[face.ordinal()];
        }
        @Override public boolean isOpaqueFullBlock(int x, int y, int z) { return false; }
    }

    private static void textureConnection() {
        CtmRuleCompiler.CompiledRule rule = rule(CtmMethod.HORIZONTAL, 4, List.of(), 0, CtmSymmetry.NONE, 0, 0);
        // Row along x. Block 1 shows texture 7 on its north face; its east neighbour (block 2) shows texture 8 there, its
        // west neighbour (block 0) shows 7. Only the west neighbour connects, and on the north face that is "right" -> tile 0.
        TexturedGrid world = new TexturedGrid()
                .put(0, 0, 0, 1, 1, 7, 7, 1, 1)
                .put(1, 0, 0, 1, 1, 7, 7, 1, 1)
                .put(2, 0, 0, 1, 1, 8, 7, 1, 1);
        check(at(tiles(world, rule, 1, 0, 0), CtmFace.NORTH) == 0, "only the neighbour with the same texture connects (north)");
        check(at(tiles(world, rule, 1, 0, 0), CtmFace.SOUTH) == 1, "all three show the same texture on the south face -> both sides");
        // A face with no texture is left alone, and a neighbour with no texture on that face never connects.
        TexturedGrid gap = new TexturedGrid().put(0, 0, 0, 1, 1, 7, -1, 1, 1).put(1, 0, 0, 1, 1, 7, 7, 1, 1);
        check(at(tiles(gap, rule, 0, 0, 0), CtmFace.SOUTH) == -1, "a face without a texture is untouched");
        check(at(tiles(gap, rule, 1, 0, 0), CtmFace.SOUTH) == 3, "a neighbour with no texture on that face does not connect");
        // Restricting to the faces that show the rule's texture (texture rules): other faces stay vanilla.
        int[] onlyNorth = CtmFaceTileResolver.resolve(world, rule, EnumSet.of(CtmFace.NORTH), 1, 0, 0);
        check(at(onlyNorth, CtmFace.NORTH) == 0 && at(onlyNorth, CtmFace.SOUTH) == -1, "explicit faces narrow the rule");
        // The 47-tile method uses the same per-face groups.
        CtmRuleCompiler.CompiledRule ctm = rule(CtmMethod.CTM, 47, List.of(), 0, CtmSymmetry.NONE, 0, 0);
        TexturedGrid wall = new TexturedGrid();
        for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) wall.put(x, y, 0, 1, 1, 7, 7, 1, 1);
        wall.put(1, 1, 0, 1, 1, 9, 7, 1, 1); // the middle block shows another texture on the north face
        check(at(tiles(wall, ctm, 1, 1, 0), CtmFace.SOUTH) == CtmTileLayout.tileFor(255), "ctm: surrounded on a shared texture -> the all-connected tile");
        check(at(tiles(wall, ctm, 1, 1, 0), CtmFace.NORTH) == CtmTileLayout.tileFor(0), "ctm: nothing shares the middle block's north texture -> the isolated tile");
    }

    private static void properties() {
        String block = "matchBlocks=glass\n";
        check(ok("method=fixed\ntiles=0\n" + block), "fixed with 1 tile");
        check(!ok("method=fixed\ntiles=0-1\n" + block) && reason("method=fixed\ntiles=0-1\n" + block).contains("needs 1 tile"), "fixed needs 1 tile");
        check(ok("method=horizontal\ntiles=0-3\n" + block), "horizontal with 4 tiles");
        check(reason("method=horizontal\ntiles=0-2\n" + block).contains("needs 4 tiles"), "horizontal with 3 tiles is reported");
        check(ok("method=vertical\ntiles=0-3\n" + block), "vertical with 4 tiles");
        check(ok("method=top\ntiles=0\n" + block), "top with 1 tile");
        check(ok("method=random\ntiles=0-4\n" + block), "random with any number of tiles");
        check(ok("method=random\ntiles=0-2\nweights=5 1 2\nrandomLoops=3\nsymmetry=opposite\n" + block), "random with weights, loops and symmetry");
        check(reason("method=random\ntiles=0-2\nweights=1 2\n" + block).contains("weights has 2 entries but there are 3 tiles"), "weights count must match");
        check(reason("method=random\ntiles=0-2\nweights=1 x 2\n" + block).contains("positive whole numbers"), "weights must be numbers");
        check(reason("method=random\ntiles=0-2\nweights=1 0 2\n" + block).contains("positive whole numbers"), "weights must be positive");
        check(reason("method=random\ntiles=0-2\nrandomLoops=10\n" + block).contains("randomLoops"), "randomLoops above 9 is an error");
        check(reason("method=random\ntiles=0-2\nsymmetry=sideways\n" + block).contains("unknown symmetry"), "unknown symmetry is an error");
        check(ok("method=repeat\nwidth=2\nheight=2\ntiles=0-3\n" + block), "repeat with matching size");
        check(reason("method=repeat\nwidth=2\nheight=2\ntiles=0-4\n" + block).contains("width * height = 4"), "repeat tile count must match the size");
        check(reason("method=repeat\ntiles=0-3\n" + block).contains("needs width and height"), "repeat needs a size");
        check(reason("method=repeat\nwidth=2\nheight=2\ntiles=0-3\nsymmetry=all\n" + block).contains("not all"), "repeat rejects symmetry=all");
        // Honest reporting of everything not implemented.
        for (String unsupported : new String[] {"ctm_compact", "horizontal+vertical", "vertical+horizontal", "overlay", "overlay_ctm", "overlay_random"}) {
            String why = reason("method=" + unsupported + "\ntiles=0-6\n" + block);
            check(why.contains("'" + unsupported + "' is not implemented"), unsupported + " is reported as not implemented: " + why);
        }
        check(reason("method=banana\ntiles=0\n" + block).contains("unknown method 'banana'"), "an unknown method is named");
        check(reason("method=ctm\ntiles=0-46\ninnerSeams=true\n" + block).contains("innerSeams=true is not implemented"), "innerSeams=true is reported");
        check(ok("method=ctm\ntiles=0-46\ninnerSeams=false\n" + block), "innerSeams=false is fine");
        check(reason("method=random\ntiles=0-2\nlinked=true\n" + block).contains("linked=true is not implemented"), "linked=true is reported");
        // Rule precedence: a higher weight beats an earlier file name; equal weights keep file-name order.
        java.util.Map<String, String> files = new java.util.LinkedHashMap<>();
        files.put("minecraft:optifine/ctm/a/a.properties", "method=fixed\ntiles=a\nmatchBlocks=sand\n");
        files.put("minecraft:optifine/ctm/b/b.properties", "method=fixed\ntiles=b\nmatchBlocks=sand\nweight=5\n");
        files.put("minecraft:optifine/ctm/c/c.properties", "method=fixed\ntiles=c\nmatchBlocks=sand\nweight=5\n");
        CtmBlockIndex heavy = CtmBlockIndex.build(CtmRuleCatalog.parse(files));
        check(heavy.ruleFor("minecraft:sand").resourceId().equals("minecraft:optifine/ctm/b/b.properties"),
                "the highest weight wins, and equal weights fall back to file name");
        files.remove("minecraft:optifine/ctm/b/b.properties");
        files.remove("minecraft:optifine/ctm/c/c.properties");
        check(CtmBlockIndex.build(CtmRuleCatalog.parse(files)).ruleFor("minecraft:sand").resourceId().equals("minecraft:optifine/ctm/a/a.properties"),
                "with equal weights the first file name wins");
        check(CtmProperties.parse("method=fixed\ntiles=a\nmatchBlocks=sand\nweight=x\n").errors.stream().anyMatch(e -> e.contains("weight must be a whole number")),
                "a non-numeric rule weight is an error");

        // The compiler carries the new fields through.
        CtmRuleCompiler.Result result = CtmRuleCompiler.compile(new CtmRuleCatalog.Rule("minecraft:optifine/ctm/sand/sand.properties",
                CtmProperties.parse("method=random\ntiles=a b c\nweights=3 2 1\nrandomLoops=2\nsymmetry=opposite\nweight=7\nmatchBlocks=sand\n"), List.of()));
        check(result.ok(), "random rule compiles: " + result.reasons());
        CtmRuleCompiler.CompiledRule compiled = result.rule();
        check(compiled.method() == CtmMethod.RANDOM && compiled.weights().equals(List.of(3, 2, 1)) && compiled.randomLoops() == 2
                && compiled.symmetry() == CtmSymmetry.OPPOSITE && compiled.ruleWeight() == 7, "compiled rule keeps method, weights, loops, symmetry and weight");
        check(compiled.tileIds().equals(List.of("minecraft:optifine/ctm/sand/a", "minecraft:optifine/ctm/sand/b", "minecraft:optifine/ctm/sand/c")),
                "tile names resolve next to the rule file");
    }

    private static boolean ok(String text) {
        CtmRuleCompiler.Result result = CtmRuleCompiler.compile(new CtmRuleCatalog.Rule("minecraft:optifine/ctm/x/x.properties",
                CtmProperties.parse(text), List.of()));
        return result.ok();
    }

    private static String reason(String text) {
        CtmRuleCompiler.Result result = CtmRuleCompiler.compile(new CtmRuleCatalog.Rule("minecraft:optifine/ctm/x/x.properties",
                CtmProperties.parse(text), List.of()));
        return String.join("; ", result.reasons());
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
