package dev.opticore.light;

/**
 * How dynamic light combines with the light Minecraft already computed. Dynamic light may only raise block light, never
 * lower it, and block light stays within 0..15. Pure, so the rule is covered by the standalone tests.
 */
public final class DynamicLightBlend {
    private DynamicLightBlend() {}

    /** Block-light level 0..15 after adding a dynamic source: the larger of the two, with the source clamped to 0..15. */
    public static int blockLightLevel(int vanilla, int dynamic) {
        int clampedVanilla = Math.max(0, Math.min(15, vanilla));
        int clampedDynamic = Math.max(0, Math.min(15, dynamic));
        return Math.max(clampedVanilla, clampedDynamic);
    }
}
