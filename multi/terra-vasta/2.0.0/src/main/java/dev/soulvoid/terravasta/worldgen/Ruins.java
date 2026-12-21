package dev.soulvoid.terravasta.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.terrain.Mat;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * Places the abandoned cities, roads, bridges, farms, lone buildings and fences of planet worlds (shape 3) into a chunk,
 * right after its surface is built: the layout is a pure function of the position ({@link TerrainModel#ruins}), so each
 * chunk builds only its own blocks and cities can span hundreds of chunks. Chests and barrels get a loot table and fill
 * when first opened.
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
                if (st.hasProperty(BlockStateProperties.FACING)) // barrels
                    st = st.setValue(BlockStateProperties.FACING, DIRS[d]);
                if (st.hasProperty(RotatedPillarBlock.AXIS))
                    st = st.setValue(RotatedPillarBlock.AXIS, d == 1 ? Direction.Axis.X : d == 2 ? Direction.Axis.Z : Direction.Axis.Y);
                if (st.getBlock() instanceof VineBlock)
                    st = st.setValue(VineBlock.getPropertyForFace(DIRS[d]), true);
                if (st.hasProperty(LeavesBlock.PERSISTENT))
                    st = st.setValue(LeavesBlock.PERSISTENT, true);
                if (st.getBlock() instanceof CropBlock crop)
                    st = crop.getStateForAge(Math.round(d * crop.getMaxAge() / 3f));
                if (st.hasProperty(FarmBlock.MOISTURE))
                    st = st.setValue(FarmBlock.MOISTURE, FarmBlock.MAX_MOISTURE);
                if (st.getBlock() instanceof LanternBlock)
                    st = st.setValue(LanternBlock.HANGING, true);
                if (st.getBlock() instanceof CampfireBlock)
                    st = st.setValue(CampfireBlock.LIT, false);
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
            BlockState state = id == Mat.AIR ? Blocks.AIR.defaultBlockState() : st[id][Mat.dir(code)];
            final int links = Mat.links(code);
            if (links != 0)
                state = joined(state, links);
            p.set(x, y, z);
            final BlockState old = chunk.setBlockState(p, state, false);
            if (state.hasBlockEntity())
                chunk.setBlockEntityNbt(contents(model, x, y, z, state.getBlock(), Mat.table(code)));
            else if (old != null && old.hasBlockEntity())
                chunk.removeBlockEntity(p);
        });
    }

    private static BlockState joined(final BlockState state, final int links) {
        final boolean n = (links & 1) != 0, e = (links & 2) != 0, s = (links & 4) != 0, w = (links & 8) != 0;
        if (state.getBlock() instanceof CrossCollisionBlock)
            return state.setValue(CrossCollisionBlock.NORTH, n).setValue(CrossCollisionBlock.EAST, e).setValue(CrossCollisionBlock.SOUTH, s)
                .setValue(CrossCollisionBlock.WEST, w);
        if (state.getBlock() instanceof WallBlock)
            return state.setValue(WallBlock.NORTH_WALL, n ? WallSide.LOW : WallSide.NONE).setValue(WallBlock.EAST_WALL, e ? WallSide.LOW : WallSide.NONE)
                .setValue(WallBlock.SOUTH_WALL, s ? WallSide.LOW : WallSide.NONE).setValue(WallBlock.WEST_WALL, w ? WallSide.LOW : WallSide.NONE)
                .setValue(WallBlock.UP, !(n && s && !e && !w || e && w && !n && !s)); // no post in a straight run
        return state;
    }

    /** The saved form of a block entity: chests and barrels with their loot table, anything else as its block makes it. */
    private static CompoundTag contents(final TerrainModel model, final int x, final int y, final int z, final Block block, final int table) {
        final CompoundTag t = new CompoundTag();
        t.putInt("x", x);
        t.putInt("y", y);
        t.putInt("z", z);
        if (table == 0 || Mat.LOOT[table] == null) {
            t.putString("id", "DUMMY");
            return t;
        }
        t.putString("id", block == Blocks.BARREL ? "minecraft:barrel" : "minecraft:chest");
        t.putString("LootTable", "terravasta:chests/" + Mat.LOOT[table]);
        t.putLong("LootTableSeed", (long) Noise.hash3(model.s, x, y, z) << 32 ^ Noise.hash3(model.s + 1, z, y, x) & 0xffffffffL);
        return t;
    }

    /** True if a structure must not start at (x, z) because a city, road, farm or lone building stands there. */
    public static boolean blocks(final TerrainModel m, final Structure structure, final int x, final int z) {
        if (m == null || m.planet() == null || structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES)
            return false;
        return m.built(x, z, structure instanceof JigsawStructure ? 88f : 26f); // villages spread out, most others are small
    }

    private Ruins() {}
}
