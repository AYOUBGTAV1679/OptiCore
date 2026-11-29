package dev.opticore.ctm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Bounded, deterministic catalog of CTM rule files. This class is independent of Minecraft
 * resource APIs so rule precedence, validation, and limits can be regression-tested.
 *
 * A rule accepted here is only valid for OptiCore's current parser subset. It is not proof
 * that the rule can be rendered: model matching, tile resolution, and UV remapping are separate.
 */
public final class CtmRuleCatalog {
    public static final int MAX_RULES = 512;
    public static final int MAX_RULE_CHARS = 32 * 1024;

    private CtmRuleCatalog() {}

    public record Rule(String resourceId, CtmProperties properties, List<String> issues) {
        public Rule {
            issues = List.copyOf(issues);
        }

        public boolean validForCurrentParserSubset() {
            return properties != null && issues.isEmpty();
        }
    }

    public record Snapshot(List<Rule> rules, List<String> diagnostics, int omittedRules) {
        public Snapshot {
            rules = List.copyOf(rules);
            diagnostics = List.copyOf(diagnostics);
        }

        public int validRuleCount() {
            return (int) rules.stream().filter(Rule::validForCurrentParserSubset).count();
        }

        public int invalidRuleCount() {
            return rules.size() - validRuleCount();
        }
    }

    public static Snapshot parse(Map<String, String> resources) {
        return parse(resources, 0);
    }

    /**
     * Parses at most MAX_RULES resources in lexical resource-id order. additionalOmittedRules
     * lets the Minecraft adapter report resources it deliberately did not read after its bound.
     */
    public static Snapshot parse(Map<String, String> resources, int additionalOmittedRules) {
        List<Rule> rules = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>();
        if (resources == null) {
            diagnostics.add("resource map is null");
            return new Snapshot(rules, diagnostics, Math.max(0, additionalOmittedRules));
        }

        TreeMap<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> entry : resources.entrySet()) {
            if (entry.getKey() != null && isRulePath(entry.getKey())) {
                sorted.put(entry.getKey(), entry.getValue());
            }
        }

        int omitted = Math.max(0, additionalOmittedRules);
        int acceptedForScan = Math.min(sorted.size(), MAX_RULES);
        omitted += sorted.size() - acceptedForScan;
        int index = 0;
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (index++ >= acceptedForScan) break;
            String resourceId = entry.getKey();
            String source = entry.getValue();
            if (source == null) {
                rules.add(new Rule(resourceId, null, List.of("resource could not be read")));
            } else if (source.length() > MAX_RULE_CHARS) {
                rules.add(new Rule(resourceId, null,
                        List.of("rule exceeds " + MAX_RULE_CHARS + " characters")));
            } else {
                CtmProperties properties = CtmProperties.parse(source);
                rules.add(new Rule(resourceId, properties, properties.unsupportedReasons()));
            }
        }

        if (omitted > 0) {
            diagnostics.add("omitted " + omitted + " CTM rule resource(s) because the catalog limit is "
                    + MAX_RULES);
        }
        return new Snapshot(rules, diagnostics, omitted);
    }

    private static boolean isRulePath(String resourceId) {
        int separator = resourceId.indexOf(':');
        String path = separator >= 0 ? resourceId.substring(separator + 1) : resourceId;
        return path.startsWith("optifine/ctm/") && path.endsWith(".properties");
    }
}
