package dev.opticore.diagnostics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Turns a hardware profile and the loaded-mod list into recommended OptiCore settings and conflict notes.
 *
 * Every rule is a conservative HEURISTIC chosen by the author. None has been benchmarked, and none is a
 * compatibility certification. Recommendations only ever suggest values inside the config's legal ranges.
 */
public final class SettingsAdvisor {
    /** Config bounds for renderCacheBudgetMb (kept in sync with OptiCoreConfig). */
    public static final int CACHE_MIN_MB = 8, CACHE_MAX_MB = 512, CACHE_RECOMMENDED_CEILING_MB = 128;

    public enum WorldPassAdvice { UNSUPPORTED, NOT_RECOMMENDED, OPTIONAL }

    public record Recommendation(int cacheBudgetMb, WorldPassAdvice worldPass,
                                 List<String> reasons, List<String> conflicts) {
        public Recommendation {
            reasons = List.copyOf(reasons);
            conflicts = List.copyOf(conflicts);
        }
    }

    /** Project policy: these must not be present (explicitly excluded dependencies, never tested together). */
    private static final List<String> EXCLUDED_IDS = List.of("embeddium", "oculus");

    private SettingsAdvisor() {}

    public static Recommendation recommend(HardwareProfile p, Set<String> loadedModIds) {
        List<String> reasons = new ArrayList<>();
        List<String> conflicts = new ArrayList<>();

        // Cache budget: ~1/32 of the max heap, clamped. Disposable data only, so keep it small on low RAM.
        long raw = p.maxHeapMb() <= 0 ? CACHE_MIN_MB : p.maxHeapMb() / 32;
        int budget = (int) Math.max(CACHE_MIN_MB, Math.min(CACHE_RECOMMENDED_CEILING_MB, raw));
        if (p.maxHeapMb() <= 0) reasons.add("Max heap unknown; using the minimum cache budget.");
        else if (p.maxHeapMb() < 1536) reasons.add("Low Java heap (" + p.maxHeapMb() + " MiB): cache kept small; consider giving Minecraft more memory.");
        else reasons.add("Cache budget set to about 1/32 of the " + p.maxHeapMb() + " MiB heap.");

        WorldPassAdvice advice;
        if (!p.glKnown()) {
            advice = WorldPassAdvice.UNSUPPORTED;
            reasons.add("OpenGL version unavailable; shader features cannot be assessed.");
        } else if (!p.glAtLeast32()) {
            advice = WorldPassAdvice.UNSUPPORTED;
            reasons.add("OpenGL " + p.glMajor() + "." + p.glMinor() + " is below the 3.2 needed for the shader baseline.");
        } else if (p.softwareRenderer()) {
            advice = WorldPassAdvice.NOT_RECOMMENDED;
            reasons.add("Software (CPU) OpenGL renderer detected; the fullscreen pass would be very slow.");
        } else if (p.mobileOrTranslationLayer()) {
            advice = WorldPassAdvice.NOT_RECOMMENDED;
            reasons.add("Mobile GPU or GL translation layer detected (e.g. PojavLauncher/Android); the fullscreen pass is untested there.");
        } else if (p.likelyIntegrated()) {
            advice = WorldPassAdvice.NOT_RECOMMENDED;
            reasons.add("Integrated GPU: the extra full-resolution capture pass costs memory bandwidth. Enable only if frame times stay acceptable.");
        } else {
            advice = WorldPassAdvice.OPTIONAL;
            reasons.add("GPU meets the baseline; the experimental world pass can be tried. It is off by default and unverified.");
        }
        if (p.glAtLeast32() && p.maxTextureUnits() > 0 && p.maxTextureUnits() < 8) {
            reasons.add("Only " + p.maxTextureUnits() + " texture units available; multi-input shader packs may not fit.");
        }

        for (String id : EXCLUDED_IDS) {
            if (loadedModIds.contains(id)) {
                conflicts.add("'" + id + "' is installed. OptiCore is developed without it and has never been tested alongside it.");
            }
        }
        return new Recommendation(budget, advice, reasons, conflicts);
    }

    /** Required mods that are absent. Empty means nothing known to be missing. */
    public static List<String> missingRequired(Set<String> loadedModIds, List<String> requiredIds) {
        List<String> missing = new ArrayList<>();
        for (String id : requiredIds) if (!loadedModIds.contains(id)) missing.add(id);
        return Collections.unmodifiableList(missing);
    }
}
