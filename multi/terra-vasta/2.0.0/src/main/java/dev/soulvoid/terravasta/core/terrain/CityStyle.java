package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.planet.Climate;
import dev.soulvoid.terravasta.core.terrain.CityPlan.Spot;

/**
 * The kinds of cities. Which one a city is follows from its climate and its seed; the streets, the public places and the
 * decay are the same for all ({@link CityPlan}), what stands in the street blocks is not:
 * <ul>
 * <li>{@link #AMERICAN}: glass towers downtown, blocks of flats, houses with yards;
 * <li>{@link #EUROPEAN}: an old town of narrow gabled houses, closed rows of five or six storeys round courtyards, churches;
 * the glass towers stand in districts of their own, away from the middle;
 * <li>{@link #MEDITERRANEAN}: a maze of flat roofed houses of sandstone and plaster, domed halls with a slender tower;
 * <li>{@link #EASTERN}: heavy stone fronts and stepped high-rises in the middle, long slabs of concrete panels in the green;
 * <li>{@link #ASIAN}: thin towers side by side, crowded flats with painted signs, houses with dark tiled roofs, pagodas.
 * </ul>
 */
final class CityStyle {

    static final int AMERICAN = 0, EUROPEAN = 1, MEDITERRANEAN = 2, EASTERN = 3, ASIAN = 4;
    static final String[] NAMES = {"american", "european", "mediterranean", "eastern", "asian"};

    /** Chances of the styles above in each climate zone. */
    private static final float[][] CHANCE = {
        /* tropical */ {0.3f, 0.05f, 0.2f, 0f, 0.45f},
        /* dry */ {0.25f, 0f, 0.65f, 0.05f, 0.05f},
        /* temperate */ {0.25f, 0.42f, 0.08f, 0.08f, 0.17f},
        /* continental */ {0.25f, 0.28f, 0f, 0.35f, 0.12f},
        /* polar */ {0.1f, 0.35f, 0f, 0.55f, 0f},
    };

    /** @param r a random number of the city's own */
    static int of(final int zone, final float r) {
        final float[] c = CHANCE[zone < 0 || zone >= CHANCE.length ? Climate.TEMPERATE : zone];
        float sum = 0f;
        for (int i = 0; i < c.length; i++)
            if (r < (sum += c[i]))
                return i;
        return AMERICAN;
    }

    // ---- roofs
    /** Rising from all four walls; ridge along the lot's a or b axis; flat; steep from front and back, flat on top. */
    static final int HIP = 0, ALONG_A = 1, ALONG_B = 2, FLAT = 3, MANSARD = 4;

    // ---- what stands alone in a street block of its own
    static final int CHURCH = 1, DOMES = 2, HIGHRISE = 3, PAGODA = 4;

    /** The plan of one lot, filled in by {@link #plan}. */
    private static boolean lot(final Spot o, final int a0, final int a1, final int b0, final int b1, final int lu, final int lv, final int front) {
        o.fa0 = a0;
        o.fa1 = a1;
        o.fb0 = b0;
        o.fb1 = b1;
        o.lu = lu;
        o.lv = lv;
        o.front = front;
        return true;
    }

    /**
     * The lot at (ia, ib) of a street block of {@code iw} x {@code id}: its walls, front and district; false where the
     * ground is open.
     *
     * @param bt how far out the block lies, see {@link CityPlan}
     * @param middle it belongs to downtown rather than to one of the lesser centres
     */
    static boolean plan(final Civ.City c, final Spot o, final int bu, final int bv, final float bt, final boolean middle, final int ia, final int ib, final int iw, final int id) {
        final float own = CityPlan.h01(c.seed, bu, 30, bv), kind = CityPlan.h01(c.seed, bu, 9, bv);
        final boolean tall = bt < 0.29f && !c.town, flats = bt < 0.55f && !c.town, big = iw >= 34 && id >= 26;
        o.district = CityPlan.HOUSES;
        o.roofKind = HIP;
        o.old = false;
        switch (o.style) {
            case EUROPEAN -> {
                if (tall && !middle)
                    return towers(o, kind < 0.5f ? 1 : 2, 1, ia, ib, iw, id);
                if (big && own < (c.town ? 0.05f : flats ? 0.035f : 0.012f))
                    return single(o, CHURCH, Math.min(iw - 4, 50), 19, ia, ib, iw, id, kind);
                o.old = c.town ? bt < 0.42f : tall;
                if (o.old || flats) {
                    o.district = CityPlan.APARTMENTS;
                    return ring(o, o.old ? 10 : Math.min(12, (id - 6) / 2), o.old ? 9 : 16, ia, ib, iw, id);
                }
                if (kind < 0.55f) { // terraced houses, their gardens behind them
                    if (!grid(o, Math.max(1, iw / 8), 2, 0, 0, ia, ib, iw, id))
                        return false;
                    if (o.lv == 0) {
                        o.fb0 += 2;
                        o.fb1 = Math.min(o.fb1, o.fb0 + 10);
                    } else {
                        o.fb1 -= 2;
                        o.fb0 = Math.max(o.fb0, o.fb1 - 10);
                    }
                    o.roofKind = ALONG_A;
                    return true;
                }
                return grid(o, Math.max(1, Math.round(iw / 16f)), id >= 26 ? 2 : 1, 2, 2, ia, ib, iw, id);
            }
            case MEDITERRANEAN -> {
                if (tall && !middle)
                    return towers(o, 2, 1, ia, ib, iw, id);
                if (big && own < (flats ? 0.04f : 0.015f))
                    return single(o, DOMES, 27, 27, ia, ib, iw, id, kind);
                o.old = tall || c.town && bt < 0.5f || !flats && kind < 0.5f;
                o.roofKind = FLAT;
                if (flats && !tall) {
                    o.district = CityPlan.APARTMENTS;
                    return grid(o, Math.max(2, iw / 15), 2, 1, 1, ia, ib, iw, id);
                }
                if (o.old) { // lanes a block or two wide between them
                    if (tall)
                        o.district = CityPlan.APARTMENTS;
                    if (!grid(o, Math.max(2, iw / 10), Math.max(2, id / 10), 0, 0, ia, ib, iw, id))
                        return false;
                    o.fa1 -= 1 + (CityPlan.h01(c.seed, bu, 31, o.lu) < 0.3f ? 1 : 0);
                    o.fb1 -= 1;
                    if (o.lv > 0 && o.front == 2)
                        o.front = 1; // onto the lane
                    return true;
                }
                return grid(o, Math.max(1, Math.round(iw / 14f)), id >= 26 ? 2 : 1, 2, 2, ia, ib, iw, id);
            }
            case EASTERN -> {
                if (tall && middle) {
                    if (big && own < 0.16f)
                        return single(o, HIGHRISE, 25, 25, ia, ib, iw, id, 0f);
                    o.district = CityPlan.APARTMENTS;
                    o.old = true;
                    return ring(o, Math.min(12, (id - 6) / 2), 24, ia, ib, iw, id);
                }
                if (bt < (c.town ? 0.3f : 0.7f)) {
                    o.district = CityPlan.APARTMENTS;
                    o.roofKind = FLAT;
                    final int nu = iw > 44 ? 2 : 1, w = (iw + 3) / nu, u = Math.min(nu - 1, ia / w);
                    return id < 25 || ib < id / 2 ? lot(o, u * w, u * w + w - 3, 1, 12, u, 0, 2) : lot(o, u * w, u * w + w - 3, id - 12, id - 1, u, 1, 3);
                }
                return grid(o, Math.max(1, Math.round(iw / 17f)), id >= 26 ? 2 : 1, 3, 3, ia, ib, iw, id);
            }
            default -> { // ASIAN
                if (tall)
                    return towers(o, iw >= 48 ? 3 : 2, id >= 28 ? 2 : 1, ia, ib, iw, id);
                if (big && own < 0.03f)
                    return single(o, PAGODA, 25, 25, ia, ib, iw, id, 0f);
                if (flats) {
                    o.district = CityPlan.APARTMENTS;
                    o.roofKind = FLAT;
                    return grid(o, Math.max(2, iw / 12), 2, 0, 1, ia, ib, iw, id);
                }
                if (!grid(o, Math.max(1, Math.round(iw / 13f)), id >= 26 ? 2 : 1, 1, 2, ia, ib, iw, id))
                    return false;
                o.roofKind = o.fa1 - o.fa0 >= o.fb1 - o.fb0 ? ALONG_A : ALONG_B;
                return true;
            }
        }
    }

    private static boolean towers(final Spot o, final int nu, final int nv, final int ia, final int ib, final int iw, final int id) {
        o.district = CityPlan.TOWERS;
        o.roofKind = FLAT;
        return grid(o, nu, nv, 1, 1, ia, ib, iw, id);
    }

    /** nu x nv lots, the building sa and sb blocks in from the edges of its lot. */
    private static boolean grid(final Spot o, final int nu, final int nv, final int sa, final int sb, final int ia, final int ib, final int iw, final int id) {
        final int lu = Math.min(nu - 1, ia * nu / iw), lv = Math.min(nv - 1, ib * nv / id);
        return lot(o, (lu * iw + nu - 1) / nu + sa, ((lu + 1) * iw + nu - 1) / nu - sa, (lv * id + nv - 1) / nv + sb, ((lv + 1) * id + nv - 1) / nv - sb, lu, lv,
            lv == nv - 1 && nv > 1 ? 3 : 2);
    }

    /** Buildings {@code depth} deep and about {@code width} wide, wall to wall round a courtyard. */
    private static boolean ring(final Spot o, final int depth, final int width, final int ia, final int ib, final int iw, final int id) {
        if (ib < depth || ib >= id - depth) {
            final int n = Math.max(1, Math.round((float) iw / width)), lu = Math.min(n - 1, ia * n / iw);
            o.roofKind = o.old && width < 12 ? ALONG_B : MANSARD;
            return lot(o, (lu * iw + n - 1) / n, ((lu + 1) * iw + n - 1) / n, ib < depth ? 0 : id - depth, ib < depth ? depth : id, lu, ib < depth ? 0 : 1, ib < depth ? 2 : 3);
        }
        final int len = id - 2 * depth;
        if (ia >= depth && ia < iw - depth || len < 7)
            return false;
        final int n = Math.max(1, Math.round((float) len / width)), k = Math.min(n - 1, (ib - depth) * n / len);
        o.roofKind = o.old && width < 12 ? ALONG_A : MANSARD;
        return lot(o, ia < depth ? 0 : iw - depth, ia < depth ? depth : iw, depth + (k * len + n - 1) / n, depth + ((k + 1) * len + n - 1) / n, k, ia < depth ? 2 : 3, ia < depth ? 0 : 1);
    }

    private static boolean single(final Spot o, final int what, final int w, final int d, final int ia, final int ib, final int iw, final int id, final float turn) {
        o.district = CityPlan.LANDMARK;
        o.special = what;
        final int fw = Math.min(w, iw), fd = Math.min(d, id), a0 = (iw - fw) / 2, b0 = (id - fd) / 2;
        return lot(o, a0, a0 + fw, b0, b0 + fd, 7, 7, turn < 0.275f ? 2 : 3);
    }

    /** Heights and materials of a building, once its lot and district are known; r0, r1, r2 are its own random numbers. */
    static void dress(final Spot o, final boolean town, final float r0, final float r1, final float r2) {
        final float r = r0 * 13f % 1f;
        o.floorH = 4;
        o.glass = Mat.GLASS;
        o.floorMat = Mat.SMOOTH_STONE;
        o.timber = 0;
        o.sign = 0;
        final boolean flats = o.district == CityPlan.APARTMENTS;
        switch (o.style) {
            case EUROPEAN -> {
                o.wall = pick(r2, Mat.WHITE_TERRACOTTA, Mat.YELLOW_TERRACOTTA, Mat.CALCITE, Mat.PINK_TERRACOTTA, Mat.SMOOTH_SANDSTONE, Mat.LIGHT_BLUE_TERRACOTTA, Mat.BRICKS,
                    Mat.ORANGE_TERRACOTTA);
                o.frame = Mat.STONE_BRICKS;
                final boolean slate = r > 0.6f;
                o.roof = slate ? Mat.DEEPSLATE_STAIRS : Mat.BRICK_STAIRS;
                o.roofFull = slate ? Mat.DEEPSLATE_TILES : Mat.BRICKS;
                if (o.old) {
                    o.h = 4 * (2 + (int) (3f * r1));
                    o.floorMat = Mat.SPRUCE;
                    if (r2 < 0.5f && r2 > 0.05f || o.wall == Mat.CALCITE) {
                        o.timber = r1 < 0.5f ? Mat.DARK_OAK_LOG : Mat.SPRUCE_LOG;
                        o.wall = pick(r2 * 2f % 1f, Mat.WHITE_TERRACOTTA, Mat.CALCITE, Mat.YELLOW_TERRACOTTA);
                    }
                } else if (flats) {
                    o.h = 4 * (4 + (int) (2.4f * r1));
                    o.frame = o.wall == Mat.SMOOTH_SANDSTONE ? Mat.CUT_SANDSTONE : Mat.POLISHED_ANDESITE;
                } else {
                    o.h = 8;
                    o.floorMat = Mat.SPRUCE;
                }
            }
            case MEDITERRANEAN -> {
                o.wall = pick(r2, Mat.SMOOTH_SANDSTONE, Mat.WHITE_TERRACOTTA, Mat.CALCITE, Mat.SANDSTONE, Mat.MUD_BRICKS, Mat.PACKED_MUD, Mat.ORANGE_TERRACOTTA);
                o.frame = o.wall == Mat.MUD_BRICKS || o.wall == Mat.PACKED_MUD ? Mat.PACKED_MUD : Mat.CUT_SANDSTONE;
                o.h = 4 * (flats ? o.old ? 2 + (int) (2.6f * r1) : 3 + (int) (5f * r1) : 1 + (int) (2f * r1));
                o.floorMat = flats && !o.old ? Mat.SMOOTH_STONE : Mat.SPRUCE;
                o.roof = Mat.BRICK_STAIRS;
                o.roofFull = o.wall;
            }
            case EASTERN -> {
                if (flats && o.old) {
                    o.h = 4 * (6 + (int) (3f * r1));
                    o.wall = pick(r2, Mat.SMOOTH_SANDSTONE, Mat.YELLOW_TERRACOTTA, Mat.WHITE_TERRACOTTA, Mat.LIGHT_GRAY_TERRACOTTA);
                    o.frame = Mat.CUT_SANDSTONE;
                    o.roof = Mat.STONE_BRICK_STAIRS;
                    o.roofFull = Mat.DEEPSLATE_TILES;
                } else if (flats) {
                    o.h = 4 * (town ? 5 : r1 < 0.45f ? 5 : r1 < 0.8f ? 9 : 16);
                    o.wall = pick(r2, Mat.LIGHT_GRAY_CONCRETE, Mat.WHITE_CONCRETE, Mat.POLISHED_ANDESITE, Mat.WHITE_TERRACOTTA);
                    o.frame = pick(r, Mat.ANDESITE, Mat.LIGHT_GRAY_TERRACOTTA, Mat.CYAN_TERRACOTTA, Mat.LIGHT_BLUE_TERRACOTTA);
                } else {
                    o.h = 4;
                    o.wall = pick(r2, Mat.SPRUCE, Mat.DARK_OAK, Mat.OAK, Mat.BRICKS);
                    o.frame = Mat.SPRUCE;
                    o.roof = pick(r, Mat.SPRUCE_STAIRS, Mat.DARK_OAK_STAIRS, Mat.STONE_BRICK_STAIRS);
                    o.floorMat = Mat.SPRUCE;
                }
            }
            case ASIAN -> {
                if (flats) {
                    o.h = 4 * (4 + (int) (8f * r1));
                    o.wall = pick(r2, Mat.LIGHT_GRAY_CONCRETE, Mat.WHITE_TERRACOTTA, Mat.CYAN_TERRACOTTA, Mat.PINK_TERRACOTTA, Mat.WHITE_CONCRETE, Mat.LIGHT_GRAY_TERRACOTTA);
                    o.frame = Mat.GRAY_CONCRETE;
                    o.sign = r0 < 0.75f ? pick(r, Mat.RED_CONCRETE, Mat.YELLOW_CONCRETE, Mat.BLUE_CONCRETE, Mat.GREEN_CONCRETE, Mat.ORANGE_CONCRETE, Mat.LIGHT_BLUE_CONCRETE) : 0;
                } else {
                    o.h = 4 * (r1 < 0.6f ? 1 : 2);
                    o.wall = pick(r2, Mat.CALCITE, Mat.WHITE_TERRACOTTA, Mat.OAK, Mat.BIRCH);
                    o.timber = Mat.DARK_OAK_LOG;
                    o.frame = Mat.DARK_OAK;
                    o.roof = r < 0.75f ? Mat.DEEPSLATE_STAIRS : Mat.PRISMARINE_STAIRS;
                    o.roofFull = r < 0.75f ? Mat.DEEPSLATE_TILES : Mat.DARK_PRISMARINE;
                    o.floorMat = Mat.OAK;
                }
            }
            default -> {
            }
        }
        if (o.district == CityPlan.LANDMARK) {
            o.decay = 0.3f + 0.3f * r1;
            o.collapsed = o.cut = false;
            o.h = switch (o.special) {
                case CHURCH -> 34 + (int) (22f * r1);
                case DOMES -> 34;
                case HIGHRISE -> 70 + 5 * (int) (12f * r1);
                default -> 6 * (4 + (int) (2.9f * r1));
            };
            o.wall = switch (o.special) {
                case CHURCH -> pick(r2, Mat.STONE_BRICKS, Mat.BRICKS, Mat.SMOOTH_SANDSTONE, Mat.TUFF_BRICKS);
                case DOMES -> pick(r2, Mat.SMOOTH_SANDSTONE, Mat.CALCITE, Mat.WHITE_TERRACOTTA);
                case HIGHRISE -> pick(r2, Mat.SMOOTH_SANDSTONE, Mat.YELLOW_TERRACOTTA, Mat.WHITE_TERRACOTTA);
                default -> pick(r2, Mat.RED_TERRACOTTA, Mat.MANGROVE, Mat.CALCITE);
            };
            o.roofFull = switch (o.special) {
                case CHURCH -> pick(r, Mat.DEEPSLATE_TILES, Mat.OXIDIZED_COPPER, Mat.BRICKS);
                case DOMES -> pick(r, Mat.OXIDIZED_COPPER, Mat.LIGHT_BLUE_TERRACOTTA, Mat.QUARTZ);
                case HIGHRISE -> Mat.OXIDIZED_COPPER;
                default -> r < 0.6f ? Mat.DEEPSLATE_TILES : Mat.DARK_PRISMARINE;
            };
            o.frame = o.special == CHURCH ? Mat.STONE_BRICKS : o.special == PAGODA ? Mat.DARK_OAK : Mat.CUT_SANDSTONE;
        }
    }

    private static int pick(final float r, final int... mats) {
        return mats[Math.min(mats.length - 1, (int) (r * mats.length))];
    }

    /** Whether the outer wall has a window at (along, y); fy is the height in its storey (0 is the floor above). */
    static boolean window(final Spot o, final int along, final int y, final int fy, final boolean frontWall) {
        if (fy == 0 || fy == 1 && !(frontWall && y < o.floorH))
            return false;
        final boolean flats = o.district == CityPlan.APARTMENTS;
        return switch (o.style) {
            case EUROPEAN -> flats && y < o.floorH && frontWall && !o.old ? along % 4 != 0 : along % 3 == 1 && fy >= 2;
            case MEDITERRANEAN -> o.old || !flats ? along % 4 == 2 && fy == 2 : along % 4 != 0 && along % 4 != 3 && fy >= 2;
            case EASTERN -> flats ? o.old ? along % 3 == 1 && fy >= 2 : (along & 3) != 0 && (along & 3) != 3 && fy >= 2 : along % 4 == 2 && fy == 2;
            default -> flats ? along % 5 != 0 && fy >= 2 : along % 4 != 0 && fy == 2;
        };
    }

    /** The wall itself at a place without a window. */
    static int wall(final Spot o, final int along, final int y, final int fy, final boolean corner, final boolean frontWall) {
        if (o.timber != 0)
            return corner || along % 4 == 0 ? o.timber : fy == 0 ? o.style == ASIAN ? Mat.DARK_OAK : Mat.SPRUCE : o.wall;
        final boolean flats = o.district == CityPlan.APARTMENTS;
        if (o.sign != 0 && frontWall && along % 10 == 5 && y > o.floorH && y < o.h - 2 && y % 13 > 2)
            return o.sign;
        if (flats && o.style == EASTERN && !o.old)
            return fy == 0 || (along & 3) == 0 ? o.frame : o.wall; // the joints of the panels
        if (flats && o.style != ASIAN && (fy == 0 && (y == o.h || y == o.floorH) || corner && !o.old || y < o.floorH && !o.old))
            return o.frame;
        return flats && o.style == ASIAN && fy == 0 ? o.frame : o.wall;
    }

    /** A wall block after all these years. */
    static int weathered(final Spot o, final int x, final int y, final int z, final int mat) {
        final float r = CityPlan.h01(o.seed, x, y, z);
        if (mat == Mat.STONE_BRICKS)
            return r < 0.2f ? Mat.CRACKED : r < 0.35f ? Mat.MOSSY : mat;
        return mat != o.timber && r < 0.03f * (1f + 2f * o.decay) ? Mat.MOSSY_COBBLE : mat;
    }

    /** The roof over (fa, fb); y0 is the height of the topmost floor. */
    static void roof(final Civ.City c, final Spot o, final int x, final int z, final int y0, final Mat.Sink sink) {
        final boolean alongA = o.roofKind == ALONG_A || o.roofKind == MANSARD && o.front >= 2;
        final int p = alongA ? o.fb : o.fa, n = alongA ? o.fd : o.fw, q = alongA ? o.fa : o.fb, m = alongA ? o.fw : o.fd;
        final int k = Math.min(p, n - 1 - p);
        final boolean end = q == 0 || q == m - 1, hole = o.decay > 0.5f && fbm(sub(o.seed, 16), x, 0f, z, 0f, 7, 2, 0.5f) > 0.3f;
        if (o.roofKind == MANSARD) {
            final int up = Math.min(k, 2);
            for (int y = 1; y <= 2 * up + 1; y++)
                if (end || y >= 2 * up)
                    sink.set(x, y0 + y, z, end && y < 2 * up ? o.wall : !end && k == 1 && y == 2 && q % 4 == 2 ? Mat.GLASS : hole ? Mat.AIR : o.roofFull);
            return;
        }
        final boolean steep = o.style == EUROPEAN && o.old;
        final int at = y0 + 1 + (steep ? 2 * k : k), dir = CityPlan.worldDir(c, alongA ? p == k ? 2 : 0 : p == k ? 1 : 3);
        if (end)
            for (int y = y0 + 1; y < at; y++)
                sink.set(x, y, z, o.timber != 0 && (y - y0) % 4 == 0 ? Mat.SPRUCE : y == y0 + 2 && k == n / 2 - 1 ? Mat.GLASS : o.wall);
        if (hole && !end)
            return;
        if (k == (n - 1) / 2) {
            sink.set(x, at, z, o.roofFull);
            return;
        }
        if (steep) {
            sink.set(x, at, z, o.roofFull);
            sink.set(x, at + 1, z, Mat.facing(o.roof, dir));
        } else
            sink.set(x, at, z, Mat.facing(o.roof, dir));
    }

    // ------------------------------------------------------------------ what stands alone

    /** The column (o.fa, o.fb) of a church, a domed hall, a high-rise or a pagoda. */
    static void landmark(final Civ.City c, final int x, final int z, final Spot o, final Mat.Sink sink) {
        final int G = CityPlan.floorY(c);
        sink.set(x, G, z, o.special == PAGODA ? Mat.STONE_BRICKS : Mat.POLISHED_ANDESITE);
        switch (o.special) {
            case CHURCH -> church(c, x, z, o, G, sink);
            case DOMES -> domes(c, x, z, o, G, sink);
            case HIGHRISE -> highrise(c, x, z, o, G, sink);
            default -> pagoda(c, x, z, o, G, sink);
        }
    }

    private static int worn(final Spot o, final int x, final int y, final int z, final int mat) {
        final float r = CityPlan.h01(o.seed, x, y, z);
        if (r < 0.04f + 0.04f * o.decay)
            return Mat.MOSSY_COBBLE;
        return mat == Mat.STONE_BRICKS && r < 0.3f ? r < 0.18f ? Mat.CRACKED : Mat.MOSSY : mat;
    }

    private static boolean hole(final Spot o, final int x, final int y, final int z) {
        return fbm(sub(o.seed, 17), x, y, z, 0f, 11, 2, 0.5f) > 0.42f;
    }

    /** A nave with a steep roof between two rows of pillars, and a tower with a spire over its front door. */
    private static void church(final Civ.City c, final int x, final int z, final Spot o, final int G, final Mat.Sink sink) {
        final int p = o.front == 2 ? o.fa : o.fw - 1 - o.fa, half = o.fd / 2, q = o.fb - half, aq = Math.abs(q), wide = half - 1;
        final int H = 15, T = 10;
        if (p < T && aq <= 5) { // the tower
            final int e = Math.min(Math.min(p, T - p), 5 - aq), up = o.h;
            final boolean wall = e == 0 || p == T - 1;
            final boolean door = p == 0 && aq <= 1 || p >= T - 1 && aq <= 2;
            for (int y = 1; y <= up; y++) {
                if (wall) {
                    if (door && y <= (p == 0 ? 4 : 6))
                        continue;
                    final boolean belfry = y > up - 8 && y < up - 1 && (p == 0 || p >= T - 1 ? aq <= 2 : Math.abs(p - T / 2) <= 2);
                    final boolean slit = y % 9 == 5 && (aq == 0 || p == T / 2);
                    if (!belfry && !slit)
                        sink.set(x, G + y, z, worn(o, x, y, z, y % 12 == 0 ? o.frame : o.wall));
                } else if (y == up - 9 && !(p == 2 && q == 1))
                    sink.set(x, G + y, z, Mat.SPRUCE);
                else if (p == T / 2 && q == 0 && y == up - 3)
                    sink.set(x, G + y, z, Mat.SPRUCE);
                else if (p == T / 2 && q == 0 && y == up - 8)
                    sink.set(x, G + y, z, Mat.BELL);
            }
            final int k = Math.max(0, Math.min(Math.min(p, T - 1 - p), 5 - aq));
            for (int y = k == 0 ? 1 : 4 * k - 3; y <= 4 * k + 1; y++)
                sink.set(x, G + up + y, z, o.roofFull);
            return;
        }
        if (p < T - 1 || aq > wide)
            return;
        final boolean side = aq == wide, back = p == o.fw - 1, front = p == T - 1;
        final int k = wide - aq, eave = H + 1 + k + k / 2;
        if (side || back || front) {
            final int to = side ? H : eave - 1;
            for (int y = 1; y <= to; y++) {
                final boolean glass = side ? (p - T) % 5 == 2 && y >= 4 && y <= 11 : aq <= 2 && y >= 6 && y <= 13 - aq;
                if (glass) {
                    if (CityPlan.h01(o.seed, x, y, z) > 0.45f * o.decay)
                        sink.set(x, G + y, z, (y + p) % 3 == 0 ? Mat.GLASS_CYAN : (y + p) % 3 == 1 ? Mat.GLASS : Mat.GLASS_GRAY);
                } else
                    sink.set(x, G + y, z, worn(o, x, y, z, side && (p - T) % 5 == 0 ? o.frame : o.wall));
            }
        } else {
            if (aq == 4 && (p - T) % 5 == 0 && p > T + 1)
                for (int y = 1; y < eave; y++)
                    sink.set(x, G + y, z, worn(o, x, y, z, Mat.STONE_BRICKS));
            else if (aq <= 3 && aq >= 1 && p > T + 4 && p < o.fw - 10 && (p & 1) == 0 && CityPlan.h01(o.seed, x, 1, z) > 0.2f)
                sink.set(x, G + 1, z, Mat.facing(Mat.DARK_OAK_STAIRS, CityPlan.worldDir(c, o.front == 2 ? 1 : 3) + 2 & 3));
            else if (p == o.fw - 5 && aq <= 1)
                sink.set(x, G + 1, z, aq == 0 ? Mat.loot(Mat.CHEST, Mat.SOUTH, Mat.LOOT_RUIN) : Mat.QUARTZ);
            else if (aq == 0)
                sink.set(x, G + 1, z, Mat.RED_CARPET);
        }
        if (!hole(o, x, 0, z) || side)
            for (int y = eave; y <= eave + 1; y++)
                sink.set(x, G + y, z, o.roofFull);
    }

    /** A court with an arcade, a hall under a big dome, and a slender round tower at one corner. */
    private static void domes(final Civ.City c, final int x, final int z, final Spot o, final int G, final Mat.Sink sink) {
        final int half = o.fw / 2, p = o.fa - half, q = (o.front == 2 ? o.fb : o.fd - 1 - o.fb) - o.fd / 2;
        final int ap = Math.abs(p), depth = o.fd / 2, H = 11;
        final double tower = Math.hypot(p + half - 2.0, q + depth - 2.0);
        if (tower < 2.9) {
            final int up = o.h;
            for (int y = 1; y <= up; y++)
                if (tower >= 1.6 && !(y <= 2 && q == -depth + 4 && p == -half + 2))
                    sink.set(x, G + y, z, worn(o, x, y, z, y % 8 == 0 ? o.frame : o.wall));
                else if (tower < 0.5)
                    sink.set(x, G + y, z, o.frame);
            if (tower < 2.6)
                for (int y = 1; y <= (int) Math.round(2.0 * Math.sqrt(7.3 - tower * tower)); y++)
                    sink.set(x, G + up + y, z, o.roofFull);
            return;
        }
        final int split = -depth + 9; // the court before, the hall behind
        final boolean outer = ap == half || Math.abs(q) == depth;
        if (q < split) {
            final boolean gate = q == -depth && ap <= 2;
            if (outer) {
                for (int y = 1; y <= 6; y++)
                    if (!(gate && y <= 5 - ap / 2))
                        sink.set(x, G + y, z, worn(o, x, y, z, y == 6 ? o.frame : o.wall));
            } else if (ap >= half - 3) { // the arcade
                if (ap == half - 3 && Math.floorMod(q, 3) == 0)
                    for (int y = 1; y <= 4; y++)
                        sink.set(x, G + y, z, Mat.QUARTZ_PILLAR);
                if (!hole(o, x, 5, z))
                    sink.set(x, G + 5, z, o.frame);
            } else if (ap <= 1 && Math.abs(q - split + 5) <= 1) // a basin
                sink.set(x, G, z, Mat.WATER);
            else
                sink.set(x, G, z, ((p ^ q) & 1) == 0 ? Mat.SMOOTH_SANDSTONE : Mat.CUT_SANDSTONE);
            return;
        }
        final int cq = q - (split + depth) / 2, R = Math.min(half, (depth - split) / 2) - 1;
        final double d = Math.hypot(p, cq);
        if (outer || q == split) {
            for (int y = 1; y <= H; y++) {
                if (q == split && ap <= 2 && y <= 7 - ap)
                    continue;
                final int along = ap == half ? q - split : ap;
                if (along % 4 == 2 && y >= 5 && y <= 8)
                    continue;
                sink.set(x, G + y, z, worn(o, x, y, z, y == H || along % 4 == 0 ? o.frame : o.wall));
            }
        } else if (d > R + 0.5 && ((ap == 7 || ap == half - 3) && Math.floorMod(cq, 6) == 0))
            for (int y = 1; y < H; y++)
                sink.set(x, G + y, z, Mat.QUARTZ_PILLAR);
        else
            sink.set(x, G + 1, z, p == 0 && q == depth - 2 ? Mat.loot(Mat.CHEST, Mat.SOUTH, Mat.LOOT_RUIN) : Math.floorMod(p, 4) < 3 ? Mat.RED_CARPET : Mat.AIR);
        if (d > R + 0.5) {
            sink.set(x, G + H + 1, z, hole(o, x, 0, z) ? Mat.AIR : o.frame);
            return;
        }
        if (d > R - 1.0) // the drum it rests on
            for (int y = H + 1; y <= H + 3; y++)
                sink.set(x, G + y, z, y == H + 2 && Math.floorMod(p + cq, 3) == 0 ? Mat.GLASS : o.frame);
        final double out = Math.sqrt(Math.max(0.0, (R + 0.5) * (R + 0.5) - d * d)), in = Math.sqrt(Math.max(0.0, (R - 0.9) * (R - 0.9) - d * d));
        if (fbm(sub(o.seed, 18), x, 0f, z, 0f, 8, 2, 0.5f) < 0.45f)
            for (int y = (int) Math.floor(in); y <= (int) Math.floor(out); y++)
                sink.set(x, G + H + 4 + y, z, o.roofFull);
        if (p == 0 && cq == 0)
            for (int y = 1; y <= 3; y++)
                sink.set(x, G + H + 4 + R + y, z, Mat.IRON_BARS);
    }

    /** Half widths of a high-rise's steps, and the share of its height each ends at. */
    private static final int[] STEP = {12, 9, 6, 3};
    private static final float[] UPTO = {0.32f, 0.66f, 0.9f, 1f};

    private static void highrise(final Civ.City c, final int x, final int z, final Spot o, final int G, final Mat.Sink sink) {
        final int ap = Math.abs(o.fa - o.fw / 2), aq = Math.abs(o.fb - o.fd / 2), e = Math.max(ap, aq), F = 5;
        final boolean shaft = o.fa == o.fw / 2 && o.fb == o.fd / 2;
        final int cx = CityPlan.worldX(c, o, o.fw / 2 + 0.5f, o.fd / 2 + 0.5f), cz = CityPlan.worldZ(c, o, o.fw / 2 + 0.5f, o.fd / 2 + 0.5f);
        final boolean ladder = x == cx && z == cz + 1, pillar = x == cx && z == cz;
        int from = 1;
        for (int i = 0; i < 4; i++) {
            final int to = (int) (o.h * UPTO[i]) / F * F, w = STEP[i];
            if (e <= w) {
                final int along = ap == w ? aq : ap;
                for (int y = from; y <= to; y++) {
                    final int fy = y % F;
                    if (pillar || ladder)
                        sink.set(x, G + y, z, pillar ? o.frame : Mat.facing(Mat.LADDER, Mat.SOUTH));
                    else if (e == w) {
                        if (y <= 4 && o.fa == o.fw / 2 || y <= 3 && ap == 1 && aq == w && i == 0)
                            continue;
                        if (along % 3 == 1 && fy >= 2 && w > 3) {
                            if (CityPlan.h01(o.seed, x, y, z) > 0.5f * o.decay)
                                sink.set(x, G + y, z, Mat.GLASS);
                        } else
                            sink.set(x, G + y, z, worn(o, x, y, z, fy == 0 || along == w ? o.frame : o.wall));
                    } else if (fy == 0 && !(y != to && fbm(sub(o.seed, 19), x, y, z, 0f, 9, 2, 0.5f) > 0.4f))
                        sink.set(x, G + y, z, Mat.SMOOTH_STONE);
                    else if (fy == 1 && ap == w - 2 && aq == w - 2 && CityPlan.h01(o.seed, x, y, z) < 0.12f)
                        sink.set(x, G + y, z, Mat.loot(Mat.CHEST, Mat.SOUTH, Mat.LOOT_TOWER));
                }
                if (e == w && i < 3) // a parapet, with a little tower on each corner
                    for (int y = 1; y <= (along >= w - 1 && ap + aq >= 2 * w - 1 ? 4 : 1); y++)
                        sink.set(x, G + to + y, z, o.frame);
            }
            from = to + 1;
        }
        for (int y = 1; e <= 3 && y <= 4 * (4 - e); y++)
            sink.set(x, G + from - 1 + y, z, o.roofFull);
        if (shaft)
            for (int y = 17; y <= 30; y++)
                sink.set(x, G + from - 1 + y, z, Mat.IRON_BARS);
    }

    private static void pagoda(final Civ.City c, final int x, final int z, final Spot o, final int G, final Mat.Sink sink) {
        final int dp = o.fa - o.fw / 2, dq = o.fb - o.fd / 2, ap = Math.abs(dp), aq = Math.abs(dq), e = Math.max(ap, aq), tiers = o.h / 6;
        final int cx = CityPlan.worldX(c, o, o.fw / 2 + 0.5f, o.fd / 2 + 0.5f), cz = CityPlan.worldZ(c, o, o.fw / 2 + 0.5f, o.fd / 2 + 0.5f);
        final boolean pillar = x == cx && z == cz, ladder = x == cx && z == cz + 1;
        final int out = CityPlan.worldDir(c, ap >= aq ? dp > 0 ? 3 : 1 : dq > 0 ? 0 : 2);
        if (e == 12) {
            if ((ap > 1 || aq < 12) && CityPlan.h01(o.seed, x, 1, z) > 0.2f)
                sink.set(x, G + 1, z, Mat.join(Mat.COBBLE_WALL));
            return;
        }
        for (int t = 0; t < tiers; t++) {
            final int w = 8 - t, y0 = 6 * t;
            if (e <= w)
                for (int y = y0 + 1; y <= y0 + 6; y++) {
                    if (pillar || ladder)
                        sink.set(x, G + y, z, pillar ? Mat.DARK_OAK_LOG : Mat.facing(Mat.LADDER, Mat.SOUTH));
                    else if (y == y0 + 6)
                        sink.set(x, G + y, z, Mat.SPRUCE);
                    else if (e == w) {
                        final int along = ap == w ? aq : ap;
                        if (along == w || along == 2)
                            sink.set(x, G + y, z, Mat.DARK_OAK_LOG);
                        else if (along < 2 && (t == 0 ? y <= 3 : y == y0 + 2 || y == y0 + 3))
                            continue;
                        else if (CityPlan.h01(o.seed, x, y, z) > 0.12f * o.decay)
                            sink.set(x, G + y, z, y == y0 + 5 ? Mat.DARK_OAK : o.wall);
                    } else if (y == y0 + 1 && ap == w - 1 && aq == w - 1 && CityPlan.h01(o.seed, x, y, z) < 0.25f)
                        sink.set(x, G + y, z, Mat.loot(Mat.BARREL, Mat.SOUTH, Mat.LOOT_RUIN));
                }
            // the eaves: three steps down from the wall, turned up at the corners
            final int k = e - w;
            if (k >= 1 && k <= 3 && CityPlan.h01(o.seed, x / 2, 40 + t, z / 2) > 0.12f * o.decay) {
                final boolean tip = ap == aq && k == 3;
                sink.set(x, G + y0 + 7 - k + (tip ? 1 : 0), z, tip ? o.roofFull
                    : Mat.facing(o.roofFull == Mat.DARK_PRISMARINE ? Mat.PRISMARINE_STAIRS : Mat.DEEPSLATE_STAIRS, out));
            }
        }
        final int w = 8 - tiers + 1;
        if (e <= w)
            for (int y = 1; y <= w - e + 1; y++)
                if (y >= w - e)
                    sink.set(x, G + o.h + y, z, o.roofFull);
        if (dp == 0 && dq == 0)
            for (int y = 1; y <= 6; y++)
                sink.set(x, G + o.h + w + 1 + y, z, Mat.IRON_BARS);
    }

    /** What a building looks like from afar, as boxes: middle (a, b) in its footprint, half width, height, wall, roof and form. */
    static float[][] boxes(final Spot o) {
        final float a = o.fw * 0.5f, b = o.fd * 0.5f;
        return switch (o.special) {
            case CHURCH -> {
                final float t = o.front == 2 ? 5f : o.fw - 5f;
                final float[][] l = new float[1 + Math.max(1, (o.fw - 10) / 17)][];
                l[0] = new float[] {t, b, 5f, o.h, 3};
                for (int i = 1; i < l.length; i++) {
                    final float p = 10f + (i - 0.5f) * (o.fw - 10f) / (l.length - 1);
                    l[i] = new float[] {o.front == 2 ? p : o.fw - p, b, 8f, 15f, 0};
                }
                yield l;
            }
            case DOMES -> new float[][] {{2.5f, o.front == 2 ? 2.5f : o.fd - 2.5f, 2.5f, o.h, 0}, {a, o.front == 2 ? b + 4f : b - 4f, 11f, 12f, 0}};
            case HIGHRISE -> new float[][] {{a, b, 12f, o.h * UPTO[0], 1}, {a, b, 9f, o.h * UPTO[1], 1}, {a, b, 5f, o.h, 3}};
            default -> new float[][] {{a, b, 9f, 6f, 2}, {a, b, 6.5f, o.h, 0}};
        };
    }

    private CityStyle() {}
}
