package dev.soulvoid.terravasta.mixin.client;

import java.util.Deque;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientLevel;

import dev.soulvoid.terravasta.net.TvClientState;

/**
 * Vanilla applies a tenth of the queued chunk light updates per frame, at least ten, and a chunk is not drawn until its
 * light is in. A Terra Vasta chunk's light update covers thousands of sections, so a tenth of a short queue is too little
 * (new terrain stayed invisible for many seconds after flying), and ten or more of them in one frame froze the game for
 * seconds after a teleport. Go by the clock instead: updates, and the light engine's work on each, for a few
 * milliseconds per frame, more when many chunks wait.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLightQueueMixin {
    @Shadow @Final private Deque<Runnable> lightUpdateQueue;

    @Inject(method = "pollLightUpdates", at = @At("HEAD"), cancellable = true)
    private void terravasta$byTheClock(final CallbackInfo ci) {
        final ClientLevel level = (ClientLevel) (Object) this;
        if (lightUpdateQueue.isEmpty() || TvClientState.model(level.dimension().location()) == null)
            return;
        ci.cancel();
        final long end = System.nanoTime() + 1_000_000L * Math.min(16, 6 + lightUpdateQueue.size() / 8);
        Runnable r;
        while ((r = lightUpdateQueue.poll()) != null) {
            r.run();
            level.getLightEngine().runLightUpdates(); // here, so that its time counts too
            if (System.nanoTime() >= end)
                break;
        }
    }
}
