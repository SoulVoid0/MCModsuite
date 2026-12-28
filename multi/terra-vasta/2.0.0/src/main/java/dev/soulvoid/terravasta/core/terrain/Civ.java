package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import dev.soulvoid.terravasta.core.planet.Climate;
import dev.soulvoid.terravasta.core.terrain.RoadNet.Road;

/**
 * What people left behind on one continent (world shape 3): abandoned cities, the road network joining them
 * ({@link RoadNet}), and the countryside along it ({@link Rural}: farms, lone buildings, lanes, fences). City sites are
 * picked from the river network's nodes: flat lowland, not polar, best beside a big river or the coast, kept far apart.
 * Cities and the network are laid out at once; everything smaller is worked out per area when first asked for, and
 * looked up through {@link Tile}s of 256 blocks. Thread safe.
 */
final class Civ {

    // ------------------------------------------------------------------ cities

    /**
     * One city: centre, size, ground height (Y), layout seed, street-grid angle, and its outline. No two are alike: a
     * city may be a broad rectangle, a ribbon along its main road, a star reaching out along its approach roads, two
     * towns grown together, an L, a crescent round a park, or an irregular sprawl. The outline is cut along whole
     * street blocks, ragged at the edge. A <b>town</b> is a much smaller one beside a country road or highway: the same
     * houses with wider gardens on narrower streets, a few low apartment houses in the middle of the bigger ones, and
     * no towers. Every block of either has a street on all four sides, and all blocks hang together.
     */
    static final class City {
        static final int RECT = 0, RIBBON = 1, STAR = 2, TWIN = 3, ELL = 4, CRESCENT = 5, SPRAWL = 6;
        static final String[] SHAPES = {"rectangle", "ribbon", "star", "twin", "L", "crescent", "sprawl"};
        /** How far a city may reach from its centre, its levelled fringe included (blocks). */
        static final float MAX_REACH = 80_000f;
        /** How far across cities are (diameter of a circle of the same area, blocks): from Paris to Moscow. */
        static final float MIN_ACROSS = 12_000f, MAX_ACROSS = 57_000f;
        /** Width of the levelled fringe round a city's blocks (blocks), and spacing of the samples of the land under it. */
        private static final float CITY_FRINGE = 900f;
        private static final int LAND_CELL = 512;
        /** How far the land may lie above or below a city's ground and still be levelled for it. */
        static final float RELIEF = 80f;

        final int x, z;
        /** Scale of its outline (blocks): roughly its radius. */
        final float r;
        /** Diameter of a circle with the area of its outline (blocks); 0 for towns. */
        final float across;
        /** How much steeper {@link #t} rises past the edge than the outline's field, so the fringe keeps its width. */
        private final float steep;
        /** Centres of the districts of towers outside downtown (u, v pairs). */
        private final float[] centres;
        /** The continent it stands on; null for a town (its ground is checked before it is built). */
        Civ civ;
        final int ground, seed, zone, shape;
        /** What its buildings are like, see {@link CityStyle}. */
        final int style;
        final boolean town;
        /** Widths of its streets and avenues, and half the width of the two boulevards (those of the road they lead into). */
        final int street, avenue, boulevard;
        final float cos, sin;
        /** Street block pitch along the city's two axes. */
        final int pu, pv;
        /** Distance along each axis (+u, -u, +v, -v) at which the boulevard leaves the built-up area. */
        final float[] gate = new float[4];
        /** Farthest the levelled ground reaches from the centre. */
        final float reach;
        private final float[] amp = new float[4], phase = new float[4];
        // street blocks -bn..bn in both directions: distance measure of each block (0 downtown .. ~0.8), NaN outside
        final int bn, bnv;
        /** A town's blocks; a city's are worked out when first asked for ({@link #layout}). */
        private final float[] blocks;
        private volatile Layout layout;
        /** A town's buildings as boxes for the far terrain, made when first drawn; a city's by parts. */
        volatile float[] boxes;
        final ConcurrentHashMap<Long, float[]> parts = new ConcurrentHashMap<>();
        /** Its public places and villages, by squares of street blocks. */
        final ConcurrentHashMap<Long, PublicPlan.Cell> publics = new ConcurrentHashMap<>();

        /** Slopes a street grid may be turned by. */
        private static final double[] TURNS = {0, 1, 0.5, 1 / 3.0, 0.25, -0.5, -1 / 3.0, -0.25};

        /** @param across the diameter of a circle of the same area */
        City(final int x, final int z, final float across, final int ground, final int seed, final int zone) {
            this(x, z, across, ground, seed, zone, false, 0f, 0f);
        }

        /** A town whose long side runs as nearly as its street grid can along (alongX, alongZ). */
        static City town(final int x, final int z, final float size, final int ground, final int seed, final int zone, final float alongX, final float alongZ) {
            return new City(x, z, size, ground, seed, zone, true, alongX, alongZ);
        }

        /** The same town somewhere else. */
        City at(final int nx, final int nz, final int level) {
            return new City(this, nx, nz, level);
        }

        private City(final City o, final int x, final int z, final int ground) {
            this.x = x;
            this.z = z;
            this.ground = ground;
            seed = o.seed;
            zone = o.zone;
            shape = o.shape;
            style = o.style;
            town = o.town;
            street = o.street;
            avenue = o.avenue;
            boulevard = o.boulevard;
            cos = o.cos;
            sin = o.sin;
            pu = o.pu;
            pv = o.pv;
            r = o.r;
            reach = o.reach;
            bn = o.bn;
            bnv = o.bnv;
            across = o.across;
            steep = o.steep;
            centres = o.centres;
            blocks = o.blocks;
            System.arraycopy(o.gate, 0, gate, 0, 4);
            System.arraycopy(o.amp, 0, amp, 0, 4);
            System.arraycopy(o.phase, 0, phase, 0, 4);
        }

        private City(final int x, final int z, final float size, final int ground, final int seed, final int zone, final boolean town, final float alongX,
                     final float alongZ) {
            this.x = x;
            this.z = z;
            this.ground = ground;
            this.seed = seed;
            this.zone = zone;
            this.town = town;
            style = CityStyle.of(zone, rnd(40));
            street = town ? 7 : CityPlan.STREET;
            avenue = town ? 9 : CityPlan.AVENUE;
            boulevard = town ? 4 : CityPlan.BOULEVARD;
            shape = town ? new int[] {RIBBON, RECT, RIBBON, ELL, SPRAWL}[(int) (rnd(1) * 5f) % 5] : (int) (rnd(1) * 7f) % 7;
            // most street grids follow the compass, others are turned by a slope of 1 in 1 to 1 in 4
            final float a = rnd(2);
            final double ang = a < 0.5f ? 0 : Math.atan(new double[] {1, 0.5, 1 / 3.0, 0.25, -0.5, -1 / 3.0, -0.25}[(int) (rnd(3) * 7f) % 7]);
            final boolean turned = rnd(4) < 0.5f; // the long side north-south instead of east-west
            if (town) {
                float bc = 1f, bs = 0f, best = -1f;
                for (final double t : TURNS)
                    for (int q = 0; q < 2; q++) {
                        final double w = Math.atan(t) + q * Math.PI / 2;
                        final float wc = (float) Math.cos(w), ws = (float) Math.sin(w), fit = Math.abs(wc * alongX + ws * alongZ);
                        if (fit > best) {
                            best = fit;
                            bc = wc;
                            bs = ws;
                        }
                    }
                cos = bc;
                sin = bs;
            } else {
                cos = turned ? (float) -Math.sin(ang) : (float) Math.cos(ang);
                sin = turned ? (float) Math.cos(ang) : (float) Math.sin(ang);
            }
            pu = new int[] {52, 60, 60, 68, 76}[(int) (rnd(5) * 5f) % 5];
            pv = new int[] {40, 44, 44, 50}[(int) (rnd(6) * 4f) % 4];
            for (int k = 0; k < 4; k++) {
                amp[k] = new float[] {0.24f, 0.18f, 0.11f, 0.08f}[k] * (0.4f + 0.8f * rnd(10 + k));
                phase[k] = rnd(20 + k) * 6.2831855f;
            }
            if (!town) {
                final Unit one = UNITS.computeIfAbsent(seed, k -> unit());
                across = size;
                r = 0.5f * size / (float) Math.sqrt(one.area / Math.PI);
                steep = Math.max(1f, 0.28f * r / CITY_FRINGE);
                final float ru = one.ru, rv = one.rv;
                reach = (lerp(one.edge, one.fringe, 1f / steep) + 0.03f) * r;
                bn = (int) Math.ceil((ru + 0.02f) * r / pu) + 1;
                bnv = (int) Math.ceil((rv + 0.02f) * r / pv) + 1;
                blocks = null;
                // the highways leave downtown along the boulevards and go their own way from there
                Arrays.fill(gate, 900f);
                final int want = Math.round(r / 4_500f);
                final float[] cs = new float[2 * want];
                int k = 0;
                for (int q = 0; q < 12 * want && k < want; q++) {
                    final float u = (rnd(100 + 2 * q) - 0.5f) * 3f, v = (rnd(101 + 2 * q) - 0.5f) * 3f;
                    if (field(u, v) > 0.62f || Math.hypot(u, v) < 0.3f)
                        continue;
                    boolean apart = true;
                    for (int j = 0; j < k; j++)
                        apart &= Math.hypot(cs[2 * j] - u * r, cs[2 * j + 1] - v * r) > 3_000f;
                    if (!apart)
                        continue;
                    cs[2 * k] = u * r;
                    cs[2 * k++ + 1] = v * r;
                }
                centres = Arrays.copyOf(cs, 2 * k);
                return;
            }
            across = 0f;
            steep = 1f;
            centres = null;
            // the reach of the shape at size 1
            float unit = 0f;
            for (int k = 0; k < 64; k++) {
                final float cu = (float) Math.cos(k * Math.PI / 32), cv = (float) Math.sin(k * Math.PI / 32);
                for (float d = 3f; d > unit; d -= 0.02f)
                    if (field(cu * d, cv * d) < 1.25f)
                        unit = d;
            }
            r = size;
            bn = bnv = (int) Math.ceil(unit * r / Math.min(pu, pv)) + 1;
            blocks = new float[(2 * bn + 1) * (2 * bn + 1)];
            for (int bv = -bn; bv <= bn; bv++)
                for (int bu = -bn; bu <= bn; bu++) {
                    final float u = (bu + 0.5f) * pu, v = (bv + 0.5f) * pv;
                    final float t = field(u / r, v / r) + 0.1f * (CityPlan.h01(seed, bu, 17, bv) - 0.5f);
                    // the edge frays: some outer blocks were never built
                    final boolean in = t < 0.78f && !(t > 0.6f && CityPlan.h01(seed, bu, 18, bv) < 0.16f);
                    blocks[(bv + bn) * (2 * bn + 1) + bu + bn] = in ? 0.55f * t + 0.45f * Math.min(1f, (float) Math.hypot(u, v) / r) : Float.NaN;
                }
            connect();
            {
                // a block is big compared to a town: its ground and its gates are measured from the blocks themselves
                float far = 0f;
                for (int bv = -bn; bv <= bn; bv++)
                    for (int bu = -bn; bu <= bn; bu++) {
                        if (block(bu, bv) != block(bu, bv))
                            continue;
                        final float u0 = bu * pu, u1 = u0 + pu + avenue, v0 = bv * pv, v1 = v0 + pv + avenue;
                        far = Math.max(far, (float) Math.hypot(Math.max(Math.abs(u0), Math.abs(u1)), Math.max(Math.abs(v0), Math.abs(v1))));
                        if (bv == 0 || bv == -1) {
                            gate[0] = Math.max(gate[0], u1);
                            gate[1] = Math.max(gate[1], -u0);
                        }
                        if (bu == 0 || bu == -1) {
                            gate[2] = Math.max(gate[2], v1);
                            gate[3] = Math.max(gate[3], -v0);
                        }
                    }
                reach = far + EDGE + FRINGE;
            }
        }

        /** An outline at scale 1: its area, how far it and its widest fringe reach, and its half extents. */
        private record Unit(float area, float edge, float fringe, float ru, float rv) {}

        /** By city seed; looking for a city's place asks for the same outline over and over. */
        private static final ConcurrentHashMap<Integer, Unit> UNITS = new ConcurrentHashMap<>();

        private Unit unit() {
            int n = 0;
            for (int j = -80; j < 80; j++)
                for (int i = -80; i < 80; i++)
                    if (field((i + 0.5f) / 40f, (j + 0.5f) / 40f) < 0.78f)
                        n++;
            float ru = 0f, rv = 0f, edge = 0f, fringe = 0f;
            for (int j = -150; j <= 150; j++)
                for (int i = -150; i <= 150; i++) {
                    final float u = i / 50f, v = j / 50f, f = field(u, v), d = (float) Math.hypot(u, v);
                    if (f < 0.97f)
                        edge = Math.max(edge, d);
                    if (f < 1.25f)
                        fringe = Math.max(fringe, d);
                    if (f < 0.85f) {
                        ru = Math.max(ru, Math.abs(u));
                        rv = Math.max(rv, Math.abs(v));
                    }
                }
            return new Unit(n / 1600f, edge, fringe, ru, rv);
        }

        // ---- a city's layout: worked out as a whole when someone first comes near

        /** Marks in {@link Layout#blocks}: never built, and under a river, its valley or a lake; others hold the measure. */
        private static final int NONE = 0, WATER = 255;

        /** @param unfit how unfit the land is at each lattice point: above 1 it is left as it is */
        private record Layout(int n, float[] unfit, byte[] blocks) {}

        /** Whether the layout is known already (coarse far terrain makes do without). */
        boolean ready() {
            return town || layout != null;
        }

        private Layout layout() {
            Layout l = layout;
            if (l != null)
                return l;
            synchronized (this) {
                if (layout == null)
                    layout = lay();
                return layout;
            }
        }

        private Layout lay() {
            final int n = (int) Math.ceil(reach / LAND_CELL) + 1, w = 2 * n + 1;
            final float[] unfit = new float[w * w];
            java.util.stream.IntStream.range(0, w * w).parallel().forEach(i -> {
                final int lx = (i % w - n) * LAND_CELL, lz = (i / w - n) * LAND_CELL;
                if (Math.hypot(lx, lz) < reach + 2 * LAND_CELL)
                    unfit[i] = unfit(civ.raw.at(x + lx, z + lz));
            });
            final Layout land = new Layout(n, unfit, null);
            final int bw = 2 * bn + 1, bh = 2 * bnv + 1;
            final byte[] b = new byte[bw * bh];
            java.util.stream.IntStream.range(0, bh).parallel().forEach(j -> {
                final Column col = new Column();
                for (int i = 0; i < bw; i++)
                    b[j * bw + i] = (byte) lay(land, i - bn, j - bnv, col);
            });
            // drop what cannot be reached from the centre block by block; the other bank of a river can
            final boolean[] seen = new boolean[b.length];
            final int[] todo = new int[b.length];
            int m = 0;
            for (int q = 0; q < 4; q++) {
                final int i = (bnv - (q >> 1)) * bw + bn - (q & 1);
                if (b[i] != NONE) {
                    seen[i] = true;
                    todo[m++] = i;
                }
            }
            for (int k = 0; k < m; k++)
                for (int d = 0; d < 4; d++) {
                    final int bu = todo[k] % bw + (d == 0 ? 1 : d == 1 ? -1 : 0), bv = todo[k] / bw + (d == 2 ? 1 : d == 3 ? -1 : 0), i = bv * bw + bu;
                    if (bu < 0 || bv < 0 || bu >= bw || bv >= bh || seen[i] || b[i] == NONE)
                        continue;
                    seen[i] = true;
                    todo[m++] = i;
                }
            for (int i = 0; i < b.length; i++)
                if (!seen[i])
                    b[i] = NONE;
            return new Layout(n, unfit, b);
        }

        /** How unfit land {@code h} high is for this city: above 1 at the shore and on hills too high to level. */
        float unfit(final float h) {
            return Math.min(3f, Math.max(Math.abs(h - ground) / RELIEF, h < civ.sea + 6f ? 1f + (civ.sea + 6f - h) / 10f : 0f));
        }

        private float unfit(final Layout l, final double wx, final double wz) {
            final float fx = clamp((float) (wx - x) / LAND_CELL + l.n, 0f, 2 * l.n - 0.001f), fz = clamp((float) (wz - z) / LAND_CELL + l.n, 0f, 2 * l.n - 0.001f);
            final int ix = (int) fx, iz = (int) fz, w = 2 * l.n + 1, i = iz * w + ix;
            return lerp(lerp(l.unfit[i], l.unfit[i + 1], fx - ix), lerp(l.unfit[i + w], l.unfit[i + w + 1], fx - ix), fz - iz);
        }

        /** What becomes of street block (bu, bv): {@link #NONE}, {@link #WATER} or its measure. */
        private int lay(final Layout land, final int bu, final int bv, final Column col) {
            final float u = (bu + 0.5f) * pu, v = (bv + 0.5f) * pv;
            final float t = field(u / r, v / r) + 0.1f * (CityPlan.h01(seed, bu, 17, bv) - 0.5f);
            if (t >= 0.78f || t > 0.74f && CityPlan.h01(seed, bu, 18, bv) < 0.16f)
                return NONE;
            boolean water = false;
            for (int k = 0; k < 9; k++) {
                final float cu = (bu + (k % 3) * 0.5f) * pu, cv = (bv + (k / 3) * 0.5f) * pv;
                final double wx = x + (double) (cu * cos - cv * sin), wz = z + (double) (cu * sin + cv * cos);
                if ((k & 1) == 0 && unfit(land, wx, wz) > 0.98f)
                    return NONE;
                if (water)
                    continue;
                col.height = ground;
                col.elevation = ground - civ.sea;
                col.continent = 0.5f;
                col.lakeLevel = Float.NaN;
                col.river = 0f;
                col.riverKind = 0;
                civ.net.apply((int) Math.floor(wx), (int) Math.floor(wz), col);
                water = col.riverKind != 0 || col.lakeLevel == col.lakeLevel || Math.abs(col.height - ground) > 0.3f;
            }
            return water ? WATER : 1 + Math.round(250f * Math.min(1f, measure(u, v)));
        }

        /**
         * How far out (u, v) lies, as the districts see it: below 0.29 among the towers (downtown, 2 to 5 km across, and
         * the lesser centres), below 0.55 among apartment blocks, houses beyond.
         */
        private float measure(final float u, final float v) {
            // the districts' edges wander
            final float wander = 1f + 0.35f * fbm(sub(seed, 60), (int) Math.floor(u), 0f, (int) Math.floor(v), 0f, 5_000, 3, 0.5f);
            final float d = (float) Math.hypot(u, v) * wander, towers = 700f + 0.055f * r, flats = 0.42f * r;
            float at = d < towers ? 0.29f * d / towers : d < flats ? 0.29f + 0.26f * (d - towers) / (flats - towers) : Math.min(0.99f, 0.55f + 0.35f * (d - flats) / (1.6f * r));
            final float own = 300f + 0.02f * r;
            for (int k = 0; k < centres.length; k += 2) {
                final float e = (float) Math.hypot(u - centres[k], v - centres[k + 1]) * wander;
                if (e < 3f * own)
                    at = Math.min(at, e < own ? 0.12f + 0.17f * e / own : 0.29f + 0.26f * (e - own) / (2f * own));
            }
            return at;
        }

        /** True if a river, its valley or a lake takes up street block (bu, bv) of the city. */
        boolean water(final int bu, final int bv) {
            return !town && Math.abs(bu) <= bn && Math.abs(bv) <= bnv && (layout().blocks[(bv + bnv) * (2 * bn + 1) + bu + bn] & 255) == WATER;
        }

        /** The outline alone, whatever the land under it: like {@link #t}, but never needs the layout. */
        float outline(final double wx, final double wz) {
            final float f = field(u(wx, wz) / r, v(wx, wz) / r);
            return f <= 0.97f ? f : 0.97f + (f - 0.97f) * steep;
        }

        /** {@link CityPlan#covers} for the coarse far terrain: goes by the outline while the layout is not known. */
        float covers(final int wx, final int wz) {
            if (ready())
                return CityPlan.covers(this, wx, wz);
            return outline(wx, wz) < 0.78f ? measure(u(wx, wz), v(wx, wz)) : Float.NaN;
        }

        /** Drops the blocks that cannot be reached from the centre block by block, so every street leads to the others. */
        private void connect() {
            final int w = 2 * bn + 1;
            final boolean[] seen = new boolean[w * w];
            final int[] todo = new int[w * w];
            int n = 0;
            for (int q = 0; q < 4; q++) { // the four blocks round the crossing of the boulevards
                final int i = (bn - (q >> 1)) * w + bn - (q & 1);
                if (blocks[i] == blocks[i]) {
                    seen[i] = true;
                    todo[n++] = i;
                }
            }
            for (int k = 0; k < n; k++)
                for (int d = 0; d < 4; d++) {
                    final int bu = todo[k] % w + (d == 0 ? 1 : d == 1 ? -1 : 0), bv = todo[k] / w + (d == 2 ? 1 : d == 3 ? -1 : 0), i = bv * w + bu;
                    if (bu < 0 || bv < 0 || bu >= w || bv >= w || seen[i] || blocks[i] != blocks[i])
                        continue;
                    seen[i] = true;
                    todo[n++] = i;
                }
            for (int i = 0; i < blocks.length; i++)
                if (!seen[i])
                    blocks[i] = Float.NaN;
        }

        /** How many street blocks were built up. */
        int size() {
            int n = 0;
            if (town) {
                for (final float b : blocks)
                    if (b == b)
                        n++;
            } else
                for (final byte b : layout().blocks)
                    if (b != NONE && (b & 255) != WATER)
                        n++;
            return n;
        }

        private float rnd(final int k) {
            return (hash(sub(seed, 3000 + k)) >>> 8) * 0x1.0p-24f;
        }

        private static float norm(final float a, final float b, final int p) {
            return (float) Math.pow(Math.pow(Math.abs(a), p) + Math.pow(Math.abs(b), p), 1.0 / p);
        }

        /** The outline as a field over size-1 city coordinates: 0 at the heart, about 0.8 at the edge of town, more beyond. */
        private float field(final float u, final float v) {
            final float d = (float) Math.sqrt(u * u + v * v);
            switch (shape) {
                case RECT:
                    return norm(u / 1.15f, v / 0.76f, 5);
                case RIBBON:
                    return norm(u / 1.75f, v / 0.56f, 3);
                case STAR: {
                    // arms along the four approach roads, one or two of them stunted
                    final double a = Math.atan2(v, u);
                    float w = 0f;
                    for (int k = 0; k < 4; k++) {
                        final double da = Math.IEEEremainder(a - k * Math.PI / 2, Math.PI * 2) / 0.33;
                        w = Math.max(w, (0.25f + 5f * amp[k]) * (float) Math.exp(-da * da));
                    }
                    return d / (0.62f + 0.75f * Math.min(1.1f, w));
                }
                case TWIN: {
                    final float s2 = phase[0] < 3.1f ? 1f : -1f;
                    final float a = (float) Math.hypot(u + 0.32f, v) / 0.78f, b = 0.26f + 0.74f * (float) Math.hypot(u - 0.82f, v - 0.22f * s2) / 0.62f;
                    return Math.min(a, b);
                }
                case ELL: {
                    final float s2 = phase[0] < 3.1f ? 1f : -1f, w = v * s2;
                    return Math.min(norm((u - 0.52f) / 1.0f, w / 0.46f, 5), norm(u / 0.46f, (w - 0.52f) / 1.0f, 5));
                }
                case CRESCENT: {
                    final float s2 = phase[0] < 3.1f ? 1f : -1f, bite = (float) Math.hypot(u, v * s2 + 1.02f);
                    return Math.max(d / 1.18f, 0.8f + (0.66f - bite) / 0.5f);
                }
                default: {
                    final double a = Math.atan2(v, u);
                    float w = 1f;
                    for (int k = 0; k < 4; k++)
                        w += amp[k] * (float) Math.cos((k + 1.0 + (k > 0 ? 1 : 0)) * a + phase[k]);
                    return d / Math.max(0.45f, w);
                }
            }
        }

        /** City coordinate along the first axis (the main boulevard runs along v = 0 and u = 0). */
        float u(final double wx, final double wz) {
            return (float) (wx - x) * cos + (float) (wz - z) * sin;
        }

        float v(final double wx, final double wz) {
            return -(float) (wx - x) * sin + (float) (wz - z) * cos;
        }

        /** Level ground round a town's blocks, and the slope beyond it that leads back to the land. */
        private static final float EDGE = 5f, FRINGE = 38f;

        /** The outline's field at a block: below about 0.8 in town, 1.25 where the levelled ground ends. */
        float t(final double wx, final double wz) {
            if (town) {
                final float u = u(wx, wz), v = v(wx, wz);
                final int bu = (int) Math.floor(u / pu), bv = (int) Math.floor(v / pv);
                float best = Float.MAX_VALUE;
                for (int dv = -2; dv <= 2; dv++)
                    for (int du = -2; du <= 2; du++) {
                        final float b = block(bu + du, bv + dv);
                        if (b != b)
                            continue;
                        final float u0 = (bu + du) * pu, v0 = (bv + dv) * pv;
                        final float ou = Math.max(Math.max(u0 - u, u - (u0 + pu + avenue)), 0f), ov = Math.max(Math.max(v0 - v, v - (v0 + pv + avenue)), 0f);
                        best = Math.min(best, ou * ou + ov * ov);
                    }
                if (best == 0f)
                    return 0.6f;
                if (best == Float.MAX_VALUE)
                    return 2f;
                final float out = (float) Math.sqrt(best);
                return out < EDGE ? 0.9f + 0.07f * out / EDGE : 0.97f + 0.28f * (out - EDGE) / FRINGE;
            }
            final float f = outline(wx, wz);
            if (f >= 1.25f)
                return f;
            final float bad = unfit(layout(), wx, wz);
            return bad <= 1f ? f : Math.max(f, 0.97f + 0.47f * (bad - 1f));
        }

        /** The distance measure of street block (bu, bv), NaN where nothing was built. */
        float block(final int bu, final int bv) {
            if (bu < -bn || bv < -bnv || bu > bn || bv > bnv)
                return Float.NaN;
            final int i = (bv + bnv) * (2 * bn + 1) + bu + bn;
            if (town)
                return blocks[i];
            final int k = layout().blocks[i] & 255;
            return k == NONE || k == WATER ? Float.NaN : (k - 1) / 250f;
        }

        /** World direction of axis k (+u, -u, +v, -v). */
        float axisX(final int k) {
            return k == 0 ? cos : k == 1 ? -cos : k == 2 ? -sin : sin;
        }

        float axisZ(final int k) {
            return k == 0 ? sin : k == 1 ? -sin : k == 2 ? cos : -cos;
        }

        /** The boulevard that leads most nearly in the direction (dx, dz). */
        int gateTowards(final float dx, final float dz) {
            int best = 0;
            for (int k = 1; k < 4; k++)
                if (axisX(k) * dx + axisZ(k) * dz > axisX(best) * dx + axisZ(best) * dz)
                    best = k;
            return best;
        }
    }

    // ------------------------------------------------------------------ farms, lone buildings, fences

    /** One farmstead: an axis-aligned rectangle (corner, size), its ground height and its look ({@link FarmPlan}). */
    static final class Farm {
        final int x0, z0, w, d, ground, seed, corner;
        final boolean rowsX, spruce, redBarn;

        /** @param corner the corner the yard lies in: bit 0 east, bit 1 south */
        Farm(final int x0, final int z0, final int w, final int d, final int ground, final int seed, final int corner) {
            this.x0 = x0;
            this.z0 = z0;
            this.w = w;
            this.d = d;
            this.ground = ground;
            this.seed = seed;
            this.corner = corner;
            final int h = hash(seed);
            rowsX = (h & 4) != 0;
            spruce = (h & 8) != 0;
            redBarn = (h & 48) != 0;
        }

        /** Distance from (x, z) to the farm's rectangle, 0 inside. */
        float dist(final double x, final double z) {
            final double ox = Math.max(Math.max(x0 - x, x - (x0 + w - 1)), 0), oz = Math.max(Math.max(z0 - z, z - (z0 + d - 1)), 0);
            return (float) Math.sqrt(ox * ox + oz * oz);
        }
    }

    /** One lone building: centre, ground height, kind and look ({@link SitePlan}), the way it faces. */
    static final class Site {
        final int x, z, ground, kind, rot, seed, zone;
        /** Half the size of its plot along x and z in the world. */
        final int hx, hz;

        Site(final int x, final int z, final int ground, final int kind, final int rot, final int seed, final int zone) {
            this.x = x;
            this.z = z;
            this.ground = ground;
            this.kind = kind;
            this.rot = rot;
            this.seed = seed;
            this.zone = zone;
            final int a = SitePlan.halfWidth(kind), b = SitePlan.halfDepth(kind);
            hx = (rot & 1) == 0 ? a : b;
            hz = (rot & 1) == 0 ? b : a;
        }

        /** Distance from (x, z) to the plot, 0 inside. */
        float dist(final double wx, final double wz) {
            final double ox = Math.max(Math.abs(wx - x) - hx, 0), oz = Math.max(Math.abs(wz - z) - hz, 0);
            return (float) Math.sqrt(ox * ox + oz * oz);
        }

        /** World direction the building faces. */
        int faceX() {
            return rot == 1 ? -1 : rot == 3 ? 1 : 0;
        }

        int faceZ() {
            return rot == 0 ? 1 : rot == 2 ? -1 : 0;
        }
    }

    /** One straight run of old fence or wall. */
    record Fence(int x0, int z0, int x1, int z1, int mat, int seed) {
        /** True if the run passes through block column (x, z): a chain of side-by-side blocks, so its posts join up. */
        boolean on(final int x, final int z) {
            final int dx = x1 - x0, dz = z1 - z0;
            if (Math.abs(dx) >= Math.abs(dz))
                return on(x, z, x0, z0, x1, z1);
            return on(z, x, z0, x0, z1, x1);
        }

        private static boolean on(final int a, final int b, final int a0, final int b0, final int a1, final int b1) {
            final int lo = Math.min(a0, a1), hi = Math.max(a0, a1);
            if (a < lo || a > hi || hi == lo)
                return false;
            final float k = (b1 - b0) / (float) (a1 - a0);
            final int here = Math.round(b0 + k * (a - a0)), before = a == lo ? here : Math.round(b0 + k * (a - 1 - a0));
            return b >= Math.min(here, before) && b <= Math.max(here, before);
        }
    }

    // ------------------------------------------------------------------ the continent

    final int s, sea;
    final RiverNet net;
    /** The land as nature made it, and as the cities have levelled it. */
    final RoadNet.Heights raw, heights;
    /** Terrain and climate at a place, without rivers, lakes or anything built. */
    interface Land {
        void at(int x, int z, Column out);
    }

    final Land land;
    final City[] cities;
    final RoadNet roads;
    /** Cost of places where a lake of the terrain model may lie (see {@link RoadNet}). */
    final RoadNet.Obstacle lakes;
    /** Blocks over which a farm's level ground blends into the land around it, and a building's plot. */
    static final float FARM_BLEND = 36f, SITE_BLEND = 14f;

    Civ(final int seed, final int sea, final int continent, final RiverNet net, final RoadNet.Heights heights, final Land land,
        final RoadNet.Obstacle lakes) {
        this.s = sub(seed, 900 + continent);
        this.sea = sea;
        this.net = net;
        this.raw = heights;
        this.heights = this::levelled;
        this.land = land;
        this.lakes = lakes;
        for (int i = 0; i < LOCKS; i++) {
            tileLocks[i] = new Object();
            ruralLocks[i] = new Object();
        }
        cities = sites();
        roads = new RoadNet(s, sea, net, cities, raw, this.heights, lakes);
    }

    private float levelled(final int x, final int z) {
        final City c = city(x, z);
        final float w = c == null ? 0f : 1f - smoothstep(0.97f, 1.25f, c.t(x, z));
        // the natural height is costly, and nothing of it is left in the city itself
        return w >= 1f ? c.ground : w <= 0f ? raw.at(x, z) : lerp(raw.at(x, z), c.ground, w);
    }

    private City[] sites() {
        final int n = net.nx * net.nz;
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
            if (relief > 60f)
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
            final int x = (int) net.px[i], z = (int) net.pz[i];
            boolean ok = true;
            for (final City c : list)
                if (Math.hypot(c.x - x, c.z - z) < minSpacing) {
                    ok = false;
                    break;
                }
            if (!ok)
                continue;
            // downtown itself must stand on good ground, whatever the size
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int q = 0; q < 25; q++) {
                final float h = raw.at(x + (q % 5 - 2) * 500, z + (q / 5 - 2) * 500);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
            if (lo < sea + 6f || hi - lo > 1.9f * City.RELIEF)
                continue;
            // as big as drawn, or as big as the land and the other cities leave room for; most are small, few are huge
            final int k = list.size();
            final float p = TerrainModel.rnd(s, k, 2, 1);
            for (float across = lerp(City.MIN_ACROSS, City.MAX_ACROSS, p * p); across > 3_000f; across *= 0.8f) {
                final City c = place(x, z, across, sub(s, 1000 + k), net.zone[i], list, lo, hi);
                if (c == null)
                    continue;
                list.add(c);
                break;
            }
        }
        return list.toArray(new City[0]);
    }

    /** A city of that size at (x, z), or null if too much of its ground is sea or mountains or it gets too near another. */
    private City place(final int x, final int z, final float across, final int seed, final int zone, final List<City> others, final float lo, final float hi) {
        final City plan = new City(x, z, across, 0, seed, zone);
        for (final City c : others)
            if (Math.hypot(c.x - x, c.z - z) < c.reach + plan.reach + 3_000f)
                return null;
        final int n = 8;
        final float[] h = new float[(2 * n + 1) * (2 * n + 1)];
        int in = 0;
        for (int j = -n; j <= n; j++)
            for (int i = -n; i <= n; i++) {
                final int px = x + Math.round(i * plan.reach / n), pz = z + Math.round(j * plan.reach / n);
                if (plan.outline(px, pz) < 0.8f)
                    h[in++] = raw.at(px, pz);
            }
        if (in == 0)
            return null;
        // the ground: the middle height of the dry land under it
        Arrays.sort(h, 0, in);
        int wet = 0;
        while (wet < in && h[wet] < sea + 6f)
            wet++;
        if (wet > 0.3f * in)
            return null;
        final City c = new City(x, z, across, Math.max(sea + 8, Math.round(h[(wet + in) / 2])), seed, zone);
        c.civ = this;
        int fit = 0;
        for (int i = 0; i < in; i++)
            if (c.unfit(h[i]) < 1f)
                fit++;
        if (fit < 0.7f * in)
            return null;
        if (Math.max(c.unfit(lo), c.unfit(hi)) > 0.95f)
            return null;
        return c;
    }

    /** Clearance from a city centre to a river's straight course: downtown, a valley and a big bend. */
    private static final float RIVER_CLEAR = 4_100f;

    /** True if a river segment of node i or its neighbours runs within {@code d} blocks of node i (chord distance). */
    private static boolean riverWithin(final RiverNet net, final int i, final float d) {
        final int gx = i % net.nx, gz = i / net.nx;
        for (int dz = -2; dz <= 2; dz++)
            for (int dx = -2; dx <= 2; dx++) {
                final int ax = gx + dx, az = gz + dz;
                if (ax < 0 || az < 0 || ax >= net.nx || az >= net.nz)
                    continue;
                final int j = az * net.nx + ax, r = net.recv[j];
                if (net.kind[j] != 0 && r >= 0 && RoadNet.segDist(net.px[i], net.pz[i], net.px[j], net.pz[j], net.px[r], net.pz[r]) < d)
                    return true;
            }
        return false;
    }

    // ------------------------------------------------------------------ the countryside, area by area

    private static final int LOCKS = 64;
    private final Object[] tileLocks = new Object[LOCKS], ruralLocks = new Object[LOCKS];
    private final ConcurrentHashMap<Long, Rural> rurals = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Tile> tiles = new ConcurrentHashMap<>();

    /**
     * One key per pair. Mixed, because {@link Long#hashCode} of a plain pair is cx ^ cz, the same for whole diagonals of
     * neighbouring tiles: the maps looked up for every column then searched long chains.
     */
    static long key(final int cx, final int cz) {
        return ((long) cx << 32 ^ cz & 0xffffffffL) * 0x9E3779B97F4A7C15L;
    }

    private static int lock(final long k) {
        return (int) (k * 0x9E3779B97F4A7C15L >>> 40) & LOCKS - 1;
    }

    /** The countryside of the river network cell (cx, cz) (cell coordinates of the world, not of the lattice). */
    Rural rural(final int cx, final int cz) {
        final long k = key(cx, cz);
        Rural r = rurals.get(k);
        if (r != null)
            return r;
        synchronized (ruralLocks[lock(k)]) {
            r = rurals.get(k);
            if (r == null) {
                r = new Rural(this, cx, cz);
                if (rurals.size() > 1_500)
                    rurals.clear();
                rurals.put(k, r);
            }
        }
        return r;
    }

    /** Visits the countryside of every river network cell within {@code range} blocks of (x, z). */
    void around(final int x, final int z, final int range, final java.util.function.Consumer<Rural> to) {
        for (int cz = Math.floorDiv(z - range, net.cell); cz <= Math.floorDiv(z + range, net.cell); cz++)
            for (int cx = Math.floorDiv(x - range, net.cell); cx <= Math.floorDiv(x + range, net.cell); cx++)
                to.accept(rural(cx, cz));
    }

    /** Everything near a square of 256 x 256 blocks: road segments, farms, buildings, fences. */
    static final class Tile {
        static final int BITS = 8, SIZE = 1 << BITS;
        /** Road segments, those of one road together: the road and the index of the segment's first point. */
        Road[] road;
        int[] seg;
        Farm[] farms;
        Site[] sites;
        City[] towns;
        Fence[] fences;

        boolean empty() {
            return seg.length == 0 && farms.length == 0 && sites.length == 0 && fences.length == 0;
        }
    }

    /** The tile block (x, z) lies in. */
    Tile tile(final int x, final int z) {
        final long k = key(x >> Tile.BITS, z >> Tile.BITS);
        Tile t = tiles.get(k);
        if (t != null)
            return t;
        synchronized (tileLocks[lock(k)]) {
            t = tiles.get(k);
            if (t == null) {
                t = build(x >> Tile.BITS, z >> Tile.BITS);
                if (tiles.size() > 12_000)
                    tiles.clear();
                tiles.put(k, t);
            }
        }
        return t;
    }

    private Tile build(final int tx, final int tz) {
        final int x0 = tx << Tile.BITS, z0 = tz << Tile.BITS, x1 = x0 + Tile.SIZE, z1 = z0 + Tile.SIZE;
        final Tile t = new Tile();
        final List<Road> rl = new ArrayList<>();
        final List<Integer> sl = new ArrayList<>();
        final float pad = RoadNet.HALF[RoadNet.HIGHWAY] + RoadNet.REACH;
        for (final Road r : roads.near(x0 + Tile.SIZE / 2, z0 + Tile.SIZE / 2, Tile.SIZE / 2 + pad))
            segments(r, x0, z0, x1, z1, rl, sl);
        final List<Farm> fl = new ArrayList<>();
        final List<Site> bl = new ArrayList<>();
        final List<City> tl = new ArrayList<>();
        final int m = 64;
        for (int cz = Math.floorDiv(z0 - m, net.cell); cz <= Math.floorDiv(z1 + m, net.cell); cz++)
            for (int cx = Math.floorDiv(x0 - m, net.cell); cx <= Math.floorDiv(x1 + m, net.cell); cx++) {
                final Rural u = rural(cx, cz);
                for (final Road r : u.lanes)
                    segments(r, x0, z0, x1, z1, rl, sl);
                for (final Farm f : u.farms)
                    if (f.x0 - FARM_BLEND < x1 && f.x0 + f.w + FARM_BLEND > x0 && f.z0 - FARM_BLEND < z1 && f.z0 + f.d + FARM_BLEND > z0)
                        fl.add(f);
                for (final Site b : u.sites)
                    if (b.x - b.hx - SITE_BLEND < x1 && b.x + b.hx + SITE_BLEND > x0 && b.z - b.hz - SITE_BLEND < z1 && b.z + b.hz + SITE_BLEND > z0)
                        bl.add(b);
                for (final City c : u.towns)
                    if (c.x - c.reach < x1 && c.x + c.reach > x0 && c.z - c.reach < z1 && c.z + c.reach > z0)
                        tl.add(c);
            }
        t.road = rl.toArray(new Road[0]);
        t.seg = sl.stream().mapToInt(Integer::intValue).toArray();
        t.farms = fl.toArray(new Farm[0]);
        t.sites = bl.toArray(new Site[0]);
        t.towns = tl.toArray(new City[0]);
        t.fences = Rural.fences(this, x0, z0, x1, z1);
        return t;
    }

    private static void segments(final Road r, final int x0, final int z0, final int x1, final int z1, final List<Road> rl, final List<Integer> sl) {
        final float pad = RoadNet.HALF[r.cls] + RoadNet.REACH;
        if (r.minX - pad > x1 || r.maxX + pad < x0 || r.minZ - pad > z1 || r.maxZ + pad < z0)
            return;
        for (int i = 0; i + 1 < r.x.length; i++)
            if (Math.min(r.x[i], r.x[i + 1]) - pad < x1 && Math.max(r.x[i], r.x[i + 1]) + pad > x0
                && Math.min(r.z[i], r.z[i + 1]) - pad < z1 && Math.max(r.z[i], r.z[i + 1]) + pad > z0) {
                rl.add(r);
                sl.add(i);
            }
    }

    // ------------------------------------------------------------------ per column

    /** City whose levelled ground may cover (x, z), or null. */
    City city(final int x, final int z) {
        for (final City c : cities) {
            final float dx = x - c.x, dz = z - c.z;
            if (dx * dx + dz * dz < c.reach * c.reach)
                return c;
        }
        return null;
    }

    /** The city or town whose levelled ground may cover (x, z), or null. */
    City settlement(final int x, final int z) {
        final City c = city(x, z);
        return c != null ? c : town(tile(x, z), x, z);
    }

    private static City town(final Tile t, final int x, final int z) {
        for (final City c : t.towns) {
            final float dx = x - c.x, dz = z - c.z;
            if (dx * dx + dz * dz < c.reach * c.reach)
                return c;
        }
        return null;
    }

    /** The farm whose ground (with its blend margin) covers (x, z), or null. */
    Farm farm(final int x, final int z) {
        for (final Farm f : tile(x, z).farms)
            if (f.dist(x, z) < FARM_BLEND)
                return f;
        return null;
    }

    /** The building whose plot (with its blend margin) covers (x, z), or null. */
    static Site site(final Tile t, final int x, final int z) {
        Site best = null;
        float bd = SITE_BLEND;
        for (final Site b : t.sites) {
            final float d = b.dist(x, z);
            if (d < bd) {
                bd = d;
                best = b;
            }
        }
        return best;
    }

    /** The roads near a column, one entry per class. Mutable; reused. */
    static final class RoadHit {
        /** Distance to the nearest road of each class, its bed height, the side (signed distance) and the way along it. */
        final float[] d = new float[3], y = new float[3], v = new float[3], along = new float[3];
        /** How far it runs under the ground there: 0 not at all, 1 in a tunnel (see {@link RoadNet#under}). */
        final float[] under = new float[3];
        /** Whether it is dug out there: in a tunnel, or so close to its mouth that the slope above may spill onto the road. */
        final boolean[] dug = new boolean[3];
        /** Whether the nearest road of the class is laid with gravel. */
        final boolean[] gravel = new boolean[3];
        /** The most important class whose surface covers the column, or -1; tunnels do not count. */
        int cls;
    }

    /**
     * Finds the roads near (x, z). Where several roads of a class come together their heights are averaged by nearness,
     * so junctions have no steps.
     */
    static void roads(final Tile t, final int x, final int z, final RoadHit o) {
        for (int c = 0; c < 3; c++) {
            o.d[c] = Float.MAX_VALUE;
            o.y[c] = 0f;
            o.under[c] = 0f;
            o.dug[c] = false;
        }
        o.cls = -1;
        final int n = t.seg.length;
        if (n == 0)
            return;
        float w0 = 0f, w1 = 0f, w2 = 0f;
        for (int k = 0; k < n; ) {
            final Road r = t.road[k];
            float best = Float.MAX_VALUE, bt = 0f, bs = 0f;
            int bi = 0;
            for (; k < n && t.road[k] == r; k++) {
                final int i = t.seg[k];
                final float rx = (float) (x + 0.5 - r.x[i]), rz = (float) (z + 0.5 - r.z[i]);
                final float ex = (float) (r.x[i + 1] - r.x[i]), ez = (float) (r.z[i + 1] - r.z[i]), l2 = ex * ex + ez * ez;
                final float u = l2 > 0f ? clamp((rx * ex + rz * ez) / l2, 0f, 1f) : 0f;
                final float qx = rx - ex * u, qz = rz - ez * u, d = qx * qx + qz * qz;
                if (d < best) {
                    best = d;
                    bt = u;
                    bi = i;
                    bs = ex * rz - ez * rx;
                }
            }
            final int c = r.cls;
            final float d = (float) Math.sqrt(best);
            if (d > RoadNet.HALF[c] + RoadNet.REACH)
                continue;
            // eased over about the width of the road, so roads that cross or merge meet without a step
            final float q = best / (RoadNet.HALF[c] * RoadNet.HALF[c] * 1.6f), w = 1f / ((1f + q) * (1f + q));
            o.y[c] += w * lerp(r.y[bi], r.y[bi + 1], bt);
            if (c == 0)
                w0 += w;
            else if (c == 1)
                w1 += w;
            else
                w2 += w;
            if (d < o.d[c]) {
                o.d[c] = d;
                o.gravel[c] = r.gravel;
                o.v[c] = bs < 0f ? -d : d;
                o.along[c] = (bi + bt) * r.step;
                o.under[c] = RoadNet.under(lerp(r.cover[bi], r.cover[bi + 1], bt));
                o.dug[c] = o.under[c] > 0f || Math.max(r.cover[bi], r.cover[bi + 1]) > 0f && RoadNet.under(Math.max(cover(r, bi, bt - MOUTH / r.step), cover(r, bi, bt + MOUTH / r.step))) > 0f;
            }
        }
        if (w0 > 0f)
            o.y[0] /= w0;
        if (w1 > 0f)
            o.y[1] /= w1;
        if (w2 > 0f)
            o.y[2] /= w2;
        for (int c = 2; c >= 0 && o.cls < 0; c--)
            if (o.d[c] <= RoadNet.HALF[c] && o.under[c] <= 0f)
                o.cls = c;
    }

    /** How far past the road surface a tunnel's wall reaches. */
    static final float TUNNEL_WALL = 1.3f;
    /** How far outside a tunnel's mouth the road is still dug out: the ground is only shaped to four blocks. */
    private static final float MOUTH = 8f;

    /** {@link Road#cover} at {@code t} segment lengths from point {@code i}. */
    private static float cover(final Road r, final int i, final float t) {
        final float at = clamp(i + t, 0f, r.cover.length - 1.001f);
        final int k = (int) at;
        return lerp(r.cover[k], r.cover[k + 1], at - k);
    }

    /** Tallest bank a road is laid on; over deeper hollows it runs on a bridge. */
    static final float BANK = 20f;

    /**
     * Levels city ground and farms into {@code col} (before rivers carve their valleys). {@code cell}: 0 for the world
     * itself; far-terrain samples leave out what is finer than their cells.
     */
    void apply(final int x, final int z, final Column col, final int cell) {
        final Tile t = cell < 256 ? tile(x, z) : null;
        City c = city(x, z);
        if (c == null && t != null)
            c = town(t, x, z);
        if (c != null) {
            final float w = 1f - smoothstep(0.97f, 1.25f, c.t(x, z));
            if (w > 0f) {
                col.height = lerp(col.height, c.ground, w);
                col.smooth = Math.max(col.smooth, w);
                final float b = CityPlan.covers(c, x, z);
                if (b == b) {
                    col.city = 1;
                    col.cityT = b;
                }
            }
        }
        if (t != null) {
            for (final Farm f : t.farms) {
                final float out = f.dist(x, z);
                if (out >= FARM_BLEND)
                    continue;
                col.height = lerp(col.height, f.ground, 1f - smoothstep(0f, FARM_BLEND, out));
                col.smooth = Math.max(col.smooth, 1f - smoothstep(6f, 16f, out));
                if (out == 0f)
                    col.farm = 1 + FarmPlan.kind(f, x, z);
                break;
            }
        }
        col.elevation = col.height - sea;
    }

    /**
     * Levels building plots and grades road beds into {@code col}, after the rivers: roads run down into the valleys and
     * bridge only the water.
     */
    void grade(final int x, final int z, final Column col, final RoadHit hit) {
        final Tile t = tile(x, z);
        if (t.empty())
            return;
        roads(t, x, z, hit);
        final boolean wet = col.riverKind != 0 || col.lakeLevel == col.lakeLevel;
        col.roadDist = Math.min(hit.under[1] > 0f ? Float.MAX_VALUE : hit.d[1] - RoadNet.HALF[1], hit.under[2] > 0f ? Float.MAX_VALUE : hit.d[2] - RoadNet.HALF[2]);
        // the lesser roads first, so they ramp up or down to the bigger road they meet
        for (int c = 0; c < 3; c++) {
            if (c == 1) {
                final Site b = site(t, x, z);
                if (b != null) {
                    final float out = b.dist(x, z);
                    col.height = lerp(col.height, b.ground, 1f - smoothstep(0f, SITE_BLEND, out));
                    col.smooth = Math.max(col.smooth, 1f - smoothstep(5f, SITE_BLEND, out));
                    if (out == 0f)
                        col.site = 1 + b.kind;
                }
            }
            final float half = RoadNet.HALF[c], d = hit.d[c];
            if (d > half + RoadNet.REACH)
                continue;
            final float in = hit.under[c];
            if (hit.dug[c] && d <= half + TUNNEL_WALL)
                col.tunnel = 1 + c;
            if (in >= 1f)
                continue; // a tunnel: the land above it stays as it is
            col.smooth = Math.max(col.smooth, (1f - in) * (1f - smoothstep(half + 6f, half + 14f, d)));
            final float y = hit.y[c], up = y - col.height;
            if (wet || up > BANK)
                continue; // a bridge crosses the river, a viaduct this hollow
            final float w = (1f - in) * (1f - smoothstep(half + 1f, half + 3f + Math.min(RoadNet.REACH - 4f, Math.abs(up) * 1.4f), d));
            col.height = lerp(col.height, y, w);
        }
        if (hit.cls >= 0 && (hit.cls > 0 || col.site == 0 && col.farm == 0)) {
            col.road = 1f;
            col.roadClass = 1 + hit.cls;
        }
        col.elevation = col.height - sea;
    }

    // ------------------------------------------------------------------ roads from afar

    private static final int FAR_BITS = 12;
    /** Road segments per 4096-block square for the far rings: x, z, next x, next z, class. */
    private final ConcurrentHashMap<Long, double[]> farTiles = new ConcurrentHashMap<>();
    private static final ThreadLocal<RoadHit> FAR_HIT = ThreadLocal.withInitial(RoadHit::new);

    /** See {@link TerrainModel#farRoad}. */
    float farRoad(final int x, final int z, final int cell) {
        float d1 = Float.MAX_VALUE, d2 = Float.MAX_VALUE;
        if (cell < 128) {
            final Tile t = tile(x, z);
            if (t.seg.length == 0)
                return 0f;
            final RoadHit h = FAR_HIT.get();
            roads(t, x, z, h);
            d1 = h.under[RoadNet.COUNTRY] > 0.5f ? Float.MAX_VALUE : h.d[RoadNet.COUNTRY];
            d2 = h.under[RoadNet.HIGHWAY] > 0.5f ? Float.MAX_VALUE : h.d[RoadNet.HIGHWAY];
            if (d1 < d2 && h.gravel[RoadNet.COUNTRY])
                return -share(d1, RoadNet.HALF[RoadNet.COUNTRY], cell);
            if (cell <= 16 && h.d[RoadNet.LANE] < 20f && Math.min(d1, d2) > RoadNet.HALF[RoadNet.HIGHWAY] + cell)
                return -share(h.d[RoadNet.LANE], RoadNet.HALF[RoadNet.LANE], cell);
        } else {
            final long k = key(x >> FAR_BITS, z >> FAR_BITS);
            double[] t = farTiles.get(k);
            if (t == null) {
                t = farTile(x >> FAR_BITS, z >> FAR_BITS);
                if (farTiles.size() > 20_000)
                    farTiles.clear();
                farTiles.put(k, t);
            }
            for (int i = 0; i < t.length; i += 5) {
                final float d = RoadNet.segDist(x, z, t[i], t[i + 1], t[i + 2], t[i + 3]);
                if (t[i + 4] == RoadNet.HIGHWAY)
                    d2 = Math.min(d2, d);
                else
                    d1 = Math.min(d1, d);
            }
        }
        return Math.max(share(d2, RoadNet.HALF[RoadNet.HIGHWAY], cell), share(d1, RoadNet.HALF[RoadNet.COUNTRY], cell));
    }

    private static float share(final float d, final float half, final int cell) {
        final float in = clamp((half + 0.5f * cell - d) / Math.min(2f * half, cell), 0f, 1f);
        return in * (float) Math.pow(Math.min(1f, 2f * half / cell), 0.6);
    }

    /** Every segment of the main roads per 4096-block square: x, z, next x, next z, class. */
    private final ConcurrentHashMap<Long, double[]> mainTiles = new ConcurrentHashMap<>();

    /** True if a highway or country road runs over, or right beside, the rectangle (u0, v0)..(u1, v1) of city {@code c}. */
    boolean roadOver(final City c, final float u0, final float v0, final float u1, final float v1) {
        final float mu = (u0 + u1) / 2, mv = (v0 + v1) / 2;
        final int tx = (int) Math.floor(c.x + (double) (mu * c.cos - mv * c.sin)) >> FAR_BITS, tz = (int) Math.floor(c.z + (double) (mu * c.sin + mv * c.cos)) >> FAR_BITS;
        final long k = key(tx, tz);
        double[] t = mainTiles.get(k);
        if (t == null) {
            t = mainTile(tx, tz);
            if (mainTiles.size() > 4_000)
                mainTiles.clear();
            mainTiles.put(k, t);
        }
        final double wx = c.x + (double) (mu * c.cos - mv * c.sin), wz = c.z + (double) (mu * c.sin + mv * c.cos), far = 60 + (u1 - u0 + v1 - v0) / 2;
        for (int i = 0; i < t.length; i += 5) {
            if (Math.abs(t[i] - wx) > far || Math.abs(t[i + 1] - wz) > far) // segments are 32 long
                continue;
            final float m = RoadNet.HALF[(int) t[i + 4]] + 3f;
            final float au = c.u(t[i], t[i + 1]), av = c.v(t[i], t[i + 1]), bu = c.u(t[i + 2], t[i + 3]), bv = c.v(t[i + 2], t[i + 3]);
            // the part of the segment between each pair of sides
            float lo = 0f, hi = 1f;
            for (int q = 0; q < 2; q++) {
                final float a = q == 0 ? au : av, e = (q == 0 ? bu : bv) - a, s0 = (q == 0 ? u0 : v0) - m - a, s1 = (q == 0 ? u1 : v1) + m - a;
                if (Math.abs(e) < 1e-4f) {
                    if (s0 > 0f || s1 < 0f)
                        hi = -1f;
                } else {
                    lo = Math.max(lo, Math.min(s0 / e, s1 / e));
                    hi = Math.min(hi, Math.max(s0 / e, s1 / e));
                }
            }
            if (lo <= hi)
                return true;
        }
        return false;
    }

    private double[] mainTile(final int tx, final int tz) {
        final int size = 1 << FAR_BITS, pad = 128;
        final double x0 = (double) tx * size - pad, z0 = (double) tz * size - pad, x1 = x0 + size + 2 * pad, z1 = z0 + size + 2 * pad;
        final List<double[]> l = new ArrayList<>();
        for (final Road r : roads.near((x0 + x1) / 2, (z0 + z1) / 2, size / 2f + pad))
            for (int i = 0; i + 1 < r.x.length; i++)
                if (Math.min(r.x[i], r.x[i + 1]) < x1 && Math.max(r.x[i], r.x[i + 1]) > x0 && Math.min(r.z[i], r.z[i + 1]) < z1 && Math.max(r.z[i], r.z[i + 1]) > z0)
                    l.add(new double[] {r.x[i], r.z[i], r.x[i + 1], r.z[i + 1], r.cls});
        final double[] o = new double[l.size() * 5];
        for (int i = 0; i < l.size(); i++)
            System.arraycopy(l.get(i), 0, o, 5 * i, 5);
        return o;
    }

    private double[] farTile(final int tx, final int tz) {
        final int size = 1 << FAR_BITS;
        final double x0 = (double) tx * size - 400, z0 = (double) tz * size - 400, x1 = x0 + size + 800, z1 = z0 + size + 800;
        double[] o = new double[256];
        int n = 0;
        for (final Road r : roads.near((x0 + x1) / 2, (z0 + z1) / 2, size / 2f + 400f)) {
            final int step = 4; // every 128 blocks is plenty from this far
            for (int i = 0; i + 1 < r.x.length; i += step) {
                final int j = Math.min(r.x.length - 1, i + step);
                if (Math.min(r.x[i], r.x[j]) > x1 || Math.max(r.x[i], r.x[j]) < x0 || Math.min(r.z[i], r.z[j]) > z1 || Math.max(r.z[i], r.z[j]) < z0)
                    continue;
                if (RoadNet.under(r.cover[i]) > 0.5f && RoadNet.under(r.cover[j]) > 0.5f)
                    continue; // in a tunnel
                if (n + 5 > o.length)
                    o = Arrays.copyOf(o, o.length * 2);
                o[n++] = r.x[i];
                o[n++] = r.z[i];
                o[n++] = r.x[j];
                o[n++] = r.z[j];
                o[n++] = r.cls;
            }
        }
        return Arrays.copyOf(o, n);
    }

    // ------------------------------------------------------------------ where players start

    /**
     * A place on a highway some hundred blocks outside a city, on solid level ground: {x, z, Y of the road's top block,
     * yaw towards the city}. Cities near (x, z) in temperate country first. Null if this continent has no highway.
     */
    float[] start(final int x, final int z, final TerrainModel model) {
        final Integer[] order = new Integer[cities.length];
        for (int i = 0; i < order.length; i++)
            order[i] = i;
        Arrays.sort(order, java.util.Comparator.comparingDouble(
            i -> Math.hypot(cities[i].x - x, cities[i].z - z) + (cities[i].zone == Climate.TEMPERATE ? 0 : cities[i].zone == Climate.POLAR ? 4e6 : 1e6)));
        for (int pass = 0; pass < 2; pass++)
            for (final int ci : order) {
                final City c = cities[ci];
                final int node = roads.node(c.x, c.z);
                for (int dir = 0; dir < 8; dir++) {
                    if (roads.cls(node, dir) < (pass == 0 ? RoadNet.HIGHWAY : 0))
                        continue;
                    // out of the city along the main roads, from junction to junction, to the first good place past its edge
                    int at = node, d = dir;
                    for (int leg = 0; leg < 40 && d >= 0; leg++) {
                        final float[] p = start(c, roads.road(roads.edge(at, d)), d < 4, model);
                        if (p != null)
                            return p;
                        final int from = at;
                        at = roads.step(at, d);
                        d = -1;
                        double far = 0;
                        for (int q = 0; q < 8; q++) {
                            final int to = roads.step(at, q);
                            if (to < 0 || to == from || roads.cls(at, q) < (pass == 0 ? RoadNet.HIGHWAY : 0))
                                continue;
                            final double out = Math.hypot(roads.px[to] - c.x, roads.pz[to] - c.z) - Math.hypot(roads.px[at] - c.x, roads.pz[at] - c.z);
                            if (out > far) {
                                far = out;
                                d = q;
                            }
                        }
                    }
                }
            }
        return null;
    }

    /** The first good place to start on a road that leads out of a city, or null. */
    private static float[] start(final City c, final Road r, final boolean fwd, final TerrainModel model) {
        final int n = r.x.length;
        for (int k = 2; k + 2 < n; k++) {
            final int i = fwd ? k : n - 1 - k, j = fwd ? k - 1 : n - k;
            if (c.outline(r.x[i], r.z[i]) < 1.1f)
                continue;
            boolean ok = true;
            for (int q = k - 1; q <= k + 1 && ok; q++) {
                final int e = fwd ? q : n - 1 - q;
                final Column col = model.column((int) Math.floor(r.x[e]), (int) Math.floor(r.z[e]));
                ok = col.roadClass == 1 + r.cls && col.city == 0 && col.riverKind == 0 && col.lakeLevel != col.lakeLevel && Math.abs(col.height - r.y[e]) < 0.8f
                    && Math.abs(r.y[e] - r.y[i]) < 4f;
            }
            if (!ok)
                continue;
            // a step to the side of the middle line, in the lane that leads into the city
            final double dx = r.x[j] - r.x[i], dz = r.z[j] - r.z[i], l = Math.max(1e-3, Math.hypot(dx, dz)), side = r.cls == RoadNet.HIGHWAY ? 3.0 : 1.0;
            final int px = (int) Math.floor(r.x[i] - dz / l * side), pz = (int) Math.floor(r.z[i] + dx / l * side);
            return new float[] {px, pz, model.top(px, pz), (float) Math.toDegrees(Math.atan2(-dx, dz))};
        }
        return null;
    }

    /** See {@link TerrainModel#farCity}. */
    float farCity(final int x, final int z, final int cell, final float[] sky) {
        sky[0] = 0f;
        for (final City c : cities) {
            final float far = c.reach + cell * 0.71f, dx = x - c.x, dz = z - c.z;
            if (dx * dx + dz * dz >= far * far)
                continue;
            int n = 0;
            float up = 0f;
            for (int j = 0; j < 4; j++)
                for (int i = 0; i < 4; i++) {
                    final float b = c.covers(x - cell / 2 + (2 * i + 1) * cell / 8, z - cell / 2 + (2 * j + 1) * cell / 8);
                    if (b == b) {
                        n++;
                        up += FarSample.skyline(b);
                    }
                }
            if (n > 0) {
                sky[0] = up / n;
                return n / 16f;
            }
        }
        return 0f;
    }

    /** See {@link TerrainModel#farTown}. */
    float farTown(final int x, final int z, final int cell) {
        final int m = cell / 2;
        for (int cz = Math.floorDiv(z - m, net.cell); cz <= Math.floorDiv(z + m, net.cell); cz++)
            for (int cx = Math.floorDiv(x - m, net.cell); cx <= Math.floorDiv(x + m, net.cell); cx++)
                for (final City c : rural(cx, cz).towns) {
                    final float far = c.reach + cell * 0.71f, dx = x - c.x, dz = z - c.z;
                    if (dx * dx + dz * dz >= far * far)
                        continue;
                    int n = 0;
                    for (int j = 0; j < 8; j++)
                        for (int i = 0; i < 8; i++) {
                            final float b = CityPlan.covers(c, x - m + (2 * i + 1) * cell / 16, z - m + (2 * j + 1) * cell / 16);
                            if (b == b)
                                n++;
                        }
                    if (n > 0)
                        return n / 64f;
                }
        return 0f;
    }

    /** Marks city ground in a coarse far column, without changing its height. */
    void mark(final int x, final int z, final Column col) {
        final City c = city(x, z);
        if (c == null)
            return;
        final float b = c.covers(x, z);
        if (b == b && col.height > sea) {
            col.city = 1;
            col.cityT = b;
        }
    }

    /**
     * True if a city, farm, building or road lies within {@code margin} blocks of (x, z). Lanes and buildings count only
     * for small margins: bigger lakes are kept in mind when those are placed. Far terrain ({@code fine} false) asks about
     * cities and main roads only.
     */
    boolean occupied(final int x, final int z, final float margin, final boolean fine) {
        return occupied(x, z, margin, fine, margin < 60f);
    }

    /** @param small count lanes and lone buildings too */
    boolean occupied(final int x, final int z, final float margin, final boolean fine, final boolean small) {
        for (final City c : cities)
            if (Math.hypot(x - c.x, z - c.z) < c.reach + margin && c.outline(x, z) < 1.25f + 0.28f * margin / City.CITY_FRINGE)
                return true;
        final int m = (int) Math.ceil(margin + FARM_BLEND);
        for (int cz = Math.floorDiv(z - m, net.cell); cz <= Math.floorDiv(z + m, net.cell); cz++)
            for (int cx = Math.floorDiv(x - m, net.cell); fine && cx <= Math.floorDiv(x + m, net.cell); cx++) {
                final Rural u = rural(cx, cz);
                for (final Farm f : u.farms)
                    if (f.dist(x, z) < margin + FARM_BLEND)
                        return true;
                for (final City c : u.towns)
                    if (Math.hypot(x - c.x, z - c.z) < c.reach + margin)
                        return true;
                if (small)
                    for (final Site b : u.sites)
                        if (b.dist(x, z) < margin + SITE_BLEND)
                            return true;
                for (final Road r : u.lanes)
                    if ((small || r.cls != RoadNet.LANE) && r.dist(x, z, margin + 6f, null) < margin + 6f)
                        return true;
            }
        for (final Road r : roads.near(x, z, margin + 12f))
            if (r.dist(x, z, margin + 12f, null) < margin + 12f)
                return true;
        return false;
    }
}
