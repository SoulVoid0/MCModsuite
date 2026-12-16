package dev.soulvoid.terravasta;

import java.util.function.IntConsumer;

/**
 * How block positions are packed into a long (see mixin.BlockPosMixin), chosen per world when it starts:
 * <ul>
 *   <li>tall: 24 bits X, 24 bits Z, 16 bits Y. Worlds up to 65 504 blocks tall, horizontally +-8 388 000.</li>
 *   <li>wide (Minecraft's own): 26 / 26 / 12 bits. Up to 4064 tall (Y -2048..2047), horizontally +-30 000 000.</li>
 * </ul>
 * A world whose dimensions all fit 12-bit Y uses the wide packing, every other one the tall packing. In multiplayer
 * the server tells the client which one (WorldInfo).
 */
public final class TallWorlds {

    public static final int TALL_XZ_BITS = 24, WIDE_XZ_BITS = 26;
    /** Lowest and highest Y the wide packing holds. */
    public static final int WIDE_MIN_Y = -2048, WIDE_MAX_Y = 2047;

    /** Bits for X and for Z in a packed block position now; Y gets the rest. */
    public static volatile int XZ_BITS = TALL_XZ_BITS;
    /** Blocks at |x| or |z| at or beyond this are outside the world. */
    public static volatile int MAX_XZ = maxXz(TALL_XZ_BITS);

    /** Set by BlockPosMixin: rewrites BlockPos's packing constants for a number of X/Z bits. */
    public static volatile IntConsumer repacker;

    private static int maxXz(final int bits) {
        return (1 << (bits - 1)) - 64;
    }

    public static boolean tall() {
        return XZ_BITS == TALL_XZ_BITS;
    }

    /** Whether a dimension spanning these Y values fits the wide packing. */
    public static boolean fitsWide(final int minY, final int height) {
        return minY >= WIDE_MIN_Y && minY + height - 1 <= WIDE_MAX_Y;
    }

    /** Switches the packing (only between worlds: positions packed before stay in the old layout). */
    public static synchronized void use(final boolean tall) {
        final int bits = tall ? TALL_XZ_BITS : WIDE_XZ_BITS;
        if (bits == XZ_BITS)
            return;
        // DimensionType copies the Y range of the packing when it loads: keep it at the tall range for validation
        net.minecraft.world.level.dimension.DimensionType.class.getName();
        @SuppressWarnings("unused") final int ySize = net.minecraft.world.level.dimension.DimensionType.Y_SIZE;
        final IntConsumer r = repacker;
        if (r == null)
            return;
        r.accept(bits);
        XZ_BITS = bits;
        MAX_XZ = maxXz(bits);
        TerraVasta.LOGGER.info("[Terra Vasta] block position packing: {} (horizontal limit +-{})", tall ? "tall" : "wide", MAX_XZ);
    }

    private TallWorlds() {}
}
