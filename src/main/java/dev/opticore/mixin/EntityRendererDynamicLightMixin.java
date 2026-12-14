package dev.opticore.mixin;

import dev.opticore.client.DynamicLightController;
import dev.opticore.light.DynamicLightBlend;
import dev.opticore.light.DynamicLightSnapshot;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets entities (mobs, players, dropped items, and the hand in first person) pick up dynamic light.
 *
 * <p>Entities are lit through {@code EntityRenderer.getBlockLightLevel}, not through the {@code LevelRenderer.getLightColor}
 * methods that {@link LevelRendererDynamicLightMixin} covers, so without this a mob standing next to a held torch stays dark
 * while the ground around it is lit. Like the other hook its injector is optional, it returns before any work when no
 * source is active, reads no config and never lowers light.</p>
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererDynamicLightMixin {
    @Inject(
            method = "getBlockLightLevel(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"),
            cancellable = true,
            require = 0
    )
    private void opticore$addDynamicEntityLight(Entity entity, BlockPos pos, CallbackInfoReturnable<Integer> callback) {
        DynamicLightSnapshot snapshot = DynamicLightController.snapshot();
        if (snapshot.isEmpty()) return;

        int vanillaBlock = callback.getReturnValue();
        int dynamicBlock = snapshot.lightAt(pos.getX(), pos.getY(), pos.getZ());
        if (dynamicBlock <= vanillaBlock) return;

        callback.setReturnValue(DynamicLightBlend.blockLightLevel(vanillaBlock, dynamicBlock));
    }
}
