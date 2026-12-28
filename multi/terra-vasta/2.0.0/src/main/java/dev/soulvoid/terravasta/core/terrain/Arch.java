package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.terrain.CityPlan.Spot;

/**
 * The buildings of the cities and towns, each made up on the spot from its own seed: how much of its lot it takes, its
 * ground plan (I, L, T, U, a cross, two halves side by side, or round a court), how high each of its wings stands, the
 * rhythm and form of its windows, what its ground floor, walls, trim and roof are made of, balconies, shops, awnings and
 * chimneys. The kind of city ({@link CityStyle}) only sets what it chooses from.
 * <p>
 * A building is a union of rectangles, each with its height. The street lies at q = 0, p runs along it. Everything else
 * follows from the height at a column and at the eight columns round it: a wall stands wherever a neighbour is lower.
 */
final class Arch {

    static final String[] SHAPES = {"I", "L", "T", "U", "cross", "halves", "court"};
    static final int I = 0, L = 1, T = 2, U = 3, CROSS = 4, HALVES = 5, COURT = 6;

    /** Most wings a building can have. */
    static final int MAX = 8;

    /** Roofs: none, from all sides, ridge along the street or away from it, one slope up from the street. */
    static final int FLAT = 0, HIP = 1, ALONG_P = 2, ALONG_Q = 3, SHED = 4;
    /** How steep: one up for each block, two up, one for every two, steep and then flat, steep and then easier. */
    static final int EASY = 0, STEEP = 1, LOW = 2, MANSARD = 3, GAMBREL = 4;

    /** Stairs, full block and slab of each roof. */
    private static final int[][] ROOFS = {
        {Mat.DARK_OAK_STAIRS, Mat.DARK_OAK, Mat.DARK_OAK_SLAB}, {Mat.SPRUCE_STAIRS, Mat.SPRUCE, Mat.SPRUCE_SLAB}, {Mat.BRICK_STAIRS, Mat.BRICKS, Mat.BRICK_SLAB},
        {Mat.STONE_BRICK_STAIRS, Mat.STONE_BRICKS, Mat.STONE_BRICK_SLAB}, {Mat.DEEPSLATE_STAIRS, Mat.DEEPSLATE_TILES, Mat.DEEPSLATE_SLAB},
        {Mat.PRISMARINE_STAIRS, Mat.DARK_PRISMARINE, Mat.PRISMARINE_SLAB}, {Mat.COPPER_STAIRS, Mat.OXIDIZED_COPPER, Mat.COPPER_SLAB},
        {Mat.MUD_BRICK_STAIRS, Mat.MUD_BRICKS, Mat.MUD_BRICK_SLAB}, {Mat.COBBLE_STAIRS, Mat.COBBLE, Mat.COBBLE_SLAB}, {Mat.OAK_STAIRS, Mat.OAK, Mat.OAK_SLAB},
    };
    private static final int DARK = 0, SPRUCE = 1, BRICK = 2, STONE = 3, SLATE = 4, TEAL = 5, COPPER = 6, MUD = 7;
    private static final int[][] ROOF_OF = {
        /* american */ {DARK, SPRUCE, BRICK, STONE, SLATE, DARK, 9},
        /* european */ {BRICK, BRICK, BRICK, SLATE, SLATE, STONE, COPPER, DARK},
        /* mediterranean */ {BRICK, BRICK, MUD},
        /* eastern */ {SPRUCE, DARK, STONE, SLATE, COPPER, 9},
        /* asian */ {SLATE, SLATE, TEAL, DARK, SLATE},
    };

    /** Walls of houses, of flats, and of the glass towers' frames. */
    private static final int[][] HOUSE_WALLS = {
        {Mat.OAK, Mat.SPRUCE, Mat.BRICKS, Mat.WHITE_TERRACOTTA, Mat.STONE_BRICKS, Mat.BIRCH, Mat.WHITE_CONCRETE, Mat.LIGHT_GRAY_TERRACOTTA, Mat.POLISHED_DIORITE, Mat.TUFF_BRICKS,
            Mat.YELLOW_TERRACOTTA, Mat.DARK_OAK, Mat.RED_TERRACOTTA, Mat.CALCITE},
        {Mat.WHITE_TERRACOTTA, Mat.YELLOW_TERRACOTTA, Mat.CALCITE, Mat.PINK_TERRACOTTA, Mat.SMOOTH_SANDSTONE, Mat.LIGHT_BLUE_TERRACOTTA, Mat.BRICKS, Mat.ORANGE_TERRACOTTA,
            Mat.TUFF_BRICKS, Mat.GREEN_TERRACOTTA, Mat.WHITE_CONCRETE, Mat.STONE_BRICKS},
        {Mat.SMOOTH_SANDSTONE, Mat.WHITE_TERRACOTTA, Mat.CALCITE, Mat.SANDSTONE, Mat.MUD_BRICKS, Mat.PACKED_MUD, Mat.ORANGE_TERRACOTTA, Mat.RED_SANDSTONE, Mat.WHITE_CONCRETE,
            Mat.TERRACOTTA, Mat.YELLOW_TERRACOTTA},
        {Mat.SPRUCE, Mat.DARK_OAK, Mat.OAK, Mat.BRICKS, Mat.GREEN_TERRACOTTA, Mat.LIGHT_BLUE_TERRACOTTA, Mat.CALCITE, Mat.STONE_BRICKS, Mat.MANGROVE},
        {Mat.CALCITE, Mat.WHITE_TERRACOTTA, Mat.OAK, Mat.BIRCH, Mat.WHITE_CONCRETE, Mat.SPRUCE, Mat.LIGHT_GRAY_TERRACOTTA, Mat.MUD_BRICKS},
    };
    private static final int[][] FLAT_WALLS = {
        {Mat.BRICKS, Mat.TERRACOTTA, Mat.WHITE_TERRACOTTA, Mat.LIGHT_GRAY_TERRACOTTA, Mat.STONE_BRICKS, Mat.CYAN_TERRACOTTA, Mat.BROWN_TERRACOTTA, Mat.TUFF_BRICKS, Mat.RED_TERRACOTTA,
            Mat.LIGHT_GRAY_CONCRETE, Mat.POLISHED_GRANITE, Mat.SMOOTH_SANDSTONE, Mat.MUD_BRICKS},
        {Mat.WHITE_TERRACOTTA, Mat.YELLOW_TERRACOTTA, Mat.CALCITE, Mat.PINK_TERRACOTTA, Mat.SMOOTH_SANDSTONE, Mat.LIGHT_BLUE_TERRACOTTA, Mat.BRICKS, Mat.ORANGE_TERRACOTTA,
            Mat.GREEN_TERRACOTTA, Mat.POLISHED_DIORITE, Mat.LIGHT_GRAY_TERRACOTTA},
        {Mat.SMOOTH_SANDSTONE, Mat.WHITE_TERRACOTTA, Mat.CALCITE, Mat.SANDSTONE, Mat.ORANGE_TERRACOTTA, Mat.WHITE_CONCRETE, Mat.PINK_TERRACOTTA, Mat.YELLOW_TERRACOTTA, Mat.RED_SANDSTONE},
        {Mat.LIGHT_GRAY_CONCRETE, Mat.WHITE_CONCRETE, Mat.POLISHED_ANDESITE, Mat.WHITE_TERRACOTTA, Mat.SMOOTH_SANDSTONE, Mat.YELLOW_TERRACOTTA, Mat.LIGHT_GRAY_TERRACOTTA, Mat.POLISHED_DIORITE},
        {Mat.LIGHT_GRAY_CONCRETE, Mat.WHITE_TERRACOTTA, Mat.CYAN_TERRACOTTA, Mat.PINK_TERRACOTTA, Mat.WHITE_CONCRETE, Mat.LIGHT_GRAY_TERRACOTTA, Mat.BROWN_TERRACOTTA, Mat.WHITE_TILES,
            Mat.GREEN_TERRACOTTA},
    };
    private static final int[] FRAMES = {Mat.LIGHT_GRAY_CONCRETE, Mat.WHITE_CONCRETE, Mat.GRAY_CONCRETE, Mat.POLISHED_ANDESITE, Mat.BRICKS, Mat.SMOOTH_SANDSTONE, Mat.BLACKSTONE,
        Mat.CYAN_TERRACOTTA, Mat.QUARTZ, Mat.TUFF_BRICKS, Mat.BLACK_CONCRETE, Mat.POLISHED_DIORITE, Mat.POLISHED_GRANITE, Mat.DEEPSLATE_BRICKS, Mat.BROWN_TERRACOTTA};
    private static final int[] TOWER_GLASS = {Mat.GLASS_CYAN, Mat.GLASS_GRAY, Mat.GLASS_BLACK, Mat.GLASS, Mat.GLASS_BLUE, Mat.GLASS_LIGHT_BLUE, Mat.GLASS_GREEN, Mat.GLASS_BROWN};
    private static final int[] TRIMS = {Mat.STONE_BRICKS, Mat.POLISHED_ANDESITE, Mat.CUT_SANDSTONE, Mat.QUARTZ, Mat.SMOOTH_STONE, Mat.POLISHED_DIORITE, Mat.BRICKS, Mat.GRAY_CONCRETE,
        Mat.POLISHED_DEEPSLATE, Mat.TUFF_BRICKS};
    private static final int[] SIGNS = {Mat.RED_CONCRETE, Mat.YELLOW_CONCRETE, Mat.BLUE_CONCRETE, Mat.GREEN_CONCRETE, Mat.ORANGE_CONCRETE, Mat.LIGHT_BLUE_CONCRETE};
    private static final int[] WOOLS = {Mat.RED_WOOL, Mat.GREEN_WOOL, Mat.BLUE_WOOL, Mat.YELLOW_WOOL, Mat.BROWN_WOOL};

    /** A random number of the building's own. */
    private static float r(final Spot o, final int k) {
        return CityPlan.h01(o.seed, k, 60, 0);
    }

    private static int pick(final float r, final int... of) {
        return of[Math.min(of.length - 1, (int) (r * of.length))];
    }

    static boolean wood(final int mat) {
        return mat == Mat.OAK || mat == Mat.SPRUCE || mat == Mat.DARK_OAK || mat == Mat.BIRCH || mat == Mat.MANGROVE;
    }

    // ------------------------------------------------------------------ the design

    /** Makes up the building on the lot {@code o} describes, and how high it stands at the column {@code o} is for. */
    static void design(final Spot o, final boolean town, final float bt) {
        final boolean street = o.front >= 2;
        o.pw = street ? o.fw : o.fd;
        o.pd = street ? o.fd : o.fw;
        o.p = street ? o.fa : o.fb;
        o.q = switch (o.front) {
            case 0 -> o.fa;
            case 1 -> o.fw - 1 - o.fa;
            case 2 -> o.fb;
            default -> o.fd - 1 - o.fb;
        };
        look(o, town, bt);
        o.wings = 0;
        o.shape = I;
        if (o.tight)
            row(o);
        else if (o.district == CityPlan.TOWERS)
            tower(o);
        else {
            final boolean house = o.district == CityPlan.HOUSES;
            final int m = house ? o.pw >= 8 && o.pd >= 8 ? 1 : 0 : o.pw >= 14 && o.pd >= 11 ? 1 : 0;
            final int aw = o.pw - 2 * m, ad = o.pd - 2 * m;
            final int w = size(aw, house ? 0.74f : 0.66f, r(o, 1), house ? 7 : 9), d = size(ad, house ? 0.74f : 0.72f, r(o, 2), house ? 7 : 9);
            plan(o, m + Math.round((aw - w) * r(o, 3)), m + Math.round((ad - d) * r(o, 4) * 0.5f), w, d, o.h, shape(o, w, d, r(o, 5)), house ? 8 : 14, true);
        }
        o.core = 0;
        for (int i = 1; i < o.wings; i++)
            if (o.wh[i] > o.wh[o.core])
                o.core = i;
        o.h = o.wh[o.core];
        // the door opens in the wing nearest to the street
        int f = 0;
        for (int i = 1; i < o.wings; i++)
            if (o.q0[i] < o.q0[f])
                f = i;
        o.doorP = (o.p0[f] + o.p1[f]) / 2;
        o.doorQ = o.q0[f];
        o.tall = height(o, o.p, o.q);
    }

    private static int size(final int room, final float least, final float r, final int min) {
        return Math.min(room, Math.max(min, Math.round(room * (least + (1f - least) * r))));
    }

    private static int shape(final Spot o, final int w, final int d, final float r) {
        if (w < 10 || d < 9)
            return I;
        if (w >= 22 && d >= 22 && r < 0.3f)
            return COURT;
        return r < 0.22f ? I : r < 0.46f ? L : r < 0.64f ? T : r < 0.8f ? w >= 14 ? U : L : r < 0.9f ? CROSS : HALVES;
    }

    private static void add(final Spot o, final int p0, final int p1, final int q0, final int q1, final int h, final int roof) {
        final int i = o.wings++;
        o.p0[i] = Math.max(0, p0);
        o.p1[i] = Math.min(o.pw, p1);
        o.q0[i] = Math.max(0, q0);
        o.q1[i] = Math.min(o.pd, q1);
        o.wh[i] = h;
        o.wr[i] = roof;
    }

    /** One of a closed row: it fills its lot from wall to wall; some step down at the back. */
    private static void row(final Spot o) {
        final int form = o.slope == MANSARD ? ALONG_P : o.roofForm;
        if (o.pd >= 11 && o.h > o.floorH && r(o, 6) < 0.35f) {
            final int cut = Math.max(6, Math.round(o.pd * (0.55f + 0.2f * r(o, 7))));
            o.shape = L;
            add(o, 0, o.pw, 0, cut, o.h, form);
            if (r(o, 8) < 0.5f)
                add(o, 0, Math.max(5, o.pw / 2 + 1), cut - 1, o.pd, o.h - o.floorH * (1 + (int) (r(o, 9) * Math.min(3, o.h / o.floorH - 1))), FLAT);
            else
                add(o, o.pw - Math.max(5, o.pw / 2 + 1), o.pw, cut - 1, o.pd, o.h - o.floorH, FLAT);
        } else
            add(o, 0, o.pw, 0, o.pd, o.h, form);
    }

    /** Lays a ground plan out in the w x d blocks from (p, q). */
    private static void plan(final Spot o, final int p, final int q, final int w, final int d, final int h, final int shape, final int deep, final boolean lower) {
        o.shape = shape;
        final int form = o.roofForm;
        final boolean gable = form == ALONG_P || form == ALONG_Q;
        final int main = gable ? ALONG_P : form, side = gable ? ALONG_Q : form;
        if (shape == I) {
            add(o, p, p + w, q, q + d, h, gable ? w == d ? form : w > d ? ALONG_P : ALONG_Q : form);
            return;
        }
        if (shape == COURT) {
            final int t = 6 + (int) (3f * r(o, 10));
            add(o, p, p + w, q, q + t, h, main);
            add(o, p, p + w, q + d - t, q + d, h, main);
            add(o, p, p + t, q + t / 2, q + d - t / 2, h, side);
            add(o, p + w - t, p + w, q + t / 2, q + d - t / 2, h, side);
            return;
        }
        // how much lower the wings are than the main house
        final int floors = h / o.floorH, less = !lower || floors < 2 || r(o, 11) < 0.45f ? 0 : 1 + (int) (r(o, 12) * Math.min(6, floors - 1)), hw = h - less * o.floorH;
        final boolean flip = r(o, 13) < 0.45f, mirror = r(o, 14) < 0.5f; // the main house at the back; the wing at the other end
        if (shape == HALVES) {
            final int t = Math.max(5, Math.round(d * 0.66f)), a = Math.max(5, Math.min(w - 5, Math.round(w * (0.42f + 0.16f * r(o, 15)))));
            add(o, p, p + a + 1, flip ? q + d - t : q, flip ? q + d : q + t, mirror ? hw : h, side);
            add(o, p + a, p + w, flip ? q : q + d - t, flip ? q + t : q + d, mirror ? h : hw, side);
            return;
        }
        final int t1 = Math.min(d - 3, Math.max(5, Math.min(deep, Math.round(d * (0.42f + 0.2f * r(o, 16))))));
        final int t2 = Math.max(5, Math.min(gable ? t1 : deep, Math.round(w * (shape == U ? 0.3f : 0.34f + 0.2f * r(o, 17)))));
        if (shape == CROSS) {
            final int qc = q + (d - t1) / 2, pc = p + (w - t2) / 2;
            add(o, p, p + w, qc, qc + t1, h, main);
            add(o, pc, pc + t2, q, q + d, hw, side);
            return;
        }
        // the wings reach in as far as the ridge of the main house, so that the roofs run into each other
        final int from = flip ? q : q + t1 / 2, to = flip ? q + d - t1 / 2 : q + d;
        add(o, p, p + w, flip ? q + d - t1 : q, flip ? q + d : q + t1, h, main);
        if (shape == T) {
            final int at = p + Math.round((w - t2) * (0.3f + 0.4f * r(o, 18)));
            add(o, at, at + t2, from, to, hw, side);
            return;
        }
        if (shape == U || mirror)
            add(o, p + w - t2, p + w, from, to, hw, side);
        if (shape == U || !mirror)
            add(o, p, p + t2, from, to, hw, side);
    }

    /** High-rises: a shaft on a broad base, one that steps back as it rises, two side by side, or wings of different height. */
    private static void tower(final Spot o) {
        final int m = o.pw >= 14 && o.pd >= 14 ? 1 : 0, aw = o.pw - 2 * m, ad = o.pd - 2 * m, F = o.floorH, floors = o.h / F;
        final float kind = r(o, 20);
        final int w = size(aw, 0.62f, r(o, 1), 9), d = size(ad, 0.62f, r(o, 2), 9), p = m + Math.round((aw - w) * r(o, 3)), q = m + Math.round((ad - d) * r(o, 4));
        if (kind < 0.3f && w >= 13 && d >= 13) { // steps
            final int n = 2 + (int) (2.99f * r(o, 21));
            int in = 0, from = 0;
            for (int i = 0; i < n; i++) {
                final int up = i == n - 1 ? floors : Math.max(from + 1, Math.round(floors * (0.3f + 0.65f * (i + r(o, 22 + i)) / n)));
                add(o, p + in, p + w - in, q + in, q + d - in, up * F, FLAT);
                from = up;
                final int next = in + 1 + (int) (2.6f * r(o, 26 + i));
                if (Math.min(w, d) - 2 * next >= 7)
                    in = next;
            }
            return;
        }
        if (kind < 0.62f && aw >= 13 && ad >= 13) { // on a base that fills the lot
            final int base = F * (1 + (int) (4f * r(o, 21)));
            final boolean twins = aw >= 24 && r(o, 22) < 0.45f;
            final int under = shape(o, aw, ad, r(o, 5));
            plan(o, m, m, aw, ad, base, twins ? I : under == COURT ? T : under, 16, false); // whatever stands on it has a base under it
            if (twins) {
                final int t = Math.min(16, (aw - 5) / 2 - 1), td = Math.min(ad - 2, 16), lower = (int) (r(o, 23) * floors * 0.4f);
                add(o, m + 1, m + 1 + t, m + 1, m + 1 + td, o.h, FLAT);
                add(o, m + aw - 1 - t, m + aw - 1, m + ad - 1 - td, m + ad - 1, Math.max(base + F, o.h - lower * F), FLAT);
                return;
            }
            final int sw = size(aw - 2, 0.5f, r(o, 24), 9), sd = size(ad - 2, 0.5f, r(o, 25), 9);
            add(o, m + 1 + (aw - 2 - sw) / 2, m + 1 + (aw - 2 - sw) / 2 + sw, m + 1 + (ad - 2 - sd) / 2, m + 1 + (ad - 2 - sd) / 2 + sd, o.h, FLAT);
            return;
        }
        plan(o, p, q, w, d, o.h, shape(o, w, d, r(o, 5)), 16, false);
        for (int i = 1; i < o.wings; i++) // its wings end at different heights
            o.wh[i] = F * Math.max(2, Math.round(floors * (0.45f + 0.55f * r(o, 30 + i))));
    }

    /** Height, windows, materials and extras. */
    private static void look(final Spot o, final boolean town, final float bt) {
        final boolean house = o.district == CityPlan.HOUSES, tower = o.district == CityPlan.TOWERS, flats = !house && !tower;
        final int style = o.style;
        final float a = r(o, 40), b = r(o, 41), c = r(o, 42), e = r(o, 43);
        o.floorH = tower ? pick(r(o, 44), 4, 5, 5, 6) : flats && r(o, 44) < 0.2f && !town ? 5 : 4;
        final int floors;
        if (tower) {
            final float central = 1f - smoothstep(0f, 0.29f, bt);
            floors = (int) ((60 + (50 + 180 * central) * a * (0.6f + 0.4f * b)) / o.floorH);
        } else if (house)
            floors = town || a < 0.88f ? style == CityStyle.EASTERN ? 1 + (int) (1.35f * a) : 1 + (int) (1.7f * a + 0.2f) : 3;
        else if (town)
            floors = 2 + (int) (2.99f * a);
        else
            floors = switch (style) {
                case CityStyle.EUROPEAN -> o.old ? 2 + (int) (3.4f * a) : 4 + (int) (3.6f * a);
                case CityStyle.MEDITERRANEAN -> o.old ? 1 + (int) (3.6f * a) : 3 + (int) (6f * a);
                case CityStyle.EASTERN -> o.old ? 5 + (int) (5f * a) : a < 0.4f ? 4 + (int) (6f * a) : a < 0.8f ? 8 + (int) (5f * a) : 13 + (int) (20f * (a - 0.8f));
                case CityStyle.ASIAN -> 3 + (int) (12f * a);
                default -> 3 + (int) (11f * a);
            };
        o.h = floors * o.floorH;

        o.wall = tower ? pick(b, FRAMES) : pick(b, house ? HOUSE_WALLS[style] : FLAT_WALLS[style]);
        o.trim = wood(o.wall) ? pick(c, Mat.DARK_OAK, Mat.STRIPPED_SPRUCE_LOG, Mat.SPRUCE, Mat.WHITE_CONCRETE, Mat.BIRCH) : pick(c, TRIMS);
        o.frame = o.trim;
        o.glass = tower ? pick(e, TOWER_GLASS) : e < 0.7f ? Mat.GLASS : pick(e * 9f % 1f, Mat.GLASS_GRAY, Mat.GLASS_LIGHT_BLUE, Mat.GLASS_BROWN);
        o.floorMat = tower || flats && !o.old ? pick(r(o, 45), Mat.SMOOTH_STONE, Mat.SMOOTH_STONE, Mat.POLISHED_ANDESITE, Mat.LIGHT_GRAY_CONCRETE) : pick(r(o, 45), Mat.SPRUCE, Mat.OAK, Mat.DARK_OAK, Mat.BIRCH);
        // another wall above or below a certain floor
        final float two = r(o, 46);
        o.wall2 = two < (house ? 0.3f : 0.24f) ? pick(r(o, 47), house ? HOUSE_WALLS[style] : tower ? FRAMES : FLAT_WALLS[style]) : o.wall;
        o.change = o.floorH * (1 + (int) (r(o, 48) * Math.min(3, floors)));
        // what it stands on
        final float base = r(o, 49);
        o.base = pick(r(o, 50), Mat.STONE_BRICKS, Mat.COBBLE, Mat.POLISHED_ANDESITE, Mat.CUT_SANDSTONE, Mat.BRICKS, Mat.TUFF_BRICKS, Mat.DEEPSLATE_BRICKS);
        o.baseH = base < 0.4f ? 0 : base < 0.75f ? 1 : tower || flats ? o.floorH : 1;
        // timber framing, joints between panels, corners, bands and pillars
        final boolean framed = style == CityStyle.EUROPEAN && o.old && r(o, 51) < 0.5f || style == CityStyle.ASIAN && house && r(o, 51) < 0.8f || house && style < 2 && r(o, 51) < 0.12f;
        o.timber = framed ? pick(r(o, 52), Mat.DARK_OAK_LOG, Mat.SPRUCE_LOG, Mat.DARK_OAK_LOG, Mat.OAK_LOG) : 0;
        if (framed) {
            o.wall = pick(b, Mat.WHITE_TERRACOTTA, Mat.CALCITE, Mat.YELLOW_TERRACOTTA, Mat.WHITE_CONCRETE, Mat.SMOOTH_SANDSTONE);
            o.wall2 = two < 0.3f ? pick(two * 3.3f, Mat.BRICKS, Mat.STONE_BRICKS, Mat.COBBLE) : o.wall;
            o.trim = o.timber == Mat.DARK_OAK_LOG ? Mat.DARK_OAK : Mat.SPRUCE;
        }
        o.band = r(o, 53) < (tower ? 0.55f : flats ? 0.4f : 0.12f);
        o.corners = r(o, 54) < (house ? 0.4f : 0.45f);
        o.pillars = r(o, 55) < (tower ? 0.6f : flats ? 0.25f : 0f);
        // windows: how far apart, how wide, from where to where in a storey
        final int F = o.floorH;
        final float win = r(o, 56);
        if (tower && win < 0.24f) { // bands of glass right round
            o.winP = 0;
            o.winLo = 2;
            o.winHi = F - (r(o, 57) < 0.5f ? 1 : 2) + 1;
            o.pillars = false;
        } else if (tower && win < 0.5f) { // glass from floor to floor
            o.winP = 3 + (int) (5f * r(o, 57));
            o.winW = o.winP - 1;
            o.winLo = 1;
            o.winHi = F - 1;
        } else {
            o.winP = tower ? 2 + (int) (4f * r(o, 57)) : 3 + (int) ((house ? 2.6f : 3.4f) * r(o, 57));
            o.winW = Math.max(1, Math.min(o.winP - (o.winP > 3 || tower ? 1 : 2), 1 + (int) (3f * r(o, 58))));
            o.winLo = tower && r(o, 59) < 0.4f ? 1 : 2;
            o.winHi = house && r(o, 59) < 0.35f ? 2 : F - 1 - (F > 5 ? 1 : 0);
        }
        o.shops = !house && r(o, 61) < (tower ? 0.65f : style == CityStyle.EASTERN && !o.old ? 0.15f : 0.5f);
        o.awning = o.shops && r(o, 62) < 0.4f ? pick(r(o, 63), WOOLS) : 0;
        o.balcony = house ? r(o, 64) < 0.12f && floors > 1 ? 0.3f : 0f : tower ? 0f : r(o, 64) < 0.5f ? 0.25f + 0.7f * r(o, 65) : 0f;
        o.inside = r(o, 66) < 0.4f;
        o.sign = style == CityStyle.ASIAN && flats && r(o, 67) < 0.75f || !house && r(o, 67) < 0.08f ? pick(r(o, 68), SIGNS) : 0;
        o.chimney = house ? r(o, 69) < (style == CityStyle.MEDITERRANEAN || style == CityStyle.ASIAN ? 0.15f : 0.6f) : style == CityStyle.EUROPEAN && r(o, 69) < 0.7f;

        // the roof
        final int[] roof = ROOFS[pick(r(o, 70), ROOF_OF[style])];
        o.roof = roof[0];
        o.roofFull = roof[1];
        o.roofSlab = roof[2];
        final float f = r(o, 71), s = r(o, 72);
        o.slope = EASY;
        if (tower)
            o.roofForm = FLAT;
        else if (o.tight) {
            o.roofForm = o.roofKind == CityStyle.FLAT ? FLAT : o.roofKind == CityStyle.MANSARD ? f < 0.75f ? ALONG_P : FLAT : f < 0.7f && o.pw <= 12 ? ALONG_Q : ALONG_P;
            o.slope = o.roofKind == CityStyle.MANSARD ? MANSARD : o.old && s < 0.75f ? STEEP : EASY;
            if (o.slope == MANSARD && wood(o.roofFull)) { // slate or copper on the big blocks
                final int[] m = ROOFS[r(o, 74) < 0.75f ? SLATE : COPPER];
                o.roof = m[0];
                o.roofFull = m[1];
                o.roofSlab = m[2];
            }
        } else if (flats)
            o.roofForm = floors > 6 ? FLAT : switch (style) {
                case CityStyle.EUROPEAN -> f < 0.35f ? HIP : f < 0.7f ? ALONG_P : FLAT;
                case CityStyle.AMERICAN, CityStyle.EASTERN -> f < (town ? 0.4f : 0.12f) ? HIP : f < (town ? 0.7f : 0.2f) ? ALONG_P : FLAT;
                default -> f < 0.12f ? HIP : FLAT;
            };
        else {
            o.roofForm = switch (style) {
                case CityStyle.MEDITERRANEAN -> f < 0.7f ? FLAT : f < 0.85f ? HIP : ALONG_P;
                case CityStyle.ASIAN -> f < 0.3f ? HIP : f < 0.95f ? s < 0.5f ? ALONG_P : ALONG_Q : FLAT;
                default -> f < 0.3f ? HIP : f < 0.8f ? s < 0.5f ? ALONG_P : ALONG_Q : f < 0.9f ? SHED : FLAT;
            };
            final float t = r(o, 73);
            o.slope = style == CityStyle.MEDITERRANEAN || style == CityStyle.ASIAN ? t < 0.35f ? LOW : EASY
                : t < 0.62f ? EASY : t < 0.75f ? LOW : t < 0.88f ? STEEP : o.roofForm == HIP ? EASY : GAMBREL;
        }
        paint(o, house, tower);
    }

    /** Painted planks: most wooden houses and a good part of the others, some low blocks of flats, gables, shop fronts and the hoods over doors. */
    private static void paint(final Spot o, final boolean house, final boolean tower) {
        final float r = r(o, 80);
        final int first = (int) (r(o, 81) * 16f), second = (int) (r(o, 82) * 16f), wood = (int) (r(o, 83) * 4f);
        o.painted = 0;
        o.paint = Mat.design(first, second, wood, r(o, 84) < 0.45f ? Mat.PLAIN : r(o, 84) < 0.75f ? Mat.FADED : Mat.PAPERED);
        o.accent = Mat.design(second, first, wood, r(o, 85) < 0.5f ? Mat.PLAIN : Mat.PATTERNED);
        final boolean wooden = wood(o.wall);
        if (r < (house ? wooden ? 0.75f : o.timber != 0 ? 0.4f : 0.3f : tower || o.h > 5 * o.floorH ? 0f : 0.15f))
            o.painted = WALLS;
        else if (house && wooden && o.roofForm != FLAT)
            o.painted = GABLES;
        else if (house && r < 0.65f || !house && !tower && o.shops && r < 0.6f)
            o.painted = TRIM;
    }

    /** How much of a building is painted. */
    static final int TRIM = 1, GABLES = 2, WALLS = 3;

    // ------------------------------------------------------------------ geometry

    private static boolean in(final Spot o, final int i, final int p, final int q) {
        return p >= o.p0[i] && p < o.p1[i] && q >= o.q0[i] && q < o.q1[i];
    }

    /** How high the building stands at (p, q); 0 beside it. */
    static int height(final Spot o, final int p, final int q) {
        int h = 0;
        for (int i = 0; i < o.wings; i++)
            if (o.wh[i] > h && in(o, i, p, q))
                h = o.wh[i];
        return h;
    }

    /** The wing that stands highest at (p, q), -1 beside the building. */
    private static int wing(final Spot o, final int p, final int q) {
        int w = -1;
        for (int i = 0; i < o.wings; i++)
            if ((w < 0 || o.wh[i] > o.wh[w]) && in(o, i, p, q))
                w = i;
        return w;
    }

    private static final int[][] LOCAL = {{3, 2, 1, 0}, {1, 2, 3, 0}, {0, 1, 2, 3}, {2, 1, 0, 3}};

    /** The way in the world of a direction of the building's: 0 to the street, 1 along p, 2 away from the street, 3 back along p. */
    private static int dir(final Civ.City c, final Spot o, final int k) {
        return CityPlan.worldDir(c, LOCAL[o.front][k]);
    }

    private static float a(final Spot o, final float p, final float q) {
        return switch (o.front) {
            case 0 -> q;
            case 1 -> o.fw - q;
            default -> p;
        };
    }

    private static float b(final Spot o, final float p, final float q) {
        return switch (o.front) {
            case 2 -> q;
            case 3 -> o.fd - q;
            default -> p;
        };
    }

    /** Whether (x, z) is the one block of the world that stands for the place (p, q): in a turned city several may share it. */
    private static boolean is(final Civ.City c, final Spot o, final int x, final int z, final float p, final float q) {
        return x == CityPlan.worldX(c, o, a(o, p, q), b(o, p, q)) && z == CityPlan.worldZ(c, o, a(o, p, q), b(o, p, q));
    }

    /** The middle of the building's highest part, in its lot. */
    static float[] middle(final Spot o) {
        if (o.wings == 0)
            return new float[] {o.fw / 2f, o.fd / 2f};
        final float p = (o.p0[o.core] + o.p1[o.core]) / 2f, q = (o.q0[o.core] + o.q1[o.core]) / 2f;
        return new float[] {a(o, p, q), b(o, p, q)};
    }

    // ------------------------------------------------------------------ the walls

    /** Which window of its wall a place belongs to, -1 for the wall between them; {@code n} is the length of the wall. */
    private static int window(final Spot o, final int along, final int n) {
        final int s = along - 1, room = n - 2;
        if (s < 0 || s >= room)
            return -1;
        if (o.winP == 0)
            return 0;
        final int P = Math.min(o.winP, Math.max(1, room)), W = Math.min(o.winW, P), count = Math.max(1, room / P), t = s - (room - count * P) / 2;
        if (t < 0 || t >= count * P)
            return -1;
        final int in = t % P - (P - W) / 2;
        return in >= 0 && in < W ? t / P : -1;
    }

    private static boolean pillar(final Spot o, final int along, final int n) {
        final int P = o.winP == 0 ? 6 : o.winP, room = n - 2, count = Math.max(1, room / P), t = along - 1 - (room - count * P) / 2;
        return t >= 0 && t <= count * P && t % P == 0;
    }

    private static boolean loggia(final Spot o, final int side, final int window) {
        return o.balcony > 0f && CityPlan.h01(o.seed, side, 86, window) < o.balcony;
    }

    /** The wall at height y of a side: {@code side} is the way it faces, 0 the street. */
    private static int wall(final Civ.City c, final Spot o, final int x, final int y, final int z, final int along, final int n, final int side, final boolean corner, final int own) {
        final int F = o.floorH, fy = y % F;
        int m = y > o.change ? o.wall2 : o.wall;
        if (o.timber != 0) {
            if (y <= o.baseH)
                return worn(o, x, y, z, o.base);
            return corner || along % 4 == 0 ? o.timber : fy == 0 ? o.trim : o.painted == WALLS ? Mat.paint(Mat.PAINT, o.paint, dir(c, o, side)) : worn(o, x, y, z, m);
        }
        if (o.sign != 0 && side == 0 && along % 10 == 5 && y > F && y < own - 2 && y % 13 > 2)
            return o.sign;
        if (o.shops && side == 0 && y == F && o.painted != 0)
            return Mat.paint(Mat.PAINT, o.accent, dir(c, o, 0));
        if (o.painted == WALLS && y > o.baseH)
            return corner && o.corners || fy == 0 && o.band ? o.trim : Mat.paint(Mat.PAINT, o.paint, dir(c, o, side));
        if (y <= o.baseH)
            m = o.base;
        else if (corner && o.corners || fy == 0 && (o.band || y == own) || o.pillars && pillar(o, along, n))
            m = o.trim;
        return worn(o, x, y, z, m);
    }

    private static int worn(final Spot o, final int x, final int y, final int z, final int mat) {
        final float r = CityPlan.h01(o.seed, x, y, z);
        if (mat == Mat.STONE_BRICKS)
            return r < 0.2f ? Mat.CRACKED : r < 0.35f ? Mat.MOSSY : mat;
        return r < 0.03f * (1f + 2f * o.decay) ? Mat.MOSSY_COBBLE : mat;
    }

    // ------------------------------------------------------------------ blocks

    static void build(final Civ.City c, final int x, final int z, final Spot o, final Mat.Sink sink) {
        final int G = CityPlan.floorY(c), s = o.seed, p = o.p, q = o.q, own = o.tall, F = o.floorH;
        final int e = height(o, p + 1, q), w = height(o, p - 1, q), n = height(o, p, q - 1), i = height(o, p, q + 1);
        final int lowP = Math.min(e, w), lowQ = Math.min(n, i);
        final int low = Math.min(Math.min(lowP, lowQ), Math.min(Math.min(height(o, p + 1, q + 1), height(o, p - 1, q + 1)), Math.min(height(o, p + 1, q - 1), height(o, p - 1, q - 1))));
        final int wing = wing(o, p, q);
        sink.set(x, G, z, wood(o.floorMat) ? o.floorMat : Mat.POLISHED_ANDESITE);
        if (o.collapsed) {
            heap(c, x, z, o, wing, low, sink);
            return;
        }
        int top = own;
        if (o.cut) // the upper floors gone, the break ragged
            top = Math.max(F, Math.min(own, o.h - (int) (CityPlan.broken(o) * (0.55f + 0.45f * fbm(sub(s, 9), x, 0f, z, 0f, 10, 2, 0.5f)))));
        o.top = top;
        // a way up in the highest wing (a pillar with a ladder on its south side), and loot on some floors
        final int k = o.core, sp = o.p0[k] + Math.min(3, (o.p1[k] - o.p0[k] - 1) / 2), sq = o.q0[k] + Math.min(3, (o.q1[k] - o.q0[k] - 1) / 2);
        final boolean pillar = is(c, o, x, z, sp + 0.5f, sq + 0.5f), ladder = is(c, o, x, z - 1, sp + 0.5f, sq + 0.5f);
        final int upTo = (top - 1) / F * F;
        final int chest = low == 0 || pillar || ladder ? -1 : chestAt(c, o, x, z);
        final boolean door = q == o.doorQ && Math.abs(p - o.doorP) <= (o.district == CityPlan.HOUSES ? 0 : 1);
        final boolean stack = o.chimney && in(o, k, p, q) && is(c, o, x, z, o.p1[k] - 0.5f, (o.q0[k] + o.q1[k]) / 2 + 0.5f);
        // the walls that face each way, above whatever stands beside them
        final int sideP = e <= w ? 1 : 3, sideQ = n <= i ? 0 : 2;
        for (int y = 1; y <= top; y++) {
            final int fy = y % F, Y = G + y;
            if ((pillar || ladder) && y <= upTo) {
                sink.set(x, Y, z, pillar ? wood(o.floorMat) ? Mat.OAK_LOG : o.trim : Mat.facing(Mat.LADDER, Mat.SOUTH));
                continue;
            }
            if (chest >= 0 && y <= low && (fy == 1 || fy == 0) && y + 2 <= top) {
                final int floor = y / F, loot = floor % CityPlan.CHESTS == chest ? CityPlan.chestOn(o, floor) : 0;
                if (loot != 0) {
                    sink.set(x, Y, z, fy == 0 ? o.floorMat : loot);
                    continue;
                }
            }
            if (y <= low) { // inside
                final int m = fy != 0 ? CityPlan.h01(s, x, Y, z) < 0.006f * o.decay ? Mat.COBWEB : -1
                    : fbm(sub(s, 10), x, 0f, z, (float) y / F, 9, 2, 0.5f) < o.decay * 0.9f - 0.35f ? Mat.AIR : o.floorMat; // floors, fallen through in places
                if (m >= 0)
                    sink.set(x, Y, z, m);
                continue;
            }
            if (stack) {
                sink.set(x, Y, z, Mat.BRICKS);
                continue;
            }
            final boolean onP = y > lowP, onQ = y > lowQ, corner = onP == onQ;
            final int side = onQ ? sideQ : sideP, along = onQ ? p - o.p0[wing] : q - o.q0[wing], len = onQ ? o.p1[wing] - o.p0[wing] : o.q1[wing] - o.q0[wing];
            if (door && side == 0 && y <= 2) {
                if (o.district == CityPlan.HOUSES && r(o, 87) < 0.55f && is(c, o, x, z, p + 0.5f, q + 0.5f))
                    sink.set(x, Y, z, Mat.form(Mat.facing(r(o, 87) < 0.3f ? Mat.OAK_DOOR : Mat.SPRUCE_DOOR, dir(c, o, 2)), y - 1));
                else
                    sink.set(x, Y, z, Mat.AIR);
                continue;
            }
            final float r = CityPlan.h01(s, x, Y, z);
            final boolean party = o.tight && !onQ; // no windows onto the neighbour's wall
            if (!corner && !party && fy != 0) {
                if (o.shops && side == 0 && y < F) { // glass between pillars
                    if (along % 5 != 0) {
                        sink.set(x, Y, z, r < o.decay * 0.75f ? Mat.AIR : Mat.GLASS);
                        continue;
                    }
                } else if (y > o.baseH || y >= 2 && o.baseH < F) {
                    final int at = window(o, along, len);
                    if (at >= 0 && y > F && loggia(o, side, at)) { // onto a balcony
                        sink.set(x, Y, z, fy == 1 && o.inside ? Mat.join(Mat.IRON_BARS) : Mat.AIR);
                        continue;
                    }
                    if (at >= 0 && fy >= o.winLo && fy <= o.winHi) {
                        sink.set(x, Y, z, r < o.decay * 0.6f ? Mat.AIR : o.glass);
                        continue;
                    }
                }
            }
            sink.set(x, Y, z, r < o.decay * 0.1f && !corner ? Mat.AIR : wall(c, o, x, y, z, along, len, side, corner, own));
        }
        if (top < own) {
            if (CityPlan.h01(s, x, 15, z) < 0.3f) // weeds on the broken top
                sink.set(x, G + top + 1, z, Mat.MOSS_CARPET);
            return;
        }
        final int roof = roof(c, x, z, o, own, sink);
        if (stack) {
            for (int y = own + 1; y <= Math.max(roof, own) + 2; y++)
                sink.set(x, G + y, z, Mat.BRICKS);
            return;
        }
        if (roof >= 0)
            return;
        // flat: a parapet, broken in places; moss, a hut over the stairs, tanks and machines
        if (own > low)
            sink.set(x, G + own + 1, z, o.decay > 0.5f && CityPlan.h01(s, x, 14, z) < 0.35f ? Mat.AIR
                : r(o, 88) < 0.2f ? Mat.join(Mat.IRON_BARS) : r(o, 88) < 0.35f ? Mat.join(Mat.STONE_BRICK_WALL) : o.trim);
        else if (o.district != CityPlan.HOUSES && wing == k && Math.max(Math.abs(p - sp), Math.abs(q - sq - 1)) <= 1 && o.p1[k] - o.p0[k] > 7 && o.q1[k] - o.q0[k] > 8)
            for (int y = 1; y <= 3; y++)
                sink.set(x, G + own + y, z, y == 3 || p != sp || q == sq ? o.trim : Mat.AIR);
        else if (o.district != CityPlan.HOUSES && CityPlan.h01(s, p >> 1, 89, q >> 1) < 0.05f)
            sink.set(x, G + own + 1, z, CityPlan.h01(s, p >> 1, 90, q >> 1) < 0.5f ? Mat.IRON_BLOCK : Mat.SMOOTH_STONE);
        else if (CityPlan.h01(s, x, 12, z) < 0.25f)
            sink.set(x, G + own + 1, z, Mat.MOSS_CARPET);
        if (o.district == CityPlan.TOWERS && wing == k && o.h > 130 && r(o, 91) < 0.6f && is(c, o, x, z, (o.p0[k] + o.p1[k]) / 2 + 0.5f, (o.q0[k] + o.q1[k]) / 2 + 0.5f))
            for (int y = 1; y <= 8 + (int) (14f * r(o, 92)); y++)
                sink.set(x, G + own + y, z, Mat.IRON_BARS);
    }

    /** What is left of a building that has come down: a heap of rubble, highest in the middle of each wing, and stumps of its walls. */
    private static void heap(final Civ.City c, final int x, final int z, final Spot o, final int i, final int low, final Mat.Sink sink) {
        final int G = CityPlan.floorY(c), s = o.seed;
        final float cp = Math.abs((o.p + 0.5f - o.p0[i]) / (o.p1[i] - o.p0[i]) - 0.5f), cq = Math.abs((o.q + 0.5f - o.q0[i]) / (o.q1[i] - o.q0[i]) - 0.5f);
        final int hgt = (int) ((1f - 2f * Math.max(cp, cq)) * Math.min(10, 2 + o.wh[i] / 10) + 2f * CityPlan.h01(s, x, 1, z));
        for (int y = 1; y <= hgt; y++) {
            final float r = CityPlan.h01(s, x, G + y, z);
            sink.set(x, G + y, z, r < 0.25f ? Mat.COBBLE : r < 0.45f ? Mat.GRAVEL : r < 0.6f ? o.wall : r < 0.75f ? Mat.CRACKED : r < 0.88f ? Mat.MOSSY_COBBLE : Mat.ANDESITE);
        }
        // now and then something is left under the rubble
        final int k = o.core;
        if (CityPlan.h01(s, 6, 0, 0) < 0.4f && is(c, o, x, z, 0.5f * (o.p0[k] + o.p1[k]), 0.5f * (o.q0[k] + o.q1[k])))
            sink.set(x, G + 1, z, Mat.loot(Mat.CHEST, Mat.SOUTH, CityPlan.table(o)));
        if (low == 0 && CityPlan.h01(s, x, 2, z) < 0.5f)
            for (int y = hgt + 1; y <= hgt + 1 + (int) (CityPlan.h01(s, x, 3, z) * 5f); y++)
                sink.set(x, G + y, z, worn(o, x, y, z, o.wall));
    }

    private static int chestAt(final Civ.City c, final Spot o, final int x, final int z) {
        final int i = o.core;
        for (int k = 0; k < CityPlan.CHESTS; k++)
            if (is(c, o, x, z, o.p0[i] + 1.2f + (o.p1[i] - o.p0[i] - 2.4f) * CityPlan.h01(o.seed, k, 20, 0), o.q0[i] + 1.2f + (o.q1[i] - o.q0[i] - 2.4f) * CityPlan.h01(o.seed, k, 21, 0)))
                return k;
        return -1;
    }

    // ------------------------------------------------------------------ roofs

    private static int rise(final int slope, final int k) {
        return switch (slope) {
            case STEEP -> 2 * k;
            case LOW -> Math.floorDiv(k, 2);
            case MANSARD -> Math.min(2 * k, 4);
            case GAMBREL -> k < 3 ? 2 * k : 3 + k;
            default -> k;
        };
    }

    /** How far (p, q) lies in from the eaves of wing i, in the low bits, and the way up from there (see {@link #dir}). */
    private static int slope(final Spot o, final int i, final int p, final int q) {
        final int a = p - o.p0[i], b = o.p1[i] - 1 - p, u = q - o.q0[i], v = o.q1[i] - 1 - q;
        final int kp = Math.min(a, b), kq = Math.min(u, v), dp = a <= b ? 1 : 3, dq = u <= v ? 2 : 0;
        return switch (o.wr[i]) {
            case ALONG_P -> kq + 1 << 2 | dq;
            case ALONG_Q -> kp + 1 << 2 | dp;
            case SHED -> u + 1 << 2 | 2;
            default -> kp < kq ? kp + 1 << 2 | dp : kq + 1 << 2 | dq;
        };
    }

    /** The roof over a column that stands {@code own} high: the height of its top, -1 if it is flat. */
    private static int roof(final Civ.City c, final int x, final int z, final Spot o, final int own, final Mat.Sink sink) {
        final int p = o.p, q = o.q, y0 = CityPlan.floorY(c);
        int at = -1, k = 0, up = 0, wing = -1;
        for (int i = 0; i < o.wings; i++) {
            if (o.wh[i] != own || o.wr[i] == FLAT || !in(o, i, p, q))
                continue;
            final int s = slope(o, i, p, q), t = own + 1 + rise(o.wr[i] == SHED ? LOW : o.slope, (s >> 2) - 1);
            if (t > at) {
                at = t;
                k = (s >> 2) - 1;
                up = s & 3;
                wing = i;
            }
        }
        if (wing < 0)
            return -1;
        final int form = o.wr[wing], slope = form == SHED ? LOW : o.slope;
        final int across = form == ALONG_Q ? o.p1[wing] - o.p0[wing] : form == HIP ? Math.min(o.p1[wing] - o.p0[wing], o.q1[wing] - o.q0[wing]) : o.q1[wing] - o.q0[wing];
        // the wall under the end of a gable
        final boolean gable = form == ALONG_P ? p == o.p0[wing] && height(o, p - 1, q) < own || p == o.p1[wing] - 1 && height(o, p + 1, q) < own
            : form == ALONG_Q ? q == o.q0[wing] && height(o, p, q - 1) < own || q == o.q1[wing] - 1 && height(o, p, q + 1) < own
            : form == SHED && (p == o.p0[wing] && height(o, p - 1, q) < own || p == o.p1[wing] - 1 && height(o, p + 1, q) < own || q == o.q1[wing] - 1 && height(o, p, q + 1) < own);
        if (gable) {
            final int side = form == ALONG_P ? p == o.p0[wing] ? 3 : 1 : form == ALONG_Q ? q == o.q0[wing] ? 0 : 2 : p == o.p0[wing] ? 3 : p == o.p1[wing] - 1 ? 1 : 2;
            for (int y = own + 1; y < at; y++)
                sink.set(x, y0 + y, z, y == own + 2 && k >= across / 2 - 1 && !(o.tight && (side & 1) == 1) ? o.glass : o.painted >= GABLES ? Mat.paint(Mat.PAINT, o.paint, dir(c, o, side))
                    : o.timber != 0 && (y - own) % 4 == 0 ? o.trim : worn(o, x, y, z, own > o.change ? o.wall2 : o.wall));
        }
        if (!gable && o.decay > 0.5f && fbm(sub(o.seed, 16), x, 0f, z, 0f, 7, 2, 0.5f) > 0.3f)
            return at; // fallen in
        final int d = dir(c, o, up);
        final boolean ridge = k == (across - 1) / 2 && form != SHED && (across & 1) == 1;
        if (slope == MANSARD) {
            final int m = Math.min(k, 2);
            for (int y = Math.max(1, 2 * m); y <= 2 * m + 1; y++)
                sink.set(x, y0 + own + y, z, k == 1 && y == 2 && !gable && (form == ALONG_P ? p : q) % 4 == 2 ? Mat.GLASS : o.roofFull);
            return own + 2 * m + 1;
        }
        if (slope == LOW)
            sink.set(x, y0 + at, z, (k & 1) == 0 ? o.roofSlab : Mat.form(o.roofSlab, 1));
        else if (slope == STEEP || slope == GAMBREL && k < 3) {
            sink.set(x, y0 + at, z, o.roofFull);
            sink.set(x, y0 + at + 1, z, ridge ? o.roofSlab : Mat.facing(o.roof, d));
            return at + 1;
        } else
            sink.set(x, y0 + at, z, ridge ? o.roofSlab : Mat.facing(o.roof, d));
        return at;
    }

    // ------------------------------------------------------------------ beside the walls

    /** What sticks out over the column just beside the building: eaves, the hood over the door, awnings, signs and balconies. */
    static void beside(final Civ.City c, final int x, final int z, final Spot o, final Mat.Sink sink) {
        if (o.collapsed)
            return;
        final int G = CityPlan.floorY(c), p = o.p, q = o.q, F = o.floorH, s = o.seed;
        // the eaves
        int at = -1, up = 0, odd = 0;
        boolean low = false;
        for (int i = 0; i < o.wings; i++) {
            if (o.wr[i] == FLAT || o.slope == MANSARD || o.cut || p < o.p0[i] - 1 || p > o.p1[i] || q < o.q0[i] - 1 || q > o.q1[i])
                continue;
            final int e = slope(o, i, p, q), k = (e >> 2) - 1, sl = o.wr[i] == SHED ? LOW : o.slope;
            final int y = o.wh[i] + 1 + rise(sl, k) + (sl == STEEP || sl == GAMBREL && k < 3 ? 1 : 0);
            if (y > at) {
                at = y;
                up = e & 3;
                odd = k & 1;
                low = sl == LOW;
            }
        }
        if (at > 0 && CityPlan.h01(s, x, 93, z) > 0.12f * o.decay)
            sink.set(x, G + at, z, low ? odd == 0 ? o.roofSlab : Mat.form(o.roofSlab, 1)
                : o.painted == WALLS ? Mat.paint(Mat.PAINT_STAIRS, o.accent, dir(c, o, up)) : Mat.facing(o.roof, dir(c, o, up)));
        // the wall this column stands in front of
        for (int side = 0; side < 4; side++) {
            final int np = p + (side == 3 ? 1 : side == 1 ? -1 : 0), nq = q + (side == 0 ? 1 : side == 2 ? -1 : 0), i = wing(o, np, nq);
            if (i < 0)
                continue;
            final int along = (side & 1) == 0 ? np - o.p0[i] : nq - o.q0[i], len = (side & 1) == 0 ? o.p1[i] - o.p0[i] : o.q1[i] - o.q0[i];
            final int top = o.cut ? Math.min(o.wh[i], CityPlan.lowest(o)) : o.wh[i];
            if (side == 0) {
                if (o.district == CityPlan.HOUSES) {
                    if (nq == o.doorQ && Math.abs(p - o.doorP) <= 1 && top >= 4 && r(o, 94) < 0.7f && (at < 0 || at > 3))
                        sink.set(x, G + 3, z, o.painted != 0 ? Mat.paint(Mat.PAINT_SLAB, o.accent, dir(c, o, 0)) : o.roofSlab);
                } else if (o.shops && along > 0 && along < len - 1) {
                    if (o.awning != 0 && CityPlan.h01(s, x, 95, z) > 0.35f * o.decay)
                        sink.set(x, G + 3, z, (along & 1) == 0 ? o.awning : Mat.WHITE_WOOL);
                    else if (o.painted != 0 && along % 6 != 0 && CityPlan.h01(s, along / 6, 96, 0) < 0.6f)
                        sink.set(x, G + F, z, Mat.paint(Mat.PAINT_UPRIGHT, o.accent, dir(c, o, 2)));
                }
            }
            if (o.balcony > 0f && !(o.tight && (side & 1) == 1)) {
                final int w = window(o, along, len), w1 = window(o, along - 1, len), w2 = window(o, along + 1, len);
                final boolean on = w >= 0 ? loggia(o, side, w) : w1 >= 0 && loggia(o, side, w1) || w2 >= 0 && loggia(o, side, w2);
                if (on)
                    for (int y = F; y + 3 <= top; y += F)
                        if (CityPlan.h01(s, w >= 0 ? w : w1 >= 0 ? w1 : w2, 97 + side, y) > 0.2f * o.decay) {
                            sink.set(x, G + y, z, Mat.form(Mat.SMOOTH_SLAB, 1));
                            sink.set(x, G + y + 1, z, Mat.join(Mat.IRON_BARS));
                        }
            }
            return;
        }
    }

    // ------------------------------------------------------------------ from afar

    /** The colour of the walls seen from afar. */
    static int wallMat(final Spot o) {
        return o.painted == WALLS ? Mat.paint(Mat.PAINT, o.paint, 0) : o.wall;
    }

    /**
     * The building as boxes: middle (a, b) in its lot, half width, height, and 1 if it has a pitched roof. A box is
     * square, so a long wing takes two or three; a wing that another one hides is left out, and a house is its two
     * biggest wings (there are hundreds of thousands in view).
     */
    static java.util.List<float[]> boxes(final Spot o) {
        final java.util.ArrayList<float[]> l = new java.util.ArrayList<>();
        for (int i = 0; i < o.wings; i++) {
            final int w = o.p1[i] - o.p0[i], d = o.q1[i] - o.q0[i];
            boolean hidden = false;
            for (int j = 0; j < o.wings && !hidden; j++)
                hidden = j != i && o.wh[j] >= o.wh[i] && o.p0[j] <= o.p0[i] && o.p1[j] >= o.p1[i] && o.q0[j] <= o.q0[i] && o.q1[j] >= o.q1[i] && (o.wh[j] > o.wh[i] || j < i);
            if (hidden)
                continue;
            final float split = o.district == CityPlan.TOWERS ? 1f : 0.7f;
            final int nw = Math.min(3, Math.max(1, Math.round(split * w / d))), nd = Math.min(3, Math.max(1, Math.round(split * d / w)));
            for (int v = 0; v < nd; v++)
                for (int u = 0; u < nw; u++) {
                    final float p = o.p0[i] + (u + 0.5f) * w / nw, q = o.q0[i] + (v + 0.5f) * d / nd;
                    l.add(new float[] {a(o, p, q), b(o, p, q), ((float) w / nw + (float) d / nd) * 0.25f, o.wh[i], o.wr[i] != FLAT && o.slope != MANSARD ? 1f : 0f});
                }
        }
        final int most = o.district == CityPlan.HOUSES ? 2 : o.district == CityPlan.TOWERS ? 8 : 3;
        if (l.size() > most) {
            l.sort((x, y) -> Float.compare(y[2] * y[2] * y[3], x[2] * x[2] * x[3]));
            l.subList(most, l.size()).clear();
        }
        return l;
    }

    private Arch() {}
}
