package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.noise.Noise;

/**
 * The layout of an abandoned farmstead, as a pure function of the farm and the block position, so each chunk builds its
 * own part (like {@link CityPlan}). A farm is an axis-aligned rectangle of level ground inside a fence. One corner holds
 * the yard: a farmhouse, a big barn with a steep roof, a silo and stacks of hay. The rest is fields in strips with a
 * dirt track between them: farmland in rows with a water channel every nine blocks (so all of it stays moist),
 * wheat, carrots, potatoes or beetroot at every stage of growth, pastures, and fields gone back to grass. Nobody has
 * worked them in years: weeds spread over the rows, fence posts are missing, roofs have holes.
 */
final class FarmPlan {

    /** What a column of a farm is ({@link Column#farm} holds 1 + this). */
    static final int YARD = 0, WHEAT = 1, CARROTS = 2, POTATOES = 3, BEETROOT = 4, PASTURE = 5, FALLOW = 6, TRACK = 7, FENCE = 8;
    /** Yard size, field strip width (a 2-block track and 24 blocks of field). */
    static final int YW = 48, YD = 40, STRIP = 26;
    // yard buildings, in yard coordinates (origin at the farm's corner)
    private static final int HX0 = 5, HX1 = 13, HZ0 = 5, HZ1 = 11; // farmhouse
    private static final int BX0 = 18, BX1 = 34, BZ0 = 6, BZ1 = 18; // barn
    private static final int SX = 41, SZ = 9, SR = 3, SH = 16; // silo

    private static float h01(final int seed, final int x, final int y, final int z) {
        return (Noise.hash3(seed, x, y, z) >>> 8) * 0x1.0p-24f;
    }

    private static boolean flipX(final Civ.Farm f) {
        return (f.corner & 1) != 0;
    }

    private static boolean flipZ(final Civ.Farm f) {
        return (f.corner & 2) != 0;
    }

    /** Yard coordinate along x of block x (0 at the farm's yard corner). */
    private static int yx(final Civ.Farm f, final int x) {
        final int lx = x - f.x0;
        return flipX(f) ? f.w - 1 - lx : lx;
    }

    private static int yz(final Civ.Farm f, final int z) {
        final int lz = z - f.z0;
        return flipZ(f) ? f.d - 1 - lz : lz;
    }

    /** World x of yard coordinate {@code yx}. */
    static int wx(final Civ.Farm f, final int yx) {
        return f.x0 + (flipX(f) ? f.w - 1 - yx : yx);
    }

    static int wz(final Civ.Farm f, final int yz) {
        return f.z0 + (flipZ(f) ? f.d - 1 - yz : yz);
    }

    /** World direction of +yard x and +yard z. */
    private static int dirX(final Civ.Farm f, final boolean plus) {
        return plus != flipX(f) ? Mat.EAST : Mat.WEST;
    }

    private static int dirZ(final Civ.Farm f, final boolean plus) {
        return plus != flipZ(f) ? Mat.SOUTH : Mat.NORTH;
    }

    /** What (x, z) is on the farm, or -1 off it. */
    static int kind(final Civ.Farm f, final int x, final int z) {
        final int lx = x - f.x0, lz = z - f.z0;
        if (lx < 0 || lz < 0 || lx >= f.w || lz >= f.d)
            return -1;
        if (lx == 0 || lz == 0 || lx == f.w - 1 || lz == f.d - 1)
            return FENCE;
        final int ax = yx(f, x), az = yz(f, z);
        if (ax < YW && az < YD)
            return YARD;
        final int a = f.rowsX ? lz : lx;
        final int pa = Math.floorMod(a - 1, STRIP);
        if (pa < 2)
            return TRACK;
        final int plot = (a - 1) / STRIP;
        final float r = h01(f.seed, plot, 1, 0);
        if (r < 0.16f)
            return PASTURE;
        if (r < 0.30f)
            return FALLOW;
        return WHEAT + (int) (h01(f.seed, plot, 2, 0) * 4f) % 4;
    }

    /** A fence post at (x, z): the farm's edge, less the gate and the posts that have fallen. */
    private static boolean post(final Civ.Farm f, final int x, final int z) {
        if (kind(f, x, z) != FENCE)
            return false;
        final int ax = yx(f, x), az = yz(f, z);
        // the gate: a gap where the yard meets the outside, on the yard's long side
        if (az == 0 && ax >= 22 && ax <= 25)
            return false;
        return h01(f.seed, x, 3, z) > 0.12f;
    }

    /** Places the blocks of column (x, z) of farm {@code f}. */
    static void build(final Civ.Farm f, final int x, final int z, final Mat.Sink sink) {
        final int k = kind(f, x, z);
        if (k < 0)
            return;
        final int y = f.ground - 1; // the surface block
        final float wild = fbm(sub(f.seed, 1), x, 0f, z, 0f, 40, 2, 0.5f) + 0.25f * (h01(f.seed, x, 4, z) - 0.5f);
        final float r = h01(f.seed, x, 5, z);
        switch (k) {
            case FENCE -> {
                if (post(f, x, z)) {
                    final int fm = f.spruce ? Mat.SPRUCE_FENCE : Mat.OAK_FENCE;
                    sink.set(x, y + 1, z, Mat.fence(fm, post(f, x, z - 1), post(f, x + 1, z), post(f, x, z + 1), post(f, x - 1, z)));
                } else if (r < 0.5f)
                    sink.set(x, y + 1, z, Mat.SHORT_GRASS);
            }
            case TRACK -> {
                if (wild > 0.3f) {
                    if (r < 0.4f)
                        sink.set(x, y + 1, z, Mat.SHORT_GRASS);
                } else
                    sink.set(x, y, z, r < 0.75f ? Mat.DIRT_PATH : Mat.COARSE_DIRT);
            }
            case PASTURE -> {
                if (r < 0.003f) {
                    sink.set(x, y + 1, z, Mat.HAY);
                } else if (r < 0.35f)
                    sink.set(x, y + 1, z, Mat.SHORT_GRASS);
            }
            case FALLOW -> {
                if (r < 0.08f)
                    sink.set(x, y, z, Mat.COARSE_DIRT);
                else if (r < 0.6f)
                    sink.set(x, y + 1, z, r < 0.5f ? Mat.SHORT_GRASS : Mat.FERN);
            }
            case YARD -> yard(f, x, z, y, wild, r, sink);
            default -> field(f, k, x, z, y, wild, r, sink);
        }
    }

    private static void field(final Civ.Farm f, final int k, final int x, final int z, final int y, final float wild, final float r,
                              final Mat.Sink sink) {
        final int a = f.rowsX ? z - f.z0 : x - f.x0;
        final int ib = Math.floorMod(a - 1, STRIP) - 2; // 0..23 across the strip
        // channels at 4, 13 and 22: every block of farmland lies within four of water
        if (ib == 4 || ib == 13 || ib == 22) {
            sink.set(x, y, z, Mat.WATER);
            return;
        }
        // weeds take back the rows in patches
        if (wild > 0.35f) {
            if (r < 0.45f)
                sink.set(x, y + 1, z, r < 0.38f ? Mat.SHORT_GRASS : Mat.FERN);
            return;
        }
        sink.set(x, y, z, Mat.FARMLAND);
        if (r < 0.12f)
            return; // bare
        if (k == WHEAT && r > 0.995f) {
            sink.set(x, y, z, Mat.GRASS);
            sink.set(x, y + 1, z, Mat.PUMPKIN);
            return;
        }
        final int crop = switch (k) {
            case WHEAT -> Mat.WHEAT;
            case CARROTS -> Mat.CARROTS;
            case POTATOES -> Mat.POTATOES;
            default -> Mat.BEETROOTS;
        };
        // self-sown crops at every stage, mostly ripe
        final float g = h01(f.seed, x, 6, z);
        sink.set(x, y + 1, z, Mat.facing(crop, g < 0.15f ? 0 : g < 0.3f ? 1 : g < 0.5f ? 2 : 3));
    }

    private static void yard(final Civ.Farm f, final int x, final int z, final int y, final float wild, final float r,
                             final Mat.Sink sink) {
        final int ax = yx(f, x), az = yz(f, z);
        if (ax >= HX0 - 1 && ax <= HX1 + 1 && az >= HZ0 - 1 && az <= HZ1 + 1) {
            house(f, x, z, ax, az, y, sink);
            return;
        }
        if (ax >= BX0 && ax <= BX1 && az >= BZ0 - 1 && az <= BZ1 + 1) {
            barn(f, x, z, ax, az, y, sink);
            return;
        }
        final float sd = (float) Math.hypot(ax - SX, az - SZ);
        if (sd < SR + 0.5f) {
            silo(f, x, z, sd, y, sink);
            return;
        }
        // hay stacks by the barn
        if (ax >= 7 && ax <= 10 && az >= 17 && az <= 20 || ax >= 36 && ax <= 38 && az >= 20 && az <= 22) {
            final int hgt = 1 + (int) (h01(f.seed, ax >> 1, 7, az >> 1) * 2.5f);
            for (int i = 1; i <= hgt; i++)
                sink.set(x, y + i, z, Mat.HAY);
            return;
        }
        // trodden ground: gravel and coarse dirt round the buildings, grass coming back
        if (wild > 0.25f || r < 0.15f) {
            if (r < 0.3f)
                sink.set(x, y + 1, z, Mat.SHORT_GRASS);
        } else
            sink.set(x, y, z, r < 0.55f ? Mat.COARSE_DIRT : r < 0.8f ? Mat.GRAVEL : Mat.DIRT_PATH);
    }

    /** A two-storey-high farmhouse: planks on a cobble footing, log corners, windows, a pitched roof along x. */
    private static void house(final Civ.Farm f, final int x, final int z, final int ax, final int az, final int y, final Mat.Sink sink) {
        final int wall = f.spruce ? Mat.SPRUCE : Mat.OAK, roof = f.spruce ? Mat.SPRUCE_STAIRS : Mat.DARK_OAK_STAIRS;
        final int mid = (HZ0 + HZ1) / 2, top = y + 4;
        final boolean inside = ax > HX0 && ax < HX1 && az > HZ0 && az < HZ1;
        final boolean onWall = ax >= HX0 && ax <= HX1 && az >= HZ0 && az <= HZ1 && !inside;
        final boolean corner = (ax == HX0 || ax == HX1) && (az == HZ0 || az == HZ1);
        final boolean gable = ax == HX0 || ax == HX1;
        if (ax >= HX0 && ax <= HX1 && az >= HZ0 && az <= HZ1)
            sink.set(x, y, z, inside ? wall : Mat.COBBLE);
        if (onWall) {
            for (int yy = y + 1; yy <= top; yy++) {
                int m = corner ? Mat.OAK_LOG : yy == y + 1 ? Mat.COBBLE : wall;
                if (!corner && yy == y + 2 && (gable ? (az - HZ0) % 3 == 0 : (ax - HX0) % 3 == 1))
                    m = h01(f.seed, x, yy, z) < 0.5f ? Mat.GLASS : Mat.AIR; // broken windows
                if (!gable && az == HZ1 && ax == (HX0 + HX1) / 2 && yy <= y + 2)
                    m = Mat.AIR; // the door
                sink.set(x, yy, z, m);
            }
            // gable ends close the roof's triangle
            if (gable)
                for (int yy = top + 1; yy < top + 1 + (HZ1 - HZ0) / 2 - Math.abs(az - mid); yy++)
                    sink.set(x, yy, z, wall);
        } else if (inside) {
            if (ax == HX0 + 1 && az == HZ0 + 1)
                sink.set(x, y + 1, z, Mat.loot(Mat.CHEST, dirZ(f, true), Mat.LOOT_HOUSE));
            else if (ax == HX0 + 2 && az == HZ0 + 1)
                sink.set(x, y + 1, z, Mat.CRAFTING);
            else if (ax == HX1 - 1 && az == HZ0 + 1)
                sink.set(x, y + 1, z, Mat.facing(Mat.FURNACE, dirZ(f, true)));
            else if (h01(f.seed, x, 8, z) < 0.05f)
                sink.set(x, top, z, Mat.COBWEB);
            else if (h01(f.seed, x, 9, z) < 0.1f)
                sink.set(x, y + 1, z, Mat.MOSS_CARPET);
        }
        // the roof: stairs up both slopes to a ridge along x, one block of overhang all round
        final int e = Math.abs(az - mid); // 0 at the ridge
        final int ry = top + (HZ1 - HZ0) / 2 + 1 - e;
        if (h01(f.seed, x, 10, z) < 0.07f)
            return; // a hole
        if (e == 0)
            sink.set(x, ry, z, f.spruce ? Mat.SPRUCE_SLAB : Mat.DARK_OAK_SLAB);
        else
            sink.set(x, ry, z, Mat.facing(roof, dirZ(f, az < mid)));
    }

    /** A big barn: red or dark timber walls, a steep roof along x, wide doors in both ends, hay inside. */
    private static void barn(final Civ.Farm f, final int x, final int z, final int ax, final int az, final int y, final Mat.Sink sink) {
        final int wall = f.redBarn ? Mat.RED_TERRACOTTA : Mat.DARK_OAK, frame = Mat.STRIPPED_SPRUCE_LOG;
        final int mid = (BZ0 + BZ1) / 2, half = (BZ1 - BZ0) / 2, top = y + 6;
        final boolean in = ax > BX0 && ax < BX1 && az > BZ0 && az < BZ1;
        final boolean walls = ax >= BX0 && ax <= BX1 && az >= BZ0 && az <= BZ1;
        if (walls)
            sink.set(x, y, z, Mat.SPRUCE);
        final boolean end = ax == BX0 || ax == BX1;
        if (walls && !in) {
            final boolean post = (ax - BX0) % 4 == 0 && !end || (az == BZ0 || az == BZ1) && end;
            for (int yy = y + 1; yy <= top; yy++) {
                int m = post ? frame : wall;
                if (end && Math.abs(az - mid) <= 2 && yy <= y + 4)
                    m = Mat.AIR; // the big doors, long gone
                else if (!post && h01(f.seed, x, yy, z) < 0.04f)
                    m = Mat.AIR; // missing boards
                sink.set(x, yy, z, m);
            }
            if (end)
                for (int yy = top + 1; yy <= top + half - Math.abs(az - mid); yy++)
                    if (!(Math.abs(az - mid) <= 1 && yy == top + half - 2)) // the hay loft door
                        sink.set(x, yy, z, wall);
        } else if (in) {
            final float hr = h01(f.seed, x >> 1, 11, z >> 1);
            if (ax == BX0 + 2 && az == BZ0 + 1 || ax == BX1 - 2 && az == BZ1 - 1 && (f.seed & 1) == 0)
                sink.set(x, y + 1, z, Mat.loot(Mat.BARREL, dirZ(f, az < mid), Mat.LOOT_FARM));
            else if (Math.abs(az - mid) > 2 && hr < 0.35f)
                for (int yy = y + 1; yy <= y + 1 + (int) (hr * 6f); yy++)
                    sink.set(x, yy, z, Mat.HAY);
        }
        // the roof
        final int e = Math.abs(az - mid);
        final int ry = top + half + 1 - e;
        if (h01(f.seed, x, 12, z) < 0.05f)
            return;
        if (e == 0)
            sink.set(x, ry, z, Mat.DARK_OAK_SLAB);
        else
            sink.set(x, ry, z, Mat.facing(Mat.DARK_OAK_STAIRS, dirZ(f, az < mid)));
    }

    /** A round silo of stone bricks, its top crumbled. */
    private static void silo(final Civ.Farm f, final int x, final int z, final float d, final int y, final Mat.Sink sink) {
        final int top = y + SH - (int) (h01(f.seed, x, 13, z) * 4f);
        sink.set(x, y, z, Mat.COBBLE);
        if (d > SR - 0.5f) {
            for (int yy = y + 1; yy <= top; yy++) {
                final float r = h01(f.seed, x, yy, z);
                sink.set(x, yy, z, r < 0.15f ? Mat.MOSSY : r < 0.3f ? Mat.CRACKED : Mat.STONE_BRICKS);
            }
        } else if (h01(f.seed, x, 14, z) < 0.3f)
            sink.set(x, y + 1, z, Mat.HAY);
    }

    /** The far-terrain colour of a farm's ground. */
    static void color(final int kind, final float[] o) {
        switch (kind) {
            case WHEAT -> set(o, 0.74f, 0.64f, 0.30f);
            case CARROTS -> set(o, 0.34f, 0.52f, 0.20f);
            case POTATOES -> set(o, 0.42f, 0.50f, 0.24f);
            case BEETROOT -> set(o, 0.46f, 0.40f, 0.24f);
            case TRACK, YARD -> set(o, 0.50f, 0.43f, 0.31f);
            case FALLOW -> set(o, 0.44f, 0.56f, 0.27f);
            default -> set(o, 0.47f, 0.63f, 0.30f);
        }
    }

    private static void set(final float[] o, final float r, final float g, final float b) {
        o[0] = r;
        o[1] = g;
        o[2] = b;
    }

    /** Far-terrain stand-ins for the farm's buildings: centre x, z, half width, height, wall and roof colours, shape. */
    static void buildings(final Civ.Farm f, final TerrainModel.BuildingSink sink) {
        sink.building(wx(f, (HX0 + HX1) / 2), wz(f, (HZ0 + HZ1) / 2), 4.5f, 5f, f.spruce ? 0x6E5434 : 0xA0814F, 0x3E2B1A, 0);
        sink.building(wx(f, (BX0 + BX1) / 2), wz(f, (BZ0 + BZ1) / 2), 7f, 7f, f.redBarn ? 0x8E3B2C : 0x4A3420, 0x3A2A1A, 0);
        sink.building(wx(f, SX), wz(f, SZ), 3f, 14f, 0x8A8A86, 0x6A6A66, 2);
    }

    private FarmPlan() {}
}
