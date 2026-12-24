package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.soulvoid.terravasta.client.VoxyDepth;

/** Voxy's last step looks at the depth of the far terrain's ground ({@link VoxyDepth}): its shader. */
@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.gl.shader.ShaderLoader", remap = false)
public abstract class VoxyShaderMixin {

    @Inject(method = "parse(Ljava/lang/String;)Ljava/lang/String;", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void terravasta$ground(final String id, final CallbackInfoReturnable<String> cir) {
        final String was = cir.getReturnValue(), now = VoxyDepth.patch(id, was);
        if (now != was)
            cir.setReturnValue(now);
    }
}
