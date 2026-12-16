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

    /** One farmstead: an axis-aligned rectangle (corner, size), its ground height and its look ({@link FarmPlan}). */
    static final class Farm {
        final int x0, z0, w, d, ground, seed, corner;
        final boolean rowsX, spruce, redBarn;

        Farm(final int x0, final int z0, final int w, final int d, final int ground, final int seed) {
            this.x0 = x0;
            this.z0 = z0;
            this.w = w;
            this.d = d;
            this.ground = ground;
            this.seed = seed;
            final int h = hash(seed);
            corner = h & 3;
            rowsX = (h & 4) != 0;
            spruce = (h & 8) != 0;
            redBarn = (h & 48) != 0;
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
    /** Longest road query range ({@link #apply}: ROAD_HALF + 40) plus a segment, rounded up. */
    private static final int REACH = 80;

    private final int sea;
    final City[] cities;
    final Road[] roads;
    // road segment index, sparse: 256-block cell key -> packed (road << 20 | point), open addressing
    private final long[] keys;
    private final int[][] cells;
    private final int mask;
    final Farm[] farms;
    // farm index: 512-block cell key -> farm ids, open addressing
    private final long[] fkeys;
    private final int[][] fcells;
    private final int fmask;
    private static final int FGRID = 512;
    /** Blocks over which a farm's level ground blends into the land around it. */
    static final float FARM_BLEND = 24f;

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
            // beside rivers, never in their valleys: a valley carved after the city would sink its ground
            if (net.kind[i] != 0 || riverWithin(net, i, RIVER_CLEAR))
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
        // land area in 4096-block cells: one city per ~1100 of them, 4..40 a continent
        final float af = (net.cell / 4096f) * (net.cell / 4096f);
        final int want = Math.max(4, Math.min(40, Math.round(landCount * af / 1100f)));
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

        // ---- index the road points (sparse: a continent's roads can span over a million blocks)
        final java.util.HashMap<Long, int[]> idx = new java.util.HashMap<>();
        for (int ri = 0; ri < roads.length; ri++) {
            final Road r = roads[ri];
            for (int i = 0; i + 1 < r.x.length; i++) {
                // every cell a query could reach this segment from: within the longest query range plus one segment
                final int px = (int) r.x[i], pz = (int) r.z[i];
                final int x0 = Math.floorDiv(px - REACH, GRID), x1 = Math.floorDiv(px + REACH, GRID);
                final int z0 = Math.floorDiv(pz - REACH, GRID), z1 = Math.floorDiv(pz + REACH, GRID);
                for (int cz = z0; cz <= z1; cz++)
                    for (int cx = x0; cx <= x1; cx++) {
                        final long k = cellKey(cx, cz);
                        int[] a = idx.get(k);
                        if (a == null)
                            idx.put(k, a = new int[6]);
                        else if (a[0] + 1 == a.length)
                            idx.put(k, a = Arrays.copyOf(a, a.length * 2));
                        a[++a[0]] = ri << 20 | i;
                    }
            }
        }
        final int cap = idx.isEmpty() ? 0 : Integer.highestOneBit(idx.size() * 2) * 2;
        keys = new long[cap];
        cells = new int[cap][];
        mask = cap - 1;
        for (final java.util.Map.Entry<Long, int[]> e : idx.entrySet()) {
            final long k = e.getKey();
            int slot = slot(k);
            while (cells[slot] != null)
                slot = slot + 1 & mask;
            keys[slot] = k;
            cells[slot] = Arrays.copyOfRange(e.getValue(), 1, e.getValue()[0] + 1);
        }

        // ---- farms: farmsteads round every city and along the roads, on flat, farmable land away from rivers
        final List<Farm> fl = new ArrayList<>();
        final Column tc = new Column();
        final float[] tmp = new float[4];
        for (int ci = 0; ci < cities.length; ci++) {
            final City c = cities[ci];
            for (int t = 0; t < 16; t++) {
                final double ang = TerrainModel.rnd(s, ci, 40 + t, 1) * Math.PI * 2;
                final float dd = c.r * 1.3f + 150f + TerrainModel.rnd(s, ci, 40 + t, 2) * 3200f;
                tryFarm(fl, net, heights, tc, tmp, c.x + (float) Math.cos(ang) * dd, c.z + (float) Math.sin(ang) * dd, 0f, 0f,
                    sub(s, 5000 + ci * 64 + t));
            }
        }
        for (int ri = 0; ri < roads.length; ri++) {
            final Road r = roads[ri];
            for (int i = 40; i + 41 < r.x.length; i += 60) {
                if (TerrainModel.rnd(s, ri, i, 3) > 0.7f)
                    continue;
                float ex = r.x[i + 1] - r.x[i], ez = r.z[i + 1] - r.z[i];
                final float l = (float) Math.hypot(ex, ez);
                if (l <= 0f)
                    continue;
                final float side = TerrainModel.rnd(s, ri, i, 4) < 0.5f ? 1f : -1f;
                tryFarm(fl, net, heights, tc, tmp, r.x[i], r.z[i], -ez / l * side, ex / l * side, sub(s, 7000 + ri * 4096 + i));
            }
        }
        farms = fl.toArray(new Farm[0]);
        final java.util.HashMap<Long, int[]> fidx = new java.util.HashMap<>();
        for (int fi = 0; fi < farms.length; fi++) {
            final Farm f = farms[fi];
            final int b = (int) FARM_BLEND + 1;
            for (int cz = Math.floorDiv(f.z0 - b, FGRID); cz <= Math.floorDiv(f.z0 + f.d + b, FGRID); cz++)
                for (int cx = Math.floorDiv(f.x0 - b, FGRID); cx <= Math.floorDiv(f.x0 + f.w + b, FGRID); cx++) {
                    final long k = cellKey(cx, cz);
                    int[] a = fidx.get(k);
                    if (a == null)
                        fidx.put(k, a = new int[4]);
                    else if (a[0] + 1 == a.length)
                        fidx.put(k, a = Arrays.copyOf(a, a.length * 2));
                    a[++a[0]] = fi;
                }
        }
        final int fcap = fidx.isEmpty() ? 0 : Integer.highestOneBit(fidx.size() * 2) * 2;
        fkeys = new long[fcap];
        fcells = new int[fcap][];
        fmask = fcap - 1;
        for (final java.util.Map.Entry<Long, int[]> e : fidx.entrySet()) {
            final long k = e.getKey();
            int slot = (int) (k * 0x9E3779B97F4A7C15L >>> 32) & fmask;
            while (fcells[slot] != null)
                slot = slot + 1 & fmask;
            fkeys[slot] = k;
            fcells[slot] = Arrays.copyOfRange(e.getValue(), 1, e.getValue()[0] + 1);
        }
    }

    private static final int MAX_FARMS = 2000;

    /**
     * Places a farm near (x, z), pushed out along (nx, nz) (a road's side) past its own size, if the ground there is
     * level, farmable (not polar or desert), dry, clear of rivers' valleys, lakes, cities, roads and other farms.
     */
    private void tryFarm(final List<Farm> fl, final RiverNet net, final Heights heights, final Column tc, final float[] tmp, float x, float z,
                         final float nx, final float nz, final int seed) {
        if (fl.size() >= MAX_FARMS)
            return;
        final float r1 = (hash(sub(seed, 1)) >>> 8) * 0x1.0p-24f, r2 = (hash(sub(seed, 2)) >>> 8) * 0x1.0p-24f;
        final int w = 120 + (int) (r1 * 110f), d = 96 + (int) (r2 * 80f);
        final float half = (float) Math.hypot(w, d) * 0.5f;
        if (nx != 0f || nz != 0f) {
            final float off = half + 20f + 90f * ((hash(sub(seed, 3)) >>> 8) * 0x1.0p-24f);
            x += nx * off;
            z += nz * off;
        }
        final int x0 = Math.round(x - w * 0.5f), z0 = Math.round(z - d * 0.5f);
        final int node = nearestNode(net, x, z);
        if (!net.land[node] || net.zone[node] == Climate.POLAR || net.zone[node] == Climate.DRY)
            return;
        for (final City c : cities)
            if (Math.hypot(c.x - x, c.z - z) < c.r * 1.25f + half + 60f)
                return;
        for (final Farm f : fl)
            if (x0 < f.x0 + f.w + 60 && f.x0 < x0 + w + 60 && z0 < f.z0 + f.d + 60 && f.z0 < z0 + d + 60)
                return;
        if (road(Math.round(x), Math.round(z), half + 12f, tmp))
            return;
        // level ground: 5 x 5 samples within 10 blocks of each other; none touched by a river or a lake
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE, sum = 0f;
        for (int j = 0; j < 5; j++)
            for (int i = 0; i < 5; i++) {
                final int px = x0 + i * (w - 1) / 4, pz = z0 + j * (d - 1) / 4;
                final float h = heights.at(px, pz);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
                sum += h;
                if (hi - lo > 10f || lo < sea + 3f)
                    return;
                tc.height = h;
                tc.elevation = h - sea;
                tc.lakeLevel = Float.NaN;
                tc.riverKind = 0;
                tc.river = 0f;
                net.apply(px, pz, tc);
                if (Math.abs(tc.height - h) > 1.5f || tc.lakeLevel == tc.lakeLevel || tc.riverKind != 0)
                    return;
            }
        fl.add(new Farm(x0, z0, w, d, Math.round(sum / 25f), seed));
    }

    /** The farm whose ground (with its blend margin) covers (x, z), or null. */
    Farm farm(final int x, final int z) {
        if (fcells.length == 0)
            return null;
        final long k = cellKey(Math.floorDiv(x, FGRID), Math.floorDiv(z, FGRID));
        for (int slot = (int) (k * 0x9E3779B97F4A7C15L >>> 32) & fmask; fcells[slot] != null; slot = slot + 1 & fmask)
            if (fkeys[slot] == k) {
                for (final int fi : fcells[slot]) {
                    final Farm f = farms[fi];
                    if (x > f.x0 - FARM_BLEND && x < f.x0 + f.w + FARM_BLEND && z > f.z0 - FARM_BLEND && z < f.z0 + f.d + FARM_BLEND)
                        return f;
                }
                return null;
            }
        return null;
    }

    /** True if a farm lies within {@code margin} blocks of (x, z). */
    boolean farmNear(final int x, final int z, final float margin) {
        for (final Farm f : farms)
            if (x > f.x0 - margin && x < f.x0 + f.w + margin && z > f.z0 - margin && z < f.z0 + f.d + margin)
                return true;
        return false;
    }

    /** Marks city and farm ground in a coarse far column, without changing its height. */
    void mark(final int x, final int z, final Column col) {
        final City c = city(x, z);
        final float cd = c == null ? Float.MAX_VALUE : (float) Math.hypot(x - c.x, z - c.z);
        if (c != null && cd < c.r * 0.9f) {
            col.city = 1;
            col.cityT = cd / c.r;
        }
        final Farm f = farm(x, z);
        if (f != null) {
            final int k = FarmPlan.kind(f, x, z);
            if (k >= 0)
                col.farm = 1 + k;
        }
    }

    private static long cellKey(final int cx, final int cz) {
        return (long) cx << 32 ^ cz & 0xffffffffL;
    }

    private int slot(final long k) {
        return (int) (k * 0x9E3779B97F4A7C15L >>> 32) & mask;
    }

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

    /** Clearance from a city centre to a river's straight course: the biggest city (1.25 r), a valley and a big bend. */
    private static final float RIVER_CLEAR = 1_400f + 1_000f + 1_600f;

    /** True if a river segment of node i or its neighbours runs within {@code d} blocks of node i (chord distance). */
    private static boolean riverWithin(final RiverNet net, final int i, final float d) {
        final int gx = i % net.nx, gz = i / net.nx;
        final float x = net.px[i], z = net.pz[i];
        for (int dz = -2; dz <= 2; dz++)
            for (int dx = -2; dx <= 2; dx++) {
                final int ax = gx + dx, az = gz + dz;
                if (ax < 0 || az < 0 || ax >= net.nx || az >= net.nz)
                    continue;
                final int j = az * net.nx + ax, r = net.recv[j];
                if (net.kind[j] == 0 || r < 0)
                    continue;
                final float ex = net.px[r] - net.px[j], ez = net.pz[r] - net.pz[j], l2 = ex * ex + ez * ez;
                final float t = l2 > 0f ? clamp(((x - net.px[j]) * ex + (z - net.pz[j]) * ez) / l2, 0f, 1f) : 0f;
                if (Math.hypot(net.px[j] + ex * t - x, net.pz[j] + ez * t - z) < d)
                    return true;
            }
        return false;
    }

    private static int nearestNode(final RiverNet net, final float x, final float z) {
        final int gx = Math.max(0, Math.min(net.nx - 1, Math.floorDiv((int) x, net.cell) - net.ox));
        final int gz = Math.max(0, Math.min(net.nz - 1, Math.floorDiv((int) z, net.cell) - net.oz));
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
        final long k = cellKey(Math.floorDiv(x, GRID), Math.floorDiv(z, GRID));
        int slot = slot(k);
        int[] list = EMPTY;
        for (; cells[slot] != null; slot = slot + 1 & mask)
            if (keys[slot] == k) {
                list = cells[slot];
                break;
            }
        float best = range;
        boolean any = false;
        for (final int packed : list) {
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
            if (d < c.r * 0.9f) {
                col.city = 1;
                col.cityT = d / c.r;
            }
        }
        final Farm f = farm(x, z);
        if (f != null) {
            final float ox = Math.max(Math.max(f.x0 - x, x - (f.x0 + f.w - 1)), 0), oz = Math.max(Math.max(f.z0 - z, z - (f.z0 + f.d - 1)), 0);
            final float out = (float) Math.sqrt(ox * ox + oz * oz);
            final float w = 1f - smoothstep(0f, FARM_BLEND, out);
            col.height = lerp(col.height, f.ground, w);
            col.elevation = col.height - sea;
            if (out == 0f)
                col.farm = 1 + FarmPlan.kind(f, x, z);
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
