package dev.opticore.diagnostics;

import dev.opticore.diagnostics.SettingsAdvisor.WorldPassAdvice;
import java.util.List;
import java.util.Set;

public final class DiagnosticsSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    static HardwareProfile hw(long heap, int maj, int min, String vendor, String renderer, int units) {
        return new HardwareProfile(heap, maj, min, vendor, renderer, units);
    }
    static boolean has(List<DiagnosticsReport.Line> l, DiagnosticsReport.Severity s, String sub) {
        return l.stream().anyMatch(x -> x.severity() == s && x.text().contains(sub));
    }

    public static void main(String[] a) {
        var none = Set.<String>of();
        var rtx = hw(4096, 4, 6, "NVIDIA Corporation", "NVIDIA GeForce GTX 1060/PCIe/SSE2", 32);

        var r = SettingsAdvisor.recommend(rtx, none);
        check("4 GiB heap -> 128 MiB cache", r.cacheBudgetMb() == 128);
        check("discrete GPU -> world pass optional", r.worldPass() == WorldPassAdvice.OPTIONAL);
        check("no conflicts for clean mod list", r.conflicts().isEmpty());

        check("1 GiB heap -> 32 MiB cache", SettingsAdvisor.recommend(hw(1024, 4, 6, "x", "y", 16), none).cacheBudgetMb() == 32);
        check("tiny heap clamps to minimum 8", SettingsAdvisor.recommend(hw(64, 4, 6, "x", "y", 16), none).cacheBudgetMb() == 8);
        check("unknown heap -> minimum", SettingsAdvisor.recommend(hw(0, 4, 6, "x", "y", 16), none).cacheBudgetMb() == 8);
        check("huge heap stays at recommended ceiling", SettingsAdvisor.recommend(hw(65536, 4, 6, "x", "y", 16), none).cacheBudgetMb() == 128);
        check("low heap gets an explanatory reason", SettingsAdvisor.recommend(hw(1024, 4, 6, "x", "y", 16), none).reasons().stream().anyMatch(s -> s.contains("Low Java heap")));

        boolean inRange = true;
        for (long heap : new long[]{-5, 0, 1, 300, 1536, 4096, 1_000_000})
            { int b = SettingsAdvisor.recommend(hw(heap, 4, 6, "x", "y", 16), none).cacheBudgetMb(); inRange &= b >= 8 && b <= 512; }
        check("recommended budget always inside the config range", inRange);

        check("GL 3.1 -> unsupported", SettingsAdvisor.recommend(hw(4096, 3, 1, "x", "y", 16), none).worldPass() == WorldPassAdvice.UNSUPPORTED);
        check("GL 3.2 boundary accepted", SettingsAdvisor.recommend(hw(4096, 3, 2, "x", "y", 16), none).worldPass() == WorldPassAdvice.OPTIONAL);
        check("unknown GL -> unsupported", SettingsAdvisor.recommend(hw(4096, 0, 0, "", "", 0), none).worldPass() == WorldPassAdvice.UNSUPPORTED);
        check("llvmpipe -> not recommended", SettingsAdvisor.recommend(hw(4096, 4, 5, "Mesa", "llvmpipe (LLVM 15)", 32), none).worldPass() == WorldPassAdvice.NOT_RECOMMENDED);
        check("Mali (Android) -> not recommended", SettingsAdvisor.recommend(hw(2048, 3, 2, "ARM", "Mali-G78", 16), none).worldPass() == WorldPassAdvice.NOT_RECOMMENDED);
        check("gl4es translation -> not recommended", SettingsAdvisor.recommend(hw(2048, 3, 2, "gl4es", "Adreno (TM) 650", 16), none).worldPass() == WorldPassAdvice.NOT_RECOMMENDED);
        check("Intel integrated -> not recommended", SettingsAdvisor.recommend(hw(4096, 4, 6, "Intel", "Intel(R) UHD Graphics 620", 32), none).worldPass() == WorldPassAdvice.NOT_RECOMMENDED);
        check("few texture units is noted", SettingsAdvisor.recommend(hw(4096, 3, 3, "x", "y", 4), none).reasons().stream().anyMatch(s -> s.contains("texture units")));

        var c = SettingsAdvisor.recommend(rtx, Set.of("embeddium", "oculus", "jei"));
        check("embeddium and oculus are reported as conflicts", c.conflicts().size() == 2);
        check("unrelated mods are not conflicts", SettingsAdvisor.recommend(rtx, Set.of("jei", "geckolib")).conflicts().isEmpty());
        check("missing dependencies listed", SettingsAdvisor.missingRequired(Set.of("forge"), List.of("forge", "minecraft")).equals(List.of("minecraft")));

        var in = new DiagnosticsReport.Input("1.20.1", "47.2.0", hw(1024, 3, 1, "Intel", "Intel HD", 8),
                Set.of("embeddium"), List.of("forge", "geckolib"), List.of("shader link failed"), 400, true);
        var lines = DiagnosticsReport.build(in);
        check("report shows versions", has(lines, DiagnosticsReport.Severity.INFO, "Minecraft 1.20.1 / Forge 47.2.0"));
        check("report flags missing GL baseline as ERROR", has(lines, DiagnosticsReport.Severity.ERROR, "NOT available"));
        check("report flags missing dependency", has(lines, DiagnosticsReport.Severity.ERROR, "Missing dependency: geckolib"));
        check("report flags conflict", has(lines, DiagnosticsReport.Severity.WARN, "embeddium"));
        check("report shows rendering errors", has(lines, DiagnosticsReport.Severity.ERROR, "shader link failed"));
        check("oversized cache budget warned", has(lines, DiagnosticsReport.Severity.WARN, "more than twice"));
        check("world pass on but not advised warned", has(lines, DiagnosticsReport.Severity.WARN, "not advised"));
        check("report always carries the heuristics disclaimer", has(lines, DiagnosticsReport.Severity.INFO, "not benchmarks"));
        var ok = DiagnosticsReport.build(new DiagnosticsReport.Input("1.20.1", "47.2.0", rtx, none, List.of("forge"), List.of(), 128, false));
        check("healthy setup has no WARN/ERROR except missing 'forge' listed", ok.stream().filter(l -> l.severity() != DiagnosticsReport.Severity.INFO).count() == 1
                && has(ok, DiagnosticsReport.Severity.ERROR, "Missing dependency: forge"));
        check("null GL strings tolerated", new HardwareProfile(1, 4, 6, null, null, 1).glRenderer().isEmpty());

        System.out.println("DiagnosticsSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
