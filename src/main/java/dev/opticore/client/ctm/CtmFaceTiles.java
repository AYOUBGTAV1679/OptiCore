package dev.opticore.client.ctm;

import dev.opticore.ctm.CtmRuleCompiler;

/**
 * Per-block result handed from {@code getModelData} to {@code getQuads} through Forge's ModelData.
 * {@code tiles} is indexed like Direction.get3DDataValue(); -1 means "keep the vanilla face". Both fields are
 * treated as immutable and live only for one block's compilation.
 */
record CtmFaceTiles(CtmRuleCompiler.CompiledRule rule, int[] tiles) {}
