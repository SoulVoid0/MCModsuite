package dev.soulvoid.terravasta.core.planet;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

/**
 * The great landscapes of a planet's land: warped cells some tens of kilometres across, each with a character of its
 * own. Neighbours of the same kind run together, so some regions are far wider than one cell.
 * <ul>
 * <li>{@link #ROLLING}: hills and downs, the ordinary country;</li>
 * <li>{@link #PLAINS}: wide flat grassland like the middle of North America, mostly inland;</li>
 * <li>{@link #HIGHLANDS}: long rounded ridges with broad valleys, like the Appalachians or Scotland;</li>
 * <li>{@link #FJORDS}: high ground cut by deep, steep-sided valleys, flooded by the sea near the coast, like Norway;
 * mostly on the coasts of the cooler latitudes;</li>
 * <li>{@link #TABLELAND}: stepped plateaus, mesas and canyons, mostly in the dry belts.</li>
 * </ul>
 * Pure function of the seed; thread safe.
 */
public final class Regions {

    public static final int ROLLING = 0, PLAINS = 1, HIGHLANDS = 2, FJORDS = 3, TABLELAND = 4, KINDS = 5;
    public static final String[] NAMES = {"rolling hills", "plains", "highlands", "fjords", "tableland"};

    /** Results for one column; mutable, reused. */
    public static final class Out {
        /** Share of each kind of region here; they add up to 1. */
        public final float[] w = new float[KINDS];
        /** The kind with the largest share. */
        public int main;
        private final long[] key = new long[64];
        private final byte[] kind = new byte[64];
    }

    private final int s, cell, warpP;
    private final float warpA, blend;
    private final Planet planet;

    Regions(final int seed, final Planet planet) {
        this.s = sub(seed, 800);
        this.planet = planet;
        cell = Math.round(30_000f * (float) Math.sqrt(planet.geo));
        warpP = Math.max(4096, cell / 2);
        warpA = 0.22f * cell;
        blend = 0.085f * cell;
    }

    /** Fills {@code o} for block (x, z). */
    public void apply(final int x, final int z, final Out o) {
        final float wx = fbm(sub(s, 1), x, 0f, z, 0f, warpP, 3, 0.5f) * warpA, wz = fbm(sub(s, 2), x, 0f, z, 0f, warpP, 3, 0.5f) * warpA;
        final int ix = x + (int) Math.floor(wx), iz = z + (int) Math.floor(wz);
        final int gx = Math.floorDiv(ix, cell), gz = Math.floorDiv(iz, cell);
        final float qx = ix - gx * cell, qz = iz - gz * cell;
        final float[] d = D.get();
        float d1 = Float.MAX_VALUE;
        for (int k = 0; k < 9; k++) {
            final float dx = qx - px(gx, gz, k), dz = qz - pz(gx, gz, k);
            d[k] = (float) Math.sqrt(dx * dx + dz * dz);
            d1 = Math.min(d1, d[k]);
        }
        java.util.Arrays.fill(o.w, 0f);
        float sum = 0f;
        for (int k = 0; k < 9; k++) {
            final float w = 1f - smoothstep(0f, blend, d[k] - d1);
            if (w <= 0f)
                continue;
            o.w[kind(gx + k % 3 - 1, gz + k / 3 - 1, o)] += w;
            sum += w;
        }
        o.main = 0;
        for (int k = 0; k < KINDS; k++) {
            o.w[k] /= sum;
            if (o.w[k] > o.w[o.main])
                o.main = k;
        }
    }

    private static final ThreadLocal<float[]> D = ThreadLocal.withInitial(() -> new float[9]);

    private float px(final int gx, final int gz, final int k) {
        final int ax = k % 3 - 1, az = k / 3 - 1;
        return (ax + 0.2f + 0.6f * Planet.rnd(s, gx + ax, gz + az, 11)) * cell;
    }

    private float pz(final int gx, final int gz, final int k) {
        final int ax = k % 3 - 1, az = k / 3 - 1;
        return (az + 0.2f + 0.6f * Planet.rnd(s, gx + ax, gz + az, 12)) * cell;
    }

    /** The kind of cell (cx, cz), by its latitude and how far inland it lies (cached: the coast is slow to find). */
    private int kind(final int cx, final int cz, final Out o) {
        final long key = ((long) cx << 32 ^ cz & 0xffffffffL) + 1;
        final int slot = (int) (key * 0x9E3779B97F4A7C15L >>> 58);
        if (o.key[slot] == key)
            return o.kind[slot];
        final int x = (int) ((cx + 0.2f + 0.6f * Planet.rnd(s, cx, cz, 11)) * cell), z = (int) ((cz + 0.2f + 0.6f * Planet.rnd(s, cx, cz, 12)) * cell);
        final float lat = planet.latitude(z);
        // blocks from the coast, roughly
        final float coast = planet.continents.value(x, z, null) * 200_000f * planet.scale;
        final float in = smoothstep(30_000f, 160_000f, coast), cool = smoothstep(0.36f, 0.46f, lat);
        final float dry = smoothstep(0.12f, 0.2f, lat) * (1f - smoothstep(0.36f, 0.44f, lat));
        // plains gather in belts hundreds of kilometres long, mountains in the country between them
        final float belt = smoothstep(-0.12f, 0.3f, fbm(sub(s, 3), x, 0f, z, 0f, 7 * cell, 2, 0.5f));
        final float[] p = {0.24f, lerp(0.07f, 0.35f + 0.6f * in, belt), lerp(0.21f, 0.07f, belt),
            lerp(0.08f, 0.14f + 0.36f * (1f - in), cool) * lerp(1.3f, 0.35f, belt), (0.05f + 0.25f * dry) * lerp(1.1f, 0.7f, belt)};
        float r = Planet.rnd(s, cx, cz, 13) * (p[0] + p[1] + p[2] + p[3] + p[4]);
        int k = 0;
        while (k < KINDS - 1 && r >= p[k])
            r -= p[k++];
        o.key[slot] = key;
        o.kind[slot] = (byte) k;
        return k;
    }
}
