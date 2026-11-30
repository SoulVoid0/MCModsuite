package dev.soulvoid.terravasta.net;

import javax.annotation.Nullable;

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

    static void accept(final WorldInfo info) {
        dimension = info.dimension();
        if (info.terraVasta()) {
            model = TerrainModel.get(info.seed(), info.settings());
            weather = new WeatherField(model.s);
            localWeather = info.localWeather();
        } else {
            model = null;
            weather = null;
            localWeather = false;
        }
        version++;
    }

    public static void clear() {
        dimension = null;
        model = null;
        weather = null;
        localWeather = false;
        version++;
    }

    /** Terrain model for the given client dimension, or null when it is not a (shared) Terra Vasta dimension. */
    @Nullable
    public static TerrainModel model(final ResourceLocation dim) {
        return dim.equals(dimension) ? model : null;
    }

    @Nullable
    public static WeatherField weather(final ResourceLocation dim) {
        return localWeather && dim.equals(dimension) ? weather : null;
    }

    public static int version() {
        return version;
    }

    private TvClientState() {}
}
