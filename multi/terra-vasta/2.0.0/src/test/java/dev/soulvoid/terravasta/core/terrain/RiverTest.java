package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.planet.Continents;

/** World shape 3 rivers: every type present, every river reaches the sea or a lake, levels never rise downstream. */
class RiverTest {

    static final TerrainSettings PLANET = new TerrainSettings(63, -2032, 2032, 393216, 2060f, 1800f, 1f, -0.15f, true, 1, 3, 8_380_000);

    @Test
    void networks() throws Exception {
        final long seed = Long.getLong("tv.seed", 42L);
        final TerrainModel m = TerrainModel.get(seed, PLANET);
        final PlanetTerrain pt = m.planetTerrain();
        final Continents cs = pt.planet.continents;
        final int[] total = new int[12];
        final int nets = Math.min(cs.count, Integer.getInteger("tv.nets", 4));
        for (int c = 0; c < nets; c++) {
            final long t0 = System.nanoTime();
            final RiverNet n = pt.net(c);
            final long ms = (System.nanoTime() - t0) / 1_000_000;
            final int[] st = n.stats();
            for (int k = 0; k < st.length; k++)
                total[k] += st[k];
            System.out.printf("continent %d: %dx%d nodes in %d ms; straight %d meandering %d braided %d | perennial %d intermittent %d exotic %d | tributaries %d lakes %d deltas %d%n",
                c, n.nx, n.nz, ms, st[1], st[2], st[3], st[5], st[6], st[7], st[8], st[9], st[10]);
            // every river runs downhill (levels never rise) and ends in the sea
            for (int i = 0; i < n.kind.length; i++) {
                if (n.kind[i] == 0)
                    continue;
                int at = i, steps = 0;
                while (n.recv[at] >= 0 && n.land[n.recv[at]]) {
                    assertTrue(n.lev[n.recv[at]] <= n.lev[at] + 1e-3f, "level rises downstream");
                    at = n.recv[at];
                    assertTrue(++steps < n.kind.length, "loop in the network");
                }
                assertTrue(n.recv[at] >= 0 && !n.land[n.recv[at]], "river does not reach the sea");
            }
        }
        System.out.println("all: " + Arrays.toString(total));
        assertTrue(total[1] > 0 && total[2] > 0, "straight and meandering rivers");
        assertTrue(total[5] > 0, "perennial rivers");
        assertTrue(total[8] > 0, "tributaries");

        if (!Boolean.getBoolean("tv.maps"))
            return;
        final File dir = new File("build/planet-maps");
        dir.mkdirs();
        // the first continent at 256 blocks a pixel, the network drawn over the relief
        final int c = 0;
        final RiverNet n = pt.net(c);
        final int N = 1400, step = 512;
        final int x0 = (int) cs.cx[c] - N / 2 * step, z0 = (int) cs.cz[c] - N / 2 * step;
        final BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, N).parallel().forEach(py -> {
            for (int px = 0; px < N; px++) {
                final Column col = m.column(x0 + px * step, z0 + py * step);
                final boolean water = col.height < 63 || col.lakeLevel == col.lakeLevel;
                img.setRGB(px, py, water ? 0x2f6fb3 : dev.soulvoid.terravasta.core.PlanetTestColors.relief(col.elevation));
            }
        });
        final Graphics2D g = img.createGraphics();
        for (int i = 0; i < n.kind.length; i++) {
            if (n.kind[i] == 0)
                continue;
            final int r = n.recv[i];
            final int pat = n.kind[i] & 7, reg = (n.kind[i] >> 3) & 7;
            final Color col = reg == 2 ? new Color(0xd0a060) : reg == 3 ? new Color(0xff40ff) : pat == 3 ? new Color(0x40ffff) : pat == 1 ? new Color(0x2040ff) : new Color(0x0010a0);
            g.setColor(col);
            g.setStroke(new BasicStroke(Math.max(1f, (float) Math.sqrt(n.q[i]) / 14f)));
            g.drawLine((int) ((n.px[i] - x0) / step), (int) ((n.pz[i] - z0) / step), (int) ((n.px[r] - x0) / step), (int) ((n.pz[r] - z0) / step));
        }
        g.dispose();
        ImageIO.write(img, "png", new File(dir, "rivers-continent.png"));
        // close-ups along big rivers: 8 blocks a pixel
        int shots = 0;
        for (int i = 0; i < n.kind.length && shots < 4; i++) {
            if (n.kind[i] == 0 || n.q[i] < 150f || (n.kind[i] & 7) != shots % 3 + 1)
                continue;
            closeUp(m, (int) n.px[i], (int) n.pz[i], 8, new File(dir, "river-" + RiverNet.PATTERNS[n.kind[i] & 7] + "-" + shots + ".png"));
            shots++;
        }
        if (n.deltaCount() > 0) {
            for (int i = 0; i < n.kind.length; i++)
                if (n.kind[i] != 0 && !n.land[n.recv[i]] && n.q[i] >= 400f) {
                    closeUp(m, (int) n.px[i], (int) n.pz[i], 24, new File(dir, "river-delta.png"));
                    break;
                }
        }
    }

    static void closeUp(final TerrainModel m, final int cx, final int cz, final int step, final File f) throws Exception {
        final int N = 800;
        final float[] h = new float[N * N];
        final boolean[] water = new boolean[N * N];
        IntStream.range(0, N).parallel().forEach(py -> {
            for (int px = 0; px < N; px++) {
                final Column c = m.column(cx + (px - N / 2) * step, cz + (py - N / 2) * step);
                h[py * N + px] = c.height;
                water[py * N + px] = c.height < 63 || c.lakeLevel == c.lakeLevel;
            }
        });
        final BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < N; y++)
            for (int x = 0; x < N; x++) {
                final float dx = h[y * N + Math.min(N - 1, x + 1)] - h[y * N + Math.max(0, x - 1)];
                final float dz = h[Math.min(N - 1, y + 1) * N + x] - h[Math.max(0, y - 1) * N + x];
                final float shade = Math.max(0.3f, Math.min(1.3f, 0.8f + (-dx - dz) / (2f * step) * 1.5f));
                final int col = water[y * N + x] ? 0x2f6fb3 : dev.soulvoid.terravasta.core.PlanetTestColors.relief(h[y * N + x] - 63);
                img.setRGB(x, y, water[y * N + x] ? col : dev.soulvoid.terravasta.core.PlanetTestColors.scale(col, shade));
            }
        ImageIO.write(img, "png", f);
    }

    /** No aqueducts: river water lies in the ground, never on a wall built up above the land around it. */
    @Test
    void noRaisedRivers() {
        final TerrainSettings vast = new TerrainSettings(63, -4096, 28672, 786432, 3000f, 12000f, 1f, -0.15f, true, 8, 3, 8_380_000);
        final TerrainModel m = TerrainModel.get(-56418855333556571L, vast);
        final PlanetTerrain pt = m.planetTerrain();
        final int cont = m.column(1748639, -3506172).continentId;
        final long t0 = System.nanoTime();
        final RiverNet net = pt.net(cont);
        System.out.printf("vast continent %d: river net built in %.1f s%n", cont, (System.nanoTime() - t0) / 1e9);
        final Column base = new Column();
        final Noise.Sample tmp = new Noise.Sample();
        final TerrainModel.Scratch sc = new TerrainModel.Scratch();
        final Civ civ = pt.civ(cont);
        final Civ.RoadHit road = new Civ.RoadHit();
        int water = 0, floating = 0, walls = 0, segs = 0, banks = 0;
        float worst = 0f;
        String worstAt = "";
        for (int i = 0; i < net.kind.length && segs < 400; i += 7) {
            if (net.kind[i] == 0)
                continue;
            segs++;
            final int r = net.recv[i];
            final float ex = net.px[r] - net.px[i], ez = net.pz[r] - net.pz[i], len = (float) Math.sqrt(ex * ex + ez * ez);
            for (int k = 1; k < 40; k++) {
                final float u = k / 40f, off = net.curve(i, u);
                final float cx = net.px[i] + ex * u - ez / len * off, cz = net.pz[i] + ez * u + ex / len * off;
                for (int v = -90; v <= 90; v += 6) {
                    final int x = Math.round(cx - ez / len * v), z = Math.round(cz + ex / len * v);
                    final Column col = m.column(x, z);
                    pt.terrain(x, z, base, tmp, sc);
                    if (col.lakeLevel == col.lakeLevel && col.riverKind != 0) {
                        water++;
                        // a leak: water beside a dry column whose ground lies below the water
                        for (int q = 0; q < 4; q++) {
                            final Column nb = m.column(x + (q == 0 ? 1 : q == 1 ? -1 : 0), z + (q == 2 ? 1 : q == 3 ? -1 : 0));
                            if (!(nb.lakeLevel == nb.lakeLevel) && nb.height < Math.floor(col.lakeLevel) - 1f) {
                                floating++;
                                break;
                            }
                        }
                    }
                    final float up = col.height - base.height;
                    if (up > 4f && col.city == 0) {
                        // the embankment of a road that crosses low ground or shallow water is not the river's
                        Civ.roads(civ.tile(x, z), x, z, road);
                        boolean bank = false;
                        for (int q = 0; q < 3; q++)
                            bank |= road.d[q] < RoadNet.HALF[q] + RoadNet.REACH;
                        if (bank) {
                            banks++;
                            assertTrue(up < 30f, "a road on a wall at " + x + "," + z);
                            continue;
                        }
                        walls++;
                        if (up > worst) {
                            worst = up;
                            worstAt = x + "," + z;
                        }
                    }
                }
            }
        }
        System.out.printf("rivers: %d segments, %d water columns, %d leaking, %d raised > 4 (worst %.0f at %s), %d on road banks%n",
            segs, water, floating, walls, worst, worstAt, banks);
        if (!worstAt.isEmpty()) {
            final int wx = Integer.parseInt(worstAt.split(",")[0]), wz = Integer.parseInt(worstAt.split(",")[1]);
            for (int d = -400; d <= 400; d += 50) {
                final Column col = m.column(wx + d, wz);
                pt.terrain(wx + d, wz, base, tmp, sc);
                System.out.printf("  %+d: base %.0f final %.0f lake %.0f river %.2f kind %d road %.2f city %d%n", d, base.height, col.height, col.lakeLevel, col.river, col.riverKind, col.road, col.city);
            }
        }
        assertTrue(water > 1000, "rivers sampled");
        assertTrue(floating < water / 100, "river water sits in the ground");
        assertTrue(worst < 12f, "no walls built up along rivers");
    }
}
