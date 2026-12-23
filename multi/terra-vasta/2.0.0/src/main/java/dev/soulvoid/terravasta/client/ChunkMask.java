package dev.soulvoid.terravasta.client;

import java.nio.ByteBuffer;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;

import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Which chunks around the camera vanilla is actually drawing (loaded on the client and the section at the surface
 * built). The far terrain skips exactly those chunks and fills everything else, so there is never a hole between
 * vanilla terrain and the far terrain: not behind you after chunks unload, not ahead while they are still loading.
 */
public final class ChunkMask {

    public static final int SIZE = 128;
    private int tex;
    private final ByteBuffer buf = MemoryUtil.memAlloc(SIZE * SIZE);
    public int originCX, originCZ; // chunk at texel 0
    private int frame;

    public int texture() {
        return tex;
    }

    public void update(final Minecraft mc, final ClientLevel level, final double camX, final double camZ) {
        if (tex == 0) {
            tex = GL11.glGenTextures();
            dev.soulvoid.terravasta.client.gl.GlState.bindTexture(tex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R8, SIZE, SIZE, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            frame = 0;
        }
        final int ccx = (int) Math.floor(camX) >> 4, ccz = (int) Math.floor(camZ) >> 4;
        final boolean moved = ccx - SIZE / 2 != originCX || ccz - SIZE / 2 != originCZ;
        if (!moved && (frame++ & 3) != 0)
            return;
        originCX = ccx - SIZE / 2;
        originCZ = ccz - SIZE / 2;
        final int r = Math.min(SIZE / 2 - 2, mc.options.getEffectiveRenderDistance() + 2);
        final double reach = mc.options.getEffectiveRenderDistance() * 16 - 2;
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < SIZE * SIZE; i++)
            buf.put(i, (byte) 0);
        for (int dz = -r; dz <= r; dz++)
            for (int dx = -r; dx <= r; dx++) {
                final int cx = ccx + dx, cz = ccz + dz;
                // Sodium leaves out what is built but further off than the render distance (nearest side): so must the mask
                final double nx = Math.max(0, Math.max(cx * 16 - camX, camX - cx * 16 - 16)), nz = Math.max(0, Math.max(cz * 16 - camZ, camZ - cz * 16 - 16));
                if (nx * nx + nz * nz >= reach * reach)
                    continue;
                final LevelChunk c = (LevelChunk) level.getChunk(cx, cz, dev.soulvoid.terravasta.Mc.FULL, false);
                if (c == null || c.isEmpty())
                    continue;
                final int y = c.getHeight(Heightmap.Types.WORLD_SURFACE, 8, 8);
                p.set(cx * 16 + 8, Math.max(level.getMinBuildHeight(), y), cz * 16 + 8);





                if (mc.levelRenderer.isSectionCompiled(p))



                    buf.put((dz + SIZE / 2) * SIZE + dx + SIZE / 2, (byte) 255);
            }
        if (level.getChunk(ccx, ccz, dev.soulvoid.terravasta.Mc.FULL, false) != null)
            connected(r);
        dev.soulvoid.terravasta.client.gl.GlState.bindTexture(tex);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, SIZE, SIZE, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, buf);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
    }

    private final int[] queue = new int[SIZE * SIZE];

    /**
     * Keeps only the chunks that hang together with the one the camera is in. The chunk renderer finds what to draw by
     * walking from there through chunks that are built, so one that stands alone while the land round it still loads is
     * not drawn: with the far terrain left out as well there was a square pit.
     */
    private void connected(final int r) {
        final byte reached = 1;
        final int mid = SIZE / 2 * SIZE + SIZE / 2;
        int head = 0, tail = 0;
        if (buf.get(mid) != 0) {
            buf.put(mid, reached);
            queue[tail++] = mid;
        }
        while (head < tail) {
            final int at = queue[head++];
            // r is at most SIZE / 2 - 2, so what is set never touches the edge
            for (final int step : STEPS)
                if (buf.get(at + step) == (byte) 255) {
                    buf.put(at + step, reached);
                    queue[tail++] = at + step;
                }
        }
        for (int dz = -r; dz <= r; dz++)
            for (int dx = -r; dx <= r; dx++) {
                final int at = (dz + SIZE / 2) * SIZE + dx + SIZE / 2;
                buf.put(at, buf.get(at) == reached ? (byte) 255 : 0);
            }
    }

    private static final int[] STEPS = {1, -1, SIZE, -SIZE};

    public void free() {
        if (tex != 0)
            GL11.glDeleteTextures(tex);
        tex = 0;
    }
}
