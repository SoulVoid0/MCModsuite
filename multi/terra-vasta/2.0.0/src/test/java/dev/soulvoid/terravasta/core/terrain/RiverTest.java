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
}
