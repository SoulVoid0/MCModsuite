package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

/**
 * What lies under an abandoned city, a pure function of the city and the block position like {@link CityPlan}:
 * <ul>
 * <li>the metro: two tracks in a tunnel under every avenue and both boulevards, 23 blocks down, with a station between every
 * two crossings and stairs down to it from the pavement on both sides;
 * <li>sewers under every third of the other streets, 11 blocks down, with manholes.
 * </ul>
 * Lines of the same kind cross on the level and open into each other. Nothing runs under the rivers: the tunnels are walled off there,
 * and wherever the ground above is not the city's own they have caved in. All of it lies in a biome where nothing spawns
 * ({@link #biome}). The shell is of blocks no cave cuts through.
 */
final class CityTunnels {

    /** The track bed, the ceiling of a station, the sewers' walkways and their ceiling, below the city's ground block. */
    static final int BED = 23, STATION_TOP = 15, WALK = 12, SEWER_TOP = 9;
    /** Half the length of a station. */
    private static final int HALF = 14;
    /** Steps from the pavement down to the platform. */
    private static final int STEPS = 22;

    /** A column's place along one line: t across it (0..9 between the tunnel's walls, 0..5 in a sewer), s along street block k. */
    private static final class Way {
        boolean first, metro, station, end;
        int b, k, t, s, along;
        /** Distance along the line from the middle of the station. */
        int d;
    }

    private static boolean street(final Civ.City c, final int b, final boolean first) {
        return b != 0 && CityPlan.width(c, b, first) == c.street;
    }

    private static boolean metro(final Civ.City c, final int b, final boolean first) {
        return b == 0 || CityPlan.width(c, b, first) == c.avenue;
    }

    /** Whether line b (across u if first) runs under street block k: only where the city was built on one side of it. */
    private static boolean open(final Civ.City c, final boolean first, final int b, final int k) {
        final float p = first ? c.block(b, k) : c.block(k, b), q = first ? c.block(b - 1, k) : c.block(k, b - 1);
        return p == p || q == q;
    }

    /** One station between every two crossings of the metro, away from the crossings themselves. */
    static boolean station(final Civ.City c, final boolean first, final int b, final int k) {
        return metro(c, b, first) && k != -1 && Math.floorMod(k + (first ? c.seed >> 4 : c.seed), first ? 5 : 4) == 2 && street(c, k, !first) && street(c, k + 1, !first)
            && open(c, first, b, k);
    }

    /** Middle of the buildings' side of a street block with a street of ordinary width before it. */
    private static int middle(final Civ.City c, final boolean first) {
        return (c.street + (first ? c.pv : c.pu)) / 2;
    }

    /** The line of a kind under or beside the column p across and q along; null if there is none within {@code far} blocks. */
    private static Way way(final Civ.City c, final boolean metro, final boolean first, final int p, final int q, final int far) {
        final int pitch = first ? c.pu : c.pv, len = first ? c.pv : c.pu, in = metro ? 9 : 5;
        for (int b = Math.floorDiv(p, pitch); b <= Math.floorDiv(p, pitch) + 1; b++) {
            if (metro ? !metro(c, b, first) : !(street(c, b, first) && Math.floorMod(b, 3) == 1))
                continue;
            final int t = p - b * pitch + (!metro ? -2 : b == 0 ? 5 : -3);
            if (t < -far || t > in + far)
                continue;
            final int k = Math.floorDiv(q, len);
            if (!open(c, first, b, k))
                return null;
            final Way w = new Way();
            w.first = first;
            w.metro = metro;
            w.b = b;
            w.k = k;
            w.t = t;
            w.along = q;
            w.s = q - k * len;
            w.d = w.s - middle(c, first);
            w.station = metro && station(c, first, b, k);
            w.end = w.s == 0 && !open(c, first, b, k - 1) || w.s == len - 1 && !open(c, first, b, k + 1);
            return w;
        }
        return null;
    }

    private static boolean inStation(final Way w, final int more) {
        return w.station && w.t >= -2 - more && w.t <= 11 + more && w.d >= -HALF - more && w.d < HALF + more;
    }

    private static boolean inside(final Way w) {
        return w != null && !w.end && (w.t >= 0 && w.t <= (w.metro ? 9 : 5) || inStation(w, 0));
    }

    private static boolean shell(final Way w) {
        return w != null && (w.t >= -1 && w.t <= (w.metro ? 10 : 6) || inStation(w, 1));
    }

    /**
     * Builds the tunnels in column (x, z).
     *
     * @param firm the ground above is the city's own, level and dry; elsewhere the tunnels are full of rubble
     * @param pavement the surface is the city's too, not a highway's
     */
    static void build(final Civ.City c, final int x, final int z, final boolean firm, final boolean pavement, final float ground, final Mat.Sink sink) {
        if (c.town)
            return;
        final int u = (int) Math.floor(c.u(x + 0.5, z + 0.5)), v = (int) Math.floor(c.v(x + 0.5, z + 0.5));
        final Way mu = way(c, true, true, u, v, 9), mv = way(c, true, false, v, u, 9);
        if (mu != null || mv != null)
            metro(c, x, z, mu, mv, firm, ground, sink);
        if (mu != null && mu.station)
            stairs(c, x, z, mu, firm, pavement, ground, sink);
        if (mv != null && mv.station)
            stairs(c, x, z, mv, firm, pavement, ground, sink);
        final Way su = way(c, false, true, u, v, 3), sv = way(c, false, false, v, u, 3);
        if (su != null || sv != null) {
            sewer(c, x, z, su, sv, firm, ground, sink);
            if (firm && pavement) {
                if (su != null)
                    manhole(c, x, z, su, sink);
                if (sv != null)
                    manhole(c, x, z, sv, sink);
            }
        }
    }

    private static int brick(final Civ.City c, final int x, final int y, final int z) {
        final float r = CityPlan.h01(c.seed, x, y, z);
        return r < 0.2f ? Mat.CRACKED : r < 0.42f ? Mat.MOSSY : Mat.STONE_BRICKS;
    }

    private static void fill(final Civ.City c, final int x, final int z, final int from, final int to, final Mat.Sink sink) {
        for (int y = from; y <= to; y++)
            sink.set(x, y, z, brick(c, x, y, z));
    }

    /** Whether the city's streets follow the compass, so that rails can. */
    private static boolean straight(final Civ.City c) {
        return Math.abs(c.cos) < 1e-3f || Math.abs(c.sin) < 1e-3f;
    }

    private static float once(final Civ.City c, final Way w, final int n) {
        return CityPlan.h01(c.seed, w.b * 2 + (w.first ? 1 : 0), 60 + n, w.k);
    }

    // ------------------------------------------------------------------ the metro

    private static void metro(final Civ.City c, final int x, final int z, final Way a, final Way b, final boolean firm, final float ground, final Mat.Sink sink) {
        final boolean ia = inside(a), ib = inside(b);
        if (!ia && !ib && !shell(a) && !shell(b))
            return;
        final int G = CityPlan.floorY(c), F = G - BED;
        final Way w = ia ? a : ib ? b : shell(a) ? a : b;
        // the ring round a station is its wall; where the line leaves it, the wall stands over the lower tunnel
        final boolean ring = inStation(w, 1), stop = ring && (!ia && !ib || inStation(w, 0));
        final int top = stop ? G - STATION_TOP : F + (w.t == 0 || w.t == 9 ? 5 : 6), roof = ring ? G - STATION_TOP + 1 : F + 7;
        if (!firm) {
            fill(c, x, z, F - 1, Math.min(roof, (int) ground - 4), sink);
            return;
        }
        if (!ia && !ib) {
            fill(c, x, z, F - 1, roof, sink);
            if (stop && w.d >= -HALF && w.d < HALF) { // tiles, with a band in the station's colour
                final int band = pick(once(c, w, 1), Mat.RED_CONCRETE, Mat.BLUE_CONCRETE, Mat.YELLOW_CONCRETE, Mat.GREEN_CONCRETE, Mat.ORANGE_CONCRETE, Mat.LIGHT_BLUE_CONCRETE);
                for (int y = F + 2; y <= F + 7; y++)
                    if (CityPlan.h01(c.seed, x, y + 7, z) > 0.12f)
                        sink.set(x, y, z, y == F + 5 ? band : Mat.QUARTZ);
            }
            return;
        }
        final boolean cross = ia && ib;
        final float r = CityPlan.h01(c.seed, x, 50, z);
        sink.set(x, F - 1, z, brick(c, x, F - 1, z));
        sink.set(x, F, z, r < 0.4f ? Mat.COBBLE : r < 0.6f ? Mat.MOSSY_COBBLE : Mat.GRAY_CONCRETE);
        for (int y = F + 1; y <= top; y++)
            sink.set(x, y, z, Mat.AIR);
        fill(c, x, z, top + 1, roof, sink);
        if (!cross && (w.t == 4 || w.t == 5) && Math.floorMod(w.along, 12) == 0) {
            fill(c, x, z, F + 1, top, sink);
            return;
        }
        track(c, x, z, F, ia ? a : null, ib ? b : null, sink);
        if (cross)
            return;
        final float heap = fbm(sub(c.seed, 31), x, 0f, z, 0f, 9, 2, 0.5f);
        final boolean rail = w.t == 2 || w.t == 7;
        if (stop && (w.t <= 0 || w.t >= 9)) {
            platform(c, x, z, F, w, top, sink);
        } else {
            if (stop && train(c, x, z, F, w, sink))
                return;
            if (!stop && (w.t == 0 || w.t == 9)) {
                sink.set(x, F + 1, z, Mat.STONE_BRICK_SLAB);
                if (Math.floorMod(w.along, 24) == 8 && r < 0.4f)
                    sink.set(x, top, z, Mat.LANTERN);
            }
            if (heap > 0.45f && !rail)
                for (int y = 1; y <= 1 + (int) ((heap - 0.45f) * 12f) && y < 4; y++)
                    sink.set(x, F + y, z, CityPlan.h01(c.seed, x, F + y, z) < 0.5f ? Mat.COBBLE : Mat.MOSSY_COBBLE);
        }
        if (r > 0.985f)
            sink.set(x, top, z, Mat.COBWEB);
    }

    /** Rails, or in cities laid out askew dark strips where they were. */
    private static void track(final Civ.City c, final int x, final int z, final int F, final Way a, final Way b, final Mat.Sink sink) {
        final Way w = a != null && (a.t >= 1 && a.t <= 3 || a.t >= 6 && a.t <= 8) ? a : b;
        if (w == null || w.t < 1 || w.t > 8 || w.t == 4 || w.t == 5)
            return;
        final boolean mid = w.t == 2 || w.t == 7;
        if (straight(c)) {
            if (mid && CityPlan.h01(c.seed, x, 51, z) > 0.07f)
                sink.set(x, F + 1, z, Mat.facing(Mat.RAIL, CityPlan.worldDir(c, w.first ? 2 : 1)));
            else if (!mid && Math.floorMod(w.along, 2) == 0)
                sink.set(x, F, z, Mat.SPRUCE);
        } else if (!mid)
            sink.set(x, F, z, Mat.POLISHED_DEEPSLATE);
    }

    private static void platform(final Civ.City c, final int x, final int z, final int F, final Way w, final int top, final Mat.Sink sink) {
        final boolean edge = w.t == 0 || w.t == 9, wall = w.t == -2 || w.t == 11;
        final float r = CityPlan.h01(c.seed, x, 52, z);
        sink.set(x, F + 1, z, edge ? Mat.YELLOW_CONCRETE : r < 0.15f ? Mat.CRACKED : r < 0.5f ? Mat.SMOOTH_STONE : Mat.POLISHED_ANDESITE);
        if ((w.t == -1 || w.t == 10) && Math.floorMod(w.d, 7) == 0)
            sink.set(x, top + 1, z, r < 0.55f ? Mat.SEA_LANTERN : Mat.BLACK_CONCRETE);
        if (!wall)
            return;
        final int back = CityPlan.worldDir(c, w.first ? w.t < 0 ? 3 : 1 : w.t < 0 ? 0 : 2);
        if (w.d == -HALF + 1 && once(c, w, w.t < 0 ? 2 : 3) < 0.6f)
            sink.set(x, F + 2, z, Mat.loot(Mat.BARREL, back, once(c, w, w.t < 0 ? 4 : 5) < 0.5f ? Mat.LOOT_SHOP : Mat.LOOT_RUIN));
        else if (w.d > -9 && w.d < 9 && Math.floorMod(w.d, 6) < 3)
            sink.set(x, F + 2, z, Mat.facing(Mat.OAK_STAIRS, back));
    }

    /** Two cars that never left; false where the track is clear. */
    private static boolean train(final Civ.City c, final int x, final int z, final int F, final Way w, final Mat.Sink sink) {
        final boolean near = w.t >= 1 && w.t <= 3;
        if (!near && (w.t < 6 || w.t > 8) || once(c, w, near ? 6 : 7) > 0.35f || w.d < -12 || w.d > 11)
            return false;
        final int d = w.d < 0 ? w.d + 12 : w.d; // 0..11 along the car
        if (w.d == -1 || w.d == 0)
            return false;
        final boolean middle = w.t == 2 || w.t == 7, front = w.d < 0 ? d == 0 || d == 10 : d == 1 || d == 11, door = (w.t == 1 || w.t == 8) && Math.floorMod(d, 5) == 3;
        sink.set(x, F + 1, z, Mat.GRAY_CONCRETE);
        for (int y = 2; y <= 4; y++) {
            final boolean smashed = CityPlan.h01(c.seed, x, F + y, z) < 0.3f;
            final int m = door && y <= 3 || middle && !front ? Mat.AIR : y == 3 ? smashed ? Mat.AIR : Mat.GLASS : y == 2 ? Mat.WHITE_CONCRETE
                : pick(once(c, w, 1), Mat.RED_CONCRETE, Mat.BLUE_CONCRETE, Mat.YELLOW_CONCRETE, Mat.GREEN_CONCRETE, Mat.ORANGE_CONCRETE, Mat.LIGHT_BLUE_CONCRETE);
            sink.set(x, F + y, z, m);
        }
        sink.set(x, F + 5, z, Mat.LIGHT_GRAY_CONCRETE);
        return true;
    }

    /** Whether stairs lead down to a station on a side (+1 or -1): not where a mall or a village has taken the pavement. */
    private static boolean entrance(final Civ.City c, final boolean first, final int b, final int k, final int side) {
        final int o = side > 0 ? b : b - 1;
        final float at = first ? c.block(o, k) : c.block(k, o);
        return at == at && !built(c, first, o, k);
    }

    /** Under a highway the stairs lie closed, and where the ground is not the city's they are full of rubble. */
    private static void stairs(final Civ.City c, final int x, final int z, final Way w, final boolean firm, final boolean pavement, final float ground, final Mat.Sink sink) {
        final int side = w.t > 4 ? 1 : -1, t = side > 0 ? w.t : 9 - w.t, t0 = w.b == 0 ? 14 : 13; // the two columns of steps: t0, t0 + 1
        if (t < 12 || t > t0 + 2 || w.d < -12 || w.d > HALF || !entrance(c, w.first, w.b, w.k, side))
            return;
        final int G = CityPlan.floorY(c), F = G - BED, i = w.d + 11;
        final boolean step = t == t0 || t == t0 + 1;
        if (!firm) {
            if (i >= 0)
                fill(c, x, z, i < STEPS ? Math.max(G - i - 1, t > 12 ? 0 : G - STATION_TOP + 1) : F, Math.min(i < STEPS ? G - i + 5 : F + 6, (int) ground - 4), sink);
            return;
        }
        if (i < 0) { // a post with a lamp marks the way down
            if (t == t0 - 1 && pavement) {
                for (int y = 1; y <= 3; y++)
                    sink.set(x, G + y, z, y == 3 ? Mat.BLUE_CONCRETE : Mat.POLISHED_ANDESITE);
                sink.set(x, G + 4, z, Mat.SEA_LANTERN);
            }
            return;
        }
        if (i >= STEPS) { // the landing, and the way through to the platform
            if (w.d < HALF && t < t0 + 2) {
                sink.set(x, F, z, brick(c, x, F, z));
                sink.set(x, F + 1, z, Mat.POLISHED_ANDESITE);
                for (int y = F + 2; y <= F + 5; y++)
                    sink.set(x, y, z, Mat.AIR);
                sink.set(x, F + 6, z, brick(c, x, F + 6, z));
            } else if (t > 12)
                fill(c, x, z, F, F + 6, sink);
            return;
        }
        final int tread = G - i;
        if (!step) {
            if (t > 12 || tread + 5 > G - STATION_TOP)
                fill(c, x, z, Math.max(tread - 1, t > 12 ? 0 : G - STATION_TOP + 1), Math.min(tread + 5, G - 1), sink);
            if (t == t0 - 1 && i < 5 && pavement)
                sink.set(x, G + 1, z, Mat.join(Mat.STONE_BRICK_WALL));
            return;
        }
        if (!pavement && i < 3) {
            fill(c, x, z, tread - 1, G - 1, sink);
            return;
        }
        sink.set(x, tread - 1, z, brick(c, x, tread - 1, z));
        sink.set(x, tread, z, Mat.facing(Mat.STONE_BRICK_STAIRS, CityPlan.worldDir(c, w.first ? 0 : 3)));
        for (int y = tread + 1; y <= (i >= 5 ? tread + 4 : pavement ? G + 3 : G - 1); y++)
            sink.set(x, y, z, Mat.AIR);
        if (i > 5)
            sink.set(x, tread + 5, z, i % 7 == 0 && t == t0 && CityPlan.h01(c.seed, x, 53, z) < 0.6f ? Mat.SEA_LANTERN : brick(c, x, tread + 5, z));
        else if (i == 5 && pavement)
            sink.set(x, G + 1, z, Mat.join(Mat.STONE_BRICK_WALL));
    }

    /** The top of the stairs of a station under street block k on line b, or null if none lead down to it. */
    static double[] way(final Civ.City c, final boolean first, final int b, final int k) {
        if (c.town || !station(c, first, b, k))
            return null;
        for (int side = 1; side >= -1; side -= 2)
            if (entrance(c, first, b, k, side)) {
                final int t0 = b == 0 ? 14 : 13;
                final double p = b * (first ? c.pu : c.pv) + (b == 0 ? -5 : 3) + (side > 0 ? t0 + 1 : 9 - t0), q = k * (first ? c.pv : c.pu) + middle(c, first) - 12.5;
                final double u = first ? p : q, v = first ? q : p;
                return new double[] {c.x + u * c.cos - v * c.sin, c.z + u * c.sin + v * c.cos};
            }
        return null;
    }

    // ------------------------------------------------------------------ the sewers

    private static void sewer(final Civ.City c, final int x, final int z, final Way a, final Way b, final boolean firm, final float ground, final Mat.Sink sink) {
        final boolean ia = inside(a), ib = inside(b);
        if (!ia && !ib && !shell(a) && !shell(b))
            return;
        final int G = CityPlan.floorY(c), W = G - WALK, top = G - SEWER_TOP;
        if (!firm || !ia && !ib) {
            fill(c, x, z, W - 1, firm ? top + 1 : Math.min(top + 1, (int) ground - 4), sink);
            return;
        }
        final boolean water = ia && (a.t == 2 || a.t == 3) || ib && (b.t == 2 || b.t == 3);
        sink.set(x, W - 1, z, brick(c, x, W - 1, z));
        sink.set(x, W, z, water ? Mat.WATER : brick(c, x, W, z));
        for (int y = W + 1; y <= top; y++)
            sink.set(x, y, z, Mat.AIR);
        sink.set(x, top + 1, z, brick(c, x, top + 1, z));
        if (water || ia && ib)
            return;
        final Way w = ia ? a : b;
        final boolean wall = w.t == 0 || w.t == 5;
        final float r = CityPlan.h01(c.seed, x, 54, z);
        if (wall && r < 0.004f)
            sink.set(x, W + 1, z, Mat.loot(Mat.BARREL, Mat.SOUTH, Mat.LOOT_RUIN));
        else if (wall && r > 0.97f)
            sink.set(x, top, z, Mat.COBWEB);
        else if (wall && Math.floorMod(w.along, 20) == 3 && r < 0.3f)
            sink.set(x, top, z, Mat.LANTERN);
        else if (r > 0.9f)
            sink.set(x, W + 1, z, Mat.MOSS_CARPET);
    }

    /** Whether a public place (which may lie across the street) or a village has taken the street block. */
    private static boolean built(final Civ.City c, final boolean first, final int b, final int k) {
        final int bu = first ? b : k, bv = first ? k : b;
        final float at = c.block(bu, bv);
        if (at != at)
            return false;
        final PublicPlan.Cell e = PublicPlan.cell(c, bu, bv);
        return e.at(bu, bv) != null || e.village(bu, bv) != null;
    }

    /** A shaft with a ladder from the street, in the middle of every other street block. */
    private static void manhole(final Civ.City c, final int x, final int z, final Way w, final Mat.Sink sink) {
        if ((w.k & 1) != 0 || Math.abs(w.d) > 3 || w.t < -3 || w.t > 3)
            return;
        final double p = w.b * (w.first ? c.pu : c.pv) + 3.0, q = w.k * (w.first ? c.pv : c.pu) + middle(c, w.first) + 0.5, u = w.first ? p : q, v = w.first ? q : p;
        final int dx = x - (int) Math.floor(c.x + u * c.cos - v * c.sin), dz = z - (int) Math.floor(c.z + u * c.sin + v * c.cos);
        if (Math.abs(dx) > 1 || Math.abs(dz) > 1 || built(c, w.first, w.b, w.k) || built(c, w.first, w.b - 1, w.k))
            return;
        final int G = CityPlan.floorY(c);
        if (dx == 0 && dz == 0) {
            for (int y = G - WALK + 1; y < G; y++)
                sink.set(x, y, z, Mat.facing(Mat.LADDER, Mat.SOUTH));
            sink.set(x, G, z, Mat.form(Mat.SPRUCE_TRAPDOOR, 1));
            sink.set(x, G + 1, z, Mat.AIR);
        } else
            fill(c, x, z, dx == 0 && dz == -1 ? G - WALK : G - SEWER_TOP + 1, G - 1, sink);
    }

    // ------------------------------------------------------------------ the biome

    /**
     * The rows of biome cells (4 blocks each) the tunnels under or beside (x, z) reach through: the lowest in the upper half,
     * the highest in the lower; {@link #NONE} if there are none. The game blurs biomes over a few blocks, so it takes a margin.
     */
    static long biome(final Civ.City c, final int x, final int z) {
        if (c.town)
            return NONE;
        final int u = (int) Math.floor(c.u(x + 0.5, z + 0.5)), v = (int) Math.floor(c.v(x + 0.5, z + 0.5));
        final boolean m = near(c, true, true, u, v) || near(c, true, false, v, u), s = near(c, false, true, u, v) || near(c, false, false, v, u);
        if (!m && !s)
            return NONE;
        final int G = CityPlan.floorY(c);
        return (long) Math.floorDiv(m ? G - BED - 1 : G - WALK - 1, 4) << 32 | Math.floorDiv(G - SEWER_TOP + 2, 4) & 0xffffffffL;
    }

    static final long NONE = Long.MIN_VALUE;

    private static boolean near(final Civ.City c, final boolean metro, final boolean first, final int p, final int q) {
        final int far = metro ? 13 : 7;
        return way(c, metro, first, p, q, far) != null || way(c, metro, first, p, q - 6, far) != null || way(c, metro, first, p, q + 6, far) != null;
    }

    /** For the tests: which line lies here, and where in it. */
    static String where(final Civ.City c, final int x, final int z) {
        final int u = (int) Math.floor(c.u(x + 0.5, z + 0.5)), v = (int) Math.floor(c.v(x + 0.5, z + 0.5));
        final StringBuilder o = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            final Way w = way(c, i < 2, (i & 1) == 0, (i & 1) == 0 ? u : v, (i & 1) == 0 ? v : u, i < 2 ? 9 : 3);
            if (w != null)
                o.append(String.format("[%s %s b %d k %d t %d s %d d %d%s%s]", w.metro ? "metro" : "sewer", w.first ? "u" : "v", w.b, w.k, w.t, w.s, w.d, w.station ? " station" : "", w.end ? " end" : ""));
        }
        return o.toString();
    }

    private static int pick(final float r, final int... mats) {
        return mats[Math.min(mats.length - 1, (int) (r * mats.length))];
    }

    private CityTunnels() {}
}
