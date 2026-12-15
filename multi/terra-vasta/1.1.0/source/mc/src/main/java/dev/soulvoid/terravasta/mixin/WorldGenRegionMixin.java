package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.chunk.ChunkAccess;


import dev.soulvoid.terravasta.delta.DeltaStorage;

/**
 * World generation never writes into a chunk that is already complete. In vanilla that cannot happen; with delta
 * saves a regenerated chunk can sit next to a complete one, and its trees would otherwise grow back into the
 * neighbour (overwriting what the player did there).
 */
@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionMixin {

    @Shadow @Final
    private ServerLevel level;

    @Shadow @Final
    private ChunkAccess center;

    @Shadow
    public abstract ChunkAccess getChunk(int x, int z);

    /**
     * A feature of this chunk wrote into a neighbouring chunk. When that neighbour is regenerated later while this
     * chunk stays loaded, this feature will not run again, so the block is kept in the neighbour's delta.
     */
    @Inject(method = "setBlock", at = @At("RETURN"))
    private void terravasta$markForeign(final BlockPos pos, final net.minecraft.world.level.block.state.BlockState state,
                                        final int flags, final int recursion, final CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ())
            return;
        final int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        if (cx == dev.soulvoid.terravasta.Mc.chunkX(center.getPos()) && cz == dev.soulvoid.terravasta.Mc.chunkZ(center.getPos()) || !DeltaStorage.isTerraVasta(level))
            return;
        final ChunkAccess c = getChunk(cx, cz);
        final int si = c.getSectionIndex(pos.getY());
        if (si >= 0 && si < c.getSections().length)
            ((dev.soulvoid.terravasta.delta.DeltaSection) c.getSection(si))
                .terravasta$mark(((pos.getY() & 15) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15));
    }

    // ---- chunk lookup cache: features look up the same few chunks millions of times per region
    @org.spongepowered.asm.mixin.Unique private long terravasta$lastPos = Long.MIN_VALUE;
    @org.spongepowered.asm.mixin.Unique private Object terravasta$lastStatus;
    @org.spongepowered.asm.mixin.Unique private ChunkAccess terravasta$lastChunk;

//#if MC >= 12005
    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void terravasta$cachedChunk(final int x, final int z, final net.minecraft.world.level.chunk.status.ChunkStatus status,
//#else
//$$    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
//$$        at = @At("HEAD"), cancellable = true, require = 0)
//$$    private void terravasta$cachedChunk(final int x, final int z, final net.minecraft.world.level.chunk.ChunkStatus status,
//#endif
        final boolean nonNull, final CallbackInfoReturnable<ChunkAccess> cir) {
        final ChunkAccess c = terravasta$lastChunk;
        if (c != null && terravasta$lastStatus == status && terravasta$lastPos == (((long) x << 32) | (z & 0xffffffffL)))
            cir.setReturnValue(c);
    }

//#if MC >= 12005
    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
        at = @At("RETURN"), require = 0)
    private void terravasta$rememberChunk(final int x, final int z, final net.minecraft.world.level.chunk.status.ChunkStatus status,
//#else
//$$    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
//$$        at = @At("RETURN"), require = 0)
//$$    private void terravasta$rememberChunk(final int x, final int z, final net.minecraft.world.level.chunk.ChunkStatus status,
//#endif
        final boolean nonNull, final CallbackInfoReturnable<ChunkAccess> cir) {
        final ChunkAccess c = cir.getReturnValue();
        if (c == null)
            return;
        terravasta$lastChunk = null;
        terravasta$lastPos = ((long) x << 32) | (z & 0xffffffffL);
        terravasta$lastStatus = status;
        terravasta$lastChunk = c;
    }

    @org.spongepowered.asm.mixin.Unique private long terravasta$fullPos = Long.MIN_VALUE;
    @org.spongepowered.asm.mixin.Unique private boolean terravasta$fullResult;

    /** Whether this region generates a chunk again from an old delta save (null until asked). */
    @org.spongepowered.asm.mixin.Unique private Boolean terravasta$regenerating;

    @Inject(method = "ensureCanWrite", at = @At("RETURN"), cancellable = true)
    private void terravasta$notIntoFullChunks(final BlockPos pos, final CallbackInfoReturnable<Boolean> cir) {
//#if MC < 12102
        // chunks are only generated again from delta saves of versions before 1.5.8 (delta.ColumnStorage never does);
        // any other generation may write into its neighbours like vanilla's does
        if (terravasta$regenerating == null)
            terravasta$regenerating = DeltaStorage.isTerraVasta(level)
                && DeltaStorage.pending(level).containsKey(dev.soulvoid.terravasta.Mc.packChunk(center.getPos()));
        if (!terravasta$regenerating)
            return;
//#endif
        if (cir.getReturnValueZ() && DeltaStorage.isTerraVasta(level)) {
            final long key = ((long) (pos.getX() >> 4) << 32) | ((pos.getZ() >> 4) & 0xffffffffL);
            if (key != terravasta$fullPos) {
                terravasta$fullResult = dev.soulvoid.terravasta.Mc.isLevelChunk(getChunk(pos.getX() >> 4, pos.getZ() >> 4));
                terravasta$fullPos = key;
            }
            if (terravasta$fullResult)
                cir.setReturnValue(false);
        }
    }
}
