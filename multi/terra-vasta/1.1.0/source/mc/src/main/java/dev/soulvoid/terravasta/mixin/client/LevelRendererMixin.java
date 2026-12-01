package dev.soulvoid.terravasta.mixin.client;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.client.ClientWeather;
import dev.soulvoid.terravasta.client.TvRenderer;
import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.weather.LocalWeather;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

    @org.spongepowered.asm.mixin.Unique
    private TvRenderer.Frame terravasta$frame;

//#if MC >= 12100
    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSky(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V",
        shift = At.Shift.AFTER))
    private void terravasta$afterSky(final net.minecraft.client.DeltaTracker delta, final boolean outline, final net.minecraft.client.Camera camera,
                                     final net.minecraft.client.renderer.GameRenderer gr, final net.minecraft.client.renderer.LightTexture lt,
                                     final Matrix4f frustum, final Matrix4f projection, final CallbackInfo ci) {
        terravasta$frame = new TvRenderer.Frame(camera.getPosition(), camera.getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE, frustum, projection, delta.getGameTimeDeltaPartialTick(false));
        TvRenderer.INSTANCE.onStage(TvRenderer.AFTER_SKY, terravasta$frame);
    }

//#elseif MC >= 12005
//$$    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
//$$        target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSky(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V",
//$$        shift = At.Shift.AFTER))
//$$    private void terravasta$afterSky(final float pt, final long nanos, final boolean outline, final net.minecraft.client.Camera camera,
//$$                                     final net.minecraft.client.renderer.GameRenderer gr, final net.minecraft.client.renderer.LightTexture lt,
//$$                                     final Matrix4f frustum, final Matrix4f projection, final CallbackInfo ci) {
//$$        terravasta$frame = new TvRenderer.Frame(camera.getPosition(), camera.getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE, frustum, projection, pt);
//$$        TvRenderer.INSTANCE.onStage(TvRenderer.AFTER_SKY, terravasta$frame);
//$$    }
//$$
//#else
//$$    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
//$$        target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSky(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V",
//$$        shift = At.Shift.AFTER))
//$$    private void terravasta$afterSky(final PoseStack pose, final float pt, final long nanos, final boolean outline, final net.minecraft.client.Camera camera,
//$$                                     final net.minecraft.client.renderer.GameRenderer gr, final net.minecraft.client.renderer.LightTexture lt,
//$$                                     final Matrix4f projection, final CallbackInfo ci) {
//$$        terravasta$frame = new TvRenderer.Frame(camera.getPosition(), camera.getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE, new Matrix4f(pose.last().pose()), projection, pt);
//$$        TvRenderer.INSTANCE.onStage(TvRenderer.AFTER_SKY, terravasta$frame);
//$$    }
//$$
//#endif
    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V",
        shift = At.Shift.AFTER))
    private void terravasta$afterWeather(final CallbackInfo ci) {
        if (terravasta$frame != null)
            TvRenderer.INSTANCE.onStage(TvRenderer.AFTER_WEATHER, terravasta$frame);
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void terravasta$afterLevel(final CallbackInfo ci) {
        if (terravasta$frame != null)
            TvRenderer.INSTANCE.onStage(TvRenderer.AFTER_LEVEL, terravasta$frame);
        terravasta$frame = null;
    }

    /** Our clouds replace vanilla's. */
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
//#if MC >= 12005
    private void terravasta$clouds(final PoseStack pose, final Matrix4f frustum, final Matrix4f projection, final float pt,
                                   final double x, final double y, final double z, final CallbackInfo ci) {
//#else
//$$    private void terravasta$clouds(final PoseStack pose, final Matrix4f projection, final float pt,
//$$                                   final double x, final double y, final double z, final CallbackInfo ci) {
//#endif
        if (TvRenderer.INSTANCE.cloudsActive())
            ci.cancel();
    }

    /** Rain drawn around the player (and its splashes/sounds) only on columns where it rains locally. */
    @Redirect(method = {"renderSnowAndRain", "tickRain"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private Biome.Precipitation terravasta$localPrecipitation(final Biome biome, final BlockPos pos) {
        final Biome.Precipitation p = biome.getPrecipitationAt(pos);
        if (p == Biome.Precipitation.NONE || !ClientWeather.active())
            return p;
        final var level = Minecraft.getInstance().level;
        final WeatherField f = level == null ? null : LocalWeather.field(level);
        if (f != null && f.rain(pos.getX(), pos.getZ(), level.getGameTime(), dev.soulvoid.terravasta.weather.LocalWeather.globalRain(level), dev.soulvoid.terravasta.weather.LocalWeather.globalThunder(level), Config.showers()) < 0.15f)
            return Biome.Precipitation.NONE;
        return p;
    }
}
