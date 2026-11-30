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

    private Mc() {}
}
