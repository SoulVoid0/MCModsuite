package dev.soulvoid.terravasta.mixin;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Fast terrain fill for Terra Vasta chunks. Vanilla evaluates and places every block of the column, which for worlds
 * tens of thousands of blocks tall is far too slow. The terrain model knows where the surface, the overhang band and
 * the caves are, so only those sections (plus the sea surface, the ore-vein layer and the bedrock floor) go through
 * vanilla's fill, each with its own noise chunk limited to that height range. Everything else is filled as whole
 * single-block sections: solid rock below, open water or air above.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorMixin {





    @Shadow @Final private Holder<NoiseGeneratorSettings> settings;
    @Shadow @Final private Supplier<Aquifer.FluidPicker> globalFluidPicker;

    @Shadow
    protected abstract ChunkAccess doFill(Blender blender, StructureManager structureManager, RandomState random, ChunkAccess chunk,
        int minCellY, int cellCountY);

    /**
     * The noise chunk kept on each chunk while it generates (climate sampling, surface, carvers) only needs the height
     * band around the surface; a full-height one holds megabytes of interpolation slices per chunk.
     */
    @Inject(method = "createNoiseChunk", at = @At("HEAD"), cancellable = true)
    private void terravasta$smallNoiseChunk(final ChunkAccess chunk, final StructureManager structures, final Blender blender,
        final RandomState random, final CallbackInfoReturnable<NoiseChunk> cir) {
        final TerrainModel model = TerraWorlds.model(random);
        if (model == null)
            return;
        final NoiseGeneratorSettings gs = settings.value();
        final NoiseSettings ns = gs.noiseSettings().clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
        final ChunkPos cp = chunk.getPos();
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int dz = 0; dz <= 16; dz += 8)
            for (int dx = 0; dx <= 16; dx += 8) {
                final float h = model.height(cp.getMinBlockX() + dx, cp.getMinBlockZ() + dz);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
        final int y0 = Math.max(ns.minY(), Math.floorDiv((int) lo - 48, 16) * 16);
        final int y1 = Math.min(ns.minY() + ns.height(), Math.max(y0 + 16, Math.floorDiv((int) hi + 48 + 15, 16) * 16));
        final NoiseSettings band = NoiseSettings.create(y0, y1 - y0, ns.noiseSizeHorizontal(), ns.noiseSizeVertical());
        cir.setReturnValue(new NoiseChunk(16 / band.getCellWidth(), random, cp.getMinBlockX(), cp.getMinBlockZ(), band,
            Beardifier.forStructuresInChunk(structures, cp), gs, globalFluidPicker.get(), blender));
    }

    /** Marks the surface band so {@link ChunkBiomeMixin} only samples biomes in full detail where they matter. */
    @Inject(method = "doCreateBiomes", at = @At("HEAD"), require = 0)
    private void terravasta$biomeBand(final Blender blender, final RandomState random, final StructureManager structures,
        final ChunkAccess chunk, final org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        final TerrainModel model = TerraWorlds.model(random);
        if (model == null) {
            dev.soulvoid.terravasta.worldgen.BiomeBand.CURRENT.remove();
            return;
        }
        final ChunkPos cp = chunk.getPos();
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int dz = 0; dz <= 16; dz += 8)
            for (int dx = 0; dx <= 16; dx += 8) {
                final float h = model.height(cp.getMinBlockX() + dx, cp.getMinBlockZ() + dz);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
        final dev.soulvoid.terravasta.worldgen.BiomeBand band = new dev.soulvoid.terravasta.worldgen.BiomeBand(
            Math.floorDiv((int) lo - 128, 16), Math.floorDiv((int) hi + 64, 16));
        band.tunnelBiome = structures.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME)
            .getHolder(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("terravasta", "city_tunnels")).orElse(null);
        if (band.tunnelBiome != null)
            band.tunnels = model.tunnels(cp.getMinBlockX(), cp.getMinBlockZ());
        dev.soulvoid.terravasta.worldgen.BiomeBand.CURRENT.set(band);
    }

    @Inject(method = "doCreateBiomes", at = @At("RETURN"), require = 0)
    private void terravasta$biomeBandEnd(final Blender blender, final RandomState random, final StructureManager structures,
        final ChunkAccess chunk, final org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        dev.soulvoid.terravasta.worldgen.BiomeBand.CURRENT.remove();
    }

    /** Abandoned cities, roads and bridges, and the plants of the lakes (planet worlds), once the surface blocks are in. */
    @Inject(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
        at = @At("RETURN"), require = 1)
    private void terravasta$ruins(final net.minecraft.server.level.WorldGenRegion region, final StructureManager structures,
        final RandomState random, final ChunkAccess chunk, final org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        final TerrainModel model = TerraWorlds.model(random);
        if (model != null && model.planet() != null) {
            dev.soulvoid.terravasta.worldgen.Ruins.place(model, chunk, region.getLevel());
            dev.soulvoid.terravasta.worldgen.LakeLife.plant(model, chunk);
        }
    }

    @Inject(method = "fillFromNoise", at = @At("HEAD"), cancellable = true)

    private void terravasta$fastFill(final Blender blender,



                                      final RandomState random, final StructureManager structures,
        final ChunkAccess chunk, final CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        final TerrainModel model = TerraWorlds.model(random);
        if (model == null)
            return;




        cir.setReturnValue(CompletableFuture.supplyAsync(Util.wrapThreadWithTaskName("wgen_fill_noise",
            () -> terravasta$fill(model, blender, random, structures, chunk)), Util.backgroundExecutor()));

    }

    private ChunkAccess terravasta$fill(final TerrainModel model, final Blender blender, final RandomState random,
        final StructureManager structures, final ChunkAccess chunk) {
        final long t0 = System.nanoTime();
        try {
            return terravasta$fill0(model, blender, random, structures, chunk);
        } finally {
            dev.soulvoid.terravasta.worldgen.GenStats.fill(System.nanoTime() - t0);
        }
    }

    private ChunkAccess terravasta$fill0(final TerrainModel model, final Blender blender, final RandomState random,
        final StructureManager structures, final ChunkAccess chunk) {
        final long t0 = System.nanoTime();
        final NoiseGeneratorSettings gs = settings.value();
        final NoiseSettings ns = gs.noiseSettings().clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
        final int cellH = ns.getCellHeight();
        if (ns.height() <= 0)
            return chunk;
        final ChunkPos cp = chunk.getPos();
        final int n = chunk.getSectionsCount();
        // which sections vanilla fills (surface band, sea surface, ore veins, bedrock floor); the rest is built from the
        // terrain model alone, by the same code that rebuilds unsaved sections when a chunk loads (worldgen.DeepFill)
        final dev.soulvoid.terravasta.worldgen.DeepFill.Plan plan = dev.soulvoid.terravasta.worldgen.DeepFill.plan(model, cp, ns.minY(),
            ns.height(), cellH, chunk.getSectionYFromSectionIndex(0), n);
        final boolean[] vanilla = plan.vanilla;

        final long tA = System.nanoTime();
        final Beardifier beard = Beardifier.forStructuresInChunk(structures, cp);
        final ChunkAccessAccessor acc = (ChunkAccessAccessor) chunk;
        final NoiseChunk prev = acc.terravasta$getNoiseChunk();
        try {
            for (int i = 0; i < n; ) {
                if (!vanilla[i]) {
                    i++;
                    continue;
                }
                int j = i;
                while (j < n && vanilla[j])
                    j++;
                final int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
                final int y1 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(j - 1)) + 16;
                final NoiseSettings band = NoiseSettings.create(y0, y1 - y0, ns.noiseSizeHorizontal(), ns.noiseSizeVertical());
                final NoiseChunk nc = new NoiseChunk(16 / band.getCellWidth(), random, cp.getMinBlockX(), cp.getMinBlockZ(), band, beard,
                    gs, globalFluidPicker.get(), blender);
                acc.terravasta$setNoiseChunk(nc);
                doFill(blender, structures, random, chunk, Math.floorDiv(y0, cellH), (y1 - y0) / cellH);
                i = j;
            }
        } finally {
            acc.terravasta$setNoiseChunk(prev);
        }

        final long tB = System.nanoTime();
        // everything else: whole-section rock / water / air, caverns, worm caves, ores and rock patches. Ores go into the
        // vanilla sections too, so any wall a cave, a mineshaft or a player opens shows them (worldgen.DeepRock)
        final BlockState stone = gs.defaultBlock();
        final LevelChunkSection[] sections = chunk.getSections();
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<float[][]> worms = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        final var blobs = dev.soulvoid.terravasta.worldgen.DeepRock.blobCache();
        int band = 0, carved = 0;
        for (int i = 0; i < n; i++) {
            if (vanilla[i]) {
                if (!sections[i].hasOnlyAir())
                    sections[i] = dev.soulvoid.terravasta.worldgen.DeepRock.generate(model, sections[i], dev.soulvoid.terravasta.Mc.chunkX(cp),
                        chunk.getSectionYFromSectionIndex(i), dev.soulvoid.terravasta.Mc.chunkZ(cp), null, blobs);
                continue;
            }
            sections[i] = dev.soulvoid.terravasta.worldgen.DeepFill.deep(model, plan, i, cp, stone, sections[i], worms, blobs);
            // built from the seed alone: needs no saving until something changes it (delta.ColumnStorage)
            ((dev.soulvoid.terravasta.delta.DeltaSection) sections[i]).terravasta$setPristine(true);
            if (plan.cavern[i]) {
                band++;
                if (!((dev.soulvoid.terravasta.worldgen.SharedSection) sections[i]).terravasta$isShared())
                    carved++;
            }
        }
        int own = 0;
        for (int i = 0; i < n; i++)
            own += ((dev.soulvoid.terravasta.worldgen.SharedSection) sections[i]).terravasta$isShared() ? 0 : 1;
        dev.soulvoid.terravasta.worldgen.GenStats.parts(tA - t0, tB - tA, 0, System.nanoTime() - tB, band, carved, own);
        return chunk;
    }
}
