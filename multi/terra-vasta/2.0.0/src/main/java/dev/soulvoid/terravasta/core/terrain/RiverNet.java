package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.Arrays;
import java.util.stream.IntStream;

import dev.soulvoid.terravasta.core.planet.Climate;

/**
 * The drainage network of one continent (world shape 3). A lattice of jittered nodes {@link #cell} blocks apart covers
 * the continent; each node samples the terrain and climate. A priority flood from the sea gives every land node the
 * neighbour its water runs to, along the lowest way out, so every river reaches the sea; closed hollows become lakes
 * at the height of their outlet. Discharge is the rain gathered from everything upstream; water levels never rise
 * downstream. Each river segment then gets a regime and a channel pattern:
 * <ul>
 * <li>regime: perennial (water all year), intermittent (a dry bed in dry country) or exotic (fed from a wet source,
 * crossing a desert and still flowing);</li>
 * <li>pattern: straight (steep, confined), meandering (gentle lowland, with oxbow lakes) or braided (sediment-laden,
 * below mountains or in cold country: wide shallow channels between gravel bars); tributaries join larger rivers,
 * and big rivers end in a delta of distributaries.</li>
 * </ul>
 * Columns ask {@link #apply} for the channel, the valley and the water level. Immutable once built; thread safe.
 */
final class RiverNet {

    /** Node spacing (blocks); grows with the planet ({@code Planet.riverCell}). */
    final int cell;
    /** River kinds: pattern (low 3 bits) | regime | tributary flag. */
    static final int STRAIGHT = 1, MEANDERING = 2, BRAIDED = 3, DELTA = 4;
    static final int PERENNIAL = 1 << 3, INTERMITTENT = 2 << 3, EXOTIC = 3 << 3;
    static final int TRIBUTARY = 1 << 6;
    static final String[] PATTERNS = {"none", "straight", "meandering", "braided", "delta"};
    static final String[] REGIMES = {"none", "perennial", "intermittent", "exotic"};
    /** Least discharge that makes a river. */
    static final float Q_MIN = 9f;

    private final int s, sea;
    final int ox, oz, nx, nz;
    final float[] px, pz, h, lev, q, lake;
    final int[] recv, kind, zone;
    final boolean[] land;
    // per river segment: half width, depth, big bend and meanders
    private final float[] w, depth, a1, a2;
    private final int[] k1, k2;
    // deltas
    private final float[] dAx, dAz, dDx, dDz, dR, dW;
    private final int[] dK, dKind;

    /** One node's sample. */
    record Node(float height, float continent, int which, float rain, int zone) {}

    interface Sampler {
        Node sample(int x, int z);
    }

    /** Moves a node to a better place near by: returns {x, z}. */
    interface Placer {
        int[] place(int x, int z);
    }

    /** The ground height without rivers, for the water level profiles. */
    interface Ground {
        float height(int x, int z);
    }

    /** Water level along each river segment, {@link #prof}[i][k] at u = k / (length - 1); null for non-rivers. */
    private final float[][] prof;
    /** The big lakes, flooded over the real ground. */
    final LakeNet lakes;
    /** Distance between the water levels known along a river. */
    private static final int REACH = 64;

    RiverNet(final int seed, final int sea, final int continent, final float cx, final float cz, final float bound, final int cell, final Placer placer, final Sampler sampler,
             final Ground ground) {
        this.cell = cell;
        this.s = sub(seed, 600 + continent);
        this.sea = sea;
        final float b = bound + cell;
        ox = Math.floorDiv((int) (cx - b), cell);
        oz = Math.floorDiv((int) (cz - b), cell);
        nx = (int) Math.ceil(2 * b / cell) + 2;
        nz = nx;
        final int n = nx * nz;
        px = new float[n];
        pz = new float[n];
        h = new float[n];
        final float[] rain = new float[n];
        zone = new int[n];
        land = new boolean[n];
        IntStream.range(0, n).parallel().forEach(i -> {
            final int gx = i % nx + ox, gz = i / nx + oz;
            px[i] = (gx + 0.5f + 0.7f * (TerrainModel.rnd(s, gx, gz, 1) - 0.5f)) * cell;
            pz[i] = (gz + 0.5f + 0.7f * (TerrainModel.rnd(s, gx, gz, 2) - 0.5f)) * cell;
            final int[] at = placer.place((int) px[i], (int) pz[i]);
            px[i] = at[0];
            pz[i] = at[1];
            final Node nd = sampler.sample((int) px[i], (int) pz[i]);
            h[i] = nd.height();
            rain[i] = nd.rain();
            zone[i] = nd.zone();
            land[i] = nd.continent() > 0f && nd.which() == continent;
        });

        // priority flood from the sea: every land node learns where its water goes, by the lowest way out
        recv = new int[n];
        Arrays.fill(recv, -1);
        final float[] F = new float[n];
        final boolean[] done = new boolean[n];
        final int[] order = new int[n];
        int no = 0;
        final Heap heap = new Heap(n);
        for (int i = 0; i < n; i++)
            if (!land[i]) {
                done[i] = true;
                F[i] = sea;
                // only sea nodes next to land seed the flood
                if (touchesLand(i))
                    heap.push(i, sea);
            }
        while (heap.size > 0) {
            final int c = heap.pop();
            final int gx = c % nx, gz = c / nx;
            for (int k = 0; k < 8; k++) {
                final int ax = gx + DX[k], az = gz + DZ[k];
                if (ax < 0 || az < 0 || ax >= nx || az >= nz)
                    continue;
                final int m = az * nx + ax;
                if (done[m])
                    continue;
                done[m] = true;
                F[m] = Math.max(h[m], F[c] + 0.02f);
                recv[m] = c;
                order[no++] = m;
                heap.push(m, F[m]);
            }
        }

        // lakes: closed hollows. The nodes are far apart, so the flood above only tells where to look and how high the
        // water can stand at most; the real ground decides the lake (LakeNet).
        final LakeNet.Pool[] pools = new LakeNet.Pool[n];
        final ThreadLocal<LakeNet.Flood> floods = ThreadLocal.withInitial(LakeNet.Flood::new);
        IntStream.range(0, n).parallel().forEach(i -> {
            if (land[i] && F[i] - h[i] > 22f && F[i] > sea + 2f)
                pools[i] = LakeNet.flood(floods.get(), ground, px[i], pz[i], 0.9f * cell, (float) Math.floor(F[i]), 8f, sea);
        });
        int found = 0;
        for (final LakeNet.Pool p : pools)
            if (p != null)
                found++;
        lakes = new LakeNet(found);
        for (final LakeNet.Pool p : pools)
            if (p != null)
                lakes.add(p);
        lake = new float[n];
        for (int i = 0; i < n; i++) {
            final int l = land[i] ? lakes.at(px[i], pz[i]) : -1;
            lake[i] = l < 0 ? Float.NaN : lakes.level[l];
        }

        // discharge, catchment rain, highest ground upstream, and water levels that never rise downstream
        q = new float[n];
        lev = new float[n];
        final float af = (cell / 4096f) * (cell / 4096f); // a node drains this many 4096-block cells
        final float[] sumRain = new float[n], cnt = new float[n], maxUp = new float[n], lmin = new float[n], maxDonor = new float[n];
        Arrays.fill(lmin, Float.MAX_VALUE);
        for (int j = no - 1; j >= 0; j--) {
            final int c = order[j];
            q[c] += (Math.max(0f, rain[c] - 300f) / 1000f + 0.04f) * af;
            sumRain[c] += rain[c];
            cnt[c] += 1f;
            maxUp[c] = Math.max(maxUp[c], h[c]);
            final float own = lake[c] == lake[c] ? lake[c] : h[c] - 12f;
            lev[c] = Math.max(sea, Math.min(own, lmin[c]));
            final int r = recv[c];
            if (r >= 0 && land[r]) {
                q[r] += q[c];
                sumRain[r] += sumRain[c];
                cnt[r] += cnt[c];
                maxUp[r] = Math.max(maxUp[r], maxUp[c]);
                lmin[r] = Math.min(lmin[r], lev[c]);
                maxDonor[r] = Math.max(maxDonor[r], q[c]);
            }
        }

        // each river segment: regime, pattern, size, bends
        kind = new int[n];
        w = new float[n];
        depth = new float[n];
        a1 = new float[n];
        a2 = new float[n];
        k1 = new int[n];
        k2 = new int[n];
        int deltas = 0;
        final int[] deltaAt = new int[64];
        for (int i = 0; i < n; i++) {
            if (!land[i] || q[i] < Q_MIN || recv[i] < 0)
                continue;
            final int r = recv[i];
            final float lr = land[r] ? lev[r] : sea;
            final float len = (float) Math.hypot(px[r] - px[i], pz[r] - pz[i]);
            final float slope = (lev[i] - lr) / Math.max(1f, len);
            final float meanRain = sumRain[i] / cnt[i];
            final int regime;
            if (zone[i] == Climate.DRY || rain[i] < 420f)
                regime = meanRain > 700f && q[i] > 40f ? EXOTIC : INTERMITTENT;
            else
                regime = PERENNIAL;
            int pattern;
            if (slope > 0.006f)
                pattern = STRAIGHT;
            else if (slope > 0.0016f)
                pattern = maxUp[i] - lev[i] > 500f || zone[i] == Climate.POLAR || zone[i] == Climate.CONTINENTAL ? BRAIDED : STRAIGHT;
            else
                pattern = MEANDERING;
            final float sq = (float) Math.sqrt(q[i]);
            float hw = Math.min(48f, 1.5f + 0.32f * sq);
            float dp = Math.min(10f, 1.5f + 0.12f * sq);
            if (pattern == BRAIDED) {
                hw *= 2.2f;
                dp *= 0.5f;
            }
            if (regime == INTERMITTENT)
                hw *= 0.8f;
            w[i] = hw;
            depth[i] = dp;
            k1[i] = TerrainModel.rnd(s, i, 3, 1) < 0.5f ? 1 : 2;
            a1[i] = (TerrainModel.rnd(s, i, 3, 2) - 0.5f) * 0.24f * len;
            switch (pattern) {
                case MEANDERING -> {
                    a2[i] = Math.min(0.18f * len, 9f * hw + 60f);
                    k2[i] = Math.max(2, Math.round(2f * len / (26f * hw + 120f)));
                }
                case BRAIDED -> {
                    a2[i] = 0.6f * hw;
                    k2[i] = Math.max(1, Math.round(len / (60f * hw)));
                }
                default -> {
                    a2[i] = Math.min(2f * hw + 10f, 0.05f * len);
                    k2[i] = Math.max(1, Math.round(len / (40f * hw + 400f)));
                }
            }
            int kd = pattern | regime;
            if (q[i] < maxDonor[r] && land[r])
                kd |= TRIBUTARY;
            kind[i] = kd;
            // a delta where a big, slow river meets the sea
            if (!land[r] && q[i] >= 400f && slope < 0.003f && regime != INTERMITTENT && deltas < deltaAt.length)
                deltaAt[deltas++] = i;
        }
        // water level profiles: each river samples the ground along its own curve; the water stays a few blocks below
        // it and never rises downstream, so a river cuts down through high ground instead of riding over low ground
        // on raised banks. Tributaries end at the level of the river they join.
        final int step = 3 * REACH;
        final float[][] gr = new float[n][];
        IntStream.range(0, n).parallel().forEach(i -> {
            if (kind[i] == 0)
                return;
            final int r = recv[i];
            final float ex = px[r] - px[i], ez = pz[r] - pz[i], len = (float) Math.sqrt(ex * ex + ez * ez);
            final int K = Math.max(2, (int) Math.ceil(len / step));
            final float[] g = new float[K + 1];
            for (int k = 0; k <= K; k++) {
                final float u = k / (float) K, off = curve(i, u);
                g[k] = Float.MAX_VALUE; // the lowest ground across the channel: on a slope the water must not spill over one side
                for (int v = w[i] < 12f ? 0 : -1; v <= (w[i] < 12f ? 0 : 1); v++)
                    g[k] = Math.min(g[k], ground.height(Math.round(px[i] + ex * u - ez / len * (off + v * w[i])), Math.round(pz[i] + ez * u + ex / len * (off + v * w[i]))));
            }
            gr[i] = g;
        });
        // A lake lies in the way of some rivers: they reach it at its level and leave it at its level. A river that passes
        // ground lower than a lake it would run into, or a lake it passes well below, shows that the lake cannot be: its
        // water would run off there. Such lakes are dropped, and the levels worked out again.
        prof = new float[n][];
        final int[][] in = new int[n][];
        final float[] ahead = new float[n];
        final int[] aheadId = new int[n];
        for (int round = 0; ; round++) {
            IntStream.range(0, n).parallel().forEach(i -> {
                if (kind[i] == 0)
                    return;
                final int r = recv[i];
                final float ex = px[r] - px[i], ez = pz[r] - pz[i], len = (float) Math.sqrt(ex * ex + ez * ez);
                final int T = (gr[i].length - 1) * (step / REACH);
                final int[] at = in[i] == null ? new int[T + 1] : in[i];
                final float side = w[i] + 10f;
                for (int t = 0; t <= T; t++) {
                    final float u = t / (float) T;
                    int l = -1;
                    for (int k = -1; k <= 1; k++) {
                        final float off = curve(i, u) + k * side;
                        final int m = lakes.at(px[i] + ex * u - ez / len * off, pz[i] + ez * u + ex / len * off);
                        if (m >= 0 && (l < 0 || lakes.level[m] > lakes.level[l]))
                            l = m;
                    }
                    at[t] = l;
                }
                in[i] = at;
            });
            // the next lake downstream of each node
            for (int j = 0; j < no; j++) {
                final int c = order[j], r = recv[c];
                aheadId[c] = -1;
                if (kind[c] == 0)
                    continue;
                for (final int l : in[c])
                    if (l >= 0) {
                        aheadId[c] = l;
                        break;
                    }
                if (aheadId[c] < 0 && land[r] && kind[r] != 0)
                    aheadId[c] = aheadId[r];
            }
            final float[] endMin = new float[n];
            Arrays.fill(endMin, Float.MAX_VALUE);
            final boolean[] drop = new boolean[lakes.count];
            boolean any = false;
            for (int j = no - 1; j >= 0; j--) {
                final int c = order[j];
                if (kind[c] == 0)
                    continue;
                final int r = recv[c];
                final float[] g = gr[c];
                final int T = in[c].length - 1, per = T / (g.length - 1);
                final float[] p = prof[c] == null ? new float[T + 1] : prof[c];
                // the next lake from each place on
                final int[] next = new int[T + 1];
                int l = land[r] && kind[r] != 0 ? aheadId[r] : -1;
                for (int t = T; t >= 0; t--) {
                    if (in[c][t] >= 0)
                        l = in[c][t];
                    next[t] = l;
                }
                float at = endMin[c] == Float.MAX_VALUE ? Math.max(sea, lev[c]) : endMin[c];
                int hold = 0;
                for (int t = 0; t <= T; t++) {
                    final int k = Math.min(g.length - 2, t / per);
                    final float gt = lerp(g[k], g[k + 1], (t - k * per) / (float) per);
                    final float floor = next[t] < 0 ? sea : lakes.level[next[t]];
                    if (in[c][t] >= 0) {
                        if (at < floor - 0.01f) {
                            drop[in[c][t]] = any = true;
                        }
                        at = floor;
                        hold = 2;
                    } else if (hold > 0 && gt > at - 1f) {
                        hold--; // it leaves the lake level with it, through the rim
                        if (at < floor - 0.01f)
                            drop[next[t]] = any = true;
                    } else {
                        hold = 0;
                        if (next[t] >= 0 && gt < floor - 1f)
                            drop[next[t]] = any = true;
                        at = Math.max(sea, Math.min(t == 0 && endMin[c] == Float.MAX_VALUE ? Math.max(at, floor) : at, Math.max(gt - 3f, floor)));
                    }
                    p[t] = at;
                }
                if (land[r])
                    endMin[r] = Math.min(endMin[r], p[T]);
                prof[c] = p;
            }
            if (!any)
                break;
            for (int l = 0; l < drop.length; l++)
                if (drop[l])
                    lakes.level[l] = Float.NaN;
        }
        for (int i = 0; i < n; i++)
            if (land[i] && lake[i] == lake[i]) {
                final int l = lakes.at(px[i], pz[i]);
                lake[i] = l < 0 ? Float.NaN : lakes.level[l];
            }
        // big rivers first: the smaller ones come down into their valleys
        final int[] bySize = IntStream.range(0, n).filter(i -> prof[i] != null).boxed().sorted((i, j) -> Float.compare(q[j], q[i])).mapToInt(i -> i).toArray();
        for (final int i : bySize) {
            // down to the river it joins, or the sea, over the last stretch
            final float[] p = prof[i];
            final int r = recv[i], T = p.length - 1, last = Math.min(T, 12);
            final float end = !land[r] ? sea : prof[r] != null ? prof[r][0] : p[T], over = p[T] - end;
            if (over > 0f)
                for (int t = T; t > T - last && in[i][t] < 0; t--)
                    p[t] = Math.max(end, p[t] - over * (last - (T - t)) / last);
            final float ex = px[r] - px[i], ez = pz[r] - pz[i], len = (float) Math.sqrt(ex * ex + ez * ez);
            final float[] g = gr[i];
            final int per = T / (g.length - 1);
            float at = Float.MAX_VALUE;
            for (int t = 0; t <= T; t++) {
                final float u = t / (float) T, off = curve(i, u);
                final int x = Math.round(px[i] + ex * u - ez / len * off), z = Math.round(pz[i] + ez * u + ex / len * off);
                final int k = Math.min(g.length - 2, t / per), gx = Math.floorDiv(x, cell) - ox, gz = Math.floorDiv(z, cell) - oz;
                final float gt = lerp(g[k], g[k + 1], (t - k * per) / (float) per);
                for (int az = Math.max(0, gz - 2); az <= Math.min(nz - 1, gz + 2); az++)
                    for (int ax = Math.max(0, gx - 2); ax <= Math.min(nx - 1, gx + 2); ax++) {
                        final int j = az * nx + ax;
                        if (j != i && prof[j] != null && (q[j] > q[i] || q[j] == q[i] && j < i))
                            at = Math.min(at, valley(j, x, z, gt) - 2f);
                    }
                if (in[i][t] >= 0)
                    at = Float.MAX_VALUE;
                else if (at < p[t])
                    p[t] = Math.max(end, at);
            }
            // a lake ahead keeps its level
            float floor = sea;
            for (int t = T; t >= 0; t--) {
                if (in[i][t] >= 0)
                    floor = lakes.level[in[i][t]];
                p[t] = Math.max(p[t], floor);
            }
        }

        dAx = new float[deltas];
        dAz = new float[deltas];
        dDx = new float[deltas];
        dDz = new float[deltas];
        dR = new float[deltas];
        dW = new float[deltas];
        dK = new int[deltas];
        dKind = new int[deltas];
        for (int d = 0; d < deltas; d++) {
            final int i = deltaAt[d], r = recv[i];
            final float ddx = px[r] - px[i], ddz = pz[r] - pz[i], l = (float) Math.hypot(ddx, ddz);
            dAx[d] = px[i];
            dAz[d] = pz[i];
            dDx[d] = ddx / l;
            dDz[d] = ddz / l;
            dR[d] = Math.min(14_000f, 130f * (float) Math.sqrt(q[i]));
            dW[d] = w[i];
            dK[d] = Math.max(3, Math.min(6, 2 + (int) (q[i] / 1500f)));
            dKind[d] = DELTA | (kind[i] & (7 << 3));
        }
    }

    /** Ground of the valley river segment {@code i} has cut at (x, z), where the land is {@code h0} high; {@link #apply} draws the same. */
    private float valley(final int i, final int x, final int z, final float h0) {
        final float ex = px[recv[i]] - px[i], ez = pz[recv[i]] - pz[i], len = (float) Math.sqrt(ex * ex + ez * ez), rx = x - px[i], rz = z - pz[i];
        final float high = clamp(0.55f * (h0 - sea - 220f), 0f, 700f), fp = a2[i] + 3f * w[i] + 40f;
        final float side = (kind[i] & 7) == STRAIGHT ? 160f + 6f * w[i] : 320f + 12f * w[i], margin = Math.abs(a1[i]) + fp + side + high + 8f;
        final float u0 = (rx * ex + rz * ez) / (len * len), v = (rx * -ez + rz * ex) / len;
        if (Math.abs(v) > margin || u0 * len < -margin || (u0 - 1f) * len > margin)
            return h0;
        final float u = clamp(u0, 0f, 1f);
        final float d = (float) Math.hypot(v - a1[i] * (float) Math.sin(Math.PI * k1[i] * u), (u0 - u) * len);
        final float floor = levelAt(i, u) + 1.2f, wide = high > 0f ? side + clamp(0.55f * (h0 - floor - 150f), 0f, high) : side;
        return floor < h0 ? lerp(h0, floor, 1f - smoothstep(fp, fp + wide, d)) : h0;
    }

    /** For tests: the rivers near (x, z), with their level and the ground they know there. */
    String describe(final int x, final int z) {
        final StringBuilder o = new StringBuilder();
        for (int i = 0; i < n(); i++) {
            if (prof[i] == null || Math.abs(px[i] - x) > 2 * cell || Math.abs(pz[i] - z) > 2 * cell)
                continue;
            final float ex = px[recv[i]] - px[i], ez = pz[recv[i]] - pz[i], len = (float) Math.sqrt(ex * ex + ez * ez), rx = x - px[i], rz = z - pz[i];
            final float u = clamp((rx * ex + rz * ez) / (len * len), 0f, 1f), v = (rx * -ez + rz * ex) / len, d = v - curve(i, u);
            if (Math.abs(d) < 400f)
                o.append(String.format("%n        river %d>%d kind %d q %.0f w %.0f u %.3f of %.0f off %.0f level %.1f ends %.1f %.1f", i, recv[i], kind[i], q[i], w[i], u, len, d, levelAt(i, u), prof[i][0], prof[i][prof[i].length - 1]));
        }
        return o.toString();
    }

    private int n() {
        return nx * nz;
    }

    /** Water level of river segment {@code i} at {@code u} (0 at its node, 1 where it joins the next). */
    float levelAt(final int i, final float u) {
        final float[] p = prof[i];
        final float f = clamp(u, 0f, 1f) * (p.length - 1);
        final int k = Math.min(p.length - 2, (int) f);
        return lerp(p[k], p[k + 1], f - k);
    }

    /** Whether a river, or the dry bed of one, comes within {@code r} of (x, z). */
    boolean near(final int x, final int z, final float r) {
        final int gx = Math.floorDiv(x, cell) - ox, gz = Math.floorDiv(z, cell) - oz, R = 2 + (int) (r / cell);
        for (int az = Math.max(0, gz - R); az <= Math.min(nz - 1, gz + R); az++)
            for (int ax = Math.max(0, gx - R); ax <= Math.min(nx - 1, gx + R); ax++) {
                final int i = az * nx + ax;
                if (kind[i] == 0)
                    continue;
                final float ex = px[recv[i]] - px[i], ez = pz[recv[i]] - pz[i], len = (float) Math.sqrt(ex * ex + ez * ez), reach = r + w[i] + 6f;
                final float rx = x - px[i], rz = z - pz[i], v = Math.abs(rx * -ez + rz * ex) / len;
                if (v > reach + Math.abs(a1[i]) + 1.2f * Math.abs(a2[i]))
                    continue;
                final int n = (int) (len / 8f) + 1;
                for (int k = 0; k <= n; k++) {
                    final float u = k / (float) n, off = curve(i, u);
                    final float dx = ex * u - ez / len * off - rx, dz = ez * u + ex / len * off - rz;
                    if (dx * dx + dz * dz < reach * reach)
                        return true;
                }
            }
        return false;
    }

    /** Sideways offset of segment {@code i}'s curve from its chord at {@code u}; the same curve {@link #apply} draws. */
    float curve(final int i, final float u) {
        final float pi = (float) Math.PI;
        final float bend = a1[i] * (float) Math.sin(pi * k1[i] * u);
        final float ph = (i & 7) * 0.8f;
        final float mod = 0.55f + 0.45f * (float) Math.sin(2 * pi * 2.3f * u + ph);
        final float wm = Math.max(1, k2[i] / 3);
        final float uw = u + 0.55f * (float) Math.sin(2 * pi * wm * u) / (2 * pi * wm);
        final float sn = (float) Math.sin(pi * k2[i] * uw), sn2 = (float) Math.sin(2 * pi * k2[i] * uw);
        return bend + a2[i] * mod * (sn + 0.18f * sn2);
    }

    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1}, DZ = {0, 0, 1, -1, 1, -1, 1, -1};

    private boolean touchesLand(final int i) {
        final int gx = i % nx, gz = i / nx;
        for (int k = 0; k < 8; k++) {
            final int ax = gx + DX[k], az = gz + DZ[k];
            if (ax >= 0 && az >= 0 && ax < nx && az < nz && land[az * nx + ax])
                return true;
        }
        return false;
    }

    boolean river(final int i) {
        return kind[i] != 0;
    }

    int deltaCount() {
        return dR.length;
    }

    /** Statistics: river segments by pattern and regime, tributaries, lakes, deltas. */
    int[] stats() {
        final int[] st = new int[12];
        for (int i = 0; i < kind.length; i++) {
            if (kind[i] != 0) {
                st[kind[i] & 7]++;
                st[4 + ((kind[i] >> 3) & 7)]++;
                if ((kind[i] & TRIBUTARY) != 0)
                    st[8]++;
            }
            if (lake[i] == lake[i])
                st[9]++;
        }
        st[10] = dR.length;
        return st;
    }

    // ------------------------------------------------------------------ per column

    /** Output of {@link #apply}: changes the height of {@code col} and sets river, lake level and kind. */
    void apply(final int x, final int z, final Column col) {
        final int gx = Math.floorDiv(x, cell) - ox, gz = Math.floorDiv(z, cell) - oz;
        final float h0 = col.height;
        float hv = h0;
        float bestD = Float.MAX_VALUE, bestW = 0f, bestLevel = 0f, bestDepth = 0f;
        int bestKind = 0;
        // through high ground a river's valley opens out with its depth, instead of a slot between cliffs
        final float high = clamp(0.55f * (h0 - sea - 220f), 0f, 700f);
        float oxLevel = Float.NaN, oxBed = 0f;
        for (int dz = -2; dz <= 2; dz++)
            for (int dx = -2; dx <= 2; dx++) {
                final int ax = gx + dx, az = gz + dz;
                if (ax < 0 || az < 0 || ax >= nx || az >= nz)
                    continue;
                final int i = az * nx + ax;
                if (kind[i] == 0)
                    continue;
                final int r = recv[i];
                final float pxi = px[i], pzi = pz[i], ex = px[r] - pxi, ez = pz[r] - pzi;
                final float hw = w[i];
                final int pattern = kind[i] & 7;
                final float fp = a2[i] + 3f * hw + 40f;
                final float side = pattern == STRAIGHT ? 160f + 6f * hw : 320f + 12f * hw;
                final float margin = Math.abs(a1[i]) + fp + side + high + 8f;
                final float minX = Math.min(pxi, pxi + ex) - margin, maxX = Math.max(pxi, pxi + ex) + margin;
                final float minZ = Math.min(pzi, pzi + ez) - margin, maxZ = Math.max(pzi, pzi + ez) + margin;
                if (x < minX || x > maxX || z < minZ || z > maxZ)
                    continue;
                final float len = (float) Math.sqrt(ex * ex + ez * ez);
                final float rx = x - pxi, rz = z - pzi;
                final float u0 = (rx * ex + rz * ez) / (len * len);
                final float v = (rx * -ez + rz * ex) / len; // signed distance from the chord
                final float u = clamp(u0, 0f, 1f);
                final float along = (u0 - u) * len;
                // the curve: a big bend and the meanders on it, both zero at the nodes
                final float pi = (float) Math.PI;
                final float bend = a1[i] * (float) Math.sin(pi * k1[i] * u);
                final float bendD = a1[i] * pi * k1[i] * (float) Math.cos(pi * k1[i] * u);
                final float ph = (i & 7) * 0.8f;
                final float mod = 0.55f + 0.45f * (float) Math.sin(2 * pi * 2.3f * u + ph);
                final float modD = 0.45f * 2 * pi * 2.3f * (float) Math.cos(2 * pi * 2.3f * u + ph);
                // a warped phase: the meanders bunch up and stretch out along the river (still zero at both nodes)
                final float wm = Math.max(1, k2[i] / 3);
                final float uw = u + 0.55f * (float) Math.sin(2 * pi * wm * u) / (2 * pi * wm);
                final float uwD = 1f + 0.55f * (float) Math.cos(2 * pi * wm * u);
                final float sn = (float) Math.sin(pi * k2[i] * uw), cs = (float) Math.cos(pi * k2[i] * uw);
                // a touch of second harmonic leans the loops downstream
                final float sn2 = (float) Math.sin(2 * pi * k2[i] * uw), cs2 = (float) Math.cos(2 * pi * k2[i] * uw);
                final float off = bend + a2[i] * mod * (sn + 0.18f * sn2);
                final float offD = bendD + a2[i] * (modD * (sn + 0.18f * sn2) + mod * pi * k2[i] * uwD * (cs + 0.36f * cs2));
                final float slope = offD / len;
                float d = Math.abs(v - off) / (float) Math.sqrt(1f + slope * slope);
                float dB = Math.abs(v - bend);
                if (along != 0f) {
                    d = (float) Math.hypot(d, along);
                    dB = (float) Math.hypot(dB, along);
                }
                final float level = levelAt(i, u);
                // the valley: a flat floodplain over the meander belt, then the valley sides
                final float floor = level + 1.2f + 0.8f * fbm(sub(s, 9), x, 0f, z, 0f, 96, 2, 0.5f);
                final float wide = high > 0f ? side + clamp(0.55f * (h0 - floor - 150f), 0f, high) : side;
                final float wv = 1f - smoothstep(fp, fp + wide, dB);
                if (wv > 0f && floor < hv)
                    hv = Math.min(hv, lerp(h0, floor, wv));
                if (d / hw < bestD / Math.max(1f, bestW) || bestW == 0f) {
                    if (d < hw + 6f || bestW == 0f) {
                        bestD = d;
                        bestW = hw;
                        bestLevel = level;
                        bestDepth = depth[i];
                        bestKind = kind[i];
                    }
                }
                // oxbow lakes: meander loops cut off beyond the outer bends
                if (pattern == MEANDERING && a2[i] > 3f * hw) {
                    final float ph2 = (i & 7) * 0.8f, wm2 = Math.max(1, k2[i] / 3);
                    final float uwc = u + 0.55f * (float) Math.sin(2 * pi * wm2 * u) / (2 * pi * wm2);
                    final int j = Math.min(k2[i] - 1, (int) (uwc * k2[i]));
                    if (TerrainModel.rnd(s, i, j, 5) < 0.2f) {
                        // the apex of half-wave j, found in warped phase; mapped back to u near enough for a lake
                        final float uc = (j + 0.5f) / k2[i];
                        final float sg = (j & 1) == 0 ? 1f : -1f;
                        final float vc = a1[i] * (float) Math.sin(pi * k1[i] * uc) + a2[i] * (0.55f + 0.45f * (float) Math.sin(2 * pi * 2.3f * uc + ph2)) * sg
                            + sg * 0.75f * a2[i];
                        final float du = (u0 - uc) * len, dv = v - vc;
                        final float ra = len / k2[i] * 0.3f, rb = a2[i] * 0.4f;
                        final float qq = (float) Math.sqrt(du * du / (ra * ra) + dv * dv / (rb * rb));
                        if (Math.abs(qq - 1f) * rb < hw * 0.9f && dv * sg > 0f) {
                            oxLevel = (float) Math.floor(levelAt(i, uc));
                            oxBed = oxLevel - 0.6f * depth[i];
                        }
                    }
                }
            }
        float hOut = hv;
        int outKind = 0;
        float riverV = 0f;
        float water = Float.NaN;
        if (bestW > 0f && bestD < bestW + 6f) {
            final int pattern = bestKind & 7, regime = bestKind & (7 << 3);
            final boolean wet = regime != INTERMITTENT;
            if (bestLevel > hv + 1f && lakes.at(x, z) < 0)
                bestLevel = hv + 0.5f; // a hollow between two ground samples of the profile: the river lies in it too
            if (bestD < bestW) {
                final float t = bestD / bestW;
                float bed = bestLevel - bestDepth * (1f - t * t);
                // braided channels: gravel bars between the threads
                if (pattern == BRAIDED && fbm(sub(s, 11), x, 0f, z, 0f, 48, 2, 0.5f) > 0.2f && t > 0.15f)
                    bed = bestLevel + 0.6f;
                hOut = Math.min(hOut, bed);
                outKind = bestKind;
                riverV = wet ? 1f - smoothstep(0.6f, 1f, t) : 0f;
                if (wet)
                    water = (float) Math.floor(bestLevel);
            } else if (wet) {
                // banks hold the water in, but never build a wall: at most a low levee over the ground
                hOut = Math.max(hOut, Math.min(bestLevel + 1f, hv + 2f));
            }
        }
        if (oxLevel == oxLevel && Float.isNaN(water) && hOut > oxBed) {
            hOut = oxBed;
            water = oxLevel;
        }
        // deltas: land built out into the sea, cut by distributary channels
        for (int k = 0; k < dR.length; k++) {
            final float vx = x - dAx[k], vz = z - dAz[k];
            final float rr = (float) Math.sqrt(vx * vx + vz * vz);
            if (rr > dR[k])
                continue;
            final float fw = vx * dDx[k] + vz * dDz[k], fs = vx * -dDz[k] + vz * dDx[k];
            final float ang = (float) Math.atan2(fs, fw);
            if (Math.abs(ang) > 1.25f)
                continue;
            // a lobed front: each distributary pushes its own lobe out; ragged at the edges
            final float lobes = 0.62f + 0.25f * (float) Math.cos(ang * dK[k] * 2.2f) + 0.18f * fbm(sub(s, 14), x, 0f, z, 0f, 2048, 3, 0.5f);
            final float edge = (1f - smoothstep(0.75f, 1.25f, Math.abs(ang) + 0.25f * fbm(sub(s, 15), x, 0f, z, 0f, 1536, 2, 0.5f)))
                * (1f - smoothstep(0.75f * lobes * dR[k], lobes * dR[k], rr));
            final float target = sea + 1f + 2f * (1f - rr / dR[k]) + 0.8f * fbm(sub(s, 12), x, 0f, z, 0f, 192, 2, 0.5f);
            if (hOut < target && hOut > sea - 160f) {
                hOut = lerp(hOut, target, edge);
                if (col.continent < 0.01f && hOut >= sea)
                    col.continent = 0.01f;
            }
            final int K = dK[k];
            for (int j = 0; j < K; j++) {
                final float aj = (j / (K - 1f) - 0.5f) * 1.5f + 0.18f * fbm(sub(s, 20 + j), (int) rr, 0f, k, 0f, 3000, 2, 0.5f);
                final float dp = Math.abs(rr * (float) Math.sin(ang - aj));
                final float cw = dW[k] * (0.45f + 0.35f * rr / dR[k]);
                if (dp < cw && rr > 0.05f * dR[k] && Math.abs(ang - aj) < 0.8f) {
                    hOut = Math.min(hOut, sea - 1.5f - 2.5f * (1f - dp / cw));
                    outKind = dKind[k];
                    riverV = Math.max(riverV, 1f - dp / cw);
                }
            }
        }
        // the big lakes: they fill the ground inside their rim, and a low bank closes gaps in it. Dry river beds end at a lake.
        final float[] shaped = new float[2];
        lakes.shape(x, z, hOut, outKind != 0 && water == water || bestW > 0f && bestD < bestW + 6f && water != water && (bestKind & (7 << 3)) != INTERMITTENT, shaped);
        if (shaped[0] > hOut)
            outKind = 0;
        hOut = shaped[0];
        if (shaped[1] == shaped[1] && (Float.isNaN(water) || water < shaped[1]))
            water = shaped[1];
        col.height = hOut;
        col.elevation = hOut - sea;
        col.river = Math.max(col.river, riverV);
        col.riverKind = outKind;
        if (water == water && water > sea)
            col.lakeLevel = water;
    }

    /** A binary min-heap of node indices keyed by height. */
    private static final class Heap {
        final int[] idx;
        final float[] key;
        int size;

        Heap(final int n) {
            idx = new int[n];
            key = new float[n];
        }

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
            final int top = idx[0];
            final int li = idx[--size];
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
}
