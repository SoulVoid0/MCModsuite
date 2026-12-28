package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import dev.soulvoid.terravasta.core.planet.Climate;

/**
 * The abandoned roads of one continent (world shape 3), one connected network on a lattice of junctions (one per cell
 * of the river network, placed on dry ground away from the rivers):
 * <ul>
 * <li><b>highways</b> join the cities: a spanning tree over all of them, a few shortcuts and one route between the two
 * cities farthest apart, found with A* and sharing each other's course, so trunk roads run right across the
 * continent;</li>
 * <li><b>country roads</b> branch off the highways: every junction is led to the nearest highway along the cheapest
 * way, so no road starts or ends in the void; some join up into loops.</li>
 * </ul>
 * The network (which junctions are joined) is built once; the course and grade of a road between two junctions is
 * worked out when something near it is first asked for. All roads through a junction meet at the same point, height and
 * direction. Lanes to single buildings are added by {@link Rural}. Thread safe.
 */
final class RoadNet {

    static final int LANE = 0, COUNTRY = 1, HIGHWAY = 2;
    /** Half width of the road surface by class (blocks). */
    static final float[] HALF = {1.6f, 3.5f, 8.5f};
    static final int STEP = 32, LANE_STEP = 12;
    /** How far past its surface a road grades the ground. */
    static final float REACH = 50f;
    /** Steepest a road climbs, by class, unless its two ends leave it no choice. Where the land is steeper it runs through a tunnel. */
    static final float[] SLOPE = {0.30f, 0.15f, 0.11f};

    /** How much steeper a road may get where it would fall behind the mountainside otherwise. */
    private static final float HARD = 1.6f;

    /** Whether a road runs under ground that lies {@code cover} blocks above its bed: 0 in a cutting, 1 in a tunnel, between them at the portals. */
    static float under(final float cover) {
        return smoothstep(17f, 22f, cover);
    }

    /** A graded road: points every {@code step} blocks with the road bed height at each. */
    static final class Road {
        final int cls;
        final float step;
        /** Positions as doubles: a float is two blocks coarse at the edge of the largest planets. */
        final double[] x, z;
        final float[] y;
        /** How far the natural ground lies above the bed at each point (negative: below it). */
        final float[] cover;
        final double minX, minZ, maxX, maxZ;
        /** Laid with gravel instead of asphalt: the lanes and side roads, as opposed to the roads between the cities. */
        final boolean gravel;

        Road(final int cls, final boolean gravel, final float step, final double[] x, final double[] z, final float[] y, final float[] cover) {
            this.cls = cls;
            this.gravel = gravel;
            this.step = step;
            this.x = x;
            this.z = z;
            this.y = y;
            this.cover = cover;
            double x0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
            for (int i = 0; i < x.length; i++) {
                x0 = Math.min(x0, x[i]);
                x1 = Math.max(x1, x[i]);
                z0 = Math.min(z0, z[i]);
                z1 = Math.max(z1, z[i]);
            }
            minX = x0;
            minZ = z0;
            maxX = x1;
            maxZ = z1;
        }

        /** True where the road lies more or less on the ground at point {@code i}, so something can stand or branch off beside it. */
        boolean open(final int i) {
            return cover[i] < 9f && cover[i] > -7f;
        }

        /** The deepest the road runs under the ground anywhere. */
        float deepest() {
            float m = -Float.MAX_VALUE;
            for (final float c : cover)
                m = Math.max(m, c);
            return m;
        }

        /** Distance from (px, pz) to this road, or {@code max} if it is farther. Fills {@code at} with the nearest point's index if given. */
        float dist(final double px, final double pz, final float max, final int[] at) {
            if (px < minX - max || px > maxX + max || pz < minZ - max || pz > maxZ + max)
                return max;
            float best = max * max;
            for (int i = 0; i + 1 < x.length; i++) {
                final float ex = (float) (x[i + 1] - x[i]), ez = (float) (z[i + 1] - z[i]), rx = (float) (px - x[i]), rz = (float) (pz - z[i]);
                final float l2 = ex * ex + ez * ez;
                final float t = l2 > 0f ? clamp((rx * ex + rz * ez) / l2, 0f, 1f) : 0f;
                final float qx = rx - ex * t, qz = rz - ez * t, d = qx * qx + qz * qz;
                if (d < best) {
                    best = d;
                    if (at != null)
                        at[0] = t < 0.5f ? i : i + 1;
                }
            }
            return (float) Math.sqrt(best);
        }
    }

    interface Heights {
        /** Terrain height at (x, z) without rivers, lakes, cities or roads. */
        float at(int x, int z);
    }

    /** Extra cost of leading a road through (x, z): farms, buildings, cities, lakes, places outside an area. */
    interface Obstacle {
        float cost(double x, double z);
    }

    // the four directions edges are stored under (the other four are the same edges from the other end)
    private static final int[] DX = {1, 0, 1, -1}, DZ = {0, 1, 1, 1};

    private final int s, sea;
    private final RiverNet net;
    /** The land as nature made it, and as the cities have levelled it (that needs their layouts, so only for roads being built). */
    final Heights raw;
    private final Heights heights;
    /** Cost of a place where one of the terrain model's own (small) lakes may lie. */
    private final Obstacle lakes;
    private final Civ.City[] cities;
    final int nx, nz;
    /** Junctions: position, terrain height; {@link #open} false where no road can go. */
    final float[] px, pz, h;
    final boolean[] open;
    /** The city at a junction, or -1. */
    final int[] cityAt;
    /** Road class + 1 per edge (junction * 4 + direction), 0 where there is no road. */
    final byte[] edges;

    private final ConcurrentHashMap<Integer, Road> roads = new ConcurrentHashMap<>();
    private final Object[] locks = new Object[64];

    RoadNet(final int seed, final int sea, final RiverNet net, final Civ.City[] cities, final Heights raw, final Heights heights, final Obstacle lakes) {
        this.s = sub(seed, 41);
        this.sea = sea;
        this.net = net;
        this.cities = cities;
        this.raw = raw;
        this.heights = heights;
        this.lakes = lakes;
        nx = net.nx;
        nz = net.nz;
        for (int i = 0; i < locks.length; i++)
            locks[i] = new Object();
        final int n = nx * nz;
        px = new float[n];
        pz = new float[n];
        h = new float[n];
        open = new boolean[n];
        edges = new byte[n * 4];
        cityAt = new int[n];
        Arrays.fill(cityAt, -1);
        for (int c = 0; c < cities.length; c++)
            cityAt[node(cities[c].x, cities[c].z)] = c;
        // a junction per land cell: the driest and lowest of a few places, clear of the rivers and of the cities
        IntStream.range(0, n).parallel().forEach(i -> {
            if (cityAt[i] >= 0) {
                final Civ.City c = cities[cityAt[i]];
                px[i] = c.x;
                pz[i] = c.z;
                h[i] = c.ground;
                open[i] = true;
                return;
            }
            if (!net.land[i])
                return;
            final Column t = new Column();
            final int gx = i % nx + net.ox, gz = i / nx + net.oz;
            float best = Float.MAX_VALUE, lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            // four places will do in ordinary country; between mountains and fjords more are tried, to find a valley floor
            for (int k = 0; k < 12 && (k < 4 || hi - lo > 130f || hi < sea + 3f); k++) {
                final double x = (gx + 0.2 + 0.6 * TerrainModel.rnd(s, gx, gz, 2 * k + 1)) * net.cell;
                final double z = (gz + 0.2 + 0.6 * TerrainModel.rnd(s, gx, gz, 2 * k + 2)) * net.cell;
                float g = raw.at((int) x, (int) z);
                for (final Civ.City c : cities) // main roads run right through the cities, on their level ground
                    if (Math.hypot(x - c.x, z - c.z) < c.reach && c.outline(x, z) < 1f && c.unfit(g) < 1f)
                        g = c.ground;
                lo = Math.min(lo, g);
                hi = Math.max(hi, g);
                if (g < sea + 3f)
                    continue;
                final float cost = 0.5f * g + water(x, z, g, t) + 0.25f * Math.max(0f, 1_600f - riverDist(i, x, z));
                if (cost < best) {
                    best = cost;
                    px[i] = (float) x;
                    pz[i] = (float) z;
                    h[i] = g;
                    open[i] = true;
                }
            }
        });
        highways();
        countryRoads();
    }

    /** Junction (cell) index of block (x, z), clamped to the lattice. */
    int node(final double x, final double z) {
        final int gx = Math.max(0, Math.min(nx - 1, Math.floorDiv((int) x, net.cell) - net.ox));
        final int gz = Math.max(0, Math.min(nz - 1, Math.floorDiv((int) z, net.cell) - net.oz));
        return gz * nx + gx;
    }

    /** Neighbour of junction {@code i} in direction 0..7 (4..7 are the opposites of 0..3), or -1. */
    int step(final int i, final int dir) {
        final int sg = dir < 4 ? 1 : -1;
        final int ax = i % nx + sg * DX[dir & 3], az = i / nx + sg * DZ[dir & 3];
        return ax < 0 || az < 0 || ax >= nx || az >= nz ? -1 : az * nx + ax;
    }

    /** Index of the edge leaving junction {@code i} in direction 0..7 (its neighbour there must exist). */
    int edge(final int i, final int dir) {
        return dir < 4 ? i * 4 + dir : step(i, dir) * 4 + (dir & 3);
    }

    /** Class of the road leaving junction {@code i} in direction 0..7, or -1. */
    int cls(final int i, final int dir) {
        return step(i, dir) < 0 ? -1 : edges[edge(i, dir)] - 1;
    }

    /** How many roads meet at junction {@code i}. */
    int degree(final int i) {
        int k = 0;
        for (int d = 0; d < 8; d++)
            if (cls(i, d) >= 0)
                k++;
        return k;
    }

    private int dirTo(final int i, final int j) {
        for (int k = 0; k < 8; k++)
            if (step(i, k) == j)
                return k;
        throw new IllegalStateException("not neighbours");
    }

    // ------------------------------------------------------------------ the network

    /** Penalty for water at (x, z) whose dry ground is {@code g}: lakes, rivers, river valleys. Leaves the wet column in {@code t}. */
    private float water(final double x, final double z, final float g, final Column t) {
        wet(x, z, g, t);
        float c = 0f;
        if (t.lakeLevel == t.lakeLevel)
            c += t.riverKind != 0 ? 500f : 4_000f;
        else if (t.riverKind != 0)
            c += 300f;
        c += Math.min(400f, 8f * Math.max(0f, g - t.height));
        return c + lakes.cost(x, z);
    }

    /** The valley floor at (x, z), {@code g} where there is none. */
    private float valley(final double x, final double z, final float g, final Column t) {
        wet(x, z, g, t);
        return t.riverKind != 0 || t.lakeLevel == t.lakeLevel ? g : t.height;
    }

    private void wet(final double x, final double z, final float g, final Column t) {
        t.height = g;
        t.elevation = g - sea;
        t.lakeLevel = Float.NaN;
        t.riverKind = 0;
        t.river = 0f;
        t.continent = 0.5f;
        net.apply((int) x, (int) z, t);
    }

    /** Distance from (x, z) in cell {@code i} to the nearest river course (straight between its nodes). */
    private float riverDist(final int i, final double x, final double z) {
        final int gx = i % nx, gz = i / nx;
        float best = Float.MAX_VALUE;
        for (int dz = -2; dz <= 2; dz++)
            for (int dx = -2; dx <= 2; dx++) {
                final int ax = gx + dx, az = gz + dz;
                if (ax < 0 || az < 0 || ax >= nx || az >= nz)
                    continue;
                final int j = az * nx + ax, r = net.recv[j];
                if (net.kind[j] != 0 && r >= 0)
                    best = Math.min(best, segDist(x, z, net.px[j], net.pz[j], net.px[r], net.pz[r]));
            }
        return best;
    }

    static float segDist(final double x, final double z, final double ax, final double az, final double bx, final double bz) {
        final float ex = (float) (bx - ax), ez = (float) (bz - az), l2 = ex * ex + ez * ez;
        final float t = l2 > 0f ? clamp((float) (((x - ax) * ex + (z - az) * ez) / l2), 0f, 1f) : 0f;
        final double qx = ax + ex * t - x, qz = az + ez * t - z;
        return (float) Math.sqrt(qx * qx + qz * qz);
    }

    /** How many rivers lie between junctions i and j (straight lines crossing). */
    private int crossings(final int i, final int j) {
        final int gx = i % nx, gz = i / nx;
        int c = 0;
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                final int ax = gx + dx, az = gz + dz;
                if (ax < 0 || az < 0 || ax >= nx || az >= nz)
                    continue;
                final int k = az * nx + ax, r = net.recv[k];
                if (net.kind[k] != 0 && r >= 0 && cross(px[i], pz[i], px[j], pz[j], net.px[k], net.pz[k], net.px[r], net.pz[r]))
                    c++;
            }
        return c;
    }

    private static boolean cross(final float ax, final float az, final float bx, final float bz, final float cx, final float cz,
                                 final float dx, final float dz) {
        return side(ax, az, bx, bz, cx, cz) * side(ax, az, bx, bz, dx, dz) < 0 && side(cx, cz, dx, dz, ax, az) * side(cx, cz, dx, dz, bx, bz) < 0;
    }

    private static double side(final float ax, final float az, final float bx, final float bz, final float x, final float z) {
        return ((double) bx - ax) * ((double) z - az) - ((double) bz - az) * ((double) x - ax);
    }

    /** Cost of a road from junction c along {@code dir} to j; infinite where it would cross another road between junctions. */
    private float cost(final int c, final int j, final int dir) {
        if ((dir & 3) >= 2) {
            // the other diagonal of the same square: two roads may only meet at a junction
            final int gx = Math.min(c % nx, j % nx), gz = Math.min(c / nx, j / nx), q = gz * nx + gx;
            if (edges[(dir & 3) == 2 ? (q + 1) * 4 + 3 : q * 4 + 2] != 0)
                return Float.POSITIVE_INFINITY;
        }
        final float len = (float) Math.hypot(px[j] - px[c], pz[j] - pz[c]);
        final float climb = Math.abs(h[j] - h[c]) / Math.max(1f, len);
        return len * (1f + 60f * climb + 900f * climb * climb) + 2_200f * crossings(c, j);
    }

    /** Extra cost of a road from junction {@code at} to {@code to} running close beside another one from there. */
    private float crowded(final int at, final int to) {
        float c = 0f;
        for (int k = 0; k < 8; k++)
            if (cls(at, k) >= 0 && step(at, k) != to) {
                final float d = dot(at, to, step(at, k));
                if (d > 0.7f)
                    c = Math.max(c, (d > 0.88f ? 1.6f : 0.6f) * (float) Math.hypot(px[to] - px[at], pz[to] - pz[at]));
            }
        return c;
    }

    private void highways() {
        final int m = cities.length;
        if (m < 2)
            return;
        final List<int[]> pairs = new ArrayList<>();
        // the long haul first: right across the continent, between the two cities farthest apart
        // (and then between the farthest two of the others, on the bigger continents)
        final boolean[] used = new boolean[m];
        for (int k = 0; k < 1 + m / 10; k++) {
            int fa = -1, fb = -1;
            for (int i = 0; i < m; i++)
                for (int j = i + 1; j < m; j++)
                    if (!used[i] && !used[j] && (fa < 0 || dist(i, j) > dist(fa, fb))) {
                        fa = i;
                        fb = j;
                    }
            if (fa < 0)
                break;
            used[fa] = used[fb] = true;
            pairs.add(new int[] {fa, fb});
        }
        // a spanning tree over the cities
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
                pairs.add(new int[] {from[u], u});
            for (int v = 0; v < m; v++)
                if (!in[v] && dist(u, v) < best[v]) {
                    best[v] = dist(u, v);
                    from[v] = u;
                }
        }
        // shortcuts: each city's nearest other city it is not yet joined to, if close
        for (int i = 0; i < m; i++) {
            int nb = -1;
            for (int j = 0; j < m; j++)
                if (j != i && !joined(pairs, i, j) && (nb < 0 || dist(i, j) < dist(i, nb)))
                    nb = j;
            if (nb >= 0 && dist(i, nb) < 160_000f && TerrainModel.rnd(s, i, 3, 1) < 0.55f)
                pairs.add(new int[] {i, nb});
        }
        final int n = nx * nz;
        final float[] g = new float[n];
        final int[] prev = new int[n];
        final boolean[] closed = new boolean[n];
        final Heap heap = new Heap(4096);
        for (final int[] p : pairs)
            route(node(cities[p[0]].x, cities[p[0]].z), node(cities[p[1]].x, cities[p[1]].z), g, prev, closed, heap);
    }

    private float dist(final int a, final int b) {
        return (float) Math.hypot(cities[a].x - cities[b].x, cities[a].z - cities[b].z);
    }

    private static boolean joined(final List<int[]> edges, final int a, final int b) {
        for (final int[] e : edges)
            if (e[0] == a && e[1] == b || e[0] == b && e[1] == a)
                return true;
        return false;
    }

    /** Driving on an existing highway costs this share of its length, so routes run together into trunk roads. */
    private static final float SHARE = 0.5f;

    /** A* between two junctions; the way found becomes highway. */
    private void route(final int start, final int goal, final float[] g, final int[] prev, final boolean[] closed, final Heap heap) {
        Arrays.fill(g, Float.MAX_VALUE);
        Arrays.fill(closed, false);
        heap.size = 0;
        g[start] = 0f;
        heap.push(start, 0f);
        while (heap.size > 0) {
            final int c = heap.pop();
            if (closed[c])
                continue;
            closed[c] = true;
            if (c == goal)
                break;
            for (int k = 0; k < 8; k++) {
                final int j = step(c, k);
                if (j < 0 || closed[j] || !open[j])
                    continue;
                final boolean shared = edges[edge(c, k)] == HIGHWAY + 1;
                float cost = shared ? SHARE * (float) Math.hypot(px[j] - px[c], pz[j] - pz[c]) : cost(c, j, k);
                if (cost == Float.POSITIVE_INFINITY)
                    continue;
                // other cities are passed by, not driven through, unless a highway already leads there
                if (cityAt[j] >= 0 && j != goal && !shared)
                    cost += 6_000f;
                final float ng = g[c] + cost;
                if (ng < g[j]) {
                    g[j] = ng;
                    prev[j] = c;
                    heap.push(j, ng + SHARE * (float) Math.hypot(px[goal] - px[j], pz[goal] - pz[j]));
                }
            }
        }
        if (!closed[goal])
            return; // an island: no way by land
        for (int c = goal; c != start; c = prev[c])
            edges[edge(c, dirTo(c, prev[c]))] = HIGHWAY + 1;
    }

    /** Leads every junction to the nearest highway along the cheapest way, then drops some dead ends and joins some loops. */
    private void countryRoads() {
        final int n = nx * nz;
        final float[] g = new float[n];
        Arrays.fill(g, Float.MAX_VALUE);
        final int[] prev = new int[n], order = new int[n];
        Arrays.fill(prev, -1);
        final boolean[] closed = new boolean[n], keep = new boolean[n];
        final Heap heap = new Heap(4096);
        for (int i = 0; i < n; i++)
            if (cityAt[i] >= 0 || open[i] && degree(i) > 0) {
                g[i] = 0f;
                keep[i] = true;
                heap.push(i, 0f);
            }
        int no = 0;
        while (heap.size > 0) {
            final int c = heap.pop();
            if (closed[c])
                continue;
            if (prev[c] >= 0) {
                // the best way from the neighbours joined by now: a road across the square may have shut one off
                // meanwhile, and roads should not leave a junction side by side
                prev[c] = -1;
                g[c] = Float.MAX_VALUE;
                for (int q = 0; q < 8; q++) {
                    final int j = step(c, q);
                    if (j < 0 || !closed[j])
                        continue;
                    final float ng = g[j] + cost(c, j, q) + crowded(j, c);
                    if (ng < g[c]) {
                        g[c] = ng;
                        prev[c] = j;
                    }
                }
                if (prev[c] < 0)
                    continue;
                edges[edge(c, dirTo(c, prev[c]))] = COUNTRY + 1;
                order[no++] = c;
            } else if (g[c] > 0f)
                continue; // a stale entry of a junction that lost its way
            closed[c] = true;
            for (int k = 0; k < 8; k++) {
                final int j = step(c, k);
                if (j < 0 || closed[j] || !open[j] || cityAt[j] >= 0)
                    continue;
                final float ng = g[c] + cost(c, j, k);
                if (ng < g[j]) {
                    g[j] = ng;
                    prev[j] = c;
                    heap.push(j, ng);
                }
            }
        }
        // far ends first: a road stays if it leads on to others, or if its end was worth reaching
        for (int o = no - 1; o >= 0; o--) {
            final int c = order[o], z = net.zone[c];
            final float p = z == Climate.POLAR ? 0.12f : z == Climate.DRY ? 0.45f : z == Climate.CONTINENTAL ? 0.7f : 0.85f;
            keep[c] |= TerrainModel.rnd(s, c, 5, 1) < p;
            if (keep[c])
                keep[prev[c]] = true;
            else
                edges[edge(c, dirTo(c, prev[c]))] = 0;
        }
        for (int i = 0; i < n; i++) {
            if (!keep[i] || cityAt[i] >= 0 || TerrainModel.rnd(s, i, 6, 1) > 0.3f)
                continue;
            final int k0 = (int) (TerrainModel.rnd(s, i, 6, 2) * 8f);
            for (int q = 0; q < 8; q++) {
                final int k = k0 + q & 7, j = step(i, k);
                if (j < 0 || !keep[j] || cityAt[j] >= 0 || edges[edge(i, k)] != 0)
                    continue;
                if (cost(i, j, k) + crowded(i, j) + crowded(j, i) < 1.9f * Math.hypot(px[i] - px[j], pz[i] - pz[j])) {
                    edges[edge(i, k)] = COUNTRY + 1;
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------ the course of a road between two junctions

    /** Farthest a road strays from the straight line between its junctions (share of its length), and its lead-in. */
    private static final float STRAY = 0.34f, LEAD = 700f;
    /**
     * What a block of height costs that a road must cut or tunnel through because the way is too steep, by class: more
     * than the detour that climbs it, so roads go up a mountain in bends and only the longest detours lose to a tunnel.
     */
    private static final float[] TOO_STEEP = {40f, 40f, 30f};

    /** The highways and country roads that pass within {@code rad} blocks of (x, z) or nearly so, their courses worked out. */
    List<Road> near(final double x, final double z, final float rad) {
        final List<Road> out = new ArrayList<>();
        final int gx = Math.floorDiv((int) x, net.cell) - net.ox, gz = Math.floorDiv((int) z, net.cell) - net.oz;
        final int rr = 2 + (int) (rad / net.cell);
        for (int az = Math.max(0, gz - rr); az <= Math.min(nz - 1, gz + rr); az++)
            for (int ax = Math.max(0, gx - rr); ax <= Math.min(nx - 1, gx + rr); ax++) {
                final int i = az * nx + ax;
                for (int d = 0; d < 4; d++) {
                    if (edges[i * 4 + d] == 0)
                        continue;
                    final int j = step(i, d);
                    final float len = (float) Math.hypot(px[j] - px[i], pz[j] - pz[i]);
                    final float reach = STRAY * len + LEAD + rad + (cityAt[i] >= 0 || cityAt[j] >= 0 ? 1_600f : 0f);
                    if (segDist(x, z, px[i], pz[i], px[j], pz[j]) > reach)
                        continue;
                    final Road r = road(i * 4 + d);
                    if (x > r.minX - rad && x < r.maxX + rad && z > r.minZ - rad && z < r.maxZ + rad)
                        out.add(r);
                }
            }
        return out;
    }

    /** The road of edge {@code id} (junction * 4 + direction 0..3). */
    Road road(final int id) {
        Road r = roads.get(id);
        if (r != null)
            return r;
        synchronized (locks[id & 63]) {
            r = roads.get(id);
            if (r == null) {
                r = build(id);
                if (roads.size() > 4_000)
                    roads.clear();
                roads.put(id, r);
            }
        }
        return r;
    }

    private Road build(final int id) {
        final int i = id >> 2, d = id & 3, j = step(i, d), cls = edges[id] - 1;
        final List<double[]> a = new ArrayList<>(), b = new ArrayList<>();
        final float ga = leave(i, d, j, a), gb = leave(j, d + 4, i, b);
        final double[] p = a.get(a.size() - 1), q = b.get(b.size() - 1);
        final Obstacle ob = (x, z) -> 0f;
        final Line line = new Line(px[i], pz[i], px[j], pz[j], STRAY);
        course(a, p[0], p[1], q[0], q[1], cls == HIGHWAY ? 1_100f : 640f, line, sub(s, id), ob, cls);
        for (int k = b.size() - 1; k >= 0; k--)
            a.add(b.get(k));
        return grade(a, cls, false, STEP, nodeY(i), ga, nodeY(j), gb, cls == HIGHWAY ? 5 : 3);
    }

    /** Road bed height at a junction. */
    float nodeY(final int i) {
        if (cityAt[i] >= 0)
            return cities[cityAt[i]].ground;
        float sum = 0f;
        final Column c = new Column();
        for (int k = 0; k < 9; k++) {
            final int x = (int) px[i] + (k % 3 - 1) * 90, z = (int) pz[i] + (k / 3 - 1) * 90;
            sum += ground(x, z, heights.at(x, z), c);
        }
        return Math.max(sea + 2f, sum / 9f);
    }

    /** The ground a road would lie on at (x, z), {@code g} high without rivers: valley floors, and a little above water. */
    private float ground(final double x, final double z, final float g, final Column c) {
        wet(x, z, g, c);
        if (c.lakeLevel == c.lakeLevel)
            return c.lakeLevel + CLEAR;
        return c.riverKind != 0 ? c.height + CLEAR : c.height;
    }

    /** Height of a road bed over the water it crosses, and the steepest ramp up to that. */
    private static final float CLEAR = 3f, RAMP = 0.09f;

    /**
     * Adds the first points of the road that leaves junction {@code i} towards {@code j}: out of a city along one of
     * its two boulevards; elsewhere so that the two main roads of the junction run straight into each other. Returns
     * how far the road stays level.
     */
    private float leave(final int i, final int dir, final int j, final List<double[]> out) {
        out.add(new double[] {px[i], pz[i]});
        final float ex = px[j] - px[i], ez = pz[j] - pz[i], len = Math.max(1f, (float) Math.hypot(ex, ez));
        if (cityAt[i] >= 0) {
            final Civ.City c = cities[cityAt[i]];
            final int k = c.gateTowards(ex, ez);
            final float gx = c.axisX(k), gz = c.axisZ(k), g = c.gate[k];
            out.add(new double[] {(double) px[i] + gx * g, (double) pz[i] + gz * g});
            out.add(new double[] {(double) px[i] + gx * (g + 260f), (double) pz[i] + gz * (g + 260f)});
            return g + 40f;
        }
        // the main road through the junction: its two most important roads, the straightest pair of them
        int m1 = -1, m2 = -1;
        float best = -Float.MAX_VALUE;
        for (int a = 0; a < 8; a++)
            for (int b = a + 1; b < 8; b++) {
                final int ca = cls(i, a), cb = cls(i, b);
                if (ca < 0 || cb < 0)
                    continue;
                final float score = 10f * (ca + cb) - dot(i, step(i, a), step(i, b));
                if (score > best) {
                    best = score;
                    m1 = a;
                    m2 = b;
                }
            }
        float dx = ex / len, dz = ez / len;
        if (dir == m1 || dir == m2) {
            final int j1 = step(i, m1), j2 = step(i, m2);
            final float l1 = (float) Math.hypot(px[j1] - px[i], pz[j1] - pz[i]), l2 = (float) Math.hypot(px[j2] - px[i], pz[j2] - pz[i]);
            final float tx = (px[j1] - px[i]) / l1 - (px[j2] - px[i]) / l2, tz = (pz[j1] - pz[i]) / l1 - (pz[j2] - pz[i]) / l2;
            final float tl = (float) Math.hypot(tx, tz);
            if (tl > 0.2f) {
                final float sg = dir == m1 ? 1f : -1f;
                dx = tx / tl * sg;
                dz = tz / tl * sg;
            }
        }
        final float lead = Math.min(LEAD - 50f, 0.1f * len);
        out.add(new double[] {(double) px[i] + dx * lead, (double) pz[i] + dz * lead});
        return 0f;
    }

    private float dot(final int i, final int a, final int b) {
        final float ax = px[a] - px[i], az = pz[a] - pz[i], bx = px[b] - px[i], bz = pz[b] - pz[i];
        return (ax * bx + az * bz) / Math.max(1f, (float) (Math.hypot(ax, az) * Math.hypot(bx, bz)));
    }

    /** The straight line a road may stray from, and how far (share of its length). */
    private record Line(double ax, double az, double bx, double bz, float stray) {
        boolean holds(final double x, final double z) {
            return segDist(x, z, ax, az, bx, bz) < stray * (float) Math.hypot(bx - ax, bz - az);
        }
    }

    /** Adds the points of a road between a and b (exclusive): a quick course in easy country, a searched one through mountains. */
    private void course(final List<double[]> out, final double ax, final double az, final double bx, final double bz, final float min, final Line line,
                        final int salt, final Obstacle ob, final int cls) {
        final List<double[]> easy = new ArrayList<>();
        refine(easy, ax, az, bx, bz, min, line, salt, ob);
        // how much climbing that asks for beyond what a road can do
        final Column t = new Column();
        double px = ax, pz = az;
        float ph = roadHeight(ax, az, t), over = 0f;
        for (int i = 0; i <= easy.size(); i++) {
            final double qx = i < easy.size() ? easy.get(i)[0] : bx, qz = i < easy.size() ? easy.get(i)[1] : bz;
            final int n = Math.max(1, Math.round((float) Math.hypot(qx - px, qz - pz) / 330f));
            for (int k = 1; k <= n; k++) {
                final float h = roadHeight(px + (qx - px) * k / n, pz + (qz - pz) * k / n, t);
                over += Math.max(0f, Math.abs(h - ph) - SLOPE[cls] * (float) Math.hypot(qx - px, qz - pz) / n);
                ph = h;
            }
            px = qx;
            pz = qz;
        }
        if (over < 25f || !wind(out, ax, az, bx, bz, line, ob, cls))
            out.addAll(easy);
    }

    /** The height a road would have on the open ground at (x, z). Leaves the wet column in {@code t}. */
    private float roadHeight(final double x, final double z, final Column t) {
        final float g = heights.at((int) Math.floor(x), (int) Math.floor(z));
        return Math.max(sea + 2f, ground(x, z, g, t));
    }

    /**
     * The cheapest way from a to b over a grid laid along the line between them (A*): along the valleys, round the
     * mountains or over the lowest pass; where the climb is too steep all the same, a tunnel comes out of it. Adds its
     * points (exclusive); false if there is none.
     */
    private boolean wind(final List<double[]> out, final double ax, final double az, final double bx, final double bz, final Line line, final Obstacle ob,
                         final int cls) {
        final double ex = bx - ax, ez = bz - az;
        final float len = (float) Math.hypot(ex, ez);
        final int nu = Math.max(4, Math.round(len / clamp(len / 110f, 64f, 130f)));
        final float st = len / nu;
        final int nv = Math.max(2, (int) (line.stray * len / st)), w = 2 * nv + 1, n = (nu + 1) * w;
        final double ux = ex / len, uz = ez / len;
        final float[] hh = new float[n], extra = new float[n], g = new float[n];
        Arrays.fill(hh, Float.NaN);
        Arrays.fill(g, Float.MAX_VALUE);
        final int[] prev = new int[n];
        final boolean[] closed = new boolean[n];
        final Column t = new Column();
        final int start = nv, goal = nu * w + nv;
        hh[start] = roadHeight(ax, az, t);
        g[start] = 0f;
        final Heap heap = new Heap(1024);
        heap.push(start, len);
        while (heap.size > 0) {
            final int c = heap.pop();
            if (closed[c])
                continue;
            closed[c] = true;
            if (c == goal)
                break;
            final int cu = c / w, cv = c % w;
            for (int du = -2; du <= 2; du++)
                for (int dv = -2; dv <= 2; dv++) {
                    if (du * du + dv * dv != 1 && du * du + dv * dv != 2 && du * du + dv * dv != 5)
                        continue;
                    final int au = cu + du, av = cv + dv;
                    if (au < 0 || av < 0 || au > nu || av >= w)
                        continue;
                    final int j = au * w + av;
                    if (closed[j] || c != start && loops(prev, c, j, start, w))
                        continue;
                    if (hh[j] != hh[j]) {
                        final double x = ax + ux * au * st - uz * (av - nv) * st, z = az + uz * au * st + ux * (av - nv) * st;
                        if (line.holds(x, z) || j == goal) {
                            final float dry = heights.at((int) Math.floor(x), (int) Math.floor(z));
                            hh[j] = Math.max(sea + 2f, ground(x, z, dry, t));
                            extra[j] = j == goal ? 0f : water(x, z, dry, t) + ob.cost(x, z) + (dry < sea ? 1_800f : 0f);
                        } else {
                            hh[j] = 0f;
                            extra[j] = Float.POSITIVE_INFINITY;
                        }
                    }
                    if (extra[j] == Float.POSITIVE_INFINITY)
                        continue;
                    final float d = st * (float) Math.sqrt(du * du + dv * dv), up = Math.abs(hh[j] - hh[c]) / (0.58f * SLOPE[cls] * d); // the bends get rounded: a little in hand
                    final float ng = g[c] + d * (1f + 1.5f * Math.min(1f, up * up)) + (up > 1f ? TOO_STEEP[cls] * (up - 1f) * SLOPE[cls] * d : 0f) + extra[j];
                    if (ng < g[j]) {
                        g[j] = ng;
                        prev[j] = c;
                        heap.push(j, ng + st * (float) Math.hypot(nu - au, nv - av));
                    }
                }
        }
        if (!closed[goal])
            return false;
        final List<double[]> way = new ArrayList<>();
        for (int c = prev[goal]; c != start; c = prev[c]) {
            final int au = c / w, av = c % w - nv;
            way.add(new double[] {ax + ux * au * st - uz * av * st, az + uz * au * st + ux * av * st});
        }
        // from a to b, every other point where the way is more or less straight, so that it comes out smooth; hairpins stay
        double lx = ax, lz = az;
        boolean dropped = true;
        for (int i = way.size() - 1; i >= 0; i--) {
            final double[] p = way.get(i), q = i > 0 ? way.get(i - 1) : new double[] {bx, bz};
            final double ix = p[0] - lx, iz = p[1] - lz, ox = q[0] - p[0], oz = q[1] - p[1];
            if (!dropped && ix * ox + iz * oz > 0.7 * Math.hypot(ix, iz) * Math.hypot(ox, oz)) {
                dropped = true;
                continue;
            }
            dropped = false;
            out.add(p);
            lx = p[0];
            lz = p[1];
        }
        return true;
    }

    /**
     * Adds points between a and b (exclusive), halving the way again and again: each new point is the best of seven
     * places across the line, weighing the detour against climbs, water and obstacles. Roads wind round hills and lakes
     * and cross rivers where they must.
     */
    private void refine(final List<double[]> out, final double ax, final double az, final double bx, final double bz, final float min,
                        final Line line, final int salt, final Obstacle ob) {
        refine(out, ax, az, heights.at((int) ax, (int) az), bx, bz, heights.at((int) bx, (int) bz), min, line, salt, ob, new Column());
    }

    private void refine(final List<double[]> out, final double ax, final double az, final float ha, final double bx, final double bz, final float hb,
                        final float min, final Line line, final int salt, final Obstacle ob, final Column t) {
        final double ex = bx - ax, ez = bz - az;
        final float len = (float) Math.hypot(ex, ez);
        if (len < min)
            return;
        float best = Float.MAX_VALUE, mh = 0f;
        double mx = 0, mz = 0;
        final float shift = ((hash(salt) >>> 8) * 0x1.0p-24f - 0.5f) * 0.06f;
        for (int k = -3; k <= 3; k++) {
            final float f = 0.07f * k + shift;
            final double x = (ax + bx) * 0.5 - ez * f, z = (az + bz) * 0.5 + ex * f;
            if (k != 0 && !line.holds(x, z))
                continue;
            final float g = heights.at((int) x, (int) z);
            float cost = 2f * f * f * len + 5f * Math.abs(Math.min(g, valley(x, z, g, t)) - (ha + hb) * 0.5f) + water(x, z, g, t) + ob.cost(x, z);
            if (g < sea + 2f)
                cost += 30_000f;
            if (cost < best) {
                best = cost;
                mx = x;
                mz = z;
                mh = t.lakeLevel == t.lakeLevel ? t.lakeLevel + CLEAR : Math.max(sea + 2f, t.height);
            }
        }
        refine(out, ax, az, ha, mx, mz, mh, min, line, hash(salt * 2 + 1), ob, t);
        out.add(new double[] {mx, mz});
        refine(out, mx, mz, mh, bx, bz, hb, min, line, hash(salt * 2 + 2), ob, t);
    }

    /**
     * A lane from a (height ya), leaving in the direction (outX, outZ), to b (height yb): a narrow road, a few hundred
     * to a few thousand blocks long.
     */
    Road lane(final double ax, final double az, final float outX, final float outZ, final float ya, final double bx, final double bz, final float yb,
              final int salt, final Obstacle ob) {
        final List<double[]> p = new ArrayList<>();
        p.add(new double[] {ax, az});
        final float len = (float) Math.hypot(bx - ax, bz - az), lead = Math.min(14f, 0.3f * len);
        final double sx = ax + outX * lead, sz = az + outZ * lead;
        if (lead > 4f)
            p.add(new double[] {sx, sz});
        refine(p, sx, sz, bx, bz, 110f, new Line(ax, az, bx, bz, 0.3f), salt, ob);
        p.add(new double[] {bx, bz});
        return grade(p, LANE, true, LANE_STEP, ya, 6f, yb, 0f, 3);
    }

    /** True if the step from cell c to j would cross the way that led to c (the last stretch of it). */
    private static boolean loops(final int[] prev, final int c, final int j, final int start, final int w) {
        final int cu = c / w, cv = c % w, ju = j / w, jv = j % w;
        int b = prev[c];
        for (int k = 0; k < 40 && b != start; k++) {
            final int a = prev[b], au = a / w, av = a % w, bu = b / w, bv = b % w;
            if (Math.min(au, bu) <= Math.max(cu, ju) && Math.max(au, bu) >= Math.min(cu, ju) && Math.min(av, bv) <= Math.max(cv, jv) && Math.max(av, bv) >= Math.min(cv, jv)
                && (long) turn(au, av, bu, bv, cu, cv) * turn(au, av, bu, bv, ju, jv) <= 0 && (long) turn(cu, cv, ju, jv, au, av) * turn(cu, cv, ju, jv, bu, bv) <= 0)
                return true;
            b = a;
        }
        return false;
    }

    private static int turn(final int ax, final int az, final int bx, final int bz, final int x, final int z) {
        return (bx - ax) * (z - az) - (bz - az) * (x - ax);
    }

    /** The course without its loops: where it crosses itself, it goes straight on. */
    static List<double[]> unloop(final List<double[]> p) {
        final List<double[]> o = new ArrayList<>(p.size());
        o.add(p.get(0));
        for (int i = 0; i + 1 < p.size(); i++) {
            double[] a = o.get(o.size() - 1);
            for (int j = p.size() - 2; j > i + 1; j--) { // the last crossing takes the most out
                final double[] b = p.get(i + 1), c = p.get(j), d = p.get(j + 1);
                final double rx = b[0] - a[0], rz = b[1] - a[1], sx = d[0] - c[0], sz = d[1] - c[1], det = rx * sz - rz * sx;
                if (det == 0)
                    continue;
                final double s = ((c[0] - a[0]) * sz - (c[1] - a[1]) * sx) / det, v = ((c[0] - a[0]) * rz - (c[1] - a[1]) * rx) / det;
                if (s <= 0 || s >= 1 || v <= 0 || v >= 1)
                    continue;
                a = new double[] {a[0] + rx * s, a[1] + rz * s};
                o.add(a);
                i = j;
                break;
            }
            o.add(p.get(i + 1));
        }
        return o;
    }

    /**
     * A side road of gravel, as wide as a country road, through the given places (first to last, each {x, z}), between heights ya and yb; it stays level
     * for {@code levelA} blocks at its start. Places after the first {@code fixed} are joined by a course that suits the
     * land.
     */
    Road country(final List<double[]> through, final int fixed, final float ya, final float levelA, final float yb, final int salt, final Obstacle ob) {
        final List<double[]> p = new ArrayList<>(through.subList(0, fixed));
        for (int i = fixed; i < through.size(); i++) {
            final double[] a = through.get(i - 1), b = through.get(i);
            course(p, a[0], a[1], b[0], b[1], 330f, new Line(a[0], a[1], b[0], b[1], 0.3f), sub(salt, i), ob, COUNTRY);
            p.add(b);
        }
        return grade(p, COUNTRY, true, STEP, ya, levelA, yb, 0f, 3);
    }

    /**
     * Rounds the corners of a course, puts points every {@code step} blocks and grades it: the ground averaged over
     * {@code win} points either way, over the water where there is any, level with the junctions at both ends, and never
     * steeper than its class allows: it cuts through what stands in the way, in a tunnel if that is high.
     */
    private Road grade(final List<double[]> pts, final int cls, final boolean gravel, final float step, final float ya, final float levelA, final float yb, final float levelB,
                       final int win) {
        List<double[]> sm = unloop(pts);
        for (int it = 0; it < 3; it++) {
            final List<double[]> o = new ArrayList<>(sm.size() * 2);
            o.add(sm.get(0));
            for (int i = 0; i + 1 < sm.size(); i++) {
                final double[] p = sm.get(i), q = sm.get(i + 1);
                if (i > 0)
                    o.add(new double[] {0.75 * p[0] + 0.25 * q[0], 0.75 * p[1] + 0.25 * q[1]});
                if (i + 2 < sm.size())
                    o.add(new double[] {0.25 * p[0] + 0.75 * q[0], 0.25 * p[1] + 0.75 * q[1]});
            }
            o.add(sm.get(sm.size() - 1));
            sm = o;
        }
        sm = unloop(sm);
        float total = 0f;
        for (int i = 0; i + 1 < sm.size(); i++)
            total += segLen(sm, i);
        final int n = Math.max(2, Math.round(total / step) + 1);
        final float st = total / (n - 1);
        final double[] x = new double[n], z = new double[n];
        final float[] raw = new float[n], y = new float[n];
        int seg = 0;
        float at = 0f, sl = segLen(sm, 0);
        for (int i = 0; i < n; i++) {
            final float want = i * st;
            while (seg + 2 < sm.size() && at + sl < want) {
                at += sl;
                sl = segLen(sm, ++seg);
            }
            final float t = sl > 0f ? clamp((want - at) / sl, 0f, 1f) : 0f;
            final double[] p = sm.get(seg), q = sm.get(seg + 1);
            x[i] = p[0] + (q[0] - p[0]) * t;
            z[i] = p[1] + (q[1] - p[1]) * t;
        }
        x[n - 1] = sm.get(sm.size() - 1)[0];
        z[n - 1] = sm.get(sm.size() - 1)[1];
        final Column c = new Column();
        final float[] low = new float[n]; // the least height that clears the water, with ramps up to it
        for (int i = 0; i < n; i++) {
            raw[i] = Math.max(sea + 2f, ground(x[i], z[i], heights.at((int) Math.floor(x[i]), (int) Math.floor(z[i])), c));
            low[i] = c.lakeLevel == c.lakeLevel ? c.lakeLevel + CLEAR : c.height < sea - 1f ? sea + CLEAR + 1f : -Float.MAX_VALUE;
        }
        for (int i = 1; i < n; i++)
            low[i] = Math.max(low[i], low[i - 1] - RAMP * st);
        for (int i = n - 2; i >= 0; i--)
            low[i] = Math.max(low[i], low[i + 1] - RAMP * st);
        final float blend = Math.min(cls == LANE ? 40f : 300f, 0.45f * total);
        final float g = Math.max(SLOPE[cls], 1.15f * Math.abs(ya - yb) / Math.max(st, total - levelA - levelB));
        for (int i = 0; i < n; i++) {
            final float da = Math.max(0f, i * st - levelA), db = Math.max(0f, (n - 1 - i) * st - levelB);
            float sum = 0f;
            int k = 0;
            for (int j = Math.max(0, i - win); j <= Math.min(n - 1, i + win); j++) {
                sum += raw[j];
                k++;
            }
            y[i] = lerp(ya, Math.max(low[i], sum / k), smoothstep(0f, blend, da));
            y[i] = lerp(yb, y[i], smoothstep(0f, blend, db));
            // both ends must be within reach
            y[i] = Math.min(Math.max(y[i], Math.max(ya - g * da, yb - g * db)), Math.min(ya + g * da, yb + g * db));
        }
        // no steeper than that: down from every height that is too much (steeper where it would soon run under ground)
        for (int i = 1; i < n; i++)
            y[i] = Math.min(y[i], y[i - 1] + (raw[i] - y[i - 1] > 10f ? HARD * g : g) * st);
        for (int i = n - 2; i >= 0; i--)
            y[i] = Math.min(y[i], y[i + 1] + (raw[i] - y[i + 1] > 10f ? HARD * g : g) * st);
        // crests and dips rounded off
        final float[] bed = new float[n], cover = new float[n];
        for (int i = 0; i < n; i++) {
            final float da = Math.max(0f, i * st - levelA), db = Math.max(0f, (n - 1 - i) * st - levelB);
            final int w = Math.min(win, (int) (Math.min(da, db) / st));
            float sum = 0f;
            for (int j = i - w; j <= i + w; j++)
                sum += y[j];
            bed[i] = w == 0 ? y[i] : Math.max(sum / (2 * w + 1), Math.min(y[i], low[i]));
            // the ground a town was levelled on is not the natural one
            cover[i] = da <= 0.6f * levelA || db <= 0.6f * levelB ? 0f : raw[i] - bed[i];
        }
        return new Road(cls, gravel, st, x, z, bed, cover);
    }

    private static float segLen(final List<double[]> p, final int i) {
        return (float) Math.hypot(p.get(i + 1)[0] - p.get(i)[0], p.get(i + 1)[1] - p.get(i)[1]);
    }

    /** Smallest heap of int keyed by float (duplicates allowed). */
    private static final class Heap {
        int[] idx;
        float[] key;
        int size;

        Heap(final int cap) {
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
