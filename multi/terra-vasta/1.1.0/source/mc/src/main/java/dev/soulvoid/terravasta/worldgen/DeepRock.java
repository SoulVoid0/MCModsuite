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

    private record Kind(BlockState inStone, BlockState inDeepslate, int minSize, int maxSize, boolean patch) {}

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
        final int minY = model.settings.minY(), sea = model.settings.seaLevel();
        final int bx = sx << 4, by = sy << 4, bz = sz << 4;
        final Rng r = new Rng();
        int changed = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                final int vx = sx + dx, vz = sz + dz;
                final float surface = model.height((vx << 4) + 8, (vz << 4) + 8);
                for (int dy = -1; dy <= 1; dy++) {
                    final int vy = sy + dy, cy = (vy << 4) + 8;
                    if (cy < minY || surface - cy < START_DEPTH)
                        continue;
                    final float deep = Math.max(0f, Math.min(1f, (sea - cy) / (float) Math.max(1, sea - minY)));
                    final boolean stone = cy >= 0;
                    r.seed(model.seed, vx, vy, vz);
                    for (int k = 0; k < KINDS.length; k++) {
                        final float rate = rate(k, deep, stone);
                        final int n = (int) rate + (r.nextFloat() < rate - (int) rate ? 1 : 0);
                        final Kind kind = KINDS[k];
                        for (int i = 0; i < n; i++) {
                            // every random draw happens whether or not the blob reaches this section, so each cube's
                            // blobs come out the same whichever section is being decorated
                            final int ox = (vx << 4) + r.nextInt(16), oy = (vy << 4) + r.nextInt(16), oz = (vz << 4) + r.nextInt(16);
                            if (kind.patch) {
                                final float rx = 1.6f + 1.8f * r.nextFloat(), ry = 1.3f + 1.4f * r.nextFloat(), rz = 1.6f + 1.8f * r.nextFloat();
                                if (near(ox, oy, oz, 4, bx, by, bz))
                                    changed += ellipsoid(sec, ox - bx, oy - by, oz - bz, rx, ry, rz, kind, out);
                            } else {
                                final int size = kind.minSize + r.nextInt(kind.maxSize - kind.minSize + 1);
                                final long shape = r.nextLong();
                                if (near(ox, oy, oz, 2, bx, by, bz))
                                    changed += cluster(sec, ox - bx, oy - by, oz - bz, size, shape, kind, out);
                            }
                        }
                    }
                }
            }
        return changed;
    }

    private static boolean near(final int x, final int y, final int z, final int m, final int bx, final int by, final int bz) {
        return x + m >= bx && x - m < bx + 16 && y + m >= by && y - m < by + 16 && z + m >= bz && z - m < bz + 16;
    }

    private static int ellipsoid(final LevelChunkSection sec, final int cx, final int cy, final int cz, final float rx, final float ry,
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
    private static int cluster(final LevelChunkSection sec, final int cx, final int cy, final int cz, final int size, final long shape,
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

    private static int place(final LevelChunkSection sec, final int x, final int y, final int z, final Kind kind, final IntConsumer out) {
        final BlockState s = sec.getBlockState(x, y, z);
        final BlockState to = s == DEEPSLATE ? kind.inDeepslate : s == STONE ? kind.inStone : null;
        if (to == null || to == s)
            return 0;
        sec.setBlockState(x, y, z, to, false);
        if (out != null)
            out.accept((y << 8) | (z << 4) | x);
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
            decorate(model, sec, chunk.getPos().x, chunk.getSectionYFromSectionIndex(index), chunk.getPos().z, changed::add);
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
        final int cx = chunk.getPos().x, cz = chunk.getPos().z;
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
        final int cx = chunk.getPos().x, cz = chunk.getPos().z;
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
