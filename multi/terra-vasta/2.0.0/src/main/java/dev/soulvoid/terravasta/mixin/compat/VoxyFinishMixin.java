package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.soulvoid.terravasta.client.VoxyDepth;
import dev.soulvoid.terravasta.client.VoxyTint;

/** Voxy's last step looks at the depth of the far terrain's ground ({@link VoxyDepth}): what it needs for that. */
@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.NormalRenderPipeline", remap = false)
public abstract class VoxyFinishMixin {

    /** Its land is drawn, its water comes next (VoxyTint). */
    @Inject(method = "postOpaquePreTranslucent", at = @At("RETURN"), remap = false, require = 0)
    private void terravasta$bed(final CallbackInfo ci) {
        VoxyTint.solidDone();
    }

    @Inject(method = "finish", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL45C;glBindTextureUnit(II)V", ordinal = 0), remap = false, require = 0)
    private void terravasta$ground(final CallbackInfo ci) {
        VoxyDepth.uniforms();
    }
}
