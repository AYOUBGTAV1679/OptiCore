import dev.opticore.ctm.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

public class PackCheck {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);                 // .../optifine/ctm
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : (Iterable<Path>) s.filter(f -> f.toString().endsWith(".properties"))::iterator) {
                String rel = root.relativize(p).toString().replace('\\', '/');
                String text = Files.readString(p);
                if (args.length > 1) for (String key : args[1].split(",")) text = text.replaceAll("(?m)^" + key + "=.*$", "");
                files.put("minecraft:optifine/ctm/" + rel, text);
            }
        }
        CtmRuleCatalog.Snapshot snap = CtmRuleCatalog.parse(files);
        CtmBlockIndex index = CtmBlockIndex.build(snap);
        Map<String, Integer> methods = new TreeMap<>(), reasons = new TreeMap<>();
        int usable = 0, total = 0, missingTiles = 0, checkedTiles = 0;
        for (CtmRuleCatalog.Rule r : snap.rules()) {
            total++;
            String m = r.properties() == null ? "?" : r.properties().method;
            methods.merge(m, 1, Integer::sum);
            CtmRuleCompiler.Result c = CtmRuleCompiler.compile(r);
            if (c.ok()) {
                usable++;
                String rel = r.resourceId().substring("minecraft:optifine/ctm/".length());
                Path dir = root.resolve(rel).getParent();
                for (String id : c.rule().tileIds()) {
                    String name = id.substring(id.lastIndexOf('/') + 1);
                    checkedTiles++;
                    if (!Files.exists(dir.resolve(name + ".png"))) { missingTiles++; System.out.println("MISSING TILE " + dir.resolve(name + ".png")); }
                }
            } else {
                for (String reason : c.reasons()) reasons.merge(reason.replaceAll("'[^']*'", "'…'").replaceAll("\\d+", "N"), 1, Integer::sum);
            }
        }
        System.out.println("rules found: " + total + ", usable: " + usable + ", rejected: " + (total - usable));
        System.out.println("methods used by the pack: " + methods);
        System.out.println("tile files checked on disk: " + checkedTiles + ", missing: " + missingTiles);
        System.out.println("blocks claimed by usable rules: " + index.blockCount());
        System.out.println("reasons for rejected rules:"); reasons.forEach((k, v) -> System.out.println("   " + v + " x  " + k));
    }
}
