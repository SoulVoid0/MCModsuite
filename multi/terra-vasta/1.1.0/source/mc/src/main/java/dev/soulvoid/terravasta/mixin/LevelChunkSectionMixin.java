package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

import dev.soulvoid.terravasta.delta.DeltaSection;

@Mixin(LevelChunkSection.class)
public abstract class LevelChunkSectionMixin implements DeltaSection {

    @Unique
    private volatile boolean terravasta$tracking;
    @Unique
    private long[] terravasta$bits;

    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
        at = @At("RETURN"))
    private void terravasta$track(final int x, final int y, final int z, final BlockState state, final boolean useLocks,
                                  final CallbackInfoReturnable<BlockState> cir) {
        if (cir.getReturnValue() == state)
            return;
        terravasta$pristine = false;
        if (terravasta$tracking)
            terravasta$mark((y << 8) | (z << 4) | x);
    }

    @Unique
    private boolean terravasta$pristine;

    @Override
    public boolean terravasta$pristine() {
        return terravasta$pristine;
    }

    @Override
    public void terravasta$setPristine(final boolean pristine) {
        terravasta$pristine = pristine;
    }

    @Override
    public void terravasta$setTracking(final boolean tracking) {
        terravasta$tracking = tracking;
    }

    @Override
    public long[] terravasta$changed() {
        return terravasta$bits;
    }

    @Override
    public void terravasta$mark(final int index) {
        long[] b = terravasta$bits;
        if (b == null)
            b = terravasta$bits = new long[64];
        b[index >>> 6] |= 1L << (index & 63);
    }
}
