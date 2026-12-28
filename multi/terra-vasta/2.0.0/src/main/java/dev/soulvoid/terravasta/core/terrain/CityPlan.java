package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.noise.Noise;

/**
 * The layout of an abandoned city, as a pure function of the city and the block position, so every chunk builds its
 * own part with no stored structure. A street grid (streets 10 wide, avenues 16, two boulevards 18 that
 * lead out into the highways) divides the city into blocks, laid out over the city's own outline ({@link Civ.City});
 * districts ring the centre: towers downtown (skyscrapers of glass and concrete, 60 to 250 blocks tall), apartment
 * blocks around them, then large houses with yards. Everything is decayed: tops broken off, floors fallen in, windows
 * smashed, walls cracked and mossy, whole buildings collapsed to rubble, streets cracked and overgrown, vines and
 * leaves on the walls, parks gone wild. Malls, hospitals, parks and the like take whole blocks ({@link PublicPlan}), and
 * here and there people have moved back in ({@link VillagePlan}).
 */
final class CityPlan {

    /** Street and avenue widths, and half the width of the two boulevards (that of a highway). */
    static final int STREET = 10, AVENUE = 16, BOULEVARD = 9;
    static final int PARK = 0, HOUSES = 1, APARTMENTS = 2, TOWERS = 3, RUBBLE = 4, LANDMARK = 5;

    /** What a column of the city holds. Mutable; reused. */
    static final class Spot {
        /** 0 outside, 1 street, 2 sidewalk, 3 open lot or park, 4 building, 5 a public place. */
        int kind;
        /** The public place (kind 5) and the position in city coordinates; the village these street blocks belong to, or null. */
        PublicPlan.Place place, village;
        int u, v;
        /** The street block, the position in it, and the width of the streets at its low sides. */
        int bu, bv, a, b, swa, swb;
        /** In a village: an empty lot (its size and the position in it are those of a building), or the ground round a building. */
        boolean lot, yard;
        boolean avenue, centreLine;
        /** On one of the two boulevards: signed distance from its middle and position along it. */
        boolean boulevard;
        float across;
        int along;
        // building
        int district, h, floorH, wall, frame, glass, roof, floorMat, seed;
        int fa, fb, fw, fd; // position in the footprint and its size
        int ou, ov; // the footprint's corner in city coordinates
        float decay;
        boolean collapsed, cut;
        /** Its style ({@link CityStyle}), roof form and material, beams, painted signs, an old house, and what a landmark is. */
        int style, roofKind, roofFull, timber, sign, special;
        boolean old;
        /** Where the building's lot lies in its street block (its walls), and the lot's number. */
        int fa0, fa1, fb0, fb1, lu, lv;
        /** Wall to wall with the houses beside it. */
        boolean tight;
        /** The building {@link Arch} has made up here (none in the villages): the column seen from the street, the lot's size that way, and how high it stands there. */
        int p, q, pw, pd, tall;
        /** The column lies just beside its walls. */
        boolean beside;
        /** Its wings: bounds, height and roof; the highest of them, the ground plan, and where its door is. */
        int wings, core, shape, doorP, doorQ;
        final int[] p0 = new int[Arch.MAX], p1 = new int[Arch.MAX], q0 = new int[Arch.MAX], q1 = new int[Arch.MAX], wh = new int[Arch.MAX], wr = new int[Arch.MAX];
        /** Its materials: the walls from height {@code change} up, trim, what it stands on, the roof's slabs; its roof, windows, painted parts. */
        int wall2, change, trim, base, baseH, roofSlab, roofForm, slope, winP, winW, winLo, winHi, awning, painted, paint, accent;
        boolean band, corners, pillars, shops, inside, chimney;
        float balcony;
        /** How high the building still stands in the column built last. */
        int top;
        /** Local axis pointing out of the street-facing side (0 -u, 1 +u, 2 -v, 3 +v). */
        int front;
        // buildings already checked for a main road running over them, by the last bits of their seeds
        private final int[] checked = new int[64];
        private final byte[] over = new byte[64];
        // the square of street blocks looked at last
        private Civ.City cellCity;
        private int cellU, cellV;
        private PublicPlan.Cell cell;

        private PublicPlan.Cell cell(final Civ.City c, final int bu, final int bv) {
            final int ku = Math.floorDiv(bu, PublicPlan.CELL), kv = Math.floorDiv(bv, PublicPlan.CELL);
            if (cellCity != c || cellU != ku || cellV != kv) {
                cell = PublicPlan.cell(c, bu, bv);
                cellCity = c;
                cellU = ku;
                cellV = kv;
            }
            return cell;
        }
    }

    /** Share of the street blocks that are left as parks. */
    static final float PARKS = 0.06f;
    /** Every so many streets one is an avenue that goes on over the rivers. */
    private static final int BRIDGE_U = 14, BRIDGE_V = 18;

    /** The city's ground block (the surface is the top of this block; the terrain height is one above it). */
    static int floorY(final Civ.City c) {
        return c.ground - 1;
    }

    static float h01(final int seed, final int x, final int y, final int z) {
        return (Noise.hash3(seed, x, y, z) >>> 8) * 0x1.0p-24f;
    }

    /** The distance measure of the street block (x, z) lies in (0 downtown .. 0.9), NaN outside the built-up area. */
    static float covers(final Civ.City c, final int x, final int z) {
        final int u = (int) Math.floor(c.u(x + 0.5, z + 0.5)), v = (int) Math.floor(c.v(x + 0.5, z + 0.5));
        final int bu = Math.floorDiv(u, c.pu), bv = Math.floorDiv(v, c.pv);
        final float at = c.block(bu, bv);
        return at == at ? at : edgeStreet(c, bu, bv, u - bu * c.pu, v - bv * c.pv);
    }

    /** Width of the street at the low side of the blocks with index b along an axis, and where their ground ends. */
    static int width(final Civ.City c, final int b, final boolean first) {
        return b == 0 ? c.boulevard : !c.town && Math.floorMod(b, first ? BRIDGE_U : BRIDGE_V) == 0 ? c.avenue : Math.floorMod(b + (first ? c.seed : c.seed >> 4), first ? 4 : 5) == 0 ? c.avenue : c.street;
    }

    static int end(final Civ.City c, final int b, final int pitch) {
        return b == -1 ? pitch - c.boulevard : pitch;
    }

    /**
     * Blocks that were never built up still hold the streets of the blocks next to them, so that every building stands
     * between streets that lead to the others: the measure of the block such a street at (a, b) of block (bu, bv) belongs
     * to, or NaN where there is none.
     */
    private static float edgeStreet(final Civ.City c, final int bu, final int bv, final int a, final int b) {
        final int du = a < width(c, bu, true) ? -1 : a >= end(c, bu, c.pu) ? 1 : 0, dv = b < width(c, bv, false) ? -1 : b >= end(c, bv, c.pv) ? 1 : 0;
        float at = du == 0 ? Float.NaN : c.block(bu + du, bv);
        if (at != at && dv != 0)
            at = c.block(bu, bv + dv);
        return at != at && du != 0 && dv != 0 ? c.block(bu + du, bv + dv) : at;
    }

    /** How many buildings a town's plan has. */
    static int houses(final Civ.City c) {
        final Spot o = new Spot();
        final java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        final int e = (int) Math.ceil(c.reach);
        for (int v = -e; v <= e; v += 4)
            for (int u = -e; u <= e; u += 4) {
                spot(c, Math.round(c.x + u * c.cos - v * c.sin), Math.round(c.z + u * c.sin + v * c.cos), o);
                if (o.kind == 4)
                    seen.add(o.seed);
            }
        return seen.size();
    }

    /** Where (x, z) falls in the city's plan. */
    static void spot(final Civ.City c, final int x, final int z, final Spot o) {
        o.kind = 0;
        o.boulevard = false;
        o.lot = false;
        o.yard = false;
        o.place = null;
        o.village = null;
        o.beside = false;
        o.tight = false;
        o.wings = 0;
        // local, rotated coordinates; integer so every block lands in exactly one cell
        final int u = (int) Math.floor(c.u(x + 0.5, z + 0.5)), v = (int) Math.floor(c.v(x + 0.5, z + 0.5));
        final int PU = c.pu, PV = c.pv;
        final int bu = Math.floorDiv(u, PU), bv = Math.floorDiv(v, PV);
        final float at = c.block(bu, bv);
        final int a = u - bu * PU, b = v - bv * PV;
        if (at != at && edgeStreet(c, bu, bv, a, b) != edgeStreet(c, bu, bv, a, b))
            return;
        if (at == at && !c.town) {
            final PublicPlan.Cell e = o.cell(c, bu, bv);
            final PublicPlan.Place t = e.at(bu, bv);
            o.village = e.village(bu, bv);
            if (t != null && u >= t.u0 - 2 && v >= t.v0 - 2 && u < t.u0 + t.w + 2 && v < t.v0 + t.d + 2) {
                o.kind = u >= t.u0 && v >= t.v0 && u < t.u0 + t.w && v < t.v0 + t.d ? 5 : 2;
                o.place = t;
                o.u = u;
                o.v = v;
                o.a = a;
                o.b = b;
                return;
            }
        }
        // the two boulevards run along u = 0 and v = 0 and lead out into the highways; other streets start their block
        final int swa = width(c, bu, true), swb = width(c, bv, false), enda = end(c, bu, PU), endb = end(c, bv, PV);
        o.bu = bu;
        o.bv = bv;
        o.a = a;
        o.b = b;
        o.swa = swa;
        o.swb = swb;
        if (a < swa || b < swb || a >= enda || b >= endb) {
            o.kind = 1;
            final boolean ma = Math.abs(u + 0.5f) < c.boulevard, mb = Math.abs(v + 0.5f) < c.boulevard;
            if (ma || mb) {
                o.avenue = true;
                o.boulevard = true;
                o.across = ma && mb ? (c.town ? 2f : 3f) : (ma ? u : v) + (c.town ? 0f : 0.5f);
                o.along = ma ? v : u;
                o.centreLine = false;
                return;
            }
            o.avenue = a < swa && swa == c.avenue || b < swb && swb == c.avenue;
            o.centreLine = a < swa && swa == c.avenue && (a == swa / 2) && Math.floorMod(v, 8) < 4
                || b < swb && swb == c.avenue && (b == swb / 2) && Math.floorMod(u, 8) < 4;
            return;
        }
        final int la = a - swa, lb = b - swb, bw = enda - swa, bd = endb - swb;
        if (la < 2 || lb < 2 || la >= bw - 2 || lb >= bd - 2) {
            o.kind = 2;
            return;
        }
        final int ia = la - 2, ib = lb - 2, iw = bw - 4, id = bd - 4;
        // district from the block's distance to the centre
        final float bt = at + 0.12f * (h01(c.seed, bu, 7, bv) - 0.5f);
        final float pick = h01(c.seed, bu, 8, bv);
        int district;
        if (pick < PARKS && o.village == null)
            district = PARK;
        else if (c.town) // houses, and in the middle of the bigger towns some low apartment houses
            district = c.r > 130f && bt < 0.4f && pick < 0.45f ? APARTMENTS : HOUSES;
        else if (bt < 0.29f)
            district = TOWERS;
        else if (bt < 0.55f)
            district = APARTMENTS;
        else
            district = HOUSES;
        if (district == PARK) {
            o.kind = 3;
            return;
        }
        o.style = o.village == null ? c.style : CityStyle.AMERICAN;
        o.roofKind = CityStyle.HIP;
        if (o.style != CityStyle.AMERICAN) {
            final boolean middle = Math.hypot((bu + 0.5) * PU, (bv + 0.5) * PV) < 1.4 * (700 + 0.055 * c.r);
            if (CityStyle.plan(c, o, bu, bv, bt, middle, ia, ib, iw, id))
                styled(c, o, bt, ia, ib);
            else
                o.kind = 3;
            return;
        }
        final int nu, nv, setback;
        switch (district) {
            case TOWERS -> {
                nu = h01(c.seed, bu, 9, bv) < 0.5f ? 1 : 2;
                nv = 1;
                setback = 1;
            }
            case APARTMENTS -> {
                nu = 2 + (int) (h01(c.seed, bu, 9, bv) * 2f);
                nv = h01(c.seed, bu, 10, bv) < 0.5f ? 1 : 2;
                setback = 1;
            }
            default -> {
                // big gardens in one block, small ones in the next
                nu = Math.max(1, Math.round(iw / (o.village != null ? 15.5f : (c.town ? 15f : 14f) + 9f * h01(c.seed, bu, 9, bv))));
                nv = id >= 26 ? 2 : 1;
                setback = o.village != null ? nv == 1 ? 4 : 2 : nv == 1 ? 3 : 1;
            }
        }
        final int lu = Math.min(nu - 1, ia * nu / iw), lv = Math.min(nv - 1, ib * nv / id);
        final int a0 = (lu * iw + nu - 1) / nu, a1 = ((lu + 1) * iw + nu - 1) / nu, b0 = (lv * id + nv - 1) / nv, b1 = ((lv + 1) * id + nv - 1) / nv;
        final int seed = Noise.hash3(c.seed, bu * 8 + lu, 11, bv * 8 + lv);
        final float r0 = h01(seed, 1, 0, 0), r1 = h01(seed, 2, 0, 0), r2 = h01(seed, 3, 0, 0), r3 = h01(seed, 4, 0, 0);
        // some lots stand empty (overgrown)
        if (r3 < (district == HOUSES ? 0.12f : 0.06f)) {
            o.kind = 3;
            o.lot = o.village != null;
            o.seed = seed;
            o.fa = ia - a0;
            o.fb = ib - b0;
            o.fw = a1 - a0;
            o.fd = b1 - b0;
            return;
        }
        // houses sit back from the street with yards; others fill their lots
        int sb = setback;
        if (district == HOUSES)
            sb += (int) (r2 * 2f);
        final int fa0 = a0 + sb, fa1 = a1 - sb, fb0 = b0 + sb, fb1 = b1 - sb;
        final boolean out = ia < fa0 || ia >= fa1 || ib < fb0 || ib >= fb1;
        if (out && o.village == null || fa1 - fa0 < 5 || fb1 - fb0 < 5) {
            o.kind = 3;
            return;
        }
        o.ou = bu * PU + swa + 2 + fa0;
        o.ov = bv * PV + swb + 2 + fb0;
        if (onRoad(c, o, seed, fa1 - fa0, fb1 - fb0)) {
            o.kind = 3;
            return;
        }
        o.kind = out ? 3 : 4;
        o.yard = out;
        o.district = district;
        o.seed = seed;
        o.fa = ia - fa0;
        o.fb = ib - fb0;
        o.fw = fa1 - fa0;
        o.fd = fb1 - fb0;
        o.front = lv == 0 ? 2 : 3;
        o.decay = 0.25f + 0.6f * r1;
        o.collapsed = r0 < (o.village != null ? 0.04f : district == TOWERS ? 0.10f : 0.14f);
        o.cut = r2 < 0.5f && district != HOUSES;
        if (o.village == null) {
            made(c, o, bt);
            return;
        }
        switch (district) {
            case TOWERS -> tower(o, bt, r0, r1, r2);
            case APARTMENTS -> {
                o.floorH = 4;
                o.h = o.floorH * (c.town ? 2 + (int) (2 * r1) : 4 + (int) (9 * r1));
                o.wall = pick(r2, Mat.BRICKS, Mat.TERRACOTTA, Mat.WHITE_TERRACOTTA, Mat.LIGHT_GRAY_TERRACOTTA, Mat.STONE_BRICKS, Mat.CYAN_TERRACOTTA);
                o.frame = o.wall == Mat.STONE_BRICKS ? Mat.POLISHED_ANDESITE : Mat.STONE_BRICKS;
                o.glass = Mat.GLASS;
                o.floorMat = Mat.SMOOTH_STONE;
            }
            default -> {
                o.floorH = 4;
                o.h = o.floorH * (1 + (r1 < 0.6f ? 1 : 0));
                o.wall = pick(r2, Mat.OAK, Mat.SPRUCE, Mat.BRICKS, Mat.WHITE_TERRACOTTA, Mat.STONE_BRICKS);
                o.frame = o.wall == Mat.OAK || o.wall == Mat.SPRUCE ? Mat.DARK_OAK : Mat.STONE_BRICKS;
                o.glass = Mat.GLASS;
                o.roof = pick(r0 * 13f % 1f, Mat.DARK_OAK_STAIRS, Mat.SPRUCE_STAIRS, Mat.BRICK_STAIRS, Mat.STONE_BRICK_STAIRS);
                o.floorMat = Mat.SPRUCE;
            }
        }
    }

    /** Whether a highway through the city runs over the building at (o.ou, o.ov): nothing stands in its way. */
    private static boolean onRoad(final Civ.City c, final Spot o, final int seed, final int w, final int d) {
        if (c.civ == null)
            return false;
        final int slot = seed & 63;
        if (o.over[slot] == 0 || o.checked[slot] != seed) {
            o.over[slot] = (byte) (c.civ.roadOver(c, o.ou, o.ov, o.ou + w, o.ov + d) ? 2 : 1);
            o.checked[slot] = seed;
        }
        return o.over[slot] == 2;
    }

    /** Makes the building of the lot up; where the lot is open the column is ground after all. */
    private static void made(final Civ.City c, final Spot o, final float bt) {
        Arch.design(o, c.town, bt);
        if (o.tall > 0)
            return;
        o.kind = 3;
        o.beside = Arch.height(o, o.p - 1, o.q) + Arch.height(o, o.p + 1, o.q) + Arch.height(o, o.p, o.q - 1) + Arch.height(o, o.p, o.q + 1) > 0;
    }

    private static void tower(final Spot o, final float bt, final float r0, final float r1, final float r2) {
        final float central = 1f - smoothstep(0f, 0.29f, bt);
        o.floorH = 5;
        o.h = o.floorH * (12 + (int) ((10 + 36 * central) * r1));
        o.frame = pick(r2, Mat.LIGHT_GRAY_CONCRETE, Mat.WHITE_CONCRETE, Mat.GRAY_CONCRETE, Mat.POLISHED_ANDESITE);
        o.glass = pick(r0 * 7f % 1f, Mat.GLASS_CYAN, Mat.GLASS_GRAY, Mat.GLASS_BLACK, Mat.GLASS);
        o.wall = o.frame;
        o.floorMat = Mat.SMOOTH_STONE;
    }

    /** The building on a lot {@link CityStyle#plan} has laid out, as seen from (ia, ib) of its street block. */
    private static void styled(final Civ.City c, final Spot o, final float bt, final int ia, final int ib) {
        final int seed = Noise.hash3(c.seed, o.bu * 8 + o.lu, 11, o.bv * 8 + o.lv), w = o.fa1 - o.fa0, d = o.fb1 - o.fb0;
        final float r0 = h01(seed, 1, 0, 0), r1 = h01(seed, 2, 0, 0), r2 = h01(seed, 3, 0, 0);
        o.kind = 3;
        if (ia < o.fa0 || ia >= o.fa1 || ib < o.fb0 || ib >= o.fb1 || w < 5 || d < 5 || o.district != LANDMARK && h01(seed, 4, 0, 0) < 0.06f)
            return;
        o.ou = o.bu * c.pu + o.swa + 2 + o.fa0;
        o.ov = o.bv * c.pv + o.swb + 2 + o.fb0;
        if (onRoad(c, o, seed, w, d))
            return;
        o.kind = 4;
        o.seed = seed;
        o.fa = ia - o.fa0;
        o.fb = ib - o.fb0;
        o.fw = w;
        o.fd = d;
        o.decay = 0.25f + 0.6f * r1;
        o.collapsed = r0 < 0.1f;
        o.cut = o.district != HOUSES && h01(seed, 7, 0, 0) < (o.district == TOWERS ? 0.5f : 0.28f);
        if (o.district == LANDMARK)
            CityStyle.dress(o, r0, r1, r2);
        else
            made(c, o, bt);
    }

    private static int pick(final float r, final int... mats) {
        return mats[Math.min(mats.length - 1, (int) (r * mats.length))];
    }

    // ------------------------------------------------------------------ blocks

    /**
     * Builds the city's blocks in column (x, z) whose terrain surface is at {@code ground} (the city ground; columns
     * cut by rivers or lakes are left alone).
     */
    static void build(final Civ.City c, final int x, final int z, final Spot o, final Spot nb, final Mat.Sink sink) {
        spot(c, x, z, o);
        final int G = floorY(c);
        final int s = c.seed;
        if (o.village != null && o.kind != 5 && o.kind != 0 && o.place == null) {
            VillagePlan.build(c, x, z, o, sink);
            return;
        }
        switch (o.kind) {
            case 0 -> {
            }
            case 1 -> street(c, x, z, o, true, sink);
            case 5 -> PublicPlan.build(o.place, x, z, o.u, o.v, sink);
            case 2 -> {
                final float n = h01(s, x, 3, z);
                sink.set(x, G, z, n < 0.12f ? Mat.MOSS : n < 0.2f ? Mat.GRASS : n < 0.35f ? Mat.CRACKED : Mat.SMOOTH_STONE);
                if (n < 0.08f)
                    sink.set(x, G + 1, z, Mat.SHORT_GRASS);
                rubble(c, x, z, sink);
                vines(c, x, z, nb, sink);
            }
            case 3 -> {
                // open ground: left as it is (vanilla grows grass and trees on it); a little rubble
                rubble(c, x, z, sink);
                vines(c, x, z, nb, sink);
                if (o.beside)
                    Arch.beside(c, x, z, o, sink);
            }
            default -> building(c, x, z, o, sink);
        }
    }

    /**
     * The city's bridges: where an avenue or boulevard meets a river or its valley it goes on level to the other side, on
     * piers. Builds the part in column (x, z), whose ground lies at {@code ground}; false if there is none.
     */
    static boolean bridge(final Civ.City c, final int x, final int z, final float ground, final float water, final Mat.Sink sink) {
        final int u = (int) Math.floor(c.u(x + 0.5, z + 0.5)), v = (int) Math.floor(c.v(x + 0.5, z + 0.5));
        final int bu = Math.floorDiv(u, c.pu), bv = Math.floorDiv(v, c.pv);
        if (Math.abs(bu) > c.bn || Math.abs(bv) > c.bnv || ground > c.ground + 0.6f || water + 2f > floorY(c) || !c.water(bu, bv))
            return false;
        final int a = lane(u, bu, c.pu, BRIDGE_U, c), b = lane(v, bv, c.pv, BRIDGE_V, c);
        final boolean alongV = a >= 0 && lands(c, bu, bv, 0, 1), alongU = b >= 0 && lands(c, bu, bv, 1, 0);
        if (!alongV && !alongU)
            return false;
        final int y = floorY(c), across = alongV ? a : b, along = alongV ? v : u, wide = (alongV ? bu : bv) == 0 || (alongV ? bu : bv) == -1 ? 2 * c.boulevard : c.avenue;
        final boolean edge = !(alongV && alongU) && (across == 0 || across == wide - 1);
        final boolean pier = Math.floorMod(along, 28) < 3 && Math.abs(Math.abs(across - wide / 2) - wide / 4) < 2;
        if (ground > c.ground - 1.6f) { // the approach, on the bank
            sink.set(x, y, z, Mat.GRAY_CONCRETE);
            return true;
        }
        // parts of the deck have fallen in
        if (fbm(sub(c.seed, 13), x, 0f, z, 0f, 15, 2, 0.5f) <= 0.4f) {
            sink.set(x, y, z, Mat.GRAY_CONCRETE);
            sink.set(x, y - 1, z, h01(c.seed, x, 40, z) < 0.2f ? Mat.MOSSY : Mat.STONE_BRICKS);
            if (edge && h01(c.seed, x, 41, z) > 0.12f)
                sink.set(x, y + 1, z, h01(c.seed, x, 42, z) < 0.25f ? Mat.CRACKED : Mat.STONE_BRICKS);
        }
        if (pier)
            for (int py = y - 2; py > (int) Math.floor(ground) - 3 && py > y - 220; py--)
                sink.set(x, py, z, h01(c.seed, x, py, z) < 0.25f ? Mat.CRACKED : Mat.STONE_BRICKS);
        return true;
    }

    /** Position across the bridge street that lies at the low side of block b, or -1. */
    private static int lane(final int u, final int b, final int pitch, final int every, final Civ.City c) {
        if (b == 0 || b == -1)
            return u >= -c.boulevard && u < c.boulevard ? u + c.boulevard : -1;
        final int a = u - b * pitch;
        return Math.floorMod(b, every) == 0 && a < c.avenue ? a : -1;
    }

    /** True if the city goes on both ways from water block (bu, bv) along (du, dv), not too far off. */
    private static boolean lands(final Civ.City c, final int bu, final int bv, final int du, final int dv) {
        for (int way = -1; way <= 1; way += 2) {
            int k = 1;
            while (k < 40 && c.water(bu + way * k * du, bv + way * k * dv))
                k++;
            final float end = c.block(bu + way * k * du, bv + way * k * dv);
            if (end != end)
                return false;
        }
        return true;
    }

    /** @param heaps with the rubble that lies about */
    static void street(final Civ.City c, final int x, final int z, final Spot o, final boolean heaps, final Mat.Sink sink) {
        final int G = floorY(c), s = c.seed;
        if (o.boulevard) {
            RoadPlan.surface(sub(s, 12), x, G, z, c.town ? RoadNet.COUNTRY : RoadNet.HIGHWAY, c.town, o.across, o.along, false, sink);
            if (heaps)
                rubble(c, x, z, sink);
            return;
        }
        if (c.town) { // a small town has gravel streets
            RoadPlan.surface(sub(s, 12), x, G, z, RoadNet.COUNTRY, true, 2f, 0f, false, sink);
            if (heaps)
                rubble(c, x, z, sink);
            return;
        }
        final float crack = fbm(sub(s, 5), x, 0f, z, 0f, 24, 2, 0.5f);
        final float green = fbm(sub(s, 6), x, 0f, z, 0f, 64, 3, 0.5f) + 0.35f * (h01(s, x, 4, z) - 0.5f);
        int m;
        if (green > 0.38f)
            m = h01(s, x, 5, z) < 0.5f ? Mat.GRASS : Mat.MOSS;
        else if (green > 0.28f)
            m = Mat.COARSE_DIRT;
        else if (crack > 0.45f && h01(s, x, 7, z) < 0.2f)
            m = h01(s, x, 6, z) < 0.5f ? Mat.GRAVEL : Mat.COBBLE;
        else if (o.centreLine)
            m = Mat.WHITE_CONCRETE;
        else
            m = Mat.GRAY_CONCRETE;
        sink.set(x, G, z, m);
        if ((m == Mat.GRASS || m == Mat.MOSS) && h01(s, x, 8, z) < 0.45f)
            sink.set(x, G + 1, z, h01(s, x, 9, z) < 0.8f ? Mat.SHORT_GRASS : Mat.FERN);
        else if (m != Mat.GRASS && h01(s, x, 10, z) < 0.04f)
            sink.set(x, G + 1, z, Mat.MOSS_CARPET);
        if (heaps)
            rubble(c, x, z, sink);
    }

    /** Heaps of fallen masonry along the streets. */
    private static void rubble(final Civ.City c, final int x, final int z, final Mat.Sink sink) {
        final float n = fbm(sub(c.seed, 7), x, 0f, z, 0f, 12, 2, 0.5f);
        if (n < 0.42f)
            return;
        final int hgt = 1 + (int) ((n - 0.42f) * 8f);
        for (int y = 1; y <= hgt; y++) {
            final float r = h01(c.seed, x, floorY(c) + y, z);
            sink.set(x, floorY(c) + y, z, r < 0.3f ? Mat.COBBLE : r < 0.5f ? Mat.GRAVEL : r < 0.7f ? Mat.CRACKED : r < 0.85f ? Mat.MOSSY_COBBLE : Mat.ANDESITE);
        }
    }

    /** Vines on the walls next to (x, z), on whichever sides a building's wall stands. */
    private static void vines(final Civ.City c, final int x, final int z, final Spot nb, final Mat.Sink sink) {
        if (fbm(sub(c.seed, 8), x, 0f, z, 0f, 6, 1, 0.5f) < 0.15f)
            return;
        final int[] ddx = {0, 1, 0, -1}, ddz = {-1, 0, 1, 0};
        for (int dir = 0; dir < 4; dir++) {
            spot(c, x + ddx[dir], z + ddz[dir], nb);
            if (nb.kind != 4 || nb.collapsed || nb.district == LANDMARK)
                continue;
            final int tall = nb.wings > 0 ? nb.tall : nb.h, top = Math.min(tall, 6 + (int) (h01(c.seed, x, 11, z) * tall));
            for (int y = 1; y <= top; y++)
                if (h01(c.seed, x, floorY(c) + y, z * 31 + dir) < 0.85f)
                    sink.set(x, floorY(c) + y, z, Mat.facing(Mat.VINE, dir));
            return;
        }
    }

    /** How many blocks deep the broken top of a building reaches down at most. */
    static float broken(final Spot o) {
        return o.h * (0.2f + 0.45f * h01(o.seed, 5, 0, 0));
    }

    /** The height up to which a building that has not collapsed stands everywhere. */
    static int lowest(final Spot o) {
        return o.cut ? Math.max(o.floorH, o.h - (int) broken(o)) : o.h;
    }

    static void building(final Civ.City c, final int x, final int z, final Spot o, final Mat.Sink sink) {
        if (o.district == LANDMARK) {
            CityStyle.landmark(c, x, z, o, sink);
            return;
        }
        if (o.wings > 0) {
            Arch.build(c, x, z, o, sink);
            return;
        }
        // where people have moved back in: plain blocks and houses, easy to mend
        final int G = floorY(c), s = o.seed;
        final boolean edgeA = o.fa == 0 || o.fa == o.fw - 1, edgeB = o.fb == 0 || o.fb == o.fd - 1;
        final boolean perim = edgeA || edgeB, corner = edgeA && edgeB;
        // the ground floor
        sink.set(x, G, z, o.floorMat == Mat.SPRUCE ? Mat.SPRUCE : Mat.POLISHED_ANDESITE);
        if (o.collapsed) {
            // a heap of rubble, highest in the middle
            final float cx = (o.fa + 0.5f) / o.fw - 0.5f, cz = (o.fb + 0.5f) / o.fd - 0.5f;
            final float k = 1f - 2f * Math.max(Math.abs(cx), Math.abs(cz));
            final int hgt = (int) (k * Math.min(10, 2 + o.h / 10) + 2f * h01(s, x, 1, z));
            for (int y = 1; y <= hgt; y++) {
                final float r = h01(s, x, G + y, z);
                sink.set(x, G + y, z, r < 0.25f ? Mat.COBBLE : r < 0.45f ? Mat.GRAVEL : r < 0.6f ? o.wall : r < 0.75f ? Mat.CRACKED : r < 0.88f ? Mat.MOSSY_COBBLE : Mat.ANDESITE);
            }
            // now and then something is left under the rubble
            if (h01(s, 6, 0, 0) < 0.4f && x == worldX(c, o, 0.5f * o.fw, 0.5f * o.fd) && z == worldZ(c, o, 0.5f * o.fw, 0.5f * o.fd))
                sink.set(x, G + 1, z, Mat.loot(Mat.CHEST, Mat.SOUTH, table(o)));
            if (perim && h01(s, x, 2, z) < 0.5f) // stumps of the walls
                for (int y = hgt + 1; y <= hgt + 1 + (int) (h01(s, x, 3, z) * 5f); y++)
                    sink.set(x, G + y, z, wallMat(o, x, G + y, z));
            return;
        }
        // broken tops: the upper floors gone, the break ragged
        int top = o.h;
        if (o.cut) {
            final float depth = broken(o);
            top = o.h - (int) (depth * (0.55f + 0.45f * fbm(sub(s, 9), x, 0f, z, 0f, 10, 2, 0.5f)));
            top = Math.max(o.floorH, top);
        }
        o.top = top;
        // position along the wall (for window rhythm) and the street door
        final int along = edgeB ? o.fa : o.fb;
        final boolean frontWall = switch (o.front) {
            case 0 -> o.fa == 0;
            case 1 -> o.fa == o.fw - 1;
            case 2 -> o.fb == 0;
            default -> o.fb == o.fd - 1;
        };
        final boolean door = frontWall && !corner && Math.abs(o.front < 2 ? o.fb - o.fd / 2 : o.fa - o.fw / 2) <= (o.district == HOUSES ? 0 : 1);
        // a way up (a pillar with a ladder on its south side) and loot on some floors
        final boolean stairs = o.fw >= 7 && o.fd >= 7 && top > o.floorH;
        final int sx = stairs ? worldX(c, o, 3.5f, 3.5f) : 0, sz = stairs ? worldZ(c, o, 3.5f, 3.5f) : 0;
        final boolean pillar = stairs && x == sx && z == sz, ladder = stairs && x == sx && z == sz + 1;
        final int upTo = (top - 1) / o.floorH * o.floorH;
        final int chest = perim || pillar || ladder ? -1 : chestAt(c, o, x, z);
        for (int y = 1; y <= top; y++) {
            final int fy = y % o.floorH;
            final int Y = G + y;
            int m;
            if ((pillar || ladder) && y <= upTo) {
                sink.set(x, Y, z, pillar ? (o.district == HOUSES ? Mat.OAK_LOG : o.frame) : Mat.facing(Mat.LADDER, Mat.SOUTH));
                continue;
            }
            if (chest >= 0 && (fy == 1 || fy == 0) && y + 2 <= top) {
                final int floor = y / o.floorH;
                final int loot = floor % CHESTS == chest ? chestOn(o, floor) : 0;
                if (loot != 0) {
                    sink.set(x, Y, z, fy == 0 ? o.floorMat : loot);
                    continue;
                }
            }
            if (perim) {
                if (door && y <= 2) {
                    m = Mat.AIR;
                } else if (o.district == TOWERS) {
                    final boolean column = corner || along % 4 == 0 || fy == 0;
                    if (column)
                        m = wallMat(o, x, Y, z);
                    else
                        m = h01(s, x, Y, z) < o.decay * 0.55f ? Mat.AIR : o.glass;
                } else {
                    final boolean window = !corner && (fy == 2 || fy == 3 && o.floorH > 3) && along % 3 != 0;
                    if (window)
                        m = h01(s, x, Y, z) < o.decay * 0.6f ? Mat.AIR : o.glass;
                    else
                        m = h01(s, x, Y, z) < o.decay * 0.1f ? Mat.AIR : wallMat(o, x, Y, z);
                }
            } else {
                if (fy == 0) {
                    // floors, fallen through in places
                    m = fbm(sub(s, 10), x, 0f, z, (float) y / o.floorH, 9, 2, 0.5f) < o.decay * 0.9f - 0.35f ? Mat.AIR : o.floorMat;
                } else {
                    m = h01(s, x, Y, z) < 0.006f * o.decay ? Mat.COBWEB : -1;
                }
            }
            if (m >= 0)
                sink.set(x, Y, z, m);
        }
        // roofs
        if (top == o.h) {
            if (o.district == HOUSES)
                roof(c, o, x, z, G + o.h, sink);
            else {
                // a parapet round the flat roof, broken in places; moss on the roof
                if (perim)
                    sink.set(x, G + o.h + 1, z, o.decay > 0.5f && h01(s, x, 14, z) < 0.35f ? Mat.AIR : o.frame);
                else if (h01(s, x, 12, z) < 0.25f)
                    sink.set(x, G + o.h + 1, z, Mat.MOSS_CARPET);
                // an antenna on the tallest towers
                if (o.district == TOWERS && o.fa == o.fw / 2 && o.fb == o.fd / 2 && o.h > 150)
                    for (int y = 1; y <= 14; y++)
                        sink.set(x, G + o.h + y, z, Mat.IRON_BARS);
            }
        } else if (h01(s, x, 15, z) < 0.3f) {
            // weeds on the broken top
            sink.set(x, G + top + 1, z, Mat.MOSS_CARPET);
        }
    }

    /** Places for chests in a building; each floor uses one of them. */
    static final int CHESTS = 3;

    /** Which chest place of its building column (x, z) is, or -1. */
    private static int chestAt(final Civ.City c, final Spot o, final int x, final int z) {
        for (int k = 0; k < CHESTS; k++) {
            final float a = 2.2f + (o.fw - 4.4f) * h01(o.seed, k, 20, 0), b = 2.2f + (o.fd - 4.4f) * h01(o.seed, k, 21, 0);
            if (x == worldX(c, o, a, b) && z == worldZ(c, o, a, b))
                return k;
        }
        return -1;
    }

    /** The chest or barrel on a floor of a building, 0 none. */
    static int chestOn(final Spot o, final int floor) {
        final float p = h01(o.seed, floor, 22, 0);
        final float chance = o.district == HOUSES ? 0.55f : o.district == APARTMENTS ? 0.3f : 0.24f;
        if (p > chance)
            return 0;
        return Mat.loot(p < 0.3f * chance && o.village == null ? Mat.BARREL : Mat.CHEST, (int) (h01(o.seed, floor, 23, 0) * 4f) & 3, table(o));
    }

    static int table(final Spot o) {
        return o.district == LANDMARK ? Mat.LOOT_RUIN : o.district == HOUSES ? Mat.LOOT_HOUSE : o.district == APARTMENTS ? Mat.LOOT_APARTMENT : Mat.LOOT_TOWER;
    }

    /** The world column in the middle of a building's highest part. */
    static int[] middle(final Civ.City c, final Spot o) {
        final float[] m = Arch.middle(o);
        return new int[] {worldX(c, o, m[0], m[1]), worldZ(c, o, m[0], m[1])};
    }

    /** World block of a place in a building's footprint. */
    static int worldX(final Civ.City c, final Spot o, final float a, final float b) {
        return (int) Math.floor(c.x + (double) ((o.ou + a) * c.cos - (o.ov + b) * c.sin));
    }

    static int worldZ(final Civ.City c, final Spot o, final float a, final float b) {
        return (int) Math.floor(c.z + (double) ((o.ou + a) * c.sin + (o.ov + b) * c.cos));
    }

    /** World facing (Mat.NORTH..WEST) of a local direction: 0 -v, 1 +u, 2 +v, 3 -u. */
    static int worldDir(final Civ.City c, final int local) {
        final float vx, vz;
        switch (local) {
            case 1 -> { vx = c.cos; vz = c.sin; }
            case 3 -> { vx = -c.cos; vz = -c.sin; }
            case 2 -> { vx = -c.sin; vz = c.cos; }
            default -> { vx = c.sin; vz = -c.cos; }
        }
        if (Math.abs(vx) > Math.abs(vz))
            return vx > 0f ? Mat.EAST : Mat.WEST;
        return vz > 0f ? Mat.SOUTH : Mat.NORTH;
    }

    /** A hip roof of stairs over a house: each layer one step in from the edge below. */
    private static void roof(final Civ.City c, final Spot o, final int x, final int z, final int y0, final Mat.Sink sink) {
        final int ka = Math.min(o.fa, o.fw - 1 - o.fa), kb = Math.min(o.fb, o.fd - 1 - o.fb);
        final int k = Math.min(ka, kb);
        final int ridge = (Math.min(o.fw, o.fd) - 1) / 2;
        final int y = y0 + 1 + k;
        if (k == ridge) {
            sink.set(x, y, z, o.roof == Mat.DARK_OAK_STAIRS || o.roof == Mat.SPRUCE_STAIRS ? Mat.DARK_OAK_SLAB : Mat.STONE_BRICK_SLAB);
            return;
        }
        // stairs face the way up the slope (towards the ridge); the nearest edge sets the slope
        final int dir;
        if (ka <= kb)
            dir = o.fa == ka ? 1 : 3; // near the -u edge: up towards +u
        else
            dir = o.fb == kb ? 2 : 0;
        sink.set(x, y, z, Mat.facing(o.roof, worldDir(c, dir)));
        if (o.decay > 0.6f && Noise.hash3(o.seed, x, y, z) % 7 == 0)
            sink.set(x, y, z, Mat.AIR);
    }

    private static int wallMat(final Spot o, final int x, final int y, final int z) {
        final float r = h01(o.seed, x, y, z);
        if (o.wall == Mat.STONE_BRICKS || o.frame == Mat.STONE_BRICKS && o.district == HOUSES && o.wall != Mat.OAK && o.wall != Mat.SPRUCE)
            return r < 0.2f ? Mat.CRACKED : r < 0.35f ? Mat.MOSSY : Mat.STONE_BRICKS;
        if (r < 0.03f * (1f + o.decay * 3f))
            return Mat.MOSSY_COBBLE;
        return o.wall;
    }
}
