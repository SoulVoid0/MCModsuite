package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.soulvoid.terravasta.client.VoxyLand;

/** Voxy closes a world: {@link VoxyLand} lets go of it first. */
@Pseudo
@Mixin(targets = "me.cortex.voxy.common.world.WorldEngine", remap = false)
public abstract class VoxyCloseMixin {

    @Inject(method = "free", at = @At("HEAD"), remap = false, require = 0)
    private void terravasta$closing(final CallbackInfo ci) {
        VoxyLand.closing(this);
    }
}
