package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
//#if MC >= 12005
import net.minecraft.world.level.chunk.status.ChunkStatus;
//#else
//$$import net.minecraft.world.level.chunk.ChunkStatus;
//#endif

import dev.soulvoid.terravasta.delta.DeltaStorage;

/**
 * "Is this chunk loaded?" on the server answers yes as soon as a chunk is scheduled to become complete, even while it
 * is still generating. Code that checks first and reads after (the player's water / lava check every tick, block
 * lookups around entities, and more) then waits on the server thread for the chunk to finish. A vanilla chunk finishes
 * in milliseconds; a tall Terra Vasta chunk takes seconds, so the whole server stopped: no ticks, and no chunks sent to
 * the client. The chunks that were on their way were never sent, which left holes until the player rejoined.
 * In Terra Vasta worlds a chunk counts as loaded once it is complete.
 *
 * The same wait hides behind "get this chunk, but don't load it": vanilla still waits when the chunk is generating.
 * Lithium's collision checks ask for the player's surrounding chunks that way every tick, which froze the server in
 * the same way. In Terra Vasta worlds such a request now returns at once: the complete chunk, or nothing.
 */
@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {

    @Shadow @Final ServerLevel level;
    @Shadow @Final Thread mainThread;

    @Shadow
    public abstract LevelChunk getChunkNow(int x, int z);

    @Inject(method = "hasChunk", at = @At("HEAD"), cancellable = true, require = 0)
    private void terravasta$completeOnly(final int x, final int z, final CallbackInfoReturnable<Boolean> cir) {
        // getChunkNow only answers on the server thread; other threads keep the vanilla answer
        if (Thread.currentThread() == mainThread && DeltaStorage.inTerraVastaWorld(level))
            cir.setReturnValue(getChunkNow(x, z) != null);
    }

    @Inject(method = "getChunk", at = @At("HEAD"), cancellable = true, require = 0)
    private void terravasta$noWait(final int x, final int z, final ChunkStatus status, final boolean load,
        final CallbackInfoReturnable<ChunkAccess> cir) {
        if (load || status != ChunkStatus.FULL || Thread.currentThread() != mainThread || !DeltaStorage.inTerraVastaWorld(level))
            return;
        cir.setReturnValue(getChunkNow(x, z));
    }
}
