package dev.soulvoid.terravasta.weather;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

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

    public static void init() {
        pmweather = ModList.get().isLoaded("pmweather");
    }

    /** Local weather is on (config) and no weather mod owns the weather. */
    public static boolean enabled() {
        return Config.localWeather() && !pmweather;
    }

    @Nullable
    public static WeatherField field(final Level level) {
        if (level.isClientSide)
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
        return f.rain(x, z, level.getGameTime(), level.rainLevel, level.thunderLevel, Config.showers());
    }

    /** Replacement for Level#isRainingAt. */
    public static boolean isRainingAt(final Level level, final WeatherField f, final BlockPos pos) {
        if (rainAt(level, f, pos.getX(), pos.getZ()) < 0.3f)
            return false;
        if (!level.canSeeSky(pos))
            return false;
        if (level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos).getY() > pos.getY())
            return false;
        return level.getBiome(pos).value().getPrecipitationAt(pos) == net.minecraft.world.level.biome.Biome.Precipitation.RAIN;
    }

    private LocalWeather() {}
}
