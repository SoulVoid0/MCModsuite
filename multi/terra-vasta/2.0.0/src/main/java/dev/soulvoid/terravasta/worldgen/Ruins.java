package dev.soulvoid.terravasta.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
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
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.planet.Climate;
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
                if (st.hasProperty(BlockStateProperties.RAIL_SHAPE))
                    st = st.setValue(BlockStateProperties.RAIL_SHAPE, (d & 1) == 1 ? net.minecraft.world.level.block.state.properties.RailShape.EAST_WEST : net.minecraft.world.level.block.state.properties.RailShape.NORTH_SOUTH);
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
                if (st.hasProperty(BlockStateProperties.ATTACH_FACE)) // grindstones stand on the floor
                    st = st.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR);
                s[i][d] = st;
            }
        }
        states = s;
        return s;
    }

    /** @param level the level the chunk belongs to: it learns of the beds, bells and workplaces, so villagers find them */
    public static void place(final TerrainModel model, final ChunkAccess chunk, final ServerLevel level) {
        final int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        final BlockState[][] st = states();
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        model.ruins(x0, z0, (x, y, z, code) -> {
            if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15 || chunk.isOutsideBuildHeight(y))
                return;
            final int id = Mat.id(code);
            if (id >= Mat.CREATURES) {
                if (chunk instanceof ProtoChunk proto)
                    proto.addEntity(creature(model, x, y, z, id));
                return;
            }
            final int links = Mat.links(code);
            final BlockState state = look(st, id, code, links);
            p.set(x, y, z);
            final BlockState old = chunk.setBlockState(p, state, false);
            if (old != null && (PoiTypes.hasPoi(state) || PoiTypes.hasPoi(old)))
                level.onBlockStateChange(p, old, state);
            if (links == 0 && Mat.dir(code) == 1 && (state.getBlock() instanceof CrossCollisionBlock || state.getBlock() instanceof WallBlock))
                chunk.markPosForPostprocessing(p); // joins its neighbours when they are all there
            if (Mat.painted(code))
                chunk.setBlockEntityNbt(CityPaint.save(level.registryAccess(), x, y, z, Mat.design(code)));
            else if (state.hasBlockEntity())
                chunk.setBlockEntityNbt(contents(model, x, y, z, state.getBlock(), Mat.table(code)));
            else if (old != null && old.hasBlockEntity())
                chunk.removeBlockEntity(p);
        });
    }

    private static BlockState look(final BlockState[][] st, final int id, final int code, final int links) {
        BlockState state = id == Mat.AIR ? Blocks.AIR.defaultBlockState() : st[id][Mat.dir(code)];
        if (Mat.painted(code))
            state = state.setValue(dev.soulvoid.terravasta.paint.PaintedBlocks.COLOUR, CityPaint.colour(Mat.design(code)));
        return links == 0 ? state : joined(state, links);
    }

    /** The block a code stands for; null for a creature. */
    // nullable
    public static BlockState look(final int code) {
        final int id = Mat.id(code);
        return id >= Mat.CREATURES ? null : look(states(), id, code, Mat.links(code));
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
        // the other form of a block (see Mat.form): n is "upper" or its like, e is "open"
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF))
            return state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, n ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER).setValue(BlockStateProperties.OPEN, e);
        if (state.hasProperty(BlockStateProperties.BED_PART))
            return state.setValue(BlockStateProperties.BED_PART, n ? BedPart.HEAD : BedPart.FOOT);
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE))
            return state.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
        if (state.getBlock() instanceof LanternBlock)
            return state.setValue(LanternBlock.HANGING, false);
        if (state.getBlock() instanceof CampfireBlock)
            return state.setValue(CampfireBlock.LIT, true);
        if (state.hasProperty(BlockStateProperties.HALF)) {
            final BlockState st = state.setValue(BlockStateProperties.HALF, n ? Half.TOP : Half.BOTTOM);
            return st.hasProperty(BlockStateProperties.OPEN) ? st.setValue(BlockStateProperties.OPEN, e) : st;
        }
        return state;
    }

    /** The saved form of a creature that lives in the ruins; the game fills in the rest when the chunk is done. */
    private static CompoundTag creature(final TerrainModel model, final int x, final int y, final int z, final int id) {
        final CompoundTag t = new CompoundTag();
        t.putString("id", "minecraft:" + switch (id) {
            case Mat.GOLEM -> "iron_golem";
            case Mat.CAT -> "cat";
            case Mat.SHEEP -> "sheep";
            case Mat.CHICKEN -> "chicken";
            default -> "villager";
        });
        final ListTag pos = new ListTag(), turn = new ListTag();
        pos.add(DoubleTag.valueOf(x + 0.5));
        pos.add(DoubleTag.valueOf(y));
        pos.add(DoubleTag.valueOf(z + 0.5));
        t.put("Pos", pos);
        turn.add(FloatTag.valueOf((Noise.hash3(model.s, x, y, z) & 0xffff) * (360f / 65536f)));
        turn.add(FloatTag.valueOf(0f));
        t.put("Rotation", turn);
        t.putBoolean("PersistenceRequired", true);
        if (id == Mat.CHILD)
            t.putInt("Age", -24_000);
        if (id == Mat.VILLAGER || id == Mat.CHILD) {
            // they look like the villagers of the country round the city; their trade is whatever workplace they find
            final CompoundTag data = new CompoundTag();
            data.putString("type", "minecraft:" + switch (model.column(x, z).zone) {
                case Climate.TROPICAL -> "jungle";
                case Climate.DRY -> "desert";
                case Climate.CONTINENTAL -> "taiga";
                case Climate.POLAR -> "snow";
                default -> "plains";
            });
            data.putString("profession", "minecraft:none");
            data.putInt("level", 1);
            t.put("VillagerData", data);
        }
        return t;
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
        if (m == null)
            return false;
        // Minecraft tries these in the overworld too, and reads a whole column of the world each time before it sees that
        // no biome there has them: a quarter of the world generation thread
        if (structure instanceof net.minecraft.world.level.levelgen.structure.structures.NetherFossilStructure)
            return true;
        if (m.planet() == null || structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES)
            return false;
        final boolean spread = structure instanceof JigsawStructure; // villages spread out, most others are small
        return m.built(x, z, spread ? 88f : 26f) || overWater(m, x, z, spread ? 80 : 16);
    }

    /**
     * Whether a lake or a river above sea level reaches within {@code r} blocks of (x, z). Minecraft only knows the sea:
     * it takes a lake's surface for ground and would build a village on the water.
     */
    public static boolean overWater(final TerrainModel m, final int x, final int z, final int r) {
        if (wet(m, x, z))
            return true;
        for (int d = r; d >= 12; d /= 2)
            for (int k = 0; k < 12; k++) {
                final double a = k * Math.PI / 6;
                if (wet(m, x + (int) Math.round(Math.cos(a) * d), z + (int) Math.round(Math.sin(a) * d)))
                    return true;
            }
        return false;
    }

    private static boolean wet(final TerrainModel m, final int x, final int z) {
        final dev.soulvoid.terravasta.core.terrain.Column c = m.column(x, z);
        return c.lakeLevel > c.height; // NaN: no water
    }

    private Ruins() {}
}
