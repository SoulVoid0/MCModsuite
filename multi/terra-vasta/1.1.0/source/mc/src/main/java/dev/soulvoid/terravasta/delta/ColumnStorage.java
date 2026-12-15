package dev.soulvoid.terravasta.delta;

import java.util.EnumSet;
import java.util.Optional;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import org.slf4j.Logger;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.worldgen.DeepFill;
import dev.soulvoid.terravasta.worldgen.DeepRock;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * How Terra Vasta chunks are saved (format 2).
 *
 * <p>Vanilla's chunk format stores each section's height in a byte, which holds 256 sections; a Terra Vasta chunk has
 * thousands, so vanilla's format scrambled every chunk saved with it (sections overwrote each other and the chunk came
 * back as air: holes down to the bottom of the world). This format keeps its own section list with full heights.
 *
 * <p>Sections nothing changed since world generation built them from the terrain model alone (worldgen.DeepFill: the
 * rock under the surface band with its caverns, caves and ores, and the air and water above) are not saved: a bitmap
 * marks them and loading builds them again. Everything else (the surface band, anything a carver, a tree, a structure,
 * a neighbouring chunk or a player touched) is saved block for block, so a chunk always loads exactly as it was saved,
 * with no regeneration and no dependency on its neighbours. The rebuilt sections are made on a worker thread before
 * the chunk reaches the server thread (mixin.ChunkMapMixin), so loading costs the server thread about what a vanilla
 * chunk does.
 *
 * <p>Light is not saved (vanilla's light lists use the same byte heights): chunks are lit again when they load.
 */
public final class ColumnStorage {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final String KEY = "terravasta:column";
    public static final int VERSION = 2;

    private static final Codec<PalettedContainer<BlockState>> BLOCKS = PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY,
        BlockState.CODEC, PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());

    private static Registry<Biome> biomeRegistry(final ServerLevel level) {
        return level.registryAccess().registryOrThrow(Registries.BIOME);
    }

    private static Codec<PalettedContainerRO<Holder<Biome>>> biomeCodec(final Registry<Biome> r) {
        return PalettedContainer.codecRO(r.asHolderIdMap(), r.holderByNameCodec(), PalettedContainer.Strategy.SECTION_BIOMES,
            r.getHolderOrThrow(Biomes.PLAINS));
    }

    /** True for levels whose chunks use this format. */
    public static boolean applies(final ServerLevel level) {
        return DeltaStorage.isTerraVasta(level);
    }

    // ------------------------------------------------------------------ save

    /**
     * Completes a tag ChunkSerializer.write made without sections (mixin.ChunkSerializerMixin stops its section loop):
     * adds this format's sections and drops the light flag.
     */
    public static void write(final ServerLevel level, final ChunkAccess chunk, final CompoundTag tag) {
        final LevelChunkSection[] secs = chunk.getSections();
        final int n = secs.length, min = chunk.getMinSection();
        final boolean skipPristine = Config.deltaStorage();
        final long[] gen = new long[(n + 63) >> 6];
        final ListTag blocks = new ListTag(), biomes = new ListTag();
        final Codec<PalettedContainerRO<Holder<Biome>>> bc = biomeCodec(biomeRegistry(level));
        Object lastBiomes = null;
        Tag lastBiomeTag = null;
        for (int i = 0; i < n; i++) {
            final LevelChunkSection s = secs[i];
            if (skipPristine && ((DeltaSection) s).terravasta$pristine())
                gen[i >> 6] |= 1L << (i & 63);
            else {
                final CompoundTag e = new CompoundTag();
                e.putInt("y", min + i);
                e.put("b", BLOCKS.encodeStart(NbtOps.INSTANCE, s.getStates()).resultOrPartial(LOGGER::error).orElseThrow());
                blocks.add(e);
            }
            // biomes as runs: most sections of a column share them (and often the very same container)
            final PalettedContainerRO<Holder<Biome>> b = s.getBiomes();
            if (b != lastBiomes) {
                final Tag bt = bc.encodeStart(NbtOps.INSTANCE, b).resultOrPartial(LOGGER::error).orElseThrow();
                if (!bt.equals(lastBiomeTag)) {
                    final CompoundTag e = new CompoundTag();
                    e.putInt("y", min + i);
                    e.put("b", bt);
                    biomes.add(e);
                    lastBiomeTag = bt;
                }
                lastBiomes = b;
            }
        }
        final CompoundTag c = new CompoundTag();
        c.putInt("v", VERSION);
        c.putInt("min", min);
        c.putLongArray("gen", gen);
        c.put("blocks", blocks);
        c.put("biomes", biomes);
        tag.put(KEY, c);
        tag.put("sections", new ListTag());
        tag.remove("isLightOn");
    }

    // ------------------------------------------------------------------ load

    /** A chunk tag whose sections were already decoded and rebuilt off the server thread. */
    public static final class Prepared extends CompoundTag {
        final Built built;

        Prepared(final CompoundTag from, final Built built) {
            for (final String k : from.getAllKeys())
                put(k, from.get(k));
            this.built = built;
        }
    }

    record Built(LevelChunkSection[] sections, boolean[] saved) {}

    /**
     * Runs on a worker thread between reading a chunk from disk and loading it: converts older tags and builds the
     * sections. Returns empty when the chunk must be generated again (a chunk older versions saved as nothing but air).
     */
    public static Optional<CompoundTag> prepare(final ServerLevel level, final ChunkPos pos, final Optional<CompoundTag> tag) {
        if (tag.isEmpty() || !applies(level))
            return tag;
        final CompoundTag t = tag.get();
        if (DeltaStorage.isDelta(t) || !t.contains("Status", Tag.TAG_STRING))
            return tag;
        try {
            if (!t.contains(KEY, Tag.TAG_COMPOUND) && !legacy(level, t)) {
                LOGGER.warn("[Terra Vasta] chunk {} was saved by an older version as nothing but air (section heights stored in a byte);"
                    + " generating it again", pos);
                return Optional.empty();
            }
            return Optional.of(new Prepared(t, build(level, pos, t)));
        } catch (final RuntimeException e) {
            LOGGER.error("[Terra Vasta] could not prepare chunk {}; it loads on the server thread instead", pos, e);
            return tag;
        }
    }

    /** At the start of ChunkSerializer.read: keeps vanilla away from section data and saved light. */
    public static void beforeRead(final ServerLevel level, final CompoundTag tag) {
        if (!applies(level) || DeltaStorage.isDelta(tag))
            return;
        if (!tag.contains(KEY, Tag.TAG_COMPOUND))
            legacy(level, tag); // read without prepare (another mod reading chunks): convert here
        tag.put("sections", new ListTag());
        tag.remove("isLightOn");
    }

    /** At the end of ChunkSerializer.read: puts the sections in. */
    public static void afterRead(final ServerLevel level, final PoiManager poi, final ChunkPos pos, final CompoundTag tag, final ChunkAccess chunk) {
        if (!applies(level) || !tag.contains(KEY, Tag.TAG_COMPOUND))
            return;
        final Built b = tag instanceof Prepared p ? p.built : build(level, pos, tag);
        final LevelChunkSection[] secs = chunk.getSections();
        final int min = chunk.getMinSection();
        for (int i = 0; i < secs.length && i < b.sections.length; i++) {
            secs[i] = b.sections[i];
            if (b.saved[i])
//#if MC >= 12000
                poi.checkConsistencyWithBlocks(SectionPos.of(pos, min + i), secs[i]);
//#else
//$$                poi.checkConsistencyWithBlocks(pos, secs[i]);
//#endif
        }
        // heightmaps the tag lacks were computed by vanilla from the still empty sections: compute them again
        final CompoundTag hm = tag.getCompound("Heightmaps");
        final EnumSet<Heightmap.Types> missing = EnumSet.noneOf(Heightmap.Types.class);
//#if MC >= 12100
        for (final Heightmap.Types type : chunk.getPersistedStatus().heightmapsAfter())
//#else
//$$        for (final Heightmap.Types type : chunk.getStatus().heightmapsAfter())
//#endif
            if (!hm.contains(type.getSerializationKey(), Tag.TAG_LONG_ARRAY))
                missing.add(type);
        if (!missing.isEmpty())
            Heightmap.primeHeightmaps(chunk, missing);
    }

    @SuppressWarnings("unchecked")
    static Built build(final ServerLevel level, final ChunkPos pos, final CompoundTag t) {
        final CompoundTag c = t.getCompound(KEY);
        final int n = level.getSectionsCount(), min = level.getMinSection();
        final Registry<Biome> reg = biomeRegistry(level);
        final Codec<PalettedContainerRO<Holder<Biome>>> bc = biomeCodec(reg);

        final PalettedContainerRO<Holder<Biome>>[] bio = new PalettedContainerRO[n];
        final ListTag runs = c.getList("biomes", Tag.TAG_COMPOUND);
        PalettedContainerRO<Holder<Biome>> cur = null;
        for (int i = 0, k = 0; i < n; i++) {
            while (k < runs.size() && runs.getCompound(k).getInt("y") <= min + i) {
                final CompoundTag e = runs.getCompound(k++);
                cur = bc.parse(NbtOps.INSTANCE, e.getCompound("b"))
                    .resultOrPartial(m -> LOGGER.error("[Terra Vasta] chunk {} section {}: biomes {}", pos, e.getInt("y"), m)).orElse(cur);
            }
            if (cur == null)
                cur = new PalettedContainer<>(reg.asHolderIdMap(), reg.getHolderOrThrow(Biomes.PLAINS), PalettedContainer.Strategy.SECTION_BIOMES);
            bio[i] = cur;
        }

        final LevelChunkSection[] out = new LevelChunkSection[n];
        final boolean[] saved = new boolean[n];
        final ListTag blocks = c.getList("blocks", Tag.TAG_COMPOUND);
        for (int k = 0; k < blocks.size(); k++) {
            final CompoundTag e = blocks.getCompound(k);
            final int i = e.getInt("y") - min;
            if (i < 0 || i >= n)
                continue;
            final PalettedContainer<BlockState> states = BLOCKS.parse(NbtOps.INSTANCE, e.getCompound("b"))
                .resultOrPartial(m -> LOGGER.error("[Terra Vasta] chunk {} section {}: blocks {}", pos, e.getInt("y"), m))
                .orElseGet(() -> new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.AIR.defaultBlockState(),
                    PalettedContainer.Strategy.SECTION_STATES));
            out[i] = DeepFill.section(states, bio[i], min + i);
            saved[i] = true;
        }

        // the sections that were not saved: built from the seed again, exactly as world generation built them
        final long[] gen = c.getLongArray("gen");
        final int genMin = c.getInt("min");
        final TerrainModel model = TerraWorlds.model(level);
        DeepFill.Plan plan = null;
        BlockState stone = Blocks.STONE.defaultBlockState();
        if (model != null && level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator g) {
            final NoiseGeneratorSettings gs = g.generatorSettings().value();
            final NoiseSettings ns = gs.noiseSettings().clampToHeightAccessor(level);
            plan = DeepFill.plan(model, pos, ns.minY(), ns.height(), ns.getCellHeight(), min, n);
            stone = gs.defaultBlock();
        }
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<float[][]> worms = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<DeepRock.Blob[]> blobs = DeepRock.blobCache();
        int lost = 0;
        for (int i = 0; i < n; i++) {
            if (out[i] != null)
                continue;
            final LevelChunkSection empty = DeepFill.section(Blocks.AIR.defaultBlockState(), bio[i], min + i);
            final int g = i + min - genMin;
            final boolean pristine = g >= 0 && (g >> 6) < gen.length && (gen[g >> 6] >>> (g & 63) & 1L) != 0;
            if (pristine && plan != null) {
                out[i] = DeepFill.deep(model, plan, i, pos, stone, empty, worms, blobs);
                ((DeltaSection) out[i]).terravasta$setPristine(true);
            } else {
                out[i] = empty;
                lost += pristine ? 1 : 0;
            }
        }
        if (lost > 0)
            LOGGER.warn("[Terra Vasta] chunk {}: {} sections could not be rebuilt (no Terra Vasta terrain here any more) and load as air", pos, lost);
        return new Built(out, saved);
    }

    // ------------------------------------------------------------------ older saves

    /**
     * Converts, in place, a tag saved in vanilla's format by an older version. Its section heights were stored in a byte
     * and wrapped around, but vanilla writes every section of the world height in order, so the n-th section with
     * blocks is section yPos + n. Returns false when the chunk holds nothing but air: an older version already loaded it
     * scrambled and saved it like that.
     */
    static boolean legacy(final ServerLevel level, final CompoundTag t) {
        final ListTag list = t.getList("sections", Tag.TAG_COMPOUND);
        final int min = t.contains("yPos", Tag.TAG_ANY_NUMERIC) ? t.getInt("yPos") : level.getMinSection();
        final ListTag blocks = new ListTag(), biomes = new ListTag();
        Tag lastBiomes = null;
        boolean solid = false;
        int k = 0;
        for (int j = 0; j < list.size(); j++) {
            final CompoundTag e = list.getCompound(j);
            if (!e.contains("block_states", Tag.TAG_COMPOUND))
                continue; // light only (the sections just outside the world height)
            final int y = min + k++;
            final CompoundTag bs = e.getCompound("block_states");
            final CompoundTag b = new CompoundTag();
            b.putInt("y", y);
            b.put("b", bs);
            blocks.add(b);
            solid |= !airOnly(bs);
            final Tag bio = e.get("biomes");
            if (bio != null && !bio.equals(lastBiomes)) {
                final CompoundTag r = new CompoundTag();
                r.putInt("y", y);
                r.put("b", bio);
                biomes.add(r);
                lastBiomes = bio;
            }
        }
        final CompoundTag c = new CompoundTag();
        c.putInt("v", VERSION);
        c.putInt("min", min);
        c.putLongArray("gen", new long[0]);
        c.put("blocks", blocks);
        c.put("biomes", biomes);
        t.put(KEY, c);
        t.put("sections", new ListTag());
        return solid;
    }

    private static boolean airOnly(final CompoundTag blockStates) {
        final ListTag palette = blockStates.getList("palette", Tag.TAG_COMPOUND);
        for (int i = 0; i < palette.size(); i++) {
            final String name = palette.getCompound(i).getString("Name");
            if (!name.equals("minecraft:air") && !name.equals("minecraft:cave_air") && !name.equals("minecraft:void_air"))
                return false;
        }
        return true;
    }

    private ColumnStorage() {}
}
