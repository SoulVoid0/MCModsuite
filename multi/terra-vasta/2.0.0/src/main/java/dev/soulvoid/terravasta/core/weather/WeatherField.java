package dev.soulvoid.terravasta.core.weather;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * Local weather: a cloud coverage field that drifts with the wind, thicker where the climate is wet and thin over the
 * deserts, with storms on tropical afternoons. Rain falls only under thick cloud, so it rains in one valley while the
 * next one is dry. The same function runs on the server (where it rains: fire, farmland, lightning, cauldrons) and on
 * the client (clouds, rain curtains, rain around the player). It needs the seed and the weather clock, which the server
 * keeps ({@code weather.WeatherClock}): when that stands still, so do the clouds.
 *
 * <p>Mirrored in {@code weather.glsl}.
 */
public final class WeatherField {

    /** Wind speed in blocks per tick. */
    public static final double WIND_SPEED = 0.12;
    /** The climate is looked up on a grid this wide (2^14) and blended between its points. */
    public static final int GRID_SHIFT = 14, GRID = 1 << GRID_SHIFT;

    private final int s;
    private final double windX, windZ;
    // nullable: worlds without climate zones
    private final TerrainModel model;
    private final Map<Long, float[]> climate = new ConcurrentHashMap<>();
    private static final float[] MILD = {0f, 0f, 1f};

    public WeatherField(final int terrainSeed) {
        this(terrainSeed, null);
    }

    public WeatherField(final TerrainModel m) {
        this(m.s, m.planet() == null ? null : m);
    }

    private WeatherField(final int terrainSeed, final TerrainModel m) {
        this.model = m;
        this.s = sub(terrainSeed, 500);
        final double angle = (hash(s) & 0xffff) / 65536.0 * Math.PI * 2.0;
        this.windX = Math.cos(angle) * WIND_SPEED;
        this.windZ = Math.sin(angle) * WIND_SPEED;
    }

    public int seed() { return s; }
    public double windX() { return windX; }
    public double windZ() { return windZ; }

    // ---- climate

    /** What the climate at grid point (gx, gz) does to the clouds: {always, more in the afternoon, how warm (for thunder)}. */
    private float[] climate(final int gx, final int gz) {
        if (model == null)
            return MILD;
        final long k = (long) gx << 32 | gz & 0xffffffffL;
        float[] c = climate.get(k);
        if (c == null) {
            if (climate.size() > 8192)
                climate.clear();
            final Column col = model.farColumn(gx << GRID_SHIFT, gz << GRID_SHIFT, GRID);
            climate.put(k, c = climate(col.rain, col.tempC));
        }
        return c;
    }

    static float[] climate(final float rain, final float tempC) {
        float base = lerp(-0.42f, 0.03f, (float) Math.sqrt(clamp((rain - 60f) / 1000f, 0f, 1f)));
        if (tempC < -4f)
            base = Math.max(base, -0.14f); // little falls near the poles, but the sky is seldom clear
        return new float[] {base, 0.12f * smoothstep(17f, 26f, tempC) * smoothstep(600f, 1700f, rain), smoothstep(3f, 15f, tempC)};
    }

    /** -1 in the small hours .. 1 in the middle of the afternoon. The clock runs with the time of day. */
    public static float afternoon(final double clock) {
        final double t = clock - Math.floor(clock / 24000.0) * 24000.0;
        return (float) Math.cos((t - 9500.0) / 24000.0 * Math.PI * 2.0);
    }

    /** How much more cloud than on average the climate gives at grid point (gx, gz) now. */
    public float bias(final int gx, final int gz, final float afternoon) {
        final float[] c = climate(gx, gz);
        return c[0] + c[1] * afternoon;
    }

    private float bias(final int x, final int z, final double clock) {
        if (model == null)
            return 0f;
        final int gx = x >> GRID_SHIFT, gz = z >> GRID_SHIFT;
        final float a = afternoon(clock), fx = (x & GRID - 1) / (float) GRID, fz = (z & GRID - 1) / (float) GRID;
        return lerp(lerp(bias(gx, gz, a), bias(gx + 1, gz, a), fx), lerp(bias(gx, gz + 1, a), bias(gx + 1, gz + 1, a), fx), fz);
    }

    private float warm(final int x, final int z) {
        return climate(x + GRID / 2 >> GRID_SHIFT, z + GRID / 2 >> GRID_SHIFT)[2];
    }

    // ---- the field

    /** Coverage around [-1, 1] at block (x, z) when the weather clock shows {@code clock}. */
    public float coverage(final int x, final int z, final double clock) {
        final double ox = windX * clock, oz = windZ * clock;
        final float big = fbmShifted(sub(s, 1), x, z, ox, oz, 14336, 3, 0.5f);
        final float cells = fbmShifted(sub(s, 2), x, z, ox * 1.6, oz * 1.6, 3584, 3, 0.55f);
        return big * 0.75f + cells * 0.45f + bias(x, z, clock);
    }

    /** fbm at (x - ox, z - oz) split exactly into integer + fraction. */
    private static float fbmShifted(final int seed, final int x, final int z, final double ox, final double oz,
                                    final int period, final int octaves, final float gain) {
        final double cx = Math.ceil(ox), cz = Math.ceil(oz);
        // x - ox = (x - cx) + (cx - ox), with cx - ox in [0, 1)
        return fbm(seed, x - (int) cx, (float) (cx - ox), z - (int) cz, (float) (cz - oz), period, octaves, gain);
    }

    /** Coverage threshold for the current global weather ({@code /weather}): lower = more clouds. */
    public static float cloudThreshold(final float rain, final float thunder) {
        return lerp(lerp(0.02f, -0.18f, rain), -0.32f, thunder);
    }

    /** Coverage above which rain falls. Rain of its own, as the climate has it, only when {@code showers} is set. */
    public static float rainThreshold(final float rain, final float thunder, final boolean showers) {
        return lerp(lerp(showers ? 0.24f : 9f, 0.08f, rain), -0.02f, thunder);
    }

    /** 0..1 cloud density at a column. */
    public float cloud(final int x, final int z, final double clock, final float rain, final float thunder) {
        final float th = cloudThreshold(rain, thunder);
        return smoothstep(th - 0.1f, th + 0.35f, coverage(x, z, clock));
    }

    /** 0..1 rain intensity at a column. */
    public float rain(final int x, final int z, final double clock, final float rain, final float thunder, final boolean showers) {
        final float th = rainThreshold(rain, thunder, showers);
        if (th > 2f)
            return 0f;
        return smoothstep(th, th + 0.12f, coverage(x, z, clock));
    }

    /** 0..1 how much of a thunderstorm it is at a column: the heart of the thickest clouds, where it is warm. */
    public float storm(final int x, final int z, final double clock, final float rain, final float thunder, final boolean showers) {
        final float th = rainThreshold(rain, thunder, showers);
        if (th > 2f)
            return 0f;
        final float cov = coverage(x, z, clock);
        return Math.max(smoothstep(th + 0.1f, th + 0.2f, cov) * warm(x, z), thunder * smoothstep(th, th + 0.12f, cov));
    }


}
