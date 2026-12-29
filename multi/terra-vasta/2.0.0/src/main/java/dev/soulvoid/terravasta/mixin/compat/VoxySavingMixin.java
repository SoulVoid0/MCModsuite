package dev.soulvoid.terravasta.mixin.compat;

import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentLinkedDeque;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Voxy stops saving before it closes its worlds. What Voxy SeedGen still handed in after that was never saved and never
 * let go of, and Voxy waited for it for ever: the game froze when it was left while land was being laid out. Such late
 * sections are saved at once, by whoever hands them in.
 */
@Pseudo
@Mixin(targets = "me.cortex.voxy.common.world.service.SectionSavingService", remap = false)
public abstract class VoxySavingMixin {

    @Shadow(remap = false) @Final private ConcurrentLinkedDeque<?> saveQueue;
    @Unique private volatile boolean terravasta$ended;

    @Shadow(remap = false)
    private void processJob() {}

    @Inject(method = "shutdown", at = @At("RETURN"), remap = false, require = 0)
    private void terravasta$ended(final CallbackInfo ci) {
        terravasta$ended = true;
        terravasta$saveLate();
    }

    @Inject(method = "enqueueSave", at = @At("RETURN"), remap = false, require = 0)
    private void terravasta$late(final CallbackInfoReturnable<Boolean> cir) {
        if (terravasta$ended)
            terravasta$saveLate();
    }

    @Unique
    private void terravasta$saveLate() {
        while (!saveQueue.isEmpty())
            try {
                processJob();
            } catch (final NoSuchElementException e) {
                continue; // another thread took the last one
            }
    }
}
