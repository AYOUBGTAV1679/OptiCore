package dev.opticore.light;

/** The blend rule: dynamic light only raises block light, within 0..15. */
public final class DynamicLightBlendSelfTest {
    public static void main(String[] args) {
        int checks = 0;
        for (int vanilla = -3; vanilla <= 20; vanilla++) {
            for (int dynamic = -3; dynamic <= 20; dynamic++) {
                int result = DynamicLightBlend.blockLightLevel(vanilla, dynamic);
                int expected = Math.max(Math.max(0, Math.min(15, vanilla)), Math.max(0, Math.min(15, dynamic)));
                check(result == expected, "vanilla " + vanilla + " + dynamic " + dynamic + " = " + result + ", expected " + expected);
                check(result >= 0 && result <= 15, "stays within 0..15");
                if (vanilla >= 0 && vanilla <= 15) check(result >= vanilla, "never lowers valid vanilla light");
                checks += 2;
            }
        }
        check(DynamicLightBlend.blockLightLevel(15, 0) == 15, "a full-bright entity stays full-bright");
        check(DynamicLightBlend.blockLightLevel(0, 14) == 14, "a dark entity next to a torch gets the torch's light");
        check(DynamicLightBlend.blockLightLevel(6, 6) == 6, "equal values stay");
        checks += 3;
        System.out.println("DynamicLightBlendSelfTest: " + checks + " checks passed");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
