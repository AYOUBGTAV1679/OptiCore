package dev.opticore.diagnostics;

import java.util.Locale;

/** Plain snapshot of what the diagnostics screen can learn about the machine. No Minecraft types. */
public record HardwareProfile(long maxHeapMb, int glMajor, int glMinor,
                              String glVendor, String glRenderer, int maxTextureUnits) {

    public HardwareProfile {
        glVendor = glVendor == null ? "" : glVendor;
        glRenderer = glRenderer == null ? "" : glRenderer;
    }

    public boolean glKnown() { return glMajor > 0; }

    /** OpenGL 3.2+ (the GLSL 1.50 baseline OptiCore's shader path already requires). */
    public boolean glAtLeast32() { return glMajor > 3 || (glMajor == 3 && glMinor >= 2); }

    private String text() { return (glVendor + " " + glRenderer).toLowerCase(Locale.ROOT); }

    /** CPU-rendered GL (no GPU). Heuristic string match. */
    public boolean softwareRenderer() {
        String t = text();
        return t.contains("llvmpipe") || t.contains("softpipe") || t.contains("swrast") || t.contains("software");
    }

    /** GL-over-something layers and mobile GPUs seen with PojavLauncher/Android. Heuristic string match. */
    public boolean mobileOrTranslationLayer() {
        String t = text();
        return t.contains("gl4es") || t.contains("zink") || t.contains("angle") || t.contains("virgl")
                || t.contains("mali") || t.contains("adreno") || t.contains("powervr") || t.contains("videocore");
    }

    /** Shared-memory GPUs. Heuristic string match; discrete GPUs from the same vendors are not distinguished. */
    public boolean likelyIntegrated() {
        String t = text();
        return t.contains("intel") || t.contains("uhd graphics") || t.contains("iris") || t.contains("radeon graphics")
                || t.contains("vega 8") || t.contains("vega 3");
    }
}
