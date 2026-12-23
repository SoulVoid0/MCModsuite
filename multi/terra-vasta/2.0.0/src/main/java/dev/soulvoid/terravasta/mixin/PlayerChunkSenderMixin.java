package dev.soulvoid.terravasta.mixin;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;

/**
 * In singleplayer vanilla sends every chunk that is ready at once, whatever the game asked for. After a teleport to
 * land that is still loaded that is hundreds of chunks, unpacked and lit in a single frame: with chunks as tall as Terra
 * Vasta's, a freeze of about five seconds. In tall worlds the nearest few are sent each tick instead (more if the game
 * says it can take more), and no more than two such batches wait for the game to answer (ChunkBatchAnswerMixin).
 */
@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {
    @Unique private static final int TERRAVASTA$TALL = 64, TERRAVASTA$PER_TICK = 4;

    @Shadow @Final private boolean memoryConnection;
    @Shadow private int maxUnacknowledgedBatches;
    @Shadow private float batchQuota;
    @Unique private boolean terravasta$paced;

    @Inject(method = "sendNextChunks", at = @At("HEAD"))
    private void terravasta$pace(final ServerPlayer player, final CallbackInfo ci) {
        terravasta$paced = memoryConnection && player.serverLevel().getSectionsCount() > TERRAVASTA$TALL;
        if (terravasta$paced) {
            batchQuota = Math.max(batchQuota, 1f); // there is a batch every tick
            maxUnacknowledgedBatches = Math.min(maxUnacknowledgedBatches, 2);
        }
    }

    /** Of the chunks that are ready, the ones ahead of a moving player go first (worldgen.Heading). */
    @Redirect(method = "sendNextChunks", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;chunkPosition()Lnet/minecraft/world/level/ChunkPos;"))
    private net.minecraft.world.level.ChunkPos terravasta$ahead(final ServerPlayer player) {
        return dev.soulvoid.terravasta.worldgen.Heading.ahead(player, player.chunkPosition());
    }

    @Redirect(method = "collectChunksToSend", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
        target = "Lnet/minecraft/server/network/PlayerChunkSender;memoryConnection:Z"))
    private boolean terravasta$allAtOnce(final PlayerChunkSender self) {
        return memoryConnection && !terravasta$paced;
    }

    @ModifyVariable(method = "collectChunksToSend", at = @At("STORE"), ordinal = 0)
    private int terravasta$batch(final int size) {
        return terravasta$paced ? Math.max(size, TERRAVASTA$PER_TICK) : size;
    }
}
