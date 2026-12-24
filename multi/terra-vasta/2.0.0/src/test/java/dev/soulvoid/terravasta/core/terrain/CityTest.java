package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.soulvoid.terravasta.core.planet.Continents;

/** Planet cities and roads: present on every continent, joined by roads; a top-down render with -Dtv.maps=true. */
class CityTest {

    static final TerrainSettings PLANET = RiverTest.PLANET;

    /** /locate: the nearest city is a real city, on land, and no farther than the nearest one on the closest continent. */
    @Test
    void nearestCity() {
        final TerrainModel m = TerrainModel.get(Long.getLong("tv.seed", 42L), PLANET);
        final PlanetTerrain pt = m.planetTerrain();
        final Continents cs = pt.planet.continents;
        for (final int[] p : new int[][] {{0, 0}, {1_500_000, -2_000_000}, {-6_000_000, 5_000_000}}) {
            final long t0 = System.nanoTime();
            final float[] c = m.nearestCity(p[0], p[1]);
            assertNotNull(c, "a city exists");
            final double d = Math.hypot(c[0] - p[0], c[1] - p[1]);
            System.out.printf("nearest city to %d %d: %.0f %.0f (ground %.0f), %.0f km, %d ms%n", p[0], p[1], c[0], c[1], c[2], d / 1000,
                (System.nanoTime() - t0) / 1_000_000);
            boolean real = false;
            for (int k = 0; k < cs.count && !real; k++)
                for (final Civ.City city : pt.civ(k).cities)
                    real |= city.x == c[0] && city.z == c[1];
            assertTrue(real, "is one of the cities");
            assertTrue(c[2] > PLANET.seaLevel(), "on land");
            int near = 0;
            for (int k = 1; k < cs.count; k++)
                if (Math.hypot(cs.cx[k] - p[0], cs.cz[k] - p[1]) < Math.hypot(cs.cx[near] - p[0], cs.cz[near] - p[1]))
                    near = k;
            for (final Civ.City city : pt.civ(near).cities)
                assertTrue(Math.hypot(city.x - p[0], city.z - p[1]) >= d - 1, "a nearer city on the closest continent");
        }
    }

    /** Columns inside a city are city ground (flattened, marked), on every city of a continent. */
    @Test
    void cityColumns() {
        final TerrainModel m = TerrainModel.get(Long.getLong("tv.seed", 42L), PLANET);
        final PlanetTerrain pt = m.planetTerrain();
        int bad = 0, n = 0;
        for (final Civ.City c : pt.civ(0).cities) {
            final Column col = m.column(c.x + 9, c.z + 9);
            n++;
            if (col.city == 0 || Math.abs(col.height - c.ground) > 0.6f) {
                bad++;
                System.out.printf("city at %d %d r %.0f ground %d: column continent %d height %.1f city %d river %.2f%n", c.x, c.z, c.r,
                    c.ground, col.continentId, col.height, col.city, col.river);
            }
        }
        System.out.printf("city columns: %d of %d not city%n", bad, n);
        assertEquals(0, bad, "columns inside cities that are not city");
    }

    /** The autotest's vast world (seed and settings of vast_planet.json): the city by spawn is city ground. */
    @Test
    void vastWorldCity() {
        final TerrainSettings vast = new TerrainSettings(63, -4096, 28672, 786432, 3000f, 12000f, 1f, -0.15f, true, 8, 3, 8_380_000);
        final TerrainModel m = TerrainModel.get(-56418855333556571L, vast);
        final float[] c = m.nearestCity(1581628, -3235736);
        System.out.printf("vast: nearest city %s%n", java.util.Arrays.toString(c));
        Civ.City city = null;
        for (final Civ.City k : m.planetTerrain().civ(m.column((int) c[0], (int) c[1]).continentId).cities)
            if (k.x == c[0] && k.z == c[1])
                city = k;
        System.out.printf("vast: city %s on the centre column's continent%n", city == null ? "NOT" : "found");
        for (int d = 0; d <= 600; d += 100) {
            final Column col = m.column((int) c[0] - d, (int) c[1]);
            System.out.printf("  %d west: height %.1f city %d continent %d river %.2f%n", d, col.height, col.city, col.continentId, col.river);
        }
        assertNotNull(city, "the city belongs to the continent it stands on");
        final Column in = m.column((int) c[0] - 60, (int) c[1]);
        assertEquals(1, in.city, "inside the city");
        assertEquals(city.ground, in.height, 0.6f, "city ground is level (ruins stand only there)");
    }

    /** Cities are as big as real ones (12 to 57 km across), stand on level dry ground, and rivers and roads run through them. */
    @Test
    void realSizes() throws Exception {
        final TerrainModel m = TerrainModel.get(CountryTest.SEED, CountryTest.VAST);
        final PlanetTerrain pt = m.planetTerrain();
        final Civ civ = pt.civ(pt.planet.continents.nearest(CountryTest.X, CountryTest.Z));
        int full = 0;
        Civ.City big = civ.cities[0];
        for (final Civ.City c : civ.cities) {
            final long t0 = System.nanoTime();
            final int n = c.size();
            final double built = 2 * Math.sqrt((double) n * c.pu * c.pv / Math.PI);
            int water = 0;
            for (int bv = -c.bnv; bv <= c.bnv; bv++)
                for (int bu = -c.bn; bu <= c.bn; bu++)
                    if (c.water(bu, bv))
                        water++;
            System.out.printf("%-9s %5.1f km across drawn, %5.1f built, reach %5.1f, %7d street blocks, %6d under rivers, ground %d, %d ms%n", Civ.City.SHAPES[c.shape],
                c.across / 1000, built / 1000, c.reach / 1000, n, water, c.ground, (System.nanoTime() - t0) / 1_000_000);
            assertTrue(c.reach < Civ.City.MAX_REACH, "reach");
            assertTrue(built > 0.6 * c.across, "most of the city is built at " + c.x + " " + c.z);
            if (c.across >= Civ.City.MIN_ACROSS)
                full++;
            if (c.across > big.across)
                big = c;
        }
        assertTrue(full >= civ.cities.length * 0.8, "cities of real size: " + full + " of " + civ.cities.length);
        assertTrue(big.across > 35_000f, "a really big one");

        // the columns of its streets and houses are level and dry
        final java.util.Random rnd = new java.util.Random(5);
        for (final Civ.City c : new Civ.City[] {big, civ.cities[0], civ.cities[civ.cities.length - 1]}) {
            int in = 0, good = 0, road = 0;
            final CityPlan.Spot o = new CityPlan.Spot();
            for (int k = 0; k < 60_000; k++) {
                final int x = c.x + (int) ((rnd.nextFloat() - 0.5f) * 2f * c.reach), z = c.z + (int) ((rnd.nextFloat() - 0.5f) * 2f * c.reach);
                CityPlan.spot(c, x, z, o);
                if (o.kind != 4)
                    continue;
                in++;
                final Column col = m.column(x, z);
                if (col.city != 0 && Math.abs(col.height - c.ground) < 0.6f && col.lakeLevel != col.lakeLevel && col.riverKind == 0)
                    good++;
                if (col.roadClass >= 2)
                    road++;
            }
            System.out.printf("city at %d %d: %d building columns, %d level and dry, %d with a main road through them%n", c.x, c.z, in, good, road);
            assertTrue(good > in * 0.995, "buildings on level dry ground");
            assertEquals(0, road, "roads through buildings");
        }

        // the far terrain asks for the whole view at once
        // the networks of the other continents in view are built the first time too, cities or not
        final long tc = System.nanoTime();
        m.farBuildings(big.x - 16_000, big.z - 16_000, big.x + 16_000, big.z + 16_000, 1_000f, (x, z, hw, h, wall, roof, shape) -> true);
        final Continents cs = pt.planet.continents;
        int view = 0;
        for (int i = 0; i < cs.count; i++)
            if (Math.hypot(big.x - cs.cx[i], big.z - cs.cz[i]) < cs.bound[i] + 20_000)
                view++;
        System.out.printf("%d continents in view, and the tall boxes: %d ms%n", view, (System.nanoTime() - tc) / 1_000_000);
        big.parts.clear();
        final long tr = System.nanoTime();
        final int nr = civ.roads.near(big.x, big.z, 18_000).size();
        System.out.printf("%d main roads of the biggest city: %d ms%n", nr, (System.nanoTime() - tr) / 1_000_000);
        for (int pass = 0; pass < 2; pass++) {
            final long t0 = System.nanoTime();
            final int[] n = new int[2];
            // the whole of the last ring with trees, houses and all
            m.farBuildings(big.x - 4_096, big.z - 4_096, big.x + 4_096, big.z + 4_096, 0f, (x, z, hw, h, wall, roof, shape) -> ++n[0] < 1_000_000);
            m.farBuildings(big.x - 1_000, big.z - 1_000, big.x + 1_000, big.z + 1_000, 0f, (x, z, hw, h, wall, roof, shape) -> ++n[1] < 16_384);
            if (pass == 1)
                assertTrue(System.nanoTime() - t0 < 5_000_000_000L, "far boxes are kept");
            System.out.printf("far boxes: %d within 4 km, %d within 1 km (%d ms)%n", n[0], n[1], (System.nanoTime() - t0) / 1_000_000);
            assertTrue(n[0] > 500 && n[1] > 500, "boxes");
            assertTrue(n[0] < 196_608, "room for every building as far as the trees go"); // FarBiomes.STRUCTURE_CAP
        }
        for (int style = 0; style < CityStyle.NAMES.length; style++) {
            final int st = style;
            final Civ.City c = java.util.Arrays.stream(civ.cities).filter(k -> k.style == st).max(java.util.Comparator.comparingDouble(k -> k.across)).orElse(null);
            if (c == null)
                continue;
            final int[] n = new int[1];
            m.farBuildings(c.x - 4_096, c.z - 4_096, c.x + 4_096, c.z + 4_096, 0f, (x, z, hw, h, wall, roof, shape) -> ++n[0] < 1_000_000);
            System.out.printf("%s city: %d far boxes within 4 km%n", CityStyle.NAMES[style], n[0]);
            assertTrue(n[0] < 196_608, "room for every building of a " + CityStyle.NAMES[style] + " city");
        }
        final long t1 = System.nanoTime();
        final int[] deck = new int[1];
        IntStream.range(0, 400).forEach(i -> m.ruins(((civ.cities[0].x >> 4) + i % 20) << 4, ((civ.cities[0].z >> 4) + i / 20) << 4, (x, y, z, code) -> deck[0]++));
        System.out.printf("400 downtown chunks: %d ms%n", (System.nanoTime() - t1) / 1_000_000);

        if (!Boolean.getBoolean("tv.maps"))
            return;
        new File("build/planet-maps").mkdirs();
        // the whole of the biggest city, and 2.4 km of it where a river runs through
        ImageIO.write(plan(m, big.x, big.z, (int) (2 * big.reach / 1600) + 1, 1600), "png", new File("build/planet-maps/city-whole.png"));
        for (final Civ.City c : civ.cities) {
            for (int bv = 0; bv < c.bnv; bv++)
                if (c.water(3, bv) && c.block(3, bv - 1) == c.block(3, bv - 1)) {
                    final float u = 3 * c.pu, v = bv * c.pv;
                    ImageIO.write(plan(m, Math.round(c.x + u * c.cos - v * c.sin), Math.round(c.z + u * c.sin + v * c.cos), 2, 1600), "png", new File("build/planet-maps/city-river.png"));
                    return;
                }
        }
    }

    /** What a square looks like from above, {@code step} blocks a pixel: the land, and what is built on it. */
    static BufferedImage plan(final TerrainModel m, final int cx, final int cz, final int step, final int N) {
        final BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, N / 16).parallel().forEach(tz -> {
            final java.util.HashMap<Long, int[]> chunks = new java.util.HashMap<>(); // top blocks, chunk by chunk
            for (int j = tz * 16; j < tz * 16 + 16; j++)
                for (int i = 0; i < N; i++) {
                    final int x = cx + (i - N / 2) * step, z = cz + (j - N / 2) * step;
                    final Column c = m.column(x, z);
                    int rgb = c.lakeLevel > c.height || c.height < 63 ? 0x2f6fb3 : c.roadClass >= 2 ? 0xff4040 : 0x6a9a3a;
                    if (step <= 2 && !(c.lakeLevel > c.height)) {
                        // the blocks themselves
                        final int[] top = chunks.computeIfAbsent(((long) (x >> 4) << 32) ^ (z >> 4 & 0xffffffffL), k -> {
                            final int[] a = new int[512];
                            m.ruins(x & ~15, z & ~15, (bx, y, bz, code) -> {
                                final int q = (bz & 15) * 16 + (bx & 15);
                                if (y + 10_000 > a[q] && Mat.id(code) != Mat.AIR && Mat.id(code) != Mat.VINE) {
                                    a[q] = y + 10_000;
                                    a[q + 256] = Mat.id(code);
                                }
                            });
                            return a;
                        });
                        final int q = (z & 15) * 16 + (x & 15);
                        if (top[q] > 0)
                            rgb = color(top[q + 256]);
                    } else if (c.city != 0 && c.roadClass < 2)
                        rgb = c.cityT < 0.29f ? 0x303038 : c.cityT < 0.55f ? 0x8a7060 : 0xb8a890;
                    img.setRGB(i, j, rgb);
                }
        });
        return img;
    }

    @Test
    void citiesAndRoads() throws Exception {
        final long seed = Long.getLong("tv.seed", 42L);
        final TerrainModel m = TerrainModel.get(seed, PLANET);
        final PlanetTerrain pt = m.planetTerrain();
        final Continents cs = pt.planet.continents;
        int cities = 0, roads = 0;
        double roadLen = 0;
        for (int c = 0; c < Math.min(cs.count, 4); c++) {
            final long t0 = System.nanoTime();
            final Civ civ = pt.civ(c);
            final RoadNet r = civ.roads;
            int stretches = 0;
            for (int i = 0; i < r.nx * r.nz; i++)
                for (int d = 0; d < 4; d++)
                    if (r.cls(i, d) >= 0) {
                        stretches++;
                        roadLen += Math.hypot(r.px[i] - r.px[r.step(i, d)], r.pz[i] - r.pz[r.step(i, d)]);
                    }
            System.out.printf("continent %d: %d cities, %d road stretches (%d ms)%n", c, civ.cities.length, stretches, (System.nanoTime() - t0) / 1_000_000);
            cities += civ.cities.length;
            roads += stretches;
            for (final Civ.City city : civ.cities)
                assertTrue(city.reach <= Civ.City.MAX_REACH && city.reach > city.r * 0.7f && city.across >= 3_000f, "size of the city at " + city.x + " " + city.z);
        }
        System.out.printf("cities %d, roads %d, road length %.0f km%n", cities, roads, roadLen / 1000);
        assertTrue(cities >= 8, "cities");
        assertTrue(roads >= cities / 2, "roads");

        if (!Boolean.getBoolean("tv.maps"))
            return;
        final Civ civ = pt.civ(0);
        Civ.City big = civ.cities[0];
        for (final Civ.City c : civ.cities)
            if (c.across < big.across)
                big = c;
        final int N = 2400, x0 = (int) big.x - N / 2, z0 = (int) big.z - N / 2;
        final int[] top = new int[N * N], mat = new int[N * N];
        final long t0 = System.nanoTime();
        IntStream.range(0, N / 16).parallel().forEach(cz -> {
            for (int cx = 0; cx < N / 16; cx++) {
                final int bx = x0 + cx * 16, bz = z0 + cz * 16;
                // the terrain surface first, then the ruins over it
                for (int dz = 0; dz < 16; dz++)
                    for (int dx = 0; dx < 16; dx++) {
                        final Column col = m.column(bx + dx, bz + dz);
                        final int i = (cz * 16 + dz) * N + cx * 16 + dx;
                        top[i] = (int) Math.ceil(col.height) - 1;
                        mat[i] = col.height < 63 || col.lakeLevel == col.lakeLevel ? -1 : -2;
                    }
                m.ruins(bx, bz, (x, y, z, code) -> {
                    final int i = (z - z0) * N + (x - x0);
                    if (i < 0 || i >= N * N)
                        return;
                    final int id = Mat.id(code);
                    if (id == Mat.AIR || id == Mat.VINE || id == Mat.COBWEB) {
                        if (y == top[i] && id == Mat.AIR)
                            top[i] = y - 1;
                        return;
                    }
                    if (y >= top[i]) {
                        top[i] = y;
                        mat[i] = id;
                    }
                });
            }
        });
        System.out.printf("city of size %.0f at %d %d rendered in %d ms%n", big.r, big.x, big.z, (System.nanoTime() - t0) / 1_000_000);
        final BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_RGB);
        for (int z = 0; z < N; z++)
            for (int x = 0; x < N; x++) {
                final int i = z * N + x;
                final int h = top[i], hx = top[z * N + Math.min(N - 1, x + 1)], hz = top[Math.min(N - 1, z + 1) * N + x];
                final float shade = Math.max(0.35f, Math.min(1.25f, 0.85f - (hx - h + hz - h) * 0.12f));
                final int base = color(mat[i]);
                final float lift = Math.min(1f, Math.max(0f, (h - big.ground) / 200f));
                int c = dev.soulvoid.terravasta.core.PlanetTestColors.scale(base, shade * (0.85f + 0.5f * lift));
                img.setRGB(x, z, c);
            }
        new File("build/planet-maps").mkdirs();
        ImageIO.write(img, "png", new File("build/planet-maps/city.png"));
    }

    static int color(final int id) {
        return switch (id) {
            case -1 -> 0x2f6fb3;
            case -2 -> 0x6a9a3a;
            case Mat.GRAY_CONCRETE -> 0x5a5d62;
            case Mat.BLACK_CONCRETE -> 0x2a2c30;
            case Mat.WHITE_CONCRETE -> 0xe8e8e8;
            case Mat.LIGHT_GRAY_CONCRETE, Mat.POLISHED_ANDESITE -> 0x9a9a98;
            case Mat.SMOOTH_STONE, Mat.SMOOTH_SLAB -> 0xa8a8a8;
            case Mat.GRASS, Mat.SHORT_GRASS, Mat.FERN -> 0x5e9a3a;
            case Mat.MOSS, Mat.MOSS_CARPET -> 0x4f7a2a;
            case Mat.BRICKS, Mat.BRICK_STAIRS -> 0x96503f;
            case Mat.TERRACOTTA -> 0x985e43;
            case Mat.WHITE_TERRACOTTA -> 0xd1b2a1;
            case Mat.CYAN_TERRACOTTA -> 0x575b5b;
            case Mat.LIGHT_GRAY_TERRACOTTA -> 0x876a61;
            case Mat.OAK -> 0xa2834f;
            case Mat.SPRUCE, Mat.SPRUCE_STAIRS -> 0x725430;
            case Mat.DARK_OAK, Mat.DARK_OAK_STAIRS, Mat.DARK_OAK_SLAB -> 0x42291a;
            case Mat.GLASS_CYAN -> 0x4c7f99;
            case Mat.GLASS_GRAY -> 0x999999;
            case Mat.GLASS_BLACK -> 0x191919;
            case Mat.GLASS -> 0xc0d8e0;
            case Mat.GRAVEL -> 0x837e7c;
            case Mat.COARSE_DIRT, Mat.DIRT -> 0x77553b;
            default -> 0x7f7f7f;
        };
    }

    /** Farmsteads round the cities and along the roads: level ground, fields of farmland, water and crops, a yard. */
    @Test
    void farms() {
        final TerrainSettings vast = new TerrainSettings(63, -4096, 28672, 786432, 3000f, 12000f, 1f, -0.15f, true, 8, 3, 8_380_000);
        final TerrainModel m = TerrainModel.get(-56418855333556571L, vast);
        final PlanetTerrain pt = m.planetTerrain();
        final int cont = m.column(1748639, -3506172).continentId;
        final Civ civ = pt.civ(cont);
        final java.util.List<Civ.Farm> list = new java.util.ArrayList<>();
        civ.around(1748639, -3506172, 24_000, u -> list.addAll(java.util.Arrays.asList(u.farms)));
        final Civ.Farm[] farms = list.toArray(new Civ.Farm[0]);
        System.out.printf("farms: %d within 24 km%n", farms.length);
        assertTrue(farms.length >= 30, "farms round the city"); // which takes up much of the land itself
        int level = 0, checked = 0;
        final int[] mats = new int[256];
        for (int k = 0; k < farms.length; k += Math.max(1, farms.length / 12)) {
            final Civ.Farm f = farms[k];
            checked++;
            final Column c = m.column(f.x0 + f.w / 2, f.z0 + f.d / 2);
            if (Math.abs(c.height - f.ground) < 0.6f && c.farm != 0)
                level++;
            else
                System.out.printf("  farm %d at %d,%d: height %.1f ground %d farm %d river %.2f lake %.1f%n", k, f.x0, f.z0, c.height, f.ground, c.farm, c.river, c.lakeLevel);
            for (int cz = f.z0 >> 4; cz <= (f.z0 + f.d) >> 4; cz++)
                for (int cx = f.x0 >> 4; cx <= (f.x0 + f.w) >> 4; cx++)
                    m.ruins(cx << 4, cz << 4, (x, y, z, code) -> mats[Mat.id(code)]++);
        }
        final Civ.Farm f0 = farms[0];
        if (Boolean.getBoolean("tv.maps"))
            for (int fk = 0; fk < 3; fk++) {
                final Civ.Farm f = farms[fk * 9];
                final int W = f.w + 20, D = f.d + 20, X0 = f.x0 - 10, Z0 = f.z0 - 10;
                final int[] top = new int[W * D], tid = new int[W * D];
                java.util.Arrays.fill(top, Integer.MIN_VALUE);
                for (int cz = Z0 >> 4; cz <= (Z0 + D) >> 4; cz++)
                    for (int cx = X0 >> 4; cx <= (X0 + W) >> 4; cx++)
                        m.ruins(cx << 4, cz << 4, (x, y, z, code) -> {
                            final int i = x - X0, j = z - Z0;
                            if (i >= 0 && j >= 0 && i < W && j < D && y >= top[j * W + i] && Mat.id(code) != Mat.AIR) {
                                top[j * W + i] = y;
                                tid[j * W + i] = Mat.id(code);
                            }
                        });
                final java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(W * 4, D * 4, java.awt.image.BufferedImage.TYPE_INT_RGB);
                for (int j = 0; j < D; j++)
                    for (int i = 0; i < W; i++) {
                        final int id = tid[j * W + i];
                        final int col = top[j * W + i] == Integer.MIN_VALUE ? 0x5C8A3A : switch (id) {
                            case Mat.FARMLAND -> 0x5A3A22; case Mat.WATER -> 0x3060C0; case Mat.WHEAT -> 0xD8C050; case Mat.CARROTS -> 0xE08030;
                            case Mat.POTATOES -> 0x90B040; case Mat.BEETROOTS -> 0xA03040; case Mat.HAY -> 0xC8A830; case Mat.OAK_FENCE, Mat.SPRUCE_FENCE -> 0x6A4A2A;
                            case Mat.DIRT_PATH, Mat.COARSE_DIRT, Mat.GRAVEL -> 0x9A8060; case Mat.SHORT_GRASS, Mat.FERN -> 0x6AA040; case Mat.PUMPKIN -> 0xE07010;
                            case Mat.DARK_OAK_STAIRS, Mat.DARK_OAK_SLAB, Mat.SPRUCE_STAIRS, Mat.SPRUCE_SLAB -> 0x3A2818;
                            case Mat.STONE_BRICKS, Mat.CRACKED, Mat.MOSSY, Mat.COBBLE -> 0x8A8A8A; default -> 0xC0A080;
                        };
                        for (int b = 0; b < 16; b++)
                            img.setRGB(i * 4 + (b & 3), j * 4 + (b >> 2), col);
                    }
                try {
                    new java.io.File("build/planet-maps").mkdirs();
                    javax.imageio.ImageIO.write(img, "png", new java.io.File("build/planet-maps/farm-" + fk + ".png"));
                } catch (final java.io.IOException ex) {
                    throw new RuntimeException(ex);
                }
            }
        System.out.printf("  first farm at %d,%d size %dx%d ground %d; level centres %d/%d%n", f0.x0, f0.z0, f0.w, f0.d, f0.ground, level, checked);
        System.out.printf("  blocks: farmland %d water %d wheat %d carrots %d potatoes %d beetroot %d hay %d fence %d barn %d%n", mats[Mat.FARMLAND],
            mats[Mat.WATER], mats[Mat.WHEAT], mats[Mat.CARROTS], mats[Mat.POTATOES], mats[Mat.BEETROOTS], mats[Mat.HAY],
            mats[Mat.OAK_FENCE] + mats[Mat.SPRUCE_FENCE], mats[Mat.RED_TERRACOTTA] + mats[Mat.STRIPPED_SPRUCE_LOG]);
        assertTrue(level >= checked * 0.9, "farm ground is level");
        assertTrue(mats[Mat.FARMLAND] > 1000 && mats[Mat.WATER] > 100 && mats[Mat.HAY] > 10, "fields, channels and hay are built");
        assertTrue(mats[Mat.STRIPPED_SPRUCE_LOG] > 50, "barns are built");
        final int[] n = {0};
        m.farBuildings(f0.x0 - 100, f0.z0 - 100, f0.x0 + 400, f0.z0 + 400, 0f, (x, z, hw, h, w, r, s) -> ++n[0] > 0);
        assertTrue(n[0] >= 3, "farm buildings show in the far terrain");
        final float[] c = m.nearestCity(1748639, -3506172);
        final int[] cb = {0, 0};
        m.farBuildings((int) c[0] - 1500, (int) c[1] - 1500, (int) c[0] + 1500, (int) c[1] + 1500, 0f, (x, z, hw, h, w, r, s) -> {
            cb[0]++;
            if (h >= 40f)
                cb[1]++;
            return true;
        });
        System.out.printf("  city far boxes: %d, %d of them 40+ tall%n", cb[0], cb[1]);
        assertTrue(cb[0] > 200 && cb[1] > 5, "city buildings show in the far terrain");
    }

    /** Far rings past the building boxes: city texels are flagged as built ground and rise as a skyline. */
    @Test
    void farCitySkyline() {
        final TerrainSettings vast = new TerrainSettings(63, -4096, 28672, 786432, 3000f, 12000f, 1f, -0.15f, true, 8, 3, 8_380_000);
        final TerrainModel m = TerrainModel.get(-56418855333556571L, vast);
        final float[] c = m.nearestCity(1748639, -3506172);
        for (final int cell : new int[] {64, 128, 256, 1024}) {
            final int tex = 64;
            final FarSample fs = new FarSample((int) c[0] - tex / 2 * cell, (int) c[1] - tex / 2 * cell, cell, tex);
            fs.fill(m, null, 0, tex);
            int built = 0;
            float top = 0f;
            for (int t = 0; t < tex * tex; t++)
                if (fs.h[t * 4 + 3] > 0.5f) {
                    built++;
                    top = Math.max(top, fs.h[t * 4] - c[2]);
                }
            System.out.printf("far cell %d: %d built texels, skyline up to %.0f above the city ground%n", cell, built, top);
            assertTrue(built > 0, "city flagged at cell " + cell);
        }
    }

    /** Small towns can be seen from afar too: their ground and streets near by, every house as a box farther off. */
    @Test
    void farTowns() {
        final TerrainModel m = TerrainModel.get(CountryTest.SEED, CountryTest.VAST);
        final Civ civ = m.planetTerrain().civ(m.planetTerrain().planet.continents.nearest(CountryTest.X, CountryTest.Z));
        final java.util.List<Civ.City> towns = new java.util.ArrayList<>();
        civ.around(CountryTest.X, CountryTest.Z, 24_000, u -> towns.addAll(java.util.Arrays.asList(u.towns)));
        assertFalse(towns.isEmpty(), "towns");
        int boxes = 0;
        for (final Civ.City t : towns.subList(0, Math.min(8, towns.size()))) {
            final int[] n = new int[1];
            final int e = (int) t.reach;
            m.farBuildings(t.x - e, t.z - e, t.x + e, t.z + e, 5f, (x, z, half, height, wall, roof, shape) -> {
                n[0]++;
                assertTrue(height < 25f, "a tower in a town");
                return true;
            });
            boxes += n[0];
            assertTrue(n[0] >= 4, "houses of the town at " + t.x + " " + t.z);
            for (final int cell : new int[] {8, 32, 128, 256}) {
                final int tex = Math.max(8, 2 * e / cell);
                final FarSample fs = new FarSample(t.x - tex / 2 * cell, t.z - tex / 2 * cell, cell, tex);
                fs.fill(m, null, 0, tex);
                int built = 0;
                for (int k = 0; k < tex * tex; k++)
                    if (fs.h[k * 4 + 3] > (cell > 128 ? 0.08f : 0.4f))
                        built++;
                assertTrue(built > 0, "town ground at cell " + cell);
            }
        }
        System.out.printf("%d towns near, %d far boxes in the first few%n", towns.size(), boxes);
    }
}
