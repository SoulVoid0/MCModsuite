package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Fast fill for tall Terra Vasta columns: the density pipeline only runs on the sections that can hold anything but
 * plain rock, water or air (the surface band, the bedrock floor, the deepslate transition, the sea surface). Every
 * other section is filled whole with one block state, which is exact for Terra Vasta terrain.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorMixin {

    @Shadow @Final private Holder<NoiseGeneratorSettings> settings;

    @Unique
    private static final Strategy<BlockState> TERRAVASTA_STATES = Strategy.createForBlockStates(net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY);

    @Inject(method = "doFill", at = @At("HEAD"), cancellable = true)
    private void terravasta$fastFill(final NoiseChunk noiseChunk, final ChunkAccess chunk, final CallbackInfo ci) {
        final TerrainModel model = TerraWorlds.model(((NoiseChunkAccessor) noiseChunk).terravasta$randomState());
        if (model == null)
            return;
        ci.cancel();
        final long t0 = System.nanoTime();
        try {
            terravasta$fill(model, noiseChunk, chunk);
        } finally {
            dev.soulvoid.terravasta.worldgen.GenStats.fill(System.nanoTime() - t0);
        }
    }

    @Unique
    private void terravasta$fill(final TerrainModel model, final NoiseChunk noiseChunk, final ChunkAccess chunk) {
        final NoiseGeneratorSettings gs = settings.value();
        final DensityVolume full = noiseChunk.volume();
        final int minY = full.minBlockY(), maxY = full.maxBlockY() + 1;
        final ChunkPos cp = chunk.getPos();
        final int sea = model.settings.seaLevel();
        final boolean caves = model.settings.caves();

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
        lo = Math.max(minY, Math.floorDiv(lo - 8, 16) * 16);
        hi = Math.min(maxY, Math.floorDiv(hi + 8 + 15, 16) * 16);

        final int n = chunk.getSectionsCount();
        final boolean[] vanilla = new boolean[n];
        for (int i = 0; i < n; i++) {
            final int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)), y1 = y0 + 16;
            if (y0 < minY || y1 > maxY)
                continue;
            vanilla[i] = (y1 > lo && y0 < hi) || y0 == minY || (y1 > -64 && y0 < 64 && y0 < hi) || (wet && y0 <= sea - 1 && sea - 1 < y1);
        }

        final Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        final Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        final Aquifer aquifer = noiseChunk.aquifer();
        final DensitySampler.Bound finalDensity = noiseChunk.cachingSamplers().get(gs.noiseRouter().finalDensity());
        final BlockState air = Blocks.AIR.defaultBlockState(), def = gs.defaultBlock();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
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
            final DensityVolume v = new DensityVolume(16, y1 - y0, 16, full.minBlockX(), y0, full.minBlockZ());
            try (ScopedDensityBuffer d = finalDensity.sampleVolume(v)) {
                for (int z = 0; z < 16; z++) {
                    final int bz = v.blockZ(z);
                    for (int x = 0; x < 16; x++) {
                        final int bx = v.blockX(x);
                        for (int y = v.sizeY() - 1; y >= 0; y--) {
                            final int by = v.blockY(y);
                            BlockState st = aquifer.computeSubstance(bx, by, bz, d.get(v.indexUnchecked(x, y, z)));
                            if (st == null)
                                st = def;
                            if (st != air) {
                                chunk.getSection(chunk.getSectionIndex(by)).setBlockState(x, by & 15, z, st, false);
                                oceanFloor.update(x, by, z, st);
                                worldSurface.update(x, by, z, st);
                                if (aquifer.shouldScheduleFluidUpdate() && !st.getFluidState().isEmpty())
                                    chunk.markPosForPostProcessing(pos.set(bx, by, bz));
                            }
                        }
                    }
                }
            }
            i = j;
        }

        final BlockState deep = Blocks.DEEPSLATE.defaultBlockState(), water = Blocks.WATER.defaultBlockState();
        final LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < n; i++) {
            if (vanilla[i])
                continue;
            final int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)), y1 = y0 + 16;
            if (y0 < minY || y1 > maxY)
                continue;
            final BlockState fill;
            if (y1 <= lo)
                fill = y0 >= 0 ? def : deep;
            else if (y0 >= hi && y1 <= sea)
                fill = water;
            else
                continue;
            sections[i] = new LevelChunkSection(new PalettedContainer<>(fill, TERRAVASTA_STATES), sections[i].getBiomes());
        }
    }
}
