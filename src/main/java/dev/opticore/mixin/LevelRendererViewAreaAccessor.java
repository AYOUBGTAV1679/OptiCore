package dev.opticore.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only access to the active loaded-section grid owned by LevelRenderer. */
@Mixin(LevelRenderer.class)
public interface LevelRendererViewAreaAccessor {
    @Accessor("viewArea")
    ViewArea opticore$getViewArea();
}
