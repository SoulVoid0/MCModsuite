package dev.soulvoid.terravasta.net;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.resources.ResourceLocation;

/**
 * What the client knows about player builds in its dimension (FarBuildsPayload), for the far terrain. Plain data,
 * safe to load on servers. Main thread only.
 */
public final class TvClientBuilds {

    private static ResourceLocation dimension;
    private static int minY;
    /** chunk (x << 32 | z) -> (local position, block state id) pairs */
    private static Long2ObjectOpenHashMap<int[]> chunks = new Long2ObjectOpenHashMap<>();
    private static Long2ObjectOpenHashMap<int[]> incoming;
    private static int version;

    public static void accept(final FarBuildsPayload p) {
        if (p.first() || incoming == null || !p.dimension().equals(dimension)) {
            incoming = new Long2ObjectOpenHashMap<>();
            dimension = p.dimension();
        }
        minY = p.minY();
        final Long2ObjectOpenHashMap<int[]> into = incoming;
        p.chunks((cx, cz, blocks) -> into.put(((long) cx << 32) | (cz & 0xffffffffL), blocks));
        if (p.last()) {
            chunks = incoming;
            incoming = null;
            version++;
        }
    }

    public static void clear() {
        dimension = null;
        chunks = new Long2ObjectOpenHashMap<>();
        incoming = null;
        version++;
    }

    /** Built blocks per chunk in the given dimension (empty when none are known). */
    public static Long2ObjectOpenHashMap<int[]> chunks(final ResourceLocation dim) {
        return dim.equals(dimension) ? chunks : new Long2ObjectOpenHashMap<>();
    }

    public static int minY() {
        return minY;
    }

    /** Changes whenever a new record arrives. */
    public static int version() {
        return version;
    }

    public static int blockCount(final ResourceLocation dim) {
        int n = 0;
        for (final int[] a : chunks(dim).values())
            n += a.length / 2;
        return n;
    }

    private TvClientBuilds() {}
}
