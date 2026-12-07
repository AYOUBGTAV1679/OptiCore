package dev.opticore.ctm;

import dev.opticore.ctm.CtmRuleCompiler.Connect;

import java.util.List;
import java.util.Map;

public final class CtmRuleCompilerSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    static CtmRuleCatalog.Rule rule(String id, String text) {
        var snap = CtmRuleCatalog.parse(Map.of(id, text));
        return snap.rules().get(0);
    }
    static final String GLASS = "optifine/ctm/glass/glass.properties";
    static String reasons(CtmRuleCompiler.Result r) { return String.join(" | ", r.reasons()); }

    public static void main(String[] a) {
        var ok = CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "method=ctm\ntiles=0-46\nmatchBlocks=glass\n"));
        check("valid rule compiles", ok.ok() && ok.reasons().isEmpty());
        check("bare block name is namespaced", ok.rule().blocks().contains("minecraft:glass"));
        check("47 tile ids resolved next to the rule file", ok.rule().tileIds().size() == 47
                && ok.rule().tileIds().get(0).equals("minecraft:optifine/ctm/glass/0")
                && ok.rule().tileIds().get(46).equals("minecraft:optifine/ctm/glass/46"));
        check("default connect is block", ok.rule().connect() == Connect.BLOCK);
        check("default faces are all six", ok.rule().faces().size() == 6);

        var st = CtmRuleCompiler.compile(rule("pack:" + GLASS, "tiles=0-46\nmatchBlocks=glass\nconnect=state\nfaces=sides\n"));
        check("connect=state accepted", st.ok() && st.rule().connect() == Connect.STATE);
        check("faces=sides gives four faces, no top/bottom", st.ok() && st.rule().faces().size() == 4
                && !st.rule().faces().contains(CtmFace.UP) && !st.rule().faces().contains(CtmFace.DOWN));
        check("namespace of the rule is kept for tiles", st.rule().tileIds().get(5).equals("pack:optifine/ctm/glass/5"));

        var named = CtmRuleCompiler.compile(rule("minecraft:optifine/ctm/a/b.properties",
                "tiles=./x.png y.png sub/z 3-47\nmatchBlocks=stone\n"));
        check("named tiles: wrong count reported", !named.ok() && reasons(named).contains("47"));

        check("method=ctm_compact rejected", reasons(CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "method=ctm_compact\ntiles=0-4\nmatchBlocks=glass"))).contains("ctm_compact"));
        var both = CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "method=horizontal\ntiles=0-3\nmatchTiles=bookshelf\nmatchBlocks=bookshelf\nconnect=block\n"));
        check("matchTiles together with matchBlocks is registered for both", both.ok()
                && both.rule().blocks().equals(java.util.Set.of("minecraft:bookshelf"))
                && both.rule().spriteIds().equals(java.util.Set.of("minecraft:block/bookshelf"))
                && both.rule().connect() == Connect.BLOCK);
        var tileRule = CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=0-46\nmatchTiles=stone minecraft:cobblestone mymod:ore\n"));
        check("a matchTiles-only rule compiles", tileRule.ok());
        check("tile names become block-atlas sprite names", tileRule.ok() && tileRule.rule().spriteIds().equals(
                java.util.Set.of("minecraft:block/stone", "minecraft:block/cobblestone", "mymod:block/ore")));
        check("matchTiles-only defaults to connect=tile", tileRule.ok() && tileRule.rule().connect() == Connect.TILE && tileRule.rule().blocks().isEmpty());
        check("a path with a folder is used as given", CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=0-46\nmatchTiles=block/stone.png\n")).rule().spriteIds()
                .equals(java.util.Set.of("minecraft:block/stone")));
        check("another rule's output tile is reported", reasons(CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=0-46\nmatchTiles=optifine/ctm/a/1.png"))).contains("another rule's output tile"));
        check("a bad tile name is reported", reasons(CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=0-46\nmatchTiles=Bad/../Name"))).contains("unsupported matchTiles entry"));
        var tileConnect = CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=0-46\nmatchBlocks=glass\nconnect=tile"));
        check("connect=tile accepted", tileConnect.ok() && tileConnect.rule().connect() == Connect.TILE);
        check("unknown keys make the rule unsupported", reasons(CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=0-46\nmatchBlocks=glass\nbiomes=plains"))).contains("biomes"));
        check("property-qualified block rejected", !CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=0-46\nmatchBlocks=log:axis=y")).ok());
        check("wildcard block rejected", !CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=0-46\nmatchBlocks=minecraft:*")).ok());
        check("path escape in tile rejected", !CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=../../secret 1-46\nmatchBlocks=glass")).ok());
        check("namespaced tile reference rejected", !CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=other:tile 1-46\nmatchBlocks=glass")).ok());
        check("uppercase tile name rejected", !CtmRuleCompiler.compile(rule("minecraft:" + GLASS, "tiles=Tile 1-46\nmatchBlocks=glass")).ok());
        check("null rule handled", !CtmRuleCompiler.compile(null).ok());
        check("unreadable rule handled", !CtmRuleCompiler.compile(CtmRuleCatalog.parse(java.util.Collections.singletonMap("minecraft:" + GLASS, null)).rules().get(0)).ok());

        // block index
        var snap = CtmRuleCatalog.parse(Map.of(
                "minecraft:optifine/ctm/a/a.properties", "tiles=0-46\nmatchBlocks=glass stone\n",
                "minecraft:optifine/ctm/b/b.properties", "tiles=0-46\nmatchBlocks=glass dirt\n",
                "minecraft:optifine/ctm/c/c.properties", "method=ctm_compact\ntiles=0-4\nmatchBlocks=sand\n"));
        var idx = CtmBlockIndex.build(snap);
        check("first rule (lexical) wins for a shared block", idx.ruleFor("minecraft:glass").resourceId().contains("/a/"));
        check("second rule still claims its other block", idx.ruleFor("minecraft:dirt").resourceId().contains("/b/"));
        check("unsupported rule contributes nothing", idx.ruleFor("minecraft:sand") == null);
        check("shadowing and rejection are reported", idx.diagnostics().stream().anyMatch(d -> d.contains("already handled"))
                && idx.diagnostics().stream().anyMatch(d -> d.contains("ctm_compact")));
        check("tile ids of used rules are collected once", idx.tileIds().size() == 94 && idx.compiledRuleCount() == 2 && idx.blockCount() == 3);
        check("empty index is empty", CtmBlockIndex.empty().isEmpty() && CtmBlockIndex.empty().ruleFor("minecraft:glass") == null);

        // tile sprite cap
        java.util.TreeMap<String, String> many = new java.util.TreeMap<>();
        for (int i = 0; i < 60; i++) many.put(String.format("minecraft:optifine/ctm/r%02d/r.properties", i), "tiles=0-46\nmatchBlocks=mod" + i + ":b\n");
        var capped = CtmBlockIndex.build(CtmRuleCatalog.parse(many));
        check("tile sprite count is bounded", capped.tileIds().size() <= CtmBlockIndex.MAX_TILE_SPRITES && capped.tileIds().size() == 43 * 47
                && capped.diagnostics().stream().anyMatch(d -> d.contains("limit")));

        System.out.println("CtmRuleCompilerSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
