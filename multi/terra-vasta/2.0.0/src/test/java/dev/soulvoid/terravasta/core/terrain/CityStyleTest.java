package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The kinds of cities and the tunnels under them; pictures with -Dtv.maps=true. */
class CityStyleTest {

    private static TerrainModel m;
    private static final List<Civ.City> cities = new ArrayList<>();

    @BeforeAll
    static void world() {
        m = TerrainModel.get(CountryTest.SEED, CountryTest.VAST);
        final PlanetTerrain t = m.planetTerrain();
        final var cs = t.planet.continents;
        final int[] near = IntStream.range(0, cs.count).boxed().sorted(java.util.Comparator.comparingDouble(k -> Math.hypot(cs.cx[k] - CountryTest.X, cs.cz[k] - CountryTest.Z)
            - cs.bound[k])).mapToInt(Integer::intValue).toArray();
        for (int k = 0; k < near.length && (k < 1 || styles() < 5 && k < 5); k++)
            cities.addAll(Arrays.asList(t.civ(near[k]).cities));
    }

    private static int styles() {
        return (int) cities.stream().map(c -> c.style).distinct().count();
    }

    /** A block of the world with the ground's level at {@code down}: 0 air, -1 untouched ground. */
    private record Blocks(int x0, int z0, int n, int g, int down, int up, int[] code) {
        int at(final int x, final int y, final int z) {
            return x < 0 || z < 0 || x >= n || z >= n || y < -down || y >= up ? y > 0 ? 0 : -1 : code[((y + down) * n + z) * n + x];
        }
    }

    private static Blocks blocks(final Civ.City c, final int x, final int z, final int n, final int down, final int up) {
        final int x0 = x - n / 2 >> 4 << 4, z0 = z - n / 2 >> 4 << 4, g = CityPlan.floorY(c);
        final Blocks b = new Blocks(x0, z0, n, g, down, up, new int[n * n * (down + up)]);
        Arrays.fill(b.code, 0, n * n * (down + 1), -1);
        IntStream.range(0, n / 16 * (n / 16)).parallel().forEach(k -> m.ruins(x0 + k % (n / 16) * 16, z0 + k / (n / 16) * 16, (bx, y, bz, code) -> {
            final int i = bx - x0, j = bz - z0, e = y - g + down;
            if (i >= 0 && j >= 0 && i < n && j < n && e >= 0 && e < down + up && Mat.id(code) < Mat.CREATURES)
                b.code[(e * n + j) * n + i] = code;
        }));
        return b;
    }

    /** Cities differ: at least four kinds round here, each with its own buildings, and all of it stands on its lot. */
    @Test
    void kinds() throws Exception {
        final int[] count = new int[5];
        for (final Civ.City c : cities)
            count[c.style]++;
        System.out.printf("%d cities: %s %s%n", cities.size(), Arrays.toString(CityStyle.NAMES), Arrays.toString(count));
        assertTrue(styles() >= 4, "kinds of cities");
        final CityPlan.Spot o = new CityPlan.Spot();
        for (int style = 0; style < 5; style++) {
            final int st = style;
            final Civ.City c = cities.stream().filter(k -> k.style == st).findFirst().orElse(null);
            if (c == null)
                continue;
            final int[] kinds = new int[6], special = new int[5];
            final HashSet<Integer> seen = new HashSet<>();
            final java.util.Random rn = new java.util.Random(3);
            for (int n = 0; n < 12_000; n++) {
                final int bu = rn.nextInt(2 * c.bn + 1) - c.bn, bv = rn.nextInt(2 * c.bnv + 1) - c.bnv;
                for (int i = 0; i < 144; i++) {
                    final double u = (bu + (i % 12 + 0.5) / 12) * c.pu, v = (bv + (i / 12 + 0.5) / 12) * c.pv;
                    CityPlan.spot(c, (int) Math.floor(c.x + u * c.cos - v * c.sin), (int) Math.floor(c.z + u * c.sin + v * c.cos), o);
                    if (o.kind != 4 || o.village != null)
                        continue;
                    assertTrue(o.fa >= 0 && o.fb >= 0 && o.fa < o.fw && o.fb < o.fd && o.h >= 4 && o.floorH >= 4, "a building within its walls");
                    if (seen.add(o.seed)) {
                        kinds[o.district]++;
                        if (o.district == CityPlan.LANDMARK)
                            special[o.special]++;
                    }
                }
            }
            System.out.printf("%-13s city at %d %d: %d houses, %d flats, %d towers, landmarks %s%n", CityStyle.NAMES[style], c.x, c.z, kinds[1], kinds[2], kinds[3], Arrays.toString(special));
            assertTrue(kinds[1] > 100 && kinds[2] > 100, "houses and flats");
            if (style != CityStyle.AMERICAN)
                assertTrue(special[style] > 0, "its landmark");
            if (Boolean.getBoolean("tv.maps")) {
                view(c, 0, 0, CityStyle.NAMES[style] + "_middle");
                // half way out, and among the houses
                for (int bu = 3, part = 0; bu < c.bn && part < 2; bu++) {
                    final float t = c.block(bu, 3);
                    if (t > (part == 0 ? 0.4f : 0.65f))
                        view(c, bu * c.pu, 3 * c.pv, CityStyle.NAMES[st] + (part++ == 0 ? "_flats" : "_houses"));
                }
                if (style != CityStyle.AMERICAN) {
                    final float[] l = m.nearestLandmark(Landmarks.CHURCH + style - 1, c.x, c.z);
                    final double du = c.u(l[0], l[1]), dv = c.v(l[0], l[1]);
                    view(c, (int) du, (int) dv, CityStyle.NAMES[style] + "_landmark");
                }
            }
        }
    }

    private static void view(final Civ.City c, final int u, final int v, final String name) throws Exception {
        final int n = 208, up = 150, s = 3;
        final Blocks b = blocks(c, (int) (c.x + u * c.cos - v * c.sin), (int) (c.z + u * c.sin + v * c.cos), n, 2, up);
        final BufferedImage img = new BufferedImage(2 * n * s + 8, n * s + up * 4 + 20, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x9FBEDC));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++)
                for (int y = 0; y < up; y++) {
                    final int code = b.at(i, y, j), id = Mat.id(Math.max(0, code));
                    if (code == 0 || id == Mat.VINE || id == Mat.SHORT_GRASS || id == Mat.MOSS_CARPET)
                        continue;
                    if (b.at(i + 1, y, j) > 0 && b.at(i, y, j + 1) > 0 && b.at(i, y + 1, j) > 0)
                        continue;
                    final int col = colour(code), px = (i - j + n) * s, py = (i + j) * s / 2 + up * 4 - y * 4;
                    g.setColor(new Color(col));
                    g.fillPolygon(new int[] {px - s, px, px + s, px}, new int[] {py, py - s / 2, py, py + s / 2 + 1}, 4);
                    g.setColor(new Color(col).darker());
                    g.fillPolygon(new int[] {px, px + s, px + s, px}, new int[] {py + s / 2, py, py + 4, py + s / 2 + 4}, 4);
                    g.setColor(new Color(col).darker().darker());
                    g.fillPolygon(new int[] {px - s, px, px, px - s}, new int[] {py, py + s / 2, py + s / 2 + 4, py + 4}, 4);
                }
        g.dispose();
        new File("build/maps").mkdirs();
        ImageIO.write(img, "png", new File("build/maps/style_" + name + ".png"));
    }

    private static int colour(final int code) {
        if (code == -1)
            return 0x6E9A4A;
        return switch (Mat.id(code)) {
            case Mat.RED_CONCRETE -> 0x8E2121;
            case Mat.BLUE_CONCRETE -> 0x2D2F8F;
            case Mat.YELLOW_CONCRETE -> 0xF0AF15;
            case Mat.GREEN_CONCRETE -> 0x495B24;
            case Mat.ORANGE_CONCRETE -> 0xE06101;
            case Mat.LIGHT_BLUE_CONCRETE -> 0x2389C6;
            case Mat.MOSS, Mat.GRASS -> 0x5C7030;
            case Mat.OAK_LOG, Mat.SPRUCE_LOG -> 0x5A4326;
            case Mat.DARK_OAK_LOG -> 0x3A2A18;
            case Mat.WATER -> 0x3355CC;
            case Mat.SEA_LANTERN -> 0xD0F0E8;
            default -> PlanetTerrain.rgb(code);
        };
    }

    private static boolean open(final int code) {
        final int id = Mat.id(Math.max(0, code));
        return code == 0 || code > 0 && (id == Mat.AIR || id == Mat.RAIL || id == Mat.LADDER || id == Mat.MOSS_CARPET || id == Mat.COBWEB || id == Mat.LANTERN || id == Mat.VINE
            || id == Mat.SHORT_GRASS || id == Mat.FERN || id == Mat.SPRUCE_TRAPDOOR);
    }

    /** Down the stairs, along the platform and through the tunnel to other stations; closed all round; and in its own biome. */
    @Test
    void tunnels() throws Exception {
        final List<Civ.City> some = new ArrayList<>();
        for (int turned = 0; turned < 2; turned++) {
            final boolean t = turned == 1;
            cities.stream().filter(c -> Math.min(Math.abs(c.cos), Math.abs(c.sin)) > 0.01f == t).limit(2 + turned).forEach(some::add);
        }
        assertTrue(some.size() >= 3);
        for (final Civ.City c : some) {
            int stops = 0, ways = 0;
            for (int b = -20; b < 20; b++)
                for (int k = -20; k < 20; k++)
                    for (int f = 0; f < 2; f++) {
                        if (CityTunnels.station(c, f == 0, b, k))
                            stops++;
                        if (CityTunnels.way(c, f == 0, b, k) != null)
                            ways++;
                    }
            System.out.printf("%d stations, %d with stairs%n", stops, ways);
            final float[] at = m.nearestLandmark(Landmarks.METRO, c.x + 400, c.z + 300);
            assertNotNull(at, "a station");
            final int n = 640, down = 28;
            final Blocks b = blocks(c, (int) at[0], (int) at[1], n, down, 6);
            // everywhere a person can walk to from the top of the stairs without going over the streets
            final boolean[] seen = new boolean[n * n * (down + 6)];
            final ArrayDeque<int[]> q = new ArrayDeque<>();
            final int sx = (int) Math.floor(at[0]) - b.x0, sz = (int) Math.floor(at[1]) - b.z0;
            for (int dz = -3; dz <= 3; dz++)
                for (int dx = -3; dx <= 3; dx++)
                    q.add(new int[] {sx + dx, 1, sz + dz});
            int deep = 0, leaks = 0, wild = 0, cells = 0, rails = 0, wet = 0;
            while (!q.isEmpty()) {
                final int[] p = q.poll();
                if (p[0] < 1 || p[2] < 1 || p[0] >= n - 1 || p[2] >= n - 1 || p[1] <= -down || p[1] > 1)
                    continue;
                final int i = ((p[1] + down) * n + p[2]) * n + p[0];
                if (seen[i] || !open(b.at(p[0], p[1], p[2])) || !open(b.at(p[0], p[1] + 1, p[2])))
                    continue;
                final boolean ladder = Mat.id(Math.max(0, b.at(p[0], p[1], p[2]))) == Mat.LADDER;
                if (!ladder && open(b.at(p[0], p[1] - 1, p[2])) && p[1] > -down + 1) { // falls
                    if (Math.max(Math.abs(p[0] - sx), Math.abs(p[2] - sz)) < n)
                        q.add(new int[] {p[0], p[1] - 1, p[2]});
                    continue;
                }
                seen[i] = true;
                if (p[1] < -CityTunnels.BED + 4)
                    deep++;
                for (int k = 0; k < 4; k++)
                    for (int dy = -1; dy <= 1; dy++)
                        if (p[1] + dy < 0 || Math.max(Math.abs(p[0] - sx), Math.abs(p[2] - sz)) < 6)
                            q.add(new int[] {p[0] + (k == 0 ? 1 : k == 1 ? -1 : 0), p[1] + dy, p[2] + (k == 2 ? 1 : k == 3 ? -1 : 0)});
            }
            // every hollow under the streets: walls round it, no water beside it, the biome of the tunnels
            for (int y = -down + 1; y < -8; y++)
                for (int z = 8; z < n - 8; z++)
                    for (int x = 8; x < n - 8; x++) {
                        final int code = b.at(x, y, z);
                        if (code == -1 || !open(code))
                            continue;
                        cells++;
                        if (Mat.id(code) == Mat.RAIL)
                            rails++;
                        for (final int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                            final int o = b.at(x + d[0], y + d[1], z + d[2]);
                            if (o == -1 && leaks++ % 9 == 0)
                                System.out.println("open to the rock: " + CityTunnels.where(c, b.x0 + x, b.z0 + z) + " y " + y + " towards " + java.util.Arrays.toString(d));
                            if (d[1] == 0 && Mat.id(Math.max(0, o)) == Mat.WATER)
                                wet++;
                        }
                        if (cells % 61 == 0 && !everyCell(c, b, x, y, z))
                            wild++;
                    }
            // and nothing of it at the surface
            for (int k = 0; k < 4_000; k++) {
                final int x = b.x0 + k * 37 % n, z = b.z0 + k * 101 % n;
                final long rows = CityTunnels.biome(c, x, z);
                assertTrue(rows == CityTunnels.NONE || ((int) rows + 1) * 4 + 1 < b.g, "the biome comes to the surface");
            }
            System.out.printf("%s city %d %d (cos %.2f): station %.0f %.0f, %d places to stand down there, %d hollow blocks, %d rails, %d open to the rock, %d with water beside them, %d outside the biome%n",
                CityStyle.NAMES[c.style], c.x, c.z, c.cos, at[0], at[1], deep, cells, rails, leaks, wet, wild);
            if (Boolean.getBoolean("tv.maps"))
                plan(b, seen, c);
            assertTrue(deep > 4_000, "the stairs lead to the tunnels: " + deep);
            assertEquals(0, leaks, "holes in the walls");
            assertEquals(0, wet, "water runs out");
            assertEquals(0, wild, "mobs could spawn");
        }
    }

    /** Whether all the biome cells the game may take the biome of a block from are the tunnels'. */
    private static boolean everyCell(final Civ.City c, final Blocks b, final int x, final int y, final int z) {
        final int wx = b.x0 + x - 2 >> 2, wy = b.g + y - 2 >> 2, wz = b.z0 + z - 2 >> 2;
        for (int k = 0; k < 8; k++) {
            final int cx = wx + (k & 1), cz = wz + (k >> 1 & 1), cy = wy + (k >> 2);
            final long rows = CityTunnels.biome(c, cx * 4 + 2, cz * 4 + 2);
            if (rows == CityTunnels.NONE || cy < (int) (rows >> 32) || cy > (int) rows)
                return false;
        }
        return true;
    }

    private static void plan(final Blocks b, final boolean[] seen, final Civ.City c) throws Exception {
        final int n = b.n;
        final BufferedImage img = new BufferedImage(2 * n, n, BufferedImage.TYPE_INT_RGB);
        for (int z = 0; z < n; z++)
            for (int x = 0; x < n; x++) {
                int f = 0x202020, s = 0x202020;
                for (int y = -CityTunnels.BED - 1; y <= -CityTunnels.BED + 3; y++) {
                    if (b.at(x, y, z) > 0)
                        f = colour(b.at(x, y, z));
                    if (seen[((y + b.down) * n + z) * n + x])
                        f = f >> 1 & 0x7F7F7F | 0x006000;
                }
                for (int y = -CityTunnels.WALK - 1; y <= -CityTunnels.WALK + 1; y++)
                    if (b.at(x, y, z) > 0)
                        s = colour(b.at(x, y, z));
                img.setRGB(x, z, f);
                img.setRGB(n + x, z, s);
            }
        new File("build/maps").mkdirs();
        ImageIO.write(img, "png", new File("build/maps/tunnels_" + c.x + ".png"));
    }
}
