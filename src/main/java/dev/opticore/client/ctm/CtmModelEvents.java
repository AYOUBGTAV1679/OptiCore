package dev.opticore.client.ctm;

import com.mojang.logging.LogUtils;
import dev.opticore.OptiCore;
import dev.opticore.client.CtmRuleRepository;
import dev.opticore.ctm.CtmBlockIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;

/** Wraps the baked block-state models of blocks that have a usable CTM rule. Item ("inventory") models are never touched. */
@Mod.EventBusSubscriber(modid = OptiCore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CtmModelEvents {
    private static final Logger LOGGER = LogUtils.getLogger();

    private CtmModelEvents() {}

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
                if (index.ruleFor(blockId) != null) {
                    replacements.put(entry.getKey(), new CtmBakedModel(entry.getValue(), blockId));
                }
            }
            models.putAll(replacements);
            LOGGER.info("OptiCore CTM: wrapped {} block-state model(s)", replacements.size());
        } catch (RuntimeException exception) {
            CtmRuntime.reportFailure("model baking hook", exception);
        }
    }
}
