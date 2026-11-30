package dev.opticore.mixin;

import dev.opticore.client.DynamicLightController;
import dev.opticore.light.DynamicLightSnapshot;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds client-only dynamic block light to vanilla's packed light sample.
 * Vanilla sky light and all existing block light are preserved: only the block-light nibble can be raised.
 *
 * Both getLightColor overloads are hooked. Chunk meshing uses the (level, state, pos) form; the (level, pos) form
 * serves block entities and others. Hooking both is harmless because the result is a max().
 *
 * The hot path is called thousands of times per chunk rebuild on several threads, so it reads only the lock-free
 * snapshot and returns at once when no source is active (which includes "feature disabled": the controller
 * clears all sources then). The injectors are optional: if a target is missing the game still starts and that path has no effect.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererDynamicLightMixin {
    @Inject(
            method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"),
            cancellable = true,
            require = 0
    )
    private static void opticore$addDynamicBlockLightWithState(
            BlockAndTintGetter level,
            BlockState state,
            BlockPos pos,
            CallbackInfoReturnable<Integer> callback
    ) {
        opticore$apply(pos, callback);
    }

    @Inject(
            method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"),
            cancellable = true,
            require = 0
    )
    private static void opticore$addDynamicBlockLight(
            BlockAndTintGetter level,
            BlockPos pos,
            CallbackInfoReturnable<Integer> callback
    ) {
        opticore$apply(pos, callback);
    }

    @Unique
    private static void opticore$apply(BlockPos pos, CallbackInfoReturnable<Integer> callback) {
        DynamicLightSnapshot snapshot = DynamicLightController.snapshot();
        if (snapshot.isEmpty()) return;

        int packed = callback.getReturnValue();
        int vanillaBlock = (packed >>> 4) & 0xF;
        int dynamicBlock = snapshot.lightAt(pos.getX(), pos.getY(), pos.getZ());
        if (dynamicBlock <= vanillaBlock) return;

        // Packed light stores block light in bits 4..7 and sky light in bits 20..23.
        callback.setReturnValue((packed & ~0xF0) | ((dynamicBlock & 0xF) << 4));
    }
}
