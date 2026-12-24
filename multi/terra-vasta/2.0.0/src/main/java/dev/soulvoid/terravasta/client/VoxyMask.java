package dev.soulvoid.terravasta.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicReference;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import net.minecraft.client.multiplayer.ClientLevel;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.client.gl.GlState;
import dev.soulvoid.terravasta.client.gl.Program;

/**
 * Where Voxy draws the land that Voxy SeedGen has laid out: tiles of 128 x 128 blocks, as far as Voxy's render distance
 * goes. The far terrain leaves its trees and buildings out there. {@link VoxyLand} knows single chunks, but not as far.
 * Both mods are read by reflection; without them, or if a new version of them looks different, nothing is left out.
 */
public final class VoxyMask {

    /** Voxy only keeps blocks between -4096 and 4095: what stands higher stays the far terrain's. */
    static final float TOP = 4080f;
    private static final int SIZE = 512, TILE = 128;
    /** How long Voxy may take to turn a tile that was just laid out into something to see. */
    private static final long GRACE = 10_000_000_000L, EVERY = 500_000_000L;

    private final boolean on;
    /** The chunks Voxy has, from SeedGen or not. */
    final VoxyLand land = new VoxyLand();
    private Field running, writtenOf, dimensionOf;
    private Method holds, ring;
    private Object written; // SeedGen's list of the tiles it has laid out, for `level`
    private ClientLevel level;

    private int tex;
    private ByteBuffer buf;
    private final long[] tile = new long[SIZE * SIZE], since = new long[SIZE * SIZE];
    private long last;
    private float reach;
    private int drawn;

    VoxyMask() {
        boolean ok = false;
        if (Compat.voxy() && TerraVasta.platform().isModLoaded("voxyseedgen"))
            try {
                final Class<?> fill = Class.forName("mobius.voxyseedgen.voxy.SeedFill");
                running = open(fill, "RUNNING");
                writtenOf = open(fill, "written");
                dimensionOf = open(fill, "dimension");
                holds = writtenOf.getType().getDeclaredMethod("holds", int.class, int.class);
                holds.setAccessible(true);
                ring = Class.forName("mobius.voxyseedgen.voxy.RenderReach").getDeclaredMethod("voxyRingBlocks");
                ring.setAccessible(true);
                ok = running.get(null) instanceof AtomicReference;
            } catch (final ReflectiveOperationException | RuntimeException | LinkageError e) {
                TerraVasta.LOGGER.warn("[Terra Vasta] this Voxy SeedGen is not one it knows; the far terrain stays behind Voxy's: {}", e.toString());
            }
        on = ok;
    }

    private static Field open(final Class<?> c, final String name) throws NoSuchFieldException {
        final Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /** Whether the shaders need to look at the mask at all. */
    boolean on() {
        return on || land.on();
    }

    int drawn() {
        return drawn;
    }

    float reach() {
        return reach;
    }

    void update(final ClientLevel now, final double camX, final double camZ) {
        if (!on)
            return;
        if (tex == 0) {
            buf = MemoryUtil.memCalloc(SIZE * SIZE);
            tex = GL11.glGenTextures();
            GlState.bindTexture(tex);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R8, SIZE, SIZE, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, buf);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        }
        final long t = System.nanoTime();
        if (now == level && t - last < EVERY)
            return;
        last = t;
        if (now != level) {
            level = now;
            written = null;
            java.util.Arrays.fill(since, 0L);
        }
        boolean changed = false;
        int n = 0;
        try {
            final Object fill = ((AtomicReference<?>) running.get(null)).get();
            if (fill != null) { // stays what it was when SeedGen has finished
                final Object w = now.dimension().equals(dimensionOf.get(fill)) ? writtenOf.get(fill) : null;
                if (w != written)
                    java.util.Arrays.fill(since, 0L);
                written = w;
            }
            reach = written == null ? 0f : (float) Math.min((SIZE / 2 - 2) * TILE, ((Number) ring.invoke(null)).doubleValue() - 2 * TILE);
            final int cx = Math.floorDiv((int) Math.floor(camX), TILE), cz = Math.floorDiv((int) Math.floor(camZ), TILE);
            final int r = reach <= 0f ? -1 : (int) (reach / TILE) + 1;
            for (int z = cz - SIZE / 2; z < cz + SIZE / 2; z++)
                for (int x = cx - SIZE / 2; x < cx + SIZE / 2; x++) {
                    final int i = (z & SIZE - 1) * SIZE + (x & SIZE - 1);
                    final long key = (long) x << 32 | z & 0xFFFFFFFFL;
                    if (tile[i] != key) {
                        tile[i] = key;
                        since[i] = 0L;
                    }
                    byte v = 0;
                    if (Math.abs(x - cx) <= r && Math.abs(z - cz) <= r) {
                        if (since[i] == 0L && (Boolean) holds.invoke(written, x, z))
                            since[i] = t;
                        if (since[i] != 0L && t - since[i] >= GRACE) {
                            v = (byte) 255;
                            n++;
                        }
                    }
                    if (buf.get(i) != v) {
                        buf.put(i, v);
                        changed = true;
                    }
                }
        } catch (final ReflectiveOperationException | RuntimeException e) {
            TerraVasta.LOGGER.warn("[Terra Vasta] could not ask Voxy SeedGen what it has laid out", e);
            last = Long.MAX_VALUE / 2; // not again
            reach = 0f;
        }
        drawn = n;
        if (changed) {
            GlState.bindTexture(tex);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, SIZE, SIZE, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, buf);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        }
    }

    /** For lod.fsh (its VOXY variant); the mask's texture goes on unit 10. */
    void uniforms(final Program p, final double camX, final double camZ) {
        if (!on())
            return;
        final double span = SIZE * TILE;
        p.i("uVoxy", 10).i("uVoxyChunks", 11).f2("uVoxyCam", (float) (camX - Math.floor(camX / span) * span), (float) (camZ - Math.floor(camZ / span) * span))
            .f3("uVoxyReach", reach, land.reach(), TOP);
    }

    int texture() {
        return tex;
    }
}
