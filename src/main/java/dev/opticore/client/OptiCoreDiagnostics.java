package dev.opticore.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.opticore.OptiCoreConfig;
import dev.opticore.client.shader.GlShaderCapabilities;
import dev.opticore.client.shader.ShaderWorldPassPrototype;
import dev.opticore.diagnostics.DiagnosticsReport;
import dev.opticore.diagnostics.HardwareProfile;
import net.minecraft.SharedConstants;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.versions.forge.ForgeVersion;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Client-side adapter that gathers the facts shown on the diagnostics screen and feeds them to the pure
 * {@link DiagnosticsReport}. Must be called on the render thread (OpenGL is queried there); off-thread or on
 * failure it reports OpenGL as unavailable instead of throwing.
 */
final class OptiCoreDiagnostics {
    private OptiCoreDiagnostics() {}

    static List<DiagnosticsReport.Line> collect() {
        long heapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L);
        HardwareProfile hardware = new HardwareProfile(heapMb, 0, 0, "", "", 0);
        try {
            if (RenderSystem.isOnRenderThread()) {
                GlShaderCapabilities caps = GlShaderCapabilities.query();
                hardware = new HardwareProfile(heapMb, caps.majorVersion(), caps.minorVersion(),
                        caps.vendor(), caps.renderer(), caps.maxCombinedTextureUnits());
            }
        } catch (RuntimeException | LinkageError ignored) {
            // keep the "OpenGL unavailable" profile; the report states that explicitly
        }

        Set<String> modIds = new HashSet<>();
        for (IModInfo info : ModList.get().getMods()) modIds.add(info.getModId());

        List<String> errors = List.of();
        String failure = ShaderWorldPassPrototype.lastFailure();
        if (failure != null && !failure.isBlank()) errors = List.of(failure);

        return DiagnosticsReport.build(new DiagnosticsReport.Input(
                SharedConstants.getCurrentVersion().getName(),
                ForgeVersion.getVersion(),
                hardware, modIds, List.of("minecraft", "forge"), errors,
                OptiCoreConfig.RENDER_CACHE_BUDGET_MB.get(),
                OptiCoreConfig.ENABLE_EXPERIMENTAL_WORLD_PASS.get()));
    }
}
