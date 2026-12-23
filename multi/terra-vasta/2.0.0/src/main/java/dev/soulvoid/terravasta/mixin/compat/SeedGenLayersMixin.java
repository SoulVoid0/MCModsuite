package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.world.level.Level;

/** Voxy SeedGen lays out no land above what Voxy can hold (see {@link VoxyHeightMixin}). */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.voxy.CoarseLevels", remap = false)
public abstract class SeedGenLayersMixin {

    @Redirect(method = "layers", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMaxBuildHeight()I"), remap = false, require = 0)
    private static int terravasta$heights(final Level level) {
        return Math.min(level.getMaxBuildHeight(), 4096);
    }
}
