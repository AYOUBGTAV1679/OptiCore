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
    /** Per-tile weights for method random (empty = equal). */
    public final List<Integer> weights;
    public final int randomLoops;
    /** none, opposite or all. */
    public final String symmetry;
    public final boolean linked;
    public final boolean innerSeams;
    /** Pattern size for method repeat (0 = not given). */
    public final int width, height;
    /** OptiFine's rule weight, kept for precedence between rules that match the same block. */
    public final int weight;
    /** Syntax/semantic problems found while parsing; non-empty means the rule must not be used. */
    public final List<String> errors;
    /** Keys that were present but are not understood (informational). */
    public final List<String> ignoredKeys;

    private CtmProperties(String method, List<String> tiles, List<String> matchBlocks, List<String> matchTiles,
                          Set<CtmFace> faces, String connect, List<Integer> weights, int randomLoops, String symmetry,
                          boolean linked, boolean innerSeams, int width, int height, int weight,
                          List<String> errors, List<String> ignoredKeys) {
        this.weights = Collections.unmodifiableList(weights);
        this.randomLoops = randomLoops;
        this.symmetry = symmetry;
        this.linked = linked;
        this.innerSeams = innerSeams;
        this.width = width;
        this.height = height;
        this.weight = weight;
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
        String weightsRaw = null, loopsRaw = null, symmetryRaw = null, linkedRaw = null, innerSeamsRaw = null,
                widthRaw = null, heightRaw = null, weightRaw = null;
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
                case "method", "tiles", "matchBlocks", "matchTiles", "faces", "connect", "weights", "randomLoops",
                        "symmetry", "linked", "innerSeams", "width", "height", "weight" -> true;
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
                case "weights" -> weightsRaw = val;
                case "randomLoops" -> loopsRaw = val;
                case "symmetry" -> symmetryRaw = val;
                case "linked" -> linkedRaw = val;
                case "innerSeams" -> innerSeamsRaw = val;
                case "width" -> widthRaw = val;
                case "height" -> heightRaw = val;
                case "weight" -> weightRaw = val;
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
        List<Integer> weights = new ArrayList<>();
        if (weightsRaw != null) {
            for (String token : weightsRaw.trim().split("\\s+")) {
                if (token.isEmpty()) continue;
                if (!isInt(token) || Integer.parseInt(token) < 1) errors.add("weights must be positive whole numbers, found '" + token + "'");
                else weights.add(Integer.parseInt(token));
            }
        }
        int randomLoops = boundedInt("randomLoops", loopsRaw, 0, 0, 9, errors);
        String symmetry = symmetryRaw == null ? "none" : symmetryRaw.toLowerCase(java.util.Locale.ROOT);
        if (CtmSymmetry.fromKey(symmetry) == null) errors.add("unknown symmetry '" + symmetryRaw + "'");
        boolean linked = bool("linked", linkedRaw, errors);
        boolean innerSeams = bool("innerSeams", innerSeamsRaw, errors);
        int width = boundedInt("width", widthRaw, 0, 1, 64, errors);
        int height = boundedInt("height", heightRaw, 0, 1, 64, errors);
        int weight = weightRaw == null ? 0 : boundedInt("weight", weightRaw, 0, -1_000_000, 1_000_000, errors);
        return new CtmProperties(method, tiles, blocks, matchT, faces, connect, weights, randomLoops, symmetry,
                linked, innerSeams, width, height, weight, errors, ignored);
    }

    /** Why OptiCore cannot render this rule today (empty = it can use the matching core). */
    public List<String> unsupportedReasons() {
        List<String> reasons = new ArrayList<>(errors);
        reasons.addAll(methodReasons());
        if (connect.equals("state")) reasons.add("connect=state is not implemented");
        return reasons;
    }

    /**
     * Problems with the method itself: unknown or unimplemented method, a tile count that does not fit it, inconsistent
     * weights or pattern size, and options that change behaviour but are not implemented.
     */
    public List<String> methodReasons() {
        List<String> reasons = new ArrayList<>();
        CtmMethod parsed = CtmMethod.fromKey(method);
        int count = tiles.size();
        if (parsed == null) {
            reasons.add(CtmMethod.isKnownUnsupported(method)
                    ? "method '" + method + "' is not implemented"
                    : "unknown method '" + method + "'");
        } else {
            switch (parsed) {
                case CTM -> {
                    if (count != ConnectionMask.CLASS_COUNT) {
                        reasons.add("method 'ctm' needs " + ConnectionMask.CLASS_COUNT + " tiles, found " + count);
                    }
                }
                case FIXED, TOP -> {
                    if (count != 1) reasons.add("method '" + method + "' needs 1 tile, found " + count);
                }
                case HORIZONTAL, VERTICAL -> {
                    if (count != 4) reasons.add("method '" + method + "' needs 4 tiles, found " + count);
                }
                case RANDOM -> {
                    if (count < 1) reasons.add("method 'random' needs at least 1 tile");
                    if (!weights.isEmpty() && weights.size() != count) {
                        reasons.add("weights has " + weights.size() + " entries but there are " + count + " tiles");
                    }
                }
                case REPEAT -> {
                    if (width < 1 || height < 1) reasons.add("method 'repeat' needs width and height");
                    else if ((long) width * height != count) {
                        reasons.add("method 'repeat' needs width * height = " + (width * height) + " tiles, found " + count);
                    }
                    if (symmetry.equals("all")) reasons.add("method 'repeat' supports symmetry none or opposite, not all");
                }
            }
        }
        if (innerSeams) reasons.add("innerSeams=true is not implemented");
        if (linked) reasons.add("linked=true is not implemented");
        return reasons;
    }

    private static int boundedInt(String key, String raw, int fallback, int min, int max, List<String> errors) {
        if (raw == null) return fallback;
        String trimmed = raw.trim();
        boolean negative = trimmed.startsWith("-");
        String digits = negative ? trimmed.substring(1) : trimmed;
        if (!isInt(digits)) {
            errors.add(key + " must be a whole number, found '" + raw + "'");
            return fallback;
        }
        long value = Long.parseLong(digits) * (negative ? -1 : 1);
        if (value < min || value > max) {
            errors.add(key + " must be between " + min + " and " + max + ", found " + value);
            return fallback;
        }
        return (int) value;
    }

    private static boolean bool(String key, String raw, List<String> errors) {
        if (raw == null) return false;
        String value = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.equals("true")) return true;
        if (value.equals("false")) return false;
        errors.add(key + " must be true or false, found '" + raw + "'");
        return false;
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
