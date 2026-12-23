package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.soulvoid.terravasta.client.SeedGenHelp;

/** Voxy SeedGen: whether a world is being closed ({@link SeedGenHelp#leaving}). */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.voxy.WorldClosing", remap = false)
public abstract class SeedGenClosingMixin {

    @Inject(method = {"closing", "leavingForDelete"}, at = @At("HEAD"), remap = false, require = 0)
    private static void terravasta$leaving(final CallbackInfo ci) {
        SeedGenHelp.leaving = true;
    }

    @Inject(method = "opened", at = @At("HEAD"), remap = false, require = 0)
    private static void terravasta$opened(final CallbackInfo ci) {
        SeedGenHelp.leaving = false;
    }
}
