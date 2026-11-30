package dev.opticore.client.ctm;

import com.mojang.logging.LogUtils;
import dev.opticore.OptiCoreConfig;
import dev.opticore.ctm.CtmBlockIndex;
import dev.opticore.ctm.CtmRuleCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Holds the active CTM rules and the sprites resolved for them. Everything is replaced as one immutable-ish state
 * on each resource reload, so no sprite or rule from an older resource stack survives a reload. Chunk-compile
 * threads only read the volatile state.
 */
public final class CtmRuntime {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_LOGGED_DIAGNOSTICS = 20;

    private record State(CtmBlockIndex index, ConcurrentHashMap<String, Optional<TextureAtlasSprite>> sprites) {}

    private static volatile State state = new State(CtmBlockIndex.empty(), new ConcurrentHashMap<>());
    private static final AtomicBoolean FAILURE_LOGGED = new AtomicBoolean();

    private CtmRuntime() {}

    /** Whether connected textures are switched on. Unreadable config counts as off. */
    public static boolean enabled() {
        try {
            return OptiCoreConfig.ENABLE_CONNECTED_TEXTURES.get();
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /** Replaces all rule and sprite state from a fresh catalog snapshot (called on every resource reload). */
    public static void install(CtmRuleCatalog.Snapshot snapshot) {
        CtmBlockIndex index = enabled() ? CtmBlockIndex.build(snapshot) : CtmBlockIndex.empty();
        state = new State(index, new ConcurrentHashMap<>());
        FAILURE_LOGGED.set(false);
        if (!snapshot.rules().isEmpty() && enabled()) {
            LOGGER.info("OptiCore CTM: {} rule file(s) read, {} usable, {} block(s) covered",
                    snapshot.rules().size(), index.compiledRuleCount(), index.blockCount());
            int shown = 0;
            for (String line : index.diagnostics()) {
                if (shown++ >= MAX_LOGGED_DIAGNOSTICS) {
                    LOGGER.info("OptiCore CTM: {} more diagnostic(s) omitted", index.diagnostics().size() - MAX_LOGGED_DIAGNOSTICS);
                    break;
                }
                LOGGER.info("OptiCore CTM: {}", line);
            }
        }
    }

    public static CtmBlockIndex index() {
        return state.index();
    }

    /** Atlas sprite for a tile resource location, or null if it is not in the block atlas (face stays vanilla). */
    public static TextureAtlasSprite tileSprite(String tileId) {
        return state.sprites().computeIfAbsent(tileId, CtmRuntime::lookup).orElse(null);
    }

    private static Optional<TextureAtlasSprite> lookup(String tileId) {
        try {
            TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
            TextureAtlasSprite sprite = atlas.getSprite(new ResourceLocation(tileId));
            if (sprite == null || sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
                return Optional.empty();
            }
            return Optional.of(sprite);
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /** Logs the first failure after each reload; later failures are swallowed so rendering is never spammed. */
    public static void reportFailure(String where, Throwable failure) {
        if (FAILURE_LOGGED.compareAndSet(false, true)) {
            LOGGER.error("OptiCore CTM failed in {}; affected blocks keep vanilla rendering until the next reload", where, failure);
        }
    }
}
