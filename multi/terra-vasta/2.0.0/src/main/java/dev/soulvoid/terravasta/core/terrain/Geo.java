package dev.soulvoid.terravasta.core.terrain;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.soulvoid.terravasta.core.planet.Climate;

/**
 * Where on the planet a place is and what that makes of its climate: how far north, on which side of the world, how warm
 * and how wet, at any height. Planet worlds have no biomes; the colour of the grass, snow and rain, and which animals live
 * somewhere all come from here, on the server and on the client alike. Smooth: looked up on a grid of 1024 blocks and
 * blended between its points. Any thread.
 */
public final class Geo {

    /** The sides of the world, by longitude. Animals and trees that live on one are not found on the others. */
    public static final int WEST = 0, MIDDLE = 1, EAST = 2;

    private static final int SHIFT = 10, CELL = 1 << SHIFT;

    /** The climate of a column. */
    public static final class At {
        /** Mean temperature (°C) at sea level, rain (mm a year), 0..1 how seasonal, height of the land in metres. */
        public float seaC, rain, season, metres;
        /** Mean temperature (°C) on the ground. */
        public float groundC;
    }

    private static final class Near {
        int gx = Integer.MIN_VALUE, gz;
        final float[][] n = new float[4][];
        final At at = new At();
    }

    private final TerrainModel model;
    private final int half, sea;
    private final float metre;
    private final Map<Long, float[]> nodes = new ConcurrentHashMap<>();
    private final ThreadLocal<Near> near = ThreadLocal.withInitial(Near::new);

    Geo(final TerrainModel model) {
        this.model = model;
        this.half = model.planet().half;
        this.sea = model.settings.seaLevel();
        this.metre = 8000f / Math.max(400f, model.settings.mountainHeight());
    }

    /** -1 at the north pole, 0 at the equator, 1 at the south pole. */
    public float latitude(final int z) {
        return z / (float) half;
    }

    public int side(final int x) {
        return x < -half / 3 ? WEST : x < half / 3 ? MIDDLE : EAST;
    }

    /** Height above the sea in metres (the world's tallest mountains stand for 8000). */
    public float metres(final double y) {
        return (float) (y - sea) * metre;
    }

    /** Reused by this thread. */
    public At at(final int x, final int z) {
        final Near c = near.get();
        final int gx = x >> SHIFT, gz = z >> SHIFT;
        if (c.gx != gx || c.gz != gz) {
            for (int i = 0; i < 4; i++)
                c.n[i] = node(gx + (i & 1), gz + (i >> 1));
            c.gx = gx;
            c.gz = gz;
        }
        final float fx = (x & CELL - 1) / (float) CELL, fz = (z & CELL - 1) / (float) CELL;
        final At a = c.at;
        a.seaC = blend(c.n, 0, fx, fz);
        a.rain = blend(c.n, 1, fx, fz);
        a.season = blend(c.n, 2, fx, fz);
        a.metres = blend(c.n, 3, fx, fz);
        a.groundC = a.seaC - 6.5f * Math.max(0f, a.metres) / 1000f;
        return a;
    }

    /** The climate of a column that is known already; for places far apart, where every one would need grid points of its own. */
    public At of(final Column c) {
        final At a = new At();
        a.seaC = c.seaC;
        a.rain = c.rain;
        a.season = c.season;
        a.metres = metres(c.height);
        a.groundC = a.seaC - 6.5f * Math.max(0f, a.metres) / 1000f;
        return a;
    }

    /** Mean temperature (°C) at a height. */
    public float celsius(final int x, final double y, final int z) {
        return at(x, z).seaC - 6.5f * Math.max(0f, metres(y)) / 1000f;
    }

    /** How many °C it is too warm for snow here; below 0 it snows. */
    public float thaw(final int x, final double y, final int z) {
        final At a = at(x, z);
        return a.seaC - 6.5f * Math.max(0f, metres(y)) / 1000f - Climate.frost(a.season);
    }

    private static float blend(final float[][] n, final int k, final float fx, final float fz) {
        final float a = n[0][k] + (n[1][k] - n[0][k]) * fx, b = n[2][k] + (n[3][k] - n[2][k]) * fx;
        return a + (b - a) * fz;
    }

    private float[] node(final int gx, final int gz) {
        final long k = (long) gx << 32 | gz & 0xffffffffL;
        float[] n = nodes.get(k);
        if (n == null) {
            if (nodes.size() > 65_536)
                nodes.clear();
            final Column c = model.farColumn(gx << SHIFT, gz << SHIFT, CELL); // the bare land: nothing built is laid out for it
            nodes.put(k, n = new float[] {c.seaC, c.rain, c.season, metres(c.height)});
        }
        return n;
    }
}
