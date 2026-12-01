package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.weather.LocalWeather;

@Mixin(Level.class)
public abstract class LevelWeatherMixin {

    /** Client: sky darkening, rain drawn around the player and rain sounds follow the local rain at the camera. */
    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void terravasta$localRainLevel(final float delta, final org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Float> cir) {
        if (LocalWeather.clientOverride && ((Level) (Object) this).isClientSide() && LocalWeather.clientRain != null)
            cir.setReturnValue(LocalWeather.clientRain.get(delta));
    }

    /** Rain (fire, farmland, lightning targets, cauldrons, mobs) only under local rain clouds. */
    @Inject(method = "isRainingAt", at = @At("HEAD"), cancellable = true)
    private void terravasta$localRain(final BlockPos pos, final CallbackInfoReturnable<Boolean> cir) {
        final Level self = (Level) (Object) this;
        final WeatherField f = LocalWeather.field(self);
        if (f != null)
            cir.setReturnValue(LocalWeather.isRainingAt(self, f, pos));
    }
}
