package dev.opticore.ctm;

import java.util.LinkedHashMap;
import java.util.Map;

public final class CtmRuleCatalogSelfTest {
    static int passed, failed;

    private static void check(String name, boolean condition) {
        if (condition) passed++;
        else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    public static void main(String[] args) {
        String valid = "method=ctm\ntiles=0-46\nmatchBlocks=glass\n";
        Map<String, String> resources = new LinkedHashMap<>();
        resources.put("minecraft:optifine/ctm/z.properties", valid);
        resources.put("minecraft:optifine/ctm/a.properties", valid);
        resources.put("minecraft:optifine/other/not-ctm.properties", valid);

        CtmRuleCatalog.Snapshot snapshot = CtmRuleCatalog.parse(resources);
        check("only CTM rule paths are catalogued", snapshot.rules().size() == 2);
        check("resource order is deterministic", snapshot.rules().get(0).resourceId()
                .equals("minecraft:optifine/ctm/a.properties"));
        check("valid current-subset rule is counted", snapshot.validRuleCount() == 2);
        check("valid rules preserve parsed tile list",
                snapshot.rules().get(0).properties().tiles.size() == 47);

        Map<String, String> mixed = Map.of(
                "minecraft:optifine/ctm/valid.properties", valid,
                "minecraft:optifine/ctm/unsupported.properties",
                "method=ctm_compact\ntiles=0-4\nmatchBlocks=glass\n",
                "minecraft:optifine/ctm/broken.properties", "tiles=0-46\n");
        CtmRuleCatalog.Snapshot mixedSnapshot = CtmRuleCatalog.parse(mixed);
        check("unsupported method remains visible as an invalid rule", mixedSnapshot.invalidRuleCount() == 2);
        check("unsupported reason is preserved",
                mixedSnapshot.rules().stream().anyMatch(rule -> rule.issues().stream()
                        .anyMatch(issue -> issue.contains("ctm_compact"))));

        CtmRuleCatalog.Snapshot unreadable = CtmRuleCatalog.parse(
                java.util.Collections.singletonMap("minecraft:optifine/ctm/io.properties", null));
        check("unreadable resources are reported without throwing",
                unreadable.rules().get(0).issues().contains("resource could not be read"));

        String oversized = "x".repeat(CtmRuleCatalog.MAX_RULE_CHARS + 1);
        CtmRuleCatalog.Snapshot tooLarge = CtmRuleCatalog.parse(
                Map.of("minecraft:optifine/ctm/large.properties", oversized));
        check("oversized rule is rejected", tooLarge.invalidRuleCount() == 1
                && tooLarge.rules().get(0).issues().get(0).contains("exceeds"));

        Map<String, String> many = new LinkedHashMap<>();
        for (int i = 0; i < CtmRuleCatalog.MAX_RULES + 3; i++) {
            many.put("minecraft:optifine/ctm/rule" + i + ".properties", valid);
        }
        CtmRuleCatalog.Snapshot bounded = CtmRuleCatalog.parse(many);
        check("catalog never stores more than its rule bound",
                bounded.rules().size() == CtmRuleCatalog.MAX_RULES);
        check("excess rules are reported", bounded.omittedRules() == 3
                && !bounded.diagnostics().isEmpty());

        CtmRuleCatalog.Snapshot externallyOmitted = CtmRuleCatalog.parse(Map.of(), 7);
        check("adapter omissions are preserved", externallyOmitted.omittedRules() == 7);
        check("null resource map is reported", !CtmRuleCatalog.parse(null).diagnostics().isEmpty());

        System.out.println("CtmRuleCatalogSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
