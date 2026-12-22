package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ChunkBatchSizeCalculator;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchStartPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;

import dev.soulvoid.terravasta.client.ChunkAnswers;

/**
 * Vanilla answers a batch of chunks on the network thread, as soon as it has arrived and before any of it is unpacked,
 * so the server takes the game to be very fast and sends up to 64 chunks a tick. Tall chunks are unpacked slower than
 * that, and as the game works through everything that waits before it draws, one frame could go on for seconds. In
 * singleplayer worlds that tall the answer waits until the batch is unpacked and the next frame begins, and the time
 * taken is the real one (PlayerChunkSenderMixin is the server's half).
 */
@Mixin(ClientPacketListener.class)
public abstract class ChunkBatchAnswerMixin {
    @Shadow @Final private ChunkBatchSizeCalculator chunkBatchSizeCalculator;

    @Unique
    private static boolean terravasta$tall() {
        final Minecraft mc = Minecraft.getInstance();
        final net.minecraft.client.multiplayer.ClientLevel level = mc.level;
        return level != null && level.getSectionsCount() > ChunkAnswers.TALL && mc.hasSingleplayerServer();
    }

    @Inject(method = "handleChunkBatchStart", at = @At("HEAD"))
    private void terravasta$start(final ClientboundChunkBatchStartPacket packet, final CallbackInfo ci) {
        if (terravasta$tall())
            PacketUtils.ensureRunningOnSameThread(packet, (ClientPacketListener) (Object) this, Minecraft.getInstance());
    }

    @Inject(method = "handleChunkBatchFinished", at = @At("HEAD"), cancellable = true)
    private void terravasta$finished(final ClientboundChunkBatchFinishedPacket packet, final CallbackInfo ci) {
        if (!terravasta$tall())
            return;
        final ClientPacketListener self = (ClientPacketListener) (Object) this;
        PacketUtils.ensureRunningOnSameThread(packet, self, Minecraft.getInstance());
        ci.cancel();
        chunkBatchSizeCalculator.onBatchFinished(packet.batchSize());
        final float desired = chunkBatchSizeCalculator.getDesiredChunksPerTick();
        ChunkAnswers.later(() -> self.send(new ServerboundChunkBatchReceivedPacket(desired)));
    }
}
