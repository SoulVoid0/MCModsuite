package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import dev.soulvoid.terravasta.core.planet.Climate;

/**
 * The abandoned cities of one continent (world shape 3) and the roads between them. Sites are picked from the river
 * network's nodes: flat lowland, not polar, best beside a big river or the coast, kept far apart. Roads join the
 * cities (a spanning tree plus a few shortcuts), routed over the node grid with A* so they follow valleys and keep off
 * steep slopes, lakes and the sea, then smoothed and graded. Immutable once built; thread safe.
 */
final class Civ {

    /** One city: centre, radius, ground height (Y), layout seed, street-grid angle. */
    static final class City {
        final float x, z, r;
        final int ground, seed;
        final float cos, sin;
        final int zone;

        City(final float x, final float z, final float r, final int ground, final int seed, final float angle, final int zone) {
            this.x = x;
            this.z = z;
            this.r = r;
            this.ground = ground;
            this.seed = seed;
            this.cos = (float) Math.cos(angle);
            this.sin = (float) Math.sin(angle);
            this.zone = zone;
        }
    }

    /** A graded road: points every {@link #STEP} blocks with the road bed height at each. */
    static final class Road {
        final float[] x, z, y;

        Road(final float[] x, final float[] z, final float[] y) {
            this.x = x;
            this.z = z;
            this.y = y;
        }
    }

    static final int STEP = 32;
    static final float ROAD_HALF = 3.5f;
    private static final int GRID = 256;

    private final int sea;
    final City[] cities;
    final Road[] roads;
    // road segment index: cell -> packed (road << 20 | point)
    private final int gx0, gz0, gnx, gnz;
    private final int[][] cells;

    interface Heights {
        /** Terrain height at (x, z) without rivers, lakes, cities or roads. */
        float at(int x, int z);
    }

    Civ(final int seed, final int sea, final int continent, final RiverNet net, final Heights heights) {
        final int s = sub(seed, 900 + continent);
        this.sea = sea;
        final int n = net.nx * net.nz;
        // ---- city sites
        final float[] score = new float[n];
        final Integer[] cand = new Integer[n];
        int nc = 0;
        int landCount = 0;
        for (int i = 0; i < n; i++) {
            if (!net.land[i])
                continue;
            landCount++;
            final float h = net.h[i];
            if (h < sea + 4f || h > sea + 260f || net.lake[i] == net.lake[i] || net.zone[i] == Climate.POLAR)
                continue;
            final int gx = i % net.nx, gz = i / net.nx;
            float relief = 0f, nearQ = 0f;
            boolean coast = false;
            for (int dz = -1; dz <= 1; dz++)
                for (int dx = -1; dx <= 1; dx++) {
                    final int ax = gx + dx, az = gz + dz;
                    if (ax < 0 || az < 0 || ax >= net.nx || az >= net.nz)
                        continue;
                    final int j = az * net.nx + ax;
                    if (!net.land[j])
                        coast = true;
                    else
                        relief = Math.max(relief, Math.abs(net.h[j] - h));
                    if (net.kind[j] != 0)
                        nearQ = Math.max(nearQ, net.q[j]);
                }
            if (relief > 45f)
                continue;
            float sc = 1f - relief / 60f;
            if (nearQ > 25f)
                sc += 0.8f + 0.25f * (float) Math.log10(nearQ);
            if (coast)
                sc += 1.1f;
            final int z = net.zone[i];
            if (z == Climate.TEMPERATE || z == Climate.TROPICAL)
                sc += 0.4f;
            if (z == Climate.DRY)
                sc -= 0.5f;
            sc += 0.6f * TerrainModel.rnd(s, i, 1, 1);
            score[i] = sc;
            cand[nc++] = i;
        }
        final Integer[] sorted = Arrays.copyOf(cand, nc);
        Arrays.sort(sorted, (a, b) -> Float.compare(score[b], score[a]));
        final int want = Math.max(4, Math.min(14, landCount / 1100));
        final List<City> list = new ArrayList<>();
        final float minSpacing = 42_000f;
        for (final int i : sorted) {
            if (list.size() >= want)
                break;
            final float x = net.px[i], z = net.pz[i];
            boolean ok = true;
            for (final City c : list)
                if (Math.hypot(c.x - x, c.z - z) < minSpacing) {
                    ok = false;
                    break;
                }
            if (!ok)
                continue;
            final int k = list.size();
            final float r = 450f + 650f * TerrainModel.rnd(s, k, 2, 1);
            final int ground = Math.max(sea + 2, Math.round(heights.at((int) x, (int) z)));
            list.add(new City(x, z, r, ground, sub(s, 1000 + k), (float) (TerrainModel.rnd(s, k, 2, 2) * Math.PI), net.zone[i]));
        }
        cities = list.toArray(new City[0]);

        // ---- roads: a spanning tree over the cities, plus shortcuts where a pair is far apart along the tree
        final int m = cities.length;
        final List<int[]> edges = new ArrayList<>();
        if (m > 1) {
            final boolean[] in = new boolean[m];
            final float[] best = new float[m];
            final int[] from = new int[m];
            Arrays.fill(best, Float.MAX_VALUE);
            best[0] = 0f;
            for (int it = 0; it < m; it++) {
                int u = -1;
                for (int i = 0; i < m; i++)
                    if (!in[i] && (u < 0 || best[i] < best[u]))
                        u = i;
                in[u] = true;
                if (it > 0)
                    edges.add(new int[] {from[u], u});
                for (int v = 0; v < m; v++) {
                    final float d = dist(cities[u], cities[v]);
                    if (!in[v] && d < best[v]) {
                        best[v] = d;
                        from[v] = u;
                    }
                }
            }
            // shortcuts: each city's nearest other city it is not yet joined to, if close
            for (int i = 0; i < m; i++) {
                int nb = -1;
                for (int j = 0; j < m; j++)
                    if (j != i && !joined(edges, i, j) && (nb < 0 || dist(cities[i], cities[j]) < dist(cities[i], cities[nb])))
                        nb = j;
                if (nb >= 0 && dist(cities[i], cities[nb]) < 160_000f && TerrainModel.rnd(s, i, 3, 1) < 0.5f)
                    edges.add(new int[] {i, nb});
            }
        }
        final List<Road> rl = new ArrayList<>();
        for (final int[] e : edges) {
            final Road r = route(net, cities[e[0]], cities[e[1]], heights, sea);
            if (r != null)
                rl.add(r);
        }
        roads = rl.toArray(new Road[0]);

        // ---- index the road points
        float minX = Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (final Road r : roads)
            for (int i = 0; i < r.x.length; i++) {
                minX = Math.min(minX, r.x[i]);
                maxX = Math.max(maxX, r.x[i]);
                minZ = Math.min(minZ, r.z[i]);
                maxZ = Math.max(maxZ, r.z[i]);
            }
        if (roads.length == 0) {
            gx0 = gz0 = 0;
            gnx = gnz = 0;
            cells = new int[0][];
            return;
        }
        gx0 = Math.floorDiv((int) minX, GRID) - 1;
        gz0 = Math.floorDiv((int) minZ, GRID) - 1;
        gnx = Math.floorDiv((int) maxX, GRID) - gx0 + 2;
        gnz = Math.floorDiv((int) maxZ, GRID) - gz0 + 2;
        final int[] count = new int[gnx * gnz];
        for (int pass = 0; pass < 2; pass++) {
            for (int ri = 0; ri < roads.length; ri++) {
                final Road r = roads[ri];
                for (int i = 0; i + 1 < r.x.length; i++) {
                    // a segment touches the cells of both its ends (segments are shorter than a cell)
                    final int ax = Math.floorDiv((int) r.x[i], GRID) - gx0, az = Math.floorDiv((int) r.z[i], GRID) - gz0;
                    for (int dz = -1; dz <= 1; dz++)
                        for (int dx = -1; dx <= 1; dx++) {
                            final int cx = ax + dx, cz = az + dz;
                            if (cx < 0 || cz < 0 || cx >= gnx || cz >= gnz)
                                continue;
                            final int c = cz * gnx + cx;
                            if (pass == 0)
                                count[c]++;
                            else
                                cellsTmp[c][--count[c]] = ri << 20 | i;
                        }
                }
            }
            if (pass == 0) {
                cellsTmp = new int[gnx * gnz][];
                for (int c = 0; c < count.length; c++)
                    cellsTmp[c] = count[c] == 0 ? EMPTY : new int[count[c]];
            }
        }
        cells = cellsTmp;
        cellsTmp = null;
    }

    private int[][] cellsTmp;
    private static final int[] EMPTY = {};

    private static boolean joined(final List<int[]> edges, final int a, final int b) {
        for (final int[] e : edges)
            if (e[0] == a && e[1] == b || e[0] == b && e[1] == a)
                return true;
        return false;
    }

    private static float dist(final City a, final City b) {
        return (float) Math.hypot(a.x - b.x, a.z - b.z);
    }

    private static int nearestNode(final RiverNet net, final float x, final float z) {
        final int gx = Math.max(0, Math.min(net.nx - 1, Math.floorDiv((int) x, RiverNet.CELL) - net.ox));
        final int gz = Math.max(0, Math.min(net.nz - 1, Math.floorDiv((int) z, RiverNet.CELL) - net.oz));
        return gz * net.nx + gx;
    }

    /** A* over the node grid: distance, climbing and river crossings cost; sea and lakes are closed. */
    private static Road route(final RiverNet net, final City a, final City b, final Heights heights, final int sea) {
        final int n = net.nx * net.nz;
        final int start = nearestNode(net, a.x, a.z), goal = nearestNode(net, b.x, b.z);
        final float[] g = new float[n];
        Arrays.fill(g, Float.MAX_VALUE);
        final int[] prev = new int[n];
        final boolean[] closed = new boolean[n];
        final MinHeap open = new MinHeap(n * 2);
        g[start] = 0f;
        open.push(start, 0f);
        final int[] dx = {1, -1, 0, 0, 1, 1, -1, -1}, dz = {0, 0, 1, -1, 1, -1, 1, -1};
        int found = -1, expanded = 0;
        while (open.size > 0) {
            final int c = open.pop();
            if (closed[c])
                continue;
            closed[c] = true;
            if (c == goal) {
                found = c;
                break;
            }
            if (++expanded > 120_000)
                break;
            final int cx = c % net.nx, cz = c / net.nx;
            for (int k = 0; k < 8; k++) {
                final int ax = cx + dx[k], az = cz + dz[k];
                if (ax < 0 || az < 0 || ax >= net.nx || az >= net.nz)
                    continue;
                final int j = az * net.nx + ax;
                if (closed[j] || (!net.land[j] && j != goal) || net.lake[j] == net.lake[j])
                    continue;
                final float len = (float) Math.hypot(net.px[j] - net.px[c], net.pz[j] - net.pz[c]);
                final float climb = Math.abs(net.h[j] - net.h[c]) / len;
                float cost = len * (1f + 60f * climb + 900f * climb * climb);
                if (net.kind[j] != 0 && net.q[j] > 200f)
                    cost += 1500f; // a big bridge
                final float ng = g[c] + cost;
                if (ng < g[j]) {
                    g[j] = ng;
                    prev[j] = c;
                    open.push(j, ng + (float) Math.hypot(net.px[goal] - net.px[j], net.pz[goal] - net.pz[j]));
                }
            }
        }
        if (found < 0)
            return null;
        // the path from city edge to city edge, through the nodes
        final List<float[]> pts = new ArrayList<>();
        pts.add(new float[] {b.x, b.z});
        for (int c = prev[goal]; c != start; c = prev[c])
            pts.add(new float[] {net.px[c], net.pz[c]});
        pts.add(new float[] {a.x, a.z});
        // smooth twice (Chaikin), keeping the ends
        List<float[]> sm = pts;
        for (int it = 0; it < 3; it++) {
            final List<float[]> o = new ArrayList<>();
            o.add(sm.get(0));
            for (int i = 0; i + 1 < sm.size(); i++) {
                final float[] p = sm.get(i), q = sm.get(i + 1);
                o.add(new float[] {0.75f * p[0] + 0.25f * q[0], 0.75f * p[1] + 0.25f * q[1]});
                o.add(new float[] {0.25f * p[0] + 0.75f * q[0], 0.25f * p[1] + 0.75f * q[1]});
            }
            o.add(sm.get(sm.size() - 1));
            sm = o;
        }
        // resample every STEP blocks, from the edge of one city to the edge of the other
        final List<float[]> rs = new ArrayList<>();
        float carry = 0f;
        for (int i = 0; i + 1 < sm.size(); i++) {
            final float[] p = sm.get(i), q = sm.get(i + 1);
            final float l = (float) Math.hypot(q[0] - p[0], q[1] - p[1]);
            float t = carry;
            while (t < l) {
                final float x = p[0] + (q[0] - p[0]) * t / l, z = p[1] + (q[1] - p[1]) * t / l;
                rs.add(new float[] {x, z});
                t += STEP;
            }
            carry = t - l;
        }
        if (rs.size() < 2)
            return null;
        final int np = rs.size();
        final float[] x = new float[np], z = new float[np], raw = new float[np], y = new float[np];
        for (int i = 0; i < np; i++) {
            x[i] = rs.get(i)[0];
            z[i] = rs.get(i)[1];
            raw[i] = Math.max(sea + 1f, heights.at((int) x[i], (int) z[i]));
        }
        // grade: a moving average (about 300 blocks), pinned to the city grounds at the ends
        final int win = 10;
        for (int i = 0; i < np; i++) {
            float sum = 0f;
            int c = 0;
            for (int j = Math.max(0, i - win); j <= Math.min(np - 1, i + win); j++) {
                sum += raw[j];
                c++;
            }
            y[i] = sum / c;
        }
        for (int i = 0; i < np; i++) {
            final float da = (float) Math.hypot(x[i] - a.x, z[i] - a.z), db = (float) Math.hypot(x[i] - b.x, z[i] - b.z);
            y[i] = lerp(y[i], a.ground, 1f - smoothstep(a.r * 0.9f, a.r * 1.6f, da));
            y[i] = lerp(y[i], b.ground, 1f - smoothstep(b.r * 0.9f, b.r * 1.6f, db));
            y[i] = Math.max(y[i], sea + 1f);
        }
        return new Road(x, z, y);
    }

    // ------------------------------------------------------------------ per column

    /** City whose ground covers (x, z) (within 1.2 r), or null. */
    City city(final int x, final int z) {
        for (final City c : cities) {
            final float dx = x - c.x, dz = z - c.z;
            if (dx * dx + dz * dz < c.r * c.r * 1.44f)
                return c;
        }
        return null;
    }

    /** Nearest road point: fills {@code out} with distance, bed height, and direction (dx, dz); false if none near. */
    boolean road(final int x, final int z, final float range, final float[] out) {
        if (cells.length == 0)
            return false;
        final int cx = Math.floorDiv(x, GRID) - gx0, cz = Math.floorDiv(z, GRID) - gz0;
        if (cx < 0 || cz < 0 || cx >= gnx || cz >= gnz)
            return false;
        float best = range;
        boolean any = false;
        for (final int packed : cells[cz * gnx + cx]) {
            final Road r = roads[packed >>> 20];
            final int i = packed & 0xfffff;
            final float ax = r.x[i], az = r.z[i], ex = r.x[i + 1] - ax, ez = r.z[i + 1] - az;
            final float l2 = ex * ex + ez * ez;
            final float t = l2 > 0f ? clamp(((x - ax) * ex + (z - az) * ez) / l2, 0f, 1f) : 0f;
            final float qx = ax + ex * t - x, qz = az + ez * t - z;
            final float d = (float) Math.sqrt(qx * qx + qz * qz);
            if (d < best) {
                best = d;
                any = true;
                out[0] = d;
                out[1] = lerp(r.y[i], r.y[i + 1], t);
                final float l = (float) Math.sqrt(l2);
                out[2] = l > 0f ? ex / l : 1f;
                out[3] = l > 0f ? ez / l : 0f;
            }
        }
        return any;
    }

    /** Flattens city ground and grades road beds into {@code col} (before rivers carve their channels). */
    void apply(final int x, final int z, final Column col, final float[] tmp) {
        final City c = city(x, z);
        if (c != null) {
            final float d = (float) Math.hypot(x - c.x, z - c.z);
            final float w = 1f - smoothstep(0.88f * c.r, 1.2f * c.r, d);
            col.height = lerp(col.height, c.ground, w);
            col.elevation = col.height - sea;
            if (d < c.r * 0.9f)
                col.city = 1;
        }
        if (road(x, z, ROAD_HALF + 40f, tmp)) {
            final float d = tmp[0], y = tmp[1];
            final float dh = Math.abs(col.height - y);
            final float w = 1f - smoothstep(ROAD_HALF + 1f, ROAD_HALF + 3f + dh * 1.2f, d);
            if (w > 0f) {
                col.height = lerp(col.height, y, w);
                col.elevation = col.height - sea;
                if (d < ROAD_HALF + 0.5f)
                    col.road = 1f;
            }
        }
    }

    /** Smallest heap of int keyed by float (duplicates allowed). */
    private static final class MinHeap {
        int[] idx;
        float[] key;
        int size;

        MinHeap(final int cap) {
            idx = new int[cap];
            key = new float[cap];
        }

        void push(final int i, final float k) {
            if (size == idx.length) {
                idx = Arrays.copyOf(idx, size * 2);
                key = Arrays.copyOf(key, size * 2);
            }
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
