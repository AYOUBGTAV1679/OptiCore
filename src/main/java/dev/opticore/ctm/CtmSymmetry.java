package dev.opticore.ctm;

/** How the faces of one block share a random or repeating texture choice (OptiFine's {@code symmetry}). */
public enum CtmSymmetry {
    NONE, OPPOSITE, ALL;

    public static CtmSymmetry fromKey(String key) {
        return switch (key) {
            case "none" -> NONE;
            case "opposite" -> OPPOSITE;
            case "all" -> ALL;
            default -> null;
        };
    }

    /**
     * The face whose choice this face copies: OPPOSITE maps each positive-direction face (up, south, east) onto
     * its opposite so that opposing faces agree, ALL maps every face onto one.
     */
    public CtmFace apply(CtmFace face) {
        return switch (this) {
            case NONE -> face;
            case ALL -> CtmFace.DOWN;
            case OPPOSITE -> switch (face) {
                case UP -> CtmFace.DOWN;
                case SOUTH -> CtmFace.NORTH;
                case EAST -> CtmFace.WEST;
                default -> face;
            };
        };
    }
}
