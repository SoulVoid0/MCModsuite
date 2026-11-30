package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.material.FogType;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.client.TvRenderer;

/** Vanilla's distance fog would cut the world off at the render distance: move it out to the far terrain. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {

    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void terravasta$pushFog(final Camera camera, final FogRenderer.FogMode mode, final float far, final boolean foggy,
                                           final float pt, final CallbackInfo ci) {
        if (mode != FogRenderer.FogMode.FOG_TERRAIN || foggy || !TvRenderer.INSTANCE.lodActive() || !Config.PUSH_VANILLA_FOG.get())
            return;
        if (camera.getFluidInCamera() != FogType.NONE)
            return;
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (mc.player.hasEffect(MobEffects.BLINDNESS) || mc.player.hasEffect(MobEffects.DARKNESS)))
            return;
        final int d = Config.LOD_DISTANCE.get();
        RenderSystem.setShaderFogStart(d * 0.9f);
        RenderSystem.setShaderFogEnd(d * 1.6f);
    }
}
