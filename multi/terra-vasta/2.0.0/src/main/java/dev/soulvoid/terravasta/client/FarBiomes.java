package dev.soulvoid.terravasta.client;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.client.gl.GlState;
import dev.soulvoid.terravasta.client.gl.Program;
import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * The real biomes under the far terrain, and the trees in them. For every far-terrain ring a background thread asks
 * the world's own biome source (so any mod's biomes, TerraBlender regions included) which biome is at each cell,
 * then scatters that biome's trees over the cells: several small trees per cell close by, one clump per cell further
 * out, colour only beyond that. The render thread uploads the results: a biome index per ring cell, a palette of biome
 * colours, and a list of tree instances per near ring.
 *
 * Works when the world runs in this game (singleplayer / LAN host); on a remote server the far terrain keeps its
 * climate colours.
 */
public final class FarBiomes {

    public static final int MAX_BIOMES = 4096, ROWS = 11, TREE_RINGS = 4, TREE_W = 1024, TREE_H = 512;
    public static final int TREE_CAP = TREE_W * TREE_H / 2;
    private static final int[] CAP_PER_CELL = {3, 2, 1, 1};
    /** Buildings per ring: enough for every house of a city over the whole of the last tree ring. */
    private static final int STRUCTURE_CAP = 262_144;
    /** The trees and buildings of a ring are kept in TILES x TILES squares, so that only those in view are drawn. */
    public static final int TILES = 16;
    public static final int UNKNOWN = 0xFFFF;

    /** Biome at a block, from the world's biome source. */
    public interface Sampler {
        Holder<Biome> at(int x, int y, int z);
    }

    private record Request(int ring, int ox, int oz, int cell, int tex, int stamp) {}

    /** The biomes of a ring (trees null) or its trees and buildings (ids null). */
    private record Result(int ring, int ox, int oz, int cell, int tex, short[] ids, float[] trees, int count, int[] starts,
                          float[] bounds, int stamp) {}

    /** What a cell looks like: its habitat, and in planet worlds the climate that colours it ({@code GeoLook.step}, else -1). */
    private record Kind(Holder<Biome> biome, int climate) {}

    private final Map<Kind, Integer> ids = new ConcurrentHashMap<>();
    private final Map<Holder<Biome>, BiomeLook> plain = new java.util.HashMap<>(); // guarded by looks
    private final List<BiomeLook> looks = new ArrayList<>(); // guarded by itself
    private final AtomicInteger stamp = new AtomicInteger();
    private final Request[] pending = new Request[FarTerrain.MAX_RINGS];
    private final ConcurrentLinkedQueue<Result> done = new ConcurrentLinkedQueue<>();
    /** Worker only: the last grid computed per ring, so a ring that moved a few cells only samples the new strip. */
    private record Grid(int ox, int oz, int cell, int tex, int stamp, short[] ids, float[] h, boolean[] bare) {}
    private final Grid[] last = new Grid[FarTerrain.MAX_RINGS];
    /** Rings whose biomes are known and whose trees and buildings are still to be placed; guarded by itself. */
    private final Grid[] grow = new Grid[TREE_RINGS];
    private volatile Thread worker, grower;
    private volatile boolean stop;
    private volatile Sampler sampler;
    private volatile FarStructures.Scanner scanner;
    private volatile TerrainModel model;
    private ResourceKey<Level> dimension;

    // render thread state
    public int biomeTex, paletteTex, treeTex;
    private int texSize = -1, layers;
    private int paletteUploaded;
    public final int[] biomeOX = new int[FarTerrain.MAX_RINGS], biomeOZ = new int[FarTerrain.MAX_RINGS];
    public final boolean[] biomeOk = new boolean[FarTerrain.MAX_RINGS];
    public final int[] treeOX = new int[TREE_RINGS], treeOZ = new int[TREE_RINGS], treeCount = new int[TREE_RINGS];
    /** Per tree ring: the first instance of each tile (and the end of the last), and each tile's box (min x, y, z, max x, y, z). */
    public final int[][] tileStart = new int[TREE_RINGS][];
    public final float[][] tileBounds = new float[TREE_RINGS][];
    private final int[] wantOX = new int[FarTerrain.MAX_RINGS], wantOZ = new int[FarTerrain.MAX_RINGS], wantCell = new int[FarTerrain.MAX_RINGS];

    /** Whether biome data can exist at all (integrated server running this dimension). */
    public boolean active() {
        return sampler != null;
    }

    /** Called each frame before drawing: binds to the current world, uploads finished work. */
    public void frame(final TerrainModel m, final ResourceKey<Level> dim, final int tex, final int rings) {
        if (m != model || dim != dimension || sampler == null) {
            final Sampler s = samplerFor(dim);
            if (s != sampler || m != model || dim != dimension) {
                reset();
                model = m;
                dimension = dim;
                sampler = s;
                scanner = s == null || m == null ? null : scannerFor(dim, s, m);
            }
        }
        if (sampler == null)
            return;
        ensureTextures(tex, rings);
        if (worker == null)
            startWorker();
        Result r;
        int uploads = 0;
        while (uploads < 2 && (r = done.poll()) != null) {
            upload(r);
            uploads++;
        }
        uploadPalette();
    }

    /** The far terrain moved ring {@code L}: compute biomes for its new placement. */
    public void request(final int L, final int ox, final int oz, final int cell) {
        if (sampler == null || L >= FarTerrain.MAX_RINGS || cell <= 0) // cell 0: the far terrain has not placed this ring yet
            return;
        if (wantOX[L] == ox && wantOZ[L] == oz && wantCell[L] == cell)
            return;
        wantOX[L] = ox;
        wantOZ[L] = oz;
        wantCell[L] = cell;
        synchronized (pending) {
            pending[L] = new Request(L, ox, oz, cell, texSize, stamp.get());
            pending.notifyAll();
        }
    }

    public static Sampler samplerFor(final ResourceKey<Level> dim) {
        try {
            final Minecraft mc = Minecraft.getInstance();
            final net.minecraft.server.MinecraftServer srv = mc.getSingleplayerServer();
            if (srv == null || dim == null)
                return null;
            final net.minecraft.server.level.ServerLevel lvl = srv.getLevel(dim);
            if (lvl == null)
                return null;

            final net.minecraft.world.level.biome.BiomeSource bs = lvl.getChunkSource().getGenerator().getBiomeSource();
            final net.minecraft.world.level.biome.Climate.Sampler cs = lvl.getChunkSource().randomState().sampler();
            return (x, y, z) -> bs.getNoiseBiome(x >> 2, y >> 2, z >> 2, cs);



        } catch (final RuntimeException e) {
            return null;
        }
    }

    private static FarStructures.Scanner scannerFor(final ResourceKey<Level> dim, final Sampler s, final TerrainModel m) {
        try {
            final net.minecraft.server.MinecraftServer srv = Minecraft.getInstance().getSingleplayerServer();
            final Object lvl = srv == null ? null : srv.getLevel(dim);
            return lvl == null ? null : FarStructures.scanner(lvl, s, m);
        } catch (final RuntimeException | LinkageError e) {
            TerraVasta.LOGGER.warn("[Terra Vasta] far structures unavailable: {}", e.toString());
            return null;
        }
    }

    private void reset() {
        stamp.incrementAndGet();
        synchronized (pending) {
            java.util.Arrays.fill(pending, null);
        }
        synchronized (grow) {
            java.util.Arrays.fill(grow, null);
        }
        done.clear();
        java.util.Arrays.fill(biomeOk, false);
        java.util.Arrays.fill(treeCount, 0);
        java.util.Arrays.fill(wantCell, 0);
        ids.clear();
        synchronized (looks) {
            looks.clear();
            plain.clear();
        }
        paletteUploaded = 0;
        BlockLook.clear();
    }

    private void startWorker() {
        stop = false;
        worker = new Thread(this::run, "Terra Vasta far biomes");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY + 1);
        worker.start();
        // on its own: the buildings of a continent nobody has been to yet can take a minute, the colours must not wait for them
        grower = new Thread(this::grow, "Terra Vasta far trees");
        grower.setDaemon(true);
        grower.setPriority(Thread.MIN_PRIORITY + 1);
        grower.start();
    }

    public void shutdown() {
        stop = true;
        synchronized (pending) {
            pending.notifyAll();
        }
        synchronized (grow) {
            grow.notifyAll();
        }
        worker = null;
        grower = null;
        reset();
        sampler = null;
        scanner = null;
        model = null;
        dimension = null;
    }

    private void run() {
        final Thread self = Thread.currentThread();
        while (!stop && worker == self) {
            Request req = null;
            synchronized (pending) {
                for (int L = 0; L < pending.length && req == null; L++)
                    if (pending[L] != null) {
                        req = pending[L];
                        pending[L] = null;
                    }
                if (req == null) {
                    try {
                        pending.wait(500);
                    } catch (final InterruptedException e) {
                        return;
                    }
                    continue;
                }
            }
            try {
                final Request q = req;
                final Result r = FarCpu.POOL.submit(() -> compute(q)).get();
                if (r != null && r.stamp == stamp.get())
                    done.add(r);
                else if (q.stamp == stamp.get())
                    wantCell[q.ring] = 0; // ask again
            } catch (final InterruptedException e) {
                return;
            } catch (final java.util.concurrent.ExecutionException | RuntimeException e) {
                wantCell[req.ring] = 0;
                TerraVasta.LOGGER.warn("[Terra Vasta] far biome sampling failed", e);
                try {
                    Thread.sleep(2000);
                } catch (final InterruptedException ie) {
                    return;
                }
            }
        }
    }

    private void grow() {
        final Thread self = Thread.currentThread();
        while (!stop && grower == self) {
            int ring = -1;
            Grid g = null;
            synchronized (grow) {
                for (int L = 0; L < grow.length && g == null; L++)
                    if (grow[L] != null) {
                        ring = L;
                        g = grow[L];
                        grow[L] = null;
                    }
                if (g == null) {
                    try {
                        grow.wait(500);
                    } catch (final InterruptedException e) {
                        return;
                    }
                    continue;
                }
            }
            try {
                final int L = ring;
                final Grid q = g;
                final Result r = FarCpu.POOL.submit(() -> plant(L, q)).get();
                if (r != null && r.stamp == stamp.get())
                    done.add(r);
            } catch (final InterruptedException e) {
                return;
            } catch (final java.util.concurrent.ExecutionException | RuntimeException e) {
                TerraVasta.LOGGER.warn("[Terra Vasta] placing far trees failed", e);
            }
        }
    }

    private int idOf(final Holder<Biome> biome, final int climate) {
        final Kind h = new Kind(biome, climate);
        final Integer known = ids.get(h);
        if (known != null)
            return known;
        synchronized (looks) {
            final Integer again = ids.get(h);
            if (again != null)
                return again;
            if (looks.size() >= MAX_BIOMES)
                return UNKNOWN;
            BiomeLook look;
            try {
                look = plain.get(biome);
                if (look == null)
                    plain.put(biome, look = BiomeLook.of(biome));
                if (climate >= 0)
                    look = look.in(GeoLook.grassOf(climate), GeoLook.foliageOf(climate), GeoLook.waterOf(climate));
            } catch (final RuntimeException e) {
                return UNKNOWN;
            }
            final int id = looks.size();
            looks.add(look);
            ids.put(h, id);
            return id;
        }
    }

    private BiomeLook look(final int id) {
        synchronized (looks) {
            return id < looks.size() ? looks.get(id) : null;
        }
    }

    private Result compute(final Request q) {
        final Sampler s = sampler;
        final TerrainModel m = model;
        if (s == null || m == null || q.tex <= 0)
            return null;
        final int tex = q.tex, cell = q.cell;
        final short[] out = new short[tex * tex];
        final float[] h = new float[tex * tex];
        final boolean[] bare = new boolean[tex * tex]; // ruined cities, farms, plots, roads and lakes: no trees drawn there
        final int sea = m.settings.seaLevel();
        final Grid prev = last[q.ring];
        final boolean reuse = prev != null && prev.cell == cell && prev.tex == tex && prev.stamp == q.stamp
            && (q.ox - prev.ox) % cell == 0 && (q.oz - prev.oz) % cell == 0;
        final int di = reuse ? (q.ox - prev.ox) / cell : 0, dj = reuse ? (q.oz - prev.oz) / cell : 0;
        java.util.stream.IntStream.range(0, tex).parallel().forEach(j -> {
            if (stop || q.stamp != stamp.get())
                return;
            for (int i = 0; i < tex; i++) {
                if (reuse) {
                    final int pi = i + di, pj = j + dj;
                    if (pi >= 0 && pj >= 0 && pi < tex && pj < tex) {
                        out[j * tex + i] = prev.ids[pj * tex + pi];
                        h[j * tex + i] = prev.h[pj * tex + pi];
                        bare[j * tex + i] = prev.bare[pj * tex + pi];
                        continue;
                    }
                }
                final int x = q.ox + i * cell + cell / 2, z = q.oz + j * cell + cell / 2;
                m.beginFar(cell); // the biome source reads columns too
                try {
                    final Column c = m.column(x, z);
                    h[j * tex + i] = c.height;
                    bare[j * tex + i] = c.city != 0 || c.farm != 0 || c.site != 0 || c.lakeLevel > c.height || cell <= 32 && Math.abs(m.farRoad(x, z, cell)) > 0.25f;
                    final int y = (int) Math.floor(Math.max(c.height, sea - 40));
                    final int r = hash(x, z, cell);
                    final dev.soulvoid.terravasta.core.terrain.Geo g = m.geo();
                    final int climate = g == null ? -1 : GeoLook.step(cell < 512 ? g.at(x, z) : g.of(c), (r & 1023) / 1024f, (r >>> 10 & 1023) / 1024f);
                    out[j * tex + i] = (short) idOf(s.at(x, y, z), climate);
                } finally {
                    m.endFar();
                }
            }
        });
        if (stop || q.stamp != stamp.get())
            return null;
        final Grid grid = new Grid(q.ox, q.oz, cell, tex, q.stamp, out, h, bare);
        last[q.ring] = grid;
        if (q.ring < TREE_RINGS)
            synchronized (grow) {
                if (q.stamp == stamp.get())
                    grow[q.ring] = grid;
                grow.notifyAll();
            }
        return new Result(q.ring, q.ox, q.oz, cell, tex, out, null, 0, null, null, q.stamp);
    }

    /** The trees and buildings of a ring whose biomes and heights are known. */
    private Result plant(final int ring, final Grid q) {
        final TerrainModel m = model;
        if (m == null || stop || q.stamp != stamp.get())
            return null;
        final int tex = q.tex, cell = q.cell, sea = m.settings.seaLevel();
        final short[] out = q.ids;
        final float[] h = q.h;
        final boolean[] bare = q.bare;
        final float[] trees;
        int count = 0;
        {
            final int cap = CAP_PER_CELL[ring];
            final boolean wantTrees = dev.soulvoid.terravasta.Config.LOD_TREES.get();
            trees = scratch;
            final int maxTrees = Math.min(TREE_CAP, (wantTrees ? (tex - 2) * (tex - 2) * cap : 0) + STRUCTURE_CAP);
            final FarStructures.Scanner sc = scanner;
            if (dev.soulvoid.terravasta.Config.LOD_STRUCTURES.get()) {
                final float[] tr = trees;
                final int[] n = {0};
                final int limit = Math.min(maxTrees, STRUCTURE_CAP);
                final FarStructures.Sink sink = (x, z, hw, hh, wall, roof, shape) -> {
                    if (n[0] >= limit || stop)
                        return false;
                    final Column at = m.column(x, z);
                    final float ht = at.height;
                    if (ht < sea + 0.5f || at.lakeLevel > ht)
                        return true;
                    final int o = n[0]++ * 8;
                    tr[o] = x - q.ox + 0.5f;
                    tr[o + 1] = (float) Math.floor(ht + 0.5) + 1f;
                    tr[o + 2] = z - q.oz + 0.5f;
                    tr[o + 3] = hw;
                    tr[o + 4] = wall;
                    tr[o + 5] = -1 - shape;
                    tr[o + 6] = hh;
                    tr[o + 7] = roof;
                    return true;
                };
                final int x0 = q.ox + cell, z0 = q.oz + cell, x1 = q.ox + (tex - 1) * cell, z1 = q.oz + (tex - 1) * cell;
                // the mod's own cities and farms first, every building as far out as the trees go (FarSample raises the
                // ground of a city beyond that), then vanilla's structures
                m.farBuildings(x0, z0, x1, z1, 0f, sink::building);
                if (sc != null)
                    sc.scan(x0, z0, x1, z1, sink);
                count = n[0];
            }
            if (wantTrees)
            outer:
            for (int j = 1; j < tex - 1; j++)
                for (int i = 1; i < tex - 1; i++) {
                    final int t = j * tex + i;
                    final int id = out[t] & 0xFFFF;
                    if (id == UNKNOWN)
                        continue;
                    final BiomeLook b = look(id);
                    if (b == null || b.perChunk <= 0.0)
                        continue;
                    if (bare[t])
                        continue;
                    final float ht = h[t];
                    if (ht < sea + 0.5f)
                        continue;
                    final float slope = Math.max(Math.abs(h[t + 1] - h[t - 1]), Math.abs(h[t + tex] - h[t - tex])) / (2f * cell);
                    if (slope > 1.4f)
                        continue;
                    final double expected = b.perChunk * cell * cell / 256.0;
                    final int wx = q.ox + i * cell, wz = q.oz + j * cell; // world min corner of this cell
                    final int hh = hash(wx, wz, cell);
                    int k = expected >= cap ? cap : (int) expected + ((hh & 1023) / 1024.0 < expected - Math.floor(expected) ? 1 : 0);
                    final float scale = (float) Math.max(1.0, expected / cap);
                    final float top = (float) Math.floor(ht + 0.5);
                    for (int n = 0; n < k; n++) {
                        if (count >= maxTrees)
                            break outer;
                        final int r = hash(wx + n * 7919, wz - n * 104729, cell + n);
                        final float u = 0.12f + 0.76f * ((r & 1023) / 1023f), v = 0.12f + 0.76f * (((r >>> 10) & 1023) / 1023f);
                        // tree kind by weight
                        double pick = ((r >>> 20) & 1023) / 1024.0 * b.perChunk;
                        int slot = 0;
                        for (; slot < b.trees.size() - 1; slot++) {
                            pick -= b.trees.get(slot).perChunk();
                            if (pick < 0)
                                break;
                        }
                        final int o = count * 8;
                        trees[o] = (i + u) * cell;
                        trees[o + 1] = top + 1f;
                        trees[o + 2] = (j + v) * cell;
                        trees[o + 3] = scale;
                        trees[o + 4] = id;
                        trees[o + 5] = slot;
                        trees[o + 6] = 0.8f + 0.4f * (((r >>> 5) & 255) / 255f);
                        trees[o + 7] = (r >>> 13) & 255;
                        count++;
                    }
                }
        }
        final int[] starts = new int[TILES * TILES + 1];
        final float[] bounds = new float[TILES * TILES * 6];
        return new Result(ring, q.ox, q.oz, cell, tex, null, tiles(trees, count, tex, cell, starts, bounds), count, starts, bounds, q.stamp);
    }

    /** Grower only: the instances of the ring being computed, before they are sorted into tiles. */
    private final float[] scratch = new float[TREE_CAP * 8];

    /** The instances sorted by tile; fills in where each tile starts and the box around everything in it. */
    private float[] tiles(final float[] in, final int count, final int tex, final int cell, final int[] starts, final float[] bounds) {
        final float side = (tex - 2) * (float) cell / TILES;
        final int[] tile = new int[count];
        for (int k = 0; k < count; k++) {
            final int tx = Math.max(0, Math.min(TILES - 1, (int) ((in[k * 8] - cell) / side)));
            final int tz = Math.max(0, Math.min(TILES - 1, (int) ((in[k * 8 + 2] - cell) / side)));
            tile[k] = tz * TILES + tx;
            starts[tile[k] + 1]++;
        }
        for (int t = 0; t < TILES * TILES; t++) {
            starts[t + 1] += starts[t];
            for (int a = 0; a < 3; a++) {
                bounds[t * 6 + a] = Float.MAX_VALUE;
                bounds[t * 6 + 3 + a] = -Float.MAX_VALUE;
            }
        }
        final int[] at = starts.clone();
        final float[] out = new float[count * 8];
        for (int k = 0; k < count; k++) {
            final int o = k * 8, b = tile[k] * 6;
            System.arraycopy(in, o, out, at[tile[k]]++ * 8, 8);
            // no smaller than what tree.vsh makes of it
            final float wide, high;
            if (in[o + 5] < -0.5f) {
                wide = in[o + 3] + 3f;
                high = in[o + 6] * 1.9f + in[o + 3] + 4f;
            } else {
                final BiomeLook look = look((int) in[o + 4]);
                wide = cell * 0.65f + 2f;
                high = look == null || look.trees.isEmpty() ? 64f : look.trees.get((int) in[o + 5]).height() * 2.1f + 3f;
            }
            bounds[b] = Math.min(bounds[b], in[o] - wide);
            bounds[b + 1] = Math.min(bounds[b + 1], in[o + 1] - 4f);
            bounds[b + 2] = Math.min(bounds[b + 2], in[o + 2] - wide);
            bounds[b + 3] = Math.max(bounds[b + 3], in[o] + wide);
            bounds[b + 4] = Math.max(bounds[b + 4], in[o + 1] + high);
            bounds[b + 5] = Math.max(bounds[b + 5], in[o + 2] + wide);
        }
        return out;
    }

    private static int hash(final int x, final int z, final int c) {
        int h = x * 0x27d4eb2d ^ z * 0x165667b1 ^ c * 0x9e3779b9;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        return h ^ (h >>> 16);
    }

    // ---------------------------------------------------------------- GL

    private void ensureTextures(final int tex, final int rings) {
        if (tex == texSize && rings == layers && biomeTex != 0)
            return;
        free();
        texSize = tex;
        layers = rings;
        biomeTex = GL11.glGenTextures();
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, biomeTex);
        GL12.glTexImage3D(GL30.GL_TEXTURE_2D_ARRAY, 0, GL30.GL_R16UI, tex, tex, rings, 0, GL30.GL_RED_INTEGER, GL11.GL_UNSIGNED_SHORT,
            (ByteBuffer) null);
        nearest(GL30.GL_TEXTURE_2D_ARRAY);
        treeTex = GL11.glGenTextures();
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, treeTex);
        GL12.glTexImage3D(GL30.GL_TEXTURE_2D_ARRAY, 0, GL30.GL_RGBA32F, TREE_W, TREE_H, TREE_RINGS, 0, GL11.GL_RGBA, GL11.GL_FLOAT,
            (ByteBuffer) null);
        nearest(GL30.GL_TEXTURE_2D_ARRAY);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, 0);
        paletteTex = GL11.glGenTextures();
        GlState.bindTexture(paletteTex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, MAX_BIOMES, ROWS, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
        nearest(GL11.GL_TEXTURE_2D);
        paletteUploaded = 0;
        java.util.Arrays.fill(biomeOk, false);
        java.util.Arrays.fill(treeCount, 0);
        java.util.Arrays.fill(wantCell, 0);
        synchronized (pending) {
            java.util.Arrays.fill(pending, null);
        }
        stamp.incrementAndGet();
        done.clear();
    }

    private static void nearest(final int target) {
        GL11.glTexParameteri(target, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(target, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(target, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(target, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    private void upload(final Result r) {
        if (r.tex != texSize || r.ring >= layers || r.stamp != stamp.get())
            return;
        if (r.ids != null)
            uploadIds(r);
        if (r.trees != null && r.ring < TREE_RINGS) {
            final int texels = r.count * 2;
            final int rows = (texels + TREE_W - 1) / TREE_W;
            if (rows > 0) {
                final FloatBuffer fb = MemoryUtil.memAllocFloat(rows * TREE_W * 4);
                try {
                    fb.put(r.trees, 0, r.count * 8);
                    while (fb.position() < rows * TREE_W * 4)
                        fb.put(0f);
                    fb.flip();
                    GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, treeTex);
                    GL12.glTexSubImage3D(GL30.GL_TEXTURE_2D_ARRAY, 0, 0, 0, r.ring, TREE_W, rows, 1, GL11.GL_RGBA, GL11.GL_FLOAT, fb);
                } finally {
                    MemoryUtil.memFree(fb);
                }
            }
            treeOX[r.ring] = r.ox;
            treeOZ[r.ring] = r.oz;
            treeCount[r.ring] = r.count;
            tileStart[r.ring] = r.starts;
            tileBounds[r.ring] = r.bounds;
        }
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, 0);
    }

    private void uploadIds(final Result r) {
        final ShortBuffer sb = MemoryUtil.memAllocShort(r.ids.length);
        try {
            sb.put(r.ids).flip();
            GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, biomeTex);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 2);
            GL12.glTexSubImage3D(GL30.GL_TEXTURE_2D_ARRAY, 0, 0, 0, r.ring, r.tex, r.tex, 1, GL30.GL_RED_INTEGER, GL11.GL_UNSIGNED_SHORT, sb);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        } finally {
            MemoryUtil.memFree(sb);
        }
        biomeOX[r.ring] = r.ox;
        biomeOZ[r.ring] = r.oz;
        biomeOk[r.ring] = true;
    }

    private void uploadPalette() {
        final List<BiomeLook> fresh;
        synchronized (looks) {
            if (paletteUploaded >= looks.size())
                return;
            fresh = new ArrayList<>(looks.subList(paletteUploaded, looks.size()));
        }
        final int first = paletteUploaded, n = fresh.size();
        final FloatBuffer fb = MemoryUtil.memAllocFloat(n * ROWS * 4);
        try {
            for (int row = 0; row < ROWS; row++)
                for (final BiomeLook b : fresh)
                    putRow(fb, b, row);
            fb.flip();
            GlState.bindTexture(paletteTex);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, first, 0, n, ROWS, GL11.GL_RGBA, GL11.GL_FLOAT, fb);
        } finally {
            MemoryUtil.memFree(fb);
        }
        paletteUploaded = first + n;
    }

    private static void putRow(final FloatBuffer fb, final BiomeLook b, final int row) {
        int rgb;
        float a;
        switch (row) {
            case 0 -> { rgb = BlockLook.color(b.top, true, b.grass, b.foliage); a = b.temperature; }
            case 1 -> { rgb = BlockLook.color(b.floor, true, b.grass, b.foliage); a = b.canopy(); }
            case 2 -> { rgb = b.water; a = b.precipitation ? 1f : 0f; }
            default -> {
                final int slot = (row - 3) / 2;
                final boolean leaves = ((row - 3) & 1) == 0;
                if (slot < b.trees.size()) {
                    final BiomeLook.Tree t = b.trees.get(slot);
                    rgb = leaves ? BlockLook.color(t.leaves(), true, b.grass, b.foliage) : BlockLook.color(t.log(), false, b.grass, b.foliage);
                    a = leaves ? t.height() : t.radius() + 100f * t.shape();
                    if (leaves && System.getenv("TV_GEO") != null)
                        dev.soulvoid.terravasta.TerraVasta.LOGGER.info("[TV auto] far tree {} {} {} foliage {} seen {}", b.key, t.leaves().getBlock(), t.shape(), Integer.toHexString(b.foliage), Integer.toHexString(rgb));
                } else {
                    rgb = 0x406020;
                    a = leaves ? 6f : 2f;
                }
            }
        }
        fb.put(((rgb >> 16) & 255) / 255f).put(((rgb >> 8) & 255) / 255f).put((rgb & 255) / 255f).put(a);
    }

    /** Uniforms for lod.vsh's biome lookup of ring L. */
    public void ringUniforms(final Program p, final int L, final double camX, final double camZ, final int biomeUnit, final int paletteUnit) {
        final boolean ok = sampler != null && L < layers && biomeOk[L];
        p.i("uBiomeOk", ok ? 1 : 0).i("uBiomes", biomeUnit).i("uPalette", paletteUnit);
        p.f2("uBiomeOrigin", (float) (biomeOX[L] - camX), (float) (biomeOZ[L] - camZ));
    }

    public void free() {
        if (biomeTex != 0) {
            GL11.glDeleteTextures(biomeTex);
            GL11.glDeleteTextures(treeTex);
            GL11.glDeleteTextures(paletteTex);
        }
        biomeTex = treeTex = paletteTex = 0;
        texSize = -1;
    }
}
