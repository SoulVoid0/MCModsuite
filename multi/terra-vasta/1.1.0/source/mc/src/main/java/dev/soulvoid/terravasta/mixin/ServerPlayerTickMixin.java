package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.server.level.ServerPlayer;

import dev.soulvoid.terravasta.delta.DeltaStorage;

/**
 * The player's own tick on the server (gravity, "am I in a wall", water at the eyes, the block underneath...) reads
 * blocks around the player, and a read in a chunk that is not loaded yet loads it on the server thread, waiting until
 * it is generated. Right after a teleport or when a world opens the player's chunk is not even scheduled yet, so the
 * reads started its generation and the whole server waited for it: seconds for a tall chunk. Vanilla already skips
 * this tick for a spectator touching an unloaded chunk; in Terra Vasta worlds every player waits that way, until the
 * chunks around it are complete (ServerChunkCacheMixin: "loaded" means complete). The client cannot move there either
 * until the server has sent it the chunk.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerTickMixin {

    @Redirect(method = "doTick", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z", ordinal = 0))
    private boolean terravasta$waitForChunks(final ServerPlayer self) {
        // doTick runs the tick when !isSpectator() || !touchingUnloadedChunk()
//#if MC >= 12106
        final net.minecraft.server.level.ServerLevel level = self.level();
//#else
//#if MC >= 12000
//$$        final net.minecraft.server.level.ServerLevel level = self.serverLevel();
//#else
//$$        final net.minecraft.server.level.ServerLevel level = self.getLevel();
//#endif
//#endif
        // every dimension of a Terra Vasta world: going through a portal the nether is generated behind a long queue
        // of tall overworld chunks, and NeoForge's water push check reads through blocking loads too
        return self.isSpectator() || DeltaStorage.inTerraVastaWorld(level) && self.touchingUnloadedChunk();
    }
}
