package dev.opticore.ctm;

import java.util.Set;

/**
 * Connected-texture methods OptiCore implements. Everything else in OptiFine's documentation is reported as
 * unsupported by name instead of being approximated.
 */
public enum CtmMethod {
    CTM("ctm"), FIXED("fixed"), HORIZONTAL("horizontal"), VERTICAL("vertical"), TOP("top"),
    RANDOM("random"), REPEAT("repeat");

    /** Methods that OptiFine documents but this project does not provide. */
    private static final Set<String> KNOWN_UNSUPPORTED = Set.of(
            "ctm_compact", "horizontal+vertical", "vertical+horizontal",
            "overlay", "overlay_ctm", "overlay_random", "overlay_repeat", "overlay_fixed");

    public final String key;

    CtmMethod(String key) { this.key = key; }

    /** The implemented method with this properties-file name, or null. */
    public static CtmMethod fromKey(String key) {
        for (CtmMethod method : values()) if (method.key.equals(key)) return method;
        return null;
    }

    public static boolean isKnownUnsupported(String key) { return KNOWN_UNSUPPORTED.contains(key); }
}
