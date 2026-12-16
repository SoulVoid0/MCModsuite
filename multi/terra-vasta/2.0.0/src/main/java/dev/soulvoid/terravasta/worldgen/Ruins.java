package dev.soulvoid.terravasta.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import dev.soulvoid.terravasta.core.terrain.Mat;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * Places the abandoned cities, roads and bridges of planet worlds (shape 3) into a chunk, right after its surface is
 * built: the layout is a pure function of the position ({@link TerrainModel#ruins}), so each chunk builds only its
 * own blocks and cities can span hundreds of chunks.
 */
public final class Ruins {

    private static volatile BlockState[][] states;

    private static final Direction[] DIRS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** Block states per material code and facing. */
    private static BlockState[][] states() {
        BlockState[][] s = states;
        if (s != null)
            return s;
        s = new BlockState[Mat.IDS.length][4];
        for (int i = 0; i < Mat.IDS.length; i++) {
            final BlockState base = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(Mat.IDS[i])).defaultBlockState();
            for (int d = 0; d < 4; d++) {
                BlockState st = base;
                if (st.hasProperty(StairBlock.FACING))
                    st = st.setValue(StairBlock.FACING, DIRS[d]);
                if (st.getBlock() instanceof VineBlock)
                    st = st.setValue(VineBlock.getPropertyForFace(DIRS[d]), true);
                if (st.hasProperty(LeavesBlock.PERSISTENT))
                    st = st.setValue(LeavesBlock.PERSISTENT, true);
                s[i][d] = st;
            }
        }
        states = s;
        return s;
    }

    public static void place(final TerrainModel model, final ChunkAccess chunk) {
        final int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        final BlockState[][] st = states();
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        model.ruins(x0, z0, (x, y, z, code) -> {
            if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15 || chunk.isOutsideBuildHeight(y))
                return;
            final int id = Mat.id(code);
            final BlockState state = id == Mat.AIR ? Blocks.AIR.defaultBlockState() : st[id][Mat.dir(code)];
            chunk.setBlockState(p.set(x, y, z), state, false);
        });
    }

    private Ruins() {}
}
