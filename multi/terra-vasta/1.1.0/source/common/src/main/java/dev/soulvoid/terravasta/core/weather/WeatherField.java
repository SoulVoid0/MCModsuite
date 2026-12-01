package dev.soulvoid.terravasta.core.weather;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

/**
 * Local weather: a cloud coverage field that drifts with the wind. Rain falls only under thick cloud cells, so it
 * rains in one valley while the next one is dry. The same function runs on the server (where it rains: fire, farmland,
 * lightning, cauldrons) and on the client (clouds, rain curtains, rain around the player); it only needs the seed and
 * the game time, both of which clients have.
 *
 * <p>Mirrored in {@code tv_weather.glsl}.
 */
public final class WeatherField {

    /** Wind speed in blocks per tick. */
    public static final double WIND_SPEED = 0.12;

    private final int s;
    private final double windX, windZ;

    public WeatherField(final int terrainSeed) {
        this.s = sub(terrainSeed, 500);
        final double angle = (hash(s) & 0xffff) / 65536.0 * Math.PI * 2.0;
        this.windX = Math.cos(angle) * WIND_SPEED;
        this.windZ = Math.sin(angle) * WIND_SPEED;
    }

    public int seed() { return s; }
    public double windX() { return windX; }
    public double windZ() { return windZ; }

    /** Raw coverage around [-1, 1] at block (x, z) and game time. */
    public float coverage(final int x, final int z, final long gameTime) {
        final double ox = windX * gameTime, oz = windZ * gameTime;
        final float big = fbmShifted(sub(s, 1), x, z, ox, oz, 14336, 3, 0.5f);
        final float cells = fbmShifted(sub(s, 2), x, z, ox * 1.6, oz * 1.6, 3584, 3, 0.55f);
        return big * 0.75f + cells * 0.45f;
    }

    /** fbm at (x - ox, z - oz) split exactly into integer + fraction. */
    private static float fbmShifted(final int seed, final int x, final int z, final double ox, final double oz,
                                    final int period, final int octaves, final float gain) {
        final double cx = Math.ceil(ox), cz = Math.ceil(oz);
        // x - ox = (x - cx) + (cx - ox), with cx - ox in [0, 1)
        return fbm(seed, x - (int) cx, (float) (cx - ox), z - (int) cz, (float) (cz - oz), period, octaves, gain);
    }

    /** Coverage threshold for the current global weather: lower = more clouds. */
    public static float cloudThreshold(final float rain, final float thunder) {
        return lerp(lerp(0.02f, -0.18f, rain), -0.32f, thunder);
    }

    /** Coverage above which rain falls. clear weather still has a few showers when {@code showers} is set. */
    public static float rainThreshold(final float rain, final float thunder, final boolean showers) {
        return lerp(lerp(showers ? 0.58f : 9f, 0.08f, rain), -0.02f, thunder);
    }

    /** 0..1 cloud density at a column. */
    public float cloud(final int x, final int z, final long gameTime, final float rain, final float thunder) {
        final float th = cloudThreshold(rain, thunder);
        return smoothstep(th - 0.1f, th + 0.35f, coverage(x, z, gameTime));
    }

    /** 0..1 rain intensity at a column. */
    public float rain(final int x, final int z, final long gameTime, final float rain, final float thunder, final boolean showers) {
        final float th = rainThreshold(rain, thunder, showers);
        if (th > 2f)
            return 0f;
        return smoothstep(th, th + 0.12f, coverage(x, z, gameTime));
    }
}
