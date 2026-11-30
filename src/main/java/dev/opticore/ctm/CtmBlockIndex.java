package dev.opticore.ctm;

import dev.opticore.ctm.CtmRuleCompiler.CompiledRule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable lookup from block id to the compiled rules that apply to it, built from a catalog snapshot.
 * Precedence: rules are visited in catalog (lexical resource id) order and the FIRST rule for a block wins; later
 * rules for the same block are reported as shadowed. (OptiFine's priority/weight handling is not implemented.)
 * Also bounds the number of tile sprites a pack may force into the atlas.
 */
public final class CtmBlockIndex {
    public static final int MAX_TILE_SPRITES = 2048;

    private final Map<String, CompiledRule> byBlock;
    private final Set<String> tileIds;
    private final List<String> diagnostics;
    private final int compiledRules;

    private CtmBlockIndex(Map<String, CompiledRule> byBlock, Set<String> tileIds, List<String> diagnostics, int compiledRules) {
        this.byBlock = byBlock;
        this.tileIds = Collections.unmodifiableSet(tileIds);
        this.diagnostics = List.copyOf(diagnostics);
        this.compiledRules = compiledRules;
    }

    public static CtmBlockIndex empty() {
        return new CtmBlockIndex(Map.of(), new LinkedHashSet<>(), List.of(), 0);
    }

    public static CtmBlockIndex build(CtmRuleCatalog.Snapshot snapshot) {
        Map<String, CompiledRule> byBlock = new HashMap<>();
        Set<String> tiles = new LinkedHashSet<>();
        List<String> diagnostics = new ArrayList<>(snapshot.diagnostics());
        int compiled = 0;
        for (CtmRuleCatalog.Rule rule : snapshot.rules()) {
            CtmRuleCompiler.Result r = CtmRuleCompiler.compile(rule);
            if (!r.ok()) {
                diagnostics.add(rule.resourceId() + ": not used (" + String.join("; ", r.reasons()) + ")");
                continue;
            }
            CompiledRule cr = r.rule();
            Set<String> newTiles = new LinkedHashSet<>(cr.tileIds());
            newTiles.removeAll(tiles);
            if (tiles.size() + newTiles.size() > MAX_TILE_SPRITES) {
                diagnostics.add(rule.resourceId() + ": not used (tile sprite limit " + MAX_TILE_SPRITES + " reached)");
                continue;
            }
            boolean claimedAny = false;
            for (String block : cr.blocks()) {
                if (byBlock.containsKey(block)) {
                    diagnostics.add(rule.resourceId() + ": block " + block + " already handled by " + byBlock.get(block).resourceId());
                } else {
                    byBlock.put(block, cr);
                    claimedAny = true;
                }
            }
            if (claimedAny) { tiles.addAll(cr.tileIds()); compiled++; }
        }
        return new CtmBlockIndex(Map.copyOf(byBlock), tiles, diagnostics, compiled);
    }

    /** The rule that applies to a block id such as "minecraft:glass", or null. */
    public CompiledRule ruleFor(String blockId) { return byBlock.get(blockId); }
    public boolean isEmpty() { return byBlock.isEmpty(); }
    public int blockCount() { return byBlock.size(); }
    public int compiledRuleCount() { return compiledRules; }
    /** Every tile resource location (no extension) that the active rules may draw. */
    public Set<String> tileIds() { return tileIds; }
    public List<String> diagnostics() { return diagnostics; }
}
