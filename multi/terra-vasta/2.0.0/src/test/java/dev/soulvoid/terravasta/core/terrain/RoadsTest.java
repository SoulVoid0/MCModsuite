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
        assertTrue(vast < 5 && small < 5, "share of mountain roads in tunnels: " + vast + "%, " + small + "%");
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
                    final float h = m.height((int) (r.px[i] + (r.px[j] - r.px[i]) * k / 8), (int) (r.pz[i] + (r.pz[j] - r.pz[i]) * k / 8));
                    lo = Math.min(lo, h);
                    hi = Math.max(hi, h);
                }
                return hi - lo > 250f;
            }).limit(120).toArray();
            final long t0 = System.nanoTime();
            for (final int e : steep) {
                final RoadNet.Road q = r.road(e);
                final double line = Math.hypot(q.x[0] - q.x[q.x.length - 1], q.z[0] - q.z[q.z.length - 1]);
                sum[0]++;
                sum[1] += line;
                sum[2] += q.step * (q.x.length - 1);
                boolean deep = false;
                for (int i = 0; i < q.cover.length; i++)
                    if (q.cover[i] > 20f) {
                        sum[3] += q.step;
                        deep = true;
                    }
                if (deep)
                    sum[4]++;
            }
            sum[5] += System.nanoTime() - t0;
        }
        System.out.printf(name + ": %d mountain roads: %.2f times as long as the straight line, %.1f%% of it in tunnels, %d roads with a tunnel, %.0f ms a road%n",
            (int) sum[0], sum[2] / sum[1], 100 * sum[3] / sum[2], (int) sum[4], sum[5] / 1e6 / sum[0]);
        assertTrue(sum[0] > 50);
        return 100 * sum[3] / sum[2];
    }
}
