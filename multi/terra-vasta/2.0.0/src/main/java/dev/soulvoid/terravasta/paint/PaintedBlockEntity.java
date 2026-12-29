package dev.soulvoid.terravasta.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/** Holds the paint of one painted block. */
public final class PaintedBlockEntity extends BlockEntity {

    public static final ModelProperty<PaintData> PAINT = new ModelProperty<>();
    public static final String KEY = "paint";

    private PaintData paint = PaintData.PLAIN;

    public PaintedBlockEntity(final BlockPos pos, final BlockState state) {
        super(TvContent.PAINTED_ENTITY.get(), pos, state);
    }

    public PaintData paint() {
        return paint;
    }

    public void paint(final PaintData p) {
        paint = p;
        setChanged();
        if (level != null && !level.isClientSide()) {
            colour();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Blocks from before 3.0.2 do not have their colour in the block state yet. */
    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide())
            colour();
    }

    private void colour() {
        final BlockState s = getBlockState();
        if (s.hasProperty(PaintedBlocks.COLOUR) && s.getValue(PaintedBlocks.COLOUR) != paint.colour())
            level.setBlock(worldPosition, s.setValue(PaintedBlocks.COLOUR, paint.colour()), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    @Override
    protected void loadAdditional(final CompoundTag tag, final HolderLookup.Provider regs) {
        super.loadAdditional(tag, regs);
        if (tag.contains(KEY))
            paint = PaintData.CODEC.parse(regs.createSerializationContext(NbtOps.INSTANCE), tag.get(KEY)).result().orElse(PaintData.PLAIN);
        repaint();
    }

    @Override
    protected void saveAdditional(final CompoundTag tag, final HolderLookup.Provider regs) {
        super.saveAdditional(tag, regs);
        PaintData.CODEC.encodeStart(regs.createSerializationContext(NbtOps.INSTANCE), paint).result().ifPresent(t -> tag.put(KEY, t));
    }

    @Override
    protected void applyImplicitComponents(final DataComponentInput in) {
        super.applyImplicitComponents(in);
        paint = in.getOrDefault(TvContent.PAINT.get(), PaintData.PLAIN);
        repaint();
    }

    @Override
    protected void collectImplicitComponents(final DataComponentMap.Builder out) {
        super.collectImplicitComponents(out);
        out.set(TvContent.PAINT.get(), paint);
    }

    @Override
    public void removeComponentsFromTag(final CompoundTag tag) {
        tag.remove(KEY);
    }

    @Override
    public CompoundTag getUpdateTag(final HolderLookup.Provider regs) {
        return saveCustomOnly(regs);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(final Connection net, final ClientboundBlockEntityDataPacket pkt, final HolderLookup.Provider regs) {
        super.onDataPacket(net, pkt, regs);
        repaint();
    }

    private void repaint() {
        if (level != null && level.isClientSide()) {
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL_IMMEDIATE);
        }
    }

    @Override
    public ModelData getModelData() {
        return ModelData.of(PAINT, paint);
    }
}
