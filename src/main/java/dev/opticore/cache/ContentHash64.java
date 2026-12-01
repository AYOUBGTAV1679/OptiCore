package dev.opticore.cache;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Fast, deterministic 64-bit content hash for telemetry (NOT cryptographic, NOT collision-proof).
 * Reads buffers through duplicates, so callers' positions/limits and byte order are never changed.
 * A 64-bit hash is adequate to ask "did this output change?" statistically; it must not be the only
 * guard if a hash match is ever used to reuse data.
 */
public final class ContentHash64 {
    private static final long K = 0x517cc1b727220a95L;

    private ContentHash64() {}

    /** Hash of the remaining bytes of every buffer, in order, including their lengths. */
    public static long of(ByteBuffer... buffers) {
        long h = 0x9E3779B97F4A7C15L;
        for (ByteBuffer original : buffers) {
            ByteBuffer b = original.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            long length = b.remaining();
            while (b.remaining() >= 8) {
                h = (Long.rotateLeft(h, 5) ^ b.getLong()) * K;
            }
            long tail = 0;
            int shift = 0;
            while (b.hasRemaining()) {
                tail |= (b.get() & 0xFFL) << shift;
                shift += 8;
            }
            h = (Long.rotateLeft(h, 5) ^ tail) * K;
            h = (Long.rotateLeft(h, 5) ^ length) * K; // separates buffer boundaries
        }
        return mix(h);
    }

    /** MurmurHash3 finaliser: spreads every input bit over the whole result. */
    public static long mix(long value) {
        long x = value;
        x ^= x >>> 33;
        x *= 0xff51afd7ed558ccdL;
        x ^= x >>> 33;
        x *= 0xc4ceb9fe1a85ec53L;
        x ^= x >>> 33;
        return x;
    }

    /**
     * Order-independent accumulation of per-layer hashes (a section's layers are stored in a map with no
     * defined order). Start from 0 and add each (layerId, hash) pair.
     */
    public static long accumulate(long accumulator, long layerId, long layerHash) {
        return accumulator + mix(layerId * 0x9E3779B97F4A7C15L + layerHash);
    }
}
