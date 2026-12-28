package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.WeatherCheck;
import net.minecraft.world.phys.Vec3;

import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Loot and enchantments (channeling) that need rain or thunder look at the place they happen at. */
@Mixin(WeatherCheck.class)
public abstract class WeatherCheckMixin {

    @Redirect(method = "test(Lnet/minecraft/world/level/storage/loot/LootContext;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
    private boolean terravasta$rain(final ServerLevel level, final LootContext ctx) {
        final WeatherField f = LocalWeather.field(level);
        final Vec3 at = f == null ? null : ctx.getParamOrNull(LootContextParams.ORIGIN);
        return at == null ? level.isRaining() : LocalWeather.rainAt(level, f, Mth.floor(at.x), Mth.floor(at.z)) > 0.3f;
    }

    @Redirect(method = "test(Lnet/minecraft/world/level/storage/loot/LootContext;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isThundering()Z"))
    private boolean terravasta$thunder(final ServerLevel level, final LootContext ctx) {
        final WeatherField f = LocalWeather.field(level);
        final Vec3 at = f == null ? null : ctx.getParamOrNull(LootContextParams.ORIGIN);
        return at == null ? level.isThundering() : LocalWeather.stormAt(level, f, Mth.floor(at.x), Mth.floor(at.z)) > 0.5f;
    }
}
