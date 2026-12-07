package dev.opticore.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.opticore.cache.ContentHash64;
import dev.opticore.cache.ImmutableMeshSnapshot;
import dev.opticore.cache.RebuildRedundancyTracker;
import net.minecraft.world.level.Level;
import net.minecraft.client.renderer.RenderType;

import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.LongAdder;

/**
 * Narrow integration point between a live vanilla compilation result and the
 * immutable CPU mesh cache. Reusable storage remains disabled until exact
 * section identity and dependency fingerprints are available from the compiler.
 */
public final class ChunkMeshCapture {
    private static final LongAdder CAPTURED = new LongAdder();
    private static final LongAdder SKIPPED = new LongAdder();
    private static final LongAdder OBSERVED_BUFFERS = new LongAdder();
    private static final LongAdder COPIED_BYTES = new LongAdder();
    private static final long MAX_OBSERVATION_BYTES_PER_COMPILE = 4L * 1024L * 1024L;
    private static final long MAX_HASH_BYTES_PER_COMPILE = 16L * 1024L * 1024L;
    private static final LongAdder HASH_NANOS = new LongAdder();
    private static final LongAdder HASH_SKIPPED = new LongAdder();
    private static final LongAdder EMPTY_SECTIONS = new LongAdder();
    /** Telemetry only: remembers a content hash per section so repeat rebuilds can be classified. */
    private static final RebuildRedundancyTracker REDUNDANCY = new RebuildRedundancyTracker(8192);
    private static volatile boolean observationEnabled;

    /** Updated on the client thread; chunk compiler workers read the volatile snapshot. */
    public static void setObservationEnabled(boolean enabled) {
        observationEnabled = enabled;
    }

    private ChunkMeshCapture() {}

    public static boolean captureAndStore(
            Level level,
            int chunkX,
            int chunkZ,
            int sectionY,
            long neighborStateFingerprint,
            long lightFingerprint,
            long renderSettingsFingerprint,
            BufferBuilder.RenderedBuffer rendered) {
        Objects.requireNonNull(rendered, "rendered");

        final ImmutableMeshSnapshot snapshot;
        try {
            snapshot = RenderedBufferSnapshotCopier.copy(
                    rendered, chunkX, sectionY, chunkZ);
        } catch (RuntimeException invalidBuffer) {
            SKIPPED.increment();
            return false;
        }

        if (snapshot == null) {
            SKIPPED.increment();
            return false;
        }

        boolean stored = ChunkRenderCache.storeMesh(
                level, chunkX, chunkZ, sectionY,
                neighborStateFingerprint, lightFingerprint,
                renderSettingsFingerprint, snapshot);
        if (stored) CAPTURED.increment();
        else SKIPPED.increment();
        return stored;
    }

    /**
     * Copies each completed layer synchronously while vanilla's RenderedBuffer
     * is alive, then discards the copy. The caller must provide the exact target
     * section origin; observations are diagnostic and are not cache entries.
     */
    public static void observeCompilation(
            Level level,
            int chunkX,
            int chunkZ,
            int sectionY,
            Map<RenderType, BufferBuilder.RenderedBuffer> layers) {
        // Copying vanilla's transient CPU buffers is diagnostic work, not a
        // production optimization. Keep it completely off unless diagnostics
        // are explicitly enabled by the user.
        if (!observationEnabled || level == null || !level.isClientSide() || layers == null) return;

        observeRedundancy(level, chunkX, chunkZ, sectionY, layers);

        long compileBytes = 0L;
        for (BufferBuilder.RenderedBuffer rendered : layers.values()) {
            if (rendered == null || rendered.isEmpty()) continue;
            try {
                ByteBuffer vertexView = rendered.vertexBuffer().asReadOnlyBuffer();
                ByteBuffer indexView = rendered.indexBuffer().asReadOnlyBuffer();
                long payloadBytes = (long) vertexView.remaining() + indexView.remaining();
                if (payloadBytes <= 0L
                        || payloadBytes > MAX_OBSERVATION_BYTES_PER_COMPILE - compileBytes) {
                    SKIPPED.increment();
                    continue;
                }

                ImmutableMeshSnapshot snapshot =
                        RenderedBufferSnapshotCopier.copy(rendered, chunkX, sectionY, chunkZ);
                if (snapshot == null) {
                    SKIPPED.increment();
                    continue;
                }
                compileBytes += snapshot.sizeBytes();
                OBSERVED_BUFFERS.increment();
                COPIED_BYTES.add(snapshot.sizeBytes());
            } catch (RuntimeException invalidBuffer) {
                SKIPPED.increment();
            }
        }
    }

    /**
     * Hashes the finished layers (read-only views, no copy) and records whether this section's output is identical to
     * its previous rebuild. Observation only: nothing is stored for reuse and vanilla keeps all of its data.
     */
    private static void observeRedundancy(Level level, int chunkX, int chunkZ, int sectionY,
                                          Map<RenderType, BufferBuilder.RenderedBuffer> layers) {
        long started = System.nanoTime();
        long accumulator = 0L;
        long hashedBytes = 0L;
        int nonEmptyLayers = 0;
        boolean hashable = true;
        for (Map.Entry<RenderType, BufferBuilder.RenderedBuffer> entry : layers.entrySet()) {
            BufferBuilder.RenderedBuffer rendered = entry.getValue();
            if (rendered == null || rendered.isEmpty()) continue;
            try {
                ByteBuffer vertices = rendered.vertexBuffer();
                ByteBuffer indices = rendered.indexBuffer();
                hashedBytes += (long) vertices.remaining() + indices.remaining();
                if (hashedBytes > MAX_HASH_BYTES_PER_COMPILE) { hashable = false; break; }
                accumulator = ContentHash64.accumulate(accumulator, System.identityHashCode(entry.getKey()),
                        ContentHash64.of(vertices, indices));
                nonEmptyLayers++;
            } catch (RuntimeException invalidBuffer) {
                hashable = false;
                break;
            }
        }
        HASH_NANOS.add(System.nanoTime() - started);
        if (!hashable) {
            HASH_SKIPPED.increment();
        } else if (nonEmptyLayers == 0) {
            EMPTY_SECTIONS.increment(); // empty sections are trivially identical; counting them would inflate the ratio
        } else {
            dev.opticore.cache.RenderCacheKey sectionIdentity =
                    ChunkRenderCache.key(level, chunkX, chunkZ, sectionY);
            if (sectionIdentity != null) {
                REDUNDANCY.observe(new RebuildRedundancyTracker.SectionKey(
                        sectionIdentity.dimension(), sectionIdentity.worldSession(),
                        chunkX, sectionY, chunkZ), accumulator);
            }
        }
    }

    /** Forget remembered baselines (world left, resources reloaded) but keep the counters. */
    public static void forgetRedundancyBaselines() { REDUNDANCY.forgetHashes(); }
    public static RebuildRedundancyTracker.Stats redundancyStats() { return REDUNDANCY.stats(); }
    public static long hashMillis() { return HASH_NANOS.sum() / 1_000_000L; }
    public static long hashSkippedCount() { return HASH_SKIPPED.sum(); }
    public static long emptySectionCount() { return EMPTY_SECTIONS.sum(); }

    public static long observedBufferCount() { return OBSERVED_BUFFERS.sum(); }
    public static long copiedBytes() { return COPIED_BYTES.sum(); }
    public static long capturedCount() { return CAPTURED.sum(); }
    public static long skippedCount() { return SKIPPED.sum(); }

    public static void resetCounters() {
        CAPTURED.reset();
        SKIPPED.reset();
        OBSERVED_BUFFERS.reset();
        COPIED_BYTES.reset();
        HASH_NANOS.reset();
        HASH_SKIPPED.reset();
        EMPTY_SECTIONS.reset();
        REDUNDANCY.resetAll();
    }
}
