package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** Roads in the mountains: they wind up the slopes and round the peaks, and tunnel only where nothing else will do. */
class RoadsTest {

    @Test
    void roadsWindThroughMountains() {
        final double vast = measure("vast", TerrainModel.get(CountryTest.SEED, CountryTest.VAST), 1);
        final double small = measure("small", TerrainModel.get(20261130L, CityTest.PLANET), 2);
        assertTrue(vast < 6 && small < 6, "share of mountain roads in tunnels: " + vast + "%, " + small + "%");
    }

    /** The share (%) of the roads through steep country that runs in tunnels. */
    private static double measure(final String name, final TerrainModel m, final int continents) {
        final double[] sum = new double[6];
        for (int id = 0; id < continents; id++) {
            final Civ civ = m.planetTerrain().civ(id);
            final RoadNet r = civ.roads;
            final int[] steep = IntStream.range(0, r.edges.length).filter(e -> r.edges[e] != 0 && r.step(e >> 2, e & 3) >= 0).filter(e -> {
                final int i = e >> 2, j = r.step(i, e & 3);
                float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
                for (int k = 0; k <= 8; k++) {
                    final float h = r.raw.at((int) (r.px[i] + (r.px[j] - r.px[i]) * k / 8), (int) (r.pz[i] + (r.pz[j] - r.pz[i]) * k / 8));
                    lo = Math.min(lo, h);
                    hi = Math.max(hi, h);
                }
                return hi - lo > 250f;
            }).limit(60).toArray();
            final long t0 = System.nanoTime();
            for (final int e : steep) {
                final RoadNet.Road q = r.road(e);
                final double line = Math.hypot(q.x[0] - q.x[q.x.length - 1], q.z[0] - q.z[q.z.length - 1]);
                sum[0]++;
                sum[1] += line;
                sum[2] += q.step * (q.x.length - 1);
                for (int i = 0; i + 1 < q.x.length; i++)
                    for (int j = i + 2; j + 1 < q.x.length; j++)
                        assertFalse(java.awt.geom.Line2D.linesIntersect(q.x[i], q.z[i], q.x[i + 1], q.z[i + 1], q.x[j], q.z[j], q.x[j + 1], q.z[j + 1]),
                            "road crosses itself at " + (int) q.x[i] + " " + (int) q.z[i]);
                boolean deep = false;
                for (int i = 0; i < q.cover.length; i++)
                    if (q.cover[i] > 20f) {
                        sum[3] += q.step;
                        deep = true;
                    }
                if (deep)
                    sum[4]++;
                if (Boolean.getBoolean("tv.roads")) {
                    int tun = 0, runs = 0;
                    float most = 0f, slope = 0f;
                    for (int i = 0; i < q.cover.length; i++) {
                        if (q.cover[i] > 20f) {
                            tun++;
                            if (i == 0 || q.cover[i - 1] <= 20f)
                                runs++;
                        }
                        most = Math.max(most, q.cover[i]);
                        if (i > 0)
                            slope = Math.max(slope, Math.abs(q.y[i] - q.y[i - 1]) / q.step);
                    }
                    System.out.printf("  class %d line %.0f road %.0f ends %.0f %.0f tunnels %d with %d of %d points, deepest %.0f, steepest %.2f%n", q.cls, line, q.step * (q.x.length - 1),
                        q.y[0], q.y[q.y.length - 1], runs, tun, q.x.length, most, slope);
                }
            }
            sum[5] += System.nanoTime() - t0;
        }
        System.out.printf(name + ": %d mountain roads: %.2f times as long as the straight line, %.1f%% of it in tunnels, %d roads with a tunnel, %.0f ms a road%n",
            (int) sum[0], sum[2] / sum[1], 100 * sum[3] / sum[2], (int) sum[4], sum[5] / 1e6 / sum[0]);
        assertTrue(sum[0] > 40);
        return 100 * sum[3] / sum[2];
    }
}
