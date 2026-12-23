package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Voxy SeedGen lays out no land above what Voxy can hold (see {@link VoxyHeightMixin}). */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.voxy.ExistingChunks", remap = false)
public abstract class SeedGenExistingMixin {

    @ModifyVariable(method = "find", at = @At("HEAD"), index = 4, argsOnly = true, remap = false, require = 0)
    private static int terravasta$heights(final int maxY) {
        return Math.min(maxY, 4096);
    }
}
