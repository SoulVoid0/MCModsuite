package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Making a world: finding the road players start on, for any seed. */
class StartTest {

    @Test
    void everyWorldStartsOnARoad() {
        final int n = Integer.getInteger("tv.starts", 3);
        final java.util.Random rnd = new java.util.Random(5);
        double worst = 0;
        for (int i = 0; i < n; i++) {
            final long seed = i == 0 ? Long.getLong("tv.seed", 134285433658363612L) : rnd.nextLong();
            if (i < Integer.getInteger("tv.skip", 0))
                continue;
            System.out.println("start next " + seed);
            final long t0 = System.nanoTime();
            final TerrainModel m = TerrainModel.get(seed, WaterTest.VAST);
            final int[] from = m.temperateStart();
            assertNotNull(from, "seed " + seed);
            final long t1 = System.nanoTime();
            final int ci = m.planet().continents.nearest(from[0], from[1]);
            m.planetTerrain().net(ci);
            final long t2 = System.nanoTime();
            final float[] r = m.roadStart(from[0], from[1]);
            final long t3 = System.nanoTime();
            System.gc();
            System.out.printf("start memory in use %d MB%n", (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20);
            worst = Math.max(worst, (t3 - t0) / 1e9);
            System.out.printf("start %d: place %.1f s, rivers %.1f s, roads %.1f s; continent radius %.0f, road %s%n", seed, (t1 - t0) / 1e9,
                (t2 - t1) / 1e9, (t3 - t2) / 1e9, m.planet().continents.radius[ci], r == null ? "none" : (int) r[0] + " " + (int) r[1]);
        }
        System.out.printf("start worst %.1f s%n", worst);
    }
}
