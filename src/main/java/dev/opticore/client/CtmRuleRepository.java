package dev.opticore.client;

import dev.opticore.ctm.CtmRuleCatalog;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads CTM rule resources from the active client resource stack on each reload.
 * The snapshot is metadata only; no block model or baked-quad rendering is changed here.
 */
public final class CtmRuleRepository {
    private static volatile CtmRuleCatalog.Snapshot snapshot =
            new CtmRuleCatalog.Snapshot(List.of(), List.of(), 0);

    private CtmRuleRepository() {}

    public static CtmRuleCatalog.Snapshot snapshot() {
        return snapshot;
    }

    /** Reads and installs rules for a new resource stack; also replaces the CTM runtime state. */
    public static void reload(ResourceManager resourceManager) {
        CtmRuleCatalog.Snapshot fresh = read(resourceManager);
        snapshot = fresh;
        dev.opticore.client.ctm.CtmRuntime.install(fresh);
    }

    /** Reads and parses rules without installing them anywhere. */
    public static CtmRuleCatalog.Snapshot read(ResourceManager resourceManager) {
        Map<ResourceLocation, Resource> discovered = resourceManager.listResources(
                "optifine/ctm", id -> id.getPath().endsWith(".properties"));
        List<Map.Entry<ResourceLocation, Resource>> ordered = new ArrayList<>(discovered.entrySet());
        ordered.sort(Comparator.comparing(entry -> entry.getKey().toString()));

        int readCount = Math.min(ordered.size(), CtmRuleCatalog.MAX_RULES);
        int omitted = ordered.size() - readCount;
        Map<String, String> contents = new LinkedHashMap<>();
        for (int index = 0; index < readCount; index++) {
            Map.Entry<ResourceLocation, Resource> entry = ordered.get(index);
            contents.put(entry.getKey().toString(), readBounded(entry.getValue()));
        }
        return CtmRuleCatalog.parse(contents, omitted);
    }

    private static String readBounded(Resource resource) {
        try (Reader reader = new InputStreamReader(resource.open(), StandardCharsets.UTF_8)) {
            StringBuilder content = new StringBuilder();
            char[] buffer = new char[2048];
            int total = 0;
            int read;
            while ((read = reader.read(buffer, 0,
                    Math.min(buffer.length, CtmRuleCatalog.MAX_RULE_CHARS + 1 - total))) != -1) {
                content.append(buffer, 0, read);
                total += read;
                if (total > CtmRuleCatalog.MAX_RULE_CHARS) break;
            }
            return content.toString();
        } catch (IOException exception) {
            return null;
        }
    }
}
