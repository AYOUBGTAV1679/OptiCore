package dev.opticore.client.ctm;

import dev.opticore.ctm.CtmFaceTileResolver;
import dev.opticore.ctm.CtmQuadUv;
import dev.opticore.ctm.CtmRuleCompiler;
import dev.opticore.ctm.CtmUvRemapper;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;

import java.util.ArrayList;
import java.util.List;

/**
 * Wraps a block's vanilla model. getModelData (called by Forge on the chunk-compile thread with the region) works
 * out the tile of each face from the neighbouring blocks; getQuads then swaps the sprite and remaps UVs for those
 * faces. Any problem leaves the vanilla quads untouched. The wrapper keeps only the block id: rules and sprites are
 * read from CtmRuntime at call time, so nothing from an older resource reload is retained.
 */
public final class CtmBakedModel extends BakedModelWrapper<BakedModel> {
    private final String blockId;

    public CtmBakedModel(BakedModel original, String blockId) {
        super(original);
        this.blockId = blockId;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        ModelData base = super.getModelData(level, pos, state, modelData);
        try {
            CtmRuleCompiler.CompiledRule rule = CtmRuntime.index().ruleFor(blockId);
            if (rule == null) return base;
            CtmLevelView view = new CtmLevelView(level, state, rule.connect() == CtmRuleCompiler.Connect.STATE);
            int[] tiles = CtmFaceTileResolver.resolve(view, rule.faces(), pos.getX(), pos.getY(), pos.getZ());
            if (!CtmFaceTileResolver.anyChange(tiles)) return base;
            return base.derive().with(CtmModelData.FACE_TILES, new CtmFaceTiles(rule, tiles)).build();
        } catch (RuntimeException exception) {
            CtmRuntime.reportFailure("getModelData for " + blockId, exception);
            return base;
        }
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data, RenderType renderType) {
        List<BakedQuad> quads = super.getQuads(state, side, rand, data, renderType);
        if (side == null || quads.isEmpty()) return quads;
        CtmFaceTiles faceTiles = data.get(CtmModelData.FACE_TILES);
        if (faceTiles == null) return quads;
        try {
            return rewrite(quads, faceTiles);
        } catch (RuntimeException exception) {
            CtmRuntime.reportFailure("getQuads for " + blockId, exception);
            return quads;
        }
    }

    private static List<BakedQuad> rewrite(List<BakedQuad> quads, CtmFaceTiles faceTiles) {
        List<BakedQuad> result = null; // allocated only if at least one quad changes; vanilla's list is never mutated
        for (int i = 0; i < quads.size(); i++) {
            BakedQuad original = quads.get(i);
            BakedQuad replacement = rewriteQuad(original, faceTiles);
            if (replacement != original && result == null) {
                result = new ArrayList<>(quads);
            }
            if (result != null) result.set(i, replacement);
        }
        return result == null ? quads : result;
    }

    private static BakedQuad rewriteQuad(BakedQuad quad, CtmFaceTiles faceTiles) {
        int tile = faceTiles.tiles()[quad.getDirection().get3DDataValue()];
        if (tile < 0) return quad;
        TextureAtlasSprite target = CtmRuntime.tileSprite(faceTiles.rule().tileIds().get(tile));
        if (target == null) return quad;
        TextureAtlasSprite source = quad.getSprite();
        int[] vertices = CtmQuadUv.remapVertices(quad.getVertices(),
                new CtmUvRemapper.SpriteUv(source.getU0(), source.getV0(), source.getU1(), source.getV1()),
                new CtmUvRemapper.SpriteUv(target.getU0(), target.getV0(), target.getU1(), target.getV1()));
        if (vertices == null) return quad;
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), target, quad.isShade(), quad.hasAmbientOcclusion());
    }
}
