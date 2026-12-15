package dev.soulvoid.terravasta;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
//#if MC >= 12005
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkType;
//#else
//$$import net.minecraft.world.level.chunk.ChunkStatus;
//#endif

/** Small version bridges for APIs that moved or changed shape between Minecraft releases. */
public final class Mc {

    public static final ChunkStatus FULL = ChunkStatus.FULL;

    public static boolean isLevelChunk(final ChunkAccess c) {
//#if MC >= 12100
        return c.getPersistedStatus().getChunkType() == ChunkType.LEVELCHUNK;
//#elseif MC >= 12005
//$$        return c.getStatus().getChunkType() == ChunkType.LEVELCHUNK;
//#else
//$$        return c.getStatus().getChunkType() == ChunkStatus.ChunkType.LEVELCHUNK;
//#endif
    }

    public static BlockEntity loadBlockEntity(final BlockPos pos, final BlockState state, final CompoundTag tag, final HolderLookup.Provider regs) {
//#if MC >= 12005
        return BlockEntity.loadStatic(pos, state, tag, regs);
//#else
//$$        return BlockEntity.loadStatic(pos, state, tag);
//#endif
    }

    // nullable
    public static BlockPos spawnPosInChunk(final net.minecraft.server.level.ServerLevel level, final net.minecraft.world.level.ChunkPos pos) {
//#if MC >= 12109
        return net.minecraft.server.level.PlayerSpawnFinder.getSpawnPosInChunk(level, pos);
//#else
//$$        return net.minecraft.server.level.PlayerRespawnLogic.getSpawnPosInChunk(level, pos);
//#endif
    }

    public static int chunkX(final net.minecraft.world.level.ChunkPos p) {
        return p.getMinBlockX() >> 4;
    }

    public static int chunkZ(final net.minecraft.world.level.ChunkPos p) {
        return p.getMinBlockZ() >> 4;
    }

    public static long packChunk(final int x, final int z) {
//#if MC >= 260100
        return net.minecraft.world.level.ChunkPos.pack(x, z);
//#else
//$$        return net.minecraft.world.level.ChunkPos.asLong(x, z);
//#endif
    }

    public static long packChunk(final net.minecraft.world.level.ChunkPos p) {
//#if MC >= 260100
        return p.pack();
//#else
//$$        return p.toLong();
//#endif
    }

    public static net.minecraft.world.level.biome.Biome.Precipitation precipitation(final net.minecraft.world.level.biome.Biome b, final BlockPos pos,
                                                                                 final net.minecraft.world.level.Level level) {
//#if MC >= 12102
        return b.getPrecipitationAt(pos, level.getSeaLevel());
//#elseif MC >= 11904
//$$        return b.getPrecipitationAt(pos);
//#else
//$$        return b.getPrecipitation();
//#endif
    }

    private Mc() {}
}
