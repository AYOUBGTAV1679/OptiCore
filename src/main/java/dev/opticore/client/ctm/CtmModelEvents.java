package dev.opticore.client.ctm;

import com.mojang.logging.LogUtils;
import dev.opticore.OptiCore;
import dev.opticore.client.CtmRuleRepository;
import dev.opticore.ctm.CtmBlockIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Wraps the baked block-state models of blocks that have a usable CTM rule. Item ("inventory") models are never touched. */
@Mod.EventBusSubscriber(modid = OptiCore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CtmModelEvents {
    private static final Logger LOGGER = LogUtils.getLogger();

    private CtmModelEvents() {}

    /**
     * Textures used by a model that have a texture rule. Looks at every culled face and at the uncullable quads with no
     * block state, which is what vanilla-style models answer to; models that need a state to produce quads (multiparts,
     * some mod models) contribute nothing and simply stay unwrapped for texture rules.
     */
    private static Set<String> ruledSprites(BakedModel model, CtmBlockIndex index) {
        Set<String> found = new HashSet<>();
        try {
            RandomSource random = RandomSource.create(42L);
            for (Direction direction : Direction.values()) collect(model.getQuads(null, direction, random, ModelData.EMPTY, null), index, found);
            collect(model.getQuads(null, null, random, ModelData.EMPTY, null), index, found);
        } catch (RuntimeException exception) {
            return Set.of();
        }
        return found;
    }

    private static void collect(List<BakedQuad> quads, CtmBlockIndex index, Set<String> found) {
        for (BakedQuad quad : quads) {
            String name = quad.getSprite().contents().name().toString();
            if (index.tileRuleFor(name) != null) found.add(name);
        }
    }

    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        try {
            // Rules must be current before wrapping: this event fires during the model reload, before OptiCore's own listener.
            CtmRuleRepository.reload(Minecraft.getInstance().getResourceManager());
            CtmBlockIndex index = CtmRuntime.index();
            if (index.isEmpty()) return;

            Map<ResourceLocation, BakedModel> models = event.getModels();
            Map<ResourceLocation, BakedModel> replacements = new HashMap<>();
            for (Map.Entry<ResourceLocation, BakedModel> entry : models.entrySet()) {
                if (!(entry.getKey() instanceof ModelResourceLocation location) || "inventory".equals(location.getVariant())) continue;
                String blockId = location.getNamespace() + ":" + location.getPath();
                Set<String> ruledSprites = index.hasTileRules() ? ruledSprites(entry.getValue(), index) : Set.of();
                if (index.ruleFor(blockId) != null || !ruledSprites.isEmpty()) {
                    replacements.put(entry.getKey(), new CtmBakedModel(entry.getValue(), blockId, ruledSprites));
                }
            }
            models.putAll(replacements);
            LOGGER.info("OptiCore CTM: wrapped {} block-state model(s)", replacements.size());
        } catch (RuntimeException exception) {
            CtmRuntime.reportFailure("model baking hook", exception);
        }
    }
}
