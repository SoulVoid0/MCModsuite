package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** Water stays where it belongs: no lake or river stands as a wall over the ground beside it. */
class WaterTest {

    static final TerrainSettings VAST = new TerrainSettings(63, -4096, 28672, 786432, 3000f, 12000f, 1f, -0.15f, true, 8, 3, 8_380_000);

    /** Water surface of a column, NaN if dry. */
    static float water(final Column c) {
        return c.lakeLevel > c.height ? c.lakeLevel : c.height < 63 ? 63 : Float.NaN;
    }

    /** What stands next to what: {drop, x, z, level, ground beside, 1 = beside a river} of a water wall between two columns, or null. */
    static float[] wall(final TerrainModel m, int ax, int az, int bx, int bz) {
        while (Math.abs(ax - bx) + Math.abs(az - bz) > 1) {
            final int mx = (ax + bx) >> 1, mz = (az + bz) >> 1;
            final Column c = m.column(mx, mz);
            final float la = level(m, ax, az), lm = level(m, mx, mz);
            if (la == lm) {
                if (mx == ax && mz == az)
                    break;
                ax = mx;
                az = mz;
            } else {
                if (mx == bx && mz == bz)
                    break;
                bx = mx;
                bz = mz;
            }
        }
        final float la = level(m, ax, az);
        final Column b = m.column(bx, bz);
        final float lb = water(b);
        final float drop = la - Math.max(b.height, lb == lb ? lb : -1e9f);
        return new float[] {drop, ax, az, la, b.height, b.riverKind != 0 || m.column(ax, az).riverKind != 0 ? 1 : 0, bx, bz};
    }

    static float level(final TerrainModel m, final int x, final int z) {
        final float w = water(m.column(x, z));
        return w == w ? w : -1e9f;
    }

    static long[] seeds() {
        final Long one = Long.getLong("tv.seed");
        return one != null ? new long[] {one} : new long[] {20261130L, -6405348865913064710L};
    }

    private static String show(final TerrainModel m, final int x, final int z) {
        final Column c = m.column(x, z);
        final Column raw = new Column();
        m.planetTerrain().terrain(x, z, raw, new dev.soulvoid.terravasta.core.noise.Noise.Sample(), new TerrainModel.Scratch());
        final LakeNet l = m.planetTerrain().net(c.continentId).lakes;
        final int id = l.at(x, z);
        return String.format("h %.1f raw %.1f water %.0f lake %.0f river %d city %d farm %d site %d road %.1f/%d", c.height, raw.height, c.lakeLevel,
            id < 0 ? Float.NaN : l.level[id], c.riverKind, c.city, c.farm, c.site, c.road, c.roadClass) + (c.riverKind != 0 ? m.planetTerrain().net(c.continentId).describe(x, z) : "");
    }

    /** No stream runs through one of the small round lakes: it keeps its own level, a trench or a wall in the lake. */
    @Test
    void noStreamsThroughSmallLakes() {
        final TerrainModel m = TerrainModel.get(seeds()[0], VAST);
        final PlanetTerrain pt = m.planetTerrain();
        final RiverNet n = pt.net(0);
        pt.civ(0);
        int mid = 0;
        for (int i = 0; i < n.kind.length; i++)
            if (n.kind[i] != 0 && Math.hypot(n.px[i] - pt.planet.continents.cx[0], n.pz[i] - pt.planet.continents.cz[0])
                < Math.hypot(n.px[mid] - pt.planet.continents.cx[0], n.pz[mid] - pt.planet.continents.cz[0]))
                mid = i;
        final int x0 = (int) n.px[mid], z0 = (int) n.pz[mid], step = 48, R = 48_000 / step;
        final java.util.concurrent.atomic.AtomicInteger wet = new java.util.concurrent.atomic.AtomicInteger(), crossed = new java.util.concurrent.atomic.AtomicInteger();
        IntStream.rangeClosed(-R, R).parallel().forEach(j -> {
            for (int i = -R; i <= R; i++) {
                final int x = x0 + i * step, z = z0 + j * step;
                final Column c = m.column(x, z);
                if (!(c.lakeLevel > c.height) || c.riverKind != 0 || n.lakes.at(x, z) >= 0)
                    continue;
                final float level = c.lakeLevel;
                wet.incrementAndGet();
                for (int k = 6; k <= 24; k += 6)
                    if (m.column(x + k, z).riverKind != 0 || m.column(x, z + k).riverKind != 0) {
                        if (crossed.incrementAndGet() < 5)
                            System.out.printf("a stream in the lake at %d %d, level %.0f%n", x, z, level);
                        break;
                    }
            }
        });
        System.out.printf("%d places in small lakes, %d by a stream%n", wet.get(), crossed.get());
        assertTrue(wet.get() > 100, "small lakes looked at");
        assertEquals(0, crossed.get(), "streams run through small lakes");
    }

    @Test
    void noWalls() {
        int lakes = 0, walls = 0, river = 0;
        final StringBuilder sb = new StringBuilder();
        for (final long seed : seeds()) {
            final TerrainModel m = TerrainModel.get(seed, VAST);
            final PlanetTerrain pt = m.planetTerrain();
            final int c = Integer.getInteger("tv.cont", 0);
            final long t0 = System.nanoTime();
            final RiverNet n = pt.net(c);
            System.out.printf("net %.1f s%n", (System.nanoTime() - t0) / 1e9);
            pt.civ(c);
            final List<Integer> at = new ArrayList<>();
            for (int i = 0; i < n.lake.length; i++)
                if (n.lake[i] == n.lake[i])
                    at.add(i);
            System.out.printf("seed %d: %d lakes, cell %d%n", seed, at.size(), n.cell);
            final int max = Integer.getInteger("tv.lakes", 12), step = 48, R = (int) (0.95f * n.cell) / step;
            for (int k = 0; k < Math.min(max, at.size()); k++) {
                final int i = at.get(k * Math.max(1, at.size() / max) % at.size()), x0 = (int) n.px[i], z0 = (int) n.pz[i];
                final List<float[]> found = new ArrayList<>();
                final int[] wet = new int[1];
                IntStream.rangeClosed(-R, R).parallel().forEach(gz -> {
                    float prev = -1e9f;
                    int w = 0;
                    for (int gx = -R; gx <= R; gx++) {
                        final int x = x0 + gx * step, z = z0 + gz * step;
                        final float l = level(m, x, z);
                        if (l > 0)
                            w++;
                        if (gx > -R && l != prev) {
                            final float[] f = l > prev ? wall(m, x, z, x - step, z) : wall(m, x - step, z, x, z);
                            if (f[0] > 2.5f)
                                synchronized (found) {
                                    found.add(f);
                                }
                        }
                        prev = l;
                    }
                    synchronized (wet) {
                        wet[0] += w;
                    }
                });
                lakes++;
                float worst = 0;
                int riv = 0;
                float[] wf = null;
                for (final float[] f : found) {
                    riv += (int) f[5];
                    if (f[0] > worst) {
                        worst = f[0];
                        wf = f;
                    }
                }
                for (int q = 0; q < found.size(); q += Math.max(1, found.size() / 3)) {
                    final float[] f = found.get(q);
                    sb.append(String.format("    %d %d drop %.0f%n      wet %s%n      dry %s%n", (int) f[1], (int) f[2], f[0], show(m, (int) f[1], (int) f[2]), show(m, (int) f[6], (int) f[7])));
                }
                walls += found.size();
                river += riv;
                sb.append(String.format("  lake at %d %d level %.0f node ground %.0f: %.2f km2 wet, %d walls (%d by rivers), worst %.0f at %s%n", x0, z0, n.lake[i], n.h[i],
                    wet[0] * step * step / 1e6, found.size(), riv, worst, wf == null ? "-" : (int) wf[1] + " " + (int) wf[2] + " level " + wf[3] + " ground " + wf[4]));
            }
        }
        System.out.print(sb);
        System.out.printf("%d lakes, %d walls, %d of them by rivers%n", lakes, walls, river);
        assertTrue(lakes > 0, "lakes looked at");
        assertTrue(walls <= lakes / 4, "water stands as a wall");
    }
}
