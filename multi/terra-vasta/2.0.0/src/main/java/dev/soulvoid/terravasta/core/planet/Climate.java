package dev.soulvoid.terravasta.core.planet;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

/**
 * Climate of a planet column, after the five main groups of the Köppen classification:
 * <ul>
 * <li>tropical: warm all year (mean above ~22 °C), wet (rainforest) or with a dry season (savanna);</li>
 * <li>dry: less rain than the warmth evaporates (deserts, steppes), under the subtropical highs, deep inland and in
 * rain shadows;</li>
 * <li>temperate: mild (mean ~7..22 °C) near the sea and in the warmer middle latitudes;</li>
 * <li>continental: cold winters (mean ~-6..7 °C, or colder inland), the taiga belt;</li>
 * <li>polar: never warm (mean below ~-6 °C), near the poles and high in the mountains.</li>
 * </ul>
 * The mean temperature falls from the equator to the poles and with height (6.5 °C per 1000 blocks); the rain
 * follows the planet's wind belts (wet equator, dry subtropics, wet westerlies, dry poles), less inland, less behind
 * mountains. The zone then picks one of vanilla's temperature bands and the rain one of its humidity bands, so the
 * biome source (vanilla, Biomes O' Plenty, anything) puts fitting biomes in each zone.
 */
public final class Climate {

    public static final int TROPICAL = 0, DRY = 1, TEMPERATE = 2, CONTINENTAL = 3, POLAR = 4;
    public static final String[] NAMES = {"tropical", "dry", "temperate", "continental", "polar"};

    /** Results; mutable, reused per thread. */
    public static final class Out {
        public int zone;
        /** Mean annual temperature (°C) and rain (mm a year). */
        public float tempC, rain;
        /** 0..1 how continental (seasonal) the climate is. */
        public float season;
        /** Vanilla multi-noise temperature and humidity parameters. */
        public float tParam, hParam;
    }

    // vanilla's temperature bands (edges -0.45, -0.15, 0.2, 0.55) and humidity bands (-0.35, -0.1, 0.1, 0.3)
    private static final float[] T_LO = {-1f, -0.45f, -0.15f, 0.2f, 0.55f}, T_HI = {-0.45f, -0.15f, 0.2f, 0.55f, 1f};
    private static final float[] H_EDGE = {-1f, -0.35f, -0.1f, 0.1f, 0.3f, 1f};

    /**
     * @param inland    continent field (0 coast .. ~1.25 heart of a continent; negative at sea)
     * @param elevation blocks above sea level
     * @param shadow    rain shadow 0..1, windward wetting 0..1 and sea upwind 0..1 ({@link Planet#rainShadow})
     */
    public static void compute(final Planet p, final int x, final int z, final float inland, final float elevation, final float[] shadow,
                               final Out o) {
        compute(p, x, z, inland, elevation, shadow, 0f, 1f, o);
    }

    /**
     * As above; what grows here (the vanilla parameters) goes by a climate {@code warmer} °C warmer and {@code wetter} times
     * as wet. Varied from grove to grove, one kind of country runs into the next over a long way instead of along a line.
     */
    public static void compute(final Planet p, final int x, final int z, final float inland, final float elevation, final float[] shadow,
                               final float warmer, final float wetter, final Out o) {
        final float lat = Math.min(1.2f, p.latitude(z));
        final int s = sub(p.seed, 400);
        // regional wobble so zone borders are not straight lines
        final float wob = fbm(sub(s, 1), x, 0f, z, 0f, Math.round(98_304 * p.scale), 3, 0.5f);
        float t = 27f - 52f * (float) Math.pow(lat, 1.8) + 5f * wob;
        t -= 6.5f * Math.max(0f, elevation) / 1000f;
        final float sea = inland < 0f ? 1f : 1f - smoothstep(0f, 0.5f, inland);
        final float season = (1f - sea) * smoothstep(0.15f, 0.55f, lat) * (0.6f + 0.4f * smoothstep(0.2f, 1f, inland));
        t -= 4f * season * smoothstep(0.3f, 0.7f, lat); // cold continental winters pull the mean down
        // rain: the wind belts
        float rain = 2400f * (float) Math.exp(-sq(lat / 0.16f)) + 1100f * (float) Math.exp(-sq((lat - 0.5f) / 0.18f)) + 300f;
        // subtropical highs: the desert belts, weaker on coasts the wind blows onto from the sea
        rain *= 1f - 0.72f * (float) Math.exp(-sq((lat - 0.28f) / 0.085f)) * (1f - 0.6f * shadow[2]);
        rain *= 1f - 0.6f * smoothstep(0.75f, 0.98f, lat);
        if (inland > 0f)
            rain *= 1f - 0.45f * smoothstep(0.2f, 1.2f, inland);
        rain *= 1f - 0.8f * shadow[0];
        rain *= 1f + 0.5f * shadow[1];
        if (inland > 0f)
            rain *= 0.75f + 0.5f * shadow[2]; // moist winds off the sea (wet east coasts in the trades, west coasts in the westerlies)
        rain *= 0.75f + 0.5f * (fbm(sub(s, 2), x, 0f, z, 0f, 65_536, 3, 0.5f) * 0.5f + 0.5f);
        rain = Math.max(30f, rain);

        o.zone = zone(t, rain, season);
        o.tempC = t;
        o.rain = rain;
        o.season = season;
        grows(t + warmer, rain * wetter, season, o);
    }

    /** Below this mean (°C) it never gets warm: snow stays on the ground and water on the surface is frozen. */
    public static float frost(final float season) {
        return -6f - 6f * season; // seasonal interiors keep warm summers (taiga) down to a colder mean
    }

    private static int zone(final float t, final float rain, final float season) {
        if (t < frost(season))
            return POLAR;
        if (rain < 20f * t + 140f)
            return DRY;
        if (t >= 22f)
            return TROPICAL;
        return t < 2f || t < 9f && season > 0.45f ? CONTINENTAL : TEMPERATE;
    }

    private static void grows(final float t, final float rain, final float season, final Out o) {
        final int zone = zone(t, rain, season);

        // vanilla parameters: the zone's band, placed in it by the temperature; humidity band from the rain
        final int band;
        final float bt;
        switch (zone) {
            case POLAR -> { band = 0; bt = smoothstep(-30f, -6f, t); }
            case CONTINENTAL -> { band = 1; bt = smoothstep(-6f, 9f, t); }
            case TEMPERATE -> { band = 2; bt = smoothstep(2f, 22f, t); }
            case TROPICAL -> { band = 3; bt = smoothstep(22f, 30f, t); }
            default -> { // dry: hot deserts in band 4; cold steppes and deserts take the cool bands' dry end
                band = t >= 16f ? 4 : t >= 4f ? 2 : 1;
                bt = 0.5f;
            }
        }
        final float pad = 0.03f;
        o.tParam = lerp(T_LO[band] + pad, T_HI[band] - pad, bt);
        final float hRain;
        if (zone == DRY)
            hRain = lerp(-0.95f, -0.4f, smoothstep(30f, 20f * t + 140f, rain));
        else if (zone == TROPICAL)
            // savannas (band 3, humidity low) where the dry season is long, jungles where it rains all year
            hRain = lerp(-0.6f, 0.9f, smoothstep(900f, 2200f, rain));
        else
            hRain = lerp(-0.45f, 0.9f, smoothstep(250f, 1600f, rain));
        o.hParam = clamp(hRain, H_EDGE[0], H_EDGE[5]);
    }

    private static float sq(final float v) {
        return v * v;
    }

    private Climate() {}
}
