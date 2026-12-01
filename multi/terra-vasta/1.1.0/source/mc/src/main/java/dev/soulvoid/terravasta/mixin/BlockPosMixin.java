package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;

import dev.soulvoid.terravasta.TallWorlds;

/**
 * Tall worlds. Minecraft packs a block position into a long as 26 bits X, 26 bits Z and 12 bits Y, which caps the
 * world height at 4064. This repacks it as 24 / 24 / 16 bits: worlds up to 65 504 blocks tall, horizontally
 * +-8 388 000 blocks (the world border is capped there, see {@link TallWorlds}). DimensionType derives its height
 * limits from PACKED_Y_LENGTH, so taller dimension types become valid. Packed positions only travel over the network
 * in vanilla (both sides run this mod), nothing on disk changes.
 */
@Mixin(BlockPos.class)
public abstract class BlockPosMixin {

//#if MC >= 12102
    @Shadow @Final @Mutable public static int PACKED_HORIZONTAL_LENGTH;
    @Shadow @Final @Mutable public static int MAX_HORIZONTAL_COORDINATE;
//#else
//$$    @Shadow @Final @Mutable private static int PACKED_X_LENGTH;
//$$    @Shadow @Final @Mutable private static int PACKED_Z_LENGTH;
//#endif
    @Shadow @Final @Mutable public static int PACKED_Y_LENGTH;
    @Shadow @Final @Mutable private static long PACKED_X_MASK;
    @Shadow @Final @Mutable private static long PACKED_Y_MASK;
    @Shadow @Final @Mutable private static long PACKED_Z_MASK;
    @Shadow @Final @Mutable private static int Z_OFFSET;
    @Shadow @Final @Mutable private static int X_OFFSET;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void terravasta$repack(final CallbackInfo ci) {
        terravasta$apply(TallWorlds.TALL_XZ_BITS);
        TallWorlds.repacker = bits -> terravasta$apply(bits);
    }

    @org.spongepowered.asm.mixin.Unique
    private static void terravasta$apply(final int xzBits) {
//#if MC >= 12102
        final int PACKED_X_LENGTH = xzBits, PACKED_Z_LENGTH = xzBits;
        PACKED_HORIZONTAL_LENGTH = xzBits;
        MAX_HORIZONTAL_COORDINATE = (1 << xzBits) / 2 - 1;
//#else
//$$        PACKED_X_LENGTH = xzBits;
//$$        PACKED_Z_LENGTH = xzBits;
//#endif
        PACKED_Y_LENGTH = 64 - 2 * xzBits;
        PACKED_X_MASK = (1L << PACKED_X_LENGTH) - 1L;
        PACKED_Y_MASK = (1L << PACKED_Y_LENGTH) - 1L;
        PACKED_Z_MASK = (1L << PACKED_Z_LENGTH) - 1L;
        Z_OFFSET = PACKED_Y_LENGTH;
        X_OFFSET = PACKED_Y_LENGTH + PACKED_Z_LENGTH;
    }
}
