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
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern TILE_NAME = Pattern.compile("[a-z0-9_.-]+(/[a-z0-9_.-]+)*");

    public enum Connect { BLOCK, STATE, TILE }

    /** An executable rule. {@code tileIds} are resource locations (without extension) in tile-number order. */
    public record CompiledRule(String resourceId, Set<String> blocks, Connect connect,
                               Set<CtmFace> faces, List<String> tileIds,
                               CtmMethod method, List<Integer> weights, int randomLoops, CtmSymmetry symmetry,
                               int width, int height, int ruleWeight, Set<String> spriteIds) {
        public CompiledRule {
            spriteIds = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(spriteIds));
            blocks = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(blocks));
            faces = java.util.Collections.unmodifiableSet(EnumSet.copyOf(faces));
            tileIds = List.copyOf(tileIds);
            weights = List.copyOf(weights);
            if (method == null) throw new IllegalArgumentException("method is required");
            if (symmetry == null) symmetry = CtmSymmetry.NONE;
        }

        /** Same as the full constructor for a rule that matches blocks, not textures. */
        public CompiledRule(String resourceId, Set<String> blocks, Connect connect, Set<CtmFace> faces, List<String> tileIds,
                            CtmMethod method, List<Integer> weights, int randomLoops, CtmSymmetry symmetry,
                            int width, int height, int ruleWeight) {
            this(resourceId, blocks, connect, faces, tileIds, method, weights, randomLoops, symmetry, width, height,
                    ruleWeight, Set.of());
        }

        /** A plain 47-tile {@code ctm} rule (the only kind that existed before the other methods). */
        public CompiledRule(String resourceId, Set<String> blocks, Connect connect, Set<CtmFace> faces, List<String> tileIds) {
            this(resourceId, blocks, connect, faces, tileIds, CtmMethod.CTM, List.of(), 0, CtmSymmetry.NONE, 0, 0, 0);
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
        if (p.matchBlocks.isEmpty() && p.matchTiles.isEmpty()) reasons.add("no matchBlocks or matchTiles");
        Set<String> spriteIds = new LinkedHashSet<>();
        for (String token : p.matchTiles) {
            String sprite = spriteIdFor(token, reasons);
            if (sprite != null) spriteIds.add(sprite);
        }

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

        reasons.addAll(p.methodReasons());
        if (!reasons.isEmpty()) return new Result(null, dedupe(reasons));

        Connect connect = p.connect.equals("state") ? Connect.STATE : p.connect.equals("tile") ? Connect.TILE : Connect.BLOCK;
        Set<CtmFace> faces = p.faces.isEmpty() ? EnumSet.noneOf(CtmFace.class) : EnumSet.copyOf(p.faces);
        if (faces.isEmpty()) return new Result(null, List.of("no faces selected"));
        CtmMethod method = CtmMethod.fromKey(p.method);
        CtmSymmetry symmetry = CtmSymmetry.fromKey(p.symmetry);
        return new Result(new CompiledRule(resourceId, blocks, connect, faces, tileIds, method, p.weights,
                p.randomLoops, symmetry, p.width, p.height, p.weight, spriteIds), List.of());
    }

    /**
     * Texture-atlas sprite name for a {@code matchTiles} entry, or null (with a reason) when it cannot be expressed.
     * {@code sandstone} is {@code minecraft:block/sandstone}, {@code mod:name} is {@code mod:block/name}, and a path that
     * already contains a folder is used as given. Tiles produced by another CTM rule are not supported.
     */
    static String spriteIdFor(String token, List<String> reasons) {
        String name = token.endsWith(".png") ? token.substring(0, token.length() - 4) : token;
        String namespace = "minecraft";
        int colon = name.indexOf(':');
        if (colon >= 0) {
            namespace = name.substring(0, colon);
            name = name.substring(colon + 1);
        }
        if (!NAMESPACE.matcher(namespace).matches() || !TILE_NAME.matcher(name).matches() || name.contains("..")) {
            reasons.add("unsupported matchTiles entry '" + token + "'");
            return null;
        }
        if (name.startsWith("optifine/")) {
            reasons.add("matchTiles entry '" + token + "' names another rule's output tile, which is not supported");
            return null;
        }
        return namespace + ":" + (name.indexOf('/') >= 0 ? name : "block/" + name);
    }

    private static List<String> dedupe(List<String> in) {
        return new ArrayList<>(new LinkedHashSet<>(in));
    }
}
