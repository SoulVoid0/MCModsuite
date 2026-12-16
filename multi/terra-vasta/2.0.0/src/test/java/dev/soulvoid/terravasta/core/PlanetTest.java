package dev.soulvoid.terravasta.core;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.soulvoid.terravasta.core.planet.Climate;
import dev.soulvoid.terravasta.core.planet.Planet;
import dev.soulvoid.terravasta.core.planet.Plates;
import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.terrain.TerrainSettings;

/** World shape 3: the planet. Also writes map PNGs to build/planet-maps when -Dtv.maps=true. */
class PlanetTest {

    static final TerrainSettings PLANET = new TerrainSettings(63, -2032, 2032, 393216, 2060f, 1800f, 1f, -0.15f, true, 1, 3, 8_380_000);
    static final long[] SEEDS = {1L, 42L, -8_123_456_789L, 20261130L};

    @Test
    void continentsAtMostTwenty() {
        for (long seed : SEEDS) {
            final Planet p = TerrainModel.get(seed, PLANET).planet();
            System.out.printf("seed %d: %d continents%n", seed, p.continents.count);
            assertTrue(p.continents.count >= 10 && p.continents.count <= 20, "continents " + p.continents.count);
        }
    }

    @Test
    void faultKindsAndZones() {
        for (long seed : SEEDS) {
            final TerrainModel m = TerrainModel.get(seed, PLANET);
            final int[] kinds = new int[6], zones = new int[5];
            final int[][] zoneByBand = new int[5][5];
            int land = 0, n = 0, landOut = 0;
            final int[] landQuad = new int[4];
            float max = -1e9f;
            final long t0 = System.nanoTime();
            // the whole planet, as far terrain samples it (rivers and cities are finer than this grid)
            final int half = m.planet().half, step = half / 300;
            for (int x = -half; x <= half; x += step)
                for (int z = -half; z <= half; z += step) {
                    final Column c = m.farColumn(x, z, step);
                    n++;
                    if (c.elevation > 0) {
                        if (Math.max(Math.abs(x), Math.abs(z)) > half * 0.55)
                            landOut++;
                        landQuad[(x < 0 ? 0 : 1) + (z < 0 ? 0 : 2)]++;
                    }
                    if (c.fault > 0)
                        kinds[c.fault]++;
                    if (c.elevation > 0) {
                        land++;
                        zones[c.zone]++;
                        zoneByBand[Math.min(4, (int) (m.planet().latitude(z) * 5f))][c.zone]++;
                    }
                    max = Math.max(max, c.elevation);
                }
            final double us = (System.nanoTime() - t0) / 1e3 / n;
            System.out.printf("seed %d: land %.1f%% (%.1f%% of it in the outer part, quadrants %s) max %.0f, %.1f us/column, faults %s, zones %s%n",
                seed, 100.0 * land / n, 100.0 * landOut / Math.max(1, land), Arrays.toString(landQuad), max, us, Arrays.toString(kinds),
                Arrays.toString(zones));
            for (int b = 0; b < 5; b++)
                System.out.printf("  latitude %.1f-%.1f: %s%n", b / 5f, (b + 1) / 5f, Arrays.toString(zoneByBand[b]));
            for (int k = 1; k <= 5; k++)
                assertTrue(kinds[k] > 0, "fault kind " + Plates.KIND_NAMES[k] + " missing");
            for (int z = 0; z < 5; z++)
                assertTrue(zones[z] > 0, "zone " + Climate.NAMES[z] + " missing");
            // the poles are polar, the equator is not
            assertTrue(zoneByBand[4][Climate.POLAR] > zoneByBand[4][Climate.TROPICAL]);
            assertTrue(zoneByBand[0][Climate.TROPICAL] + zoneByBand[0][Climate.DRY] > zoneByBand[0][Climate.POLAR]);
            assertTrue(land > n / 8 && land < n / 2, "land share");
            // the continents fill the planet: a good part of the land lies in its outer 70% (by area), every quadrant has land
            assertTrue(landOut > land / 4, "land in the outer planet: " + landOut + " of " + land);
            for (final int q : landQuad)
                assertTrue(q > land / 10, "land in every quadrant " + Arrays.toString(landQuad));
        }
    }

    @Test
    void denseSpeed() {
        final TerrainModel m = TerrainModel.get(7L, PLANET);
        for (int pass = 0; pass < 2; pass++) {
            final long t0 = System.nanoTime();
            float sum = 0f;
            // a 32 x 32 chunk area, column by column, as chunk generation reads it
            for (int cx = 0; cx < 32; cx++)
                for (int cz = 0; cz < 32; cz++)
                    for (int x = 0; x < 16; x++)
                        for (int z = 0; z < 16; z++)
                            sum += m.column(200_000 + cx * 16 + x, 100_000 + cz * 16 + z).height;
            System.out.printf("dense pass %d: %.2f us/column (%.0f)%n", pass, (System.nanoTime() - t0) / 1e3 / (512 * 512), sum / (512 * 512));
        }
    }

    // ------------------------------------------------------------------ maps (-Dtv.maps=true)

    @Test
    void maps() throws Exception {
        if (!Boolean.getBoolean("tv.maps"))
            return;
        final long seed = Long.getLong("tv.seed", 42L);
        final TerrainModel m = TerrainModel.get(seed, PLANET);
        final File dir = new File("build/planet-maps");
        dir.mkdirs();
        // the whole planet, poles at the top and bottom edges
        final int half = m.planet().half, W = 1000, H = 1000, step = 2 * half / W;
        final BufferedImage relief = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        final BufferedImage zones = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        final BufferedImage faults = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, H).parallel().forEach(py -> {
            for (int px = 0; px < W; px++) {
                final Column c = m.farColumn(-half + px * step, -half + py * step, step);
                relief.setRGB(px, py, reliefColor(c.elevation));
                zones.setRGB(px, py, c.elevation > 0 ? ZONE[c.zone] : 0x1d3557);
                final int f = c.faultDist < 6000 ? FAULT[Math.max(c.fault, 0)] : (c.elevation > 0 ? 0x777777 : 0x223344);
                faults.setRGB(px, py, f);
            }
        });
        ImageIO.write(relief, "png", new File(dir, "planet-relief.png"));
        ImageIO.write(zones, "png", new File(dir, "planet-zones.png"));
        ImageIO.write(faults, "png", new File(dir, "planet-faults.png"));
        // close-ups: 64 blocks a pixel around a few points on the faults, hill-shaded
        final Planet p = m.planet();
        final Plates.Hit hit = new Plates.Hit();
        int found = 0;
        final int[] want = {Plates.KIND_THRUST, Plates.KIND_REVERSE, Plates.KIND_NORMAL, Plates.KIND_STRIKE, Plates.KIND_OBLIQUE};
        for (final int kind : want) {
            search:
            for (int x = -half * 4 / 5; x < half * 4 / 5; x += half / 400)
                for (int z = -half * 4 / 5; z < half * 4 / 5; z += half / 400) {
                    p.plates.query(x, z, hit);
                    if (hit.e[0].dist > 2500 || Plates.kind(hit.e[0]) != kind)
                        continue;
                    final Column c = m.column(x, z);
                    if (c.continent > 0.25f) {
                        closeUp(m, x, z, 64, new File(dir, "close-" + Plates.KIND_NAMES[kind] + ".png"));
                        found++;
                        break search;
                    }
                }
        }
        System.out.println("maps written to " + dir.getAbsolutePath() + ", close-ups " + found);
    }

    static void closeUp(final TerrainModel m, final int cx, final int cz, final int step, final File f) throws Exception {
        final int N = 1024;
        final float[] h = new float[N * N];
        final boolean[] water = new boolean[N * N];
        IntStream.range(0, N).parallel().forEach(py -> {
            for (int px = 0; px < N; px++) {
                final Column c = m.column(cx + (px - N / 2) * step, cz + (py - N / 2) * step);
                h[py * N + px] = c.height;
                water[py * N + px] = c.height < 63 || !Float.isNaN(c.lakeLevel);
            }
        });
        final BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < N; y++)
            for (int x = 0; x < N; x++) {
                final float e = h[y * N + x] - 63;
                final float dx = h[y * N + Math.min(N - 1, x + 1)] - h[y * N + Math.max(0, x - 1)];
                final float dz = h[Math.min(N - 1, y + 1) * N + x] - h[Math.max(0, y - 1) * N + x];
                final float shade = clampF(0.75f + (-dx + -dz) / (2f * step) * 2.2f, 0.25f, 1.25f);
                int col = water[y * N + x] ? 0x2f6fb3 : reliefColor(e);
                col = scale(col, water[y * N + x] ? 1f : shade);
                img.setRGB(x, y, col);
            }
        ImageIO.write(img, "png", f);
    }

    static final int[] ZONE = {0x1b9e3e, 0xe0c060, 0x8bc34a, 0x4e7d5b, 0xf0f4f8};
    static final int[] FAULT = {0x777777, 0xd62828, 0xff7b00, 0x2a9df4, 0xffd60a, 0xb5179e};

    static int reliefColor(final float e) {
        if (e < 0) {
            final float t = clampF(-e / 2100f, 0f, 1f);
            return lerpRgb(0x5fa8d3, 0x0b1f4a, (float) Math.sqrt(t));
        }
        if (e < 150)
            return lerpRgb(0x5c9e45, 0x9fb85a, e / 150f);
        if (e < 600)
            return lerpRgb(0x9fb85a, 0x8a6d3b, (e - 150) / 450f);
        if (e < 1400)
            return lerpRgb(0x8a6d3b, 0x9a9a9a, (e - 600) / 800f);
        return lerpRgb(0x9a9a9a, 0xffffff, clampF((e - 1400) / 800f, 0f, 1f));
    }

    static int lerpRgb(final int a, final int b, final float t) {
        final float u = clampF(t, 0f, 1f);
        final int r = (int) (((a >> 16) & 255) * (1 - u) + ((b >> 16) & 255) * u);
        final int g = (int) (((a >> 8) & 255) * (1 - u) + ((b >> 8) & 255) * u);
        final int bl = (int) ((a & 255) * (1 - u) + (b & 255) * u);
        return r << 16 | g << 8 | bl;
    }

    static int scale(final int c, final float k) {
        final int r = Math.min(255, (int) (((c >> 16) & 255) * k)), g = Math.min(255, (int) (((c >> 8) & 255) * k)),
            b = Math.min(255, (int) ((c & 255) * k));
        return r << 16 | g << 8 | b;
    }

    static float clampF(final float v, final float lo, final float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
