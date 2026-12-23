package dev.soulvoid.terravasta.core.terrain;

import java.util.Arrays;

/**
 * The big lakes of a continent. Each is flooded over the real ground: from a hollow of the river network the water rises
 * cell by cell, lowest ground first, until it finds the way out; that height is its level, and what it filled is the lake.
 * So a lake always lies inside a rim at least as high as its water. Ground is known every {@link #STEP} blocks; dips in the
 * rim between two such points are closed by a low natural bank ({@link #shape}). Built once, then immutable and thread safe.
 */
final class LakeNet {

    /** Distance between the ground samples of a lake, and the size of its squares. */
    static final int STEP = 96;
    /** Squares outside a lake its bank can reach. */
    private static final int NEAR = 2;
    /** A tile is 8 x 8 squares: one bit each in a long. */
    private static final int TILE = 8 * STEP;
    private static final int MOST = 9_000;

    /** A flooded hollow: its level and the grid points under water ({@code x, z} pairs in units of {@link #STEP}). */
    record Pool(float level, int[] points) {}

    // open addressing table of tiles; a tile several lakes touch has several entries
    private long[] keys = new long[1024];
    private int[] ids = new int[1024];
    private long[] wet = new long[1024], near = new long[1024];
    private int used;
    /** Level per lake; NaN once dropped. */
    final float[] level;
    int count;

    LakeNet(final int most) {
        level = new float[most];
        Arrays.fill(ids, -1);
    }

    /** Scratch of {@link #flood} for one thread. */
    static final class Flood {
        float[] g, key;
        int[] idx, popped;
        byte[] state;
        int size;
        /** What the last {@link #rise} found: the level (NaN for no lake) and its lowest point. */
        float level;
        int start;
        /** The flood over the coarse grid, and whether this one relied on it. */
        Flood coarse;
        boolean guessed;

        void push(final int i, final float k) {
            int c = size++;
            while (c > 0) {
                final int p = (c - 1) >> 1;
                if (key[p] <= k)
                    break;
                idx[c] = idx[p];
                key[c] = key[p];
                c = p;
            }
            idx[c] = i;
            key[c] = k;
        }

        int pop() {
            final int top = idx[0], li = idx[--size];
            final float lk = key[size];
            int c = 0;
            while (true) {
                int ch = 2 * c + 1;
                if (ch >= size)
                    break;
                if (ch + 1 < size && key[ch + 1] < key[ch])
                    ch++;
                if (key[ch] >= lk)
                    break;
                idx[c] = idx[ch];
                key[c] = key[ch];
                c = ch;
            }
            idx[c] = li;
            key[c] = lk;
            return top;
        }
    }

    /**
     * Floods the hollow at or below (x, z), staying within {@code reach} blocks of it and at most {@code highest} high;
     * null if the water runs off without filling anything {@code deep} blocks deep.
     */
    static Pool flood(final Flood f, final RiverNet.Ground ground, final float x, final float z, final float reach, final float highest, final float deep, final int sea) {
        final int rc = (int) (reach / STEP) / COARSE, r = rc * COARSE, n = 2 * r + 1, ox = Math.round(x / STEP) - r, oz = Math.round(z / STEP) - r;
        // The ground is slow to ask for. A look at every third point tells whether water stays here at all, and which
        // points lie well inside the lake: only its shore and its way out need the fine grid.
        if (f.coarse == null)
            f.coarse = new Flood();
        final Flood c = f.coarse;
        rise(c, ground, null, ox, oz, rc, COARSE * STEP, rc * (2 * rc + 1) + rc, highest, 0.75f * deep, sea);
        if (c.level != c.level)
            return null;
        final int nc = 2 * rc + 1, from = (c.start / nc * n + c.start % nc) * COARSE;
        fill(c, nc);
        rise(f, ground, c, ox, oz, r, STEP, from, highest, deep, sea);
        if (f.guessed && !(f.level >= c.level - 0.5f * INSIDE)) // not the lake it looked like
            rise(f, ground, null, ox, oz, r, STEP, from, highest, deep, sea);
        if (f.level != f.level)
            return null;
        final int to = fill(f, n);
        final int[] pts = new int[2 * to];
        for (int i = 0; i < to; i++) {
            pts[2 * i] = ox + f.popped[i] % n;
            pts[2 * i + 1] = oz + f.popped[i] / n;
        }
        return new Pool(f.level, pts);
    }

    private static final int COARSE = 3;
    /** How far below the coarse level all four coarse points round a fine one must lie for it to count as open water. */
    private static final float INSIDE = 12f;

    /** The ground at a point of the fine grid; between coarse points that lie well under water no more than a guess. */
    private static float ground(final Flood f, final RiverNet.Ground ground, final Flood coarse, final int gx, final int gz, final int ox, final int oz, final int nc, final int step) {
        if (coarse != null) {
            final int qx = gx / COARSE, qz = gz / COARSE, ax = gx - qx * COARSE, az = gz - qz * COARSE, q = qz * nc + qx;
            if (ax == 0 && az == 0) {
                if (coarse.state[q] != 0)
                    return coarse.g[q];
            } else if (qx + 1 < nc && qz + 1 < nc && coarse.state[q] == 2 && coarse.state[q + 1] == 2 && coarse.state[q + nc] == 2 && coarse.state[q + nc + 1] == 2) {
                final float a = coarse.g[q], b = coarse.g[q + 1], c = coarse.g[q + nc], d = coarse.g[q + nc + 1];
                if (Math.max(Math.max(a, b), Math.max(c, d)) < coarse.level - INSIDE) {
                    f.guessed = true;
                    final float u = ax / (float) COARSE, v = az / (float) COARSE;
                    return (a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v;
                }
            }
        }
        return ground.height(ox * STEP + gx * step, oz * STEP + gz * step);
    }

    /** Lets the water rise from point {@code start} of a grid of 2r + 1 points a side, {@code step} blocks apart, that starts at (ox, oz) * STEP. */
    private static void rise(final Flood f, final RiverNet.Ground ground, final Flood coarse, final int ox, final int oz, final int r, final int step, final int from, final float highest, final float deep, final int sea) {
        final int n = 2 * r + 1, nc = 2 * (r / COARSE) + 1, most = step == STEP ? MOST : MOST / (COARSE * COARSE);
        f.guessed = false;
        f.level = Float.NaN;
        if (f.g == null || f.g.length < n * n) {
            f.g = new float[n * n];
            f.key = new float[n * n];
            f.idx = new int[n * n];
            f.popped = new int[n * n];
            f.state = new byte[n * n];
        }
        Arrays.fill(f.state, 0, n * n, (byte) 0);
        f.size = 0;
        int start = from, pops = 0;
        f.g[start] = ground(f, ground, coarse, start % n, start / n, ox, oz, nc, step);
        f.state[start] = 1;
        f.push(start, f.g[start]);
        float top = -Float.MAX_VALUE, low = Float.MAX_VALUE;
        while (f.size > 0) {
            final int c = f.pop();
            final float g = f.g[c];
            if (g < low) {
                // lower ground than any so far: the way out of a real hollow, or just further down the slope
                if (top - low >= deep)
                    break;
                low = top = g;
                start = c;
            }
            if (g >= highest) {
                top = highest;
                break;
            }
            top = Math.max(top, g);
            final int cx = c % n, cz = c / n;
            if (g <= sea || pops >= most || (cx - r) * (cx - r) + (cz - r) * (cz - r) >= (r - 1) * (r - 1))
                break; // the sea, or too far: what lies below the highest ground met is still closed all round
            f.popped[pops++] = c;
            for (int dz = -1; dz <= 1; dz++)
                for (int dx = -1; dx <= 1; dx++) {
                    final int m = c + dz * n + dx;
                    if (f.state[m] != 0)
                        continue;
                    f.state[m] = 1;
                    f.g[m] = ground(f, ground, coarse, cx + dx, cz + dz, ox, oz, nc, step);
                    f.push(m, f.g[m]);
                }
        }
        final float level = (float) Math.floor(top);
        if (level - low < deep || level <= sea + 1f || f.g[start] >= level)
            return;
        f.level = level;
        f.start = start;
    }

    /** Marks what is joined to the lowest point below the level (state 2); returns how many points, listed in {@code popped}. */
    private static int fill(final Flood f, final int n) {
        int from = 0, to = 0;
        f.popped[to++] = f.start;
        f.state[f.start] = 2;
        while (from < to) {
            final int c = f.popped[from++];
            for (int dz = -1; dz <= 1; dz++)
                for (int dx = -1; dx <= 1; dx++) {
                    final int m = c + dz * n + dx;
                    if (m >= 0 && m < n * n && f.state[m] == 1 && f.g[m] < f.level) {
                        f.state[m] = 2;
                        f.popped[to++] = m;
                    }
                }
        }
        return to;
    }

    /** Adds a lake (while building). */
    void add(final Pool p) {
        final int id = count++;
        level[id] = p.level;
        final int[] q = p.points;
        for (int i = 0; i < q.length; i += 2)
            // the four squares round a point under water may hold water; the bank reaches NEAR squares further
            for (int dz = -1 - NEAR; dz <= NEAR; dz++)
                for (int dx = -1 - NEAR; dx <= NEAR; dx++) {
                    final int sx = q[i] + dx, sz = q[i + 1] + dz, e = entry(key(sx >> 3, sz >> 3), id);
                    final long bit = 1L << ((sz & 7) << 3 | sx & 7);
                    if (dx >= -1 && dx <= 0 && dz >= -1 && dz <= 0)
                        wet[e] |= bit;
                    near[e] |= bit;
                }
    }

    private static long key(final int tx, final int tz) {
        return (long) tx << 32 | tz & 0xffffffffL;
    }

    private static int slot(final long k, final int mask) {
        final long h = k * 0x9E3779B97F4A7C15L;
        return (int) (h >>> 40) & mask;
    }

    private int entry(final long k, final int id) {
        int i = slot(k, keys.length - 1);
        while (ids[i] >= 0) {
            if (ids[i] == id && keys[i] == k)
                return i;
            i = (i + 1) & (keys.length - 1);
        }
        if (2 * ++used > keys.length) {
            final long[] ok = keys, ow = wet, on = near;
            final int[] oi = ids;
            keys = new long[2 * ok.length];
            wet = new long[keys.length];
            near = new long[keys.length];
            ids = new int[keys.length];
            Arrays.fill(ids, -1);
            for (int j = 0; j < ok.length; j++)
                if (oi[j] >= 0) {
                    int s = slot(ok[j], keys.length - 1);
                    while (ids[s] >= 0)
                        s = (s + 1) & (keys.length - 1);
                    keys[s] = ok[j];
                    ids[s] = oi[j];
                    wet[s] = ow[j];
                    near[s] = on[j];
                }
            i = slot(k, keys.length - 1);
            while (ids[i] >= 0)
                i = (i + 1) & (keys.length - 1);
        }
        keys[i] = k;
        ids[i] = id;
        return i;
    }

    /** The highest lake whose squares take in (x, z), or -1. */
    int at(final float x, final float z) {
        final int sx = (int) Math.floor(x / STEP), sz = (int) Math.floor(z / STEP);
        final long k = key(sx >> 3, sz >> 3), bit = 1L << ((sz & 7) << 3 | sx & 7);
        int best = -1;
        for (int i = slot(k, keys.length - 1); ids[i] >= 0; i = (i + 1) & (keys.length - 1))
            if (keys[i] == k && (wet[i] & bit) != 0 && level[ids[i]] == level[ids[i]] && (best < 0 || level[ids[i]] > level[best]))
                best = ids[i];
        return best;
    }

    /**
     * What the lakes make of the ground {@code h} at (x, z): {@code out[0]} the ground with their banks (left alone where
     * {@code open}: a river runs through there), {@code out[1]} the water level, NaN for none.
     */
    void shape(final int x, final int z, final float h, final boolean open, final float[] out) {
        out[0] = h;
        out[1] = Float.NaN;
        final int sx = Math.floorDiv(x, STEP), sz = Math.floorDiv(z, STEP);
        final long k = key(sx >> 3, sz >> 3), bit = 1L << ((sz & 7) << 3 | sx & 7);
        float water = Float.NaN, bank = -Float.MAX_VALUE;
        for (int i = slot(k, keys.length - 1); ids[i] >= 0; i = (i + 1) & (keys.length - 1)) {
            if (keys[i] != k || (near[i] & bit) == 0)
                continue;
            final float l = level[ids[i]];
            if (l != l)
                continue;
            if ((wet[i] & bit) != 0)
                water = water == water ? Math.max(water, l) : l;
            else if (!open && h < l + 1f)
                bank = Math.max(bank, l + 1f - 0.35f * distance(ids[i], x, z, sx, sz));
        }
        if (bank > h && !(water >= bank - 1f))
            out[0] = bank;
        if (out[0] < water)
            out[1] = water;
    }

    /** Distance from (x, z) in square (sx, sz) to the nearest square of a lake. */
    private float distance(final int id, final int x, final int z, final int sx, final int sz) {
        float best = Float.MAX_VALUE;
        for (int dz = -NEAR; dz <= NEAR; dz++)
            for (int dx = -NEAR; dx <= NEAR; dx++) {
                final int qx = sx + dx, qz = sz + dz;
                final long k = key(qx >> 3, qz >> 3), bit = 1L << ((qz & 7) << 3 | qx & 7);
                for (int i = slot(k, keys.length - 1); ids[i] >= 0; i = (i + 1) & (keys.length - 1))
                    if (keys[i] == k && ids[i] == id) {
                        if ((wet[i] & bit) != 0) {
                            final float ex = Math.max(0, Math.max(qx * STEP - x, x - qx * STEP - STEP + 1)), ez = Math.max(0, Math.max(qz * STEP - z, z - qz * STEP - STEP + 1));
                            best = Math.min(best, ex * ex + ez * ez);
                        }
                        break;
                    }
            }
        return Math.max(0f, (float) Math.sqrt(best) - 1f);
    }
}
