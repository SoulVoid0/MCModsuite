package dev.soulvoid.terravasta.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import dev.soulvoid.terravasta.client.gl.GlState;
import dev.soulvoid.terravasta.client.gl.Program;
import dev.soulvoid.terravasta.net.TvClientBuilds;

/**
 * What players have built (TvClientBuilds), drawn in the far terrain as real blocks: one cube per block up close,
 * 2 / 4 / 8 block cubes further out, always finer than the terrain around it. Hidden faces between built blocks are
 * left out. Grouped in 256 x 256 block regions, each an instanced draw. Render thread only.
 */
public final class FarBuilds {

    private static final int REGION_SHIFT = 8; // 256 blocks
    private static final int LEVELS = 4;       // cube sizes 1, 2, 4, 8
    private static final int BUILDS_PER_FRAME = 6;
    private static final int GRASS = 0x79C05A, FOLIAGE = 0x59AE30;

    /** One region at one cube size: its instances on the GPU (built when first needed). */
    private static final class Mesh {
        int vao, vbo, count = -1;
    }

    /** One region: the built blocks in it, and a mesh per cube size. */
    private static final class Region {
        final int rx, rz;
        final Long2ObjectOpenHashMap<int[]> chunks = new Long2ObjectOpenHashMap<>();
        final Mesh[] meshes = new Mesh[LEVELS];

        Region(final int rx, final int rz) {
            this.rx = rx;
            this.rz = rz;
        }
    }

    private final Long2ObjectOpenHashMap<Region> regions = new Long2ObjectOpenHashMap<>();
    private ResourceLocation dim;
    private int version = -1, minY;
    private int drawnLast;

    /** Instances drawn last frame (diagnostics). */
    public int drawnLast() {
        return drawnLast;
    }

    private void sync(final ResourceLocation level) {
        if (level.equals(dim) && version == TvClientBuilds.version())
            return;
        free();
        dim = level;
        version = TvClientBuilds.version();
        minY = TvClientBuilds.minY();
        for (final Long2ObjectMap.Entry<int[]> e : TvClientBuilds.chunks(level).long2ObjectEntrySet()) {
            final int cx = (int) (e.getLongKey() >> 32), cz = (int) e.getLongKey();
            final int rx = cx >> (REGION_SHIFT - 4), rz = cz >> (REGION_SHIFT - 4);
            regions.computeIfAbsent(((long) rx << 32) | (rz & 0xffffffffL), k -> new Region(rx, rz)).chunks.put(e.getLongKey(), e.getValue());
        }
    }

    /**
     * Draws the builds. The program (builds.vsh) is in use with the frame uniforms set. Regions inside vanilla's
     * render distance are skipped; the shader also hides blocks in chunks vanilla draws.
     */
    public void draw(final Program p, final ResourceLocation level, final double camX, final double camY, final double camZ,
                     final int renderDistanceChunks, final int maxDistance, final org.joml.FrustumIntersection view) {
        sync(level);
        drawnLast = 0;
        if (regions.isEmpty())
            return;
        int built = 0;
        final int ccx = (int) Math.floor(camX) >> 4, ccz = (int) Math.floor(camZ) >> 4;
        for (final Region r : regions.values()) {
            final int x0 = r.rx << REGION_SHIFT, z0 = r.rz << REGION_SHIFT, size = 1 << REGION_SHIFT;
            // fully inside what vanilla draws: nothing to add
            if ((x0 >> 4) > ccx - renderDistanceChunks + 1 && ((x0 + size) >> 4) < ccx + renderDistanceChunks - 1
                && (z0 >> 4) > ccz - renderDistanceChunks + 1 && ((z0 + size) >> 4) < ccz + renderDistanceChunks - 1)
                continue;
            final double dx = Math.max(0, Math.max(x0 - camX, camX - (x0 + size)));
            final double dz = Math.max(0, Math.max(z0 - camZ, camZ - (z0 + size)));
            final double d = Math.sqrt(dx * dx + dz * dz);
            if (d > maxDistance || !view.testAab((float) (x0 - camX), (float) (minY - camY), (float) (z0 - camZ),
                (float) (x0 + size - camX), 40_000f, (float) (z0 + size - camZ)))
                continue;
            final int lvl = d < 1024 ? 0 : d < 3072 ? 1 : d < 8192 ? 2 : 3;
            Mesh m = r.meshes[lvl];
            if (m == null) {
                if (built >= BUILDS_PER_FRAME) {
                    // not built yet: use any coarser one that is, else wait a frame
                    for (int l = lvl + 1; l < LEVELS && m == null; l++)
                        if (r.meshes[l] != null)
                            m = r.meshes[l];
                    if (m == null)
                        continue;
                } else {
                    m = build(r, lvl);
                    r.meshes[lvl] = m;
                    built++;
                }
            }
            if (m.count <= 0)
                continue;
            final int scale = 1 << java.util.Arrays.asList(r.meshes).indexOf(m);
            p.f3("uOrigin", (float) (x0 - camX), (float) (minY - camY), (float) (z0 - camZ)).f("uScale", scale);
            GlState.bindVao(m.vao);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 36, m.count);
            drawnLast += m.count;
        }
        dev.soulvoid.terravasta.client.gl.Gl.bindEmptyVao(); // the water pass after this draws attribute-less
    }

    /** Instances of a region at cube size 1 << lvl: x, y, z in cubes; top colour | face mask << 24; side colour. */
    private Mesh build(final Region r, final int lvl) {
        // cells: (x, y, z) in cubes of this size -> block state id (the highest block in the cell wins)
        final Long2IntOpenHashMap cells = new Long2IntOpenHashMap();
        final Long2IntOpenHashMap cellY = new Long2IntOpenHashMap();
        for (final Long2ObjectMap.Entry<int[]> e : r.chunks.long2ObjectEntrySet()) {
            final int cx = (int) (e.getLongKey() >> 32), cz = (int) e.getLongKey();
            final int ox = (cx << 4) - (r.rx << REGION_SHIFT), oz = (cz << 4) - (r.rz << REGION_SHIFT);
            final int[] a = e.getValue();
            for (int i = 0; i + 1 < a.length; i += 2) {
                final int l = a[i];
                final int x = ox + (l & 15), z = oz + (l >> 4 & 15), y = l >>> 8;
                final long k = cell(x >> lvl, y >> lvl, z >> lvl);
                final int prev = cellY.getOrDefault(k, -1);
                if (y >= prev) {
                    cellY.put(k, y);
                    cells.put(k, a[i + 1]);
                }
            }
        }
        final ByteBuffer buf = ByteBuffer.allocateDirect(cells.size() * 20).order(ByteOrder.nativeOrder());
        int n = 0;
        for (final Long2IntOpenHashMap.Entry e : cells.long2IntEntrySet()) {
            final long k = e.getLongKey();
            final int x = (int) (k >> 40 & 0xFFFFF), y = (int) (k >> 20 & 0xFFFFF), z = (int) (k & 0xFFFFF);
            int mask = 0;
            if (!cells.containsKey(cell(x, y + 1, z))) mask |= 1;
            if (!cells.containsKey(cell(x, y - 1, z))) mask |= 2;
            if (!cells.containsKey(cell(x + 1, y, z))) mask |= 4;
            if (!cells.containsKey(cell(x - 1, y, z))) mask |= 8;
            if (!cells.containsKey(cell(x, y, z + 1))) mask |= 16;
            if (!cells.containsKey(cell(x, y, z - 1))) mask |= 32;
            if (mask == 0)
                continue;
            final BlockState s = Block.stateById(e.getIntValue());
            int top, side;
            try {
                top = BlockLook.color(s, true, GRASS, FOLIAGE);
                side = BlockLook.color(s, false, GRASS, FOLIAGE);
            } catch (final RuntimeException ex) {
                top = side = 0x8A8A86;
            }
            buf.putInt(x).putInt(y).putInt(z).putInt((top & 0xFFFFFF) | mask << 24).putInt(side & 0xFFFFFF);
            n++;
        }
        buf.flip();
        final Mesh m = new Mesh();
        m.count = n;
        if (n == 0)
            return m;
        m.vao = GlState.genVao();
        GlState.bindVao(m.vao);
        m.vbo = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, m.vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, buf, GL15.GL_STATIC_DRAW);
        GL20.glEnableVertexAttribArray(0);
        GL30.glVertexAttribIPointer(0, 3, GL11.GL_INT, 20, 0L);
        GL33.glVertexAttribDivisor(0, 1);
        GL20.glEnableVertexAttribArray(1);
        GL30.glVertexAttribIPointer(1, 2, GL11.GL_UNSIGNED_INT, 20, 12L);
        GL33.glVertexAttribDivisor(1, 1);
        GlState.bindVao(0);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        return m;
    }

    /** Packs a cell (each coordinate 0 .. 2^20, relative to the region and the world bottom). */
    private static long cell(final int x, final int y, final int z) {
        return ((long) (x & 0xFFFFF) << 40) | ((long) (y & 0xFFFFF) << 20) | (z & 0xFFFFF);
    }

    public void free() {
        for (final Region r : regions.values())
            for (final Mesh m : r.meshes)
                if (m != null && m.count > 0) {
                    GL15.glDeleteBuffers(m.vbo);
                    GL30.glDeleteVertexArrays(m.vao);
                }
        regions.clear();
        dim = null;
        version = -1;
    }
}
