package dev.soulvoid.terravasta.client;

import java.util.Arrays;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.worldgen.Ruins;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * What Voxy SeedGen is told about a tall world. It fills every chunk from the bottom of the world, 270 sections of which
 * nobody sees 260, and when the world closes it finishes its tile of 64 chunks first; that took longer than Voxy waits, and
 * leaving the world never ended.
 */
public final class SeedGenHelp {

    /** One above the highest block Voxy can hold, and the lowest. */
    public static final int TOP = 4096, BOTTOM = -4096;
    /**
     * How far below the lowest ground round it a chunk is filled. Not much: Voxy is drawn in front of the far terrain, so
     * where its land ends for now, all of this shows as a wall.
     */
    private static final int UNDER = 6;

    /** The world is being closed: no more chunks. */
    public static volatile boolean leaving;

    private static final ThreadLocal<long[]> LAST = ThreadLocal.withInitial(() -> new long[] {Long.MIN_VALUE, 0, 0});

    /**
     * The height below which nothing can be seen of the land in the square of {@code size} blocks at (x, z), from whatever
     * stands beside it; {@code min} where that is not known.
     */
    public static int floor(final int x, final int z, final int size, final int min) {
        final ClientLevel level = min <= -1024 ? Minecraft.getInstance().level : null;
        final TerrainModel m = level == null ? null : TvClientState.model(level.dimension().location());
        if (m == null)
            return min;
        final int s = Math.max(16, size), x0 = Math.floorDiv(x, s) * s, z0 = Math.floorDiv(z, s) * s;
        final long[] last = LAST.get();
        final long key = (long) x0 << 32 ^ z0 & 0xffffffffL, of = (long) System.identityHashCode(m) << 32 | s;
        if (last[0] == key && last[1] == of)
            return Math.max(min, (int) last[2]);
        float low = Float.MAX_VALUE;
        for (int dz = -1; dz <= 2; dz++)
            for (int dx = -1; dx <= 2; dx++)
                low = Math.min(low, m.height(x0 + dx * s, z0 + dz * s));
        final int f = (int) low - UNDER;
        last[0] = key;
        last[1] = of;
        last[2] = f;
        return Math.max(min, f);
    }

    /**
     * How far below the lowest ground in and round a real chunk Voxy still gets it. Little, for the same reason as {@link
     * #UNDER}; 96 blocks stood as a wall of rock and caves round all land that had been visited.
     */
    private static final int CLIFF = 12;

    /** The lowest section of a real chunk that can be seen from afar, by the height of its ground; all of them in low worlds. */
    public static int lowestSection(final LevelChunk chunk) {
        if (chunk.getMinBuildHeight() > -1024)
            return Integer.MIN_VALUE;
        int low = Integer.MAX_VALUE;
        for (int i = 0; i < 256; i += 5) // every fifth column: 16 and 5 share no factor, so they spread over the chunk
            low = Math.min(low, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4));
        // what stands beside it may be lower: a cliff
        final TerrainModel m = TvClientState.model(chunk.getLevel().dimension().location());
        if (m != null) {
            m.beginFar(1024); // without rivers and roads, which would be laid out for it; the chunk's own columns know them
            try {
                final int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ();
                for (int dz = -1; dz <= 2; dz++)
                    for (int dx = -1; dx <= 2; dx++)
                        low = Math.min(low, (int) m.height(x + dx * 16, z + dz * 16));
            } finally {
                m.endFar();
            }
        }
        return low - CLIFF >> 4;
    }

    private static final ThreadLocal<long[]> LAST_TOP = ThreadLocal.withInitial(() -> new long[] {Long.MIN_VALUE, 0, 0});
    /** Room over the land for what stands on it, and the least size of the squares {@link #top} looks at. */
    private static final int OVER = 200, REGION = 512;

    /**
     * The height above which there is only air over the square of {@code size} blocks at (x, z), as far as a few samples
     * can tell; {@code max} where that is not known.
     */
    public static int top(final int x, final int z, final int size, final int max) {
        final ClientLevel level = Minecraft.getInstance().level;
        final TerrainModel m = level == null ? null : TvClientState.model(level.dimension().location());
        if (m == null)
            return max;
        final int s = Math.max(REGION, size), x0 = Math.floorDiv(x, s) * s, z0 = Math.floorDiv(z, s) * s;
        final long[] last = LAST_TOP.get();
        final long key = (long) x0 << 32 ^ z0 & 0xffffffffL, of = (long) System.identityHashCode(m) << 32 | s;
        if (last[0] != key || last[1] != of) {
            float high = m.settings.seaLevel();
            for (int dz = 0; dz <= 8; dz++)
                for (int dx = 0; dx <= 8; dx++)
                    high = Math.max(high, m.height(x0 + dx * (s / 8), z0 + dz * (s / 8)));
            last[0] = key;
            last[1] = of;
            last[2] = (int) high + OVER;
        }
        return Math.min(max, (int) last[2]);
    }

    /** The top of what is not air in a column. */
    public static int solid(final Spans s) {
        for (int i = s.terravasta$count() - 1; i >= 0; i--)
            if (!s.terravasta$state(i).isAir())
                return s.terravasta$top(i);
        return 0;
    }

    /** A column of land from the bottom up; heights count from the bottom of the world. */
    public interface Spans {
        int terravasta$count();
        int terravasta$bottom(int i);
        int terravasta$top(int i);
        BlockState terravasta$state(int i);
        Holder<Biome> terravasta$biome(int i);
        int terravasta$light(int i);
        void terravasta$clear();
        void terravasta$add(int bottom, int top, BlockState state, Holder<Biome> biome, int light);
    }

    /** What is built in one chunk: the blocks of each column, one after the other, sorted by height. */
    private static final class Built {
        TerrainModel of;
        int x0 = Integer.MIN_VALUE, z0, size;
        /** column << 48 | (height + 32768) << 32 | order. */
        long[] at = new long[1024];
        BlockState[] block = new BlockState[1024];
        final int[] from = new int[257];
        // the column being built over
        int[] bottom = new int[32], top = new int[32], light = new int[32];
        BlockState[] state = new BlockState[32];
        Holder<Biome>[] biome = holders(32);

        void put(final int x, final int y, final int z, final int code) {
            if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15 || y < BOTTOM || y >= TOP)
                return;
            final BlockState s = Ruins.look(code);
            if (s == null)
                return;
            if (size == at.length) {
                at = Arrays.copyOf(at, 2 * size);
                block = Arrays.copyOf(block, 2 * size);
            }
            block[size] = s;
            at[size] = (long) ((z - z0) << 4 | x - x0) << 48 | (long) (y + 32768) << 32 | size;
            size++;
        }

        void chunk(final TerrainModel m, final int x, final int z) {
            if (of == m && x0 == x && z0 == z)
                return;
            of = m;
            x0 = x;
            z0 = z;
            size = 0;
            m.ruins(x, z, this::put);
            Arrays.sort(at, 0, size);
            int i = 0;
            for (int c = 0; c <= 256; c++) {
                while (i < size && (int) (at[i] >>> 48) < c)
                    i++;
                from[c] = i;
            }
        }

        void read(final Spans s, final int n) {
            if (n > bottom.length) {
                bottom = new int[2 * n];
                top = new int[2 * n];
                light = new int[2 * n];
                state = new BlockState[2 * n];
                biome = holders(2 * n);
            }
            for (int i = 0; i < n; i++) {
                bottom[i] = s.terravasta$bottom(i);
                top[i] = s.terravasta$top(i);
                light[i] = s.terravasta$light(i);
                state[i] = s.terravasta$state(i);
                biome[i] = s.terravasta$biome(i);
            }
        }

        @SuppressWarnings("unchecked")
        private static Holder<Biome>[] holders(final int n) {
            return new Holder[n];
        }
    }

    private static final ThreadLocal<Built> BUILT = ThreadLocal.withInitial(Built::new);
    private static final int DAYLIGHT = 15;

    /** Leaves out what lies below height {@code from} of a column that starts at {@code min}. */
    public static void trim(final int from, final int min, final Spans s) {
        final int n = s.terravasta$count(), f = from - min;
        if (n == 0 || s.terravasta$bottom(0) >= f || s.terravasta$top(n - 1) <= f)
            return;
        final Built b = BUILT.get();
        b.read(s, n);
        s.terravasta$clear();
        for (int i = 0; i < n; i++)
            if (b.top[i] > f)
                s.terravasta$add(Math.max(f, b.bottom[i]), b.top[i], b.state[i], b.biome[i], b.light[i]);
    }

    /** Puts what is built at (x, z) into a column of bare land that starts at {@code min}. */
    public static void build(final int x, final int z, final int min, final Spans s) {
        final ClientLevel level = Minecraft.getInstance().level;
        final TerrainModel m = level == null ? null : TvClientState.model(level.dimension().location());
        final int n = s.terravasta$count();
        if (m == null || n == 0)
            return;
        final Built b = BUILT.get();
        b.chunk(m, x & ~15, z & ~15);
        final int c = (z & 15) << 4 | x & 15, end = b.from[c + 1];
        int k = b.from[c];
        if (k == end)
            return;
        b.read(s, n);
        s.terravasta$clear();
        int y = b.bottom[0], i = 0; // everything below y is done
        final Holder<Biome> biome = b.biome[n - 1];
        while (k < end || i < n) {
            // the next built block; of two in one place the later one counts
            while (k + 1 < end && b.at[k] >>> 32 == b.at[k + 1] >>> 32)
                k++;
            final int next = k < end ? (int) (b.at[k] >>> 32 & 0xffff) - 32768 - min : Integer.MAX_VALUE;
            if (next < y) {
                k++;
                continue;
            }
            // the land up to there
            while (i < n && y < next) {
                if (b.bottom[i] > y) { // a gap: SeedGen would fill it with what comes next
                    final int to = Math.min(next, b.bottom[i]);
                    s.terravasta$add(y, to, AIR, b.biome[i], DAYLIGHT);
                    y = to;
                } else {
                    final int to = Math.min(next, b.top[i]);
                    if (to > y) {
                        s.terravasta$add(y, to, b.state[i], b.biome[i], b.light[i]);
                        y = to;
                    }
                    if (b.top[i] <= y)
                        i++;
                }
            }
            if (k >= end)
                break;
            if (y < next)
                s.terravasta$add(y, next, AIR, biome, DAYLIGHT);
            s.terravasta$add(next, next + 1, b.block[(int) b.at[k]], biome, DAYLIGHT);
            y = next + 1;
            k++;
            while (i < n && b.top[i] <= y)
                i++;
        }
    }

    /** On the server thread: the land without rivers, roads and cities from here on, or whole again. */
    public static void survey(final boolean bare) {
        final MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        final TerrainModel m = server == null ? null : TerraWorlds.model(server.overworld());
        if (m == null)
            return;
        if (bare)
            m.beginFar(1024);
        else
            m.endFar();
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private SeedGenHelp() {}
}
