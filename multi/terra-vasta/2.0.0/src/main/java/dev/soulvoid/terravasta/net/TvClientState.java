package dev.soulvoid.terravasta.net;


import net.minecraft.resources.ResourceLocation;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.weather.WeatherField;

/** What the client knows about the Terra Vasta dimension it is in. Plain data, safe to load on servers. */
public final class TvClientState {

    private static volatile ResourceLocation dimension;
    private static volatile TerrainModel model;
    private static volatile WeatherField weather;
    private static volatile boolean localWeather;
    private static volatile int version;

    public static void accept(final WorldInfo info) {
        dimension = info.dimension();
        if (info.terraVasta()) {
            model = TerrainModel.get(info.seed(), info.settings());
            weather = new WeatherField(model);
            localWeather = info.localWeather();
        } else {
            model = null;
            weather = null;
            localWeather = false;
        }
        version++;
    }

    public static void clear() {
        clock = null;
        dimension = null;
        model = null;
        weather = null;
        localWeather = false;
        version++;
    }

    /** Terrain model for the given client dimension, or null when it is not a (shared) Terra Vasta dimension. */
    // nullable
    public static TerrainModel model(final ResourceLocation dim) {
        return dim.equals(dimension) ? model : null;
    }

    // nullable
    public static WeatherField weather(final ResourceLocation dim) {
        return localWeather && dim.equals(dimension) ? weather : null;
    }

    private static volatile WeatherPayload clock;

    public static void accept(final WeatherPayload p) {
        clock = p;
    }

    /** The weather clock when the time of day is {@code day}: what the server last said, and the time since. */
    public static long clock(final long day) {
        final WeatherPayload p = clock;
        return p == null || !p.dimension().equals(dimension) ? day : p.clock() + dev.soulvoid.terravasta.weather.WeatherClock.passed(p.day(), day);
    }

    public static int version() {
        return version;
    }

    private TvClientState() {}
}
