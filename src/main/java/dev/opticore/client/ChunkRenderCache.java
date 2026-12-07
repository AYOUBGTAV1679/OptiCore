package dev.opticore.client;

import dev.opticore.cache.CacheEntry;
import dev.opticore.cache.ImmutableMeshSnapshot;
import dev.opticore.cache.ChunkBoundaryInvalidation;
import dev.opticore.cache.SmartChunkCache;
import dev.opticore.cache.RenderCacheKey;
import dev.opticore.OptiCoreConfig;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Client-side cache lifecycle bridge for renderer-owned disposable artifacts.
 *
 * This class deliberately does not cache live RenderChunk instances or GPU buffers.
 * The mesh compiler hook must supply immutable CPU-side artifacts before entries
 * are stored here.
 */
public final class ChunkRenderCache {
    private static final long MIB = 1024L * 1024L;
    private static final SmartChunkCache<CacheEntry> CACHE =
            new SmartChunkCache<>(32L * MIB);
    private static final class WorldSession {
        final long id;
        boolean closed;

        WorldSession(long id) {
            this.id = id;
        }
    }

    private static final Map<Level, WorldSession> WORLD_SESSIONS = new WeakHashMap<>();
    private static final AtomicLong NEXT_WORLD_SESSION = new AtomicLong(1L);

    private ChunkRenderCache() {}

    public static void applyConfiguredBudget() {
        long configuredBytes = OptiCoreConfig.RENDER_CACHE_BUDGET_MB.get() * MIB;
        if (CACHE.maxBytes() != configuredBytes) {
            CACHE.setMaxBytes(configuredBytes);
        }
    }

    public static RenderCacheKey key(Level level, int chunkX, int chunkZ, int sectionY) {
        if (level == null || !level.isClientSide()) return null;
        long session = worldSession(level);
        if (session < 0L) return null;
        return new RenderCacheKey(dimensionId(level.dimension()), session,
                chunkX, chunkZ, sectionY, 0L, 0L, 0L);
    }

    /**
     * Build a dependency-complete key for a future CPU mesh artifact producer.
     * Fingerprints must be derived from the exact neighbor block-state, light,
     * and render-setting inputs used to compile the section. This method does
     * not itself hook or alter Minecraft's mesh compilation path.
     */
    public static RenderCacheKey meshKey(Level level, int chunkX, int chunkZ, int sectionY,
            long neighborStateFingerprint, long lightFingerprint,
            long renderSettingsFingerprint) {
        if (level == null || !level.isClientSide()) return null;
        long session = worldSession(level);
        if (session < 0L) return null;
        return new RenderCacheKey(dimensionId(level.dimension()), session,
                chunkX, chunkZ, sectionY, neighborStateFingerprint,
                lightFingerprint, renderSettingsFingerprint);
    }

    /**
     * Drop the identity token and release cached meshes when this exact client
     * Level unloads. Other worlds sharing the same dimension remain untouched.
     */
    public static void forgetWorldSession(Level level) {
        if (level == null) return;
        long session = -1L;
        synchronized (WORLD_SESSIONS) {
            WorldSession state = WORLD_SESSIONS.get(level);
            if (state != null && !state.closed) {
                state.closed = true;
                session = state.id;
            }
        }
        if (session >= 0L) CACHE.invalidateWorldSession(session);
        ChunkMeshCapture.forgetRedundancyBaselines(); // output of a closed world must never be compared with a new one
    }

    private static long worldSession(Level level) {
        synchronized (WORLD_SESSIONS) {
            WorldSession state = WORLD_SESSIONS.computeIfAbsent(level,
                    ignored -> new WorldSession(NEXT_WORLD_SESSION.getAndIncrement()));
            // A compiler task may finish after unload. Never create a fresh
            // cache identity for a Level that has already been closed.
            return state.closed ? -1L : state.id;
        }
    }

    public static void onRenderSettingsChanged() {
        // SmartChunkCache advances the generation and eagerly releases stale entries.
        CACHE.onRenderSettingsChanged();
    }

    public static SmartChunkCache<CacheEntry> cache() {
        return CACHE;
    }

    /**
     * Store an immutable CPU mesh snapshot under a dependency-complete key.
     * The caller must compute fingerprints from the same inputs used to build
     * the snapshot. This is a storage bridge only; it does not intercept
     * Minecraft's vanilla chunk compilation or enable mesh reuse by itself.
     */
    public static boolean storeMesh(Level level, int chunkX, int chunkZ, int sectionY,
            long neighborStateFingerprint, long lightFingerprint,
            long renderSettingsFingerprint, ImmutableMeshSnapshot mesh) {
        if (mesh == null) return false;
        RenderCacheKey key = meshKey(level, chunkX, chunkZ, sectionY,
                neighborStateFingerprint, lightFingerprint, renderSettingsFingerprint);
        return key != null && CACHE.put(key, mesh);
    }

    /**
     * Look up a CPU mesh only when all dependency fingerprints match.
     * No live Minecraft or GPU object is returned from this cache.
     */
    public static ImmutableMeshSnapshot findMesh(Level level, int chunkX, int chunkZ, int sectionY,
            long neighborStateFingerprint, long lightFingerprint,
            long renderSettingsFingerprint) {
        RenderCacheKey key = meshKey(level, chunkX, chunkZ, sectionY,
                neighborStateFingerprint, lightFingerprint, renderSettingsFingerprint);
        if (key == null) return null;
        CacheEntry entry = CACHE.get(key);
        return entry instanceof ImmutableMeshSnapshot mesh ? mesh : null;
    }

    public static void invalidateChunk(Level level, int chunkX, int chunkZ) {
        if (level == null || !level.isClientSide()) return;
        long session = worldSession(level);
        if (session < 0L) return;
        CACHE.invalidateChunk(dimensionId(level.dimension()), session, chunkX, chunkZ);
    }

    /**
     * A block edit can change the visible face geometry of a neighboring chunk
     * when it occurs on a horizontal chunk border. Invalidate both sides.
     */
    public static void invalidateBlockAndNeighbors(Level level,
            net.minecraft.core.BlockPos pos) {
        if (level == null || pos == null || !level.isClientSide()) return;

        long session = worldSession(level);
        if (session < 0L) return;
        String dimension = dimensionId(level.dimension());
        for (ChunkBoundaryInvalidation.ChunkCoordinate coordinate
                : ChunkBoundaryInvalidation.affectedByBlockEdit(pos.getX(), pos.getZ())) {
            CACHE.invalidateChunk(dimension, session, coordinate.x(), coordinate.z());
        }
    }

    /**
     * Invalidate one dimension in one exact client-world session. Prefer this
     * overload for world unload/dimension transitions so another open world
     * with the same dimension key does not lose its cached entries.
     */
    public static void invalidateDimension(Level level) {
        if (level == null || !level.isClientSide()) return;
        long session = worldSession(level);
        if (session < 0L) return;
        CACHE.invalidateDimension(dimensionId(level.dimension()), session);
    }

    /**
     * Global dimension invalidation for callers that intentionally invalidate
     * the dimension across every world session (for example, global resources).
     */
    public static void invalidateDimension(ResourceKey<Level> dimension) {
        if (dimension != null) CACHE.invalidateDimension(dimensionId(dimension));
    }

    public static void onResourcesReloaded() {
        // SmartChunkCache advances the generation and eagerly releases stale entries.
        CACHE.onResourcesReloaded();
        ChunkMeshCapture.forgetRedundancyBaselines(); // new resources legitimately change meshes
    }

    public static void invalidateAll() {
        CACHE.clear();
        CACHE.onResourcesReloaded();
    }

    public static String dimensionId(ResourceKey<Level> dimension) {
        return dimension.location().toString();
    }
}
