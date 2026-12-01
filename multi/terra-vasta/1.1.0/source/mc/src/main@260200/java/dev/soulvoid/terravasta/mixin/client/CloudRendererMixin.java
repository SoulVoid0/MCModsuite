package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.CloudRenderer;

import dev.soulvoid.terravasta.client.TvRenderer;

/** Our clouds replace vanilla's. */
@Mixin(CloudRenderer.class)
public abstract class CloudRendererMixin {

//#if MC >= 260300
    @Inject(method = {"render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V", "renderOit"},
//#else
//$$    @Inject(method = "render",
//#endif
        at = @At("HEAD"), cancellable = true)
    private void terravasta$clouds(final CallbackInfo ci) {
        if (TvRenderer.INSTANCE.cloudsActive())
            ci.cancel();
    }
}
