package dev.soulvoid.terravasta;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkType;




/** Small version bridges for APIs that moved or changed shape between Minecraft releases. */
public final class Mc {

    public static final ChunkStatus FULL = ChunkStatus.FULL;

    public static boolean isLevelChunk(final ChunkAccess c) {

        return c.getPersistedStatus().getChunkType() == ChunkType.LEVELCHUNK;





    }

    public static BlockEntity loadBlockEntity(final BlockPos pos, final BlockState state, final CompoundTag tag, final HolderLookup.Provider regs) {

        return BlockEntity.loadStatic(pos, state, tag, regs);



    }

    // nullable
    public static BlockPos spawnPosInChunk(final net.minecraft.server.level.ServerLevel level, final net.minecraft.world.level.ChunkPos pos) {



        return net.minecraft.server.level.PlayerRespawnLogic.getSpawnPosInChunk(level, pos);

    }

    public static int chunkX(final net.minecraft.world.level.ChunkPos p) {
        return p.getMinBlockX() >> 4;
    }

    public static int chunkZ(final net.minecraft.world.level.ChunkPos p) {
        return p.getMinBlockZ() >> 4;
    }

    public static long packChunk(final int x, final int z) {



        return net.minecraft.world.level.ChunkPos.asLong(x, z);

    }

    public static long packChunk(final net.minecraft.world.level.ChunkPos p) {



        return p.toLong();

    }

    public static net.minecraft.world.level.biome.Biome.Precipitation precipitation(final net.minecraft.world.level.biome.Biome b, final BlockPos pos,
                                                                                 final net.minecraft.world.level.Level level) {



        return b.getPrecipitationAt(pos);



    }

    private Mc() {}
}
