package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.ArrayList;
import java.util.List;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.planet.Climate;

/**
 * The public places of an abandoned city: shopping malls, shopping centres, parks, police stations, fire stations and
 * hospitals, each on one or more whole street blocks, and where the villages lie whose people moved into the ruins
 * ({@link VillagePlan}). Which blocks they take is worked out for {@link #CELL} by {@link #CELL} street blocks at a time;
 * like the rest of the city they are pure functions of the position.
 * <p>
 * A place is drawn in its own coordinates: {@code a} along its front, from left to right for who stands inside looking
 * out, {@code b} from the front ({@code b} = 0, at the street) to the back.
 */
final class PublicPlan {

    static final int MALL = 0, SHOPS = 1, PARK = 2, POLICE = 3, FIRE = 4, HOSPITAL = 5, VILLAGE = 6;

    /** Street blocks per side of the squares the places are handed out in. */
    static final int CELL = 16;

    /** One public place: the plot inside its pavement in city coordinates, and which side faces the front street. */
    static final class Place {
        final Civ.City c;
        final int kind, seed, bu, bv, wb, hb;
        /** The plot's corner in city coordinates, its width along the front and its depth. */
        final int u0, v0, w, d;
        /** The plot fronts the street on its -v side, or (true) on its +v side. */
        final boolean turned;

        Place(final Civ.City c, final int kind, final int seed, final int bu, final int bv, final int wb, final int hb) {
            this.c = c;
            this.kind = kind;
            this.seed = seed;
            this.bu = bu;
            this.bv = bv;
            this.wb = wb;
            this.hb = hb;
            u0 = bu * c.pu + CityPlan.width(c, bu, true) + 2;
            v0 = bv * c.pv + CityPlan.width(c, bv, false) + 2;
            w = (bu + wb - 1) * c.pu + CityPlan.end(c, bu + wb - 1, c.pu) - 2 - u0;
            d = (bv + hb - 1) * c.pv + CityPlan.end(c, bv + hb - 1, c.pv) - 2 - v0;
            turned = (seed & 1) != 0;
        }

        /** World position of a point of the plot. */
        double x(final double a, final double b) {
            final double u = turned ? u0 + w - a : u0 + a, v = turned ? v0 + d - b : v0 + b;
            return c.x + u * c.cos - v * c.sin;
        }

        double z(final double a, final double b) {
            final double u = turned ? u0 + w - a : u0 + a, v = turned ? v0 + d - b : v0 + b;
            return c.z + u * c.sin + v * c.cos;
        }
    }

    /** The places of one square of street blocks; {@code at} and {@code village}: 1 + index into {@code places} per block. */
    record Cell(Place[] places, byte[] at, byte[] village) {
        Place at(final int bu, final int bv) {
            final int i = at[Math.floorMod(bv, CELL) * CELL + Math.floorMod(bu, CELL)];
            return i == 0 ? null : places[i - 1];
        }

        /** The village whose people live in street block (bu, bv), or null. */
        Place village(final int bu, final int bv) {
            final int i = village[Math.floorMod(bv, CELL) * CELL + Math.floorMod(bu, CELL)];
            return i == 0 ? null : places[i - 1];
        }
    }

    static Cell cell(final Civ.City c, final int bu, final int bv) {
        final int ku = Math.floorDiv(bu, CELL), kv = Math.floorDiv(bv, CELL);
        final long k = Civ.key(ku, kv);
        Cell e = c.publics.get(k);
        if (e == null)
            c.publics.put(k, e = make(c, ku, kv));
        return e;
    }

    // kind, blocks wide, blocks deep, chance per square, nearest and farthest from the centre (the districts' measure)
    private static final float[][] WANTED = {
        {VILLAGE, 1, 1, 0.26f, 0.6f, 0.97f},
        {HOSPITAL, 2, 2, 0.35f, 0.16f, 0.9f},
        {MALL, 3, 3, 0.35f, 0.2f, 1f},
        {PARK, 3, 2, 0.5f, 0f, 1f},
        {POLICE, 1, 1, 0.6f, 0f, 1f},
        {FIRE, 1, 1, 0.6f, 0f, 1f},
        {SHOPS, 2, 1, 0.8f, 0.25f, 1f},
        {SHOPS, 1, 1, 0.8f, 0.25f, 1f},
        {PARK, 2, 1, 0.7f, 0f, 1f},
        {PARK, 1, 2, 0.6f, 0f, 1f},
    };

    private static Cell make(final Civ.City c, final int ku, final int kv) {
        final byte[] at = new byte[CELL * CELL], village = new byte[CELL * CELL];
        final List<Place> l = new ArrayList<>();
        final int s = Noise.hash3(c.seed, ku, 70, kv);
        for (int k = 0; k < WANTED.length; k++) {
            final float[] q = WANTED[k];
            if (CityPlan.h01(s, k, 0, 0) >= q[3])
                continue;
            final int kind = (int) q[0], wb = (int) q[1], hb = (int) q[2], edge = kind == VILLAGE ? 1 : 0;
            for (int tries = 1; tries <= 16; tries++) {
                final int i = edge + (int) (CityPlan.h01(s, k, tries, 1) * (CELL - wb + 1 - 2 * edge)), j = edge + (int) (CityPlan.h01(s, k, tries, 2) * (CELL - hb + 1 - 2 * edge));
                final int bu = ku * CELL + i, bv = kv * CELL + j;
                final float d = c.block(bu, bv);
                if (!(d >= q[4] && d <= q[5]) || !free(c, bu - edge, bv - edge, wb + 2 * edge, hb + 2 * edge, kind, at, village))
                    continue;
                final Place p = new Place(c, kind, Noise.hash3(s, k, tries, 3), bu, bv, wb, hb);
                l.add(p);
                for (int y = -edge; y < hb + edge; y++)
                    for (int x = -edge; x < wb + edge; x++) {
                        final int n = (j + y) * CELL + i + x;
                        if (edge == 0 || x == 0 && y == 0)
                            at[n] = (byte) l.size();
                        if (edge > 0)
                            village[n] = (byte) l.size();
                    }
                break;
            }
        }
        // the small parks: a single block here and there
        for (int j = 0; j < CELL; j++)
            for (int i = 0; i < CELL; i++) {
                final int bu = ku * CELL + i, bv = kv * CELL + j;
                if (at[j * CELL + i] == 0 && CityPlan.h01(c.seed, bu, 8, bv) < CityPlan.PARKS && l.size() < 120 && free(c, bu, bv, 1, 1, PARK, at, village)) {
                    l.add(new Place(c, PARK, Noise.hash3(s, i, 71, j), bu, bv, 1, 1));
                    at[j * CELL + i] = (byte) l.size();
                }
            }
        return new Cell(l.toArray(new Place[0]), at, village);
    }

    /**
     * True if all these street blocks are built up, none is taken, and nothing but plain streets runs between them: the
     * avenues, the boulevards and the highways go on through the city.
     */
    private static boolean free(final Civ.City c, final int bu, final int bv, final int wb, final int hb, final int kind, final byte[] at, final byte[] village) {
        for (int y = 0; y < hb; y++)
            for (int x = 0; x < wb; x++) {
                final int n = Math.floorMod(bv + y, CELL) * CELL + Math.floorMod(bu + x, CELL);
                final float d = c.block(bu + x, bv + y);
                if (d != d || at[n] != 0 || village[n] != 0)
                    return false;
            }
        for (int x = 1; x < wb; x++)
            if (bu + x == 0 || kind != VILLAGE && CityPlan.width(c, bu + x, true) != c.street)
                return false;
        for (int y = 1; y < hb; y++)
            if (bv + y == 0 || kind != VILLAGE && CityPlan.width(c, bv + y, false) != c.street)
                return false;
        return c.civ == null || !c.civ.roadOver(c, bu * c.pu, bv * c.pv, (bu + wb) * c.pu, (bv + hb) * c.pv);
    }

    // ------------------------------------------------------------------ one column

    /** The outline of one building in a place, its walls included: storeys of {@code fh} blocks and what it is made of. */
    record Shell(int a0, int b0, int a1, int b1, int floors, int fh, int wall, int band, int glass, int floor, int every) {
        int h() {
            return floors * fh;
        }

        boolean in(final int a, final int b) {
            return a > a0 && a < a1 && b > b0 && b < b1;
        }

        boolean covers(final int a, final int b) {
            return a >= a0 && a <= a1 && b >= b0 && b <= b1;
        }
    }

    /** One column of a place being built. */
    static final class P {
        final Civ.City c;
        final Place t;
        final int x, z, a, b, G, W, D, seed;
        final Mat.Sink sink;
        /** What still stands of the building drawn last, in blocks above the ground. */
        int top;
        private Shell s;

        P(final Place t, final int x, final int z, final int u, final int v, final Mat.Sink sink) {
            c = t.c;
            this.t = t;
            this.x = x;
            this.z = z;
            this.sink = sink;
            W = t.w;
            D = t.d;
            a = t.turned ? W - 1 - (u - t.u0) : u - t.u0;
            b = t.turned ? D - 1 - (v - t.v0) : v - t.v0;
            G = CityPlan.floorY(c);
            seed = t.seed;
        }

        void set(final int up, final int code) {
            sink.set(x, G + up, z, code);
        }

        /** World facing of a direction of the place: 0 to the front, 1 to the right (+a), 2 to the back (+b), 3 to the left. */
        int dir(final int local) {
            return CityPlan.worldDir(c, local + (t.turned ? 2 : 0) & 3);
        }

        /** A block that faces a direction of the place. */
        int face(final int mat, final int local) {
            return Mat.facing(mat, dir(local));
        }

        float r(final int k) {
            return CityPlan.h01(seed, x, k, z);
        }

        /** A number that belongs to something of the place, whatever the column. */
        float pick(final int k, final int i, final int j) {
            return CityPlan.h01(seed, k, i, j);
        }

        boolean rect(final int a0, final int b0, final int a1, final int b1) {
            return a >= a0 && a <= a1 && b >= b0 && b <= b1;
        }

        /** True for the one column that holds the middle of square (pa, pb), however the city's grid is turned. */
        boolean at(final int pa, final int pb) {
            return Math.abs(pa - a) <= 1 && Math.abs(pb - b) <= 1 && x == (int) Math.floor(t.x(pa + 0.5, pb + 0.5)) && z == (int) Math.floor(t.z(pa + 0.5, pb + 0.5));
        }

        /** True for the column next to {@link #at}(pa, pb) in a direction of the place. */
        boolean beside(final int pa, final int pb, final int local) {
            if (Math.abs(pa - a) > 2 || Math.abs(pb - b) > 2)
                return false;
            final int e = dir(local);
            return x - DX[e] == (int) Math.floor(t.x(pa + 0.5, pb + 0.5)) && z - DZ[e] == (int) Math.floor(t.z(pa + 0.5, pb + 0.5));
        }

        /** True where storey {@code k}'s floor (or, for the storey above the last, the roof) has fallen in. */
        boolean hole(final int k) {
            return hole(k, x, z);
        }

        private boolean hole(final int k, final int px, final int pz) {
            return k > 0 && fbm(sub(seed, 10), px, 0f, pz, k, 11, 2, 0.5f) < -0.42f;
        }

        /** How much of the building's height {@code h} has come down at a block. */
        private int lost(final int h, final int px, final int pz) {
            final float bite = fbm(sub(seed, 3), px, 0f, pz, 0f, 30, 3, 0.5f);
            return bite < 0.36f ? 0 : (int) ((bite - 0.36f) * 3.2f * h) + 1;
        }

        private boolean stands(final int storey, final int px, final int pz) {
            return !hole(storey, px, pz) && storey * s.fh + 1 <= Math.max(2, s.h() - lost(s.h(), px, pz));
        }

        /** A block of a storey's furniture, {@code up} above its floor, if that still stands here. */
        void on(final int storey, final int up, final int code) {
            final int y = storey * s.fh + up;
            if (y <= top && !hole(storey))
                set(y, code);
        }

        /** A bed whose foot stands at (pa, pb) and whose head points to {@code local}. */
        void bed(final int storey, final int pa, final int pb, final int local, final int mat) {
            final boolean foot = at(pa, pb);
            if (!foot && !beside(pa, pb, local))
                return;
            // only where the floor holds under both halves
            final int e = dir(local), way = foot ? 1 : -1;
            if (stands(storey, x, z) && stands(storey, x + way * DX[e], z + way * DZ[e]))
                set(storey * s.fh + 1, foot ? face(mat, local) : Mat.form(face(mat, local), 1));
        }

        /** A chest or barrel with loot. */
        void loot(final int storey, final int pa, final int pb, final int local, final int table) {
            if (at(pa, pb))
                on(storey, 1, Mat.loot(pick(21, pa, pb + 97 * storey) < 0.35f ? Mat.BARREL : Mat.CHEST, dir(local), table));
        }
    }

    static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0};

    /** What a column of the place is, for the far terrain: 1 paved, 3 open ground, 4 a building. */
    static int ground(final Place t, final int u, final int v) {
        final int a = t.turned ? t.w - 1 - (u - t.u0) : u - t.u0, b = t.turned ? t.d - 1 - (v - t.v0) : v - t.v0;
        for (final Shell s : shells(t))
            if (s.covers(a, b))
                return 4;
        return t.kind == PARK || t.kind == VILLAGE ? 3 : 1;
    }

    /** Builds column (x, z), which lies at (u, v) in the city, of a place. */
    static void build(final Place t, final int x, final int z, final int u, final int v, final Mat.Sink sink) {
        final P p = new P(t, x, z, u, v, sink);
        switch (t.kind) {
            case MALL -> mall(p);
            case SHOPS -> shops(p);
            case PARK -> park(p);
            case POLICE -> police(p);
            case FIRE -> fire(p);
            case HOSPITAL -> hospital(p);
            default -> VillagePlan.square(p);
        }
    }

    /** The buildings of a place, the ones the far terrain draws. */
    static List<Shell> shells(final Place t) {
        final int W = t.w, D = t.d;
        final List<Shell> l = new ArrayList<>(4);
        switch (t.kind) {
            case MALL -> {
                final int b0 = D - 60, b1 = D - 3;
                l.add(new Shell(38, b0, W - 39, b1, 2, 7, Mat.WHITE_TERRACOTTA, Mat.LIGHT_GRAY_CONCRETE, Mat.GLASS_CYAN, Mat.SMOOTH_STONE, 0));
                l.add(new Shell(5, b0 - 4, 38, b1, 2, 7, Mat.LIGHT_GRAY_TERRACOTTA, mallColour(t, 1), Mat.GLASS, Mat.SMOOTH_STONE, 0));
                l.add(new Shell(W - 39, b0 - 4, W - 6, b1, 2, 7, Mat.LIGHT_GRAY_TERRACOTTA, mallColour(t, 2), Mat.GLASS, Mat.SMOOTH_STONE, 0));
            }
            case SHOPS -> {
                final int b0 = D - 14, big = W >= 70 ? 28 : 0;
                l.add(new Shell(1 + big, b0, W - 2, D - 2, 1, 6, Mat.BRICKS, Mat.WHITE_CONCRETE, Mat.GLASS, Mat.SMOOTH_STONE, 0));
                if (big > 0)
                    l.add(new Shell(1, b0 - 2, 1 + big, D - 2, 1, 8, Mat.WHITE_CONCRETE, mallColour(t, 3), Mat.GLASS, Mat.SMOOTH_STONE, 0));
            }
            case POLICE -> l.add(new Shell(2, 4, Math.min(W - 13, 32), Math.min(D - 2, 22), 3, 5, Mat.LIGHT_GRAY_CONCRETE, Mat.BLUE_CONCRETE, Mat.GLASS_GRAY, Mat.POLISHED_ANDESITE, 3));
            case FIRE -> {
                final int b1 = Math.min(D - 2, 22);
                l.add(new Shell(1, 6, 22, b1, 1, 8, Mat.BRICKS, Mat.WHITE_CONCRETE, Mat.GLASS, Mat.SMOOTH_STONE, 0));
                l.add(new Shell(22, 6, 32 > W - 2 ? W - 2 : 32, b1, 2, 4, Mat.BRICKS, Mat.WHITE_CONCRETE, Mat.GLASS, Mat.SPRUCE, 3));
            }
            case HOSPITAL -> {
                final int m = W / 2;
                l.add(new Shell(8, D - 28, W - 9, D - 5, 7, 5, Mat.WHITE_CONCRETE, Mat.LIGHT_GRAY_CONCRETE, Mat.GLASS_CYAN, Mat.SMOOTH_STONE, 4));
                l.add(new Shell(m - 15, D - 44, m + 15, D - 28, 2, 5, Mat.WHITE_CONCRETE, Mat.LIGHT_GRAY_CONCRETE, Mat.GLASS_CYAN, Mat.SMOOTH_STONE, 4));
            }
            default -> {
            }
        }
        return l;
    }

    private static int mallColour(final Place t, final int k) {
        return pick(CityPlan.h01(t.seed, 40, k, 0), Mat.RED_CONCRETE, Mat.BLUE_CONCRETE, Mat.ORANGE_CONCRETE, Mat.GREEN_CONCRETE, Mat.YELLOW_CONCRETE, Mat.LIGHT_BLUE_CONCRETE);
    }

    static int pick(final float r, final int... mats) {
        return mats[Math.min(mats.length - 1, (int) (r * mats.length))];
    }

    // ------------------------------------------------------------------ parts

    /** The wall at height {@code y}, weathered. */
    private static int worn(final P p, final int mat, final int y) {
        final float r = CityPlan.h01(p.seed, p.x, y, p.z);
        if (mat == Mat.STONE_BRICKS)
            return r < 0.2f ? Mat.CRACKED : r < 0.35f ? Mat.MOSSY : mat;
        return r < 0.035f ? Mat.MOSSY_COBBLE : r < 0.055f ? Mat.MOSS : r < 0.08f && y > 2 ? Mat.AIR : mat;
    }

    /**
     * Walls, floors, windows and a flat roof with a parapet; parts of it have come down. Returns 0 outside, 1 in the walls
     * and 2 inside, and readies {@code p} for the furniture.
     */
    private static int shell(final P p, final Shell s) {
        if (!s.covers(p.a, p.b)) {
            ivy(p, s);
            return 0;
        }
        final int h = s.h();
        p.s = s;
        final int lost = p.lost(h, p.x, p.z);
        p.top = Math.max(2, h - lost);
        final boolean ea = p.a == s.a0 || p.a == s.a1, eb = p.b == s.b0 || p.b == s.b1, corner = ea && eb;
        final int along = eb ? p.a - s.a0 : p.b - s.b0;
        p.set(0, ea || eb ? Mat.POLISHED_ANDESITE : p.r(1) < 0.06f ? Mat.MOSS : p.r(1) < 0.14f ? Mat.CRACKED : s.floor);
        for (int y = 1; y <= p.top; y++) {
            final int fy = y % s.fh;
            if (ea || eb) {
                if (s.every > 0 && fy >= 2 && fy <= s.fh - 2 && !corner && along % s.every != 0)
                    p.set(y, CityPlan.h01(p.seed, p.x, y, p.z) < 0.4f ? Mat.AIR : s.glass);
                else
                    p.set(y, worn(p, fy == 0 && y < h ? s.band : s.wall, y));
            } else if (fy == 0) {
                if (!p.hole(y / s.fh))
                    p.set(y, s.floor);
            } else if (CityPlan.h01(p.seed, p.x, y, p.z) < 0.003f)
                p.set(y, Mat.COBWEB);
        }
        if (lost == 0 && (ea || eb))
            p.set(h + 1, p.r(2) < 0.12f ? Mat.AIR : s.band);
        else if (p.r(2) < 0.2f && !p.hole(s.floors))
            p.set(p.top + 1, Mat.MOSS_CARPET);
        // what came down lies on the ground floor
        if (lost > 2 && !ea && !eb)
            for (int y = 1; y <= Math.min(3, 1 + lost / 5) && p.r(3) < 0.75f; y++)
                p.set(y, rubble(p, y));
        return ea || eb ? 1 : 2;
    }

    private static int rubble(final P p, final int y) {
        return pick(CityPlan.h01(p.seed, p.x, 50 + y, p.z), Mat.COBBLE, Mat.GRAVEL, Mat.CRACKED, Mat.MOSSY_COBBLE, Mat.ANDESITE);
    }

    /** Vines on the outside of a building. */
    private static void ivy(final P p, final Shell s) {
        final int side = p.b == s.b0 - 1 ? 2 : p.b == s.b1 + 1 ? 0 : p.a == s.a0 - 1 ? 1 : p.a == s.a1 + 1 ? 3 : -1;
        if (side < 0 || !s.covers(clampInt(p.a, s.a0, s.a1), p.b) && !s.covers(p.a, clampInt(p.b, s.b0, s.b1))
            || fbm(sub(p.seed, 8), p.x, 0f, p.z, 0f, 7, 1, 0.5f) < 0.22f)
            return;
        // the wall must really be there, whichever way the grid is turned
        final int e = p.dir(side), x = p.x + DX[e], z = p.z + DZ[e];
        final int u = (int) Math.floor(p.c.u(x + 0.5, z + 0.5)), v = (int) Math.floor(p.c.v(x + 0.5, z + 0.5));
        final int a = p.t.turned ? p.W - 1 - (u - p.t.u0) : u - p.t.u0, b = p.t.turned ? p.D - 1 - (v - p.t.v0) : v - p.t.v0;
        if (!s.covers(a, b))
            return;
        final int h = Math.min(s.h() - 1, 3 + (int) (p.r(4) * s.h()));
        for (int y = 1; y <= h; y++)
            if (CityPlan.h01(p.seed, p.x, 90 + y, p.z) < 0.85f)
                p.set(y, Mat.facing(Mat.VINE, e));
    }

    private static int clampInt(final int v, final int lo, final int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** A way through a wall, three blocks high. */
    private static void opening(final P p, final int up, final int high) {
        for (int y = 1; y <= high; y++)
            if (up + y <= p.top)
                p.set(up + y, Mat.AIR);
    }

    /**
     * Stairs from every storey to the next, in two lanes side by side at b = {@code bs} and {@code bs} + 1: up to the right
     * in one, up to the left in the other, so they meet at each landing.
     */
    private static void stairs(final P p, final Shell s, final int as, final int bs, final int mat) {
        final int lane = p.b - bs;
        if (lane < 0 || lane > 1 || p.a < as - 1 || p.a > as + s.fh)
            return;
        for (int k = 0; k < s.floors - 1; k++) {
            final int base = k * s.fh;
            if (base + s.fh > p.top)
                return;
            final int i = (k & 1) == 0 ? p.a - as : as + s.fh - 1 - p.a;
            if (lane != (k & 1) || i < 0 || i >= s.fh) {
                // the landings, and the floor beside the stairs
                if (k == 0 || i < 0 || i >= s.fh)
                    p.set(base + s.fh, s.floor);
                continue;
            }
            for (int y = base + 1; y <= Math.min(p.top, base + s.fh + 3); y++)
                if (y != (k + 2) * s.fh)
                    p.set(y, Mat.AIR);
            p.set(base + i + 1, p.face(mat, (k & 1) == 0 ? 1 : 3));
            if (i > 0)
                p.set(base + i, Mat.form(p.face(mat, (k & 1) == 0 ? 3 : 1), 1));
        }
    }

    /** Broken asphalt. */
    private static void asphalt(final P p, final boolean line) {
        final float green = fbm(sub(p.c.seed, 6), p.x, 0f, p.z, 0f, 64, 3, 0.5f) + 0.35f * (p.r(5) - 0.5f);
        final int m = green > 0.36f ? p.r(6) < 0.6f ? Mat.GRASS : Mat.MOSS : green > 0.27f ? Mat.COARSE_DIRT : p.r(6) < 0.03f ? Mat.GRAVEL : line ? Mat.WHITE_CONCRETE : Mat.GRAY_CONCRETE;
        p.set(0, m);
        if (m == Mat.GRASS && p.r(7) < 0.5f)
            p.set(1, p.r(8) < 0.8f ? Mat.SHORT_GRASS : Mat.FERN);
    }

    /** A car park in (a0, b0)..(a1, b1): rows of bays with a lane between each two, and cars nobody came back for. */
    private static void parking(final P p, final int a0, final int b0, final int a1, final int b1, final float full) {
        if (!p.rect(a0, b0, a1, b1))
            return;
        final int la = p.a - a0, lb = p.b - b0, row = lb / 16, q = lb % 16;
        final boolean fits = row * 16 + 15 <= b1 - b0 || q < 6 && row * 16 + 5 <= b1 - b0;
        final boolean far = q >= 11, bay = fits && (q < 5 || far) && la / 4 < (a1 - a0) / 4;
        asphalt(p, bay && la % 4 == 0);
        if (!bay || la % 4 == 0)
            return;
        final int n = la / 4;
        if (n % 7 == 6) { // an island with a lamp, or what grew round it
            p.set(0, Mat.GRASS);
            if (p.at(a0 + n * 4 + 2, b0 + row * 16 + (far ? 13 : 2)))
                lamp(p, 6);
            else
                p.set(1, p.r(9) < 0.55f ? Mat.AZALEA_LEAVES : Mat.SHORT_GRASS);
            return;
        }
        final float r = p.pick(30, n, row * 2 + (far ? 1 : 0));
        if (r < full)
            car(p, la % 4 - 1, far ? q - 11 : 4 - q, pick(r / full, Mat.RED_CONCRETE, Mat.BLUE_CONCRETE, Mat.WHITE_CONCRETE, Mat.YELLOW_CONCRETE, Mat.CYAN_TERRACOTTA, Mat.LIGHT_GRAY_CONCRETE, Mat.GREEN_CONCRETE, Mat.RED_TERRACOTTA), 0);
    }

    /** A wreck three wide and five long: {@code i} across, {@code j} from the bonnet; {@code sign}: a stripe and lights, 0 none. */
    private static void car(final P p, final int i, final int j, final int paint, final int sign) {
        if (i < 0 || i > 2 || j < 0 || j > 4)
            return;
        p.set(1, i != 1 && (j == 1 || j == 4) ? Mat.BLACK_CONCRETE : p.r(10) < 0.08f ? Mat.AIR : j == 2 && i != 1 && sign != 0 ? sign : paint);
        if (j >= 1 && j <= 3)
            p.set(2, j == 2 && sign == 0 && i == 1 ? paint : p.r(11) < 0.3f ? Mat.AIR : j == 2 && i == 1 ? paint : Mat.GLASS_GRAY);
        if (sign != 0 && j == 2 && i == 1)
            p.set(3, Mat.REDSTONE_LAMP);
        else if (p.r(12) < 0.12f)
            p.set(j >= 1 && j <= 3 ? 3 : 2, Mat.MOSS_CARPET);
    }

    /** A dead street lamp. */
    private static void lamp(final P p, final int h) {
        for (int y = 1; y < h; y++)
            p.set(y, y == 1 ? Mat.POLISHED_ANDESITE : Mat.ANDESITE_WALL);
        p.set(h, Mat.REDSTONE_LAMP);
        p.set(h + 1, Mat.SMOOTH_SLAB);
    }

    /** What a shop of a kind has on its shelves. */
    private static int goods(final int kind, final float r) {
        return switch (kind) {
            case 0 -> Mat.BOOKSHELF;
            case 1 -> pick(r, Mat.WHITE_WOOL, Mat.RED_WOOL, Mat.BLUE_WOOL, Mat.BROWN_WOOL, Mat.GREEN_WOOL);
            case 2 -> pick(r, Mat.MELON, Mat.PUMPKIN, Mat.HAY, Mat.SPRUCE, Mat.OAK_LEAVES);
            case 3 -> pick(r, Mat.CRAFTING, Mat.OAK_STAIRS, Mat.LOOM, Mat.SPRUCE_STAIRS, Mat.BROWN_WOOL);
            case 4 -> pick(r, Mat.NOTE_BLOCK, Mat.REDSTONE_LAMP, Mat.POLISHED_DEEPSLATE, Mat.BLACK_CONCRETE);
            case 5 -> pick(r, Mat.AZALEA_LEAVES, Mat.OAK_LEAVES, Mat.MOSS, Mat.FLOWER_POT);
            case 6 -> pick(r, Mat.YELLOW_WOOL, Mat.RED_CONCRETE, Mat.LIGHT_BLUE_CONCRETE, Mat.ORANGE_CONCRETE, Mat.GREEN_WOOL);
            case 7 -> pick(r, Mat.QUARTZ, Mat.WHITE_CONCRETE, Mat.CAULDRON, Mat.LIGHT_BLUE_CONCRETE);
            default -> pick(r, Mat.SMITHING, Mat.OAK_LOG, Mat.STONECUTTER, Mat.BRICKS, Mat.CRAFTING);
        };
    }

    private static final int[] SIGNS = {Mat.BROWN_WOOL, Mat.RED_CONCRETE, Mat.GREEN_CONCRETE, Mat.ORANGE_CONCRETE, Mat.BLUE_CONCRETE, Mat.LIGHT_BLUE_CONCRETE,
        Mat.YELLOW_CONCRETE, Mat.WHITE_CONCRETE, Mat.BLACK_CONCRETE};

    /**
     * One shop: {@code i} from its left wall, {@code j} behind its glass front (0 is the front itself), {@code w} by
     * {@code deep} blocks, {@code n} what sets it apart from the others.
     */
    private static void shop(final P p, final int storey, final int i, final int j, final int w, final int deep, final int n, final int tall) {
        final int kind = (int) (p.pick(60, n, storey) * 9f), base = storey * p.s.fh;
        if (i == 0) {
            for (int y = 1; y < tall; y++)
                p.on(storey, y, worn(p, Mat.WHITE_TERRACOTTA, base + y));
            return;
        }
        if (j == 0) {
            final boolean door = Math.abs(i - w / 2) <= 1, boarded = p.pick(61, n, storey) < 0.25f;
            for (int y = 1; y < tall; y++) {
                final float r = CityPlan.h01(p.seed, p.x, 20 + base + y, p.z);
                p.on(storey, y, y >= tall - 2 ? y == tall - 2 && r > 0.08f ? SIGNS[kind] : Mat.WHITE_TERRACOTTA
                    : door && y <= 3 ? Mat.AIR : boarded ? r < 0.75f ? Mat.SPRUCE : Mat.AIR : r < 0.45f ? Mat.AIR : Mat.GLASS);
            }
            return;
        }
        final int store = deep - 5;
        if (deep > 12 && j == store) { // the storeroom's wall
            for (int y = 1; y < tall; y++)
                p.on(storey, y, i == w - 2 && y <= 2 ? Mat.AIR : worn(p, Mat.WHITE_TERRACOTTA, base + y));
            return;
        }
        if (deep > 12 && j > store) {
            if (p.r(40 + storey) < 0.12f)
                p.on(storey, 1, pick(p.r(41), Mat.BARREL, Mat.SPRUCE, Mat.HAY));
            return;
        }
        if (j == 2 && i >= w - 5 && i <= w - 3) // the till
            p.on(storey, 1, Mat.POLISHED_ANDESITE);
        else if (j >= 4 && j % 3 == 1 && i >= 2 && i <= w - 3 && j < Math.min(store, deep - 1))
            for (int y = 1; y <= 2; y++) {
                final float r = CityPlan.h01(p.seed, p.x, 24 + base + y, p.z);
                if (r < 0.5f)
                    p.on(storey, y, goods(kind, r * 2f));
                else if (y == 1)
                    p.on(storey, y, r < 0.7f ? Mat.SPRUCE_SLAB : Mat.SMOOTH_SLAB);
                else
                    break;
            }
    }

    // ------------------------------------------------------------------ the shopping mall

    /**
     * A giant shopping mall: nine street blocks with a car park in front and two storeys of shops along a glass-roofed
     * concourse, escalators, a fountain, a food court, and a department store at either end.
     */
    private static void mall(final P p) {
        final int W = p.W, D = p.D, b0 = D - 60, b1 = D - 3, bc = b0 + 29, am = (38 + W - 39) / 2;
        final List<Shell> l = shells(p.t);
        final Shell mid = l.get(0), left = l.get(1), right = l.get(2);
        if (p.b < b0 - 7) {
            final boolean way = Math.abs(p.a - am) <= 4;
            if (way) { // the walk up to the doors
                p.set(0, p.r(1) < 0.2f ? Mat.MOSS : Mat.LIGHT_GRAY_CONCRETE);
                if (Math.abs(p.a - am) == 4 && p.b % 9 == 4)
                    p.set(1, Mat.AZALEA_LEAVES);
            } else if (p.a < am)
                parking(p, 1, 1, am - 6, b0 - 8, 0.2f);
            else
                parking(p, am + 6, 1, W - 2, b0 - 8, 0.2f);
            return;
        }
        final boolean end = left.covers(p.a, p.b) || right.covers(p.a, p.b);
        if (!end && !mid.covers(p.a, p.b)) {
            p.set(0, p.r(1) < 0.15f ? Mat.MOSS : p.r(1) < 0.3f ? Mat.CRACKED : Mat.SMOOTH_STONE);
            for (final Shell s : l)
                ivy(p, s);
            if (p.b < b0 && Math.abs(p.a - am) <= 9 && p.b >= b0 - 4) { // the porch
                p.set(11, Mat.LIGHT_GRAY_CONCRETE);
                if (p.b == b0 - 4) {
                    p.set(12, mallColour(p.t, 4));
                    if (Math.abs(p.a - am) == 9 || Math.abs(p.a - am) == 5)
                        for (int y = 1; y <= 10; y++)
                            p.set(y, Mat.QUARTZ);
                }
            }
            return;
        }
        final int off = p.b - bc, ao = Math.abs(off);
        if (end) {
            final Shell s = left.covers(p.a, p.b) ? left : right;
            final boolean mine = s == left;
            final int in = shell(p, s), col = mallColour(p.t, mine ? 1 : 2);
            if (in == 1) {
                if (p.b == s.b0) { // the store's name, and its own doors
                    final int c = Math.abs(p.a - (s.a0 + s.a1) / 2);
                    for (int y = 9; y <= 12 && c <= 11; y++)
                        if (y <= p.top)
                            p.set(y, y > 9 && y < 12 && c < 10 && (p.a * 7 + y * 3) % 5 < 3 ? Mat.WHITE_CONCRETE : col);
                    if (c <= 3)
                        for (int y = 1; y <= 4; y++)
                            p.set(y, c <= 1 && y <= 3 ? Mat.AIR : p.r(20 + y) < 0.5f ? Mat.AIR : Mat.GLASS);
                } else if (p.a == (mine ? s.a1 : s.a0) && ao <= 4)
                    for (int k = 0; k < 2; k++)
                        opening(p, 7 * k, 4);
                return;
            }
            // a department store: pillars, racks, and its own stairs
            final int la = p.a - s.a0, lb = p.b - s.b0;
            for (int k = 0; k < 2; k++) {
                if (la % 9 == 4 && lb % 9 == 4) {
                    for (int y = 1; y < 7; y++)
                        p.on(k, y, Mat.QUARTZ);
                } else if (la % 9 >= 5 && la % 9 <= 7 && lb % 4 == 1 && lb > 6 && lb < 56 && (lb < 24 || lb > 33)) {
                    final int kind = (int) (p.pick(62, la / 9 + (mine ? 0 : 9), lb / 9 + 20 * k) * 9f);
                    for (int y = 1; y <= 2; y++)
                        if (CityPlan.h01(p.seed, p.x, 30 + 7 * k + y, p.z) < 0.55f)
                            p.on(k, y, goods(kind, p.r(26 + y)));
                        else
                            break;
                }
                for (int j = 0; j < 3; j++)
                    p.loot(k, s.a0 + 3 + (int) (28f * p.pick(63, j, k + (mine ? 0 : 5))), s.b1 - 2 - 13 * j, 0, Mat.LOOT_MALL);
            }
            stairs(p, s, s.a0 + 12, s.b0 + 28, Mat.STONE_BRICK_STAIRS);
            return;
        }
        final int in = shell(p, mid), side = Math.abs(p.a - am);
        if (in == 1) {
            if (p.b == b0 && side <= 7)
                for (int y = 1; y <= 13 && y <= p.top; y++)
                    p.set(y, side == 7 ? Mat.QUARTZ : y <= 3 && side % 3 != 0 ? Mat.AIR : side % 3 == 0 || y == 4 || y == 9 ? Mat.LIGHT_GRAY_CONCRETE : p.r(20 + y) < 0.45f ? Mat.AIR : Mat.GLASS_CYAN);
            return;
        }
        if (in == 0)
            return;
        final boolean hall = p.b < bc && side <= 6;
        if (ao <= 7 || hall) {
            // the concourse: the upper storey is a gallery round an opening, under a roof of glass
            final boolean over = hall && ao > 5 || ao <= 4;
            final int step = side - 14, landing = 22;
            final boolean bridge = ao <= 4 && (side >= landing && side <= landing + 2 || side >= 46 && (side - 46) % 24 <= 2);
            if (7 <= p.top) {
                if (over && !bridge)
                    p.set(7, Mat.AIR);
                else if ((ao == 5 && !(side >= landing && side <= landing + 2) && !(side >= 46 && (side - 46) % 24 <= 2) || hall && ao == 6) && p.r(21) > 0.15f)
                    p.on(1, 1, Mat.join(Mat.PANE));
            }
            if (p.top >= 14)
                p.set(14, p.a % 8 == 0 || ao == 7 ? Mat.LIGHT_GRAY_CONCRETE : p.r(22) < 0.4f ? Mat.AIR : Mat.GLASS);
            // two flights of dead escalators up to the first bridge on either side
            if (ao <= 1 && step >= 0 && step <= 7) {
                for (int y = 1; y <= step; y++)
                    p.set(y, Mat.POLISHED_DEEPSLATE);
                p.set(step == 7 ? 7 : step + 1, step == 7 ? Mat.SMOOTH_STONE : p.face(Mat.STONE_BRICK_STAIRS, p.a > am ? 1 : 3));
            } else if (ao == 2 && step >= 0 && step <= 7)
                for (int y = 1; y <= step + 2; y++)
                    p.set(y, y > step + 1 ? Mat.join(Mat.PANE) : Mat.LIGHT_GRAY_CONCRETE);
            // the fountain under the skylight
            final int f = Math.max(ao, side);
            if (f <= 4) {
                if (f == 4)
                    p.set(1, p.r(23) < 0.2f ? Mat.MOSSY : Mat.STONE_BRICKS);
                else if (f == 0) {
                    p.set(1, Mat.QUARTZ);
                    p.set(2, Mat.QUARTZ);
                    p.set(3, Mat.STONE_BRICK_WALL);
                    p.set(4, Mat.SMOOTH_SLAB);
                } else {
                    p.set(0, Mat.STONE_BRICKS);
                    p.set(1, Mat.WATER);
                }
            } else if (ao <= 1 && side > 28 && side % 12 < 3) { // planters that did not need anyone
                p.set(0, Mat.MOSS);
                p.set(1, p.r(24) < 0.7f ? Mat.AZALEA_LEAVES : Mat.FERN);
                if (ao == 0 && side % 12 == 1)
                    for (int y = 1; y <= 5; y++)
                        p.set(y, y < 4 ? Mat.OAK_LOG : Mat.OAK_LEAVES);
            } else if (ao == 3 && side > 28 && side % 12 == 6)
                p.set(1, p.face(Mat.OAK_STAIRS, off < 0 ? 0 : 2));
            return;
        }
        final int deep = off < 0 ? 22 : b1 - bc - 7, j = ao - 7;
        if (off > 0 && side <= 19) { // the food court
            for (int k = 0; k < 2; k++) {
                if (side == 19) {
                    for (int y = 1; y < 7; y++)
                        p.on(k, y, worn(p, Mat.WHITE_TERRACOTTA, 7 * k + y));
                } else if (j == deep - 5) {
                    p.on(k, 1, side % 6 == 3 ? Mat.AIR : Mat.POLISHED_ANDESITE);
                    p.on(k, 5, SIGNS[(int) (p.pick(64, Math.floorDiv(p.a - am + 3, 6), k) * 9f)]);
                    p.on(k, 4, side % 6 == 3 ? Mat.WHITE_TERRACOTTA : Mat.AIR);
                } else if (j == deep - 1) {
                    if (side % 3 != 0)
                        p.on(k, 1, p.face(pick(p.r(25), Mat.SMOKER, Mat.FURNACE, Mat.CAULDRON), 0));
                } else if (j < deep - 7 && j > 1) {
                    final int ta = side % 5, tb = j % 5;
                    if (ta == 2 && tb == 2 && p.r(26) > 0.2f) {
                        p.on(k, 1, Mat.OAK_FENCE);
                        p.on(k, 2, Mat.PLATE);
                    } else if (tb == 2 && (ta == 1 || ta == 3) && p.r(26) > 0.35f)
                        p.on(k, 1, p.face(Mat.SPRUCE_STAIRS, (ta == 1) == (p.a > am) ? 3 : 1));
                }
            }
            p.loot(0, am + 5, b1 - 3, 0, Mat.LOOT_SHOP);
            p.loot(1, am - 8, b1 - 3, 0, Mat.LOOT_MALL);
            return;
        }
        if (off < 0 && side == 7) { // the walls of the entrance hall
            for (int k = 0; k < 2; k++)
                for (int y = 1; y < 7; y++)
                    p.on(k, y, worn(p, Mat.WHITE_TERRACOTTA, 7 * k + y));
            return;
        }
        // the shops, about twelve wide, counted outwards from the hall or the food court on either side
        final int first = off < 0 ? 7 : 19, room = (p.a > am ? mid.a1 - am : am - mid.a0) - first, n = Math.max(1, room / 12), w = room / n;
        final int i = side - first, shop = Math.min(n - 1, i / w), id = shop + (p.a > am ? 20 : 0) + (off > 0 ? 40 : 0);
        for (int k = 0; k < 2; k++) {
            final int wide = shop == n - 1 ? room - w * (n - 1) : w;
            shop(p, k, i - shop * w, j, wide, deep, id, 7);
            final int ca = am + (p.a > am ? 1 : -1) * (first + shop * w + 2 + (int) (p.pick(65, id, k) * (wide - 4)));
            if (p.pick(66, id, k) < 0.55f)
                p.loot(k, ca, off < 0 ? b0 + 2 : b1 - 2, off < 0 ? 2 : 0, Mat.LOOT_MALL);
        }
    }

    // ------------------------------------------------------------------ the shopping centre

    /** A row of shops under a canopy behind a car park, in the bigger ones with a supermarket at one end. */
    private static void shops(final P p) {
        final int W = p.W, D = p.D, b0 = D - 14;
        final List<Shell> l = shells(p.t);
        final Shell row = l.get(0), big = l.size() > 1 ? l.get(1) : null;
        if (big != null && big.covers(p.a, p.b)) {
            final int in = shell(p, big), la = p.a - big.a0;
            if (in == 1) {
                if (p.b == big.b0)
                    for (int y = 1; y <= 7 && y <= p.top; y++)
                        if (y >= 6 && la > 3 && la < 25)
                            p.set(y, (la * 5 + y) % 4 == 0 ? Mat.WHITE_CONCRETE : big.band());
                        else if (y <= 4 && la % 7 != 0)
                            p.set(y, y <= 3 && la > 11 && la < 17 || p.r(20 + y) < 0.45f ? Mat.AIR : Mat.GLASS);
                return;
            }
            final int lb = p.b - big.b0;
            if (lb == 3 && la % 5 == 2 && la < 25)
                p.on(0, 1, Mat.POLISHED_ANDESITE);
            else if (lb >= 5 && lb <= 12 && la % 4 == 2 && la > 2 && la < 27) {
                for (int y = 1; y <= 3; y++)
                    if (CityPlan.h01(p.seed, p.x, 30 + y, p.z) < 0.6f)
                        p.on(0, y, goods(la % 8 == 2 ? 2 : (int) (p.pick(67, la, 0) * 9f), p.r(26 + y)));
                    else {
                        p.on(0, y, Mat.SPRUCE_SLAB);
                        break;
                    }
            }
            p.loot(0, big.a0 + 4, big.b1 - 1, 0, Mat.LOOT_SHOP);
            p.loot(0, big.a0 + 20, big.b1 - 1, 0, Mat.LOOT_SHOP);
            return;
        }
        if (row.covers(p.a, p.b)) {
            final int in = shell(p, row), room = row.a1() - row.a0(), n = Math.max(1, room / 10), w = room / n, i = p.a - row.a0(), k = Math.min(n - 1, i / w);
            final int wide = k == n - 1 ? room - w * (n - 1) : w;
            if (p.b == b0 && i > 0 && i < room && p.top >= 5)
                shop(p, 0, Math.max(1, i - k * w), 0, wide, 12, k, 7);
            else if (in == 2)
                shop(p, 0, i - k * w, p.b - b0, wide, 12, k, 6);
            if (p.pick(66, k, 0) < 0.6f && in == 2)
                p.loot(0, row.a0() + k * w + 3 + (int) (p.pick(65, k, 0) * (wide - 5)), row.b1() - 1, 0, Mat.LOOT_SHOP);
            return;
        }
        for (final Shell s : l)
            ivy(p, s);
        if (p.b >= b0 - 3) { // the canopy
            p.set(0, p.r(1) < 0.2f ? Mat.CRACKED : p.r(1) < 0.3f ? Mat.MOSS : Mat.SMOOTH_STONE);
            if (p.a > row.a0() && p.a < row.a1() && p.b < b0) {
                if (p.r(27) > 0.1f && fbm(sub(p.seed, 14), p.x, 0f, p.z, 0f, 9, 2, 0.5f) < 0.3f)
                    p.set(5, Mat.SMOOTH_SLAB);
                if (p.b == b0 - 3 && (p.a - row.a0()) % 5 == 0)
                    for (int y = 1; y <= 4; y++)
                        p.set(y, Mat.STRIPPED_SPRUCE_LOG);
            }
            return;
        }
        parking(p, 1, 0, W - 2, b0 - 4 - (big != null ? 2 : 0), 0.22f);
        if (p.rect(W - 4, 1, W - 3, 1)) // the sign by the road
            for (int y = 1; y <= 9; y++)
                p.set(y, y < 5 ? Mat.LIGHT_GRAY_CONCRETE : SIGNS[(int) (p.pick(68, y / 2, 0) * 9f)]);
    }

    // ------------------------------------------------------------------ the police station

    /** Three storeys with a blue band, a front desk, cells, offices, an armoury, and patrol cars in the yard. */
    private static void police(final P p) {
        final Shell s = shells(p.t).get(0);
        final int w = s.a1 - s.a0, m = s.a0 + w / 2, in = shell(p, s);
        if (in == 0) {
            if (p.a > s.a1 + 1 || p.b < 3) {
                if (p.a > s.a1 + 1 && p.b < p.D - 1) {
                    asphalt(p, (p.b - 1) % 5 == 0 && p.a > s.a1 + 3);
                    final int k = (p.b - 2) / 5, j = p.a - (s.a1 + 5);
                    if (p.b >= 2 && p.pick(31, k, 0) < 0.6f && k * 5 + 5 < p.D) // side on: along a, not b
                        car(p, (p.b - 2) % 5 - 1, j, Mat.WHITE_CONCRETE, Mat.BLUE_CONCRETE);
                } else
                    p.set(0, p.r(1) < 0.25f ? Mat.MOSS : Mat.SMOOTH_STONE);
            } else
                p.set(0, p.r(1) < 0.5f ? Mat.GRASS : Mat.COARSE_DIRT);
            if (p.at(s.a0 + 2, 1)) // the flag
                for (int y = 1; y <= 11; y++)
                    p.set(y, y == 1 ? Mat.POLISHED_ANDESITE : Mat.IRON_BARS);
            if (p.rect(s.a0 + 3, 1, s.a0 + 6, 1))
                for (int y = 9; y <= 11; y++)
                    if (p.r(30 + y) > 0.25f)
                        p.set(y, y == 10 ? Mat.WHITE_WOOL : Mat.BLUE_WOOL);
            return;
        }
        final int side = Math.abs(p.a - m);
        if (in == 1) {
            if (p.b == s.b0 && side <= 4)
                for (int y = 1; y <= 5; y++)
                    p.set(y, side == 4 || y == 5 ? Mat.BLUE_CONCRETE : y == 4 ? Mat.WHITE_CONCRETE : side <= 1 ? Mat.AIR : p.r(20 + y) < 0.4f ? Mat.AIR : Mat.GLASS);
            return;
        }
        final int la = p.a - s.a0, back = s.b1 - 5;
        // the ground floor: the desk, and the cells along the back
        if (p.b == s.b0 + 5 && side <= 5 && side > 0)
            p.on(0, 1, Mat.POLISHED_DEEPSLATE);
        if (p.b == s.b0 + 5 && side == 6)
            p.on(0, 1, p.face(Mat.LECTERN, 0));
        if (p.b == back && la < w - 9)
            for (int y = 1; y <= 4; y++)
                p.on(0, y, la % 4 == 2 && y <= 2 && p.pick(32, la / 4, 0) < 0.6f ? Mat.AIR : y == 4 ? Mat.STONE_BRICKS : Mat.join(Mat.IRON_BARS));
        else if (p.b > back && la <= w - 9 && la % 4 == 0)
            for (int y = 1; y <= 4; y++)
                p.on(0, y, worn(p, Mat.STONE_BRICKS, y));
        else if (p.b == s.b1 - 1 && la < w - 9 && la % 4 == 3)
            p.on(0, 1, Mat.CAULDRON);
        for (int k = 0; k * 4 + 4 < w - 9; k++)
            p.bed(0, s.a0 + k * 4 + 1, s.b1 - 2, 2, Mat.BROWN_BED);
        // offices above
        for (int k = 1; k < 3; k++) {
            if (la % 6 == 3 && p.b > s.b0 + 1 && p.b < s.b1 - 6 && (p.b - s.b0) % 4 == 2) {
                p.on(k, 1, Mat.form(Mat.OAK_SLAB, 1));
                if (p.r(33 + k) < 0.3f)
                    p.on(k, 2, Mat.FLOWER_POT);
            } else if (la % 6 == 3 && p.b > s.b0 + 1 && p.b < s.b1 - 6 && (p.b - s.b0) % 4 == 3 && p.r(34) < 0.8f)
                p.on(k, 1, p.face(Mat.DARK_OAK_STAIRS, 2));
            else if (p.a == s.a0 + 1 && p.r(35 + k) < 0.5f)
                for (int y = 1; y <= 2; y++)
                    p.on(k, y, Mat.BOOKSHELF);
        }
        // the armoury, behind bars at the back of the top floor
        if (p.b == back && la > 1 && la < 11)
            for (int y = 1; y <= 4; y++)
                p.on(2, y, la == 6 && y <= 2 ? Mat.AIR : Mat.join(Mat.IRON_BARS));
        p.loot(2, s.a0 + 3, s.b1 - 1, 0, Mat.LOOT_POLICE);
        p.loot(2, s.a0 + 5, s.b1 - 1, 0, Mat.LOOT_POLICE);
        p.loot(2, s.a0 + 9, s.b1 - 1, 0, Mat.LOOT_POLICE);
        p.loot(0, m + 7, s.b0 + 2, 2, Mat.LOOT_POLICE);
        p.loot(1, s.a0 + 6, s.b1 - 1, 0, Mat.LOOT_POLICE);
        stairs(p, s, s.a1 - 7, s.b1 - 2, Mat.STONE_BRICK_STAIRS);
        if (p.at(m, s.b0 + 8) && p.top >= s.h()) // the radio mast
            for (int y = 1; y <= 12; y++)
                p.set(s.h() + y, y == 12 ? Mat.REDSTONE_LAMP : Mat.IRON_BARS);
    }

    // ------------------------------------------------------------------ the fire station

    /** Three bays with engines behind roller doors, the crew's rooms beside them, and the tower the hoses dried in. */
    private static void fire(final P p) {
        final List<Shell> l = shells(p.t);
        final Shell hall = l.get(0), rooms = l.get(1);
        final int b1 = hall.b1, W = p.W;
        // the hose tower stands on the corner of the hall
        if (p.rect(1, b1 - 5, 6, b1)) {
            final boolean wa = p.a == 1 || p.a == 6, wb = p.b == b1 - 5 || p.b == b1;
            p.set(0, Mat.POLISHED_ANDESITE);
            final int h = 24 - (int) (4f * Math.max(0f, fbm(sub(p.seed, 9), p.x, 0f, p.z, 0f, 5, 1, 0.5f)) * 2f);
            if (wa || wb) {
                for (int y = 1; y <= h; y++)
                    p.set(y, p.b == b1 - 5 && p.a == 3 && y <= 2 ? Mat.AIR : !(wa && wb) && y > 18 && y < 22 ? Mat.AIR : y % 8 == 0 ? Mat.WHITE_CONCRETE : worn(p, Mat.BRICKS, y));
                if (h > 23)
                    p.set(h + 1, Mat.STONE_BRICK_SLAB);
            } else if (p.at(3, b1 - 1)) {
                for (int y = 1; y <= 18; y++)
                    p.set(y, p.face(Mat.LADDER, 0));
            } else if (p.b > b1 - 5) {
                p.set(18, p.b == b1 - 1 && Math.abs(p.a - 3) < 2 ? Mat.AIR : Mat.SPRUCE);
                p.set(24, Mat.BRICKS);
            }
            return;
        }
        if (rooms.covers(p.a, p.b) && p.a > rooms.a0) {
            final int in = shell(p, rooms), la = p.a - rooms.a0, m = (rooms.a0 + rooms.a1) / 2;
            if (in == 1) {
                if (p.b == rooms.b0 && p.a == m)
                    opening(p, 0, 2);
                return;
            }
            if (p.b == rooms.b0 + 3 && la < 7 && la > 1)
                p.on(0, 1, Mat.SPRUCE_SLAB);
            if (p.b == rooms.b1 - 1 && la > 1)
                p.on(0, 1, p.face(pick(p.r(36), Mat.FURNACE, Mat.SMOKER, Mat.CRAFTING, Mat.CAULDRON), 0));
            for (int k = 0; k < 4; k++)
                if (rooms.b0 + 2 + 3 * k < rooms.b1 - 6)
                    p.bed(1, rooms.a1 - 2, rooms.b0 + 2 + 3 * k, 1, Mat.RED_BED);
            p.loot(0, rooms.a1 - 1, rooms.b0 + 1, 3, Mat.LOOT_FIRE);
            p.loot(1, rooms.a0 + 1, rooms.b0 + 1, 2, Mat.LOOT_FIRE);
            stairs(p, rooms, rooms.a0 + 2, rooms.b1 - 4, Mat.SPRUCE_STAIRS);
            return;
        }
        if (hall.covers(p.a, p.b)) {
            final int in = shell(p, hall), i = p.a - hall.a0, bay = Math.min(2, (i - 1) / 7), q = i - 1 - 7 * bay;
            if (in == 1) {
                if (p.b == hall.b0 && i > 0 && i < 21 && q >= 1) {
                    // the roller doors: open, jammed half way, or shut
                    final float d = p.pick(33, bay, 0);
                    final int shut = d < 0.4f ? 6 : d < 0.7f ? 3 : 1;
                    for (int y = 1; y <= 5; y++)
                        p.set(y, y > shut || p.r(20 + y) < 0.08f ? Mat.LIGHT_GRAY_CONCRETE : shut == 1 && y > 1 ? Mat.LIGHT_GRAY_CONCRETE : Mat.AIR);
                    p.set(6, Mat.WHITE_CONCRETE);
                    if (q >= 2 && q <= 5)
                        p.set(7, Mat.RED_CONCRETE);
                }
                return;
            }
            if (i % 7 == 0 && p.b < hall.b0 + 3)
                for (int y = 1; y <= 7; y++)
                    p.on(0, y, Mat.BRICKS);
            // the engines: four wide, ten long
            final int j = p.b - (hall.b0 + 2), e = q - 2;
            if (e >= 0 && e <= 3 && j >= 0 && j <= 9 && p.pick(34, bay, 0) < 0.75f && p.b < b1 - 5) {
                final boolean edge = e == 0 || e == 3;
                p.set(1, edge && (j == 1 || j == 6 || j == 8) ? Mat.BLACK_CONCRETE : Mat.RED_CONCRETE);
                p.set(2, j == 0 || edge && j == 2 ? Mat.GLASS_GRAY : edge ? Mat.WHITE_CONCRETE : Mat.RED_CONCRETE);
                p.set(3, j == 0 ? Mat.GLASS_GRAY : p.r(37) < 0.06f ? Mat.AIR : Mat.RED_CONCRETE);
                if (j == 1)
                    p.set(4, e == 1 || e == 2 ? Mat.REDSTONE_LAMP : Mat.AIR);
                else if (j > 2 && (e == 1 || e == 2))
                    p.set(4, Mat.join(Mat.IRON_BARS)); // the ladder
            } else if (p.a == hall.a1 - 1 && p.r(38) < 0.35f)
                p.set(1, pick(p.r(39), Mat.BARREL, Mat.CAULDRON, Mat.RED_CONCRETE));
            p.loot(0, 9, b1 - 1, 0, Mat.LOOT_FIRE);
            p.loot(0, 15, b1 - 1, 0, Mat.LOOT_FIRE);
            return;
        }
        for (final Shell s : l)
            ivy(p, s);
        if (p.b < 6 && p.a < 23) // the apron
            asphalt(p, p.a % 7 == 1);
        else if (p.a > rooms.a1 + 1 && p.b > 2)
            parking(p, rooms.a1 + 2, 3, W - 2, Math.min(p.D - 2, 9), 0.4f);
        if (p.a > rooms.a1 + 1 && p.b > 11 && p.b < p.D - 1 && p.b < 19 && p.a < W - 1) { // the drill yard
            p.set(0, p.r(1) < 0.3f ? Mat.COARSE_DIRT : Mat.GRAVEL);
            if (p.r(2) < 0.02f)
                p.set(1, Mat.HAY);
        }
    }

    // ------------------------------------------------------------------ the hospital

    /** Seven storeys of wards on four street blocks, an emergency wing in front, ambulances, and a landing pad on the roof. */
    private static void hospital(final P p) {
        final int W = p.W, D = p.D, m = W / 2;
        final List<Shell> l = shells(p.t);
        final Shell main = l.get(0), wing = l.get(1);
        final int side = Math.abs(p.a - m);
        if (wing.covers(p.a, p.b) && p.b < wing.b1) {
            final int in = shell(p, wing);
            if (in == 1) {
                if (p.b == wing.b0 && side <= 5)
                    for (int y = 1; y <= 4; y++)
                        p.set(y, side <= 2 && y <= 3 ? Mat.AIR : side == 5 || y == 4 ? Mat.RED_CONCRETE : p.r(20 + y) < 0.4f ? Mat.AIR : Mat.GLASS);
                return;
            }
            final int lb = p.b - wing.b0;
            if (lb == 6 && side <= 5) // reception
                p.on(0, 1, Mat.QUARTZ);
            else if (lb == 6 && side == 6)
                p.on(0, 1, Mat.FLOWER_POT);
            else if ((lb == 2 || lb == 4) && side >= 6 && side <= 12 && p.r(40) < 0.75f) // rows of chairs
                p.on(0, 1, p.face(Mat.OAK_STAIRS, 0));
            if (lb > 7 && side >= 7 && side % 4 == 3)
                for (int y = 1; y <= 3; y++)
                    p.on(1, y, Mat.WHITE_WOOL); // curtains
            for (int k = 0; k < 2; k++)
                for (final int w : new int[] {-13, -9, 9, 13})
                    p.bed(0, m + w, wing.b0 + 10 + 4 * k - 1, 2, Mat.WHITE_BED);
            p.loot(0, m - 4, wing.b0 + 7, 2, Mat.LOOT_HOSPITAL);
            p.loot(1, m + 12, wing.b0 + 2, 2, Mat.LOOT_HOSPITAL);
            return;
        }
        if (main.covers(p.a, p.b)) {
            hospitalWards(p, main, m);
            return;
        }
        for (final Shell s : l)
            ivy(p, s);
        final int front = wing.b0;
        if (p.b >= front - 7 && p.b < front && side <= 9) { // the roof over the ambulance bay
            asphalt(p, false);
            p.set(5, p.r(28) < 0.06f ? Mat.AIR : Mat.LIGHT_GRAY_CONCRETE);
            if (p.b == front - 7) {
                p.set(6, Mat.RED_CONCRETE);
                if (side == 9 || side == 3)
                    for (int y = 1; y <= 4; y++)
                        p.set(y, Mat.QUARTZ);
            }
        } else if (side <= 9 && p.b < front || p.b >= front - 13 && p.b < front - 7) {
            asphalt(p, false);
        } else if (p.b < front - 14 && p.b > 0) {
            if (p.a < m)
                parking(p, 1, 1, m - 11, front - 15, 0.2f);
            else
                parking(p, m + 11, 1, W - 2, front - 15, 0.2f);
        } else if (p.r(2) < 0.35f) // lawns gone wild
            p.set(1, p.r(3) < 0.8f ? Mat.SHORT_GRASS : Mat.FERN);
        // ambulances
        for (int k = 0; k < 3; k++) {
            final int e = p.a - (m - 8 + 6 * k), j = p.b - (front - 6 - (k == 1 ? 7 : 0));
            if (e >= 0 && e < 3 && j >= 0 && j < 6 && p.pick(35, k, 0) < 0.8f) {
                p.set(1, e != 1 && (j == 1 || j == 4) ? Mat.BLACK_CONCRETE : Mat.WHITE_CONCRETE);
                p.set(2, j == 0 ? Mat.GLASS_GRAY : e != 1 && j > 1 ? Mat.RED_CONCRETE : Mat.WHITE_CONCRETE);
                if (j > 0)
                    p.set(3, j == 1 && e == 1 ? Mat.REDSTONE_LAMP : Mat.WHITE_CONCRETE);
            }
        }
    }

    private static void hospitalWards(final P p, final Shell s, final int m) {
        final int in = shell(p, s), side = Math.abs(p.a - m), h = s.h(), bm = s.b0 + 11;
        if (in == 1) {
            if (p.b == s.b0 && side <= 6) // the cross over the entrance
                for (int y = h - 14; y <= h - 2 && y <= p.top; y++) {
                    final int e = Math.abs(y - (h - 8));
                    p.set(y, side <= 1 && e <= 4 || e <= 1 && side <= 4 ? Mat.RED_CONCRETE : Mat.WHITE_CONCRETE);
                }
            if (p.b == s.b0 && side <= 2)
                for (int k = 0; k < 2; k++)
                    opening(p, 5 * k, 3);
            return;
        }
        final int la = p.a - s.a0, off = p.b - bm, ao = Math.abs(off);
        final boolean core = side <= 7; // the lobby, the lifts and the stairs
        for (int k = 0; k < s.floors(); k++) {
            if (ao == 2 && (!core || off > 0)) { // the corridor's walls, a door to each room
                for (int y = 1; y < 5; y++)
                    p.on(k, y, la % 8 == 4 && y <= 2 && !core || core && side > 5 && y <= 3 ? Mat.AIR : worn(p, Mat.WHITE_CONCRETE, 5 * k + y));
            } else if (ao > 2 && (!core && la % 8 == 0 || side == 7)) {
                for (int y = 1; y < 5; y++)
                    p.on(k, y, worn(p, Mat.WHITE_CONCRETE, 5 * k + y));
            } else if (ao <= 1 && p.r(41 + k) < 0.012f)
                p.on(k, 1, Mat.SMOOTH_SLAB); // a trolley left in the corridor
        }
        if (core) {
            stairs(p, s, m - 3, s.b1 - 3, Mat.STONE_BRICK_STAIRS);
            return;
        }
        final int room = la / 8, a0 = s.a0 + room * 8;
        if (ao <= 2 || a0 + 8 > s.a1 || a0 + 8 > m - 7 && a0 < m + 7)
            return;
        final int bb = off < 0 ? s.b0 + 2 : s.b1 - 2, head = off < 0 ? 0 : 2;
        for (int k = 0; k < s.floors(); k++) {
            final float use = p.pick(36, room + (off < 0 ? 0 : 40), k);
            if (use < 0.34f) {
                p.bed(k, a0 + 2, bb, head, Mat.WHITE_BED);
                p.bed(k, a0 + 6, bb, head, Mat.WHITE_BED);
                if (p.at(a0 + 4, bb + (off < 0 ? -1 : 1)))
                    p.on(k, 1, pick(use * 3f, Mat.CAULDRON, Mat.FLOWER_POT, Mat.QUARTZ));
            } else if (use < 0.5f) { // an operating theatre
                if (p.rect(a0 + 4, bb - 1, a0 + 4, bb + 1))
                    p.on(k, 1, Mat.QUARTZ);
                if (p.at(a0 + 4, bb))
                    p.on(k, 4, Mat.REDSTONE_LAMP);
                if (p.a == a0 + 1 && p.r(42) < 0.6f)
                    p.on(k, 1, pick(p.r(43), Mat.CAULDRON, Mat.SMOOTH_SLAB, Mat.BREWING_STAND));
            } else if (use < 0.62f) { // the pharmacy, a store
                if (p.b == bb && la % 8 > 1 && la % 8 < 7)
                    for (int y = 1; y <= 2; y++)
                        p.on(k, y, pick(p.r(44 + y), Mat.QUARTZ, Mat.LIGHT_BLUE_CONCRETE, Mat.SMOOTH_SLAB, Mat.AIR));
                p.loot(k, a0 + 2, bb + (off < 0 ? 3 : -3), off < 0 ? 2 : 0, Mat.LOOT_HOSPITAL);
            } else if (use < 0.75f && p.b == bb && la % 8 == 4)
                p.on(k, 1, p.face(Mat.OAK_STAIRS, head));
        }
        // the landing pad
        final int pa = p.a - (s.a0 + 17), pb = p.b - bm;
        final double r = Math.hypot(pa, pb);
        if (r < 8.6 && p.top >= h && !p.hole(s.floors()))
            p.set(h, r > 7.4 ? Mat.YELLOW_CONCRETE : (Math.abs(pa) == 3 && Math.abs(pb) <= 4 || pb == 0 && Math.abs(pa) < 3) ? Mat.WHITE_CONCRETE : Mat.GRAY_CONCRETE);
    }

    // ------------------------------------------------------------------ parks

    /** What the ground of a park is at (a, b): 0 grass, 1 path, 2 the square in the middle, 3 the pond, 4 its shore, 5 playground. */
    private static int parkGround(final P p, final int a, final int b) {
        final int W = p.W, D = p.D;
        final float ca = a - W / 2f + 0.5f, cb = b - D / 2f + 0.5f, round = (float) Math.sqrt(ca * ca + cb * cb);
        final int plaza = Math.min(8, Math.min(W, D) / 4);
        if (round < plaza)
            return 2;
        if (W >= 80 && D >= 40) {
            final float ea = (a - W * 0.24f) / (W * 0.15f), eb = (b - D * 0.5f) / (D * 0.27f);
            final float e = (float) Math.sqrt(ea * ea + eb * eb) + 0.22f * fbm(sub(p.seed, 15), a, 0f, b, 0f, 14, 2, 0.5f);
            if (e < 0.9f)
                return 3;
            if (e < 1.05f)
                return 4;
        }
        if (W >= 50 && a >= playA(p) && a < playA(p) + 15 && b >= 4 && b < 15 && D >= 24)
            return 5;
        final float wa = 2.2f * (float) Math.sin(b * 0.17f + p.pick(41, 0, 0) * 6f) * Math.min(1f, Math.min(b, D - 1 - b) / 8f);
        final float wb = 2.2f * (float) Math.sin(a * 0.11f + p.pick(41, 1, 0) * 6f) * Math.min(1f, Math.min(a, W - 1 - a) / 8f);
        if (Math.abs(ca + wa) < 1.6f || Math.abs(cb + wb) < 1.6f)
            return 1;
        // a round walk
        final float ra = ca / (W * 0.41f), rb = cb / (D * 0.38f), ring = (float) Math.sqrt(ra * ra + rb * rb);
        return D >= 40 && Math.abs(ring - 1f) * Math.min(W, D) * 0.4f < 1.4f ? 1 : 0;
    }

    private static int playA(final P p) {
        return p.W * 3 / 4 - 7;
    }

    /** A park gone wild: a railing with gates, walks, a pond, a playground, a fountain or bandstand, and old trees. */
    private static void park(final P p) {
        final int W = p.W, D = p.D, a = p.a, b = p.b, g = parkGround(p, a, b);
        final boolean edge = a == 0 || b == 0 || a == W - 1 || b == D - 1;
        final float ca = a - W / 2f + 0.5f, cb = b - D / 2f + 0.5f;
        if (edge) {
            final boolean gate = Math.abs(ca) < 3f || Math.abs(cb) < 3f, post = (a + b) % 7 == 0;
            if (!gate) {
                p.set(0, Mat.STONE_BRICKS);
                if (post) {
                    p.set(1, Mat.STONE_BRICKS);
                    p.set(2, Mat.STONE_BRICK_SLAB);
                } else if (p.r(1) > 0.18f)
                    p.set(1, Mat.join(Mat.IRON_BARS));
            } else {
                p.set(0, Mat.CRACKED);
                if (Math.abs(ca) >= 2f && Math.abs(ca) < 3f || Math.abs(cb) >= 2f && Math.abs(cb) < 3f)
                    for (int y = 1; y <= 4; y++)
                        p.set(y, y == 4 ? Mat.form(Mat.LANTERN, 1) : p.r(4 + y) < 0.3f ? Mat.MOSSY : Mat.STONE_BRICKS);
            }
            return;
        }
        final boolean wild = fbm(sub(p.seed, 16), p.x, 0f, p.z, 0f, 9, 2, 0.5f) > 0.25f;
        switch (g) {
            case 1 -> {
                if (!(wild && p.r(2) < 0.7f))
                    p.set(0, pick(p.r(3), Mat.GRAVEL, Mat.DIRT_PATH, Mat.GRAVEL, Mat.DIRT_PATH, Mat.COARSE_DIRT));
            }
            case 2 -> plaza(p, ca, cb);
            case 3 -> {
                for (int y = 0; y > -3; y--)
                    p.set(y, Mat.WATER);
                p.set(-3, p.r(3) < 0.4f ? Mat.GRAVEL : Mat.SAND);
                if (p.r(4) < 0.07f)
                    p.set(1, Mat.LILY_PAD);
            }
            case 4 -> {
                p.set(0, p.r(3) < 0.5f ? Mat.SAND : p.r(3) < 0.8f ? Mat.COARSE_DIRT : Mat.MOSS);
                for (int y = -1; y > -4; y--)
                    p.set(y, Mat.DIRT); // the pond's bank holds its water
            }
            case 5 -> playground(p, a - playA(p), b - 4);
            default -> {
                // meadow: flowers in patches; the biome adds its own grass and trees
                final float f = fbm(sub(p.seed, 17), p.x, 0f, p.z, 0f, 11, 2, 0.5f);
                if (p.r(5) < (f > 0.25f ? 0.35f : 0.12f) && p.c.zone != Climate.DRY)
                    p.set(1, f > 0.25f && p.r(6) < 0.6f ? pick(p.pick(42, a / 12, b / 12), Mat.POPPY, Mat.DANDELION, Mat.CORNFLOWER) : p.r(6) < 0.85f ? Mat.SHORT_GRASS : Mat.FERN);
            }
        }
        if (g == 0) { // benches and lamps along the straight walk
            final int off = b - (D / 2), k = a % 14;
            if (Math.abs(off) == 5 && k == 6 && parkGround(p, a, b - off / 5 * 2) == 1)
                p.set(1, p.face(Mat.OAK_STAIRS, off < 0 ? 0 : 2));
            else if (Math.abs(off) == 5 && k == 11)
                for (int y = 1; y <= 4; y++)
                    p.set(y, y == 4 ? Mat.form(Mat.LANTERN, 1) : Mat.STONE_BRICK_WALL);
        }
        trees(p);
    }

    /** The square in the middle of a park: a fountain, a bandstand, or a statue. */
    private static void plaza(final P p, final float ca, final float cb) {
        final float r = (float) Math.sqrt(ca * ca + cb * cb), q = p.pick(43, 0, 0);
        p.set(0, p.r(3) < 0.2f ? Mat.MOSSY : p.r(3) < 0.4f ? Mat.CRACKED : p.r(3) < 0.47f ? Mat.MOSS : Mat.STONE_BRICKS);
        if (q < 0.4f) {
            if (r < 0.8f)
                for (int y = 1; y <= 3; y++)
                    p.set(y, y == 3 ? Mat.STONE_BRICK_SLAB : Mat.POLISHED_ANDESITE);
            else if (r < 3.2f)
                p.set(1, Mat.WATER);
            else if (r < 4.6f)
                p.set(1, p.r(4) < 0.35f ? Mat.MOSSY : Mat.STONE_BRICKS);
        } else if (q < 0.75f) {
            if (r < 4.8f) {
                p.set(1, Mat.SPRUCE);
                final boolean rim = r >= 3.8f;
                if (rim && (Math.round(Math.abs(ca)) + Math.round(Math.abs(cb))) % 3 == 0)
                    for (int y = 2; y <= 4; y++)
                        p.set(y, Mat.SPRUCE_FENCE);
                else if (rim && cb > -2.6f && p.r(5) > 0.2f)
                    p.set(2, Mat.join(Mat.SPRUCE_FENCE));
                if (p.r(6) > 0.12f)
                    p.set(r < 1.8f ? 6 : 5, r < 1.8f || rim ? Mat.DARK_OAK_SLAB : Mat.DARK_OAK);
                if (p.at(p.W / 2, p.D / 2))
                    p.set(2, Mat.loot(Mat.CHEST, p.dir(0), Mat.LOOT_RUIN));
            }
        } else if (r < 2.3f) {
            p.set(1, Mat.STONE_BRICKS);
            if (r < 1.5f)
                p.set(2, Mat.POLISHED_ANDESITE);
            if (Math.abs(ca) < 1.1f && Math.abs(cb) < 0.6f || r < 0.8f) { // someone the city was once proud of
                p.set(3, Mat.STONE_BRICK_WALL);
                p.set(4, p.r(7) < 0.3f ? Mat.MOSSY_COBBLE : Mat.STONE);
                p.set(5, Mat.STONE);
            }
            if (r < 0.8f)
                p.set(6, Mat.ANDESITE);
        }
        if (r > 6f && (Math.abs(ca) > 4f && Math.abs(cb) > 4f) && p.r(8) < 0.5f)
            p.set(1, p.face(Mat.OAK_STAIRS, cb < 0 ? 0 : 2));
    }

    /** A playground 15 by 11: a slide, swings, a climbing frame and a sandpit. */
    private static void playground(final P p, final int i, final int j) {
        p.set(0, i >= 10 && j >= 6 && i <= 13 && j <= 9 ? Mat.SAND : p.r(3) < 0.25f ? Mat.COARSE_DIRT : Mat.PODZOL);
        if (i >= 10 && i <= 13 && j >= 6 && j <= 9)
            return;
        if (i == 0 || j == 0 || i == 14 || j == 10) {
            if (p.r(4) > 0.3f && i != 7)
                p.set(1, Mat.join(Mat.OAK_FENCE));
            return;
        }
        // the slide: up a ladder at the back, down to the front
        if ((i == 2 || i == 3) && j >= 2 && j <= 7) {
            final int h = 8 - j; // 1..6, the platform at 4
            if (j <= 4 && j >= 3) {
                for (int y = 1; y < 4; y++)
                    p.set(y, i == 2 || j == 4 ? Mat.AIR : Mat.STRIPPED_SPRUCE_LOG);
                p.set(4, Mat.YELLOW_CONCRETE);
            } else if (j == 2) {
                if (i == 3)
                    for (int y = 1; y <= 4; y++)
                        p.set(y, p.face(Mat.LADDER, 0));
            } else
                p.set(h, p.face(Mat.BRICK_STAIRS, 0));
            return;
        }
        // the swings
        if (j == 8 && i >= 1 && i <= 7) {
            if (i == 1 || i == 7) {
                for (int y = 1; y <= 4; y++)
                    p.set(y, Mat.SPRUCE_FENCE);
            } else if (i % 2 == 1 && p.r(5) > 0.2f) {
                p.set(3, Mat.CHAIN);
                p.set(2, Mat.CHAIN);
                p.set(1, Mat.form(Mat.SPRUCE_SLAB, 1));
            }
            p.set(5, Mat.log(Mat.SPRUCE_LOG, p.dir(1)));
            return;
        }
        // the climbing frame
        if (i >= 8 && i <= 12 && j >= 2 && j <= 4) {
            final boolean rim = i == 8 || i == 12 || j == 2 || j == 4;
            if (rim && (i + j) % 2 == 0)
                for (int y = 1; y <= 3; y++)
                    p.set(y, Mat.join(Mat.IRON_BARS));
            if (rim)
                p.set(3, Mat.join(Mat.IRON_BARS));
        }
    }

    /** Old trees, one to about every ninth step each way, wherever nothing else is. */
    private static void trees(final P p) {
        final int cell = 9;
        for (int j = Math.floorDiv(p.b, cell) - 1; j <= Math.floorDiv(p.b, cell) + 1; j++)
            for (int i = Math.floorDiv(p.a, cell) - 1; i <= Math.floorDiv(p.a, cell) + 1; i++) {
                if (p.pick(44, i, j) > (p.c.zone == Climate.DRY ? 0.35f : 0.62f))
                    continue;
                final int ta = i * cell + 1 + (int) (7f * p.pick(45, i, j)), tb = j * cell + 1 + (int) (7f * p.pick(46, i, j));
                if (Math.abs(ta - p.a) > 4 || Math.abs(tb - p.b) > 4 || ta < 3 || tb < 3 || ta > p.W - 4 || tb > p.D - 4 || parkGround(p, ta, tb) != 0 || nearPlay(p, ta, tb))
                    continue;
                final boolean cone = p.c.zone == Climate.POLAR || p.c.zone == Climate.CONTINENTAL && p.pick(47, i, j) < 0.6f, dead = p.pick(48, i, j) < 0.1f;
                final int h = (cone ? 7 : 5) + (int) (4f * p.pick(49, i, j));
                if (p.at(ta, tb)) {
                    for (int y = 0; y <= h; y++)
                        p.set(y, y == 0 ? Mat.DIRT : cone ? Mat.SPRUCE_LOG : Mat.OAK_LOG);
                    if (!dead)
                        p.set(h + 1, cone ? Mat.SPRUCE_LEAVES : Mat.OAK_LEAVES);
                    return;
                }
                if (dead)
                    continue;
                final float d = (float) Math.hypot(p.a - ta, p.b - tb);
                for (int y = cone ? 2 : h - 3; y <= h + (cone ? 0 : 1); y++) {
                    final float reach = cone ? 0.7f + (h - y) * 0.36f + ((h - y & 1) == 0 ? 0f : 0.7f) : y <= h - 2 ? 2.4f : y == h - 1 ? 3f : y == h ? 2.3f : 1.3f;
                    if (d < Math.min(3.4f, reach) + 0.7f * (CityPlan.h01(p.seed, p.x, 60 + y, p.z) - 0.5f))
                        p.set(y, cone ? Mat.SPRUCE_LEAVES : Mat.OAK_LEAVES);
                }
            }
    }

    private static boolean nearPlay(final P p, final int a, final int b) {
        for (int k = 0; k < 4; k++)
            if (parkGround(p, a + (k == 0 ? 3 : k == 1 ? -3 : 0), b + (k == 2 ? 3 : k == 3 ? -3 : 0)) >= 2)
                return true;
        return false;
    }
}
