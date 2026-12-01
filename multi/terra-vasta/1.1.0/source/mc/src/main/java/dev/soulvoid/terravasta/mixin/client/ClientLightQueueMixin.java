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
 * Vanilla applies only a tenth of the queued chunk light updates per frame, and a chunk is not drawn until its light is
 * in. A Terra Vasta chunk's light update covers thousands of sections, so after flying the queue took many seconds to
 * drain and new terrain stayed invisible meanwhile. Keep applying updates for a few milliseconds per frame.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLightQueueMixin {
    @Shadow @Final private Deque<Runnable> lightUpdateQueue;

    @Inject(method = "pollLightUpdates", at = @At("TAIL"))
    private void terravasta$drainMore(final CallbackInfo ci) {
        if (lightUpdateQueue.isEmpty() || TvClientState.model(((ClientLevel) (Object) this).dimension().location()) == null)
            return;
        final long end = System.nanoTime() + 6_000_000L;
        Runnable r;
        while (System.nanoTime() < end && (r = lightUpdateQueue.poll()) != null)
            r.run();
    }
}
