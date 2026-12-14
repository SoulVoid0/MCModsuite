package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import dev.soulvoid.terravasta.delta.DeltaStorage;

/**
 * Reading a block or fluid in a chunk that is still generating makes the server thread wait for it. The player's own
 * tick does this every tick (water at the feet, water at the eyes, the block underneath), so moving into terrain that
 * is not generated yet stopped the whole server for seconds per tall chunk: no ticks, no chunks sent. In Terra Vasta
 * worlds such a read answers air / no fluid until the chunk is complete, the same as for an unloaded area.
 * Chunks with no generation in progress (nothing has asked for them) still load as in vanilla.
 */
@Mixin(Level.class)
public abstract class LevelReadyReadsMixin {

    private boolean terravasta$generating(final BlockPos pos) {
        if (!((Object) this instanceof ServerLevel sl) || !DeltaStorage.inTerraVastaWorld(sl))
            return false;
        final net.minecraft.server.level.ServerChunkCache cache = sl.getChunkSource();
        final int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        // off the server thread getChunkNow answers null: leave those reads to vanilla
        if (Thread.currentThread() != sl.getServer().getRunningThread() || cache.getChunkNow(cx, cz) != null)
            return false;
        return ((ServerChunkCacheAccessor) cache).terravasta$holder(net.minecraft.world.level.ChunkPos.asLong(cx, cz)) != null;
    }

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void terravasta$blockIfReady(final BlockPos pos, final CallbackInfoReturnable<BlockState> cir) {
        if (terravasta$generating(pos))
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void terravasta$fluidIfReady(final BlockPos pos, final CallbackInfoReturnable<FluidState> cir) {
        if (terravasta$generating(pos))
            cir.setReturnValue(Fluids.EMPTY.defaultFluidState());
    }
}
