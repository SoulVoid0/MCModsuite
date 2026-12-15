package dev.soulvoid.terravasta.worldgen;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;

import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * The part of a Terra Vasta chunk that comes from the terrain model alone: every section outside the bands vanilla's
 * noise fill handles (rock below the surface band with its caverns, worm caves and ores, open water and air above it).
 * Each such section is a pure function of the seed and its position, independent of its neighbours, so world
 * generation (mixin.NoiseBasedChunkGeneratorMixin) and chunk loading (delta.ColumnStorage) build it with the same code:
 * a section nothing touched after generation does not need to be saved.
 */
public final class DeepFill {
//#if MC >= 12109
    private static final net.minecraft.world.level.chunk.Strategy<BlockState> STATES =
        net.minecraft.world.level.chunk.Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);
//#endif

    /** Which sections of one chunk column go through vanilla's fill, and the column numbers the others are built from. */
    public static final class Plan {
        public final int minY, maxY, cellH, minSection, lo, hi, sea;
        public final boolean worming;
        /** Per section index: filled by vanilla's noise (surface band, sea surface, ore veins, bedrock floor). */
        public final boolean[] vanilla;
        /** Per section index: a massive cavern layer can reach into it. */
        public final boolean[] cavern;

        private Plan(final int minY, final int maxY, final int cellH, final int minSection, final int lo, final int hi, final int sea,
                     final boolean worming, final boolean[] vanilla, final boolean[] cavern) {
            this.minY = minY;
            this.maxY = maxY;
            this.cellH = cellH;
            this.minSection = minSection;
            this.lo = lo;
            this.hi = hi;
            this.sea = sea;
            this.worming = worming;
            this.vanilla = vanilla;
            this.cavern = cavern;
        }
    }

    /**
     * @param minY   lowest block of the noise range
     * @param height height of the noise range
     * @param cellH  vanilla's noise cell height
     * @param minSection section Y of section index 0
     * @param n      number of sections in the chunk
     */
    public static Plan plan(final TerrainModel model, final ChunkPos cp, final int minY, final int height, final int cellH,
                            final int minSection, final int n) {
        final int maxY = minY + height;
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
                if (c.lakeLevel == c.lakeLevel) // a lake: its water is placed by the fill (TvAquifer)
                    hi = Math.max(hi, (int) Math.ceil(c.lakeLevel + 2f));
                wet |= h < sea;
            }
        lo = Math.max(minY, Math.floorDiv(lo - cellH, 16) * 16);
        hi = Math.min(maxY, Math.floorDiv(hi + cellH + 15, 16) * 16);

        // massive cavern layers deep under the surface band: sections any of them can reach
        final boolean[] cavern = new boolean[n];
        final float[] layers = new float[128];
        for (int dz = 0; dz <= 16; dz += 4)
            for (int dx = 0; dx <= 16; dx += 4) {
                final int c = model.cavernLayers(cp.getMinBlockX() + dx, cp.getMinBlockZ() + dz, layers);
                for (int k = 0; k < c; k++) {
                    final float reach = TerrainModel.cavernReach(layers[2 * k + 1]) + cellH;
                    final int s0 = Math.max(0, (Math.max(minY, (int) Math.floor(layers[2 * k] - reach)) >> 4) - minSection);
                    final int s1 = Math.min(n - 1, (Math.min(maxY - 1, (int) Math.ceil(layers[2 * k] + reach)) >> 4) - minSection);
                    for (int i = s0; i <= s1; i++)
                        cavern[i] = true;
                }
            }
        final boolean[] vanilla = new boolean[n];
        for (int i = 0; i < n; i++) {
            final int y0 = SectionPos.sectionToBlockCoord(minSection + i), y1 = y0 + 16;
            if (y0 < minY || y1 > maxY)
                continue;
            // deep cavern sections are carved directly from the terrain model (much cheaper than vanilla's fill)
            cavern[i] &= y1 <= lo;
            vanilla[i] = (y1 > lo && y0 < hi) // surface band
                || y0 == minY // bedrock floor
                || (y1 > -64 && y0 < 64 && y0 < hi) // ore veins and the deepslate transition
                || (wet && y0 <= sea - 1 && sea - 1 < y1); // sea surface
        }
        return new Plan(minY, maxY, cellH, minSection, lo, hi, sea, caves && TerrainModel.massiveCaves, vanilla, cavern);
    }

    /**
     * The finished content of section index i when it is not a vanilla section: whole-section rock, water or air, then
     * the cavern carving, worm caves, ores and rock patches.
     *
     * @param empty the section as it is before the fill (air, with its biomes)
     * @param worms worm cave cache shared by the sections of one chunk
     * @param blobs ore and patch cache shared by the sections of one chunk
     */
    public static LevelChunkSection deep(final TerrainModel model, final Plan p, final int i, final ChunkPos cp, final BlockState stone,
                                         final LevelChunkSection empty,
                                         final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<float[][]> worms,
                                         final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<DeepRock.Blob[]> blobs) {
        final int sy = p.minSection + i, y0 = SectionPos.sectionToBlockCoord(sy), y1 = y0 + 16;
        if (y0 < p.minY || y1 > p.maxY)
            return empty;
        // whole sections: rock below the band, water / air above it
        final BlockState fill;
        if (y1 <= p.lo)
            fill = y0 >= 0 ? stone : Blocks.DEEPSLATE.defaultBlockState();
        else if (y0 >= p.hi && y1 <= p.sea)
            fill = Blocks.WATER.defaultBlockState();
        else
            fill = null; // air
        LevelChunkSection sec = fill == null ? empty : section(fill, empty, sy);
        if (p.cavern[i])
            carve(model, sec, cp, y0);
        if (!sec.hasOnlyAir())
            sec = DeepRock.generate(model, sec, dev.soulvoid.terravasta.Mc.chunkX(cp), sy, dev.soulvoid.terravasta.Mc.chunkZ(cp), p.worming && y1 <= p.lo && y0 > p.minY ? worms : null, blobs);
        return sec;
    }

    /** A section of one block, keeping the biomes of {@code like}. */
    public static LevelChunkSection section(final BlockState fill, final LevelChunkSection like, final int sectionY) {
        return section(fill, like.getBiomes(), sectionY);
    }

    /** A section of one block. */
    public static LevelChunkSection section(final BlockState fill,
                                            final net.minecraft.world.level.chunk.PalettedContainerRO<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> biomes,
                                            final int sectionY) {
//#if MC >= 12109
        return section(new PalettedContainer<>(fill, STATES), biomes, sectionY);
//#else
//$$        return section(new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, fill, PalettedContainer.Strategy.SECTION_STATES), biomes, sectionY);
//#endif
    }

    public static LevelChunkSection section(final PalettedContainer<BlockState> states,
                                            final net.minecraft.world.level.chunk.PalettedContainerRO<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> biomes,
                                            final int sectionY) {
//#if MC >= 12000
        return new LevelChunkSection(states, biomes);
//#else
//$$        return new LevelChunkSection(sectionY, states, biomes);
//#endif
    }

    /**
     * Massive caverns in the rock below the surface band: terrain model density on vanilla's cell grid (4 x 8 x 4
     * blocks), interpolated like vanilla does, air where it is negative.
     */
    private static void carve(final TerrainModel model, final LevelChunkSection sec, final ChunkPos cp, final int y0) {
        final int bx = cp.getMinBlockX(), bz = cp.getMinBlockZ();
        final double[] d = new double[5 * 3 * 5];
        boolean any = false;
        for (int cx = 0; cx < 5; cx++)
            for (int cz = 0; cz < 5; cz++)
                for (int cy = 0; cy < 3; cy++) {
                    final double v = model.density(bx + cx * 4, y0 + cy * 8, bz + cz * 4);
                    d[(cx * 5 + cz) * 3 + cy] = v;
                    any |= v < 0;
                }
        if (!any)
            return;
        final BlockState air = Blocks.AIR.defaultBlockState();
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

    private static double lerp(final double t, final double a, final double b) {
        return a + t * (b - a);
    }

    private DeepFill() {}
}
