package dev.soulvoid.terravasta.mixin;

import java.util.Map;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelChunkTicks;

import dev.soulvoid.terravasta.delta.DeltaChunk;
import dev.soulvoid.terravasta.delta.DeltaSection;
import dev.soulvoid.terravasta.delta.DeltaStorage;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin extends ChunkAccess implements DeltaChunk, DeltaStorage.ChunkAccessor {

    @Shadow @Final @Mutable
    private LevelChunkTicks<Block> blockTicks;
    @Shadow @Final @Mutable
    private LevelChunkTicks<Fluid> fluidTicks;

    @Unique
    private boolean terravasta$tracked;
    @Unique
    private boolean terravasta$restored;

    private LevelChunkMixin(final ChunkPos pos, final UpgradeData upgrade, final LevelHeightAccessor height,
//#if MC >= 12109
                            final net.minecraft.world.level.chunk.PalettedContainerFactory biomes, final long inhabited, final LevelChunkSection[] sections,
//#else
//$$                            final Registry<Biome> biomes, final long inhabited, final LevelChunkSection[] sections,
//#endif
                            final BlendingData blending) {
        super(pos, upgrade, height, biomes, inhabited, sections, blending);
    }

    /** A chunk that just finished generating: from now on record every block change. */
    @Inject(method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ProtoChunk;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;)V",
        at = @At("TAIL"))
    private void terravasta$generated(final ServerLevel level, final ProtoChunk proto, final LevelChunk.PostLoadProcessor post,
                                      final CallbackInfo ci) {
        if (!DeltaStorage.isTerraVasta(level))
            return;
        for (final LevelChunkSection s : getSections())
            ((DeltaSection) s).terravasta$setTracking(true);
        terravasta$tracked = true;
        final CompoundTag saved = DeltaStorage.takePending(level, getPos());
        if (saved != null) {
            terravasta$restored = true;
            // the original generation's entities are in the entity storage already
            proto.getEntities().clear();
            DeltaStorage.apply(level, (LevelChunk) (Object) this, saved, this);
//#if MC >= 12102
            if (!DeltaStorage.savesDeltas(level))
                this.markUnsaved(); // deltaStorage turned off: write it back as a full chunk
//#else
//$$            this.setUnsaved(true); // an old delta save: write it back in the current format (delta.ColumnStorage)
//#endif
        }
    }

    @Override
    public boolean terravasta$tracked() {
        return terravasta$tracked;
    }

    @Override
    public void terravasta$setTracked(final boolean tracked) {
        terravasta$tracked = tracked;
    }

    @Override
    public boolean terravasta$restored() {
        return terravasta$restored;
    }

    @Override
    public Map<BlockPos, BlockEntity> blockEntities() {
        return this.blockEntities;
    }

    @Override
    public Map<BlockPos, CompoundTag> pendingBlockEntities() {
        return this.pendingBlockEntities;
    }

    @Override
    public LevelChunkTicks<Block> blockTicks() {
        return this.blockTicks;
    }

    @Override
    public LevelChunkTicks<Fluid> fluidTicks() {
        return this.fluidTicks;
    }

    @Override
    public void setTicks(final LevelChunkTicks<Block> blocks, final LevelChunkTicks<Fluid> fluids) {
        this.blockTicks = blocks;
        this.fluidTicks = fluids;
    }
}
