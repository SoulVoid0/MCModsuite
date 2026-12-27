package dev.soulvoid.terravasta.weather;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ServerLevelData;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.mixin.LevelWeatherAccess;
import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/** Where it rains, for both sides. */
public final class LocalWeather {

    private static final Map<Level, Optional<WeatherField>> SERVER = Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean pmweather;

    /** Client side: rain and thunder strength come from the local field at the camera (set by the client weather tick). */
    public static volatile boolean clientOverride;
    public static volatile it.unimi.dsi.fastutil.floats.Float2FloatFunction clientRain, clientThunder;

    public static float globalRain(final Level level) {
        return ((LevelWeatherAccess) level).terravasta$rainLevel();
    }

    public static float globalThunder(final Level level) {
        return ((LevelWeatherAccess) level).terravasta$thunderLevel();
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
        if (!enabled() || !(level instanceof ServerLevel))
            return null;
        return SERVER.computeIfAbsent(level, l -> {
            final TerrainModel m = TerraWorlds.model((ServerLevel) l);
            return Optional.ofNullable(m == null ? null : new WeatherField(m));
        }).orElse(null);
    }

    /** The climate alone makes the weather here; vanilla's dice are not rolled. ({@code /weather} still works.) */
    public static boolean ownCycle(final Level level) {
        return Config.showers() && field(level) != null;
    }

    /** The weather clock of a level with a field of its own. */
    public static double clock(final Level level) {
        if (level.isClientSide())
            return TvClientState.clock(level.getDayTime());
        final WeatherClock c = WeatherClock.of((ServerLevel) level);
        return c == null ? level.getDayTime() : c.clock();
    }

    /** 0..1 rain intensity at a column, on top of what {@code /weather} says for the whole level. */
    public static float rainAt(final Level level, final WeatherField f, final int x, final int z) {
        return f.rain(x, z, clock(level), globalRain(level), globalThunder(level), Config.showers());
    }

    public static float stormAt(final Level level, final WeatherField f, final int x, final int z) {
        return f.storm(x, z, clock(level), globalRain(level), globalThunder(level), Config.showers());
    }

    public static float cloudAt(final Level level, final WeatherField f, final int x, final int z) {
        return f.cloud(x, z, clock(level), globalRain(level), globalThunder(level));
    }

    // ---- server: for code that asks whether it rains without saying where

    private record Felt(long time, boolean rain, boolean thunder) {}

    private static final Map<Level, Felt> FELT = Collections.synchronizedMap(new WeakHashMap<>());

    private static Felt felt(final ServerLevel level, final WeatherField f) {
        final Felt old = FELT.get(level);
        final long now = level.getGameTime();
        if (old != null && now - old.time < 20 && now >= old.time)
            return old;
        boolean rain = globalRain(level) > 0.2f, thunder = globalThunder(level) > 0.9f;
        for (final ServerPlayer p : level.players()) {
            rain |= rainAt(level, f, p.getBlockX(), p.getBlockZ()) > 0.3f;
            thunder |= stormAt(level, f, p.getBlockX(), p.getBlockZ()) > 0.5f;
        }
        final Felt n = new Felt(now, rain, thunder);
        FELT.put(level, n);
        return n;
    }

    /** Whether any player stands in the rain (everything that lives is near one). */
    public static boolean anyRain(final ServerLevel level, final WeatherField f) {
        return felt(level, f).rain;
    }

    public static boolean anyThunder(final ServerLevel level, final WeatherField f) {
        return felt(level, f).thunder;
    }

    /** Weather asked for with a command ends after its time, measured on the weather clock. */
    static void expire(final ServerLevel level, final long passed) {
        if (!ownCycle(level) || !(level.getLevelData() instanceof ServerLevelData d) || !d.isRaining() && !d.isThundering())
            return;
        final int rain = (int) Math.max(0, d.getRainTime() - passed), thunder = (int) Math.max(0, d.getThunderTime() - passed);
        d.setRainTime(rain);
        d.setThunderTime(thunder);
        if (rain == 0)
            d.setRaining(false);
        if (thunder == 0 || rain == 0)
            d.setThundering(false);
    }

    /** Replacement for Level#isRainingAt. */
    public static boolean isRainingAt(final Level level, final WeatherField f, final BlockPos pos) {
        if (rainAt(level, f, pos.getX(), pos.getZ()) < 0.3f)
            return false;
        if (!level.canSeeSky(pos))
            return false;
        if (level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos).getY() > pos.getY())
            return false;
        return dev.soulvoid.terravasta.worldgen.Sky.falls(level, level.getBiome(pos).value(), pos) == net.minecraft.world.level.biome.Biome.Precipitation.RAIN;
    }

    private LocalWeather() {}
}
