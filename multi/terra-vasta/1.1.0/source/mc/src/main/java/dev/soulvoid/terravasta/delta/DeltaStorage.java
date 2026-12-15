package dev.soulvoid.terravasta.delta;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;


import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Delta chunk storage of versions before 1.5.8, kept to load their saves. Such a chunk was saved as only the blocks
 * that changed after it was generated; on load it is generated again from the seed and the saved changes are put back
 * on top, then it is saved again in the current format (ColumnStorage), which never regenerates chunks.
 */
public final class DeltaStorage {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final String KEY = "terravasta:delta";
    public static final int FORMAT = 1;

    /** Chunk tags waiting to be put back on top of their regenerated chunk, per level. */
    private static final Map<ServerLevel, Map<Long, CompoundTag>> PENDING = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<ServerLevel, Boolean> ACTIVE = Collections.synchronizedMap(new WeakHashMap<>());

    /** True when chunks of this level are saved as deltas (Terra Vasta terrain and deltaStorage on). */
    public static boolean savesDeltas(final ServerLevel level) {
        return Config.deltaStorage() && isTerraVasta(level);
    }

    private record Active(ServerLevel level, boolean active) {}
    private static volatile Active last;

    private record World(ServerLevel level, boolean active) {}

    private static volatile World lastWorld;

    /**
     * Any dimension of a world whose overworld is Terra Vasta terrain (the nether and the end too: their chunks are
     * generated behind the queue of tall overworld chunks, so they wait just as long).
     */
    public static boolean inTerraVastaWorld(final ServerLevel level) {
        final World w = lastWorld;
        if (w != null && w.level == level)
            return w.active;
        final var server = level.getServer();
        final ServerLevel ow = server != null ? server.overworld() : null;
        final boolean a = isTerraVasta(level) || ow != null && ow != level && isTerraVasta(ow);
        lastWorld = new World(level, a);
        return a;
    }

    public static boolean isTerraVasta(final ServerLevel level) {
        // called for every block world generation writes: avoid the synchronized map's lock on the hot path
        final Active l = last;
        if (l != null && l.level == level)
            return l.active;
        final boolean a = ACTIVE.computeIfAbsent(level, x -> TerraWorlds.model(x) != null);
        last = new Active(level, a);
        return a;
    }

    public static Map<Long, CompoundTag> pending(final ServerLevel level) {
        return PENDING.computeIfAbsent(level, l -> new ConcurrentHashMap<>());
    }

    public static boolean isDelta(final CompoundTag tag) {
        return tag.contains(KEY, Tag.TAG_COMPOUND);
    }

    // ------------------------------------------------------------------ load

    /** Puts saved changes back into a freshly regenerated chunk (called at the end of its LevelChunk constructor). */
    public static void apply(final ServerLevel level, final LevelChunk chunk, final CompoundTag tag, final ChunkAccessor acc) {
        final CompoundTag d = tag.getCompound(KEY);
        final ChunkPos cp = chunk.getPos();
        final LevelChunkSection[] sections = chunk.getSections();
        final int savedMin = d.getInt("minSection");
        final int shift = savedMin - chunk.getMinSection();
        final ListTag paletteTag = d.getList("palette", Tag.TAG_COMPOUND);
        final var blocks = level.holderLookup(Registries.BLOCK);
        final BlockState[] palette = new BlockState[paletteTag.size()];
        for (int i = 0; i < palette.length; i++)
            palette[i] = NbtUtils.readBlockState(blocks, paletteTag.getCompound(i));
        final int[] pos = d.getIntArray("pos");
        final int[] st = d.getIntArray("st");
        // rock decorated on first touch (worldgen.DeepRock) is not saved block by block: decorate those sections again
        // before the changes go back on top (each one saved at least one marker block)
        final dev.soulvoid.terravasta.core.terrain.TerrainModel model = TerraWorlds.model(level);
        if (model != null)
            for (final int p : pos) {
                final int s = (p >>> 12) + shift;
                if (s >= 0 && s < sections.length && dev.soulvoid.terravasta.worldgen.DeepRock.undecorated(sections[s]))
                    dev.soulvoid.terravasta.worldgen.DeepRock.materialize(model, chunk, s);
            }
        int skipped = 0;
        for (int i = 0; i < pos.length; i++) {
            final int s = (pos[i] >>> 12) + shift;
            final int idx = pos[i] & 0xfff;
            if (s < 0 || s >= sections.length || st[i] >= palette.length) {
                skipped++;
                continue;
            }
            sections[s].setBlockState(idx & 15, idx >> 8, (idx >> 4) & 15, palette[st[i]], false);
            ((DeltaSection) sections[s]).terravasta$mark(idx);
        }
        if (skipped > 0)
            LOGGER.warn("[Terra Vasta] {} saved block changes of chunk {} are outside the world height and were dropped", skipped, cp);

        // block entities: the saved set is complete, replace the regenerated ones
        acc.blockEntities().clear();
        acc.pendingBlockEntities().clear();
        final ListTag bes = tag.getList("block_entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < bes.size(); i++) {
            final CompoundTag be = bes.getCompound(i);
            if (be.getBoolean("keepPacked")) {
                // pending data of a block that is no longer there (generation changed under it): drop it quietly
                if (chunk.getBlockState(BlockEntity.getPosFromTag(be)).hasBlockEntity())
                    chunk.setBlockEntityNbt(be);
            } else {
                final BlockPos bp = BlockEntity.getPosFromTag(be);
                final net.minecraft.world.level.block.state.BlockState bs = chunk.getBlockState(bp);
                if (!bs.hasBlockEntity())
                    continue; // the block is gone (generation changed under it): drop its data quietly
                final BlockEntity e = dev.soulvoid.terravasta.Mc.loadBlockEntity(bp, bs, be, level.registryAccess());
                if (e != null)
                    chunk.setBlockEntity(e);
            }
        }

        // scheduled ticks
        // the regenerated chunk's own generation ticks plus the saved ones (same position and type merge)
        final long now = level.getGameTime();
        final ListTag blockTicks = acc.blockTicks().save(now, b -> BuiltInRegistries.BLOCK.getKey(b).toString());
        blockTicks.addAll(tag.getList("block_ticks", Tag.TAG_COMPOUND));
        final ListTag fluidTicks = acc.fluidTicks().save(now, f -> BuiltInRegistries.FLUID.getKey(f).toString());
        fluidTicks.addAll(tag.getList("fluid_ticks", Tag.TAG_COMPOUND));
        acc.setTicks(
            net.minecraft.world.ticks.LevelChunkTicks.load(blockTicks,
                id -> BuiltInRegistries.BLOCK.getOptional(ResourceLocation.tryParse(id)), cp),
            net.minecraft.world.ticks.LevelChunkTicks.load(fluidTicks,
                id -> BuiltInRegistries.FLUID.getOptional(ResourceLocation.tryParse(id)), cp));

        if (pos.length > 0) {
            net.minecraft.world.level.levelgen.Heightmap.primeHeightmaps(chunk,
                dev.soulvoid.terravasta.Mc.FULL.heightmapsAfter());
//#if MC >= 12000
            chunk.initializeLightSources();
//#endif
            final var light = level.getChunkSource().getLightEngine();
            final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            final int minY = chunk.getMinBuildHeight();
            for (int i = 0; i < pos.length; i++) {
                final int s = (pos[i] >>> 12) + shift;
                final int idx = pos[i] & 0xfff;
                if (s < 0 || s >= sections.length)
                    continue;
                m.set(cp.getMinBlockX() + (idx & 15), minY + s * 16 + (idx >> 8), cp.getMinBlockZ() + ((idx >> 4) & 15));
                light.checkBlock(m);
            }
        }

        chunk.setInhabitedTime(tag.getLong("InhabitedTime"));
        dev.soulvoid.terravasta.TerraVasta.platform().deltaChunkLoaded(level, chunk, tag);
    }

    /** What {@link #apply} needs from the chunk's internals (implemented by the LevelChunk mixin). */
    public interface ChunkAccessor {
        Map<BlockPos, BlockEntity> blockEntities();

        Map<BlockPos, CompoundTag> pendingBlockEntities();

        void setTicks(net.minecraft.world.ticks.LevelChunkTicks<Block> blocks,
                      net.minecraft.world.ticks.LevelChunkTicks<net.minecraft.world.level.material.Fluid> fluids);

        net.minecraft.world.ticks.LevelChunkTicks<Block> blockTicks();

        net.minecraft.world.ticks.LevelChunkTicks<net.minecraft.world.level.material.Fluid> fluidTicks();
    }

    // nullable
    public static CompoundTag takePending(final ServerLevel level, final ChunkPos pos) {
        final Map<Long, CompoundTag> m = PENDING.get(level);
        return m == null ? null : m.remove(dev.soulvoid.terravasta.Mc.packChunk(pos));
    }

    public static Optional<CompoundTag> intercept(final ServerLevel level, final ChunkPos pos, final Optional<CompoundTag> tag) {
        if (tag.isPresent() && isDelta(tag.get())) {
            pending(level).put(dev.soulvoid.terravasta.Mc.packChunk(pos), tag.get());
            return Optional.empty();
        }
        return tag;
    }

    private DeltaStorage() {}
}
