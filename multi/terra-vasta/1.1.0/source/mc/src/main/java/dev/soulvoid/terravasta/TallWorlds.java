package dev.soulvoid.terravasta;

/** Limits of the repacked block positions (see mixin.BlockPosMixin). */
public final class TallWorlds {
    /** Bits for X and for Z in a packed block position; Y gets the remaining 16. */
    public static final int XZ_BITS = 24;
    /** Blocks at |x| or |z| at or beyond this are outside the world. */
    public static final int MAX_XZ = (1 << (XZ_BITS - 1)) - 64;

    private TallWorlds() {}
}
