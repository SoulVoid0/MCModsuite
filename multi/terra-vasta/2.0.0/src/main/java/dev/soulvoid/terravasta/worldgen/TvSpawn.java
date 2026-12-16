package dev.soulvoid.terravasta.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * World spawn for Terra Vasta worlds. Vanilla looks for land only ~2000 blocks around 0,0 and then accepts any chunk,
 * which in a world of ocean basins thousands of blocks wide drops the player on the sea floor. This searches the
 * terrain model (cheap, no chunk generation) outwards in rings for gentle dry land, then picks the exact block there.
 */
public final class TvSpawn {

    /** True if the position lies over open water in a Terra Vasta world (a bad spawn). */
    public static boolean isWet(final ServerLevel level, final BlockPos pos) {
        final TerrainModel m = TerraWorlds.model(level);
        return m != null && m.height(pos.getX(), pos.getZ()) < m.settings.seaLevel() + 1;
    }

    // nullable: null if the level is not a Terra Vasta level
    public static BlockPos find(final ServerLevel level) {
        final TerrainModel m = TerraWorlds.model(level);
        if (m == null)
            return null;
        final long t0 = System.nanoTime();
        final int sea = m.settings.seaLevel();
        // continental worlds are mostly ocean: first find the nearest continent with a coarse search (a few thousand
        // samples), then look for a good spot from there
        int ox = 0, oz = 0;
        final int[] planetStart = m.planet() != null ? temperateStart(m) : null;
        if (planetStart != null) {
            ox = planetStart[0];
            oz = planetStart[1];
        } else if (m.settings.continental() && m.column(0, 0).continent < 0.06f) {
            final int coarse = 2048;
            search:
            for (int r = coarse; r <= 2_000_000; r += coarse) {
                final int n = Math.max(8, (int) Math.ceil(2 * Math.PI * r / coarse));
                for (int k = 0; k < n; k++) {
                    final double a = k * 2 * Math.PI / n;
                    final int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
                    final dev.soulvoid.terravasta.core.terrain.Column c = m.column(x, z);
                    if (c.continent > 0.06f && c.elevation > 3f && c.elevation < 320f) {
                        ox = x;
                        oz = z;
                        break search;
                    }
                }
            }
        }
        int bx = ox, bz = oz;
        boolean found = good(m, ox, oz, sea);
        final int step = 96;
        for (int r = step; !found && r <= 200_000; r += step) {
            final int n = Math.max(8, (int) Math.ceil(2 * Math.PI * r / step));
            final double a0 = (r * 0.618034) % 1.0;
            for (int k = 0; k < n; k++) {
                final double a = (k + a0) * 2 * Math.PI / n;
                final int x = ox + (int) Math.round(Math.cos(a) * r), z = oz + (int) Math.round(Math.sin(a) * r);
                if (good(m, x, z, sea)) {
                    bx = x;
                    bz = z;
                    found = true;
                    break;
                }
            }
        }
        BlockPos pos = null;
        final int cx0 = bx >> 4, cz0 = bz >> 4;
        for (int d = 0; d <= 2 && pos == null; d++)
            for (int dx = -d; dx <= d && pos == null; dx++)
                for (int dz = -d; dz <= d && pos == null; dz++)
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == d)
                        pos = dev.soulvoid.terravasta.Mc.spawnPosInChunk(level, new ChunkPos(cx0 + dx, cz0 + dz));
        if (pos == null)
            pos = new BlockPos(bx, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz), bz);
        TerraVasta.LOGGER.info("Terra Vasta spawn at {} (searched {} ms)", pos, (System.nanoTime() - t0) / 1_000_000);
        return pos;
    }

    /**
     * Planet worlds (shape 3): start in the temperate zone, on the continent nearest the middle latitudes (and nearest
     * x = 0), at inland lowland; null if none is found.
     */
    private static int[] temperateStart(final TerrainModel m) {
        final dev.soulvoid.terravasta.core.planet.Continents cs = m.planet().continents;
        final Integer[] order = new Integer[cs.count];
        for (int i = 0; i < cs.count; i++)
            order[i] = i;
        java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(
            i -> Math.abs(Math.abs(cs.cz[i]) / dev.soulvoid.terravasta.core.planet.Planet.POLE - 0.45) + Math.abs(cs.cx[i]) / 4_000_000.0));
        for (final int i : order) {
            final int step = 2048;
            for (int r = 0; r <= (int) cs.radius[i]; r += step) {
                final int n = Math.max(1, (int) Math.ceil(2 * Math.PI * r / step));
                for (int k = 0; k < n; k++) {
                    final double a = k * 2 * Math.PI / n;
                    final int x = (int) (cs.cx[i] + Math.cos(a) * r), z = (int) (cs.cz[i] + Math.sin(a) * r);
                    final dev.soulvoid.terravasta.core.terrain.Column c = m.column(x, z);
                    if (c.zone == dev.soulvoid.terravasta.core.planet.Climate.TEMPERATE && c.continent > 0.1f && c.elevation > 3f
                        && c.elevation < 320f && c.mountain < 0.3f)
                        return new int[] {x, z};
                }
            }
        }
        return null;
    }

    private static boolean good(final TerrainModel m, final int x, final int z, final int sea) {
        final float h = m.height(x, z);
        if (h < sea + 3 || h > sea + 320)
            return false;
        float lo = h, hi = h;
        for (int i = 0; i < 4; i++) {
            final float v = m.height(x + (i == 0 ? 24 : i == 1 ? -24 : 0), z + (i == 2 ? 24 : i == 3 ? -24 : 0));
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        return lo >= sea + 2 && hi - lo < 10;
    }

    private TvSpawn() {}
}
