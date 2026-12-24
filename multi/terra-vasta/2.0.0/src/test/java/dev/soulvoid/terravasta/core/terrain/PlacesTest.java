package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Public places and villages in the cities, and /locate for everything; pictures of each with -Dtv.maps=true. */
class PlacesTest {

    private static TerrainModel m;
    private static Civ civ;
    private static final String[] KINDS = {"mall", "shops", "park", "police", "fire", "hospital", "village"};

    @BeforeAll
    static void world() {
        m = TerrainModel.get(CountryTest.SEED, CountryTest.VAST);
        civ = m.planetTerrain().civ(m.planetTerrain().planet.continents.nearest(CountryTest.X, CountryTest.Z));
    }

    /** The places of a kind nearest the middle of a city, at most {@code n}. */
    private static List<PublicPlan.Place> some(final Civ.City c, final int kind, final int n) {
        final List<PublicPlan.Place> l = new ArrayList<>();
        for (int r = 0; r < 60 && l.size() < n; r++)
            for (int j = -r; j <= r; j++)
                for (int i = -r; i <= r; i++)
                    if (Math.max(Math.abs(i), Math.abs(j)) == r)
                        for (final PublicPlan.Place p : PublicPlan.cell(c, i * PublicPlan.CELL, j * PublicPlan.CELL).places())
                            if (p.kind == kind && (kind != PublicPlan.PARK || p.w > 80) && l.size() < n)
                                l.add(p);
        return l;
    }

    private static final int UP = 64, DOWN = 8;

    /** The blocks of a square of ground: codes by x, y, z; 0 is air, -1 the untouched ground. */
    private record Blocks(int x0, int z0, int n, int g, int[] code, List<int[]> creatures) {
        int at(final int x, final int y, final int z) {
            return x < 0 || z < 0 || x >= n || z >= n || y < -DOWN || y >= UP ? 0 : code[(y + DOWN) * n * n + z * n + x];
        }
    }

    private static Blocks blocks(final PublicPlan.Place p, final int margin) {
        final double mx = p.x(p.w / 2.0, p.d / 2.0), mz = p.z(p.w / 2.0, p.d / 2.0);
        final int half = (int) Math.ceil(Math.hypot(p.w, p.d) / 2) + margin, x0 = (int) Math.floor(mx) - half >> 4 << 4, z0 = (int) Math.floor(mz) - half >> 4 << 4;
        final int n = (2 * half + 31) >> 4 << 4, g = p.c.ground - 1;
        final Blocks b = new Blocks(x0, z0, n, g, new int[n * n * (UP + DOWN)], java.util.Collections.synchronizedList(new ArrayList<>()));
        java.util.Arrays.fill(b.code, 0, n * n * (DOWN + 1), -1);
        java.util.stream.IntStream.range(0, n / 16 * (n / 16)).parallel().forEach(k -> m.ruins(x0 + k % (n / 16) * 16, z0 + k / (n / 16) * 16, (x, y, z, code) -> {
            final int i = x - x0, j = z - z0, e = y - g;
            if (i < 0 || j < 0 || i >= n || j >= n || e < -DOWN || e >= UP)
                return;
            if (Mat.id(code) >= Mat.CREATURES)
                b.creatures.add(new int[] {i, e, j, Mat.id(code)});
            else
                b.code[(e + DOWN) * n * n + j * n + i] = code;
        }));
        return b;
    }

    private static boolean solid(final int code) {
        final int id = Mat.id(Math.max(0, code));
        return code == -1 || id != 0 && id != Mat.VINE && id != Mat.SHORT_GRASS && id != Mat.FERN && id != Mat.MOSS_CARPET && id != Mat.COBWEB && id != Mat.LADDER
            && id != Mat.TORCH && id != Mat.LANTERN && id != Mat.RED_CARPET && id != Mat.BROWN_CARPET && id != Mat.WHITE_CARPET && id != Mat.WHEAT
            && id != Mat.CARROTS && id != Mat.POTATOES && id != Mat.BEETROOTS && id != Mat.PLATE && id != Mat.OAK_DOOR && id != Mat.SPRUCE_DOOR;
    }

    private static boolean bed(final int code) {
        final int id = Mat.id(Math.max(0, code));
        return id == Mat.WHITE_BED || id == Mat.RED_BED || id == Mat.BROWN_BED;
    }

    /** Every kind is there, in cities only, off the main roads; beds and doors are whole, water stays in, loot is there. */
    @Test
    void places() throws Exception {
        Civ.City city = null, turned = null;
        for (final Civ.City c : civ.cities) {
            if (Math.abs(c.sin * c.cos) < 1e-3f && (city == null || c.across > city.across))
                city = c;
            if (Math.abs(c.sin * c.cos) > 0.2f && (turned == null || c.across > turned.across))
                turned = c;
        }
        assertNotNull(city);
        final List<org.junit.jupiter.api.function.Executable> wrong = new ArrayList<>();
        for (final Civ.City c : turned == null ? new Civ.City[] {city} : new Civ.City[] {city, turned})
            for (int kind = 0; kind < KINDS.length; kind++) {
                final List<PublicPlan.Place> l = some(c, kind, 3);
                assertEquals(3, l.size(), KINDS[kind] + "s in the city at " + c.x + " " + c.z);
                final Map<Integer, Integer> loot = new HashMap<>();
                int beds = 0, half = 0, spills = 0, folk = 0, stuck = 0, roads = 0, doors = 0;
                for (final PublicPlan.Place p : l) {
                    final Blocks b = blocks(p, kind == PublicPlan.VILLAGE ? 70 : 4);
                    for (int z = 0; z < b.n; z++)
                        for (int x = 0; x < b.n; x++) {
                            final double u = c.u(b.x0 + x + 0.5, b.z0 + z + 0.5), v = c.v(b.x0 + x + 0.5, b.z0 + z + 0.5);
                            final boolean in = u >= p.u0 && v >= p.v0 && u < p.u0 + p.w && v < p.v0 + p.d;
                            if (in && (x & 3) == 0 && (z & 3) == 0 && m.column(b.x0 + x, b.z0 + z).roadClass >= 2)
                                roads++;
                            for (int y = -DOWN + 1; y < UP - 1; y++) {
                                final int code = b.at(x, y, z), id = Mat.id(Math.max(0, code));
                                if (code <= 0 || x == 0 || z == 0 || x == b.n - 1 || z == b.n - 1)
                                    continue;
                                if (Mat.table(code) > 0)
                                    loot.merge(Mat.table(code), 1, Integer::sum);
                                if (bed(code)) {
                                    final int d = Mat.dir(code), way = Mat.links(code) == 1 ? -1 : 1, other = b.at(x + way * PublicPlan.DX[d], y, z + way * PublicPlan.DZ[d]);
                                    beds++;
                                    if (Mat.id(Math.max(0, other)) != id || Mat.dir(other) != d || Mat.links(other) == Mat.links(code))
                                        half++;
                                }
                                if (id == Mat.OAK_DOOR || id == Mat.SPRUCE_DOOR) {
                                    doors++;
                                    final int other = b.at(x, Mat.links(code) == 1 ? y - 1 : y + 1, z);
                                    assertEquals(id, Mat.id(Math.max(0, other)), "half a door");
                                }
                                if (id == Mat.WATER)
                                    for (int k = 0; k < 5; k++) {
                                        final int o = k == 4 ? b.at(x, y - 1, z) : b.at(x + PublicPlan.DX[k], y, z + PublicPlan.DZ[k]);
                                        if (!solid(o) && Mat.id(Math.max(0, o)) != Mat.WATER) {
                                            spills++;
                                            System.out.printf("water beside %d at %d %d %d, %.1f %.1f in the place of %d x %d; below: %s%n", Mat.id(Math.max(0, o)), b.x0 + x, y, b.z0 + z,
                                                u - p.u0, v - p.v0, p.w, p.d, CityTunnels.where(c, b.x0 + x, b.z0 + z));
                                        }
                                    }
                            }
                        }
                    for (final int[] e : b.creatures) {
                        if (e[3] <= Mat.CHILD)
                            folk++;
                        if (solid(b.at(e[0], e[1], e[2])) || solid(b.at(e[0], e[1] + 1, e[2])) || !solid(b.at(e[0], e[1] - 1, e[2])))
                            stuck++;
                    }
                }
                System.out.printf("%-8s in the %s city: beds %d (%d halves broken), doors %d, water let out %d, people %d (%d creatures stuck), loot %s%n", KINDS[kind],
                    c == city ? "straight" : "turned", beds / 2, half, doors, spills, folk, stuck, loot);
                if (Boolean.getBoolean("tv.maps"))
                    picture(blocks(l.get(0), kind == PublicPlan.VILLAGE ? 70 : 6), l.get(0), KINDS[kind] + (c == city ? "" : "_turned"));
                final int kd = kind, rd = roads, hf = half, sp = spills, st = stuck, fk = folk, bd = beds, dr = doors;
                wrong.add(() -> check(kd, rd, hf, sp, st, fk, bd, dr, loot));
            }
        assertAll(wrong);
    }

    private static void check(final int kind, final int roads, final int half, final int spills, final int stuck, final int folk, final int beds, final int doors,
                              final Map<Integer, Integer> loot) {
        assertEquals(0, roads, "a main road through a " + KINDS[kind]);
        assertEquals(0, half, "half a bed in a " + KINDS[kind]);
        assertEquals(0, spills, "water runs out of a " + KINDS[kind]);
        assertEquals(0, stuck, "someone is stuck in a wall of a " + KINDS[kind]);
        final int table = new int[] {Mat.LOOT_MALL, Mat.LOOT_SHOP, 0, Mat.LOOT_POLICE, Mat.LOOT_FIRE, Mat.LOOT_HOSPITAL, Mat.LOOT_VILLAGE}[kind];
        assertTrue(table == 0 || loot.getOrDefault(table, 0) >= 3, "nothing to find in a " + KINDS[kind]);
        if (kind == PublicPlan.VILLAGE) {
            assertTrue(folk >= 3 * 8 && folk <= 3 * 60, "people of three villages: " + folk);
            assertTrue(beds / 2 >= folk - 6, "beds for them");
            assertTrue(doors > 0, "doors");
        } else
            assertEquals(0, folk, "nobody lives in a " + KINDS[kind]);
    }

    /** Villages of people are found in cities alone: no town has one. */
    @Test
    void villagesOnlyInCities() {
        final CityPlan.Spot o = new CityPlan.Spot();
        int towns = 0;
        for (int k = -1; k <= 1; k++)
            for (final Civ.City t : civ.rural(Math.floorDiv(CountryTest.X, civ.net.cell) + k, Math.floorDiv(CountryTest.Z, civ.net.cell)).towns) {
                towns++;
                for (int z = (int) -t.reach; z < t.reach; z += 5)
                    for (int x = (int) -t.reach; x < t.reach; x += 5) {
                        CityPlan.spot(t, t.x + x, t.z + z, o);
                        assertNull(o.village);
                        assertNull(o.place);
                    }
            }
        System.out.println("towns looked through: " + towns);
        final Civ.City c = civ.cities[0];
        CityPlan.spot(c, (int) (c.x + 1.5 * c.reach), c.z, o);
        assertNull(o.village);
    }

    /** /locate finds every kind of thing, where it says it is, and reasonably soon. */
    @Test
    void locate() {
        for (int k = 0; k < Landmarks.NAMES.length; k++) {
            assertEquals(k, Landmarks.kind(Landmarks.NAMES[k]));
            final long t0 = System.nanoTime();
            final float[] f = m.nearestLandmark(k, CountryTest.X, CountryTest.Z);
            final long ms = (System.nanoTime() - t0) / 1_000_000;
            assertNotNull(f, "no " + Landmarks.NAMES[k]);
            System.out.printf("%-20s %9.0f %9.0f, %6.1f km away, ground %4.0f, %5d ms%n", Landmarks.NAMES[k], f[0], f[1],
                Math.hypot(f[0] - CountryTest.X, f[1] - CountryTest.Z) / 1000, f[2], ms);
            // the first one builds the continents round here as well; the server gives up at 60 s
            assertTrue(ms < (k == 0 ? 45_000 : 25_000), "the server cannot wait that long");
            final int x = (int) Math.floor(f[0]), z = (int) Math.floor(f[1]);
            assertEquals(m.column((int) CountryTest.X, (int) CountryTest.Z).continentId, m.column(x, z).continentId, "none on this continent");
            final Civ.City c = civ.settlement(x, z);
            if (k <= Landmarks.HOUSE) {
                assertNotNull(c, "not in a settlement");
                assertEquals(k == Landmarks.TOWN, c.town);
            }
            final CityPlan.Spot o = new CityPlan.Spot();
            if (k >= Landmarks.VILLAGE && k <= Landmarks.HOUSE) {
                CityPlan.spot(c, x, z, o);
                assertEquals(k < Landmarks.TOWER ? 5 : 4, o.kind, Landmarks.NAMES[k]);
                if (k < Landmarks.TOWER)
                    assertEquals(new int[] {6, 0, 1, 2, 3, 4, 5}[k - Landmarks.VILLAGE], o.place.kind);
            }
            if (k == Landmarks.FARM)
                assertNotNull(civ.farm(x, z));
            if (k >= Landmarks.SITE && k < Landmarks.TUNNEL)
                assertEquals(k - Landmarks.SITE, Civ.site(civ.tile(x, z), x, z).kind);
        }
        assertEquals(-1, Landmarks.kind("nothing"));
    }

    // ------------------------------------------------------------------ pictures

    /** The place from above the front left, and its two lowest storeys from above. */
    private static void picture(final Blocks b, final PublicPlan.Place p, final String name) throws Exception {
        final int n = b.n, s = 4;
        final BufferedImage img = new BufferedImage(2 * n * s + 40, n * s + UP * 5 + 40, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x9FBEDC));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        // look along the diagonal from the front of the place
        final double fx = p.x(p.w / 2.0, 0) - p.x(p.w / 2.0, p.d), fz = p.z(p.w / 2.0, 0) - p.z(p.w / 2.0, p.d);
        final boolean rx = fx + 0.3 * fz < 0, rz = fz - 0.3 * fx < 0;
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                final int x = rx ? n - 1 - i : i, z = rz ? n - 1 - j : j;
                final double u = p.c.u(b.x0 + x + 0.5, b.z0 + z + 0.5) - p.u0, v = p.c.v(b.x0 + x + 0.5, b.z0 + z + 0.5) - p.v0;
                final int out = p.kind == PublicPlan.VILLAGE ? 76 : 3;
                if (u < -out || v < -out || u > p.w + out || v > p.d + out)
                    continue;
                for (int y = 0; y < UP; y++) {
                    final int code = b.at(x, y, z);
                    if (code == 0 || Mat.id(Math.max(0, code)) == Mat.MOSS_CARPET || Mat.id(Math.max(0, code)) == Mat.SHORT_GRASS)
                        continue;
                    final int c = colour(code), px = (i - j + n) * s, py = (i + j) * s / 2 + UP * 5 - y * 5;
                    g.setColor(new Color(c));
                    g.fillPolygon(new int[] {px - s, px, px + s, px}, new int[] {py, py - s / 2, py, py + s / 2}, 4);
                    g.setColor(new Color(c).darker());
                    g.fillPolygon(new int[] {px, px + s, px + s, px}, new int[] {py + s / 2, py, py + 5, py + s / 2 + 5}, 4);
                    g.setColor(new Color(c & 0xFEFEFE).darker().darker());
                    g.fillPolygon(new int[] {px - s, px, px, px - s}, new int[] {py, py + s / 2, py + s / 2 + 5, py + 5}, 4);
                }
            }
        g.dispose();
        new File("build/maps").mkdirs();
        final int r = (p.w + p.d) * 2 + (p.kind == PublicPlan.VILLAGE ? 640 : 60), mx = n * s, my = n * s / 2 + UP * 5;
        final int left = Math.max(0, mx - r), low = Math.max(0, my - r / 2 - 200), wide = Math.min(img.getWidth(), mx + r) - left, high = Math.min(img.getHeight(), my + r / 2 + 40) - low;
        ImageIO.write(img.getSubimage(left, low, wide, high), "png", new File("build/maps/place_" + name + ".png"));
        final BufferedImage plan = new BufferedImage(2 * n * 3, n * 3, BufferedImage.TYPE_INT_RGB);
        for (int f = 0; f < 2; f++)
            for (int z = 0; z < 3 * n; z++)
                for (int x = 0; x < 3 * n; x++) {
                    int c = 0;
                    final int lo = f == 0 ? 0 : p.kind == PublicPlan.MALL ? 7 : p.kind == PublicPlan.VILLAGE || p.kind == PublicPlan.FIRE ? 4 : 5;
                    for (int y = lo; y <= lo + 2; y++)
                        if (b.at(x / 3, y, z / 3) != 0)
                            c = colour(b.at(x / 3, y, z / 3));
                    for (final int[] e : b.creatures)
                        if (e[0] == x / 3 && e[2] == z / 3 && e[1] >= lo && e[1] < lo + 4)
                            c = 0xFF00FF;
                    plan.setRGB(f * 3 * n + x, z, c);
                }
        ImageIO.write(plan, "png", new File("build/maps/plan_" + name + ".png"));
    }

    private static int colour(final int code) {
        if (code == -1)
            return 0x6E9A4A;
        final String id = Mat.IDS[Mat.id(code)];
        final String[][] by = {{"white_t", "D1B2A1"}, {"light_gray", "9A9A94"}, {"light_blue", "2389C6"}, {"white", "DADFE0"}, {"red_", "8E2121"}, {"blue", "2D2F8F"},
            {"yellow", "F0AF15"}, {"orange", "E06101"}, {"green", "495B24"}, {"brown", "604028"}, {"black", "10101A"}, {"cyan", "4C7F99"}, {"gray", "46494D"}, {"grass_b", "6E9A4A"},
            {"short", "7FB050"}, {"fern", "5F9040"}, {"leaves", "3F6F25"}, {"vine", "3F6F25"}, {"moss", "5C7030"}, {"water", "3355CC"}, {"glass", "B8D4DA"}, {"dark_oak", "42301A"},
            {"spruce", "735531"}, {"birch", "C5B57B"}, {"jungle", "A07351"}, {"acacia", "A85A32"}, {"oak", "A2834F"}, {"brick", "7A7979"}, {"path", "94783E"}, {"dirt", "79553A"},
            {"farmland", "52301A"}, {"wheat", "C9B14A"}, {"carrot", "D9831F"}, {"potato", "7FA04A"}, {"beet", "8F3A3A"}, {"hay", "B8960F"}, {"quartz", "ECE6DF"}, {"sand", "DBCFA3"},
            {"chest", "FF9900"}, {"barrel", "A9713A"}, {"lantern", "FFE070"}, {"torch", "FFE070"}, {"bell", "FFD700"}, {"campfire", "FF5000"}, {"poppy", "FF2020"},
            {"dandelion", "FFFF30"}, {"cornflower", "5070FF"}, {"bars", "B0B0B8"}, {"podzol", "5B3F18"}, {"terracotta", "985E43"}, {"melon", "6F9020"}, {"pumpkin", "D07A10"}};
        if (id.equals("minecraft:bricks") || id.equals("minecraft:brick_stairs"))
            return 0x966153;
        for (final String[] c : by)
            if (id.contains(c[0]))
                return Integer.parseInt(c[1], 16);
        return 0x808080;
    }
}
