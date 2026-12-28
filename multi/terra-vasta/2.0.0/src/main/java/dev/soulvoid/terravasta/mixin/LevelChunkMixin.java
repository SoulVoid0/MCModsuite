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



                            final Registry<Biome> biomes, final long inhabited, final LevelChunkSection[] sections,

                            final BlendingData blending) {
        super(pos, upgrade, height, biomes, inhabited, sections, blending);
    }

    /** No biomes in planet worlds: what the chunk was generated with is not kept, whether it is new or from an older save. */
    @Inject(method = "<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/UpgradeData;Lnet/minecraft/world/ticks/LevelChunkTicks;Lnet/minecraft/world/ticks/LevelChunkTicks;J[Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;Lnet/minecraft/world/level/levelgen/blending/BlendingData;)V",
        at = @At("TAIL"))
    private void terravasta$noBiomes(final net.minecraft.world.level.Level level, final ChunkPos pos, final UpgradeData upgrade,
                                     final LevelChunkTicks<Block> blocks, final LevelChunkTicks<Fluid> fluids, final long inhabited,
                                     final LevelChunkSection[] given, final LevelChunk.PostLoadProcessor post, final BlendingData blending,
                                     final CallbackInfo ci) {
        final dev.soulvoid.terravasta.worldgen.Habitats h = level instanceof ServerLevel s ? dev.soulvoid.terravasta.worldgen.Habitats.of(s) : null;
        if (h != null)
            for (final LevelChunkSection s : getSections())
                ((dev.soulvoid.terravasta.worldgen.SharedSection) s).terravasta$setBiomes(h.earth());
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




            this.setUnsaved(true); // an old delta save: write it back in the current format (delta.ColumnStorage)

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
