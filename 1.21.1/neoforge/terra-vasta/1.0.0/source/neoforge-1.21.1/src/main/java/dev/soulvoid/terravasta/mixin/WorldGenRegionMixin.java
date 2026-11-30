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

    @Shadow
    public abstract ChunkAccess getChunk(int x, int z);

    @Inject(method = "ensureCanWrite", at = @At("RETURN"), cancellable = true)
    private void terravasta$notIntoFullChunks(final BlockPos pos, final CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && DeltaStorage.isTerraVasta(level)) {
            final ChunkAccess c = getChunk(pos.getX() >> 4, pos.getZ() >> 4);
            if (c.getPersistedStatus().getChunkType() == ChunkType.LEVELCHUNK)
                cir.setReturnValue(false);
        }
    }
}
