package dev.opticore.ctm;

import java.util.EnumSet;

public final class CtmPropertiesSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    public static void main(String[] a) {
        CtmProperties p = CtmProperties.parse("""
                # glass
                method=ctm
                tiles=0-46
                matchBlocks=glass minecraft:tinted_glass
                faces=all
                """);
        check("valid ctm rule has no errors", p.errors.isEmpty());
        check("range 0-46 expands to 47 tiles", p.tiles.size() == 47 && p.tiles.get(0).equals("0") && p.tiles.get(46).equals("46"));
        check("block names are namespaced when bare", p.matchBlocks.get(0).equals("minecraft:glass") && p.matchBlocks.get(1).equals("minecraft:tinted_glass"));
        check("faces=all gives six faces", p.faces.equals(EnumSet.allOf(CtmFace.class)));
        check("connect defaults to block with matchBlocks", p.connect.equals("block"));
        check("valid 47-tile ctm rule is supported", p.unsupportedReasons().isEmpty());

        CtmProperties q = CtmProperties.parse("tiles=0-11\nmatchTiles=stone\n");
        check("method defaults to ctm", q.method.equals("ctm"));
        check("connect defaults to tile with matchTiles only", q.connect.equals("tile"));
        check("wrong tile count for ctm is reported", q.unsupportedReasons().stream().anyMatch(s -> s.contains("47")));

        CtmProperties h = CtmProperties.parse("method=ctm_compact\ntiles=0-4\nmatchBlocks=glass_pane\n");
        check("unimplemented method is reported, not silently accepted",
                h.errors.isEmpty() && h.unsupportedReasons().stream().anyMatch(s -> s.contains("ctm_compact")));

        check("missing tiles is an error", !CtmProperties.parse("matchBlocks=stone").errors.isEmpty());
        check("missing matchBlocks/matchTiles is an error", !CtmProperties.parse("tiles=0-46").errors.isEmpty());
        check("line without '=' is an error", !CtmProperties.parse("tiles=0-46\nmatchBlocks=stone\nbroken").errors.isEmpty());
        check("descending range is an error", !CtmProperties.parse("tiles=5-1\nmatchBlocks=stone").errors.isEmpty());
        check("unknown face is an error", !CtmProperties.parse("tiles=0\nmatchBlocks=stone\nfaces=sideways").errors.isEmpty());
        check("unknown connect value is an error", !CtmProperties.parse("tiles=0\nmatchBlocks=stone\nconnect=magic").errors.isEmpty());
        check("connect=state is flagged unsupported", CtmProperties.parse("tiles=0-46\nmatchBlocks=stone\nconnect=state").unsupportedReasons().stream().anyMatch(s -> s.contains("state")));

        CtmProperties big = CtmProperties.parse("tiles=0-99999999\nmatchBlocks=stone");
        check("huge tile range is rejected without allocating it", !big.errors.isEmpty() && big.tiles.size() <= CtmProperties.MAX_TILES);

        StringBuilder sb = new StringBuilder("tiles=0\nmatchBlocks=stone\n");
        for (int i = 0; i < 600; i++) sb.append("x").append(i).append("=1\n");
        check("too many lines is rejected", !CtmProperties.parse(sb.toString()).errors.isEmpty());

        CtmProperties f = CtmProperties.parse("tiles=0\nmatchBlocks=stone\nfaces=sides, top\nfoo=bar\n");
        check("sides + top = five faces", f.faces.equals(EnumSet.of(CtmFace.NORTH, CtmFace.SOUTH, CtmFace.EAST, CtmFace.WEST, CtmFace.UP)));
        check("unknown keys are listed as ignored", f.ignoredKeys.contains("foo") && f.errors.isEmpty());
        check("CRLF input parses", CtmProperties.parse("tiles=0-46\r\nmatchBlocks=stone\r\n").unsupportedReasons().isEmpty());
        check("mixed tile names and ranges", CtmProperties.parse("tiles=a 3-5 b\nmatchBlocks=stone").tiles.equals(java.util.List.of("a", "3", "4", "5", "b")));

        CtmProperties duplicate = CtmProperties.parse("tiles=0-46\ntiles=0-46\nmatchBlocks=stone");
        check("duplicate recognized keys are rejected", duplicate.errors.stream().anyMatch(s -> s.contains("duplicate key 'tiles'")));
        CtmProperties empty = CtmProperties.parse("tiles=\nmatchBlocks=stone");
        check("empty tile value is rejected", empty.errors.stream().anyMatch(s -> s.contains("empty value for 'tiles'")));
        CtmProperties emptyFaces = CtmProperties.parse("tiles=0-46\nmatchBlocks=stone\nfaces=");
        check("explicit empty faces are rejected", !emptyFaces.errors.isEmpty() && emptyFaces.faces.isEmpty());
        check("bang comments are ignored", CtmProperties.parse("! comment\ntiles=0-46\nmatchBlocks=stone").unsupportedReasons().isEmpty());
        check("null input returns a validation error", CtmProperties.parse(null).errors.stream().anyMatch(s -> s.contains("input is null")));

        System.out.println("CtmPropertiesSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
