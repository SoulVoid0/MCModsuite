package dev.soulvoid.terravasta.delta;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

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

    public static boolean isTerraVasta(final ServerLevel level) {
        return ACTIVE.computeIfAbsent(level, l -> TerraWorlds.model(l) != null);
    }

    public static Map<Long, CompoundTag> pending(final ServerLevel level) {
        return PENDING.computeIfAbsent(level, l -> new ConcurrentHashMap<>());
    }

    public static boolean isDelta(final CompoundTag tag) {
        return tag.contains(KEY, Tag.TAG_COMPOUND);
    }

    // ------------------------------------------------------------------ save

    /**
     * Turns a full chunk tag into a delta tag in place. Returns false (tag untouched) when the chunk is not tracked or
     * has too many changes to be worth it.
     */
    public static boolean toDelta(final ServerLevel level, final LevelChunk chunk, final CompoundTag tag) {
        if (!((DeltaChunk) chunk).terravasta$tracked() || !savesDeltas(level))
            return false;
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
                        return false;
                }
            }
        }
        final CompoundTag d = new CompoundTag();
        d.putInt("v", FORMAT);
        d.putInt("minSection", chunk.getMinSection());
        d.putIntArray("pos", pos.toIntArray());
        d.putIntArray("st", st.toIntArray());
        d.put("palette", palette);
        tag.remove("sections");
        tag.remove("Heightmaps");
        tag.remove("CarvingMasks");
        tag.remove("PostProcessing");
        tag.remove("isLightOn");
        tag.put(KEY, d);
        return true;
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
                chunk.setBlockEntityNbt(be);
            } else {
                final BlockPos bp = BlockEntity.getPosFromTag(be);
                final BlockEntity e = BlockEntity.loadStatic(bp, chunk.getBlockState(bp), be, level.registryAccess());
                if (e != null)
                    chunk.setBlockEntity(e);
            }
        }

        // scheduled ticks
        acc.setTicks(
            net.minecraft.world.ticks.LevelChunkTicks.load(tag.getList("block_ticks", Tag.TAG_COMPOUND),
                id -> BuiltInRegistries.BLOCK.getOptional(ResourceLocation.tryParse(id)), cp),
            net.minecraft.world.ticks.LevelChunkTicks.load(tag.getList("fluid_ticks", Tag.TAG_COMPOUND),
                id -> BuiltInRegistries.FLUID.getOptional(ResourceLocation.tryParse(id)), cp));

        if (pos.length > 0) {
            net.minecraft.world.level.levelgen.Heightmap.primeHeightmaps(chunk,
                net.minecraft.world.level.chunk.status.ChunkStatus.FULL.heightmapsAfter());
            chunk.initializeLightSources();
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

        if (tag.contains(net.neoforged.neoforge.attachment.AttachmentHolder.ATTACHMENTS_NBT_KEY, Tag.TAG_COMPOUND))
            chunk.readAttachmentsFromNBT(level.registryAccess(), tag.getCompound(net.neoforged.neoforge.attachment.AttachmentHolder.ATTACHMENTS_NBT_KEY));
        chunk.setInhabitedTime(tag.getLong("InhabitedTime"));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
            new net.neoforged.neoforge.event.level.ChunkDataEvent.Load(chunk, tag, net.minecraft.world.level.chunk.status.ChunkType.LEVELCHUNK));
    }

    /** What {@link #apply} needs from the chunk's internals (implemented by the LevelChunk mixin). */
    public interface ChunkAccessor {
        Map<BlockPos, BlockEntity> blockEntities();

        Map<BlockPos, CompoundTag> pendingBlockEntities();

        void setTicks(net.minecraft.world.ticks.LevelChunkTicks<Block> blocks,
                      net.minecraft.world.ticks.LevelChunkTicks<net.minecraft.world.level.material.Fluid> fluids);
    }

    @Nullable
    public static CompoundTag takePending(final ServerLevel level, final ChunkPos pos) {
        final Map<Long, CompoundTag> m = PENDING.get(level);
        return m == null ? null : m.remove(pos.toLong());
    }

    public static Optional<CompoundTag> intercept(final ServerLevel level, final ChunkPos pos, final Optional<CompoundTag> tag) {
        if (tag.isPresent() && isDelta(tag.get())) {
            pending(level).put(pos.toLong(), tag.get());
            return Optional.empty();
        }
        return tag;
    }

    private DeltaStorage() {}
}
