package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Voxy SeedGen lays out no land above what Voxy can hold (see {@link VoxyHeightMixin}). */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.voxy.RenderReach", remap = false)
public abstract class SeedGenReachMixin {

    /** Layers of 512 blocks: how far it reaches depends on how many there are. */
    @Inject(method = "verticalLayers", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void terravasta$heights(final CallbackInfoReturnable<Integer> cir) {
        if (cir.getReturnValue() > 16)
            cir.setReturnValue(16);
    }
}
