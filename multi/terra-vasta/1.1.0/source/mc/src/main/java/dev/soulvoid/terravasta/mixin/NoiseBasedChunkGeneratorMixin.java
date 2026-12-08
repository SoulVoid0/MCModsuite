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
//#if MC >= 12109
    private static final net.minecraft.world.level.chunk.Strategy<net.minecraft.world.level.block.state.BlockState> TERRAVASTA_STATES =
        net.minecraft.world.level.chunk.Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);
//#endif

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
        dev.soulvoid.terravasta.worldgen.BiomeBand.CURRENT.set(new dev.soulvoid.terravasta.worldgen.BiomeBand(
            Math.floorDiv((int) lo - 128, 16), Math.floorDiv((int) hi + 64, 16)));
    }

    @Inject(method = "doCreateBiomes", at = @At("RETURN"), require = 0)
    private void terravasta$biomeBandEnd(final Blender blender, final RandomState random, final StructureManager structures,
        final ChunkAccess chunk, final org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        dev.soulvoid.terravasta.worldgen.BiomeBand.CURRENT.remove();
    }

    @Inject(method = "fillFromNoise", at = @At("HEAD"), cancellable = true)
//#if MC >= 12100
    private void terravasta$fastFill(final Blender blender,
//#else
//$$    private void terravasta$fastFill(final java.util.concurrent.Executor executor, final Blender blender,
//#endif
                                      final RandomState random, final StructureManager structures,
        final ChunkAccess chunk, final CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        final TerrainModel model = TerraWorlds.model(random);
        if (model == null)
            return;
//#if MC >= 12102
        cir.setReturnValue(CompletableFuture.supplyAsync(() -> terravasta$fill(model, blender, random, structures, chunk),
            Util.backgroundExecutor().forName("wgen_fill_noise")));
//#else
//$$        cir.setReturnValue(CompletableFuture.supplyAsync(Util.wrapThreadWithTaskName("wgen_fill_noise",
//$$            () -> terravasta$fill(model, blender, random, structures, chunk)), Util.backgroundExecutor()));
//#endif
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
        final int minY = ns.minY(), maxY = minY + ns.height(), cellH = ns.getCellHeight();
        if (ns.height() <= 0)
            return chunk;
        final ChunkPos cp = chunk.getPos();
        final int sea = model.settings.seaLevel();
        final boolean caves = model.settings.caves();

        // height range that needs per-block work: surface +- overhang noise, caves under it
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        boolean wet = false;
        for (int dz = 0; dz <= 16; dz += 2)
            for (int dx = 0; dx <= 16; dx += 2) {
                final Column c = model.column(cp.getMinBlockX() + dx, cp.getMinBlockZ() + dz);
                final float h = c.height, a = c.roughness;
                lo = Math.min(lo, (int) Math.floor(h - (caves ? 264f : a + 10f)));
                hi = Math.max(hi, (int) Math.ceil(h + 1.6f * a + 4f));
                wet |= h < sea;
            }
        lo = Math.max(minY, Math.floorDiv(lo - cellH, 16) * 16);
        hi = Math.min(maxY, Math.floorDiv(hi + cellH + 15, 16) * 16);

        // massive cavern layers deep under the surface band: sections any of them can reach
        final int n = chunk.getSectionsCount();
        final boolean[] cavern = new boolean[n];
        final float[] layers = new float[128];
        for (int dz = 0; dz <= 16; dz += 4)
            for (int dx = 0; dx <= 16; dx += 4) {
                final int c = model.cavernLayers(cp.getMinBlockX() + dx, cp.getMinBlockZ() + dz, layers);
                for (int k = 0; k < c; k++) {
                    final float reach = TerrainModel.cavernReach(layers[2 * k + 1]) + cellH;
                    final int s0 = Math.max(0, chunk.getSectionIndex(Math.max(minY, (int) Math.floor(layers[2 * k] - reach))));
                    final int s1 = Math.min(n - 1, chunk.getSectionIndex(Math.min(maxY - 1, (int) Math.ceil(layers[2 * k] + reach))));
                    for (int i = s0; i <= s1; i++)
                        cavern[i] = true;
                }
            }
        final boolean[] vanilla = new boolean[n];
        for (int i = 0; i < n; i++) {
            final int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)), y1 = y0 + 16;
            if (y0 < minY || y1 > maxY)
                continue;
            // deep cavern sections are carved directly from the terrain model below (much cheaper than vanilla's fill)
            cavern[i] &= y1 <= lo;
            vanilla[i] = (y1 > lo && y0 < hi) // surface band
                || y0 == minY // bedrock floor
                || (y1 > -64 && y0 < 64 && y0 < hi) // ore veins and the deepslate transition
                || (wet && y0 <= sea - 1 && sea - 1 < y1); // sea surface
        }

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
        // whole sections: rock below the band, water / air above it
        final BlockState stone = gs.defaultBlock();
        final BlockState deep = Blocks.DEEPSLATE.defaultBlockState();
        final BlockState water = Blocks.WATER.defaultBlockState();
        final LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < n; i++) {
            if (vanilla[i])
                continue;
            final int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)), y1 = y0 + 16;
            if (y0 < minY || y1 > maxY)
                continue;
            final BlockState fill;
            if (y1 <= lo)
                fill = y0 >= 0 ? stone : deep;
            else if (y0 >= hi && y1 <= sea)
                fill = water;
            else
                continue; // air
            final LevelChunkSection old = sections[i];
//#if MC >= 12109
            sections[i] = new LevelChunkSection(new PalettedContainer<>(fill, TERRAVASTA_STATES),
//#elseif MC >= 12000
//$$            sections[i] = new LevelChunkSection(new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, fill, PalettedContainer.Strategy.SECTION_STATES),
//#else
//$$            sections[i] = new LevelChunkSection(chunk.getSectionYFromSectionIndex(i),
//$$                new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, fill, PalettedContainer.Strategy.SECTION_STATES),
//#endif
                old.getBiomes());
        }
        // massive caverns in the rock below the surface band: terrain model density on vanilla's cell grid
        // (4 x 8 x 4 blocks), interpolated like vanilla does, air where it is negative
        final BlockState air = Blocks.AIR.defaultBlockState();
        final int bx = cp.getMinBlockX(), bz = cp.getMinBlockZ();
        final double[] d = new double[5 * 3 * 5];
        for (int i = 0; i < n; i++) {
            if (!cavern[i] || vanilla[i])
                continue;
            final int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            boolean any = false;
            for (int cx = 0; cx < 5; cx++)
                for (int cz = 0; cz < 5; cz++)
                    for (int cy = 0; cy < 3; cy++) {
                        final double v = model.density(bx + cx * 4, y0 + cy * 8, bz + cz * 4);
                        d[(cx * 5 + cz) * 3 + cy] = v;
                        any |= v < 0;
                    }
            if (!any)
                continue;
            final LevelChunkSection sec = sections[i];
            for (int x = 0; x < 16; x++) {
                final int cx = x >> 2;
                final double fx = (x & 3) / 4.0;
                for (int z = 0; z < 16; z++) {
                    final int cz = z >> 2;
                    final double fz = (z & 3) / 4.0;
                    for (int y = 0; y < 16; y++) {
                        final int cy = y >> 3;
                        final double fy = (y & 7) / 8.0;
                        final double c00 = lerp(fy, d[(cx * 5 + cz) * 3 + cy], d[(cx * 5 + cz) * 3 + cy + 1]);
                        final double c10 = lerp(fy, d[((cx + 1) * 5 + cz) * 3 + cy], d[((cx + 1) * 5 + cz) * 3 + cy + 1]);
                        final double c01 = lerp(fy, d[(cx * 5 + cz + 1) * 3 + cy], d[(cx * 5 + cz + 1) * 3 + cy + 1]);
                        final double c11 = lerp(fy, d[((cx + 1) * 5 + cz + 1) * 3 + cy], d[((cx + 1) * 5 + cz + 1) * 3 + cy + 1]);
                        if (lerp(fz, lerp(fx, c00, c10), lerp(fx, c01, c11)) < 0)
                            sec.setBlockState(x, y, z, air, false);
                    }
                }
            }
        }
        final long tC = System.nanoTime();
        int carved = 0;
        for (int i = 0; i < n; i++)
            if (cavern[i] && !vanilla[i] && !((dev.soulvoid.terravasta.worldgen.SharedSection) sections[i]).terravasta$isShared())
                carved++;
        // worm caves in the rock below the surface band, then ores and rock patches in every section with rock in it,
        // so any wall a cave, a mineshaft or a player opens shows them (worldgen.DeepRock)
        final boolean worming = caves && dev.soulvoid.terravasta.core.terrain.TerrainModel.massiveCaves;
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<float[][]> worms = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        final var blobs = dev.soulvoid.terravasta.worldgen.DeepRock.blobCache();
        for (int i = 0; i < n; i++) {
            if (sections[i].hasOnlyAir())
                continue;
            final int sy = chunk.getSectionYFromSectionIndex(i), y0 = SectionPos.sectionToBlockCoord(sy);
            sections[i] = dev.soulvoid.terravasta.worldgen.DeepRock.generate(model, sections[i], cp.x, sy, cp.z,
                worming && !vanilla[i] && y0 + 16 <= lo && y0 > minY ? worms : null, blobs);
        }
        int band = 0, own = 0;
        for (int i = 0; i < n; i++) {
            band += cavern[i] && !vanilla[i] ? 1 : 0;
            own += ((dev.soulvoid.terravasta.worldgen.SharedSection) sections[i]).terravasta$isShared() ? 0 : 1;
        }
        dev.soulvoid.terravasta.worldgen.GenStats.parts(tA - t0, tB - tA, tC - tB, System.nanoTime() - tC, band, carved, own);
        return chunk;
    }

    private static double lerp(final double t, final double a, final double b) {
        return a + t * (b - a);
    }
}
