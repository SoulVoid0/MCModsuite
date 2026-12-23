package dev.soulvoid.terravasta.worldgen;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import dev.soulvoid.terravasta.core.Course;
import dev.soulvoid.terravasta.mixin.ChunkTaskSorterAccessor;
import dev.soulvoid.terravasta.mixin.DistanceManagerAccessor;

/**
 * Where the players of a level are going and how fast. Minecraft builds the chunks round a player ring by ring, the ones
 * behind as soon as the ones ahead. From here the queue takes the chunk with the lowest {@link #cost}: the faster a player
 * moves, the more the land ahead goes first and the longer the sides and the back wait. Standing still it is Minecraft's
 * own order. Written by the server thread, read by the chunk queue's.
 */
public final class Heading {

    /** A chunk queue that can go by a heading. */
    public interface Queue {
        void terravasta$heading(Heading heading);
    }

    private static final Course[] NONE = {};
    private static final boolean OFF = System.getenv("TV_NO_HEADING") != null; // to compare with Minecraft's own order
    private static final Map<ServerLevel, Heading> LEVELS = new WeakHashMap<>();

    private static final class Track {
        double x, z, vx, vz;
        long seen;
        Course course;
    }

    private final Map<UUID, Track> tracks = new HashMap<>();
    private volatile Course[] courses = NONE;

    /** Follows the players of a Terra Vasta level; every server tick. */
    public static void tick(final ServerLevel level) {
        Heading h = LEVELS.get(level);
        if (h == null) {
            if (TerraWorlds.model(level) == null)
                return;
            LEVELS.put(level, h = new Heading());
            if (((Object) level.getChunkSource().chunkMap.getDistanceManager()) instanceof DistanceManagerAccessor dm
                && ((Object) dm.terravasta$throttler()) instanceof ChunkTaskSorterAccessor sorter)
                for (final Object q : sorter.terravasta$queues().values())
                    if (q instanceof Queue queue)
                        queue.terravasta$heading(h);
        }
        h.follow(level);
    }

    private void follow(final ServerLevel level) {
        final long now = level.getServer().getTickCount();
        final Course[] next = new Course[level.players().size()];
        int n = 0;
        boolean moving = false;
        for (final ServerPlayer p : level.players()) {
            final Track t = tracks.computeIfAbsent(p.getUUID(), id -> new Track());
            final Course c = step(t, p.getX(), p.getZ(), now, Math.min(p.requestedViewDistance(), level.getServer().getPlayerList().getViewDistance()));
            moving |= c.weight() > 0;
            if (!p.isSpectator() || level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_SPECTATORSGENERATECHUNKS))
                next[n++] = c;
        }
        tracks.values().removeIf(t -> t.seen != now);
        courses = moving && !OFF ? java.util.Arrays.copyOf(next, n) : NONE;
    }

    private static Course step(final Track t, final double x, final double z, final long now, final int view) {
        final double mx = (x - t.x) * 20, mz = (z - t.z) * 20; // blocks a second
        if (t.seen != now - 1 || mx * mx + mz * mz > 400 * 400) // new here, or teleported
            t.vx = t.vz = 0;
        else {
            t.vx += (mx - t.vx) * 0.08;
            t.vz += (mz - t.vz) * 0.08;
        }
        t.x = x;
        t.z = z;
        t.seen = now;
        return t.course = Course.of(x, z, t.vx, t.vz, view);
    }

    public boolean moving() {
        return courses.length > 0;
    }

    /** What building this chunk now is worth waiting for: the queue takes the lowest. */
    public double cost(final long chunk) {
        return Course.cost(courses, ChunkPos.getX(chunk) + 0.5, ChunkPos.getZ(chunk) + 0.5);
    }

    /** The chunk to send land round of first: a little ahead of a player on the move. */
    public static ChunkPos ahead(final ServerPlayer player, final ChunkPos at) {
        final Heading h = OFF ? null : LEVELS.get(player.serverLevel());
        final Track t = h == null ? null : h.tracks.get(player.getUUID());
        return t == null || t.course == null || t.course.lead() < 1 ? at : new ChunkPos((int) Math.floor(t.course.x()), (int) Math.floor(t.course.z()));
    }
}
