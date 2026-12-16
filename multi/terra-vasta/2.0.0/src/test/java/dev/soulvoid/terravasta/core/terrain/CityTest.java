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
            System.out.printf("continent %d: %d cities, %d roads (%d ms)%n", c, civ.cities.length, civ.roads.length, (System.nanoTime() - t0) / 1_000_000);
            cities += civ.cities.length;
            roads += civ.roads.length;
            for (final Civ.Road r : civ.roads)
                roadLen += r.x.length * Civ.STEP;
            for (final Civ.City city : civ.cities)
                assertTrue(city.r >= 450f && city.r <= 1100f);
        }
        System.out.printf("cities %d, roads %d, road length %.0f km%n", cities, roads, roadLen / 1000);
        assertTrue(cities >= 8, "cities");
        assertTrue(roads >= cities / 2, "roads");

        if (!Boolean.getBoolean("tv.maps"))
            return;
        final Civ civ = pt.civ(0);
        Civ.City big = civ.cities[0];
        for (final Civ.City c : civ.cities)
            if (c.r > big.r)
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
        System.out.printf("city of radius %.0f at %.0f %.0f rendered in %d ms%n", big.r, big.x, big.z, (System.nanoTime() - t0) / 1_000_000);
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
}
