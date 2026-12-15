package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.material.FogType;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.client.TvRenderer;

/** Vanilla's distance fog would cut the world off at the render distance: move it out to the far terrain. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {

    /** Whether this frame's fog is pushed out, and how far (blocks). */
    private static boolean terravasta$push(final Camera camera) {
        if (!TvRenderer.INSTANCE.lodActive() || !Config.PUSH_VANILLA_FOG.get() || camera.getFluidInCamera() != FogType.NONE)
            return false;
        final Minecraft mc = Minecraft.getInstance();
        return mc.player == null || !(mc.player.hasEffect(MobEffects.BLINDNESS) || mc.player.hasEffect(MobEffects.DARKNESS));
    }

//#if MC >= 260100
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void terravasta$pushFog(final Camera camera, final int renderDistance, final DeltaTracker delta, final float darken,
                                    final ClientLevel level, final CallbackInfoReturnable<FogData> cir) {
        final float light = dev.soulvoid.terravasta.client.Underwater.light(camera.getFluidInCamera() == FogType.WATER);
        if (light >= 0f) {
            // under water in a Terra Vasta world: real-ocean sight and darkness (client.Underwater)
            final FogData fog = cir.getReturnValue();
            fog.environmentalStart = Math.max(fog.environmentalStart, dev.soulvoid.terravasta.client.Underwater.fogStart(light));
            fog.environmentalEnd = Math.min(fog.environmentalEnd, dev.soulvoid.terravasta.client.Underwater.fogEnd(light));
            if (light < 1f)
                fog.color.set(fog.color.x * light, fog.color.y * light, fog.color.z * light, fog.color.w);
            return;
        }
        if (!terravasta$push(camera))
            return;
        final FogData fog = cir.getReturnValue();
        final int d = Config.LOD_DISTANCE.get();
        fog.renderDistanceStart = d * 0.9f;
        fog.renderDistanceEnd = d * 1.6f;
    }
//#else
//$$    @org.spongepowered.asm.mixin.Unique private boolean terravasta$pushing;
//$$    @org.spongepowered.asm.mixin.Unique private float terravasta$light = -1f;
//$$
//$$    @Inject(method = "setupFog", at = @At("HEAD"))
//$$    private void terravasta$decide(final CallbackInfoReturnable<org.joml.Vector4f> cir) {
//$$        final Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
//$$        terravasta$pushing = terravasta$push(camera);
//$$        terravasta$light = dev.soulvoid.terravasta.client.Underwater.light(camera.getFluidInCamera() == FogType.WATER);
//$$    }
//$$
//$$    // under water in a Terra Vasta world: real-ocean sight and darkness (client.Underwater). The colour vector is the
//$$    // one setupFog returns too, so darkening it also darkens the clear colour.
//$$    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "setupFog", index = 2, at = @At(value = "INVOKE",
//$$        target = "Lnet/minecraft/client/renderer/fog/FogRenderer;updateBuffer(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
//$$    private org.joml.Vector4f terravasta$deepColor(final org.joml.Vector4f c) {
//$$        final float l = terravasta$light;
//$$        if (l >= 0f && l < 1f)
//$$            c.set(c.x * l, c.y * l, c.z * l, c.w);
//$$        return c;
//$$    }
//$$
//$$    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "setupFog", index = 3, at = @At(value = "INVOKE",
//$$        target = "Lnet/minecraft/client/renderer/fog/FogRenderer;updateBuffer(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
//$$    private float terravasta$deepStart(final float v) {
//$$        return terravasta$light >= 0f ? Math.max(v, dev.soulvoid.terravasta.client.Underwater.fogStart(terravasta$light)) : v;
//$$    }
//$$
//$$    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "setupFog", index = 4, at = @At(value = "INVOKE",
//$$        target = "Lnet/minecraft/client/renderer/fog/FogRenderer;updateBuffer(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
//$$    private float terravasta$deepEnd(final float v) {
//$$        return terravasta$light >= 0f ? Math.min(v, dev.soulvoid.terravasta.client.Underwater.fogEnd(terravasta$light)) : v;
//$$    }
//$$
//$$    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "setupFog", index = 5, at = @At(value = "INVOKE",
//$$        target = "Lnet/minecraft/client/renderer/fog/FogRenderer;updateBuffer(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
//$$    private float terravasta$start(final float v) {
//$$        return terravasta$pushing ? Config.LOD_DISTANCE.get() * 0.9f : v;
//$$    }
//$$
//$$    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "setupFog", index = 6, at = @At(value = "INVOKE",
//$$        target = "Lnet/minecraft/client/renderer/fog/FogRenderer;updateBuffer(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
//$$    private float terravasta$end(final float v) {
//$$        return terravasta$pushing ? Config.LOD_DISTANCE.get() * 1.6f : v;
//$$    }
//#endif
}
