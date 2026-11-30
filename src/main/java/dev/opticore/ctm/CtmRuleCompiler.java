package dev.opticore.ctm;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns a parsed CTM rule into the exact form the renderer can execute, or explains why it cannot.
 * Pure logic. A rule is accepted only if every key it uses is understood, so an unsupported rule falls back to
 * vanilla rendering instead of being drawn approximately.
 *
 * Supported subset: method=ctm, 47 tiles, matchBlocks only (no matchTiles), connect=block or state,
 * optional faces. Tiles are resolved relative to the rule file's directory.
 */
public final class CtmRuleCompiler {
    private static final Pattern BLOCK_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern TILE_NAME = Pattern.compile("[a-z0-9_.-]+(/[a-z0-9_.-]+)*");

    public enum Connect { BLOCK, STATE }

    /** An executable rule. {@code tileIds} are resource locations (without extension) in tile-number order. */
    public record CompiledRule(String resourceId, Set<String> blocks, Connect connect,
                               Set<CtmFace> faces, List<String> tileIds) {
        public CompiledRule {
            blocks = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(blocks));
            faces = java.util.Collections.unmodifiableSet(EnumSet.copyOf(faces));
            tileIds = List.copyOf(tileIds);
        }
    }

    public record Result(CompiledRule rule, List<String> reasons) {
        public Result { reasons = List.copyOf(reasons); }
        public boolean ok() { return rule != null; }
    }

    private CtmRuleCompiler() {}

    public static Result compile(CtmRuleCatalog.Rule source) {
        List<String> reasons = new ArrayList<>();
        if (source == null || source.properties() == null) return new Result(null, List.of("rule could not be read"));
        CtmProperties p = source.properties();
        // Parse errors only: the catalog's issue list also contains "not implemented" notes (method, connect=state)
        // that describe the parser subset, not this compiler's, which decides those itself below.
        reasons.addAll(p.errors);
        if (!p.ignoredKeys.isEmpty()) reasons.add("unsupported keys: " + String.join(", ", p.ignoredKeys));
        if (!p.matchTiles.isEmpty()) reasons.add("matchTiles is not supported (only matchBlocks)");
        if (p.matchBlocks.isEmpty()) reasons.add("no matchBlocks");
        if (p.connect.equals("tile")) reasons.add("connect=tile is not supported");

        Set<String> blocks = new LinkedHashSet<>();
        for (String b : p.matchBlocks) {
            if (BLOCK_ID.matcher(b).matches()) blocks.add(b);
            else reasons.add("unsupported matchBlocks entry '" + b + "'");
        }

        String resourceId = source.resourceId();
        int colon = resourceId.indexOf(':');
        String namespace = colon >= 0 ? resourceId.substring(0, colon) : "minecraft";
        String path = colon >= 0 ? resourceId.substring(colon + 1) : resourceId;
        int slash = path.lastIndexOf('/');
        String directory = slash >= 0 ? path.substring(0, slash) : "";

        List<String> tileIds = new ArrayList<>();
        for (String token : p.tiles) {
            String name = token.startsWith("./") ? token.substring(2) : token;
            if (name.endsWith(".png")) name = name.substring(0, name.length() - 4);
            if (!TILE_NAME.matcher(name).matches() || name.contains("..")) {
                reasons.add("unsupported tile reference '" + token + "'");
                continue;
            }
            tileIds.add(namespace + ":" + (directory.isEmpty() ? name : directory + "/" + name));
        }

        if (!p.method.equals("ctm")) {
            reasons.add("method '" + p.method + "' is not implemented");
        } else if (tileIds.size() != CtmTileLayout.TILE_COUNT) {
            reasons.add("method 'ctm' needs " + CtmTileLayout.TILE_COUNT + " tiles, found " + tileIds.size());
        }
        if (!reasons.isEmpty()) return new Result(null, dedupe(reasons));

        Connect connect = p.connect.equals("state") ? Connect.STATE : Connect.BLOCK;
        Set<CtmFace> faces = p.faces.isEmpty() ? EnumSet.noneOf(CtmFace.class) : EnumSet.copyOf(p.faces);
        if (faces.isEmpty()) return new Result(null, List.of("no faces selected"));
        return new Result(new CompiledRule(resourceId, blocks, connect, faces, tileIds), List.of());
    }

    private static List<String> dedupe(List<String> in) {
        return new ArrayList<>(new LinkedHashSet<>(in));
    }
}
