package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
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
import dev.soulvoid.terravasta.client.Underwater;

/**
 * Vanilla's distance fog would cut the world off at the render distance: move it out to the far terrain. Under water
 * in Terra Vasta worlds the fog follows real oceans instead: short sight, darker the deeper you go (client.Underwater).
 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {

//#if MC >= 12102
//$$    @Inject(method = "computeFogColor", at = @At("RETURN"))
//$$    private static void terravasta$deepColor(final Camera camera, final float pt, final net.minecraft.client.multiplayer.ClientLevel level,
//$$                                             final int renderDistance, final float darken,
//$$                                             final org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<org.joml.Vector4f> cir) {
//$$        final float light = Underwater.light(camera.getFluidInCamera() == FogType.WATER);
//$$        if (light >= 0f && light < 1f) {
//$$            final org.joml.Vector4f c = cir.getReturnValue();
//$$            c.set(c.x * light, c.y * light, c.z * light, c.w);
//$$        }
//$$    }
//$$
//$$    @Inject(method = "setupFog", at = @At("RETURN"), cancellable = true)
//$$    private static void terravasta$pushFog(final Camera camera, final FogRenderer.FogMode mode, final org.joml.Vector4f color, final float far,
//$$                                           final boolean foggy, final float pt,
//$$                                           final org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.client.renderer.FogParameters> cir) {
//$$        final net.minecraft.client.renderer.FogParameters p = cir.getReturnValue();
//$$        if (p == net.minecraft.client.renderer.FogParameters.NO_FOG)
//$$            return;
//$$        final float light = Underwater.light(camera.getFluidInCamera() == FogType.WATER);
//$$        if (light >= 0f) {
//$$            cir.setReturnValue(new net.minecraft.client.renderer.FogParameters(Math.max(p.start(), Underwater.fogStart(light)),
//$$                Math.min(p.end(), Underwater.fogEnd(light)), p.shape(), p.red(), p.green(), p.blue(), p.alpha()));
//$$            return;
//$$        }
//$$        if (mode != FogRenderer.FogMode.FOG_TERRAIN || foggy
//$$            || !TvRenderer.INSTANCE.lodActive() || !Config.PUSH_VANILLA_FOG.get() || camera.getFluidInCamera() != FogType.NONE)
//$$            return;
//$$        final Minecraft mc = Minecraft.getInstance();
//$$        if (mc.player != null && (mc.player.hasEffect(MobEffects.BLINDNESS) || mc.player.hasEffect(MobEffects.DARKNESS)))
//$$            return;
//$$        final int d = Config.LOD_DISTANCE.get();
//$$        cir.setReturnValue(new net.minecraft.client.renderer.FogParameters(d * 0.9f, d * 1.6f, p.shape(), p.red(), p.green(), p.blue(), p.alpha()));
//$$    }
//#else
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(method = "setupColor", at = @At("TAIL"))
    private static void terravasta$deepColor(final Camera camera, final float pt, final net.minecraft.client.multiplayer.ClientLevel level,
                                             final int renderDistance, final float darken, final CallbackInfo ci) {
        final float light = Underwater.light(camera.getFluidInCamera() == FogType.WATER);
        if (light < 0f || light >= 1f)
            return;
        fogRed *= light;
        fogGreen *= light;
        fogBlue *= light;
        RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0f);
    }

    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void terravasta$pushFog(final Camera camera, final FogRenderer.FogMode mode, final float far, final boolean foggy,
                                           final float pt, final CallbackInfo ci) {
        final float light = Underwater.light(camera.getFluidInCamera() == FogType.WATER);
        if (light >= 0f) {
            RenderSystem.setShaderFogStart(Math.max(RenderSystem.getShaderFogStart(), Underwater.fogStart(light)));
            RenderSystem.setShaderFogEnd(Math.min(RenderSystem.getShaderFogEnd(), Underwater.fogEnd(light)));
            return;
        }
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
//#endif
}
