package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.noise.Noise;

/**
 * The layout of an abandoned city, as a pure function of the city and the block position, so every chunk builds its
 * own part with no stored structure. A rotated street grid (streets 10 wide, avenues 16) divides the city into blocks;
 * districts ring the centre: towers downtown (skyscrapers of glass and concrete, 60 to 250 blocks tall), apartment
 * blocks around them, then large houses with yards. Everything is decayed: tops broken off, floors fallen in, windows
 * smashed, walls cracked and mossy, whole buildings collapsed to rubble, streets cracked and overgrown, vines and
 * leaves on the walls, parks gone wild.
 */
final class CityPlan {

    static final int PU = 60, PV = 44, STREET = 10, AVENUE = 16;
    static final int PARK = 0, HOUSES = 1, APARTMENTS = 2, TOWERS = 3, RUBBLE = 4;

    /** What a column of the city holds. Mutable; reused. */
    static final class Spot {
        /** 0 outside, 1 street, 2 sidewalk, 3 open lot or park, 4 building. */
        int kind;
        boolean avenue, centreLine;
        // building
        int district, h, floorH, wall, frame, glass, roof, floorMat, seed;
        int fa, fb, fw, fd; // position in the footprint and its size
        float decay;
        boolean collapsed, cut;
        /** Local axis pointing out of the street-facing side (0 -u, 1 +u, 2 -v, 3 +v). */
        int front;
    }

    /** The city's ground block (the surface is the top of this block; the terrain height is one above it). */
    static int floorY(final Civ.City c) {
        return c.ground - 1;
    }

    private static float h01(final int seed, final int x, final int y, final int z) {
        return (Noise.hash3(seed, x, y, z) >>> 8) * 0x1.0p-24f;
    }

    /** Where (x, z) falls in the city's plan. */
    static void spot(final Civ.City c, final int x, final int z, final Spot o) {
        o.kind = 0;
        final float dx = x - c.x, dz = z - c.z;
        final float d = (float) Math.sqrt(dx * dx + dz * dz);
        final float t = d / c.r + 0.1f * fbm(sub(c.seed, 1), x, 0f, z, 0f, 384, 2, 0.5f);
        if (t > 0.9f)
            return;
        // local, rotated coordinates; integer so every block lands in exactly one cell
        final int u = (int) Math.floor(dx * c.cos + dz * c.sin) + 4096 * PU, v = (int) Math.floor(-dx * c.sin + dz * c.cos) + 4096 * PV;
        final int bu = Math.floorDiv(u, PU), bv = Math.floorDiv(v, PV);
        final int a = u - bu * PU, b = v - bv * PV;
        final int swa = Math.floorMod(bu + c.seed, 4) == 0 ? AVENUE : STREET, swb = Math.floorMod(bv + (c.seed >> 4), 5) == 0 ? AVENUE : STREET;
        if (a < swa || b < swb) {
            o.kind = 1;
            o.avenue = a < swa && swa == AVENUE || b < swb && swb == AVENUE;
            o.centreLine = a < swa && swa == AVENUE && (a == swa / 2) && Math.floorMod(v, 8) < 4
                || b < swb && swb == AVENUE && (b == swb / 2) && Math.floorMod(u, 8) < 4;
            return;
        }
        final int la = a - swa, lb = b - swb, bw = PU - swa, bd = PV - swb;
        if (la < 2 || lb < 2 || la >= bw - 2 || lb >= bd - 2) {
            o.kind = 2;
            return;
        }
        final int ia = la - 2, ib = lb - 2, iw = bw - 4, id = bd - 4;
        // district from the block's distance to the centre
        final float bcu = bu * PU + swa + bw * 0.5f - 4096 * PU, bcv = bv * PV + swb + bd * 0.5f - 4096 * PV;
        final float bt = (float) Math.hypot(bcu, bcv) / c.r + 0.15f * (h01(c.seed, bu, 7, bv) - 0.5f);
        final float pick = h01(c.seed, bu, 8, bv);
        int district;
        if (pick < 0.05f)
            district = PARK;
        else if (bt < 0.3f)
            district = TOWERS;
        else if (bt < 0.6f)
            district = APARTMENTS;
        else
            district = HOUSES;
        if (district == PARK) {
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
                nu = 3;
                nv = 2;
                setback = 3;
            }
        }
        final int lu = Math.min(nu - 1, ia * nu / iw), lv = Math.min(nv - 1, ib * nv / id);
        final int a0 = lu * iw / nu, a1 = (lu + 1) * iw / nu, b0 = lv * id / nv, b1 = (lv + 1) * id / nv;
        final int seed = Noise.hash3(c.seed, bu * 8 + lu, 11, bv * 8 + lv);
        final float r0 = h01(seed, 1, 0, 0), r1 = h01(seed, 2, 0, 0), r2 = h01(seed, 3, 0, 0), r3 = h01(seed, 4, 0, 0);
        // some lots stand empty (overgrown)
        if (r3 < (district == HOUSES ? 0.12f : 0.06f)) {
            o.kind = 3;
            return;
        }
        // houses sit back from the street with yards; others fill their lots
        int sb = setback;
        if (district == HOUSES)
            sb += (int) (r2 * 2f);
        final int fa0 = a0 + sb, fa1 = a1 - sb, fb0 = b0 + sb, fb1 = b1 - sb;
        if (ia < fa0 || ia >= fa1 || ib < fb0 || ib >= fb1) {
            o.kind = 3;
            return;
        }
        o.kind = 4;
        o.district = district;
        o.seed = seed;
        o.fa = ia - fa0;
        o.fb = ib - fb0;
        o.fw = fa1 - fa0;
        o.fd = fb1 - fb0;
        o.front = lv == 0 ? 2 : 3;
        o.decay = 0.25f + 0.6f * r1;
        o.collapsed = r0 < (district == TOWERS ? 0.10f : 0.14f);
        o.cut = r2 < 0.5f && district != HOUSES;
        switch (district) {
            case TOWERS -> {
                final float central = 1f - smoothstep(0f, 0.3f, bt);
                o.floorH = 5;
                o.h = o.floorH * (12 + (int) ((10 + 36 * central) * r1));
                o.frame = pick(r2, Mat.LIGHT_GRAY_CONCRETE, Mat.WHITE_CONCRETE, Mat.GRAY_CONCRETE, Mat.POLISHED_ANDESITE);
                o.glass = pick(r0 * 7f % 1f, Mat.GLASS_CYAN, Mat.GLASS_GRAY, Mat.GLASS_BLACK, Mat.GLASS);
                o.wall = o.frame;
                o.floorMat = Mat.SMOOTH_STONE;
            }
            case APARTMENTS -> {
                o.floorH = 4;
                o.h = o.floorH * (4 + (int) (9 * r1));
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
        switch (o.kind) {
            case 0 -> {
            }
            case 1 -> street(c, x, z, o, sink);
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
            }
            default -> building(c, x, z, o, sink);
        }
    }

    private static void street(final Civ.City c, final int x, final int z, final Spot o, final Mat.Sink sink) {
        final int G = floorY(c), s = c.seed;
        final float crack = fbm(sub(s, 5), x, 0f, z, 0f, 24, 2, 0.5f);
        final float green = fbm(sub(s, 6), x, 0f, z, 0f, 64, 3, 0.5f) + 0.35f * (h01(s, x, 4, z) - 0.5f);
        int m;
        if (green > 0.38f)
            m = h01(s, x, 5, z) < 0.5f ? Mat.GRASS : Mat.MOSS;
        else if (green > 0.28f)
            m = Mat.COARSE_DIRT;
        else if (crack > 0.45f)
            m = h01(s, x, 6, z) < 0.5f ? Mat.GRAVEL : Mat.COBBLE;
        else if (o.centreLine)
            m = Mat.WHITE_CONCRETE;
        else
            m = o.avenue ? Mat.BLACK_CONCRETE : Mat.GRAY_CONCRETE;
        if (m != Mat.WHITE_CONCRETE && h01(s, x, 7, z) < 0.06f)
            m = Mat.ANDESITE;
        sink.set(x, G, z, m);
        if ((m == Mat.GRASS || m == Mat.MOSS) && h01(s, x, 8, z) < 0.45f)
            sink.set(x, G + 1, z, h01(s, x, 9, z) < 0.8f ? Mat.SHORT_GRASS : Mat.FERN);
        else if (m != Mat.GRASS && h01(s, x, 10, z) < 0.04f)
            sink.set(x, G + 1, z, Mat.MOSS_CARPET);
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
            if (nb.kind != 4 || nb.collapsed)
                continue;
            final boolean wall = nb.fa == 0 || nb.fb == 0 || nb.fa == nb.fw - 1 || nb.fb == nb.fd - 1;
            if (!wall)
                continue;
            final int top = Math.min(nb.h, 6 + (int) (h01(c.seed, x, 11, z) * nb.h));
            for (int y = 1; y <= top; y++)
                if (h01(c.seed, x, floorY(c) + y, z * 31 + dir) < 0.85f)
                    sink.set(x, floorY(c) + y, z, Mat.facing(Mat.VINE, dir));
            return;
        }
    }

    private static void building(final Civ.City c, final int x, final int z, final Spot o, final Mat.Sink sink) {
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
            if (perim && h01(s, x, 2, z) < 0.5f) // stumps of the walls
                for (int y = hgt + 1; y <= hgt + 1 + (int) (h01(s, x, 3, z) * 5f); y++)
                    sink.set(x, G + y, z, wallMat(o, x, G + y, z));
            return;
        }
        // broken tops: the upper floors gone, the break ragged
        int top = o.h;
        if (o.cut) {
            final float depth = o.h * (0.2f + 0.45f * h01(s, 5, 0, 0));
            top = o.h - (int) (depth * (0.55f + 0.45f * fbm(sub(s, 9), x, 0f, z, 0f, 10, 2, 0.5f)));
            top = Math.max(o.floorH, top);
        }
        // position along the wall (for window rhythm) and the street door
        final int along = edgeB ? o.fa : o.fb;
        final boolean frontWall = o.front == 2 ? o.fb == 0 : o.fb == o.fd - 1;
        final boolean door = frontWall && !corner && Math.abs(o.fa - o.fw / 2) <= (o.district == HOUSES ? 0 : 1);
        for (int y = 1; y <= top; y++) {
            final int fy = y % o.floorH;
            final int Y = G + y;
            int m;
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
                    final boolean window = (fy == 2 || fy == 3 && o.floorH > 3) && !corner && along % 3 != 0 && y > 0;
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

    /** A hip roof of stairs over a house: each layer one step in from the edge below. */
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
