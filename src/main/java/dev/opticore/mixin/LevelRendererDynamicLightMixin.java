package dev.opticore.mixin;

import dev.opticore.OptiCoreConfig;
import dev.opticore.client.DynamicLightController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds client-only dynamic block light to vanilla's packed light sample.
 * Vanilla sky light and all existing block light are preserved.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererDynamicLightMixin {
    @Inject(
            method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"),
            cancellable = true,
            require = 1
    )
    private static void opticore$addDynamicBlockLight(
            BlockAndTintGetter level,
            BlockPos pos,
            CallbackInfoReturnable<Integer> callback
    ) {
        if (!OptiCoreConfig.ENABLE_DYNAMIC_LIGHT.get()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.levelRenderer == null) return;

        int packed = callback.getReturnValue();
        int vanillaBlock = (packed >>> 4) & 0xF;
        int dynamicBlock = DynamicLightController.lightAt(pos);
        if (dynamicBlock <= vanillaBlock) return;

        // Packed light stores block light in bits 4..7 and sky light in bits 20..23.
        callback.setReturnValue((packed & ~0xF0) | ((dynamicBlock & 0xF) << 4));
    }
}
