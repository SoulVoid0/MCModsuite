package dev.soulvoid.terravasta.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.PlayerRespawnLogic;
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
        int bx = 0, bz = 0;
        boolean found = good(m, 0, 0, sea);
        final int step = 96;
        for (int r = step; !found && r <= 200_000; r += step) {
            final int n = Math.max(8, (int) Math.ceil(2 * Math.PI * r / step));
            final double a0 = (r * 0.618034) % 1.0;
            for (int k = 0; k < n; k++) {
                final double a = (k + a0) * 2 * Math.PI / n;
                final int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
                if (good(m, x, z, sea)) {
                    bx = x;
                    bz = z;
                    found = true;
                    break;
                }
            }
        }
        BlockPos pos = null;
        final ChunkPos c0 = new ChunkPos(new BlockPos(bx, 0, bz));
        for (int d = 0; d <= 2 && pos == null; d++)
            for (int dx = -d; dx <= d && pos == null; dx++)
                for (int dz = -d; dz <= d && pos == null; dz++)
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == d)
                        pos = PlayerRespawnLogic.getSpawnPosInChunk(level, new ChunkPos(c0.x + dx, c0.z + dz));
        if (pos == null)
            pos = new BlockPos(bx, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz), bz);
        TerraVasta.LOGGER.info("Terra Vasta spawn at {} (searched {} ms)", pos, (System.nanoTime() - t0) / 1_000_000);
        return pos;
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
