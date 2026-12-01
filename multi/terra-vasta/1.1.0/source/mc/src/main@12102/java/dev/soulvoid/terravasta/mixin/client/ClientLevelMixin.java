package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.client.ClientWeather;
import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Rain drawn around the player (and its splashes and sounds) only on columns where it rains locally. */
//#if MC >= 260200
@Mixin(ClientLevel.class)
//#else
//$$@Mixin(net.minecraft.client.renderer.WeatherEffectRenderer.class)
//#endif
public abstract class ClientLevelMixin {

    @Inject(method = "getPrecipitationAt", at = @At("RETURN"), cancellable = true)
//#if MC >= 260200
    private void terravasta$localPrecipitation(final BlockPos pos, final CallbackInfoReturnable<Biome.Precipitation> cir) {
        final ClientLevel level = (ClientLevel) (Object) this;
//#else
//$$    private void terravasta$localPrecipitation(final net.minecraft.world.level.Level lvl, final BlockPos pos, final CallbackInfoReturnable<Biome.Precipitation> cir) {
//$$        if (!(lvl instanceof ClientLevel level))
//$$            return;
//#endif
        if (cir.getReturnValue() == Biome.Precipitation.NONE || !ClientWeather.active())
            return;
        final WeatherField f = LocalWeather.field(level);
        if (f != null && f.rain(pos.getX(), pos.getZ(), level.getGameTime(), LocalWeather.globalRain(level), LocalWeather.globalThunder(level),
            Config.showers()) < 0.15f)
            cir.setReturnValue(Biome.Precipitation.NONE);
    }
}
