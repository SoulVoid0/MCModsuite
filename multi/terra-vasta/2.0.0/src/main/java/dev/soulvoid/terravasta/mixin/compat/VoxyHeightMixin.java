package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Voxy numbers its heights with 8 bits, enough for blocks -4096 to 4095, and stops the game when a world is taller
 * ("Position not valid at all levels"). It gets the part of the world it can hold; the far terrain draws what stands higher.
 */
@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.rendering.RenderDistanceTracker", remap = false)
public abstract class VoxyHeightMixin {

    // squares of 512 blocks
    @Shadow(remap = false) @Final @Mutable private int minSec;
    @Shadow(remap = false) @Final @Mutable private int maxSec;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false, require = 0)
    private void terravasta$heights(final CallbackInfo ci) {
        minSec = Math.max(minSec, -8);
        maxSec = Math.min(maxSec, 7);
    }
}
