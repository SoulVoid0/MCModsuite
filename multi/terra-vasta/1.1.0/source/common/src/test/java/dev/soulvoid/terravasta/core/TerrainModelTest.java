package dev.soulvoid.terravasta.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.terrain.TerrainSettings;

class TerrainModelTest {

    @Test
    void worldStatistics() {
        long[] seeds = {1L, 42L, -8_123_456_789L, 20261130L};
        for (long seed : seeds) {
            TerrainModel m = TerrainModel.get(seed, TerrainSettings.DEFAULT);
            int n = 0, land = 0, ocean = 0, abyss = 0, river = 0;
            double oceanDepthSum = 0, abyssSum = 0;
            float max = -1e9f, min = 1e9f;
            int over1000 = 0, over1500 = 0;
            final int step = 256, range = 120_000;
            for (int x = -range; x <= range; x += step)
                for (int z = -range; z <= range; z += step) {
                    Column c = m.column(x, z);
                    n++;
                    max = Math.max(max, c.height);
                    min = Math.min(min, c.height);
                    if (c.continent < 0) {
                        ocean++;
                        oceanDepthSum += -c.elevation;
                        if (c.elevation < -1000) { abyss++; abyssSum += -c.elevation; }
                    } else land++;
                    if (c.river > 0.5f) river++;
                    if (c.elevation > 1000) over1000++;
                    if (c.elevation > 1500) over1500++;
                }
            System.out.printf("seed %d: land %.1f%% ocean %.1f%% avgOceanDepth %.0f abyss %.1f%% avgAbyss %.0f river %.2f%% max %.0f min %.0f >1000: %.2f%% >1500: %.3f%%%n",
                seed, 100.0 * land / n, 100.0 * ocean / n, oceanDepthSum / Math.max(1, ocean), 100.0 * abyss / n,
                abyssSum / Math.max(1, abyss), 100.0 * river / n, max, min, 100.0 * over1000 / n, 100.0 * over1500 / n);
            assertTrue(max > 63 + 1400, "tall mountains exist: " + max);
            assertTrue(min > TerrainSettings.DEFAULT.minY(), "floor above bottom");
            assertTrue(abyssSum / Math.max(1, abyss) > 1800, "abyssal plains ~2000 deep");
            assertTrue(land > n / 4 && ocean > n / 5, "both land and ocean");
        }
    }

    @Test
    void ridgeDistribution() {
        TerrainModel m = TerrainModel.get(3L, TerrainSettings.DEFAULT);
        int[] hM = new int[10], hR = new int[10];
        for (int x = -100_000; x < 100_000; x += 300)
            for (int z = -100_000; z < 100_000; z += 300) {
                Column c = m.column(x, z);
                if (c.continent > 0) { hM[Math.min(9, (int) (c.mountain * 10))]++; if (c.mountain > 0.3f) hR[Math.min(9, (int) (c.ridge * 10))]++; }
            }
        System.out.println("M hist " + java.util.Arrays.toString(hM) + " R hist " + java.util.Arrays.toString(hR));
    }

    @Test
    void biomeScale() {
        TerrainModel m = TerrainModel.get(7L, TerrainSettings.DEFAULT);
        // average run length of the temperature band (vanilla bands: -0.45, -0.15, 0.2, 0.55) along a line
        float[] bands = {-0.45f, -0.15f, 0.2f, 0.55f};
        int changes = 0, prev = Integer.MIN_VALUE;
        final int len = 2_000_000;
        for (int x = 0; x < len; x += 64) {
            Column col = m.column(x, 12345);
            if (col.elevation > 300f || col.elevation < 0f) { prev = Integer.MIN_VALUE; continue; } // lapse rate / oceans
            float t = col.temperature;
            int b = 0;
            for (float f : bands) if (t > f) b++;
            if (prev != Integer.MIN_VALUE && b != prev) changes++;
            prev = b;
        }
        double run = (double) len / Math.max(1, changes);
        System.out.printf("temperature band run length %.0f blocks%n", run);
        assertTrue(run > 8000, "climate zones are large");
    }

    @Test
    void speed() {
        TerrainModel m = TerrainModel.get(99L, TerrainSettings.DEFAULT);
        Column c = new Column();
        Noise.Sample tmp = new Noise.Sample();
        for (int i = 0; i < 200_000; i++) m.compute(i * 7, i * 13, c, tmp);
        long t0 = System.nanoTime();
        final int N = 1_000_000;
        float acc = 0;
        for (int i = 0; i < N; i++) { m.compute(i * 7 + 3, -i * 11, c, tmp); acc += c.height; }
        double ns = (System.nanoTime() - t0) / (double) N;
        System.out.printf("column compute %.0f ns (%f)%n", ns, acc);
        assertTrue(ns < 20000);
    }

    @Test
    void referenceValues() {
        // printed for the GPU self check (TerrainGpuCheck compares the shader against the same model at runtime)
        TerrainModel m = TerrainModel.get(12345L, TerrainSettings.DEFAULT);
        int[][] pts = {{0, 0}, {1000, -2000}, {123456, 654321}, {-9_000_000, 7_000_000}, {29_000_000, -29_000_000}};
        for (int[] p : pts) {
            Column c = m.column(p[0], p[1]);
            System.out.printf("ref (%d,%d) h=%.3f T=%.3f H=%.3f%n", p[0], p[1], c.height, c.temperature, c.humidity);
        }
    }
}
