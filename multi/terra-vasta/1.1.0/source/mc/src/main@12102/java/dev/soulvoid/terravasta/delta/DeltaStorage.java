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
 * Delta chunk storage. A Terra Vasta chunk is saved as only the blocks that changed after it was generated (plus the
 * block entities, scheduled ticks, structures and other mods' data, which are small). On load the chunk is generated
 * again from the seed (terrain, trees and structures are a pure function of seed + position) and the saved changes
 * are put back on top.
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
        return ACTIVE.computeIfAbsent(level, l -> TerraWorlds.model(l) != null);
    }

    public static Map<Long, CompoundTag> pending(final ServerLevel level) {
        return PENDING.computeIfAbsent(level, l -> new ConcurrentHashMap<>());
    }

    public static boolean isDelta(final CompoundTag tag) {
        return tag.get(KEY) instanceof CompoundTag;
    }

    // ------------------------------------------------------------------ save

    /**
     * Turns a full chunk tag into a delta tag in place. Returns false (tag untouched) when the chunk is not tracked or
     * has too many changes to be worth it.
     */
    /**
     * Records the chunk's changed blocks (main thread, when the chunk is copied for saving). Null when the chunk is not
     * tracked or has too many changes to be worth a delta.
     */
    // nullable
    public static CompoundTag capture(final ServerLevel level, final LevelChunk chunk) {
        if (!((DeltaChunk) chunk).terravasta$tracked() || !savesDeltas(level))
            return null;
        final LevelChunkSection[] sections = chunk.getSections();
        final IntArrayList pos = new IntArrayList();
        final IntArrayList st = new IntArrayList();
        final Object2IntOpenHashMap<BlockState> ids = new Object2IntOpenHashMap<>();
        ids.defaultReturnValue(-1);
        final ListTag palette = new ListTag();
        final int max = Config.maxDeltaBlocks();
        for (int s = 0; s < sections.length; s++) {
            final long[] bits = ((DeltaSection) sections[s]).terravasta$changed();
            if (bits == null)
                continue;
            for (int w = 0; w < 64; w++) {
                long word = bits[w];
                while (word != 0) {
                    final int idx = (w << 6) | Long.numberOfTrailingZeros(word);
                    word &= word - 1;
                    final BlockState state = sections[s].getBlockState(idx & 15, idx >> 8, (idx >> 4) & 15);
                    int id = ids.getInt(state);
                    if (id < 0) {
                        id = palette.size();
                        ids.put(state, id);
                        palette.add(NbtUtils.writeBlockState(state));
                    }
                    pos.add((s << 12) | idx);
                    st.add(id);
                    if (pos.size() > max)
                        return null;
                }
            }
        }
        final CompoundTag d = new CompoundTag();
        d.putInt("v", FORMAT);
        d.putInt("minSection", chunk.getMinSectionY());
        d.putInt("bx", chunk.getPos().getMinBlockX());
        d.putInt("bz", chunk.getPos().getMinBlockZ());
        d.putIntArray("pos", pos.toIntArray());
        d.putIntArray("st", st.toIntArray());
        d.put("palette", palette);
        return d;
    }

    /** Turns a full chunk tag into a delta tag in place (IO thread, when the copied chunk is written). */
    public static void applyTo(final CompoundTag tag, final CompoundTag d) {
        // scheduled ticks far from any change were scheduled by world generation: regeneration schedules them again
//#if MC >= 12105
        final int[] pos = d.getIntArray("pos").orElse(new int[0]);
//#else
//$$        final int[] pos = d.getIntArray("pos");
//#endif
        final it.unimi.dsi.fastutil.longs.LongOpenHashSet changed = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(pos.length);
//#if MC >= 12105
        final int baseY = d.getIntOr("minSection", 0) << 4, bx = d.getIntOr("bx", 0), bz = d.getIntOr("bz", 0);
//#else
//$$        final int baseY = d.getInt("minSection") << 4, bx = d.getInt("bx"), bz = d.getInt("bz");
//#endif
        for (final int p : pos) {
            final int idx = p & 0xfff;
            changed.add(BlockPos.asLong(bx + (idx & 15), baseY + ((p >>> 12) << 4) + (idx >> 8), bz + ((idx >> 4) & 15)));
        }
//#if MC >= 12105
        filterTicks(tag.getListOrEmpty("block_ticks"), changed);
//#else
//$$        filterTicks(tag.getList("block_ticks", Tag.TAG_COMPOUND), changed);
//#endif
//#if MC >= 12105
        filterTicks(tag.getListOrEmpty("fluid_ticks"), changed);
//#else
//$$        filterTicks(tag.getList("fluid_ticks", Tag.TAG_COMPOUND), changed);
//#endif
        tag.remove("sections");
        tag.remove("Heightmaps");
        tag.remove("CarvingMasks");
        tag.remove("PostProcessing");
        tag.remove("isLightOn");
        tag.put(KEY, d);
    }

    private static void filterTicks(final ListTag ticks, final it.unimi.dsi.fastutil.longs.LongOpenHashSet changed) {
        for (int i = ticks.size() - 1; i >= 0; i--) {
//#if MC >= 12105
            final CompoundTag t = ticks.getCompoundOrEmpty(i);
//#else
//$$            final CompoundTag t = ticks.getCompound(i);
//#endif
//#if MC >= 12105
            final int x = t.getIntOr("x", 0), y = t.getIntOr("y", 0), z = t.getIntOr("z", 0);
//#else
//$$            final int x = t.getInt("x"), y = t.getInt("y"), z = t.getInt("z");
//#endif
            boolean near = false;
            for (int dy = -2; dy <= 2 && !near; dy++)
                for (int dx = -2; dx <= 2 && !near; dx++)
                    for (int dz = -2; dz <= 2 && !near; dz++)
                        near = changed.contains(BlockPos.asLong(x + dx, y + dy, z + dz));
            if (!near)
                ticks.remove(i);
        }
    }

    // ------------------------------------------------------------------ load

    /** Puts saved changes back into a freshly regenerated chunk (called at the end of its LevelChunk constructor). */
    public static void apply(final ServerLevel level, final LevelChunk chunk, final CompoundTag tag, final ChunkAccessor acc) {
//#if MC >= 12105
        final CompoundTag d = tag.getCompoundOrEmpty(KEY);
//#else
//$$        final CompoundTag d = tag.getCompound(KEY);
//#endif
        final ChunkPos cp = chunk.getPos();
        final LevelChunkSection[] sections = chunk.getSections();
//#if MC >= 12105
        final int savedMin = d.getIntOr("minSection", 0);
//#else
//$$        final int savedMin = d.getInt("minSection");
//#endif
        final int shift = savedMin - chunk.getMinSectionY();
//#if MC >= 12105
        final ListTag paletteTag = d.getListOrEmpty("palette");
//#else
//$$        final ListTag paletteTag = d.getList("palette", Tag.TAG_COMPOUND);
//#endif
        final var blocks = level.holderLookup(Registries.BLOCK);
        final BlockState[] palette = new BlockState[paletteTag.size()];
        for (int i = 0; i < palette.length; i++)
//#if MC >= 12105
            palette[i] = NbtUtils.readBlockState(blocks, paletteTag.getCompoundOrEmpty(i));
//#else
//$$            palette[i] = NbtUtils.readBlockState(blocks, paletteTag.getCompound(i));
//#endif
//#if MC >= 12105
        final int[] pos = d.getIntArray("pos").orElse(new int[0]);
//#else
//$$        final int[] pos = d.getIntArray("pos");
//#endif
//#if MC >= 12105
        final int[] st = d.getIntArray("st").orElse(new int[0]);
//#else
//$$        final int[] st = d.getIntArray("st");
//#endif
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
//#if MC >= 12105
        final ListTag bes = tag.getListOrEmpty("block_entities");
//#else
//$$        final ListTag bes = tag.getList("block_entities", Tag.TAG_COMPOUND);
//#endif
        for (int i = 0; i < bes.size(); i++) {
//#if MC >= 12105
            final CompoundTag be = bes.getCompoundOrEmpty(i);
//#else
//$$            final CompoundTag be = bes.getCompound(i);
//#endif
//#if MC >= 12105
            if (be.getBooleanOr("keepPacked", false)) {
//#else
//$$            if (be.getBoolean("keepPacked")) {
//#endif
                // pending data of a block that is no longer there (generation changed under it): drop it quietly
//#if MC >= 12105
                if (chunk.getBlockState(BlockEntity.getPosFromTag(cp, be)).hasBlockEntity())
//#else
//$$                if (chunk.getBlockState(BlockEntity.getPosFromTag(be)).hasBlockEntity())
//#endif
                    chunk.setBlockEntityNbt(be);
            } else {
//#if MC >= 12105
                final BlockPos bp = BlockEntity.getPosFromTag(cp, be);
//#else
//$$                final BlockPos bp = BlockEntity.getPosFromTag(be);
//#endif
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
//#if MC >= 12105
        final java.util.List<net.minecraft.world.ticks.SavedTick<Block>> blockTicks = new java.util.ArrayList<>(acc.blockTicks().pack(now));
        BLOCK_TICKS.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag.getListOrEmpty("block_ticks")).result().ifPresent(blockTicks::addAll);
        final java.util.List<net.minecraft.world.ticks.SavedTick<net.minecraft.world.level.material.Fluid>> fluidTicks =
            new java.util.ArrayList<>(acc.fluidTicks().pack(now));
        FLUID_TICKS.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag.getListOrEmpty("fluid_ticks")).result().ifPresent(fluidTicks::addAll);
        acc.setTicks(new net.minecraft.world.ticks.LevelChunkTicks<>(blockTicks), new net.minecraft.world.ticks.LevelChunkTicks<>(fluidTicks));
//#else
//$$        final net.minecraft.nbt.ListTag blockTicks = acc.blockTicks().save(now, b -> BuiltInRegistries.BLOCK.getKey(b).toString());
//$$        blockTicks.addAll(tag.getList("block_ticks", Tag.TAG_COMPOUND));
//$$        final net.minecraft.nbt.ListTag fluidTicks = acc.fluidTicks().save(now, f -> BuiltInRegistries.FLUID.getKey(f).toString());
//$$        fluidTicks.addAll(tag.getList("fluid_ticks", Tag.TAG_COMPOUND));
//$$        acc.setTicks(
//$$            net.minecraft.world.ticks.LevelChunkTicks.load(blockTicks,
//$$                id -> BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.tryParse(id)), cp),
//$$            net.minecraft.world.ticks.LevelChunkTicks.load(fluidTicks,
//$$                id -> BuiltInRegistries.FLUID.getOptional(net.minecraft.resources.ResourceLocation.tryParse(id)), cp));
//#endif

        if (pos.length > 0) {
            net.minecraft.world.level.levelgen.Heightmap.primeHeightmaps(chunk,
                dev.soulvoid.terravasta.Mc.FULL.heightmapsAfter());
            chunk.initializeLightSources();
            final var light = level.getChunkSource().getLightEngine();
            final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            final int minY = chunk.getMinY();
            for (int i = 0; i < pos.length; i++) {
                final int s = (pos[i] >>> 12) + shift;
                final int idx = pos[i] & 0xfff;
                if (s < 0 || s >= sections.length)
                    continue;
                m.set(cp.getMinBlockX() + (idx & 15), minY + s * 16 + (idx >> 8), cp.getMinBlockZ() + ((idx >> 4) & 15));
                light.checkBlock(m);
            }
        }

//#if MC >= 12105
        chunk.setInhabitedTime(tag.getLongOr("InhabitedTime", 0L));
//#else
//$$        chunk.setInhabitedTime(tag.getLong("InhabitedTime"));
//#endif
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

//#if MC >= 12105
    private static final com.mojang.serialization.Codec<java.util.List<net.minecraft.world.ticks.SavedTick<Block>>> BLOCK_TICKS =
        net.minecraft.world.ticks.SavedTick.codec(BuiltInRegistries.BLOCK.byNameCodec()).listOf();
    private static final com.mojang.serialization.Codec<java.util.List<net.minecraft.world.ticks.SavedTick<net.minecraft.world.level.material.Fluid>>> FLUID_TICKS =
        net.minecraft.world.ticks.SavedTick.codec(BuiltInRegistries.FLUID.byNameCodec()).listOf();
//#endif

    private DeltaStorage() {}
}
