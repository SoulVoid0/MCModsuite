package dev.soulvoid.terravasta.client;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The empty chunk Voxy SeedGen shows to features that ask its stand-in world for one. It made a new one for every question,
 * 2,048 sections in a Terra Vasta world, and each then had to work out (and complain about) its height map: Dynamic Trees asks
 * several times for every tree, so SeedGen's land came at a crawl. This one is kept and knows that it is empty.
 */
public final class SeedGenChunk extends EmptyLevelChunk {

    private final int height;

    private SeedGenChunk(final ServerLevel level, final WorldGenLevel in, final int x, final int z) {
        super(level, new ChunkPos(x, z), in.getBiome(new BlockPos(x << 4, 0, z << 4)));
        this.height = level.getMinBuildHeight() - 1;
    }

    /** The chunk at x, z: {@code last} if that is it. Null without a world to make it for. */
    public static SeedGenChunk of(final SeedGenChunk last, final WorldGenLevel in, final int x, final int z) {
        if (last != null && last.getPos().x == x && last.getPos().z == z)
            return last;
        final ServerLevel level = in.getLevel();
        return level == null ? null : new SeedGenChunk(level, in, x, z);
    }

    @Override
    public int getHeight(final Heightmap.Types type, final int x, final int z) {
        return height;
    }

    @Override
    public void markPosForPostprocessing(final BlockPos pos) {}
}
