package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import dev.soulvoid.terravasta.core.noise.Noise;

/** The country between the cities: one road network, lanes, lone buildings, fences, loot, worn mountains, hills, the start. */
class CountryTest {

    static final TerrainSettings VAST = new TerrainSettings(63, -4096, 28672, 786432, 3000f, 12000f, 1f, -0.15f, true, 8, 3, 8_380_000);
    static final long SEED = -56418855333556571L;
    static final int X = 1_748_639, Z = -3_506_172;

    private static TerrainModel vast() {
        return TerrainModel.get(SEED, VAST);
    }

    private static Civ civ(final TerrainModel m) {
        return m.planetTerrain().civ(m.planetTerrain().planet.continents.nearest(X, Z));
    }

    private static List<Rural> country(final Civ civ, final int range) {
        final List<Rural> l = new ArrayList<>();
        civ.around(X, Z, range, l::add);
        return l;
    }

    /** Every road and highway of a continent hangs together, every city is on a highway, and roads end nowhere odd. */
    @Test
    void oneNetwork() {
        final TerrainModel small = TerrainModel.get(42L, RiverTest.PLANET), vast = vast();
        for (final Civ civ : new Civ[] {civ(vast), small.planetTerrain().civ(0), small.planetTerrain().civ(1)}) {
            final RoadNet r = civ.roads;
            final int n = r.nx * r.nz;
            final boolean[] seen = new boolean[n];
            int used = 0, comps = 0, highways = 0, country = 0;
            for (int i = 0; i < n; i++) {
                for (int d = 0; d < 4; d++)
                    if (r.cls(i, d) == RoadNet.HIGHWAY)
                        highways++;
                    else if (r.cls(i, d) == RoadNet.COUNTRY)
                        country++;
                if (r.degree(i) == 0)
                    continue;
                used++;
                if (seen[i])
                    continue;
                comps++;
                final ArrayDeque<Integer> q = new ArrayDeque<>(List.of(i));
                seen[i] = true;
                while (!q.isEmpty()) {
                    final int at = q.poll();
                    for (int d = 0; d < 8; d++)
                        if (r.cls(at, d) >= 0 && !seen[r.step(at, d)]) {
                            seen[r.step(at, d)] = true;
                            q.add(r.step(at, d));
                        }
                }
            }
            System.out.printf("%d cities, %d junctions in %d networks, %d highway and %d country road stretches%n", civ.cities.length, used, comps, highways,
                country);
            assertEquals(1, comps, "all roads of a continent are joined");
            assertTrue(highways > civ.cities.length && country > highways, "highways, and more country roads");
            for (final Civ.City c : civ.cities) {
                boolean on = false;
                for (int d = 0; d < 8; d++)
                    on |= r.cls(r.node(c.x, c.z), d) == RoadNet.HIGHWAY;
                assertTrue(on || civ.cities.length == 1, "city at " + c.x + " " + c.z + " is on a highway");
            }
        }
    }

    /** Roads can be walked: no steps of two blocks or more along them, and roads that meet do so at one height. */
    @Test
    void roadsAreSmoothAndMeet() {
        final TerrainModel m = vast();
        final Civ civ = civ(m);
        final List<RoadNet.Road> roads = new ArrayList<>(civ.roads.near(X, Z, 20_000));
        for (final Rural u : country(civ, 14_000))
            roads.addAll(Arrays.asList(u.lanes));
        final AtomicInteger blocks = new AtomicInteger(), big = new AtomicInteger(), off = new AtomicInteger(), bridge = new AtomicInteger();
        roads.parallelStream().forEach(r -> {
            int prev = Integer.MIN_VALUE;
            for (double s = 0; s < (r.x.length - 1) * r.step; s++) {
                final int i = (int) Math.min(r.x.length - 2, s / r.step);
                final double t = s / r.step - i;
                final int x = (int) Math.floor(r.x[i] + (r.x[i + 1] - r.x[i]) * t), z = (int) Math.floor(r.z[i] + (r.z[i + 1] - r.z[i]) * t);
                final Column c = m.column(x, z);
                final float bed = (float) (r.y[i] + (r.y[i + 1] - r.y[i]) * t);
                if (c.city != 0 || c.lakeLevel > c.height || RoadPlan.gone(c.height, m.top(x, z), bed)) { // streets, bridges
                    if (c.city == 0)
                        bridge.incrementAndGet();
                    prev = Integer.MIN_VALUE;
                    continue;
                }
                blocks.incrementAndGet();
                if (c.roadClass == 0)
                    off.incrementAndGet();
                final int h = m.top(x, z);
                if (prev != Integer.MIN_VALUE && Math.abs(h - prev) > 1) {
                    big.incrementAndGet();
                    System.out.printf("  step of %d at %d %d%n", h - prev, x, z);
                }
                prev = h;
            }
        });
        System.out.printf("%d roads and lanes, %d blocks: %d steps of 2+, %d without surface, %d on bridges%n", roads.size(), blocks.get(), big.get(),
            off.get(), bridge.get());
        assertTrue(blocks.get() > 50_000, "roads");
        assertTrue(big.get() <= blocks.get() / 20_000, "steps in the road");
        assertTrue(off.get() <= blocks.get() / 2_000, "gaps in the road");
    }

    /** Lone buildings of every kind stand about, on level ground, joined to the roads; the remotest may have no lane. */
    @Test
    void buildingsAndLanes() {
        final TerrainModel m = vast();
        final Civ civ = civ(m);
        final int[] kinds = new int[SitePlan.NAMES.length];
        int lanes = 0, loose = 0, level = 0, sites = 0;
        for (final Rural u : country(civ, 24_000)) {
            for (final Civ.Site t : u.sites) {
                kinds[t.kind]++;
                sites++;
                final Column c = m.column(t.x, t.z);
                if (c.site == t.kind + 1 && Math.abs(c.height - t.ground) < 0.6f)
                    level++;
            }
            for (final RoadNet.Road l : u.lanes) {
                lanes++;
                // the lane's far end lies on a road or on another lane
                final int e = l.x.length - 1;
                boolean ok = false;
                for (int q = 0; q < 2 && !ok; q++) {
                    final double x = l.x[q == 0 ? e : 0], z = l.z[q == 0 ? e : 0];
                    for (final RoadNet.Road r : civ.roads.near(x, z, 60))
                        ok |= dist(r, x, z) < RoadNet.HALF[r.cls] + 3;
                    for (final RoadNet.Road r : u.lanes)
                        ok |= r != l && dist(r, x, z) < 4;
                }
                if (!ok)
                    loose++;
            }
        }
        System.out.printf("%d buildings (%d on level ground), %d lanes, %d of them loose; ", sites, level, lanes, loose);
        for (int k = 0; k < kinds.length; k++)
            System.out.printf("%s %d ", SitePlan.NAMES[k], kinds[k]);
        System.out.println();
        assertEquals(0, loose, "lanes that lead nowhere");
        assertTrue(level >= sites * 0.98, "building ground is level");
        assertTrue(kinds[SitePlan.CABIN] > 10 && kinds[SitePlan.STATION] > 0 && kinds[SitePlan.HOUSE] > 10, "cabins, service stations, houses");
    }

    private static double dist(final RoadNet.Road r, final double x, final double z) {
        double d = Double.MAX_VALUE;
        for (int i = 1; i < r.x.length; i++)
            d = Math.min(d, RoadNet.segDist(x, z, r.x[i - 1], r.z[i - 1], r.x[i], r.z[i]));
        return d;
    }

    /** What stands in the chunks round here: fences with gaps, moss and gravel in the roads, chests with loot. */
    @Test
    void decayAndLoot() {
        final TerrainModel m = vast();
        final Civ civ = civ(m);
        final float[] near = m.nearestCity(X, Z);
        final Civ.City city = civ.city((int) near[0], (int) near[1]);
        assertNotNull(city, "the city by spawn");
        final int[] loot = new int[Mat.LOOT.length];
        // the middle of the city
        IntStream.range(-14, 15).parallel().forEach(cz -> {
            for (int cx = -14; cx <= 14; cx++)
                m.ruins(((city.x >> 4) + cx) << 4, ((city.z >> 4) + cz) << 4, (x, y, z, code) -> count(loot, code));
        });
        // every kind of lone building
        final boolean[] done = new boolean[SitePlan.NAMES.length];
        for (final Rural u : country(civ, 24_000)) {
            for (final Civ.Site t : u.sites)
                if (!done[t.kind]) {
                    done[t.kind] = true;
                    for (int cz = (t.z - t.hz) >> 4; cz <= (t.z + t.hz) >> 4; cz++)
                        for (int cx = (t.x - t.hx) >> 4; cx <= (t.x + t.hx) >> 4; cx++)
                            m.ruins(cx << 4, cz << 4, (x, y, z, code) -> count(loot, code));
                }
            if (u.farms.length > 0 && loot[5] == 0)
                for (int cz = u.farms[0].z0 >> 4; cz <= (u.farms[0].z0 + u.farms[0].d) >> 4; cz++)
                    for (int cx = u.farms[0].x0 >> 4; cx <= (u.farms[0].x0 + u.farms[0].w) >> 4; cx++)
                        m.ruins(cx << 4, cz << 4, (x, y, z, code) -> count(loot, code));
        }
        for (int k = 1; k < loot.length; k++)
            System.out.printf("%s %d  ", Mat.LOOT[k], loot[k]);
        System.out.println();
        for (int k = 1; k < loot.length; k++) {
            assertTrue(loot[k] > 0, "no " + Mat.LOOT[k] + " loot");
            assertNotNull(CountryTest.class.getResource("/data/terravasta/loot_table/chests/" + Mat.LOOT[k] + ".json"), "loot table " + Mat.LOOT[k]);
        }
        assertTrue(loot[1] + loot[2] + loot[3] > 40, "city loot");

        // a highway: mostly asphalt, with moss or grass and gravel in it
        final float[] st = m.roadStart(X, Z);
        final int[] top = new int[Mat.IDS.length];
        final int[] fence = new int[1];
        for (int cz = -20; cz <= 20; cz++)
            for (int cx = -20; cx <= 20; cx++)
                m.ruins((((int) st[0] >> 4) + cx) << 4, (((int) st[1] >> 4) + cz) << 4, (x, y, z, code) -> {
                    if (m.column(x, z).roadClass >= 2 && y == m.top(x, z))
                        top[Mat.id(code)]++;
                    if (Mat.id(code) == Mat.OAK_FENCE || Mat.id(code) == Mat.SPRUCE_FENCE || Mat.id(code) == Mat.COBBLE_WALL || Mat.id(code) == Mat.MOSSY_COBBLE_WALL)
                        fence[0]++;
                });
        final int asphalt = top[Mat.GRAY_CONCRETE] + top[Mat.BLACK_CONCRETE] + top[Mat.WHITE_CONCRETE] + top[Mat.YELLOW_CONCRETE];
        final int green = top[Mat.MOSS] + top[Mat.GRASS], stones = top[Mat.GRAVEL] + top[Mat.COARSE_DIRT] + top[Mat.COBBLE] + top[Mat.MOSSY_COBBLE];
        System.out.printf("road blocks: asphalt %d, moss and grass %d, gravel and stones %d; fence blocks near %d%n", asphalt, green, stones, fence[0]);
        assertTrue(asphalt > green + stones && green > asphalt / 50 && stones > asphalt / 50, "broken roads");
    }

    private static void count(final int[] loot, final int code) {
        final int id = Mat.id(code);
        if (id == Mat.CHEST || id == Mat.BARREL)
            synchronized (loot) {
                loot[Mat.table(code)]++;
            }
    }

    /** Fences run round fields and woods, and stretches of them are missing. */
    @Test
    void fences() {
        final TerrainModel m = vast();
        final Civ civ = civ(m);
        final AtomicInteger columns = new AtomicInteger(), standing = new AtomicInteger(), runs = new AtomicInteger();
        IntStream.range(-12, 13).parallel().forEach(tz -> {
            for (int tx = -12; tx <= 12; tx++) {
                final int x0 = ((X >> 8) + tx) << 8, z0 = ((Z >> 8) + tz) << 8;
                final Civ.Tile t = civ.tile(x0, z0);
                if (t.fences.length == 0)
                    continue;
                runs.addAndGet(t.fences.length);
                final java.util.HashSet<Long> on = new java.util.HashSet<>();
                for (int cz = 0; cz < 16; cz++)
                    for (int cx = 0; cx < 16; cx++)
                        m.ruins(x0 + cx * 16, z0 + cz * 16, (x, y, z, code) -> {
                            if (Mat.id(code) == Mat.OAK_FENCE || Mat.id(code) == Mat.SPRUCE_FENCE || Mat.id(code) == Mat.COBBLE_WALL || Mat.id(code) == Mat.MOSSY_COBBLE_WALL)
                                on.add(Civ.key(x, z));
                        });
                for (int z = z0; z < z0 + 256; z++)
                    for (int x = x0; x < x0 + 256; x++)
                        for (final Civ.Fence f : t.fences)
                            if (f.on(x, z)) {
                                final Column c = m.column(x, z);
                                if (c.roadClass != 0 || c.city != 0 || c.farm != 0 || c.site != 0)
                                    break;
                                columns.incrementAndGet();
                                if (on.contains(Civ.key(x, z)))
                                    standing.incrementAndGet();
                                break;
                            }
            }
        });
        System.out.printf("fences: %d runs, %d blocks long in open country, %d still standing (%.0f%%)%n", runs.get(), columns.get(), standing.get(),
            100. * standing.get() / Math.max(1, columns.get()));
        assertTrue(columns.get() > 2_000, "fences in the country");
        assertTrue(standing.get() > columns.get() * 0.35 && standing.get() < columns.get() * 0.95, "broken in places");
    }

    /** Far more land lies near faults that died long ago than near active ones; the older, the lower their mountains. */
    @Test
    void oldFaults() {
        final PlanetTerrain pt = vast().planetTerrain();
        final AtomicInteger land = new AtomicInteger(), active = new AtomicInteger(), old = new AtomicInteger();
        final float[][] top = new float[3][];
        final List<float[]> near = java.util.Collections.synchronizedList(new ArrayList<>());
        IntStream.range(0, 250).parallel().forEach(k -> {
            final Column c = new Column();
            final Noise.Sample tmp = new Noise.Sample();
            final TerrainModel.Scratch sc = new TerrainModel.Scratch();
            final int z = -7_500_000 + k * 60_013;
            for (int x = -7_500_000; x < 7_500_000; x += 20_011) {
                pt.terrain(x, z, c, tmp, sc);
                if (c.continent < 0.03f)
                    continue;
                land.incrementAndGet();
                if (c.faultDist < 10_000)
                    active.incrementAndGet();
                else if (c.oldFault != 0 && c.oldFaultDist < 10_000) {
                    old.incrementAndGet();
                    near.add(new float[] {c.oldFaultAge, c.elevation});
                }
            }
        });
        float min = Float.MAX_VALUE, max = 0f;
        for (final float[] f : near) {
            min = Math.min(min, f[0]);
            max = Math.max(max, f[0]);
        }
        final float[] age = {0f, 150f, 450f, 2000f};
        for (int g = 0; g < 3; g++) {
            final float lo = age[g], hi = age[g + 1];
            final double[] h = near.stream().filter(f -> f[0] >= lo && f[0] < hi).mapToDouble(f -> f[1]).sorted().toArray();
            top[g] = new float[] {h.length, h.length == 0 ? 0 : (float) h[(int) (h.length * 0.9)]};
        }
        System.out.printf("land %d: near active faults %.1f%%, near old ones %.1f%%; ages %.0f to %.0f million years%n", land.get(),
            100. * active.get() / land.get(), 100. * old.get() / land.get(), min, max);
        System.out.printf("  high ground (p90): young %.0f (%.0f), middle %.0f (%.0f), old %.0f (%.0f)%n", top[0][1], top[0][0], top[1][1], top[1][0],
            top[2][1], top[2][0]);
        assertTrue(old.get() > active.get() * 3, "way more inactive than active faults");
        assertTrue(max > min * 5, "different ages");
        assertTrue(top[0][1] > top[1][1] && top[1][1] > top[2][1], "worn down with age");
    }

    /** The lowlands roll: hardly any 500 x 500 blocks of land are flat. */
    @Test
    void hills() {
        final PlanetTerrain pt = vast().planetTerrain();
        final float[] range = new float[400];
        IntStream.range(0, range.length).parallel().forEach(k -> {
            final Random r = new Random(5 + k * 7919L);
            final Column c = new Column();
            final Noise.Sample tmp = new Noise.Sample();
            final TerrainModel.Scratch sc = new TerrainModel.Scratch();
            int x, z;
            do {
                x = X + r.nextInt(1_200_000) - 600_000;
                z = Z + r.nextInt(1_200_000) - 600_000;
                pt.terrain(x, z, c, tmp, sc);
            } while (c.continent < 0.05f);
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int j = 0; j < 100; j++) {
                pt.terrain(x + j % 10 * 50 - 250, z + j / 10 * 50 - 250, c, tmp, sc);
                lo = Math.min(lo, c.height);
                hi = Math.max(hi, c.height);
            }
            range[k] = hi - lo;
        });
        Arrays.sort(range);
        System.out.printf("height range in 500 x 500 blocks: p10 %.0f p50 %.0f p90 %.0f%n", range[40], range[200], range[360]);
        assertTrue(range[40] > 8 && range[200] > 20, "flat land");
    }

    /** Worlds of any seed start on the surface of a road, on dry ground, outside a city. */
    @Test
    void startOnRoad() {
        for (final TerrainSettings s : new TerrainSettings[] {VAST, RiverTest.PLANET})
            Arrays.stream(s == VAST ? new long[] {SEED, 42L, 1L, -7L, 123456789L} : new long[] {42L, 1L}).parallel().forEach(seed -> {
                final TerrainModel m = TerrainModel.get(seed, s);
                final PlanetTerrain pt = m.planetTerrain();
                final int i = pt.planet.continents.nearest(0, m.planet().half / 2);
                final float[] r = m.roadStart((int) pt.planet.continents.cx[i], (int) pt.planet.continents.cz[i]);
                assertNotNull(r, "seed " + seed + " has a road to start on");
                final Column c = m.column((int) r[0], (int) r[1]);
                System.out.printf("seed %d: start %.0f %.0f %.0f, road class %d%n", seed, r[0], r[2], r[1], c.roadClass);
                assertTrue(c.roadClass >= 2 && c.city == 0, "on a road, outside the city");
                assertTrue(r[2] >= 62 && c.lakeLevel != c.lakeLevel && c.riverKind == 0, "dry");
            });
    }

    /** Cities come in many outlines; none of the shapes is a circle. */
    @Test
    void cityShapes() {
        final Civ civ = civ(vast());
        final int[] shapes = new int[Civ.City.SHAPES.length];
        int round = 0;
        for (final Civ.City c : civ.cities) {
            shapes[c.shape]++;
            // distance from the centre to the edge of the built-up area, all the way round
            float lo = Float.MAX_VALUE, hi = 0f;
            for (int k = 0; k < 72; k++) {
                float edge = 0f;
                for (float d = 0; d < c.reach; d += 8f) {
                    final float b = CityPlan.covers(c, (int) (c.x + Math.cos(k * Math.PI / 36) * d), (int) (c.z + Math.sin(k * Math.PI / 36) * d));
                    if (b == b)
                        edge = d;
                }
                lo = Math.min(lo, edge);
                hi = Math.max(hi, edge);
            }
            if (hi < lo * 1.35f) {
                round++;
                System.out.printf("  nearly round: %s at %d %d, edge %.0f to %.0f%n", Civ.City.SHAPES[c.shape], c.x, c.z, lo, hi);
            }
        }
        int kinds = 0;
        for (int k = 0; k < shapes.length; k++) {
            System.out.printf("%s %d  ", Civ.City.SHAPES[k], shapes[k]);
            if (shapes[k] > 0)
                kinds++;
        }
        System.out.println();
        assertTrue(kinds >= 6, "many shapes");
        assertTrue(round <= civ.cities.length / 10, "round cities");
    }
}
