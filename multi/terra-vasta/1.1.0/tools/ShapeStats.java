import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.terrain.TerrainSettings;

/** Statistics of a Terra Vasta shape: land share, islands, lakes, mountain kinds, speed. Dev tool, not shipped. */
public final class ShapeStats {
    public static void main(final String[] a) {
        final int period = Integer.parseInt(a[0]);
        final float bias = Float.parseFloat(a[1]);
        final int span = Integer.parseInt(a[2]);   // half size of the sampled square (blocks)
        final int step = Integer.parseInt(a[3]);
        final TerrainSettings ts = new TerrainSettings(63, -2032, 2032, period, 2060f, 1800f, 1f, bias, true, 1, 2);
        final TerrainModel m = TerrainModel.get(a.length > 4 ? Long.parseLong(a[4]) : 20261130L, ts);
        long land = 0, total = 0, lake = 0, islandLand = 0, high = 0;
        final long[] rock = new long[6];
        float maxH = -1e9f;
        final long t0 = System.nanoTime();
        final Column c = new Column();
        final dev.soulvoid.terravasta.core.noise.Noise.Sample tmp = new dev.soulvoid.terravasta.core.noise.Noise.Sample();
        final int n = 2 * span / step;
        final StringBuilder map = new StringBuilder();
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                final int x = -span + i * step, z = -span + j * step;
                m.compute(x, z, c, tmp);
                total++;
                if (c.elevation > 0) {
                    land++;
                    if (c.continent < 0) islandLand++;
                    if (c.elevation > 600) high++;
                }
                if (c.lakeLevel == c.lakeLevel) lake++;
                if (c.rockWeight > 0.3f) rock[c.rock]++;
                maxH = Math.max(maxH, c.height);
            }
        }
        final double ms = (System.nanoTime() - t0) / 1e6;
        System.out.printf("land %.1f%%  island-land %.3f%%  lake %.3f%%  >600 %.2f%%  maxH %.0f  rock fold %d fault %d dome %d plat %d volc %d  %.2f us/col%n",
            100.0 * land / total, 100.0 * islandLand / total, 100.0 * lake / total, 100.0 * high / total, maxH,
            rock[1], rock[2], rock[3], rock[4], rock[5], ms * 1000 / total);
        if (a.length > 5) {
            // coarse ASCII map
            final int w = 100, cell = 2 * span / w;
            for (int j = 0; j < w / 2; j++) {
                for (int i = 0; i < w; i++) {
                    m.compute(-span + i * cell, -span + j * 2 * cell, c, tmp);
                    map.append(c.elevation <= 0 ? (c.elevation > -200 ? '-' : ' ') : (c.rockWeight > 0.3f ? "?FDPV".charAt(c.rock - 1) : (c.elevation > 200 ? '^' : '#')));
                }
                map.append('\n');
            }
            System.out.print(map);
        }
    }
}
