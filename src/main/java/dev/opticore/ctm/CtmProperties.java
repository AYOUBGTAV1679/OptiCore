package dev.opticore.ctm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Parser/validator for a connected-textures rule file ({@code *.properties}) in a resource pack.
 * Pure text processing: no Minecraft types, no file access. Reports problems instead of guessing.
 *
 * Recognised keys: method, tiles, matchBlocks, matchTiles, faces, connect. Other keys are reported as
 * ignored (not an error). Key semantics follow OptiFine's published CTM format as understood by the
 * author; they have NOT been checked against real packs or OptiFine itself.
 */
public final class CtmProperties {
    public static final int MAX_TILES = 1024;
    public static final int MAX_LINES = 512;

    public final String method;
    public final List<String> tiles;
    public final List<String> matchBlocks;
    public final List<String> matchTiles;
    public final Set<CtmFace> faces;
    public final String connect;
    /** Syntax/semantic problems found while parsing; non-empty means the rule must not be used. */
    public final List<String> errors;
    /** Keys that were present but are not understood (informational). */
    public final List<String> ignoredKeys;

    private CtmProperties(String method, List<String> tiles, List<String> matchBlocks, List<String> matchTiles,
                          Set<CtmFace> faces, String connect, List<String> errors, List<String> ignoredKeys) {
        this.method = method; this.tiles = Collections.unmodifiableList(tiles);
        this.matchBlocks = Collections.unmodifiableList(matchBlocks);
        this.matchTiles = Collections.unmodifiableList(matchTiles);
        this.faces = Collections.unmodifiableSet(faces); this.connect = connect;
        this.errors = Collections.unmodifiableList(errors); this.ignoredKeys = Collections.unmodifiableList(ignoredKeys);
    }

    public static CtmProperties parse(String text) {
        List<String> errors = new ArrayList<>(), ignored = new ArrayList<>();
        String method = null, connect = null, tilesRaw = null, blocksRaw = null, tileMatchRaw = null, facesRaw = null;
        String[] lines = text.split("\\R", -1);
        if (lines.length > MAX_LINES) errors.add("too many lines (" + lines.length + " > " + MAX_LINES + ")");
        for (int i = 0; i < Math.min(lines.length, MAX_LINES); i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) { errors.add("line " + (i + 1) + ": expected key=value"); continue; }
            String key = line.substring(0, eq).trim(), val = line.substring(eq + 1).trim();
            switch (key) {
                case "method" -> method = val;
                case "tiles" -> tilesRaw = val;
                case "matchBlocks" -> blocksRaw = val;
                case "matchTiles" -> tileMatchRaw = val;
                case "faces" -> facesRaw = val;
                case "connect" -> connect = val;
                default -> ignored.add(key);
            }
        }
        if (method == null) method = "ctm"; // documented default

        List<String> tiles = new ArrayList<>();
        if (tilesRaw == null) errors.add("missing 'tiles'");
        else expandTiles(tilesRaw, tiles, errors);

        List<String> blocks = tokens(blocksRaw, true), matchT = tokens(tileMatchRaw, false);
        if (blocks.isEmpty() && matchT.isEmpty()) errors.add("needs matchBlocks or matchTiles");

        Set<CtmFace> faces = parseFaces(facesRaw, errors);

        if (connect == null) connect = blocks.isEmpty() ? "tile" : "block";
        if (!connect.equals("block") && !connect.equals("tile") && !connect.equals("state")) {
            errors.add("unknown connect value '" + connect + "'");
        }
        return new CtmProperties(method, tiles, blocks, matchT, faces, connect, errors, ignored);
    }

    /** Why OptiCore cannot render this rule today (empty = it can use the matching core). Includes parse errors. */
    public List<String> unsupportedReasons() {
        List<String> r = new ArrayList<>(errors);
        if (!method.equals("ctm")) r.add("method '" + method + "' is not implemented (only 'ctm' is)");
        else if (tiles.size() != ConnectionMask.CLASS_COUNT) {
            r.add("method 'ctm' needs " + ConnectionMask.CLASS_COUNT + " tiles, found " + tiles.size());
        }
        if (connect.equals("state")) r.add("connect=state is not implemented");
        return r;
    }

    private static void expandTiles(String raw, List<String> out, List<String> errors) {
        for (String tok : raw.trim().split("\\s+")) {
            if (tok.isEmpty()) continue;
            int dash = tok.indexOf('-');
            if (dash > 0 && dash < tok.length() - 1 && isInt(tok.substring(0, dash)) && isInt(tok.substring(dash + 1))) {
                int a = Integer.parseInt(tok.substring(0, dash)), b = Integer.parseInt(tok.substring(dash + 1));
                if (a > b) { errors.add("descending tile range '" + tok + "'"); continue; }
                if ((long) b - a + 1 + out.size() > MAX_TILES) { errors.add("more than " + MAX_TILES + " tiles"); return; }
                for (int n = a; n <= b; n++) out.add(Integer.toString(n));
            } else {
                if (out.size() >= MAX_TILES) { errors.add("more than " + MAX_TILES + " tiles"); return; }
                out.add(tok);
            }
        }
    }

    private static boolean isInt(String s) {
        if (s.isEmpty() || s.length() > 9) return false;
        for (int i = 0; i < s.length(); i++) if (!Character.isDigit(s.charAt(i))) return false;
        return true;
    }

    private static List<String> tokens(String raw, boolean namespaceBlocks) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String t : raw.trim().split("\\s+")) {
            if (t.isEmpty()) continue;
            out.add(namespaceBlocks && t.indexOf(':') < 0 && t.indexOf('=') < 0 ? "minecraft:" + t : t);
        }
        return out;
    }

    private static Set<CtmFace> parseFaces(String raw, List<String> errors) {
        Set<CtmFace> set = EnumSet.noneOf(CtmFace.class);
        if (raw == null || raw.isBlank()) return EnumSet.allOf(CtmFace.class);
        for (String t : raw.trim().split("[\\s,]+")) {
            switch (t.toLowerCase(java.util.Locale.ROOT)) {
                case "all" -> set.addAll(EnumSet.allOf(CtmFace.class));
                case "sides" -> set.addAll(EnumSet.of(CtmFace.NORTH, CtmFace.SOUTH, CtmFace.EAST, CtmFace.WEST));
                case "top" -> set.add(CtmFace.UP);
                case "bottom" -> set.add(CtmFace.DOWN);
                case "north" -> set.add(CtmFace.NORTH);
                case "south" -> set.add(CtmFace.SOUTH);
                case "east" -> set.add(CtmFace.EAST);
                case "west" -> set.add(CtmFace.WEST);
                default -> errors.add("unknown face '" + t + "'");
            }
        }
        return set;
    }
}
