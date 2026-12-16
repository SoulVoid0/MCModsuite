package dev.soulvoid.terravasta.weather;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;


import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/** Where it rains, for both sides. */
public final class LocalWeather {

    private static final Map<Level, Optional<WeatherField>> SERVER = Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean pmweather;

    /** Client side: rain strength comes from the local field at the camera (set by the client weather tick). */
    public static volatile boolean clientOverride;
    public static volatile it.unimi.dsi.fastutil.floats.Float2FloatFunction clientRain;

    public static float globalRain(final Level level) {
        return ((dev.soulvoid.terravasta.mixin.LevelWeatherAccess) level).terravasta$rainLevel();
    }

    public static float globalThunder(final Level level) {
        return ((dev.soulvoid.terravasta.mixin.LevelWeatherAccess) level).terravasta$thunderLevel();
    }

    public static void init() {
        pmweather = dev.soulvoid.terravasta.TerraVasta.platform().isModLoaded("pmweather");
    }

    /** Local weather is on (config) and no weather mod owns the weather. */
    public static boolean enabled() {
        return Config.localWeather() && !pmweather;
    }

    // nullable
    public static WeatherField field(final Level level) {
        if (level.isClientSide())
            return TvClientState.weather(level.dimension().location());
        if (!enabled())
            return null;
        return SERVER.computeIfAbsent(level, l -> {
            final TerrainModel m = TerraWorlds.model((ServerLevel) l);
            return Optional.ofNullable(m == null ? null : new WeatherField(m.s));
        }).orElse(null);
    }

    /** 0..1 rain intensity at a column, using the level's global weather as the season. */
    public static float rainAt(final Level level, final WeatherField f, final int x, final int z) {
        return f.rain(x, z, level.getGameTime(), dev.soulvoid.terravasta.weather.LocalWeather.globalRain(level), dev.soulvoid.terravasta.weather.LocalWeather.globalThunder(level), Config.showers());
    }

    /** Replacement for Level#isRainingAt. */
    public static boolean isRainingAt(final Level level, final WeatherField f, final BlockPos pos) {
        if (rainAt(level, f, pos.getX(), pos.getZ()) < 0.3f)
            return false;
        if (!level.canSeeSky(pos))
            return false;
        if (level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos).getY() > pos.getY())
            return false;
        return dev.soulvoid.terravasta.Mc.precipitation(level.getBiome(pos).value(), pos, level) == net.minecraft.world.level.biome.Biome.Precipitation.RAIN;
    }

    private LocalWeather() {}
}
