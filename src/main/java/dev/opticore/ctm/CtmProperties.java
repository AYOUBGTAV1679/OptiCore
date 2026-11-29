package dev.opticore.ctm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Parser/validator for a connected-textures rule file in a resource pack.
 * Pure text processing: no Minecraft types and no file access. Reports problems instead of guessing.
 *
 * Recognised keys: method, tiles, matchBlocks, matchTiles, faces, connect. Other keys are reported as
 * ignored (not an error). Key semantics follow the documented subset understood by OptiCore; they have
 * NOT been checked against real packs or OptiFine itself.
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
        this.method = method;
        this.tiles = Collections.unmodifiableList(tiles);
        this.matchBlocks = Collections.unmodifiableList(matchBlocks);
        this.matchTiles = Collections.unmodifiableList(matchTiles);
        this.faces = Collections.unmodifiableSet(faces);
        this.connect = connect;
        this.errors = Collections.unmodifiableList(errors);
        this.ignoredKeys = Collections.unmodifiableList(ignoredKeys);
    }

    public static CtmProperties parse(String text) {
        List<String> errors = new ArrayList<>(), ignored = new ArrayList<>();
        if (text == null) {
            errors.add("input is null");
            text = "";
        }

        String method = null, connect = null, tilesRaw = null, blocksRaw = null, tileMatchRaw = null, facesRaw = null;
        Set<String> seenKeys = new HashSet<>();
        String[] lines = text.split("\\R", -1);
        if (lines.length > MAX_LINES) errors.add("too many lines (" + lines.length + " > " + MAX_LINES + ")");

        for (int i = 0; i < Math.min(lines.length, MAX_LINES); i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) {
                errors.add("line " + (i + 1) + ": expected key=value");
                continue;
            }

            String key = line.substring(0, eq).trim(), val = line.substring(eq + 1).trim();
            boolean recognised = switch (key) {
                case "method", "tiles", "matchBlocks", "matchTiles", "faces", "connect" -> true;
                default -> false;
            };
            if (!recognised) {
                ignored.add(key);
                continue;
            }
            if (!seenKeys.add(key)) errors.add("line " + (i + 1) + ": duplicate key '" + key + "'");
            if (val.isEmpty()) errors.add("line " + (i + 1) + ": empty value for '" + key + "'");

            switch (key) {
                case "method" -> method = val;
                case "tiles" -> tilesRaw = val;
                case "matchBlocks" -> blocksRaw = val;
                case "matchTiles" -> tileMatchRaw = val;
                case "faces" -> facesRaw = val;
                case "connect" -> connect = val;
                default -> throw new IllegalStateException("unreachable recognised key: " + key);
            }
        }

        if (method == null) method = "ctm";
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

    /** Why OptiCore cannot render this rule today (empty = it can use the matching core). */
    public List<String> unsupportedReasons() {
        List<String> reasons = new ArrayList<>(errors);
        if (!method.equals("ctm")) {
            reasons.add("method '" + method + "' is not implemented (only 'ctm' is)");
        } else if (tiles.size() != ConnectionMask.CLASS_COUNT) {
            reasons.add("method 'ctm' needs " + ConnectionMask.CLASS_COUNT + " tiles, found " + tiles.size());
        }
        if (connect.equals("state")) reasons.add("connect=state is not implemented");
        return reasons;
    }

    private static void expandTiles(String raw, List<String> out, List<String> errors) {
        if (raw.isBlank()) return;
        for (String token : raw.trim().split("\\s+")) {
            if (token.isEmpty()) continue;
            int dash = token.indexOf('-');
            if (dash > 0 && dash < token.length() - 1
                    && isInt(token.substring(0, dash)) && isInt(token.substring(dash + 1))) {
                int first = Integer.parseInt(token.substring(0, dash));
                int last = Integer.parseInt(token.substring(dash + 1));
                if (first > last) {
                    errors.add("descending tile range '" + token + "'");
                    continue;
                }
                if ((long) last - first + 1 + out.size() > MAX_TILES) {
                    errors.add("more than " + MAX_TILES + " tiles");
                    return;
                }
                for (int number = first; number <= last; number++) out.add(Integer.toString(number));
            } else {
                if (out.size() >= MAX_TILES) {
                    errors.add("more than " + MAX_TILES + " tiles");
                    return;
                }
                out.add(token);
            }
        }
    }

    private static boolean isInt(String value) {
        if (value.isEmpty() || value.length() > 9) return false;
        for (int i = 0; i < value.length(); i++) if (!Character.isDigit(value.charAt(i))) return false;
        return true;
    }

    private static List<String> tokens(String raw, boolean namespaceBlocks) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) return out;
        for (String token : raw.trim().split("\\s+")) {
            if (token.isEmpty()) continue;
            out.add(namespaceBlocks && token.indexOf(':') < 0 && token.indexOf('=') < 0
                    ? "minecraft:" + token : token);
        }
        return out;
    }

    private static Set<CtmFace> parseFaces(String raw, List<String> errors) {
        if (raw == null) return EnumSet.allOf(CtmFace.class);
        Set<CtmFace> set = EnumSet.noneOf(CtmFace.class);
        if (raw.isBlank()) return set;
        for (String token : raw.trim().split("[\\s,]+")) {
            switch (token.toLowerCase(java.util.Locale.ROOT)) {
                case "all" -> set.addAll(EnumSet.allOf(CtmFace.class));
                case "sides" -> set.addAll(EnumSet.of(CtmFace.NORTH, CtmFace.SOUTH, CtmFace.EAST, CtmFace.WEST));
                case "top" -> set.add(CtmFace.UP);
                case "bottom" -> set.add(CtmFace.DOWN);
                case "north" -> set.add(CtmFace.NORTH);
                case "south" -> set.add(CtmFace.SOUTH);
                case "east" -> set.add(CtmFace.EAST);
                case "west" -> set.add(CtmFace.WEST);
                default -> errors.add("unknown face '" + token + "'");
            }
        }
        return set;
    }
}
