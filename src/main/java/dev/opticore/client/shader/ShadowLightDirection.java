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

    public static ShadowLightDirection fromSunAngle(double sunAngleRadians) {
        if (!Double.isFinite(sunAngleRadians)) return new ShadowLightDirection(0.0, 1.0, 0.0, false);
        double x = -Math.sin(sunAngleRadians);
        double y = Math.cos(sunAngleRadians);
        return new ShadowLightDirection(x, y, 0.0, y >= MIN_ELEVATION_SINE);
    }
}
