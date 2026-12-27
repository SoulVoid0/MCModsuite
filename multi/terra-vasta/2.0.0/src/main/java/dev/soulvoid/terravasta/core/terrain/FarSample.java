package dev.soulvoid.terravasta.core.terrain;

import dev.soulvoid.terravasta.core.noise.Noise;

/**
 * One far-terrain ring texture computed on the CPU from the terrain model, for planet worlds (shape 3) whose plates,
 * river networks and cities have no GLSL mirror. Writes the same texels ringgen.fsh writes: per cell the height, the
 * water surface, rock kind + weight, and an RGB colour with the temperature in alpha.
 */
public final class FarSample {

    public final int ox, oz, cell, tex;
    /** height, water, rock, built ground (0..1) per texel. */
    public final float[] h;
    /** r, g, b, temperature per texel. */
    public final byte[] c;

    public FarSample(final int ox, final int oz, final int cell, final int tex) {
        this.ox = ox;
        this.oz = oz;
        this.cell = cell;
        this.tex = tex;
        h = new float[tex * tex * 4];
        c = new byte[tex * tex * 4];
    }

    /** Whether row {@code j} can be copied from {@code prev} (same grid, shifted by whole cells). */
    public static boolean reusable(final FarSample prev, final int ox, final int oz, final int cell, final int tex) {
        return prev != null && prev.cell == cell && prev.tex == tex && Math.floorMod(ox - prev.ox, cell) == 0
            && Math.floorMod(oz - prev.oz, cell) == 0;
    }

    /** Fills rows {@code j0} (inclusive) to {@code j1} (exclusive), reusing texels of {@code prev} where it overlaps. */
    public void fill(final TerrainModel m, final FarSample prev, final int j0, final int j1) {
        final boolean reuse = reusable(prev, ox, oz, cell, tex);
        final int di = reuse ? (ox - prev.ox) / cell : 0, dj = reuse ? (oz - prev.oz) / cell : 0;
        final int sea = m.settings.seaLevel();
        final float[] rgb = new float[3], sky = new float[1];
        for (int j = j0; j < j1; j++)
            for (int i = 0; i < tex; i++) {
                final int t = (j * tex + i) * 4;
                if (reuse) {
                    final int pi = i + di, pj = j + dj;
                    if (pi >= 0 && pj >= 0 && pi < tex && pj < tex) {
                        final int s = (pj * tex + pi) * 4;
                        System.arraycopy(prev.h, s, h, t, 4);
                        System.arraycopy(prev.c, s, c, t, 4);
                        continue;
                    }
                }
                final Column col = m.farColumn(ox + i * cell + cell / 2, oz + j * cell + cell / 2, cell);
                final boolean lake = col.lakeLevel > col.height; // NaN: no lake or river water
                h[t] = col.height;
                // beyond the rings that draw trees and buildings (cells of 128+ blocks), a city rises as a grey skyline:
                // towers downtown, apartment blocks round them, low houses at the edge; a cell that is only partly city rises
                // and greys by its share, a little more than life size so no city gets lost between the samples
                float town = 1f;
                sky[0] = 0f;
                if (cell >= 128) {
                    town = Math.min(1f, 2.3f * (float) Math.pow(m.farCity(ox + i * cell + cell / 2, oz + j * cell + cell / 2, cell, col.continentId, sky), 0.8));
                    if (col.elevation < 0f) // a bay, or a river's mouth
                        town = 0f;
                    col.city = town > 0f ? 1 : 0;
                    // near by the blocks are not all as tall as each other: most are lower than the mean, a few far taller
                    final float r = (Noise.hash((ox / cell + i) * 0x27d4eb2d ^ (oz / cell + j) * 0x165667b1) & 255) / 255f;
                    h[t] += town * sky[0] * (cell > 512 ? 1f : 0.5f + 1.8f * r * r);
                }
                if (cell >= 128 && town == 0f && col.elevation >= 0f) { // towns are no bigger than such a cell: their share of it
                    final float share = m.farTown(ox + i * cell + cell / 2, oz + j * cell + cell / 2, cell, col.continentId);
                    if (share > 0f) {
                        town = Math.min(1f, 2.3f * (float) Math.pow(share, 0.8));
                        col.city = 1;
                    }
                }
                h[t + 1] = lake ? col.lakeLevel : sea;
                h[t + 2] = col.rock + Math.min(col.rockWeight, 0.99f);
                // built ground (city, farm, or the share of the cell a road takes): the far shader lays this texel's own
                // colour over the biome's by that much
                h[t + 3] = col.city != 0 ? town : col.farm != 0 ? 1f : 0f;
                color(col, lake, rgb);
                if (cell >= 128 && col.city != 0 && !lake && sky[0] > 0f) {
                    // the colour its buildings give it from afar: brown roofs in the suburbs, glass and concrete downtown
                    final float k = clamp01((sky[0] - 18f) / 30f);
                    rgb[0] = lerp(rgb[0], lerp(0.36f, 0.27f, k), 0.6f);
                    rgb[1] = lerp(rgb[1], lerp(0.27f, 0.33f, k), 0.6f);
                    rgb[2] = lerp(rgb[2], lerp(0.23f, 0.40f, k), 0.6f);
                }
                if (col.city != 0 && cell <= 16)
                    switch (m.cityGround(ox + i * cell + cell / 2, oz + j * cell + cell / 2, col.continentId)) {
                        case 1 -> set(rgb, 0.25f, 0.26f, 0.27f); // streets
                        case 4 -> set(rgb, 0.50f, 0.48f, 0.46f); // the gravel ones of a town
                        case 2 -> set(rgb, 0.46f, 0.46f, 0.45f);
                        case 3 -> set(rgb, 0.36f, 0.45f, 0.24f); // overgrown lots
                        default -> {
                        }
                    }
                if (h[t + 3] == 0f && !lake && col.elevation > 0f) {
                    final float road = m.farRoad(ox + i * cell + cell / 2, oz + j * cell + cell / 2, cell);
                    if (road > 0.02f) { // asphalt
                        h[t + 3] = road;
                        set(rgb, 0.27f, 0.27f, 0.28f);
                    } else if (road < -0.02f) { // gravel
                        h[t + 3] = -road;
                        set(rgb, 0.50f, 0.48f, 0.46f);
                    }
                }
                c[t] = (byte) Math.round(clamp01(rgb[0]) * 255f);
                c[t + 1] = (byte) Math.round(clamp01(rgb[1]) * 255f);
                c[t + 2] = (byte) Math.round(clamp01(rgb[2]) * 255f);
                c[t + 3] = (byte) Math.round(clamp01(col.temperature * 0.5f + 0.5f) * 255f);
            }
    }

    /** Mean height of a city's buildings over a far cell at {@code t} (distance from the centre over the radius). */
    static float skyline(final float t) {
        return 4f + 14f * ss(0.68f, 0.55f, t) + (30f + 70f * Math.max(0f, 1f - t / 0.3f)) * ss(0.36f, 0.26f, t);
    }

    /** ringgen.fsh tv_biomeColor, plus the grey of ruined cities. */
    static void color(final Column c, final boolean lake, final float[] o) {
        final float T = c.temperature, H = c.humidity;
        if (lake) {
            set(o, 0.14f, 0.34f, 0.50f);
            return;
        }
        if (c.elevation < 0f) {
            if (c.river > 0.3f) {
                set(o, 0.16f, 0.36f, 0.52f);
                return;
            }
            final float d = ss(5f, 400f, -c.elevation);
            // warm water shades into cool water across the tropics' edge instead of stepping
            final float kt = ss(0.15f, 0.45f, T);
            final float sr = lerp(0.12f, 0.10f, kt), sg = lerp(0.40f, 0.52f, kt), sb = lerp(0.55f, 0.58f, kt);
            set(o, lerp(sr, 0.02f, d), lerp(sg, 0.07f, d), lerp(sb, 0.20f, d));
            return;
        }
        float r, g, b, k;
        // plains to forest by humidity
        k = ss(-0.05f, 0.25f, H);
        r = lerp(0.42f, 0.20f, k);
        g = lerp(0.60f, 0.40f, k);
        b = lerp(0.26f, 0.15f, k);
        // savanna to jungle when warm
        final float kj = ss(0.1f, 0.4f, H), kw = ss(0.15f, 0.35f, T);
        r = lerp(r, lerp(0.64f, 0.12f, kj), kw);
        g = lerp(g, lerp(0.62f, 0.40f, kj), kw);
        b = lerp(b, lerp(0.33f, 0.08f, kj), kw);
        // desert / badlands when hot and dry
        final float kb = ss(0.55f, 0.8f, -H) * ss(80f, 200f, c.elevation);
        final float dr = lerp(0.86f, 0.74f, kb), dg = lerp(0.79f, 0.43f, kb), db = lerp(0.56f, 0.24f, kb);
        k = ss(0.45f, 0.65f, T) * ss(0f, 0.2f, -H);
        r = lerp(r, dr, k);
        g = lerp(g, dg, k);
        b = lerp(b, db, k);
        // taiga, then snow
        k = ss(-0.1f, -0.3f, T);
        r = lerp(r, 0.20f, k);
        g = lerp(g, 0.34f, k);
        b = lerp(b, 0.26f, k);
        k = ss(-0.38f, -0.5f, T);
        r = lerp(r, 0.93f, k);
        g = lerp(g, 0.95f, k);
        b = lerp(b, 0.98f, k);
        // beaches
        k = (1f - ss(2f, 5f, c.elevation)) * (1f - ss(0.02f, 0.08f, c.continent));
        r = lerp(r, 0.86f * 0.95f, k);
        g = lerp(g, 0.79f * 0.95f, k);
        b = lerp(b, 0.56f * 0.95f, k);
        // ruins: weathered concrete under the cities
        if (c.city != 0) {
            r = lerp(r, 0.41f, 0.85f);
            g = lerp(g, 0.42f, 0.85f);
            b = lerp(b, 0.40f, 0.85f);
        } else if (c.farm != 0) {
            // farms: strips of ripe wheat, green crops, pasture and bare yards
            final float[] f = new float[3];
            FarmPlan.color(c.farm - 1, f);
            r = lerp(r, f[0], 0.85f);
            g = lerp(g, f[1], 0.85f);
            b = lerp(b, f[2], 0.85f);
        }
        set(o, r, g, b);
    }

    /** GLSL smoothstep, including reversed edges. */
    static float ss(final float e0, final float e1, final float x) {
        final float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3f - 2f * t);
    }

    private static float lerp(final float a, final float b, final float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(final float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    private static void set(final float[] o, final float r, final float g, final float b) {
        o[0] = r;
        o[1] = g;
        o[2] = b;
    }
}
