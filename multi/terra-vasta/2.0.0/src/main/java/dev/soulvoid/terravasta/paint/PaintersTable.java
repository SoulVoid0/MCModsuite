package dev.soulvoid.terravasta.paint;

import java.util.List;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/** The workbench planks are painted at. Paint buckets, paper and the design being worked on stay in it. */
public final class PaintersTable extends BaseEntityBlock {

    /** Designs on a sheet of paper, buckets in the table. */
    public static final int SAVED = 12, BUCKETS = 16;
    /** Slots of the table: what is painted, the paper, the buckets, and one that only tells the client what the design is. */
    public static final int INPUT = 0, PAPER = 1, FIRST_BUCKET = 2, DESIGN = FIRST_BUCKET + BUCKETS, SIZE = DESIGN + 1;

    public static final MapCodec<PaintersTable> CODEC = simpleCodec(PaintersTable::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public PaintersTable(final Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<PaintersTable> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(final BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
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
    protected RenderShape getRenderShape(final BlockState s) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(final BlockPos pos, final BlockState s) {
        return new Entity(pos, s);
    }

    @Override
    protected InteractionResult useWithoutItem(final BlockState s, final Level level, final BlockPos pos, final Player player, final BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof Entity e)
            player.openMenu(e, pos);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected void onRemove(final BlockState s, final Level level, final BlockPos pos, final BlockState now, final boolean moved) {
        if (!s.is(now.getBlock()) && level.getBlockEntity(pos) instanceof Entity e) {
            e.items.setItem(DESIGN, ItemStack.EMPTY); // a picture of the design, not a block anybody made
            Containers.dropContents(level, pos, e.items);
        }
        super.onRemove(s, level, pos, now, moved);
    }

    public static final class Entity extends BlockEntity implements MenuProvider {
        public final SimpleContainer items = new SimpleContainer(SIZE) {
            @Override
            public void setChanged() {
                super.setChanged();
                Entity.this.setChanged();
            }

            @Override
            public boolean stillValid(final Player p) {
                return net.minecraft.world.Container.stillValidBlockEntity(Entity.this, p);
            }
        };
        PaintData design = PaintData.PLAIN;
        List<Integer> brush = List.of();
        /** Slabs and stairs come out standing on end. */
        boolean upright;

        public Entity(final BlockPos pos, final BlockState s) {
            super(TvContent.TABLE_ENTITY.get(), pos, s);
        }

        @Override
        protected void loadAdditional(final CompoundTag tag, final HolderLookup.Provider regs) {
            super.loadAdditional(tag, regs);
            final NonNullList<ItemStack> l = NonNullList.withSize(SIZE, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, l, regs);
            for (int i = 0; i < DESIGN; i++)
                items.setItem(i, l.get(i));
            design = PaintData.CODEC.parse(regs.createSerializationContext(NbtOps.INSTANCE), tag.get("design") == null ? new CompoundTag() : tag.get("design")).result().orElse(PaintData.PLAIN);
            brush = java.util.Arrays.stream(tag.getIntArray("brush")).boxed().toList();
            upright = tag.getBoolean("upright");
        }

        @Override
        protected void saveAdditional(final CompoundTag tag, final HolderLookup.Provider regs) {
            super.saveAdditional(tag, regs);
            final NonNullList<ItemStack> l = NonNullList.withSize(SIZE, ItemStack.EMPTY);
            for (int i = 0; i < DESIGN; i++)
                l.set(i, items.getItem(i));
            ContainerHelper.saveAllItems(tag, l, regs);
            PaintData.CODEC.encodeStart(regs.createSerializationContext(NbtOps.INSTANCE), design).result().ifPresent(t -> tag.put("design", t));
            tag.putIntArray("brush", brush);
            tag.putBoolean("upright", upright);
        }

        @Override
        public Component getDisplayName() {
            return Component.translatable("block.terravasta.painters_table");
        }

        @Override
        public AbstractContainerMenu createMenu(final int id, final Inventory inv, final Player p) {
            return new PaintersMenu(id, inv, items, this);
        }
    }
}
