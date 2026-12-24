package dev.soulvoid.terravasta.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.client.gl.GlState;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * Which chunks Voxy has land of, whoever gave it to Voxy and in whichever session: where it has, the trees and buildings of
 * the far terrain are left out. Voxy's own coarsest level answers that cheaply: one of its sections there is 512 blocks
 * wide, with one voxel to a chunk. It is asked in the background, square by square, those round the player again and again.
 */
public final class VoxyLand {

    /** Chunks across the texture, squares of 32 chunks across it. */
    static final int CHUNKS = 2048;
    private static final int SQUARES = CHUNKS / 32, BLOCKS = 512, LEVEL = 4;
    /** Squares asked at a time, and how often. */
    private static final int BATCH = 128;
    private static final long EVERY = 250_000_000L, NEAR_AGAIN = 1_000_000_000L, AGAIN = 30_000_000_000L;
    /** How long Voxy may take to turn land it was just given into something to see. */
    private static final long GRACE = 4_000_000_000L;

    private static final class Square {
        int x, z;
        boolean used;
        long asked, since;
        final int[] shown = new int[32], seen = new int[32];
    }

    private record Found(int stamp, int x, int z, int[] rows) {}

    private final boolean on;
    private Method engineOf, renderSystem;
    private Field config, distance;
    private MethodHandle acquire, release, data, isAir;

    private final Square[] squares = new Square[SQUARES * SQUARES];
    private final ConcurrentLinkedQueue<Found> found = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile int stamp;
    private ClientLevel level;
    private int tex;
    private ByteBuffer buf;
    private long last;
    private float reach;
    private int chunks;

    /** Held while a section of Voxy's is in use: Voxy must not close its world meanwhile. */
    private static final Object USING = new Object();
    private static Object closed;

    /** Voxy closes this world: nothing is asked of it any more. */
    public static void closing(final Object engine) {
        synchronized (USING) {
            closed = engine;
        }
    }

    VoxyLand() {
        boolean ok = false;
        if (Compat.voxy())
            try {
                final MethodHandles.Lookup look = MethodHandles.lookup();
                final Class<?> engine = Class.forName("me.cortex.voxy.common.world.WorldEngine");
                final Class<?> section = Class.forName("me.cortex.voxy.common.world.WorldSection");
                engineOf = Class.forName("me.cortex.voxy.commonImpl.WorldIdentifier").getMethod("ofEngineNullable", Level.class);
                renderSystem = Class.forName("me.cortex.voxy.client.core.IGetVoxyRenderSystem").getMethod("getNullable");
                final Class<?> conf = Class.forName("me.cortex.voxy.client.config.VoxyConfig");
                config = conf.getField("CONFIG");
                distance = conf.getField("sectionRenderDistance");
                acquire = look.unreflect(engine.getMethod("acquireIfExists", int.class, int.class, int.class, int.class));
                release = look.unreflect(section.getMethod("release"));
                data = look.unreflect(section.getMethod("_unsafeGetRawDataArray"));
                isAir = look.unreflect(Class.forName("me.cortex.voxy.common.world.other.Mapper").getMethod("isAir", long.class));
                ok = true;
            } catch (final ReflectiveOperationException | RuntimeException | LinkageError e) {
                TerraVasta.LOGGER.warn("[Terra Vasta] this Voxy is not one it knows; far trees and buildings are drawn behind Voxy's too: {}", e.toString());
            }
        on = ok;
    }

    boolean on() {
        return on;
    }

    /** How far from the camera the texture counts, in blocks. */
    float reach() {
        return reach;
    }

    int texture() {
        return tex;
    }

    /** How many chunks are left to Voxy. */
    int chunks() {
        return chunks;
    }

    void update(final ClientLevel now, final TerrainModel model, final double camX, final double camZ) {
        if (!on)
            return;
        final long t = System.nanoTime();
        if (tex == 0) {
            tex = GL11.glGenTextures();
            buf = MemoryUtil.memAlloc(32 * 32);
            for (int i = 0; i < squares.length; i++)
                squares[i] = new Square();
            GlState.bindTexture(tex);
            final ByteBuffer none = MemoryUtil.memCalloc(CHUNKS * CHUNKS);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R8, CHUNKS, CHUNKS, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, none);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            MemoryUtil.memFree(none);
        } else if (now == level && t - last < EVERY)
            return;
        last = t;
        if (now != level) {
            level = now;
            stamp++;
            for (int i = 0; i < squares.length; i++)
                if (squares[i].used)
                    clear(squares[i]);
        }
        final Object engine;
        try {
            engine = renderSystem.invoke(null) == null ? null : engineOf.invoke(null, now);
            reach = engine == null ? 0f : Math.min((SQUARES / 2 - 1) * BLOCKS, distance.getFloat(config.get(null)) * BLOCKS);
        } catch (final ReflectiveOperationException | RuntimeException e) {
            TerraVasta.LOGGER.warn("[Terra Vasta] could not ask Voxy what it has", e);
            last = Long.MAX_VALUE / 2; // not again
            reach = 0f;
            return;
        }
        for (Found f; (f = found.poll()) != null;) {
            final Square q = at(f.x, f.z);
            if (f.stamp != stamp || !q.used || q.x != f.x || q.z != f.z)
                continue;
            for (int i = 0; i < 32; i++) {
                q.seen[i] |= f.rows[i];
                if (q.since == 0L && (q.seen[i] & ~q.shown[i]) != 0)
                    q.since = t;
            }
        }
        if (engine == null)
            return;
        // what is due, the nearest first
        final int cx = Math.floorDiv((int) Math.floor(camX), BLOCKS), cz = Math.floorDiv((int) Math.floor(camZ), BLOCKS);
        final int far = (int) (reach / BLOCKS) + 1;
        final List<int[]> ask = busy.get() ? null : new ArrayList<>(BATCH);
        for (int r = 0; r <= far; r++)
            for (int dz = -r; dz <= r; dz++)
                for (int dx = -r; dx <= r; dx += Math.abs(dz) == r || r == 0 ? 1 : 2 * r) {
                    final int x = cx + dx, z = cz + dz;
                    final Square q = at(x, z);
                    if (!q.used || q.x != x || q.z != z) {
                        if (q.used)
                            clear(q);
                        q.used = true;
                        q.x = x;
                        q.z = z;
                    }
                    if (q.since != 0L && t - q.since > GRACE)
                        show(q);
                    if (ask != null && ask.size() < BATCH && (q.asked == 0L || t - q.asked > (r <= 3 ? NEAR_AGAIN : AGAIN))) {
                        q.asked = t;
                        ask.add(new int[] {x, z});
                    }
                }
        if (ask != null && !ask.isEmpty() && busy.compareAndSet(false, true)) {
            final int s = stamp;
            FarCpu.POOL.execute(() -> {
                try {
                    ask(engine, model, ask, s);
                } finally {
                    busy.set(false);
                }
            });
        }
    }

    private Square at(final int x, final int z) {
        return squares[(z & SQUARES - 1) * SQUARES + (x & SQUARES - 1)];
    }

    private void clear(final Square q) {
        boolean any = false;
        for (int i = 0; i < 32; i++) {
            chunks -= Integer.bitCount(q.shown[i]);
            any |= q.shown[i] != 0;
            q.shown[i] = q.seen[i] = 0;
        }
        if (any)
            upload(q);
        q.used = false;
        q.asked = q.since = 0L;
    }

    private void show(final Square q) {
        for (int i = 0; i < 32; i++) {
            chunks += Integer.bitCount(q.seen[i]) - Integer.bitCount(q.shown[i]);
            q.shown[i] = q.seen[i];
        }
        q.since = 0L;
        upload(q);
    }

    private void upload(final Square q) {
        for (int i = 0; i < 1024; i++)
            buf.put(i, (byte) ((q.shown[i >> 5] >>> (i & 31) & 1) * 255));
        GlState.bindTexture(tex);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, (q.x & SQUARES - 1) * 32, (q.z & SQUARES - 1) * 32, 32, 32,
            GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, buf);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
    }

    private void ask(final Object engine, final TerrainModel m, final List<int[]> which, final int s) {
        m.beginFar(1024);
        try {
            for (final int[] q : which) {
                float low = Float.MAX_VALUE, high = m.settings.seaLevel();
                for (int i = 0; i < 25; i++) {
                    final float h = m.height(q[0] * BLOCKS + i % 5 * (BLOCKS / 4), q[1] * BLOCKS + i / 5 * (BLOCKS / 4));
                    low = Math.min(low, h);
                    high = Math.max(high, h);
                }
                final int[] rows = new int[32];
                boolean any = false;
                for (int y = Math.max(-8, Math.floorDiv((int) low - 32, BLOCKS)); y <= Math.min(7, Math.floorDiv((int) high + 32, BLOCKS)); y++)
                    synchronized (USING) {
                        if (s != stamp || engine == closed)
                            return;
                        final Object section = acquire.invoke(engine, LEVEL, q[0], y, q[1]);
                        if (section == null)
                            continue;
                        try {
                            final long[] voxels = (long[]) data.invoke(section);
                            for (int i = 0; i < voxels.length; i++)
                                if (voxels[i] != 0L && (rows[i >> 5 & 31] >>> (i & 31) & 1) == 0 && !(boolean) isAir.invoke(voxels[i])) {
                                    rows[i >> 5 & 31] |= 1 << (i & 31);
                                    any = true;
                                }
                        } finally {
                            release.invoke(section);
                        }
                    }
                if (any)
                    found.add(new Found(s, q[0], q[1], rows));
            }
        } catch (final Throwable e) {
            if (s == stamp)
                TerraVasta.LOGGER.debug("[Terra Vasta] could not ask Voxy what it has", e);
        } finally {
            m.endFar();
        }
    }
}
