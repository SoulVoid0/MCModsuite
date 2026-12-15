package dev.soulvoid.terravasta.builds;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.net.FarBuildsPayload;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * What players have built, so the far terrain can show it. Every block a player places (and is still there) is
 * recorded per chunk; when the world is saved the record is checked against the loaded chunks, written next to the
 * save, and sent to the players in that dimension. On login a player gets the saved record. Server thread only.
 */
public final class Builds {

    /** Recorded blocks per level at most (about 12 bytes each in memory). */
    public static final int MAX_BLOCKS = 2_000_000;

    private static final Map<ServerLevel, Builds> LEVELS = new WeakHashMap<>();

    private final ServerLevel level;
    private final Path file;
    private final int minY;
    /** chunk -> (local x | local z << 4 | (y - minY) << 8) -> block state id */
    private final Long2ObjectOpenHashMap<Int2IntOpenHashMap> chunks = new Long2ObjectOpenHashMap<>();
    private int count;
    private boolean dirty;

    private Builds(final ServerLevel level) {
        this.level = level;
        this.minY = level.getMinBuildHeight();
        final var dim = level.dimension().location();
        this.file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("terravasta").resolve("builds")
            .resolve(dim.getNamespace() + "_" + dim.getPath().replace('/', '_') + ".dat");
        load();
    }

    /** The record of a Terra Vasta level, or null (other worlds, or recording turned off). */
    // nullable
    public static Builds of(final ServerLevel level) {
        if (!Config.recordBuilds() || TerraWorlds.model(level) == null)
            return null;
        synchronized (LEVELS) {
            return LEVELS.computeIfAbsent(level, Builds::new);
        }
    }

    private static long key(final int cx, final int cz) {
        return ((long) cx << 32) | (cz & 0xffffffffL);
    }

    /** Whether a block counts as built: something solid enough to see from afar (no flowers, torches, rails). */
    public static boolean shown(final BlockState s) {
//#if MC >= 260300
//$$        if (s.isAir() || !s.getFluidState().isEmpty() && !s.isSolid())
//#elseif MC >= 12000
//$$        if (s.isAir() || !s.getFluidState().isEmpty() && !s.blocksMotion())
//#else
//$$        if (s.isAir() || !s.getFluidState().isEmpty() && !s.getMaterial().blocksMotion())
//#endif
            return false;
        try {
            return !s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
        } catch (final RuntimeException e) {
            return s.canOcclude();
        }
    }

    /** A player placed a block. */
    public void placed(final BlockPos pos, final BlockState state) {
        if (!shown(state))
            return;
        final int local = (pos.getX() & 15) | (pos.getZ() & 15) << 4 | (pos.getY() - minY) << 8;
        final Int2IntOpenHashMap c = chunks.computeIfAbsent(key(pos.getX() >> 4, pos.getZ() >> 4), k -> new Int2IntOpenHashMap());
        if (!c.containsKey(local)) {
            if (count >= MAX_BLOCKS)
                return;
            count++;
        }
        c.put(local, Block.getId(state));
        dirty = true;
    }

    /** A player broke a block. */
    public void removed(final BlockPos pos) {
        final long k = key(pos.getX() >> 4, pos.getZ() >> 4);
        final Int2IntOpenHashMap c = chunks.get(k);
        if (c == null)
            return;
        final int local = (pos.getX() & 15) | (pos.getZ() & 15) << 4 | (pos.getY() - minY) << 8;
        if (c.containsKey(local)) {
            c.remove(local);
            count--;
            if (c.isEmpty())
                chunks.remove(k);
            dirty = true;
        }
    }

    public int count() {
        return count;
    }

    /** The world is being saved: check what is loaded, write the record, send it to the players here. */
    public void saved() {
        // blocks that changed by other means (explosions, pistons, fire...) since they were placed
        final List<Long> empty = new ArrayList<>();
        for (final Long2ObjectMap.Entry<Int2IntOpenHashMap> e : chunks.long2ObjectEntrySet()) {
            final long k = e.getLongKey();
            final LevelChunk chunk = level.getChunkSource().getChunkNow((int) (k >> 32), (int) k);
            if (chunk == null)
                continue;
            final int bx = (int) (k >> 32) << 4, bz = (int) k << 4;
            final var it = e.getValue().int2IntEntrySet().iterator();
            while (it.hasNext()) {
                final Int2IntMap.Entry b = it.next();
                final int l = b.getIntKey();
                final BlockState now = chunk.getBlockState(new BlockPos(bx + (l & 15), (l >>> 8) + minY, bz + (l >> 4 & 15)));
                if (!shown(now)) {
                    it.remove();
                    count--;
                    dirty = true;
                } else {
                    final int id = Block.getId(now);
                    if (id != b.getIntValue()) {
                        b.setValue(id);
                        dirty = true;
                    }
                }
            }
            if (e.getValue().isEmpty())
                empty.add(k);
        }
        for (final Long k : empty)
            chunks.remove((long) k);
        if (!dirty)
            return;
        dirty = false;
        write();
        for (final ServerPlayer p : level.players())
            sendTo(p);
    }

    /** Sends the whole saved record of this level to a player (in parts of at most about 256 KB). */
    public void sendTo(final ServerPlayer player) {
        final var dim = level.dimension().location();
        FarBuildsPayload.Writer w = new FarBuildsPayload.Writer(dim, true);
        for (final Long2ObjectMap.Entry<Int2IntOpenHashMap> e : chunks.long2ObjectEntrySet()) {
            final long k = e.getLongKey();
            w.chunk((int) (k >> 32), (int) k, minY, e.getValue());
            if (w.size() > 256 * 1024) {
                TerraVasta.platform().sendFarBuilds(player, w.finish(false));
                w = new FarBuildsPayload.Writer(dim, false);
            }
        }
        TerraVasta.platform().sendFarBuilds(player, w.finish(true));
    }

    // ---- the file: a palette of block states (by name, so it survives mods being added) and per chunk the blocks

    private void write() {
        final CompoundTag root = new CompoundTag();
        root.putInt("version", 1);
        final ListTag palette = new ListTag();
        final Object2IntOpenHashMap<BlockState> index = new Object2IntOpenHashMap<>();
        final List<int[]> parts = new ArrayList<>();
        int total = 0;
        for (final Long2ObjectMap.Entry<Int2IntOpenHashMap> e : chunks.long2ObjectEntrySet()) {
            final int[] a = new int[3 + e.getValue().size() * 2];
            a[0] = (int) (e.getLongKey() >> 32);
            a[1] = (int) e.getLongKey();
            a[2] = e.getValue().size();
            int i = 3;
            for (final Int2IntMap.Entry b : e.getValue().int2IntEntrySet()) {
                final BlockState s = Block.stateById(b.getIntValue());
                int p = index.getOrDefault(s, -1);
                if (p < 0) {
                    p = palette.size();
                    index.put(s, p);
                    palette.add(NbtUtils.writeBlockState(s));
                }
                a[i++] = b.getIntKey();
                a[i++] = p;
            }
            parts.add(a);
            total += a.length;
        }
        final int[] all = new int[total];
        int o = 0;
        for (final int[] a : parts) {
            System.arraycopy(a, 0, all, o, a.length);
            o += a.length;
        }
        root.put("palette", palette);
        root.put("chunks", new IntArrayTag(all));
        try {
            Files.createDirectories(file.getParent());
            final Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
//#if MC >= 12003
            NbtIo.writeCompressed(root, tmp);
//#else
//$$            NbtIo.writeCompressed(root, tmp.toFile());
//#endif
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (final IOException | RuntimeException ex) {
            TerraVasta.LOGGER.warn("[Terra Vasta] could not save the far builds of {}: {}", level.dimension().location(), ex.toString());
        }
    }

    private void load() {
        if (!Files.isRegularFile(file))
            return;
        try {
//#if MC >= 12003
            final CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
//#else
//$$            final CompoundTag root = NbtIo.readCompressed(file.toFile());
//#endif
            final Tag pt = root.get("palette"), ct = root.get("chunks");
            if (!(pt instanceof ListTag palette) || !(ct instanceof IntArrayTag chunkTag))
                return;
            final var blocks = level.holderLookup(Registries.BLOCK);
            final int[] ids = new int[palette.size()];
            for (int i = 0; i < ids.length; i++)
                ids[i] = palette.get(i) instanceof CompoundTag c ? Block.getId(NbtUtils.readBlockState(blocks, c)) : 0;
            final int[] a = chunkTag.getAsIntArray();
            int i = 0;
            while (i + 3 <= a.length) {
                final int cx = a[i], cz = a[i + 1], n = a[i + 2];
                i += 3;
                if (n < 0 || i + 2 * n > a.length)
                    break;
                final Int2IntOpenHashMap c = new Int2IntOpenHashMap(n);
                for (int j = 0; j < n; j++, i += 2) {
                    final int p = a[i + 1];
                    final int id = p >= 0 && p < ids.length ? ids[p] : 0;
                    if (id != 0 && shown(Block.stateById(id)))
                        c.put(a[i], id);
                }
                if (!c.isEmpty()) {
                    chunks.put(key(cx, cz), c);
                    count += c.size();
                }
            }
        } catch (final IOException | RuntimeException ex) {
            TerraVasta.LOGGER.warn("[Terra Vasta] could not read the far builds of {}: {}", level.dimension().location(), ex.toString());
        }
    }
}
