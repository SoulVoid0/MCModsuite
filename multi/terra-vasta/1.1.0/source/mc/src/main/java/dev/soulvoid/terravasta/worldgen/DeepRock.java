package dev.soulvoid.terravasta.worldgen;

import java.util.function.IntConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.delta.DeltaChunk;
import dev.soulvoid.terravasta.delta.DeltaSection;

/**
 * Ores and rock patches (tuff, granite, diorite, andesite, gravel, dirt) in the rock deeper than vanilla's own ore
 * layering, all the way down to bedrock. Diamonds, gold and redstone get more common the deeper you go: at bedrock
 * there are about six times as many diamonds as just under the surface.
 * <p>
 * The placement is a pure function of the seed and the position, worked out per 16-block cube, so any section can be
 * decorated on its own and always comes out the same. That lets solid rock stay as one shared block until something
 * actually breaks into it ({@link #touch}): a tall world has thousands of solid sections per chunk column, and giving
 * every one its own ores up front would cost far more memory and chunk-sending time than the player ever sees.
 * Sections that already hold their own blocks (caves, the surface band) are decorated when the chunk generates.
 */
public final class DeepRock {

    /** Ores start this far under the local surface; above it vanilla's ore layering does the job. */
    public static final int START_DEPTH = 128;

    private static final BlockState STONE = Blocks.STONE.defaultBlockState(), DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();

    record Kind(BlockState inStone, BlockState inDeepslate, int minSize, int maxSize, boolean patch) {}

    private static final Kind[] KINDS = {
        new Kind(Blocks.TUFF.defaultBlockState(), Blocks.TUFF.defaultBlockState(), 0, 0, true),
        new Kind(Blocks.GRANITE.defaultBlockState(), Blocks.GRANITE.defaultBlockState(), 0, 0, true),
        new Kind(Blocks.DIORITE.defaultBlockState(), Blocks.DIORITE.defaultBlockState(), 0, 0, true),
        new Kind(Blocks.ANDESITE.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(), 0, 0, true),
        new Kind(Blocks.GRAVEL.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(), 0, 0, true),
        new Kind(Blocks.DIRT.defaultBlockState(), Blocks.DIRT.defaultBlockState(), 0, 0, true),
        new Kind(Blocks.COAL_ORE.defaultBlockState(), Blocks.DEEPSLATE_COAL_ORE.defaultBlockState(), 8, 16, false),
        new Kind(Blocks.COPPER_ORE.defaultBlockState(), Blocks.DEEPSLATE_COPPER_ORE.defaultBlockState(), 5, 10, false),
        new Kind(Blocks.IRON_ORE.defaultBlockState(), Blocks.DEEPSLATE_IRON_ORE.defaultBlockState(), 4, 9, false),
        new Kind(Blocks.GOLD_ORE.defaultBlockState(), Blocks.DEEPSLATE_GOLD_ORE.defaultBlockState(), 4, 9, false),
        new Kind(Blocks.REDSTONE_ORE.defaultBlockState(), Blocks.DEEPSLATE_REDSTONE_ORE.defaultBlockState(), 4, 8, false),
        new Kind(Blocks.LAPIS_ORE.defaultBlockState(), Blocks.DEEPSLATE_LAPIS_ORE.defaultBlockState(), 3, 7, false),
        new Kind(Blocks.DIAMOND_ORE.defaultBlockState(), Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(), 2, 6, false),
        new Kind(Blocks.EMERALD_ORE.defaultBlockState(), Blocks.DEEPSLATE_EMERALD_ORE.defaultBlockState(), 1, 2, false),
    };

    /**
     * Blobs of each kind per 16-block cube (close to vanilla in its deepslate layer). deep: 0 at sea level
     * and above, 1 at the world bottom. stone: the cube is above Y 0 (stone, not deepslate).
     */
    private static float rate(final int kind, final float deep, final boolean stone) {
        return switch (kind) {
            case 0 -> stone ? 0.1f : 0.6f; // tuff
            case 1, 2, 3 -> stone ? 0.5f : 0.25f; // granite, diorite, andesite
            case 4 -> 0.4f; // gravel
            case 5 -> stone ? 0.3f : 0f; // dirt
            case 6 -> stone ? 1.5f : 0f; // coal
            case 7 -> stone ? 1.2f : 0f; // copper
            case 8 -> 1.2f; // iron
            case 9 -> 0.35f + 0.4f * deep; // gold
            case 10 -> 0.5f + 1.2f * deep; // redstone
            case 11 -> 0.4f; // lapis
            case 12 -> 0.3f + 1.5f * deep; // diamond
            case 13 -> stone ? 0.15f : 0f; // emerald
            default -> 0f;
        };
    }

    // ------------------------------------------------------------------ decoration

    /**
     * Writes the ores and rock patches that fall in section (sx, sy, sz) into sec, replacing only stone and deepslate.
     * out (nullable) gets the index (y << 8 | z << 4 | x) of every block changed. Returns how many changed.
     */
    public static int decorate(final TerrainModel model, final LevelChunkSection sec, final int sx, final int sy, final int sz,
        final IntConsumer out) {
        final Grid g = GRID.get();
        g.load(sec);
        decorate(model, g, sx, sy, sz, null);
        return g.flush(sec, out);
    }

    /** One ore clump or rock patch: where it starts and its shape. */
    public record Blob(Kind kind, int x, int y, int z, float rx, float ry, float rz, int size, long shape) {}

    private static final Blob[] NO_BLOBS = new Blob[0];

    /**
     * As above; cache (nullable) keeps each 16-block cube's blobs for the other sections of the same chunk, which
     * all look at the cubes around them.
     */
    private static int decorate(final TerrainModel model, final Grid sec, final int sx, final int sy, final int sz,
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Blob[]> cache) {
        final IntConsumer out = null;
        final int bx = sx << 4, by = sy << 4, bz = sz << 4;
        int changed = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int dy = -1; dy <= 1; dy++) {
                    final int vx = sx + dx, vy = sy + dy, vz = sz + dz;
                    Blob[] blobs;
                    if (cache != null) {
                        final long key = ((long) (vx & 0x1FFFFF) << 42) | ((long) (vy & 0x1FFFFF) << 21) | (vz & 0x1FFFFF);
                        blobs = cache.get(key);
                        if (blobs == null)
                            cache.put(key, blobs = sharedBlobs(model, vx, vy, vz));
                    } else
                        blobs = sharedBlobs(model, vx, vy, vz);
                    for (final Blob b : blobs)
                        if (b.kind.patch) {
                            if (near(b.x, b.y, b.z, 4, bx, by, bz))
                                changed += ellipsoid(sec, b.x - bx, b.y - by, b.z - bz, b.rx, b.ry, b.rz, b.kind, out);
                        } else if (near(b.x, b.y, b.z, 2, bx, by, bz))
                            changed += cluster(sec, b.x - bx, b.y - by, b.z - bz, b.size, b.shape, b.kind, out);
                }
        return changed;
    }

    /** A cache for {@link #decorate} shared by the sections of one chunk. */
    public static it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Blob[]> blobCache() {
        return new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    }

    /**
     * Worms and blobs are pure functions of the seed and their cell, but every chunk around a cell asks for it (a
     * 128-block worm cell is wanted by some 576 chunks), so the worldgen threads share one direct-mapped cache of
     * them. Entries are immutable and published whole, so racing threads at worst compute a cell twice.
     */
    private record Shared(long seed, dev.soulvoid.terravasta.core.terrain.TerrainSettings settings, long key, Object value) {}

    private static final int SHARED_BITS = 13;
    private static final Shared[] WORM_CACHE = new Shared[1 << SHARED_BITS], BLOB_CACHE = new Shared[1 << SHARED_BITS];

    private static long cellKey(final int x, final int y, final int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }

    private static int slot(final long key) {
        return (int) (it.unimi.dsi.fastutil.HashCommon.mix(key) >>> (64 - SHARED_BITS));
    }

    private static float[][] sharedWorms(final TerrainModel model, final int x, final int y, final int z) {
        final long key = cellKey(x, y, z);
        final int i = slot(key);
        final Shared e = WORM_CACHE[i];
        if (e != null && e.key == key && e.seed == model.seed && e.settings.equals(model.settings))
            return (float[][]) e.value;
        final float[][] v = worms(model, x, y, z);
        WORM_CACHE[i] = new Shared(model.seed, model.settings, key, v);
        return v;
    }

    private static Blob[] sharedBlobs(final TerrainModel model, final int x, final int y, final int z) {
        final long key = cellKey(x, y, z);
        final int i = slot(key);
        final Shared e = BLOB_CACHE[i];
        if (e != null && e.key == key && e.seed == model.seed && e.settings.equals(model.settings))
            return (Blob[]) e.value;
        final Blob[] v = blobs(model, x, y, z);
        BLOB_CACHE[i] = new Shared(model.seed, model.settings, key, v);
        return v;
    }

    /** The blobs that start in 16-block cube (vx, vy, vz). */
    private static Blob[] blobs(final TerrainModel model, final int vx, final int vy, final int vz) {
        final int minY = model.settings.minY(), sea = model.settings.seaLevel();
        final int cy = (vy << 4) + 8;
        if (cy < minY || model.height((vx << 4) + 8, (vz << 4) + 8) - cy < START_DEPTH)
            return NO_BLOBS;
        final float deep = Math.max(0f, Math.min(1f, (sea - cy) / (float) Math.max(1, sea - minY)));
        final boolean stone = cy >= 0;
        final Rng r = new Rng();
        r.seed(model.seed, vx, vy, vz);
        final java.util.ArrayList<Blob> out = new java.util.ArrayList<>(16);
        for (int k = 0; k < KINDS.length; k++) {
            final float rate = rate(k, deep, stone);
            final int n = (int) rate + (r.nextFloat() < rate - (int) rate ? 1 : 0);
            final Kind kind = KINDS[k];
            for (int i = 0; i < n; i++) {
                final int ox = (vx << 4) + r.nextInt(16), oy = (vy << 4) + r.nextInt(16), oz = (vz << 4) + r.nextInt(16);
                if (kind.patch)
                    out.add(new Blob(kind, ox, oy, oz, 1.6f + 1.8f * r.nextFloat(), 1.3f + 1.4f * r.nextFloat(), 1.6f + 1.8f * r.nextFloat(), 0, 0L));
                else {
                    final int size = kind.minSize + r.nextInt(kind.maxSize - kind.minSize + 1);
                    out.add(new Blob(kind, ox, oy, oz, 0f, 0f, 0f, size, r.nextLong()));
                }
            }
        }
        return out.toArray(NO_BLOBS);
    }

    private static boolean near(final int x, final int y, final int z, final int m, final int bx, final int by, final int bz) {
        return x + m >= bx && x - m < bx + 16 && y + m >= by && y - m < by + 16 && z + m >= bz && z - m < bz + 16;
    }

    /**
     * A section's blocks as a plain array while it is carved and decorated: reading and writing Minecraft's packed
     * storage block by block (tunnel spheres and patches overlap, so each block is looked at several times) cost
     * about 45 ms per tall chunk. Changed blocks are written back once, in {@link #flush}.
     */
    private static final class Grid {
        // only the blocks written are held here (stamp == gen); everything else reads through to the section, so
        // loading a section costs nothing
        final BlockState[] s = new BlockState[4096];
        final int[] stamp = new int[4096];
        final long[] dirty = new long[64];
        // rebuild scratch, reused (only the entries a rebuild writes are read back)
        final BlockState[] pal = new BlockState[256];
        final int[] count = new int[256];
        final short[] ids = new short[4096];
        int gen;
        LevelChunkSection src;
        boolean shared;
        BlockState base;

        void load(final LevelChunkSection sec) {
            if (++gen == 0) {
                java.util.Arrays.fill(stamp, 0);
                gen = 1;
            }
            java.util.Arrays.fill(dirty, 0L);
            src = sec;
            shared = ((SharedSection) sec).terravasta$isShared();
            base = shared ? sec.getBlockState(0, 0, 0) : null;
        }

        BlockState get(final int i) {
            return stamp[i] == gen ? s[i] : shared ? base : src.getBlockState(i & 15, i >> 8, (i >> 4) & 15);
        }

        void set(final int i, final BlockState st) {
            s[i] = st;
            stamp[i] = gen;
            dirty[i >>> 6] |= 1L << (i & 63);
        }

        int flush(final LevelChunkSection sec, final IntConsumer out) {
            int n = 0;
            for (int w = 0; w < 64; w++) {
                long word = dirty[w];
                while (word != 0) {
                    final int i = (w << 6) | Long.numberOfTrailingZeros(word);
                    word &= word - 1;
                    sec.setBlockState(i & 15, i >> 8, (i >> 4) & 15, s[i], false);
                    if (out != null)
                        out.accept(i);
                    n++;
                }
            }
            return n;
        }
    }

    private static final ThreadLocal<Grid> GRID = ThreadLocal.withInitial(Grid::new);

    /**
     * Generation: worm caves (when worms is not null) and then ores and rock patches for one section, read and
     * written once. Both caches are per chunk.
     */
    public static LevelChunkSection generate(final TerrainModel model, final LevelChunkSection sec, final int sx, final int sy, final int sz,
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<float[][]> worms,
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Blob[]> blobs) {
        final Grid g = GRID.get();
        g.load(sec);
        if (worms != null)
            carveWorms(model, g, sx, sy, sz, worms);
        decorate(model, g, sx, sy, sz, blobs);
        boolean any = false;
        for (final long w : g.dirty)
            any |= w != 0;
        if (!any || (g.shared && rebuild(g, sec)))
            return sec;
        g.flush(sec, null);
        return sec;
    }

    /**
     * Puts the grid's blocks into a section that was one shared block until now, its block storage built at its final
     * size in one go and only the changed blocks touched. Writing block by block made the storage repack all 4096
     * blocks each time it outgrew its palette (one block, then up to 16 kinds, then more), once or twice for every
     * one of the hundreds of rock sections in a tall chunk. False when it cannot (the caller writes block by block).
     */
    private static boolean rebuild(final Grid g, final LevelChunkSection sec) {
//#if MC >= 12105
        return false; // the packed layout differs here; block by block is fine
//#else
//$$        final net.minecraft.core.IdMap<BlockState> reg = net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY;
//$$        // palette: the old block first (id 0, so untouched blocks are all-zero bits), then each new kind
//$$        final BlockState[] pal = g.pal;
//$$        final int[] count = g.count;
//$$        java.util.Arrays.fill(count, 0);
//$$        pal[0] = g.base;
//$$        int k = 1, changed = 0;
//$$        final short[] ids = g.ids;
//$$        for (int w = 0; w < 64; w++) {
//$$            long word = g.dirty[w];
//$$            while (word != 0) {
//$$                final int i = (w << 6) | Long.numberOfTrailingZeros(word);
//$$                word &= word - 1;
//$$                final BlockState st = g.s[i];
//$$                int id = 0;
//$$                while (id < k && pal[id] != st)
//$$                    id++;
//$$                if (id == k) {
//$$                    if (k == 256)
//$$                        return false;
//$$                    pal[k++] = st;
//$$                }
//$$                ids[i] = (short) id;
//$$                count[id]++;
//$$                changed++;
//$$            }
//$$        }
//$$        count[0] += 4096 - changed;
//$$        final net.minecraft.world.level.chunk.PalettedContainer<BlockState> states;
//$$        if (count[0] == 0 && k == 2)
//$$            states = new net.minecraft.world.level.chunk.PalettedContainer<>(reg, pal[1], net.minecraft.world.level.chunk.PalettedContainer.Strategy.SECTION_STATES);
//$$        else {
//$$            // the network layout PalettedContainer.read takes: bits, palette, then the packed longs
//$$            final int bits = k <= 16 ? 4 : 32 - Integer.numberOfLeadingZeros(k - 1);
//$$            final int perLong = 64 / bits;
//$$            final long[] data = new long[(4096 + perLong - 1) / perLong];
//$$            for (int w = 0; w < 64; w++) {
//$$                long word = g.dirty[w];
//$$                while (word != 0) {
//$$                    final int i = (w << 6) | Long.numberOfTrailingZeros(word);
//$$                    word &= word - 1;
//$$                    data[i / perLong] |= (long) ids[i] << ((i % perLong) * bits);
//$$                }
//$$            }
//$$            final net.minecraft.network.FriendlyByteBuf buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer(16 + 4 * k + 8 * data.length));
//$$            buf.writeByte(bits);
//$$            buf.writeVarInt(k);
//$$            for (int i = 0; i < k; i++)
//$$                buf.writeVarInt(reg.getId(pal[i]));
//$$            buf.writeLongArray(data);
//$$            states = new net.minecraft.world.level.chunk.PalettedContainer<>(reg, g.base, net.minecraft.world.level.chunk.PalettedContainer.Strategy.SECTION_STATES);
//$$            states.read(buf);
//$$        }
//$$        // the counts LevelChunkSection keeps (recalculating them reads all 4096 blocks again)
//$$        int nonEmpty = 0, ticking = 0, fluids = 0;
//$$        for (int i = 0; i < k; i++) {
//$$            final BlockState st = pal[i];
//$$            if (!st.isAir())
//$$                nonEmpty += count[i];
//$$            if (st.isRandomlyTicking())
//$$                ticking += count[i];
//$$            if (!st.getFluidState().isEmpty()) {
//$$                if (st.getFluidState().isRandomlyTicking())
//$$                    fluids += count[i];
//$$            }
//$$        }
//$$        ((SharedSection) sec).terravasta$install(states, (short) nonEmpty, (short) ticking, (short) fluids);
//$$        return true;
//#endif
    }


    private static int ellipsoid(final Grid sec, final int cx, final int cy, final int cz, final float rx, final float ry,
        final float rz, final Kind kind, final IntConsumer out) {
        int changed = 0;
        final int ex = (int) Math.ceil(rx), ey = (int) Math.ceil(ry), ez = (int) Math.ceil(rz);
        for (int x = Math.max(0, cx - ex); x <= Math.min(15, cx + ex); x++)
            for (int y = Math.max(0, cy - ey); y <= Math.min(15, cy + ey); y++)
                for (int z = Math.max(0, cz - ez); z <= Math.min(15, cz + ez); z++) {
                    final float fx = (x - cx) / rx, fy = (y - cy) / ry, fz = (z - cz) / rz;
                    if (fx * fx + fy * fy + fz * fz <= 1f)
                        changed += place(sec, x, y, z, kind, out);
                }
        return changed;
    }

    /** A clump of size blocks: a random walk that stays within 2 blocks of its start, like vanilla's small ore blobs. */
    private static int cluster(final Grid sec, final int cx, final int cy, final int cz, final int size, final long shape,
        final Kind kind, final IntConsumer out) {
        final Rng r = new Rng();
        r.state = shape;
        int x = cx, y = cy, z = cz, changed = 0;
        for (int i = 0; i < size; i++) {
            if (x >= 0 && x < 16 && y >= 0 && y < 16 && z >= 0 && z < 16)
                changed += place(sec, x, y, z, kind, out);
            final int axis = r.nextInt(3), step = r.nextInt(2) * 2 - 1;
            switch (axis) {
                case 0 -> x = Math.abs(x + step - cx) > 2 ? x - step : x + step;
                case 1 -> y = Math.abs(y + step - cy) > 2 ? y - step : y + step;
                default -> z = Math.abs(z + step - cz) > 2 ? z - step : z + step;
            }
        }
        return changed;
    }

    private static int place(final Grid sec, final int x, final int y, final int z, final Kind kind, final IntConsumer out) {
        final int i = (y << 8) | (z << 4) | x;
        final BlockState s = sec.get(i);
        final BlockState to = s == DEEPSLATE ? kind.inDeepslate : s == STONE ? kind.inStone : null;
        if (to == null || to == s)
            return 0;
        sec.set(i, to);
        return 1;
    }

    // ------------------------------------------------------------------ solid rock, decorated on first touch

    /** Whether this section is plain shared rock that has not been decorated yet. */
    public static boolean undecorated(final LevelChunkSection sec) {
        if (!((SharedSection) sec).terravasta$isShared())
            return false;
        final BlockState s = sec.getBlockState(0, 0, 0);
        return s == STONE || s == DEEPSLATE;
    }

    /**
     * Gives an undecorated section of a finished chunk its ores. Not recorded as player changes, except one marker
     * block so a delta-saved chunk decorates the section again when it is regenerated (DeltaStorage.apply). Returns
     * the indices changed (empty when nothing was done).
     */
    public static it.unimi.dsi.fastutil.ints.IntArrayList materialize(final TerrainModel model, final LevelChunk chunk, final int index) {
        final it.unimi.dsi.fastutil.ints.IntArrayList changed = new it.unimi.dsi.fastutil.ints.IntArrayList();
        if (index < 0 || index >= chunk.getSectionsCount())
            return changed;
        final LevelChunkSection sec = chunk.getSection(index);
        if (!undecorated(sec))
            return changed;
        final DeltaSection d = (DeltaSection) sec;
        final boolean tracked = ((DeltaChunk) chunk).terravasta$tracked();
        d.terravasta$setTracking(false);
        try {
            decorate(model, sec, dev.soulvoid.terravasta.Mc.chunkX(chunk.getPos()), chunk.getSectionYFromSectionIndex(index), dev.soulvoid.terravasta.Mc.chunkZ(chunk.getPos()), changed::add);
        } finally {
            d.terravasta$setTracking(tracked);
        }
        if (tracked && !changed.isEmpty())
            d.terravasta$mark(changed.getInt(0));
        return changed;
    }

    /**
     * A block of a finished chunk is about to change at pos: decorate its section and the six around it (so the faces
     * the change uncovers already show their ores), and send the new blocks to players.
     */
    public static void touch(final ServerLevel level, final LevelChunk chunk, final BlockPos pos) {
        final int index = chunk.getSectionIndex(pos.getY());
        if (index < 0 || index >= chunk.getSectionsCount())
            return;
        // cheap exit for the usual case: nothing around is undecorated rock
        if (!undecorated(chunk.getSection(index)) && !anyAround(level, chunk, index))
            return;
        if (!level.getServer().isSameThread() || !dev.soulvoid.terravasta.delta.DeltaStorage.isTerraVasta(level))
            return;
        final TerrainModel model = TerraWorlds.model(level);
        if (model == null)
            return;
        final int cx = dev.soulvoid.terravasta.Mc.chunkX(chunk.getPos()), cz = dev.soulvoid.terravasta.Mc.chunkZ(chunk.getPos());
        send(level, chunk, index, materialize(model, chunk, index));
        send(level, chunk, index - 1, materialize(model, chunk, index - 1));
        send(level, chunk, index + 1, materialize(model, chunk, index + 1));
        final int[][] side = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (final int[] s : side) {
            final LevelChunk n = level.getChunkSource().getChunkNow(cx + s[0], cz + s[1]);
            if (n != null)
                send(level, n, index, materialize(model, n, index));
        }
    }

    private static boolean anyAround(final ServerLevel level, final LevelChunk chunk, final int index) {
        if (index > 0 && undecorated(chunk.getSection(index - 1)))
            return true;
        if (index + 1 < chunk.getSectionsCount() && undecorated(chunk.getSection(index + 1)))
            return true;
        if (!level.getServer().isSameThread())
            return false;
        final int cx = dev.soulvoid.terravasta.Mc.chunkX(chunk.getPos()), cz = dev.soulvoid.terravasta.Mc.chunkZ(chunk.getPos());
        final int[][] side = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (final int[] s : side) {
            final LevelChunk n = level.getChunkSource().getChunkNow(cx + s[0], cz + s[1]);
            if (n != null && undecorated(n.getSection(index)))
                return true;
        }
        return false;
    }

    private static void send(final ServerLevel level, final LevelChunk chunk, final int index,
        final it.unimi.dsi.fastutil.ints.IntArrayList changed) {
        if (changed.isEmpty())
            return;
        final int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
        final int by = chunk.getSectionYFromSectionIndex(index) << 4;
        final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < changed.size(); i++) {
            final int idx = changed.getInt(i);
            level.getChunkSource().blockChanged(m.set(bx + (idx & 15), by + (idx >> 8), bz + ((idx >> 4) & 15)));
        }
//#if MC >= 12102
        chunk.markUnsaved();
//#else
//$$        chunk.setUnsaved(true);
//#endif
    }

    // ------------------------------------------------------------------ worm caves

    /** Worm caves start this far under the local surface (the surface band above has vanilla's own noise caves). */
    public static final int WORM_DEPTH = 320;
    private static final int MAX_LEN = 56;
    private static final float[][] NONE = new float[0][];

    /**
     * Cell size of the worm caves: 64 in shape 1 worlds (short worms), 128 in shape 2 worlds, whose tunnels run for
     * hundreds of blocks.
     */
    private static int cell(final TerrainModel model) {
        return model.settings.continental() ? 128 : 64;
    }

    /**
     * Winding tunnels and the odd chamber in the deep rock, a few per 64-block cell. Like the ores they are a pure
     * function of seed and position: each cell's worms are a list of points with a radius, and a section is carved
     * where they pass through it (only stone and deepslate, never bedrock, water or anything a structure placed).
     * They stay within one cell of where they start, so a section only looks at the 27 cells around its own.
     * cache: worms per cell, shared across the sections of one chunk. Returns the number of blocks carved.
     */
    private static int carveWorms(final TerrainModel model, final Grid sec, final int sx, final int sy, final int sz,
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<float[][]> cache) {
        final int bx = sx << 4, by = sy << 4, bz = sz << 4;
        final int CELL = cell(model);
        final int cx = Math.floorDiv(bx, CELL), cy = Math.floorDiv(by, CELL), cz = Math.floorDiv(bz, CELL);
        final BlockState air = Blocks.AIR.defaultBlockState();
        final int floor = model.settings.minY() + 8;
        int carved = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++) {
                    final int x = cx + dx, y = cy + dy, z = cz + dz;
                    final long key = ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
                    float[][] worms = cache.get(key);
                    if (worms == null) {
                        worms = sharedWorms(model, x, y, z);
                        cache.put(key, worms);
                    }
                    for (final float[] w : worms) {
                        // w: bounding box (6), then x, y, z, radius per point
                        if (w[3] < bx || w[0] >= bx + 16 || w[4] < by || w[1] >= by + 16 || w[5] < bz || w[2] >= bz + 16)
                            continue;
                        for (int p = 6; p < w.length; p += 4) {
                            final float px = w[p], py = w[p + 1], pz = w[p + 2], r = w[p + 3];
                            if (px + r < bx || px - r >= bx + 16 || py + r < by || py - r >= by + 16 || pz + r < bz || pz - r >= bz + 16)
                                continue;
                            final int x0 = Math.max(0, (int) Math.floor(px - r) - bx), x1 = Math.min(15, (int) Math.ceil(px + r) - bx);
                            final int y0 = Math.max(Math.max(0, floor - by), (int) Math.floor(py - r) - by), y1 = Math.min(15, (int) Math.ceil(py + r) - by);
                            final int z0 = Math.max(0, (int) Math.floor(pz - r) - bz), z1 = Math.min(15, (int) Math.ceil(pz + r) - bz);
                            final float r2 = r * r;
                            for (int lx = x0; lx <= x1; lx++)
                                for (int ly = y0; ly <= y1; ly++)
                                    for (int lz = z0; lz <= z1; lz++) {
                                        final float ex = bx + lx + 0.5f - px, ey = by + ly + 0.5f - py, ez = bz + lz + 0.5f - pz;
                                        if (ex * ex + ey * ey + ez * ez > r2)
                                            continue;
                                        final int idx = (ly << 8) | (lz << 4) | lx;
                                        final BlockState s = sec.get(idx);
                                        if (s == STONE || s == DEEPSLATE) {
                                            sec.set(idx, air);
                                            carved++;
                                        }
                                    }
                        }
                    }
                }
        return carved;
    }

    private static float[][] worms(final TerrainModel model, final int cx, final int cy, final int cz) {
        if (model.settings.continental())
            return tunnels(model, cx, cy, cz);
        final int CELL = 64;
        final int ox = cx * CELL, oy = cy * CELL, oz = cz * CELL;
        final float surface = model.height(ox + CELL / 2, oz + CELL / 2);
        if (surface - (oy + CELL / 2f) < WORM_DEPTH || oy < model.settings.minY() + 2 * CELL)
            return NONE;
        final Rng r = new Rng();
        r.seed(model.seed ^ 0x2545F4914F6CDD1DL, cx, cy, cz);
        final int n = 1 + r.nextInt(3);
        final boolean chamber = r.nextFloat() < 0.2f;
        final float[][] out = new float[n + (chamber ? 1 : 0)][];
        for (int k = 0; k < n; k++) {
            float x = ox + CELL * r.nextFloat(), y = oy + CELL * r.nextFloat(), z = oz + CELL * r.nextFloat();
            float yaw = (float) (Math.PI * 2 * r.nextFloat()), pitch = (r.nextFloat() - 0.5f) * 0.5f;
            final int len = 28 + r.nextInt(MAX_LEN - 27);
            final float r0 = 1.6f + 1.8f * r.nextFloat();
            final float[] w = new float[6 + 4 * len];
            float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, z0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE, z1 = -Float.MAX_VALUE;
            for (int i = 0; i < len; i++) {
                final float rad = r0 * (0.75f + 0.5f * (float) Math.sin(Math.PI * i / len));
                w[6 + 4 * i] = x;
                w[7 + 4 * i] = y;
                w[8 + 4 * i] = z;
                w[9 + 4 * i] = rad;
                x0 = Math.min(x0, x - rad);
                y0 = Math.min(y0, y - rad);
                z0 = Math.min(z0, z - rad);
                x1 = Math.max(x1, x + rad);
                y1 = Math.max(y1, y + rad);
                z1 = Math.max(z1, z + rad);
                x += (float) (Math.cos(yaw) * Math.cos(pitch));
                z += (float) (Math.sin(yaw) * Math.cos(pitch));
                y += (float) Math.sin(pitch);
                yaw += (r.nextFloat() - 0.5f) * 0.35f;
                pitch = pitch * 0.85f + (r.nextFloat() - 0.5f) * 0.2f;
            }
            w[0] = x0;
            w[1] = y0;
            w[2] = z0;
            w[3] = x1;
            w[4] = y1;
            w[5] = z1;
            out[k] = w;
        }
        if (chamber) {
            final float x = ox + CELL * r.nextFloat(), y = oy + 16 + (CELL - 32) * r.nextFloat(), z = oz + CELL * r.nextFloat();
            final float rad = 4f + 4f * r.nextFloat();
            out[n] = new float[] {x - rad, y - rad, z - rad, x + rad, y + rad, z + rad, x, y, z, rad};
        }
        return out;
    }

    /**
     * Shape 2 worm caves: one or two long tunnels per 128-block cell (90 to 300 blocks), wider the deeper they run, now
     * and then opening into a chamber. A tunnel turns back when it would leave the cells around its own, so the 27-cell
     * neighbourhood a section looks at still holds every tunnel that can reach it.
     */
    private static float[][] tunnels(final TerrainModel model, final int cx, final int cy, final int cz) {
        final int cell = 128;
        final int ox = cx * cell, oy = cy * cell, oz = cz * cell;
        final float surface = model.height(ox + cell / 2, oz + cell / 2);
        if (surface - (oy + cell / 2f) < 240f || oy < model.settings.minY() + cell)
            return NONE;
        final Rng r = new Rng();
        r.seed(model.seed ^ 0x6A09E667F3BCC909L, cx, cy, cz);
        final int n = 1 + (r.nextFloat() < 0.45f ? 1 : 0);
        final boolean chamber = r.nextFloat() < 0.25f;
        final float[][] out = new float[n + (chamber ? 1 : 0)][];
        final float depth = Math.max(0f, model.settings.seaLevel() - (oy + cell / 2f));
        final float grow = 1f + Math.min(0.8f, depth / 3000f);
        final float m = 8f; // margin kept from the edge of the reachable box
        final float x0b = ox - cell + m, x1b = ox + 2 * cell - m, y0b = oy - cell + m, y1b = oy + 2 * cell - m;
        final float z0b = oz - cell + m, z1b = oz + 2 * cell - m;
        for (int k = 0; k < n; k++) {
            float x = ox + cell * r.nextFloat(), y = oy + cell * r.nextFloat(), z = oz + cell * r.nextFloat();
            float yaw = (float) (Math.PI * 2 * r.nextFloat()), pitch = (r.nextFloat() - 0.5f) * 0.4f;
            final int len = 90 + r.nextInt(211);
            final float r0 = (1.8f + 1.9f * r.nextFloat()) * grow;
            final float[] w = new float[6 + 4 * len];
            float bx0 = Float.MAX_VALUE, by0 = Float.MAX_VALUE, bz0 = Float.MAX_VALUE;
            float bx1 = -Float.MAX_VALUE, by1 = -Float.MAX_VALUE, bz1 = -Float.MAX_VALUE;
            for (int i = 0; i < len; i++) {
                // wider and narrower stretches along the way, tapering at both ends
                final float rad = r0 * (0.55f + 0.45f * (float) Math.sin(Math.PI * i / len)) * (0.85f + 0.3f * (float) Math.sin(i * 0.13f + k));
                w[6 + 4 * i] = x;
                w[7 + 4 * i] = y;
                w[8 + 4 * i] = z;
                w[9 + 4 * i] = rad;
                bx0 = Math.min(bx0, x - rad);
                by0 = Math.min(by0, y - rad);
                bz0 = Math.min(bz0, z - rad);
                bx1 = Math.max(bx1, x + rad);
                by1 = Math.max(by1, y + rad);
                bz1 = Math.max(bz1, z + rad);
                float nx = x + (float) (Math.cos(yaw) * Math.cos(pitch));
                float nz = z + (float) (Math.sin(yaw) * Math.cos(pitch));
                float ny = y + (float) Math.sin(pitch);
                if (nx < x0b || nx > x1b) {
                    yaw = (float) Math.PI - yaw;
                    nx = x;
                }
                if (nz < z0b || nz > z1b) {
                    yaw = -yaw;
                    nz = z;
                }
                if (ny < y0b || ny > y1b) {
                    pitch = -pitch;
                    ny = y;
                }
                x = nx;
                y = ny;
                z = nz;
                yaw += (r.nextFloat() - 0.5f) * 0.3f;
                pitch = pitch * 0.9f + (r.nextFloat() - 0.5f) * 0.14f;
            }
            w[0] = bx0;
            w[1] = by0;
            w[2] = bz0;
            w[3] = bx1;
            w[4] = by1;
            w[5] = bz1;
            out[k] = w;
        }
        if (chamber) {
            final float x = ox + cell * r.nextFloat(), y = oy + 24 + (cell - 48) * r.nextFloat(), z = oz + cell * r.nextFloat();
            final float rad = (6f + 7f * r.nextFloat()) * grow;
            out[n] = new float[] {x - rad, y - rad, z - rad, x + rad, y + rad, z + rad, x, y, z, rad};
        }
        return out;
    }

    // ------------------------------------------------------------------ random

    private static final class Rng {
        long state;

        void seed(final long seed, final int x, final int y, final int z) {
            state = mix(seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L);
        }

        long nextLong() {
            state += 0x9E3779B97F4A7C15L;
            return mix(state);
        }

        int nextInt(final int bound) {
            return (int) ((nextLong() >>> 33) % bound);
        }

        float nextFloat() {
            return (nextLong() >>> 40) * 0x1.0p-24f;
        }

        private static long mix(long z) {
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            return z ^ (z >>> 31);
        }
    }

    private DeepRock() {}
}
