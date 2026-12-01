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

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void terravasta$pushFog(final Camera camera, final int renderDistance, final DeltaTracker delta, final float darken,
                                    final ClientLevel level, final CallbackInfoReturnable<FogData> cir) {
        if (!TvRenderer.INSTANCE.lodActive() || !Config.PUSH_VANILLA_FOG.get() || camera.getFluidInCamera() != FogType.NONE)
            return;
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (mc.player.hasEffect(MobEffects.BLINDNESS) || mc.player.hasEffect(MobEffects.DARKNESS)))
            return;
        final FogData fog = cir.getReturnValue();
        final int d = Config.LOD_DISTANCE.get();
        fog.renderDistanceStart = d * 0.9f;
        fog.renderDistanceEnd = d * 1.6f;
    }
}
