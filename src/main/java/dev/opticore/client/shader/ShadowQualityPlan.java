package dev.opticore.client.shader;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a requested shadow quality into parameters that are safe for the hardware, and says what was changed.
 * Pure logic. The depth-memory figure is a conservative estimate (4 bytes per texel) because drivers choose the real layout.
 */
public final class ShadowQualityPlan {
    public static final int MIN_RESOLUTION = 256;
    public static final int MAX_RESOLUTION = 8192;
    public static final double MIN_DISTANCE = 16.0;
    public static final double MAX_DISTANCE = 512.0;
    /** Texel footprints above this many world units per texel give visibly blocky shadows. */
    public static final double BLOCKY_TEXEL_LIMIT = 0.5;

    public record Plan(int resolution, double halfExtent, double near, double far, double worldUnitsPerTexel,
                       long estimatedDepthBytes, boolean degraded, boolean enabled, List<String> notes) {
        public Plan { notes = List.copyOf(notes); }
    }

    private ShadowQualityPlan() {}

    /**
     * @param requestedResolution wanted texels per side (rounded down to a power of two)
     * @param requestedDistance wanted half-width of coverage in blocks
     * @param maxTextureSize GL_MAX_TEXTURE_SIZE of the device (use 0 if unknown)
     * @param memoryBudgetBytes most memory the shadow depth buffer may use
     * @param sceneHeightRange vertical extent of the world, so the depth range can contain all casters
     */
    public static Plan plan(int requestedResolution, double requestedDistance, int maxTextureSize,
                            long memoryBudgetBytes, double sceneHeightRange) {
        List<String> notes = new ArrayList<>();
        boolean degraded = false;

        int resolution = Math.max(MIN_RESOLUTION, Math.min(MAX_RESOLUTION, floorPowerOfTwo(Math.max(1, requestedResolution))));
        if (resolution != requestedResolution) notes.add("Resolution adjusted from " + requestedResolution + " to " + resolution + ".");
        boolean textureSizeSupported = maxTextureSize <= 0 || maxTextureSize >= MIN_RESOLUTION;
        if (!textureSizeSupported) {
            notes.add("Maximum texture size (" + maxTextureSize + ") is below the minimum shadow resolution; shadows are disabled.");
        } else if (maxTextureSize > 0 && resolution > maxTextureSize) {
            int limited = floorPowerOfTwo(maxTextureSize);
            notes.add("Resolution limited to " + limited + " by the maximum texture size (" + maxTextureSize + ").");
            resolution = limited;
            degraded = true;
        }
        while (resolution > MIN_RESOLUTION && depthBytes(resolution) > memoryBudgetBytes) {
            resolution /= 2;
            degraded = true;
        }
        if (degraded && depthBytes(resolution) <= memoryBudgetBytes) {
            notes.add("Resolution reduced to " + resolution + " to fit the memory budget.");
        }
        boolean memorySupported = memoryBudgetBytes >= depthBytes(resolution);
        if (!memorySupported) {
            notes.add("Even the minimum resolution exceeds the memory budget; shadows are disabled.");
        }
        boolean enabled = textureSizeSupported && memorySupported;
        if (!enabled) {
            return new Plan(0, 0.0, 0.0, 0.0, 0.0, 0L, true, false, notes);
        }

        double distance = Double.isFinite(requestedDistance) ? requestedDistance : MIN_DISTANCE;
        double halfExtent = Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, distance));
        if (halfExtent != requestedDistance) notes.add("Distance adjusted from " + requestedDistance + " to " + halfExtent + " blocks.");

        double height = Double.isFinite(sceneHeightRange) && sceneHeightRange > 0 ? sceneHeightRange : 384.0;
        double near = 1.0;
        double far = near + 2.0 * halfExtent + height;
        double texel = 2.0 * halfExtent / resolution;
        if (texel > BLOCKY_TEXEL_LIMIT) notes.add("Each shadow texel covers " + String.format(java.util.Locale.ROOT, "%.2f", texel)
                + " blocks; shadows will look blocky. Reduce the distance or raise the resolution.");
        return new Plan(resolution, halfExtent, near, far, texel, depthBytes(resolution), degraded, true, notes);
    }

    public static long depthBytes(int resolution) {
        return (long) resolution * resolution * 4L;
    }

    static int floorPowerOfTwo(int value) {
        return Integer.highestOneBit(value);
    }
}
