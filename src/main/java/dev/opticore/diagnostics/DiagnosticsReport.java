package dev.opticore.diagnostics;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Builds the lines shown by the diagnostics screen. Pure text; the screen only has to draw them. */
public final class DiagnosticsReport {
    public enum Severity { INFO, WARN, ERROR }
    public record Line(Severity severity, String text) {}

    public record Input(String minecraftVersion, String forgeVersion, HardwareProfile hardware,
                        Set<String> loadedModIds, List<String> requiredModIds,
                        List<String> renderingErrors, int cacheBudgetMb, boolean worldPassEnabled) {}

    private DiagnosticsReport() {}

    public static List<Line> build(Input in) {
        List<Line> out = new ArrayList<>();
        HardwareProfile h = in.hardware();
        out.add(new Line(Severity.INFO, "Minecraft " + in.minecraftVersion() + " / Forge " + in.forgeVersion()));
        out.add(new Line(Severity.INFO, "Java heap: " + h.maxHeapMb() + " MiB"));
        if (h.glKnown()) {
            out.add(new Line(Severity.INFO, "OpenGL " + h.glMajor() + "." + h.glMinor() + " | " + h.glVendor() + " | " + h.glRenderer()));
            out.add(h.glAtLeast32()
                    ? new Line(Severity.INFO, "Shader baseline (OpenGL 3.2+): available. This is a capability check, not pack compatibility.")
                    : new Line(Severity.ERROR, "Shader baseline (OpenGL 3.2+): NOT available."));
        } else {
            out.add(new Line(Severity.WARN, "OpenGL information unavailable."));
        }

        for (String id : SettingsAdvisor.missingRequired(in.loadedModIds(), in.requiredModIds())) {
            out.add(new Line(Severity.ERROR, "Missing dependency: " + id));
        }

        SettingsAdvisor.Recommendation rec = SettingsAdvisor.recommend(h, in.loadedModIds());
        for (String c : rec.conflicts()) out.add(new Line(Severity.WARN, "Conflict: " + c));
        for (String e : in.renderingErrors()) out.add(new Line(Severity.ERROR, "Rendering error: " + e));

        out.add(new Line(Severity.INFO, "Cache budget: " + in.cacheBudgetMb() + " MiB (recommended " + rec.cacheBudgetMb() + " MiB)"));
        if (in.cacheBudgetMb() > rec.cacheBudgetMb() * 2) {
            out.add(new Line(Severity.WARN, "Cache budget is more than twice the recommendation for this heap size."));
        }
        out.add(new Line(Severity.INFO, "Experimental world pass: " + (in.worldPassEnabled() ? "ON" : "off") + " (advice: " + rec.worldPass() + ")"));
        if (in.worldPassEnabled() && rec.worldPass() != SettingsAdvisor.WorldPassAdvice.OPTIONAL) {
            out.add(new Line(Severity.WARN, "World pass is enabled but not advised for this hardware."));
        }
        for (String r : rec.reasons()) out.add(new Line(Severity.INFO, "Advice: " + r));
        out.add(new Line(Severity.INFO, "Recommendations are heuristics, not benchmarks or compatibility certification."));
        return List.copyOf(out);
    }
}
