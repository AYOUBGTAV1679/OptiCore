package dev.opticore.client.ctm;

import dev.opticore.client.CtmRuleRepository;
import dev.opticore.ctm.CtmBlockIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Adds CTM tile textures to the vanilla block atlas using Forge's public stitch event.
 * This avoids registering a custom SpriteSource through Minecraft internals.
 */
@Mod.EventBusSubscriber(modid = "opticore", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CtmTextureStitchEvents {
    private CtmTextureStitchEvents() {}

    @SubscribeEvent
    public static void onTextureStitchPre(TextureStitchEvent.Pre event) {
        if (!TextureAtlas.LOCATION_BLOCKS.equals(event.getAtlas().location())) return;
        try {
            CtmBlockIndex index = CtmBlockIndex.build(
                    CtmRuleRepository.read(Minecraft.getInstance().getResourceManager()));
            for (String tileId : index.tileIds()) {
                event.addSprite(new ResourceLocation(tileId));
            }
        } catch (RuntimeException exception) {
            CtmRuntime.reportFailure("block atlas texture stitch", exception);
        }
    }
}
