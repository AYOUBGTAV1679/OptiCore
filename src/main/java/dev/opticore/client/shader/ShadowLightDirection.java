package dev.opticore.client.shader;

/**
 * Converts Minecraft's celestial sun angle into a world-space unit vector pointing from the
 * scene toward the sun.
 *
 * <p>Vanilla draws the sun by rotating the sky about Y by -90 degrees and then about X by the
 * time-of-day angle, with the sun at +Y. Applying those rotations to (0, 1, 0) gives
 * {@code (-sin a, cos a, 0)}: overhead at a = 0 (noon), setting toward -X (west) as a approaches
 * pi/2, and rising from +X (east) at a = 3*pi/2. This class deliberately has no Minecraft
 * dependency so the math stays covered by the standalone regression tests.</p>
 *
 * <p>When the sun is near or below the horizon there is no useful sun shadow: grazing light
 * stretches the shadow map without bound, and below the horizon the geometry would be lit from
 * underneath. Those directions report {@code usable == false}.</p>
 */
public record ShadowLightDirection(double x, double y, double z, boolean usable) {
    /** Minimum {@code y} (sine of the elevation angle, about 5.7 degrees) for a usable sun shadow. */
    public static final double MIN_ELEVATION_SINE = 0.1;

    /** Elevation sine at which the sun shadow reaches full strength. */
    public static final double FULL_STRENGTH_ELEVATION_SINE = 0.3;

    /**
     * Smooth 0..1 strength factor: 0 at and below {@link #MIN_ELEVATION_SINE}, 1 from
     * {@link #FULL_STRENGTH_ELEVATION_SINE}. Fading avoids shadows popping on and off at dusk and dawn.
     */
    public double fade() {
        if (!usable) return 0.0;
        double t = (y - MIN_ELEVATION_SINE) / (FULL_STRENGTH_ELEVATION_SINE - MIN_ELEVATION_SINE);
        t = Math.max(0.0, Math.min(1.0, t));
        return t * t * (3.0 - 2.0 * t);
    }

    public static ShadowLightDirection fromSunAngle(double sunAngleRadians) {
        if (!Double.isFinite(sunAngleRadians)) return new ShadowLightDirection(0.0, 1.0, 0.0, false);
        double x = -Math.sin(sunAngleRadians);
        double y = Math.cos(sunAngleRadians);
        return new ShadowLightDirection(x, y, 0.0, y >= MIN_ELEVATION_SINE);
    }
}
