package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

/**
 * Villages in the abandoned cities, and only there: people have moved into the houses and flats round one street block,
 * patched them with whatever they found (boards of five kinds of wood, cobble, wool, hay, old doors), roofed over the
 * broken tops, dug fields into the asphalt and the empty lots, put up stalls and a watchtower on the square, and closed
 * the streets with heaps of junk. Nothing is straight, nothing matches. A house that is lived in has beds, a workplace,
 * a light and its people; the rest are only boarded up. A village covers three by three street blocks round its square
 * (see {@link PublicPlan}).
 */
final class VillagePlan {

    private static float h01(final int seed, final int x, final int y, final int z) {
        return CityPlan.h01(seed, x, y, z);
    }

    /** Whatever was at hand. */
    private static int scrap(final float r) {
        return PublicPlan.pick(r, Mat.OAK, Mat.SPRUCE, Mat.BIRCH, Mat.OAK, Mat.JUNGLE, Mat.ACACIA, Mat.SPRUCE, Mat.DARK_OAK, Mat.COBBLE, Mat.OAK, Mat.MOSSY_COBBLE, Mat.SPRUCE);
    }

    private static int scrapSlab(final float r) {
        return PublicPlan.pick(r, Mat.OAK_SLAB, Mat.SPRUCE_SLAB, Mat.BIRCH_SLAB, Mat.JUNGLE_SLAB, Mat.OAK_SLAB, Mat.COBBLE_SLAB, Mat.DARK_OAK_SLAB, Mat.SPRUCE_SLAB);
    }

    private static int wool(final float r) {
        return PublicPlan.pick(r, Mat.WHITE_WOOL, Mat.RED_WOOL, Mat.YELLOW_WOOL, Mat.BLUE_WOOL, Mat.GREEN_WOOL, Mat.BROWN_WOOL);
    }

    /** The workplaces of the thirteen trades. */
    static final int[] WORK = {Mat.COMPOSTER, Mat.LECTERN, Mat.CARTOGRAPHY, Mat.FLETCHING, Mat.SMITHING, Mat.STONECUTTER, Mat.SMOKER, Mat.BLAST_FURNACE,
        Mat.BREWING_STAND, Mat.LOOM, Mat.GRINDSTONE, Mat.CAULDRON, Mat.BARREL};

    /** Builds column (x, z) of the street blocks round a village's square; the square itself is {@link #square}. */
    static void build(final Civ.City c, final int x, final int z, final CityPlan.Spot o, final Mat.Sink sink) {
        switch (o.kind) {
            case 1 -> street(c, x, z, o, sink);
            case 2 -> pavement(c, x, z, o, sink);
            case 3 -> {
                if (o.lot)
                    garden(c, x, z, o, sink);
                else if (o.yard)
                    yard(c, x, z, o, sink);
            }
            default -> building(c, x, z, o, sink);
        }
    }

    // ------------------------------------------------------------------ streets

    private static void street(final Civ.City c, final int x, final int z, final CityPlan.Spot o, final Mat.Sink sink) {
        CityPlan.street(c, x, z, o, false, sink);
        final int G = CityPlan.floorY(c), s = o.village.seed;
        final boolean alongV = o.a < o.swa, alongU = o.b < o.swb;
        // trodden earth where they walk
        if (fbm(sub(s, 3), x, 0f, z, 0f, 7, 2, 0.5f) > 0.3f) {
            sink.set(x, G, z, h01(s, x, 1, z) < 0.6f ? Mat.DIRT_PATH : Mat.COARSE_DIRT);
            sink.set(x, G + 1, z, Mat.AIR);
        }
        if (alongU && alongV)
            return; // crossings stay clear
        final int across = alongV ? o.a : o.b, wide = alongV ? o.swa : o.swb, along = alongV ? o.b - o.swb : o.a - o.swa, len = alongV ? c.pv - o.swb : c.pu - o.swa;
        final int row = alongV ? o.bv - o.village.bv : o.bu - o.village.bu; // -1, 0 or 1
        final int line = alongV ? 100 + o.bu - o.village.bu : 200 + o.bv - o.village.bv;
        // the ways in are closed with junk, but for a gap
        final int out = row < 0 ? along : row > 0 ? len - 1 - along : 99;
        if (out < 3) {
            final int gap = 1 + (int) (h01(s, line, 2, row) * (wide - 4));
            final boolean way = across >= gap && across < gap + 3;
            final float n = fbm(sub(s, 4), x, 0f, z, 0f, 4, 1, 0.5f);
            if (!way) {
                final int h = out == 1 ? 2 + (n > 0f ? 1 : 0) : n > 0.05f ? 1 + (n > 0.4f ? 1 : 0) : 0;
                for (int y = 1; y <= h; y++)
                    sink.set(x, G + y, z, junk(h01(s, x, 5 + y, z)));
                if (h == 2 && h01(s, x, 9, z) < 0.5f)
                    sink.set(x, G + 3, z, Mat.join(h01(s, x, 10, z) < 0.6f ? Mat.OAK_FENCE : Mat.COBBLE_WALL));
            } else if (out == 1 && (across == gap || across == gap + 2)) // a gatepost with a light, and a beam over the gap
                for (int y = 1; y <= 4; y++)
                    sink.set(x, G + y, z, y == 4 ? Mat.form(Mat.LANTERN, 1) : Mat.OAK_FENCE);
            return;
        }
        // on one side of each stretch of twelve: a field in the asphalt, a stall, a fire, or a stack of something
        final int n = along / 12, i = along % 12 - 1;
        final float what = h01(s, line * 8 + n, 11, row);
        final boolean flip = h01(s, line * 8 + n, 12, row) < 0.5f;
        final int j = flip ? wide - 1 - across : across;
        if ((n + 1) * 12 > len || i < 0 || i > 9 || j > 5)
            return;
        if (what < 0.36f) {
            field(sink, s, x, G, z, i, j, 10, 6, PublicPlan.pick(h01(s, line * 8 + n, 13, row), Mat.WHEAT, Mat.CARROTS, Mat.POTATOES, Mat.BEETROOTS, Mat.WHEAT));
        } else if (what < 0.52f) {
            if (i >= 2 && i <= 7 && j >= 1 && j <= 4)
                stall(sink, s, x, G, z, i - 2, j - 1, h01(s, line * 8 + n, 14, row), CityPlan.worldDir(c, alongV ? flip ? 3 : 1 : flip ? 0 : 2));
        } else if (what < 0.62f) {
            final int e = Math.max(Math.abs(i - 5), Math.abs(j - 2));
            if (e == 0) {
                sink.set(x, G, z, Mat.HAY);
                sink.set(x, G + 1, z, Mat.form(Mat.CAMPFIRE, 1));
            } else {
                sink.set(x, G, z, Mat.COBBLE);
                sink.set(x, G + 1, z, e == 2 && h01(s, x, 15, z) < 0.45f ? Mat.log(Mat.OAK_LOG, h01(s, x, 16, z) < 0.5f ? 1 : 2) : Mat.AIR);
            }
        } else if (what < 0.74f && i >= 1 && i <= 6 && j >= 1 && j <= 3) {
            // firewood, hay, junk
            final float r = h01(s, line * 8 + n, 17, row);
            final int h = 1 + (int) (3f * h01(s, i, 18, line * 8 + n + 50 * j));
            for (int y = 1; y <= Math.min(h, 4 - Math.abs(j - 2)); y++)
                sink.set(x, G + y, z, r < 0.45f ? Mat.log(y % 2 == 0 ? Mat.OAK_LOG : Mat.SPRUCE_LOG, CityPlan.worldDir(c, alongV ? 1 : 0)) : r < 0.75f ? Mat.HAY : junk(h01(s, x, 19 + y, z)));
        }
    }

    /** No barrels: each one would count as a fisherman's workplace. */
    private static int junk(final float r) {
        return PublicPlan.pick(r, Mat.COBBLE, Mat.OAK, Mat.SPRUCE_LOG, Mat.CRAFTING, Mat.HAY, Mat.MOSSY_COBBLE, Mat.SPRUCE, Mat.OAK_LOG, Mat.BRICKS, Mat.LIGHT_GRAY_CONCRETE, Mat.JUNGLE, Mat.CRACKED, Mat.BROWN_WOOL);
    }

    /** A small field, {@code w} by {@code d}, edged with whatever was there, a ditch of water along its middle. */
    private static void field(final Mat.Sink sink, final int s, final int x, final int G, final int z, final int i, final int j, final int w, final int d, final int crop) {
        if (i == 0 || j == 0 || i == w - 1 || j == d - 1) {
            final float r = h01(s, x, 30, z);
            sink.set(x, G, z, r < 0.5f ? Mat.COARSE_DIRT : Mat.DIRT);
            sink.set(x, G + 1, z, r < 0.2f ? Mat.AIR : r < 0.45f ? scrapSlab(r * 4f) : r < 0.6f ? Mat.COBBLE_SLAB : r < 0.9f ? Mat.join(Mat.OAK_FENCE) : Mat.COMPOSTER);
            return;
        }
        if (j == d / 2 && i % 4 == 2) {
            sink.set(x, G - 1, z, Mat.DIRT);
            sink.set(x, G, z, Mat.WATER);
            sink.set(x, G + 1, z, Mat.AIR);
            return;
        }
        sink.set(x, G - 1, z, Mat.DIRT);
        sink.set(x, G, z, Mat.FARMLAND);
        sink.set(x, G + 1, z, h01(s, x, 31, z) < 0.12f ? Mat.AIR : Mat.facing(crop, 1 + (int) (3f * h01(s, x, 32, z))));
    }

    /** A stall six wide and four deep: crooked posts, a counter, a cloth over it. {@code front}: the way it faces. */
    private static void stall(final Mat.Sink sink, final int s, final int x, final int G, final int z, final int i, final int j, final float r, final int front) {
        final boolean post = (i == 0 || i == 5) && (j == 0 || j == 3);
        for (int y = 1; y <= 4; y++)
            sink.set(x, G + y, z, Mat.AIR);
        if (post)
            for (int y = 1; y <= 3; y++)
                sink.set(x, G + y, z, y == 1 && h01(s, x, 33, z) < 0.4f ? Mat.COBBLE_WALL : Mat.SPRUCE_FENCE);
        else if (j == 3 && i > 0 && i < 5) {
            if (i == 2)
                sink.set(x, G + 1, z, Mat.facing(WORK[(int) (r * WORK.length) % WORK.length], front));
            else {
                sink.set(x, G + 1, z, i == 4 ? Mat.HAY : Mat.form(scrapSlab(h01(s, x, 34, z)), 1));
                if (i == 1 && r > 0.3f)
                    sink.set(x, G + 2, z, r > 0.7f ? Mat.PUMPKIN : r > 0.5f ? Mat.MELON : Mat.FLOWER_POT);
            }
        }
        // the cloth, torn, mended with boards
        final float t = h01(s, x, 35, z);
        if (t > 0.07f)
            sink.set(x, G + 4, z, t > 0.88f ? scrap(t * 8f % 1f) : (i & 1) == 0 ? wool(r * 5f % 1f) : Mat.WHITE_WOOL);
        if (i == 2 && j == 1 && t > 0.07f)
            sink.set(x, G + 3, z, Mat.LANTERN);
    }

    private static void pavement(final Civ.City c, final int x, final int z, final CityPlan.Spot o, final Mat.Sink sink) {
        final int G = CityPlan.floorY(c), s = o.village.seed;
        final float n = h01(s, x, 40, z);
        sink.set(x, G, z, n < 0.12f ? Mat.MOSS : n < 0.3f ? Mat.CRACKED : n < 0.4f ? Mat.DIRT_PATH : n < 0.45f ? scrap(n * 20f % 1f) : Mat.SMOOTH_STONE);
        // lights on poles, no two alike
        final int i = Math.floorDiv(o.a, 13), j = Math.floorDiv(o.b, 13);
        if (o.a % 13 == 3 && o.b % 13 == 4 || o.a % 13 == 9 && o.b == o.swb + 1) {
            final int h = 2 + (int) (3f * h01(s, i + 9 * o.bu, 41, j + 9 * o.bv));
            for (int y = 1; y <= h; y++)
                sink.set(x, G + y, z, y == 1 && n < 0.5f ? Mat.COBBLE_WALL : n < 0.5f ? Mat.OAK_FENCE : Mat.SPRUCE_FENCE);
            sink.set(x, G + h + 1, z, n < 0.55f ? Mat.TORCH : Mat.form(Mat.LANTERN, 1));
        } else if (n > 0.985f)
            sink.set(x, G + 1, z, junk(h01(s, x, 42, z)));
    }

    // ------------------------------------------------------------------ gardens and yards

    /** An empty lot, dug over. */
    private static void garden(final Civ.City c, final int x, final int z, final CityPlan.Spot o, final Mat.Sink sink) {
        final int G = CityPlan.floorY(c);
        final int i = o.fa - 1, j = o.fb - 1, w = o.fw - 2, d = o.fd - 2;
        if (i < 0 || j < 0 || i >= w || j >= d || w < 5 || d < 5)
            return;
        // beds of seven rows with paths of boards between them
        final int bed = j / 7;
        if (j % 7 == 6 || (bed + 1) * 7 - 1 > d) {
            if (h01(o.seed, x, 1, z) < 0.6f)
                sink.set(x, G, z, h01(o.seed, x, 2, z) < 0.4f ? scrap(h01(o.seed, x, 3, z)) : Mat.DIRT_PATH);
            return;
        }
        field(sink, o.seed, x, G, z, i, j % 7, w, 6, PublicPlan.pick(h01(o.seed, bed, 4, 0), Mat.WHEAT, Mat.POTATOES, Mat.CARROTS, Mat.BEETROOTS));
    }

    /** True for the buildings people live in. */
    static boolean lived(final CityPlan.Spot o) {
        return !o.collapsed && o.fw >= 7 && o.fd >= 7 && o.h >= 8 && h01(o.seed, 50, 0, 0) < 0.42f;
    }

    /** The ground round a house: a porch of odds and ends over the door, stacks along the walls. */
    private static void yard(final Civ.City c, final int x, final int z, final CityPlan.Spot o, final Mat.Sink sink) {
        final int G = CityPlan.floorY(c), s = o.seed;
        final int q = o.front == 2 ? -o.fb : o.fb - o.fd + 1, i = o.fa - o.fw / 2;
        if (q > 0 && Math.abs(i) <= 3 && lived(o)) {
            final int far = o.district == CityPlan.HOUSES ? 2 : 1;
            if (q > far) {
                if (Math.abs(i) <= 1)
                    sink.set(x, G, z, h01(s, x, 51, z) < 0.5f ? Mat.DIRT_PATH : Mat.COBBLE);
                return;
            }
            sink.set(x, G, z, scrap(h01(s, x, 52, z)));
            if (h01(s, x, 53, z) > 0.1f)
                sink.set(x, G + 3, z, h01(s, x, 54, z) < 0.15f ? wool(h01(s, x, 55, z)) : scrapSlab(h01(s, x, 56, z)));
            if (q == far && Math.abs(i) == 3)
                for (int y = 1; y <= 2; y++)
                    sink.set(x, G + y, z, i < 0 ? Mat.OAK_FENCE : Mat.SPRUCE_FENCE);
            else if (q == 1 && Math.abs(i) == 2 && h01(s, i, 57, 0) < 0.6f)
                sink.set(x, G + 1, z, h01(s, i, 58, 0) < 0.5f ? Mat.CRAFTING : Mat.FLOWER_POT);
            return;
        }
        final int da = o.fa < 0 ? -o.fa : o.fa - o.fw + 1, db = o.fb < 0 ? -o.fb : o.fb - o.fd + 1;
        if (Math.max(da, db) == 1 && q <= 0) { // along the walls
            final float r = h01(s, x, 59, z);
            if (r < 0.07f)
                for (int y = 1; y <= 1 + (int) (r * 28f); y++)
                    sink.set(x, G + y, z, r < 0.03f ? Mat.HAY : Mat.log(Mat.SPRUCE_LOG, CityPlan.worldDir(c, 1)));
            else if (r < 0.11f)
                sink.set(x, G + 1, z, junk(r * 97f % 1f));
        } else if (h01(s, x, 60, z) < 0.06f)
            sink.set(x, G, z, Mat.DIRT_PATH);
    }

    // ------------------------------------------------------------------ the houses

    private static final ThreadLocal<int[]> COLUMN = ThreadLocal.withInitial(() -> new int[640]);

    /** The abandoned building as it is, then what its people did to it. */
    private static void building(final Civ.City c, final int x, final int z, final CityPlan.Spot o, final Mat.Sink sink) {
        final int G = CityPlan.floorY(c), s = o.seed;
        if (o.collapsed) {
            CityPlan.building(c, x, z, o, sink);
            return;
        }
        final int[] col = COLUMN.get();
        java.util.Arrays.fill(col, -1);
        CityPlan.building(c, x, z, o, (bx, y, bz, code) -> {
            if (y >= G && y - G < col.length - 2)
                col[y - G] = code;
        });
        final boolean lived = lived(o);
        final int top = o.top, fh = o.floorH, floors = !lived ? 0 : Math.min(o.district == CityPlan.HOUSES ? 2 : 3, Math.max(1, CityPlan.lowest(o) / fh));
        final boolean ea = o.fa == 0 || o.fa == o.fw - 1, eb = o.fb == 0 || o.fb == o.fd - 1, wall = ea || eb;
        final float mend = lived ? 0.93f : 0.5f;
        // nobody carries boards up twelve flights of stairs
        final int reach = o.district == CityPlan.HOUSES ? 99 : lived ? (floors + 1) * fh : 2 * fh;
        if (wall) {
            final int along = eb ? o.fa : o.fb;
            final boolean frontWall = o.front == 2 ? o.fb == 0 : o.fb == o.fd - 1;
            final boolean way = frontWall && !ea && Math.abs(o.fa - o.fw / 2) <= (o.district == HOUSES ? 0 : 1);
            for (int y = 1; y <= Math.min(top, reach); y++) {
                final float r = h01(s, x, 200 + y, z), k = h01(s, along / 2, 201 + y / fh, eb ? o.fb : o.fa + 99);
                if (way && y <= 2)
                    continue;
                if (col[y] == Mat.AIR) {
                    if (r < mend) // each window boarded with something of its own, a board or two of another kind among them
                        col[y] = r < 0.12f ? scrap(r * 8f) : k < 0.14f ? wool(k * 7f) : k < 0.3f ? Mat.join(Mat.PANE) : scrap(k);
                } else if (r < (lived ? 0.1f : 0.03f))
                    col[y] = scrap(r * 97f % 1f);
            }
            if (way && lived) {
                final double[] d = {o.fw / 2 + 0.5, o.front == 2 ? 0.5 : o.fd - 0.5};
                final boolean door = x == CityPlan.worldX(c, o, (float) d[0], (float) d[1]) && z == CityPlan.worldZ(c, o, (float) d[0], (float) d[1]);
                final int kind = Mat.facing(h01(s, 61, 0, 0) < 0.5f ? Mat.OAK_DOOR : Mat.SPRUCE_DOOR, CityPlan.worldDir(c, o.front == 2 ? 2 : 0));
                col[1] = door ? kind : scrap(h01(s, x, 62, z));
                col[2] = door ? Mat.form(kind, 1) : scrap(h01(s, x, 63, z));
            }
        } else {
            for (int k = 1; k <= floors; k++) // floors to stand on, and one overhead
                if (k * fh <= o.h && (col[k * fh] == Mat.AIR || col[k * fh] < 0))
                    col[k * fh] = scrap(h01(s, x, 210 + k, z));
            if (lived)
                for (int k = 0; k < floors; k++)
                    furnish(c, x, z, o, k, col);
        }
        // a roof over what was open to the sky
        if (o.district == HOUSES) {
            final int k = Math.min(Math.min(o.fa, o.fw - 1 - o.fa), Math.min(o.fb, o.fd - 1 - o.fb)), y = o.h + 1 + k;
            final float r = h01(s, x, 220, z);
            if (col[y] == Mat.AIR && r < mend || r < (lived ? 0.2f : 0.06f))
                col[y] = r * 31f % 1f < 0.2f ? Mat.HAY : r * 31f % 1f < 0.35f ? wool(r * 71f % 1f) : r * 31f % 1f < 0.7f ? scrap(r * 53f % 1f) : scrapSlab(r * 53f % 1f);
        } else if (lived && top < o.h && top <= (floors + 3) * fh) {
            final float r = h01(s, x, 221, z), patch = h01(s, o.fa / 3, 222, o.fb / 3);
            if (r > 0.08f)
                col[top + 1] = patch < 0.25f ? wool(patch * 4f) : r < 0.5f ? scrapSlab(patch) : scrap(patch);
        }
        for (int y = 0; y < col.length; y++)
            if (col[y] >= 0)
                sink.set(x, G + y, z, col[y]);
    }

    private static final int HOUSES = CityPlan.HOUSES;

    /** Beds, a workplace, a chest, a light and the people of one storey. */
    private static void furnish(final Civ.City c, final int x, final int z, final CityPlan.Spot o, final int k, final int[] col) {
        final int s = o.seed, base = k * o.floorH;
        final int here = Mat.id(Math.max(0, col[base + 1]));
        // the ladder and the pillar it hangs on stay
        final int px = CityPlan.worldX(c, o, 3.5f, 3.5f), pz = CityPlan.worldZ(c, o, 3.5f, 3.5f);
        if (x == px && (z == pz || z == pz + 1)) {
            if (here == Mat.CHEST || here == Mat.BARREL)
                col[base + 1] = Mat.AIR;
            return;
        }
        if (here == Mat.COBWEB)
            col[base + 1] = Mat.AIR;
        for (int y = 2; y < o.floorH; y++)
            if (col[base + y] > 0 && Mat.id(col[base + y]) != Mat.COBWEB)
                return;
            else
                col[base + y] = -1;
        final boolean low = o.front == 2; // the back wall is on the +v side
        final int back = CityPlan.worldDir(c, low ? 2 : 0), front = back + 2 & 3;
        final float bb = low ? o.fd - 2.5f : 2.5f, fb = low ? 1.5f : o.fd - 1.5f;
        // two beds on each floor with their heads to the back wall
        for (int q = 0; q < 2; q++) {
            final float a = q == 0 ? o.fw - 1.5f : 1.5f;
            final int fx = CityPlan.worldX(c, o, a, bb), fz = CityPlan.worldZ(c, o, a, bb), hx = fx + PublicPlan.DX[back], hz = fz + PublicPlan.DZ[back];
            final boolean foot = x == fx && z == fz, head = x == hx && z == hz;
            if ((foot || head) && inside(c, o, fx, fz) && inside(c, o, hx, hz) && !(px == fx && (pz == fz || pz + 1 == fz)) && !(px == hx && (pz == hz || pz + 1 == hz))) {
                final int bed = Mat.facing(PublicPlan.pick(h01(s, k, 70, q), Mat.WHITE_BED, Mat.RED_BED, Mat.BROWN_BED), back);
                col[base + 1] = head ? Mat.form(bed, 1) : bed;
                return;
            }
        }
        final int side = o.fd / 2;
        if (on(c, x, z, o, 1.5f, fb))
            col[base + 1] = k == 0 ? Mat.facing(WORK[(int) (h01(s, 71, 0, 0) * WORK.length)], back) : Mat.CRAFTING;
        else if (on(c, x, z, o, o.fw - 1.5f, fb))
            col[base + 1] = Mat.loot(Mat.CHEST, back, k == 0 ? Mat.LOOT_VILLAGE : CityPlan.table(o));
        else if (on(c, x, z, o, o.fw - 1.5f, side + 0.5f))
            col[base + 1] = k == 0 || h01(s, k, 73, 0) < 0.5f ? Mat.VILLAGER : Mat.AIR;
        else if (k == 0 && on(c, x, z, o, o.fw - 2.5f, side + 0.5f))
            col[base + 1] = h01(s, 74, 0, 0) < 0.3f ? Mat.CHILD : Mat.AIR;
        else if (on(c, x, z, o, o.fw / 2f, side + 0.5f)) {
            col[base + o.floorH - 1] = Mat.LANTERN;
            if (here == Mat.CHEST || here == Mat.BARREL)
                col[base + 1] = Mat.AIR;
        } else if (Math.abs(o.fa - o.fw / 2) <= 1 && Math.abs(o.fb - side) <= 1 && here == Mat.AIR && h01(s, k, 75, 0) < 0.6f)
            col[base + 1] = PublicPlan.pick(h01(s, k, 76, 0), Mat.RED_CARPET, Mat.BROWN_CARPET, Mat.WHITE_CARPET);
        // front is only needed to turn things to the street
        else if (on(c, x, z, o, 2.5f, fb) && h01(s, k, 77, 0) < 0.5f)
            col[base + 1] = Mat.facing(Mat.FURNACE, front == back ? front : back);
    }

    private static boolean on(final Civ.City c, final int x, final int z, final CityPlan.Spot o, final float a, final float b) {
        return x == CityPlan.worldX(c, o, a, b) && z == CityPlan.worldZ(c, o, a, b);
    }

    /** True if block (x, z) lies within the walls of the building. */
    private static boolean inside(final Civ.City c, final CityPlan.Spot o, final int x, final int z) {
        final int a = (int) Math.floor(c.u(x + 0.5, z + 0.5)) - o.ou, b = (int) Math.floor(c.v(x + 0.5, z + 0.5)) - o.ov;
        return a > 0 && b > 0 && a < o.fw - 1 && b < o.fd - 1;
    }

    // ------------------------------------------------------------------ the square

    /** The middle of a village: a bell, a well, a fire, stalls, a pen, and a watchtower of old beams. */
    static void square(final PublicPlan.P p) {
        final int W = p.W, D = p.D, m = W / 2, n = D / 2;
        final float g = p.r(1);
        p.set(0, fbm(sub(p.seed, 5), p.x, 0f, p.z, 0f, 12, 2, 0.5f) > 0.3f ? Mat.GRASS : g < 0.45f ? Mat.DIRT_PATH : g < 0.65f ? Mat.COARSE_DIRT : g < 0.8f ? Mat.GRAVEL : g < 0.9f ? Mat.COBBLE : Mat.GRAY_CONCRETE);
        // the bell under its crooked roof
        final int ba = p.a - m, bb = p.b - n, be = Math.max(Math.abs(ba), Math.abs(bb));
        if (be <= 2) {
            p.set(0, g < 0.6f ? Mat.COBBLE : scrap(g));
            if (p.at(m, n)) {
                p.set(1, Mat.COBBLE);
                p.set(2, p.face(Mat.BELL, 0));
            }
            if (Math.abs(ba) == 2 && Math.abs(bb) == 2)
                for (int y = 1; y <= 4; y++)
                    p.set(y, ba < 0 ? Mat.SPRUCE_FENCE : y < 3 ? Mat.OAK_LOG : Mat.OAK_FENCE);
            if (p.r(2) > 0.08f)
                p.set(5 + (be == 0 ? 1 : 0), be == 1 ? scrap(p.r(3)) : scrapSlab(p.r(3)));
            return;
        }
        // the well
        final int wa = p.a - m + 9, wb = p.b - n, we = Math.max(Math.abs(wa), Math.abs(wb));
        if (we <= 1) {
            if (we == 1) {
                for (int y = -3; y <= 1; y++)
                    p.set(y, p.r(4 + y + 3) < 0.4f ? Mat.MOSSY_COBBLE : Mat.COBBLE);
                if (Math.abs(wa) == 1 && Math.abs(wb) == 1)
                    for (int y = 2; y <= 3; y++)
                        p.set(y, Mat.OAK_FENCE);
            } else {
                p.set(-3, Mat.COBBLE);
                for (int y = -2; y <= 0; y++)
                    p.set(y, Mat.WATER);
            }
            p.set(4, we == 0 ? scrap(p.r(9)) : scrapSlab(p.r(9)));
            return;
        }
        // the fire they sit round
        final int fa = p.a - m - 9, fb = p.b - n, fe = Math.max(Math.abs(fa), Math.abs(fb));
        if (fe <= 3) {
            p.set(0, fe == 0 ? Mat.HAY : fe == 1 ? Mat.COBBLE : g < 0.5f ? Mat.GRAVEL : Mat.COARSE_DIRT);
            if (fe == 0)
                p.set(1, Mat.form(Mat.CAMPFIRE, 1));
            else if (fe == 3 && (Math.abs(fa) <= 1 || Math.abs(fb) <= 1) && p.r(10) < 0.75f)
                p.set(1, p.r(11) < 0.3f ? p.face(Mat.OAK_STAIRS, fb == -3 ? 0 : fb == 3 ? 2 : fa == 3 ? 1 : 3) : Mat.log(Mat.SPRUCE_LOG, p.dir(Math.abs(fb) == 3 ? 1 : 0)));
            return;
        }
        // stalls along the back
        final int k = (p.a - 2) / 8, i = (p.a - 2) % 8;
        if (p.a >= 2 && p.b >= D - 5 && p.b < D - 1 && i < 6 && k * 8 + 8 < W) {
            stall(p.sink, p.seed + k, p.x, p.G, p.z, i, p.b - (D - 5), p.pick(80, k, 0), p.dir(0));
            return;
        }
        // the pen
        if (p.rect(1, 1, 9, 7)) {
            p.set(0, g < 0.6f ? Mat.GRASS : Mat.COARSE_DIRT);
            if (p.a == 1 || p.a == 9 || p.b == 1 || p.b == 7) {
                p.set(1, p.r(12) < 0.25f ? Mat.join(Mat.COBBLE_WALL) : Mat.join(p.r(12) < 0.6f ? Mat.OAK_FENCE : Mat.SPRUCE_FENCE));
                if (p.at(1, 1) || p.at(9, 7))
                    p.set(2, Mat.TORCH);
            } else if (p.at(3, 5) || p.at(4, 5))
                p.set(1, Mat.HAY);
            else if (p.at(3, 3) || p.at(7, 4))
                p.set(1, Mat.SHEEP);
            else if (p.at(5, 3) || p.at(6, 5) || p.at(7, 2))
                p.set(1, Mat.CHICKEN);
            return;
        }
        // the watchtower
        final int ta = p.a - (W - 8), tb = p.b - 2;
        if (ta >= -1 && ta <= 5 && tb >= -1 && tb <= 5) {
            final boolean post = (ta == 0 || ta == 4) && (tb == 0 || tb == 4), rim = ta == -1 || ta == 5 || tb == -1 || tb == 5;
            final int h = 9;
            if (post)
                for (int y = 1; y <= h + 3; y++)
                    p.set(y, y > h ? Mat.SPRUCE_FENCE : p.pick(81, ta + tb, y / 3) < 0.5f ? Mat.OAK_LOG : p.pick(82, ta, y / 4) < 0.5f ? Mat.SPRUCE_LOG : Mat.DARK_OAK_LOG);
            final boolean ladder = p.beside(p.W - 8, 2, 3);
            if (ladder)
                for (int y = 1; y <= h; y++)
                    p.set(y, p.face(Mat.LADDER, 3));
            else if (!post && p.r(13) > 0.05f)
                p.set(h, scrap(p.r(14)));
            if (rim && !ladder && p.r(15) > 0.12f)
                p.set(h + 1, Mat.join(p.r(16) < 0.5f ? Mat.OAK_FENCE : Mat.SPRUCE_FENCE));
            if (!rim && !post && (y4(ta) || y4(tb)) && p.pick(83, ta, tb) < 0.7f) // braces
                p.set(4 + (ta + tb) % 2, Mat.log(Mat.SPRUCE_LOG, p.dir(tb == 0 || tb == 4 ? 1 : 0)));
            if (p.r(17) > 0.1f)
                p.set(h + 4, rim ? scrapSlab(p.r(18)) : p.r(18) < 0.25f ? Mat.HAY : scrap(p.r(18)));
            if (p.at(p.W - 6, 4))
                p.set(h + 3, Mat.LANTERN);
            if (p.at(p.W - 5, 5))
                p.set(h + 1, Mat.loot(Mat.CHEST, p.dir(0), Mat.LOOT_VILLAGE));
            return;
        }
        if (p.at(m + 5, n + 4) || W > 40 && p.at(m - 5, n - 4))
            p.set(1, Mat.GOLEM);
        else if (p.at(m - 4, n + 5) || p.at(m + 4, n - 5))
            p.set(1, Mat.VILLAGER);
        else if (p.at(m + 6, n - 4) || p.at(m - 6, n + 3))
            p.set(1, Mat.CAT);
        else if (p.a % 11 == 5 && p.b % 9 == 4) {
            for (int y = 1; y <= 3; y++)
                p.set(y, Mat.OAK_FENCE);
            p.set(4, p.r(19) < 0.5f ? Mat.TORCH : Mat.form(Mat.LANTERN, 1));
        } else if (p.r(20) < 0.012f)
            p.set(1, junk(p.r(21)));
    }

    private static boolean y4(final int i) {
        return i == 0 || i == 4;
    }

    private VillagePlan() {}
}
