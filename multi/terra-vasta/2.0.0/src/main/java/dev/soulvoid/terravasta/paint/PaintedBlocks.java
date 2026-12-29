package dev.soulvoid.terravasta.paint;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The blocks that come out of the painter's table. Their paint is in a {@link PaintedBlockEntity}. */
public final class PaintedBlocks {

    /**
     * The dye nearest to the paint ({@link PaintData#colour}), 0 for none. What draws a block without its block entity shows
     * this: Voxy knows only block states, and painted houses were bare wood in its land.
     */
    public static final IntegerProperty COLOUR = IntegerProperty.create("colour", 0, 16);

    /** A block that carries paint. */
    public interface Painted extends EntityBlock {
        Woods.Shape shape();

        /** Which way the front (the design's north side) looks if the design turns with the block. */
        Direction front(BlockState state);

        @Override
        default BlockEntity newBlockEntity(final BlockPos pos, final BlockState state) {
            return new PaintedBlockEntity(pos, state);
        }
    }

    public static PaintData paint(final ItemStack s) {
        return s.getOrDefault(TvContent.PAINT.get(), PaintData.PLAIN);
    }

    private static ItemStack picked(final Block b, final LevelReader level, final BlockPos pos) {
        final ItemStack s = new ItemStack(b);
        if (level.getBlockEntity(pos) instanceof PaintedBlockEntity e)
            s.set(TvContent.PAINT.get(), e.paint());
        return s;
    }

    /** Whether the slab in hand is painted like the one at pos (only those make a full block together). */
    private static boolean same(final BlockPlaceContext ctx) {
        return ctx.getLevel().getBlockEntity(ctx.getClickedPos()) instanceof PaintedBlockEntity e && e.paint().equals(paint(ctx.getItemInHand()));
    }

    public static final class Planks extends Block implements Painted {
        public static final DirectionProperty FACING = BlockStateProperties.FACING;

        public Planks(final Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING, COLOUR);
        }

        @Override
        public BlockState getStateForPlacement(final BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, switch (paint(ctx.getItemInHand()).mode()) {
                case LOCKED -> Direction.NORTH;
                case TURNS -> ctx.getHorizontalDirection().getOpposite();
                case ALL_WAYS -> ctx.getNearestLookingDirection().getOpposite();
            });
        }

        @Override
        protected BlockState rotate(final BlockState s, final Rotation r) {
            return s.setValue(FACING, r.rotate(s.getValue(FACING)));
        }

        @Override
        protected BlockState mirror(final BlockState s, final Mirror m) {
            return s.rotate(m.getRotation(s.getValue(FACING)));
        }

        @Override
        public Woods.Shape shape() {
            return Woods.Shape.PLANKS;
        }

        @Override
        public Direction front(final BlockState s) {
            return s.getValue(FACING);
        }

        @Override
        public ItemStack getCloneItemStack(final BlockState s, final HitResult hit, final LevelReader level, final BlockPos pos, final net.minecraft.world.entity.player.Player pl) {
            return picked(this, level, pos);
        }
    }

    public static final class Slab extends SlabBlock implements Painted {
        public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

        public Slab(final Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(FACING, COLOUR);
        }

        @Override
        public BlockState getStateForPlacement(final BlockPlaceContext ctx) {
            final boolean joins = ctx.getLevel().getBlockState(ctx.getClickedPos()).is(this);
            final BlockState s = super.getStateForPlacement(ctx);
            return s == null || joins ? s : s.setValue(FACING, paint(ctx.getItemInHand()).mode() == PaintData.Mode.LOCKED ? Direction.NORTH : ctx.getHorizontalDirection().getOpposite());
        }

        @Override
        protected boolean canBeReplaced(final BlockState s, final BlockPlaceContext ctx) {
            return super.canBeReplaced(s, ctx) && same(ctx);
        }

        @Override
        protected BlockState rotate(final BlockState s, final Rotation r) {
            return s.setValue(FACING, r.rotate(s.getValue(FACING)));
        }

        @Override
        public Woods.Shape shape() {
            return Woods.Shape.SLAB;
        }

        @Override
        public Direction front(final BlockState s) {
            return s.getValue(FACING);
        }

        @Override
        public ItemStack getCloneItemStack(final BlockState s, final HitResult hit, final LevelReader level, final BlockPos pos, final net.minecraft.world.entity.player.Player pl) {
            return picked(this, level, pos);
        }
    }

    public static final class Stairs extends StairBlock implements Painted {
        public Stairs(final Properties p) {
            super(Blocks.OAK_PLANKS.defaultBlockState(), p);
        }

        @Override
        protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(COLOUR);
        }

        @Override
        public Woods.Shape shape() {
            return Woods.Shape.STAIRS;
        }

        /** The front of a stair is its lowest step. */
        @Override
        public Direction front(final BlockState s) {
            return s.getValue(FACING).getOpposite();
        }

        @Override
        public ItemStack getCloneItemStack(final BlockState s, final HitResult hit, final LevelReader level, final BlockPos pos, final net.minecraft.world.entity.player.Player pl) {
            return picked(this, level, pos);
        }
    }

    /** Slabs and stairs that stand upright: the shape is a function of the way they face. */
    private abstract static class Upright extends HorizontalDirectionalBlock implements Painted, SimpleWaterloggedBlock {
        static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

        Upright(final Properties p) {
            super(p);
        }

        @Override
        protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING, WATERLOGGED, COLOUR);
        }

        BlockState wet(final BlockState s, final BlockPlaceContext ctx) {
            return s.setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER);
        }

        @Override
        protected FluidState getFluidState(final BlockState s) {
            return s.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(s);
        }

        @Override
        protected BlockState updateShape(final BlockState s, final Direction d, final BlockState o, final LevelAccessor level, final BlockPos pos, final BlockPos op) {
            if (s.getValue(WATERLOGGED))
                level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
            return super.updateShape(s, d, o, level, pos, op);
        }

        @Override
        protected boolean useShapeForLightOcclusion(final BlockState s) {
            return true;
        }

        @Override
        public ItemStack getCloneItemStack(final BlockState s, final HitResult hit, final LevelReader level, final BlockPos pos, final net.minecraft.world.entity.player.Player pl) {
            return picked(this, level, pos);
        }
    }

    static VoxelShape half(final Direction d) {
        return switch (d) {
            case NORTH -> Block.box(0, 0, 0, 16, 16, 8);
            case SOUTH -> Block.box(0, 0, 8, 16, 16, 16);
            case WEST -> Block.box(0, 0, 0, 8, 16, 16);
            default -> Block.box(8, 0, 0, 16, 16, 16);
        };
    }

    /** Half a block against the side opposite its front. */
    public static final class VerticalSlab extends Upright {
        public static final com.mojang.serialization.MapCodec<VerticalSlab> CODEC = simpleCodec(VerticalSlab::new);
        public static final BooleanProperty DOUBLE = BooleanProperty.create("double");
        private static final VoxelShape[] SHAPES = new VoxelShape[4];

        static {
            for (final Direction d : Direction.Plane.HORIZONTAL)
                SHAPES[d.get2DDataValue()] = half(d.getOpposite());
        }

        public VerticalSlab(final Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false).setValue(DOUBLE, false));
        }

        @Override
        protected com.mojang.serialization.MapCodec<VerticalSlab> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(DOUBLE);
        }

        @Override
        public BlockState getStateForPlacement(final BlockPlaceContext ctx) {
            final BlockState there = ctx.getLevel().getBlockState(ctx.getClickedPos());
            if (there.is(this))
                return there.setValue(DOUBLE, true).setValue(WATERLOGGED, false);
            // against the wall that was clicked; on a floor or ceiling, on the side away from the player
            final Direction side = ctx.getClickedFace();
            final Direction f;
            if (side.getAxis().isHorizontal())
                f = side;
            else {
                final Direction look = ctx.getHorizontalDirection();
                final double in = look.getAxis() == Direction.Axis.X ? ctx.getClickLocation().x - ctx.getClickedPos().getX() : ctx.getClickLocation().z - ctx.getClickedPos().getZ();
                f = (look.getAxisDirection() == Direction.AxisDirection.POSITIVE ? in > 0.5 : in < 0.5) ? look.getOpposite() : look;
            }
            return wet(defaultBlockState().setValue(FACING, f), ctx);
        }

        @Override
        protected boolean canBeReplaced(final BlockState s, final BlockPlaceContext ctx) {
            return !s.getValue(DOUBLE) && ctx.getItemInHand().is(asItem()) && same(ctx) && (!ctx.replacingClickedOnBlock() || ctx.getClickedFace() == s.getValue(FACING));
        }

        @Override
        public boolean canPlaceLiquid(final net.minecraft.world.entity.player.Player p, final BlockGetter l, final BlockPos pos, final BlockState s, final net.minecraft.world.level.material.Fluid f) {
            return !s.getValue(DOUBLE) && super.canPlaceLiquid(p, l, pos, s, f);
        }

        @Override
        protected VoxelShape getShape(final BlockState s, final BlockGetter l, final BlockPos pos, final CollisionContext c) {
            return s.getValue(DOUBLE) ? Shapes.block() : SHAPES[s.getValue(FACING).get2DDataValue()];
        }

        @Override
        public Woods.Shape shape() {
            return Woods.Shape.VERTICAL_SLAB;
        }

        @Override
        public Direction front(final BlockState s) {
            return s.getValue(FACING);
        }
    }

    /** Stairs standing on end: a block without the upright quarter between its front and the side to the right of that. */
    public static final class VerticalStairs extends Upright {
        public static final com.mojang.serialization.MapCodec<VerticalStairs> CODEC = simpleCodec(VerticalStairs::new);
        private static final VoxelShape[] SHAPES = new VoxelShape[4];

        static {
            for (final Direction d : Direction.Plane.HORIZONTAL)
                SHAPES[d.get2DDataValue()] = Shapes.join(Shapes.block(), Shapes.join(half(d), half(d.getClockWise()), BooleanOp.AND), BooleanOp.ONLY_FIRST);
        }

        public VerticalStairs(final Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
        }

        @Override
        protected com.mojang.serialization.MapCodec<VerticalStairs> codec() {
            return CODEC;
        }

        /** The open corner is the one nearest the player. */
        @Override
        public BlockState getStateForPlacement(final BlockPlaceContext ctx) {
            final float a = ctx.getRotation() * ((float) Math.PI / 180f);
            final boolean east = Math.sin(a) > 0.0, north = Math.cos(a) > 0.0; // the player looks west / south
            return wet(defaultBlockState().setValue(FACING, north ? east ? Direction.NORTH : Direction.WEST : east ? Direction.EAST : Direction.SOUTH), ctx);
        }

        @Override
        protected VoxelShape getShape(final BlockState s, final BlockGetter l, final BlockPos pos, final CollisionContext c) {
            return SHAPES[s.getValue(FACING).get2DDataValue()];
        }

        @Override
        public Woods.Shape shape() {
            return Woods.Shape.VERTICAL_STAIRS;
        }

        @Override
        public Direction front(final BlockState s) {
            return s.getValue(FACING);
        }
    }

    /** The item: says how it will turn, so nobody has to try. */
    public static final class PaintedItem extends BlockItem {
        public PaintedItem(final Block b, final Properties p) {
            super(b, p);
        }

        @Override
        protected BlockState getPlacementState(final BlockPlaceContext ctx) {
            final BlockState s = super.getPlacementState(ctx);
            return s == null ? null : s.setValue(COLOUR, paint(ctx.getItemInHand()).colour());
        }

        @Override
        public void appendHoverText(final ItemStack s, final TooltipContext ctx, final List<Component> out, final TooltipFlag flag) {
            super.appendHoverText(s, ctx, out, flag);
            final PaintData d = paint(s);
            out.add(d.base().getName().withStyle(net.minecraft.ChatFormatting.GRAY));
            out.add(Component.translatable("terravasta.paint.mode." + d.mode().getSerializedName() + ".tip").withStyle(net.minecraft.ChatFormatting.BLUE));
        }
    }

    static boolean isDouble(final BlockState s) {
        return s.hasProperty(SlabBlock.TYPE) && s.getValue(SlabBlock.TYPE) == SlabType.DOUBLE;
    }

    private PaintedBlocks() {}
}
