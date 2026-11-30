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
import net.minecraft.world.level.chunk.status.ChunkType;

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
        if (cx == center.getPos().x && cz == center.getPos().z || !DeltaStorage.isTerraVasta(level))
            return;
        final ChunkAccess c = getChunk(cx, cz);
        final int si = c.getSectionIndex(pos.getY());
        if (si >= 0 && si < c.getSections().length)
            ((dev.soulvoid.terravasta.delta.DeltaSection) c.getSection(si))
                .terravasta$mark(((pos.getY() & 15) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15));
    }

    @Inject(method = "ensureCanWrite", at = @At("RETURN"), cancellable = true)
    private void terravasta$notIntoFullChunks(final BlockPos pos, final CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && DeltaStorage.isTerraVasta(level)) {
            final ChunkAccess c = getChunk(pos.getX() >> 4, pos.getZ() >> 4);
            if (c.getPersistedStatus().getChunkType() == ChunkType.LEVELCHUNK)
                cir.setReturnValue(false);
        }
    }
}
