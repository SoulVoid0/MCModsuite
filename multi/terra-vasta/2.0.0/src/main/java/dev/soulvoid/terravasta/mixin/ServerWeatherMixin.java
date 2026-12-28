package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.chunk.LevelChunk;

import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Lightning, snow and filling cauldrons where the local weather is, and no global rain by chance. */
@Mixin(ServerLevel.class)
public abstract class ServerWeatherMixin {

    @Redirect(method = "advanceWeatherCycle", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean terravasta$noDice(final GameRules rules, final GameRules.Key<GameRules.BooleanValue> key) {
        return rules.getBoolean(key) && !LocalWeather.ownCycle((ServerLevel) (Object) this);
    }

    @Redirect(method = "tickChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
    private boolean terravasta$rainOnChunk(final ServerLevel level, final LevelChunk chunk, final int speed) {
        final WeatherField f = LocalWeather.field(level);
        return f == null ? level.isRaining() : LocalWeather.stormAt(level, f, chunk.getPos().getMiddleBlockX(), chunk.getPos().getMiddleBlockZ()) > 0.5f;
    }

    @Redirect(method = "tickChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isThundering()Z"))
    private boolean terravasta$stormOnChunk(final ServerLevel level) {
        return LocalWeather.field(level) != null || level.isThundering(); // the first question was already about storms
    }

    /** Before the level has any chunk: what grows where in it (planet worlds). */
    @org.spongepowered.asm.mixin.injection.Inject(method = "<init>", at = @At("TAIL"))
    private void terravasta$habitats(final org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        dev.soulvoid.terravasta.worldgen.Habitats.link((ServerLevel) (Object) this);
    }

    @Redirect(method = "tickPrecipitation", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private net.minecraft.world.level.biome.Biome.Precipitation terravasta$rainOrSnow(final net.minecraft.world.level.biome.Biome biome, final BlockPos at, final BlockPos pos) {
        return dev.soulvoid.terravasta.worldgen.Sky.falls((ServerLevel) (Object) this, biome, at);
    }

    @Redirect(method = "tickPrecipitation", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
    private boolean terravasta$rainOnColumn(final ServerLevel level, final BlockPos pos) {
        final WeatherField f = LocalWeather.field(level);
        return f == null ? level.isRaining() : LocalWeather.rainAt(level, f, pos.getX(), pos.getZ()) > 0.3f;
    }
}
