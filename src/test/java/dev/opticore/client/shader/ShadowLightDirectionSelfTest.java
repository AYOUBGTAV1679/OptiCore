package dev.opticore.client.shader;

/** Regression checks for the sun-angle to light-direction conversion. */
public final class ShadowLightDirectionSelfTest {
    private ShadowLightDirectionSelfTest() {}

    public static void main(String[] args) {
        int checks = 0;
        ShadowLightDirection noon = ShadowLightDirection.fromSunAngle(0.0);
        check(near(noon.x(), 0) && near(noon.y(), 1) && near(noon.z(), 0) && noon.usable(), "noon: overhead and usable");
        checks++;

        // Vanilla sets the sun in the west (-X) and rises it in the east (+X).
        ShadowLightDirection sunset = ShadowLightDirection.fromSunAngle(Math.PI / 2);
        check(near(sunset.x(), -1) && near(sunset.y(), 0) && !sunset.usable(), "a=pi/2: on the western horizon, not usable");
        ShadowLightDirection sunrise = ShadowLightDirection.fromSunAngle(3 * Math.PI / 2);
        check(near(sunrise.x(), 1) && near(sunrise.y(), 0) && !sunrise.usable(), "a=3pi/2: on the eastern horizon, not usable");
        checks += 2;

        ShadowLightDirection midnight = ShadowLightDirection.fromSunAngle(Math.PI);
        check(near(midnight.y(), -1) && !midnight.usable(), "midnight: below the horizon, not usable");
        checks++;

        // Morning is east of overhead, afternoon is west: x must change sign across noon.
        ShadowLightDirection morning = ShadowLightDirection.fromSunAngle(-0.8);
        ShadowLightDirection afternoon = ShadowLightDirection.fromSunAngle(0.8);
        check(morning.x() > 0 && afternoon.x() < 0 && morning.usable() && afternoon.usable(), "morning east, afternoon west");
        checks++;

        for (double a = -7.0; a <= 7.0; a += 0.173) {
            ShadowLightDirection d = ShadowLightDirection.fromSunAngle(a);
            double length = Math.sqrt(d.x() * d.x() + d.y() * d.y() + d.z() * d.z());
            check(near(length, 1.0), "unit length at angle " + a);
            check(d.usable() == (d.y() >= ShadowLightDirection.MIN_ELEVATION_SINE), "usable flag matches elevation at " + a);
            checks += 2;
        }

        // The threshold itself: just below is unusable, just above is usable.
        double thresholdAngle = Math.acos(ShadowLightDirection.MIN_ELEVATION_SINE);
        check(!ShadowLightDirection.fromSunAngle(thresholdAngle + 1.0e-6).usable(), "just below the threshold is unusable");
        check(ShadowLightDirection.fromSunAngle(thresholdAngle - 1.0e-6).usable(), "just above the threshold is usable");
        checks += 2;

        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            ShadowLightDirection d = ShadowLightDirection.fromSunAngle(bad);
            check(!d.usable() && Double.isFinite(d.x()) && Double.isFinite(d.y()), "non-finite angle is rejected safely");
            checks++;
        }
        // Fade: zero at/below the usable threshold, one when well above it, monotonic in between.
        check(ShadowLightDirection.fromSunAngle(Math.PI).fade() == 0.0, "no fade strength below the horizon");
        check(ShadowLightDirection.fromSunAngle(0.0).fade() == 1.0, "full strength at noon");
        double previous = -1.0;
        for (double a = Math.PI / 2; a >= 0.0; a -= 0.01) {
            double fade = ShadowLightDirection.fromSunAngle(a).fade();
            check(fade >= previous - 1.0e-12 && fade >= 0.0 && fade <= 1.0, "fade is monotonic and bounded at " + a);
            previous = fade;
            checks++;
        }
        checks += 2;
        System.out.println("ShadowLightDirectionSelfTest: " + checks + " checks passed");
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 1.0e-9; }
    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
