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

    /** Our clouds replace vanilla's. */
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void terravasta$clouds(final PoseStack pose, final Matrix4f frustum, final Matrix4f projection, final float pt,
                                   final double x, final double y, final double z, final CallbackInfo ci) {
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
        if (f != null && f.rain(pos.getX(), pos.getZ(), level.getGameTime(), level.rainLevel, level.thunderLevel, Config.showers()) < 0.15f)
            return Biome.Precipitation.NONE;
        return p;
    }
}
