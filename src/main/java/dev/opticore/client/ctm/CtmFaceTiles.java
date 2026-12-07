package dev.opticore.client.ctm;

import dev.opticore.ctm.CtmRuleCompiler;

import java.util.Map;
import java.util.Set;

/**
 * Per-block result handed from {@code getModelData} to {@code getQuads} through Forge's ModelData.
 *
 * <p>A quad is rewritten by the rule of its texture when one exists (OptiFine checks texture rules before block rules and
 * the first match wins), otherwise by the block's own rule. {@code claimedSprites} lists the textures that have a texture
 * rule even if it changed nothing for this block, so such a quad never falls through to the block rule.</p>
 *
 * <p>{@code tiles} in an {@link Entry} is indexed like Direction.get3DDataValue(); -1 means "keep the vanilla face". All
 * fields are treated as immutable and live only for one block's compilation.</p>
 */
record CtmFaceTiles(Entry blockEntry, Map<String, Entry> bySprite, Set<String> claimedSprites) {
    record Entry(CtmRuleCompiler.CompiledRule rule, int[] tiles) {}
}
