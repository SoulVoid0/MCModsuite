package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.client.renderer.LightTexture;


import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.platform.NativeImage;

import dev.soulvoid.terravasta.client.DeepDark;


/** Hands the daylight to the far terrain (client.FarLight). Deep caves get darker with depth (client.DeepDark): the lightmap's dim entries are darkened before upload. */
@Mixin(LightTexture.class)
public abstract class LightTextureMixin {


    @Shadow @Final private NativeImage lightPixels;

    @Inject(method = "updateLightTexture", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V"))
    private void terravasta$deepDark(final float partialTicks, final CallbackInfo ci) {
        dev.soulvoid.terravasta.client.FarLight.set(lightPixels.getPixelRGBA(0, 15));
        final float amount = DeepDark.amount();
        if (amount <= 0f)
            return;
        for (int sky = 0; sky < 16; sky++)
            for (int block = 0; block < 16; block++) {
                final float f = DeepDark.factor(amount, block, sky);
                if (f >= 1f)
                    continue;
                final int c = lightPixels.getPixelRGBA(block, sky);
                final int r = (int) ((c & 0xFF) * f), g = (int) (((c >> 8) & 0xFF) * f), b = (int) (((c >> 16) & 0xFF) * f);
                lightPixels.setPixelRGBA(block, sky, (c & 0xFF000000) | (b << 16) | (g << 8) | r);
            }
    }

}
