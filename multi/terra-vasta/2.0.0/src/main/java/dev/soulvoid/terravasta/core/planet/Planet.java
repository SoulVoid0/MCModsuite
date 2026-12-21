package dev.soulvoid.terravasta.core.planet;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.soulvoid.terravasta.core.noise.Noise;

/**
 * A Terra Vasta planet (world shape 3) that fills the world: the equator at z = 0, the poles at z = +-{@link #half}
 * (the world's horizontal limit) and the same extent east to west. Continents, plates, climate belts and river spacing
 * scale with that size; landforms (mountain detail, rivers' channels, cities) keep their block sizes. Holds the
 * seed's continents and plates and the slow climate fields. Pure function of seed and size; one shared instance per
 * pair; thread safe.
 */
public final class Planet {

    private static final Map<Long, Planet> PLANETS = new ConcurrentHashMap<>();

    /** The planet of a seed whose poles lie {@code half} blocks from the equator. */
    public static Planet get(final int seed, final int half) {
        return PLANETS.computeIfAbsent((long) seed << 32 | (half & 0xffffffffL), k -> new Planet(seed, half));
    }

    public final int seed;
    /** Distance from the equator to each pole, and half the east-west extent (blocks). */
    public final int half;
    /** Linear size against the 2.0.0 planet (4,000,000 x 2,000,000): continents, plates and climate belts scale by it. */
    public final float scale;
    /** Square root of {@link #scale}: mountain belt widths and how far rain shadows reach. */
    public final float geo;
    /** River network node spacing (blocks): grows with the planet so each continent keeps a bounded node count. */
    public final int riverCell;
    public final Continents continents;
    public final Plates plates;
    public final Regions regions;
    private final ThreadLocal<Lattice> lattice = ThreadLocal.withInitial(Lattice::new);

    private Planet(final int seed, final int half) {
        this.seed = seed;
        this.half = half;
        this.scale = Math.max(0.25f, half / 1_414_214f);
        this.geo = (float) Math.sqrt(scale);
        this.riverCell = Math.max(4096, Math.round(4096f * scale / 2f / 1024f) * 1024);
        this.continents = new Continents(seed, half, scale);
        this.plates = new Plates(seed, continents, half, scale);
        this.regions = new Regions(seed, this);
    }

    /** Random 0..1 for (a, b, k). */
    static float rnd(final int seed, final int a, final int b, final int k) {
        return (Noise.hash2(sub(seed, k), a, b) >>> 8) * 0x1.0p-24f;
    }

    /** 0 at the equator, 1 at a pole (more beyond). */
    public float latitude(final int z) {
        return Math.abs(z) / (float) half;
    }

    // ------------------------------------------------------------------ climate lattice

    /** Lattice spacing of the slow climate fields (blocks). */
    static final int LAT_CELL = 512;

    private static final class Lattice {
        static final int BITS = 10;
        final long[] keys = new long[1 << BITS];
        final float[] shadow = new float[1 << BITS], wet = new float[1 << BITS], marine = new float[1 << BITS];
        final boolean[] valid = new boolean[1 << BITS];
        final Plates.Hit hit = new Plates.Hit();
        final float[] tmp = new float[3];
    }

    /**
     * Rain shadow (0 = none .. 1 = full) and windward wetting (0..1) at (x, z), from the mountains upwind: trade winds
     * from the east in the tropics, westerlies in the middle latitudes, polar easterlies near the poles. Bilinear over
     * a {@link #LAT_CELL} lattice. {@code out[2]}: 0..1 how much open sea lies upwind (moist air off the ocean).
     */
    public void rainShadow(final int x, final int z, final float[] out) {
        final int gx = Math.floorDiv(x, LAT_CELL), gz = Math.floorDiv(z, LAT_CELL);
        final float fx = (x - gx * LAT_CELL) / (float) LAT_CELL, fz = (z - gz * LAT_CELL) / (float) LAT_CELL;
        final Lattice L = lattice.get();
        float sh = 0f, we = 0f, ma = 0f;
        for (int k = 0; k < 4; k++) {
            final int nx = gx + (k & 1), nz = gz + (k >> 1);
            final float w = ((k & 1) == 1 ? fx : 1f - fx) * ((k >> 1) == 1 ? fz : 1f - fz);
            final long key = ((long) nx << 32) ^ (nz & 0xffffffffL);
            final int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> (64 - Lattice.BITS));
            if (!L.valid[slot] || L.keys[slot] != key) {
                node(nx * LAT_CELL, nz * LAT_CELL, L.hit, L.tmp);
                L.shadow[slot] = L.tmp[0];
                L.wet[slot] = L.tmp[1];
                L.marine[slot] = L.tmp[2];
                L.keys[slot] = key;
                L.valid[slot] = true;
            }
            sh += w * L.shadow[slot];
            we += w * L.wet[slot];
            ma += w * L.marine[slot];
        }
        out[0] = sh;
        out[1] = we;
        out[2] = ma;
    }

    /** {@link #rainShadow} evaluated exactly at (x, z), without the lattice (for coarse one-off samples). */
    public void rainShadowAt(final int x, final int z, final float[] out) {
        node(x, z, new Plates.Hit(), out);
    }

    private void node(final int x, final int z, final Plates.Hit hit, final float[] out) {
        final float lat = latitude(z);
        // wind blows from upwind; trade easterlies come from +x, westerlies from -x
        final float dir = lat < 0.33f || lat > 0.68f ? 1f : -1f;
        float upMax = 0f;
        final float here = macroRelief(x, z, hit);
        for (final int d0 : UP_RELIEF) {
            final float d = d0 * geo;
            upMax = Math.max(upMax, macroRelief(x + (int) (dir * d), z, hit) * (1f - d0 / 400_000f));
        }
        out[0] = smoothstep(0.2f, 0.85f, upMax - here * 0.6f);
        out[1] = smoothstep(0.08f, 0.55f, here) * (1f - out[0]);
        float sea = 0f;
        for (final int d : UP_SEA)
            if (continents.value(x + (int) (dir * d * geo), z, null) < 0f)
                sea += 0.25f;
        out[2] = sea;
    }

    private static final int[] UP_RELIEF = {25_000, 60_000, 120_000, 220_000}, UP_SEA = {15_000, 45_000, 100_000, 180_000};

    /** Rough height 0..~1.5 of the fault-built mountains at (x, z) (no small detail), for rain shadows. */
    public float macroRelief(final int x, final int z, final Plates.Hit h) {
        if (continents.value(x, z, null) < 0f)
            return 0f;
        plates.query(x, z, h);
        return Faults.envelope(h, geo);
    }
}
