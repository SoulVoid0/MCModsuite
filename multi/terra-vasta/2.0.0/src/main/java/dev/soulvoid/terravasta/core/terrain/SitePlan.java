package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.planet.Climate;

/**
 * The lone buildings of the countryside, as a pure function of the building and the block position (like
 * {@link CityPlan}): log cabins and lodges in the woods, lookout towers, ruined stone cottages and chapels, shacks,
 * farm houses, mud-brick huts in dry country, service stations on the highways and hamlet wells. All abandoned: boards
 * and roof tiles missing, windows out, cobwebs, weeds; most still hold a chest or a barrel worth opening.
 * <p>
 * Buildings are drawn in their own coordinates: {@code a} across the front, {@code b} towards it (the front is at the
 * largest b), turned a quarter at a time so they face their lane.
 */
final class SitePlan {

    static final int CABIN = 0, LODGE = 1, LOOKOUT = 2, COTTAGE = 3, CHAPEL = 4, SHACK = 5, HOUSE = 6, ADOBE = 7, STATION = 8, WELL = 9;
    static final String[] NAMES = {"log cabin", "lodge", "lookout tower", "cottage ruin", "chapel ruin", "shack", "house", "mud-brick hut", "service station", "well"};
    private static final int[] HW = {7, 9, 5, 7, 8, 4, 8, 6, 9, 3}, HD = {7, 8, 5, 7, 11, 4, 8, 6, 9, 3};

    /** Half the plot's width (along the front) and depth. */
    static int halfWidth(final int kind) {
        return HW[kind];
    }

    static int halfDepth(final int kind) {
        return HD[kind];
    }

    private static float h01(final int seed, final int x, final int y, final int z) {
        return (Noise.hash3(seed, x, y, z) >>> 8) * 0x1.0p-24f;
    }

    /** One column being built: the building, the block, its place in the building and the ground's top block. */
    private record At(Civ.Site s, int x, int z, int a, int b, int y, Mat.Sink sink) {
        void set(final int up, final int code) {
            sink.set(x, y + up, z, code);
        }

        /** World direction of a local one: 0 back, 1 right (+a), 2 front (+b), 3 left. */
        int dir(final int local) {
            return local + s.rot & 3;
        }

        float r(final int k) {
            return h01(s.seed, x, k, z);
        }
    }

    /** Places the blocks of column (x, z) on the plot of building {@code s}. */
    static void build(final Civ.Site s, final int x, final int z, final Mat.Sink sink) {
        final int dx = x - s.x, dz = z - s.z;
        final int a, b;
        switch (s.rot) {
            case 0 -> { a = dx; b = dz; }
            case 1 -> { a = dz; b = -dx; }
            case 2 -> { a = -dx; b = -dz; }
            default -> { a = -dz; b = dx; }
        }
        if (Math.abs(a) > HW[s.kind] || Math.abs(b) > HD[s.kind])
            return;
        final At p = new At(s, x, z, a, b, s.ground - 1, sink);
        switch (s.kind) {
            case CABIN -> cabin(p);
            case LODGE -> lodge(p);
            case LOOKOUT -> lookout(p);
            case COTTAGE -> cottage(p);
            case CHAPEL -> chapel(p);
            case SHACK -> shack(p);
            case HOUSE -> house(p);
            case ADOBE -> adobe(p);
            case STATION -> station(p);
            default -> well(p);
        }
    }

    // ------------------------------------------------------------------ a house of any size

    /** Walls, roof and state of one house: half width, back and front wall, wall height, materials, decay 0..1. */
    private record House(int w, int b0, int b1, int h, int wall, int post, int roof, int slab, int floor, float decay, boolean roofed) {
        int mid() {
            return (b0 + b1) / 2;
        }

        int half() {
            return (b1 - b0) / 2;
        }

        boolean in(final int a, final int b) {
            return Math.abs(a) < w && b > b0 && b < b1;
        }

        boolean on(final int a, final int b) {
            return Math.abs(a) <= w && b >= b0 && b <= b1 && !in(a, b);
        }
    }

    private static boolean isLog(final int mat) {
        return mat == Mat.OAK_LOG || mat == Mat.SPRUCE_LOG || mat == Mat.DARK_OAK_LOG || mat == Mat.STRIPPED_SPRUCE_LOG;
    }

    /** How much of the wall at this place still stands (blocks). */
    private static int standing(final At p, final House h) {
        if (h.decay < 0.55f)
            return h.h;
        final float n = fbm(sub(p.s.seed, 1), p.x, 0f, p.z, 0f, 7, 2, 0.5f) * 0.5f + 0.5f;
        return Math.max(1, Math.min(h.h, Math.round(h.h * (1.25f - (h.decay - 0.4f) * 1.9f * n))));
    }

    /** Floor, walls with a door and windows, and a pitched roof with its ridge along the front. */
    private static void house(final At p, final House h) {
        final int a = p.a, b = p.b;
        final boolean in = h.in(a, b), on = h.on(a, b);
        if (in || on)
            p.set(0, on ? Mat.COBBLE : p.r(1) < 0.1f * h.decay ? Mat.COARSE_DIRT : h.floor);
        if (in || on)
            for (int y = 1; y <= h.h; y++)
                p.set(y, Mat.AIR);
        if (on) {
            final boolean front = b == h.b1, back = b == h.b0, side = Math.abs(a) == h.w, corner = side && (front || back);
            final int top = standing(p, h);
            for (int y = 1; y <= top; y++) {
                int m;
                if (corner)
                    m = h.post;
                else if (isLog(h.wall))
                    m = Mat.log(h.wall, p.dir(side ? 2 : 1));
                else
                    m = weathered(p, h.wall, y);
                if (front && a == 0 && y <= 2)
                    m = Mat.AIR; // the door, long gone
                else if (!corner && window(h, a, b, y))
                    m = h01(p.s.seed, p.x, 30 + y, p.z) < 0.35f ? Mat.GLASS : Mat.AIR;
                else if (!corner && h01(p.s.seed, p.x, 40 + y, p.z) < 0.05f * h.decay)
                    m = Mat.AIR;
                p.set(y, m);
            }
            if (side && h.roofed) // the gable ends
                for (int y = h.h + 1; y <= h.h + h.half() - Math.abs(b - h.mid()); y++)
                    p.set(y, isLog(h.wall) ? Mat.log(h.wall, p.dir(2)) : weathered(p, h.wall, y));
        } else if (in) {
            if (p.r(2) < 0.05f)
                p.set(h.h, Mat.COBWEB);
            else if (p.r(3) < 0.1f + 0.2f * h.decay)
                p.set(1, Mat.MOSS_CARPET);
        }
        if (h.roofed && Math.abs(a) <= h.w + 1 && b >= h.b0 - 1 && b <= h.b1 + 1) {
            if (fbm(sub(p.s.seed, 2), p.x, 0f, p.z, 0f, 6, 2, 0.5f) > 0.62f - 0.5f * h.decay)
                return; // a hole in the roof
            final int e = Math.abs(b - h.mid());
            final int y = h.h + 1 + h.half() - e;
            p.set(y, e == 0 ? h.slab : Mat.facing(h.roof, p.dir(b < h.mid() ? 2 : 0)));
        }
    }

    private static boolean window(final House h, final int a, final int b, final int y) {
        if (y != 2 && !(h.h > 5 && y == h.h - 1))
            return false;
        if (Math.abs(a) == h.w)
            return Math.floorMod(b - h.mid(), 4) == 2 || h.half() < 4 && b == h.mid();
        return Math.abs(a) >= 2 && Math.abs(a) < h.w - 1 && Math.abs(a) % 3 != 1;
    }

    private static int weathered(final At p, final int wall, final int y) {
        final float r = h01(p.s.seed, p.x, 50 + y, p.z);
        return switch (wall) {
            case Mat.STONE_BRICKS -> r < 0.25f ? Mat.CRACKED : r < 0.55f ? Mat.MOSSY : Mat.STONE_BRICKS;
            case Mat.COBBLE -> r < 0.4f ? Mat.MOSSY_COBBLE : r < 0.5f ? Mat.STONE_BRICKS : Mat.COBBLE;
            case Mat.BRICKS -> r < 0.05f ? Mat.MOSSY_COBBLE : Mat.BRICKS;
            case Mat.MUD_BRICKS -> r < 0.2f ? Mat.PACKED_MUD : Mat.MUD_BRICKS;
            default -> wall;
        };
    }

    /** A stone chimney standing in the wall at (ca, cb), up to {@code top}. */
    private static void chimney(final At p, final int ca, final int cb, final int top) {
        if (p.a == ca && p.b == cb)
            for (int y = 1; y <= top; y++)
                p.set(y, h01(p.s.seed, p.x, 60 + y, p.z) < 0.3f ? Mat.MOSSY_COBBLE : Mat.COBBLE);
    }

    /** The trodden way from the door to the edge of the plot, where the lane begins. */
    private static boolean path(final At p, final int from) {
        if (p.b < from || Math.abs(p.a) > 1)
            return false;
        final float r = p.r(4);
        p.set(0, r < 0.6f ? Mat.DIRT_PATH : r < 0.85f ? Mat.COARSE_DIRT : Mat.GRAVEL);
        return true;
    }

    private static void weeds(final At p, final float amount) {
        final float r = p.r(5);
        if (r < amount)
            p.set(1, p.s.zone == Climate.DRY ? (r < 0.1f * amount ? Mat.DEAD_BUSH : Mat.AIR) : r < 0.8f * amount ? Mat.SHORT_GRASS : Mat.FERN);
    }

    private static int logs(final Civ.Site s) {
        if (s.zone == Climate.CONTINENTAL || s.zone == Climate.POLAR)
            return Mat.SPRUCE_LOG;
        return h01(s.seed, 9, 1, 0) < 0.6f ? Mat.OAK_LOG : h01(s.seed, 9, 2, 0) < 0.5f ? Mat.SPRUCE_LOG : Mat.DARK_OAK_LOG;
    }

    private static float decay(final Civ.Site s) {
        return 0.15f + 0.4f * h01(s.seed, 9, 3, 0);
    }

    // ------------------------------------------------------------------ the buildings

    private static void cabin(final At p) {
        final int log = logs(p.s), a = p.a, b = p.b;
        final House h = new House(4, -5, 1, 3, log, log, log == Mat.OAK_LOG ? Mat.OAK_STAIRS : log == Mat.SPRUCE_LOG ? Mat.SPRUCE_STAIRS : Mat.DARK_OAK_STAIRS,
            log == Mat.OAK_LOG ? Mat.OAK_SLAB : log == Mat.SPRUCE_LOG ? Mat.SPRUCE_SLAB : Mat.DARK_OAK_SLAB, Mat.SPRUCE, decay(p.s), true);
        house(p, h);
        chimney(p, 4, -2, 8);
        // the porch
        if (Math.abs(a) <= 4 && b >= 2 && b <= 4) {
            if (p.r(6) > 0.08f)
                p.set(0, Mat.SPRUCE);
            if (b == 4 && (Math.abs(a) == 4 || Math.abs(a) == 2))
                for (int y = 1; y <= 2; y++)
                    p.set(y, Mat.SPRUCE_FENCE);
            if (b >= 3 && p.r(7) > 0.12f)
                p.set(3, h.slab);
            return;
        }
        if (path(p, 5))
            return;
        if (h.in(a, b)) {
            if (a == -3 && b == -4)
                p.set(1, Mat.loot(Mat.CHEST, p.dir(2), Mat.LOOT_CABIN));
            else if (a == -2 && b == -4)
                p.set(1, Mat.BOOKSHELF);
            else if (a == 3 && b == -4)
                p.set(1, Mat.CRAFTING);
            else if (a == 3 && b == -3)
                p.set(1, Mat.facing(Mat.FURNACE, p.dir(3)));
            else if (a == -3 && b == 0 && p.s.seed % 3 == 0)
                p.set(1, Mat.loot(Mat.BARREL, p.dir(2), Mat.LOOT_CABIN));
            return;
        }
        // firewood by the wall, a dead fire in front
        if (a == -6 && b >= -4 && b <= -1) {
            for (int y = 1; y <= 1 + (int) (2f * h01(p.s.seed, 8, b, 0)); y++)
                p.set(y, Mat.log(log, p.dir(1)));
        } else if (a == 5 && b == 5)
            p.set(1, Mat.CAMPFIRE);
        else if (!h.on(a, b) && Math.abs(a) > 5)
            weeds(p, 0.3f);
    }

    private static void lodge(final At p) {
        final int log = logs(p.s), a = p.a, b = p.b;
        final House h = new House(6, -6, 2, 4, log, log, Mat.DARK_OAK_STAIRS, Mat.DARK_OAK_SLAB, Mat.SPRUCE, decay(p.s), true);
        house(p, h);
        chimney(p, -6, -2, 11);
        chimney(p, -6, -1, 11);
        if (Math.abs(a) <= 6 && b >= 3 && b <= 5) {
            if (p.r(6) > 0.07f)
                p.set(0, Mat.SPRUCE);
            if (b == 5 && a % 3 == 0 && a != 0)
                for (int y = 1; y <= 3; y++)
                    p.set(y, Mat.SPRUCE_LOG);
            else if (b == 5 && Math.abs(a) > 1 && p.r(8) > 0.25f)
                p.set(1, Mat.fence(Mat.SPRUCE_FENCE, (p.dir(1) & 1) == 0, (p.dir(1) & 1) == 1, (p.dir(1) & 1) == 0, (p.dir(1) & 1) == 1));
            if (p.r(7) > 0.1f)
                p.set(4, Mat.DARK_OAK_SLAB);
            return;
        }
        if (path(p, 6))
            return;
        if (h.in(a, b)) {
            if (a == 5 && b == -5)
                p.set(1, Mat.loot(Mat.CHEST, p.dir(2), Mat.LOOT_CABIN));
            else if (a == 4 && b == -5)
                p.set(1, Mat.loot(Mat.BARREL, p.dir(2), Mat.LOOT_CABIN));
            else if (b == -5 && a >= -1 && a <= 1)
                for (int y = 1; y <= 2; y++)
                    p.set(y, Mat.BOOKSHELF);
            else if (a == -5 && b == -2)
                p.set(1, Mat.CAMPFIRE);
            else if (a == 5 && b == 0)
                p.set(1, Mat.CRAFTING);
            else if (a == 5 && b == -1)
                p.set(1, Mat.facing(Mat.FURNACE, p.dir(3)));
            else if (a == 0 && b >= -3 && b <= -2) // the table
                p.set(1, Mat.SPRUCE_SLAB);
            return;
        }
        if (!h.on(a, b) && Math.abs(a) > 7)
            weeds(p, 0.3f);
    }

    private static int towerHeight(final Civ.Site s) {
        return 13 + (int) (8f * h01(s.seed, 9, 4, 0));
    }

    private static void lookout(final At p) {
        final int a = p.a, b = p.b, t = towerHeight(p.s), aa = Math.abs(a), ab = Math.abs(b);
        if (aa == 3 && ab == 3) {
            for (int y = 0; y <= t + 3; y++)
                p.set(y, Mat.SPRUCE_LOG);
        } else if (a == 0 && b == 0) {
            for (int y = 0; y <= t; y++)
                p.set(y, Mat.SPRUCE_LOG);
        } else if (a == 0 && b == 1) {
            // the ladder, a few rungs missing low down
            for (int y = 1; y <= t; y++)
                p.set(y, Mat.facing(Mat.LADDER, p.dir(2)));
        } else if (aa <= 3 && ab <= 3) {
            if (aa == 3 || ab == 3)
                for (int y = 5; y < t; y += 5)
                    if (h01(p.s.seed, p.x, y, p.z) > 0.06f)
                        p.set(y, Mat.log(Mat.SPRUCE_LOG, p.dir(aa == 3 ? 2 : 1)));
            if (p.r(9) > 0.05f)
                p.set(t, Mat.SPRUCE);
        }
        // the cabin on top: a railing round the platform and a roof on the posts
        if (aa <= 4 && ab <= 4) {
            final boolean rim = aa == 4 || ab == 4;
            if (rim) {
                if (p.r(9) > 0.08f)
                    p.set(t, Mat.SPRUCE);
                if (p.r(10) > 0.2f)
                    p.set(t + 1, Mat.SPRUCE_FENCE);
            }
            if (p.r(11) > 0.12f)
                p.set(t + 4 + (Math.max(aa, ab) <= 2 ? 1 : 0), Mat.SPRUCE_SLAB);
        }
        if (a == -2 && b == -2)
            p.set(t + 1, Mat.loot(Mat.CHEST, p.dir(2), Mat.LOOT_OUTPOST));
        if (a == 2 && b == -2)
            p.set(t + 1, Mat.CRAFTING);
        if (!path(p, 3) && aa > 3)
            weeds(p, 0.3f);
    }

    private static void cottage(final At p) {
        final int a = p.a, b = p.b;
        final float k = h01(p.s.seed, 9, 5, 0);
        final House h = new House(5, -5, 3, 4, k < 0.6f ? Mat.COBBLE : Mat.STONE_BRICKS, Mat.STONE_BRICKS, Mat.SPRUCE_STAIRS, Mat.SPRUCE_SLAB, Mat.COBBLE,
            0.75f + 0.25f * h01(p.s.seed, 9, 6, 0), false);
        house(p, h);
        chimney(p, 5, -1, 7);
        if (h.in(a, b)) {
            // fallen roof beams and stones, saplings of weeds between them
            final float n = fbm(sub(p.s.seed, 3), p.x, 0f, p.z, 0f, 5, 2, 0.5f);
            if (a == -4 && b == -4)
                p.set(1, Mat.loot(Mat.CHEST, p.dir(2), Mat.LOOT_RUIN));
            else if (a == -3 && b == -4)
                p.set(1, Mat.COBWEB);
            else if (b == -1 && p.r(12) < 0.7f)
                p.set(1, Mat.log(Mat.SPRUCE_LOG, p.dir(1)));
            else if (n > 0.2f)
                p.set(1, n > 0.32f ? Mat.COBBLE : Mat.COBBLE_SLAB);
            else
                weeds(p, 0.3f);
            return;
        }
        if (!h.on(a, b) && !path(p, 4)) {
            if (p.r(13) < 0.05f)
                p.set(1, Mat.MOSSY_COBBLE);
            else
                weeds(p, 0.4f);
        }
    }

    private static void chapel(final At p) {
        final int a = p.a, b = p.b, aa = Math.abs(a);
        final float ruin = 0.35f + 0.55f * h01(p.s.seed, 9, 6, 0);
        final boolean in = aa < 5 && b > -9 && b < 7, on = aa <= 5 && b >= -9 && b <= 7 && !in;
        final int wallH = 6;
        if (in || on) {
            final float r = p.r(1);
            p.set(0, r < 0.25f ? Mat.MOSSY : r < 0.45f ? Mat.CRACKED : r < 0.55f ? Mat.MOSS : Mat.STONE_BRICKS);
            for (int y = 1; y <= wallH; y++)
                p.set(y, Mat.AIR);
        }
        final float n = fbm(sub(p.s.seed, 1), p.x, 0f, p.z, 0f, 9, 2, 0.5f) * 0.5f + 0.5f;
        if (on) {
            final boolean front = b == 7, back = b == -9, side = aa == 5;
            final int gable = front || back ? wallH + 5 - aa : wallH;
            final int top = Math.max(1, Math.round(gable * Math.min(1f, 1.35f - ruin * 1.5f * n)));
            for (int y = 1; y <= top; y++) {
                int m = weathered(p, Mat.STONE_BRICKS, y);
                if (front && aa <= 1 && y <= 3 && !(aa == 1 && y == 3))
                    m = Mat.AIR; // the doorway
                else if (side && Math.floorMod(b, 4) == 1 && b > -8 && b < 6 && y >= 2 && y <= 4)
                    m = h01(p.s.seed, p.x, 30 + y, p.z) < 0.25f ? Mat.GLASS_CYAN : Mat.AIR;
                else if (back && a == 0 && y >= 4 && y <= 7)
                    m = h01(p.s.seed, p.x, 30 + y, p.z) < 0.5f ? Mat.GLASS_CYAN : Mat.AIR;
                p.set(y, m);
            }
        }
        // what is left of the roof, its ridge along the nave
        if (aa <= 6 && b >= -9 && b <= 7 && n > 0.3f + 0.4f * ruin)
            p.set(wallH + 1 + 5 - aa, aa == 0 ? Mat.STONE_BRICK_SLAB : Mat.facing(Mat.STONE_BRICK_STAIRS, p.dir(a < 0 ? 1 : 3)));
        if (in) {
            if (a == 0 && b == -8)
                p.set(1, Mat.loot(Mat.CHEST, p.dir(2), Mat.LOOT_RUIN));
            else if (aa <= 1 && b == -7)
                p.set(1, Mat.SMOOTH_STONE);
            else if (aa >= 1 && aa <= 3 && b >= -4 && b <= 4 && Math.floorMod(b, 2) == 0 && p.r(12) > 0.3f)
                p.set(1, Mat.facing(Mat.SPRUCE_STAIRS, p.dir(2))); // pews
            else if (p.r(13) < 0.1f)
                p.set(1, Mat.COBBLE);
            else if (p.r(14) < 0.2f)
                p.set(1, Mat.MOSS_CARPET);
            return;
        }
        if (on || path(p, 8))
            return;
        // graves along the sides
        if (aa == 7 && Math.floorMod(b, 3) == 0 && b < 6 && p.r(15) < 0.7f)
            p.set(1, p.r(16) < 0.5f ? Mat.MOSSY_COBBLE_WALL : Mat.STONE_BRICK_WALL);
        else if (aa > 5)
            weeds(p, 0.35f);
    }

    private static void shack(final At p) {
        final int a = p.a, b = p.b, aa = Math.abs(a);
        final boolean in = aa < 3 && b > -3 && b < 2, on = aa <= 3 && b >= -3 && b <= 2 && !in;
        final int wall = h01(p.s.seed, 9, 1, 0) < 0.5f ? Mat.OAK : Mat.SPRUCE;
        if (in || on)
            p.set(0, p.r(1) < 0.3f ? Mat.COARSE_DIRT : wall);
        if (on) {
            final boolean corner = aa == 3 && (b == -3 || b == 2);
            for (int y = 1; y <= 3; y++) {
                int m = corner ? Mat.SPRUCE_LOG : wall;
                if (b == 2 && a == 0 && y <= 2 || !corner && h01(p.s.seed, p.x, 40 + y, p.z) < 0.14f || y == 2 && aa == 3 && b == 0)
                    m = Mat.AIR;
                p.set(y, m);
            }
        } else if (in) {
            for (int y = 1; y <= 3; y++)
                p.set(y, Mat.AIR);
            if (a == 2 && b == -2)
                p.set(1, Mat.loot(Mat.BARREL, p.dir(2), Mat.LOOT_CABIN));
            else if (a == -2 && b == -2)
                p.set(1, Mat.CRAFTING);
            else if (p.r(2) < 0.12f)
                p.set(3, Mat.COBWEB);
        }
        // a lean-to roof, a step higher at the front
        if (aa <= 4 && b >= -4 && b <= 3 && p.r(3) > 0.13f)
            p.set(b >= 0 ? 5 : 4, b == -1 ? wall : wall == Mat.OAK ? Mat.OAK_SLAB : Mat.SPRUCE_SLAB);
        if (on && b >= 0 && p.r(3) > 0.13f)
            p.set(4, wall);
        if (!in && !on && !path(p, 3))
            weeds(p, 0.35f);
    }

    /** Roofs of the lone houses: stairs, slab of the ridge, and the colour from afar. */
    private static final int[][] ROOF = {{Mat.DARK_OAK_STAIRS, Mat.DARK_OAK_SLAB, 0x42301A}, {Mat.SPRUCE_STAIRS, Mat.SPRUCE_SLAB, 0x735531}, {Mat.BRICK_STAIRS, Mat.BRICK_SLAB, 0x966153},
        {Mat.STONE_BRICK_STAIRS, Mat.STONE_BRICK_SLAB, 0x7A7A7A}, {Mat.DEEPSLATE_STAIRS, Mat.DEEPSLATE_SLAB, 0x363637}, {Mat.OAK_STAIRS, Mat.OAK_SLAB, 0xA2834F},
        {Mat.PRISMARINE_STAIRS, Mat.PRISMARINE_SLAB, 0x335B4B}};
    private static final int[] HOME = {Mat.OAK, Mat.SPRUCE, Mat.BIRCH, Mat.DARK_OAK, Mat.WHITE_TERRACOTTA, Mat.BRICKS, Mat.CALCITE, Mat.STONE_BRICKS, Mat.YELLOW_TERRACOTTA, Mat.TUFF_BRICKS,
        Mat.LIGHT_BLUE_TERRACOTTA, Mat.RED_TERRACOTTA, Mat.MUD_BRICKS};

    /** The walls of a lone house; every other one is painted. */
    private static int homeWall(final Civ.Site s) {
        final float k = h01(s.seed, 9, 5, 0), r = h01(s.seed, 9, 11, 0);
        return r < 0.5f ? Mat.paint(Mat.PAINT, Mat.design(s.seed >>> 4, s.seed >>> 9, s.seed >>> 14, r < 0.3f ? Mat.PLAIN : Mat.FADED), 0) : HOME[(int) (k * HOME.length)];
    }

    private static void house(final At p) {
        final int a = p.a, b = p.b;
        final float k = h01(p.s.seed, 9, 5, 0);
        final int wall = homeWall(p.s), roof = (int) (h01(p.s.seed, 9, 8, 0) * ROOF.length), post = (int) (h01(p.s.seed, 9, 10, 0) * 3f);
        final boolean tall = h01(p.s.seed, 9, 7, 0) < 0.55f;
        final House h = new House(5, -6, 2, tall ? 7 : 4, wall, post == 0 ? Mat.DARK_OAK_LOG : post == 1 ? Mat.OAK_LOG : Mat.SPRUCE_LOG, ROOF[roof][0], ROOF[roof][1],
            k < 0.5f ? Mat.OAK : k < 0.8f ? Mat.SPRUCE : Mat.BIRCH, decay(p.s), true);
        house(p, h);
        chimney(p, -5, -2, h.h + 7);
        if (h.in(a, b)) {
            if (tall) {
                // the upper floor, reached by a ladder on the back wall
                if (a == 3 && b == -5) {
                    for (int y = 1; y <= 4; y++)
                        p.set(y, Mat.facing(Mat.LADDER, p.dir(2)));
                    return;
                }
                if (p.r(9) > 0.12f * h.decay * 2f)
                    p.set(4, Mat.SPRUCE);
                if (a == -4 && b == -5)
                    p.set(5, Mat.loot(Mat.CHEST, p.dir(2), Mat.LOOT_HOUSE));
                else if (a == -3 && b == -5)
                    p.set(5, Mat.BOOKSHELF);
            }
            if (a == -4 && b == -5 && !tall)
                p.set(1, Mat.loot(Mat.CHEST, p.dir(2), Mat.LOOT_HOUSE));
            else if (a == 4 && b == -4)
                p.set(1, Mat.facing(Mat.FURNACE, p.dir(3)));
            else if (a == 4 && b == -3)
                p.set(1, Mat.CRAFTING);
            else if (a == 4 && b == 0)
                p.set(1, Mat.loot(Mat.BARREL, p.dir(3), Mat.LOOT_HOUSE));
            return;
        }
        if (h.on(a, b) || path(p, 3))
            return;
        // the garden fence, most of it standing
        final boolean fa = Math.abs(a) == 8, fb = Math.abs(b) == 8;
        if ((fa || fb) && p.r(10) > 0.2f) {
            final boolean x = (p.dir(1) & 1) == 1; // local a runs along world x
            final boolean la = fb, lb = fa;
            p.set(1, Mat.fence(Mat.OAK_FENCE, x ? lb : la, x ? la : lb, x ? lb : la, x ? la : lb));
        } else if (Math.abs(a) > 6 || b > 3)
            weeds(p, 0.35f);
    }

    private static void adobe(final At p) {
        final int a = p.a, b = p.b, aa = Math.abs(a);
        final boolean in = aa < 4 && b > -4 && b < 3, on = aa <= 4 && b >= -4 && b <= 3 && !in;
        final float dec = decay(p.s);
        if (in || on)
            p.set(0, p.r(1) < 0.3f ? Mat.COARSE_DIRT : Mat.PACKED_MUD);
        if (on) {
            final float n = fbm(sub(p.s.seed, 1), p.x, 0f, p.z, 0f, 7, 2, 0.5f) * 0.5f + 0.5f;
            final int top = Math.max(2, Math.round(5f * Math.min(1f, 1.3f - dec * 1.4f * n)));
            for (int y = 1; y <= top; y++) {
                int m = weathered(p, Mat.MUD_BRICKS, y);
                if (b == 3 && a == 0 && y <= 2 || y == 2 && (aa == 4 && b == 0 || b == 3 && aa == 2))
                    m = Mat.AIR;
                p.set(y, m);
            }
        } else if (in) {
            for (int y = 1; y <= 3; y++)
                p.set(y, Mat.AIR);
            if (a == -3 && b == -3)
                p.set(1, Mat.loot(Mat.CHEST, p.dir(2), Mat.LOOT_RUIN));
            else if (a == 3 && b == -3)
                p.set(1, Mat.loot(Mat.BARREL, p.dir(2), Mat.LOOT_CABIN));
            else if (a == 3 && b == 1)
                p.set(1, Mat.facing(Mat.FURNACE, p.dir(3)));
            if (fbm(sub(p.s.seed, 2), p.x, 0f, p.z, 0f, 6, 2, 0.5f) < 0.45f - 0.6f * dec)
                p.set(4, (b & 1) == 0 ? Mat.log(Mat.SPRUCE_LOG, p.dir(1)) : Mat.PACKED_MUD);
        } else if (aa == 5 && (b & 1) == 0 && b > -4 && b < 3)
            p.set(4, Mat.log(Mat.SPRUCE_LOG, p.dir(1))); // beam ends
        else if (!path(p, 4))
            weeds(p, 0.25f);
    }

    private static void station(final At p) {
        final int a = p.a, b = p.b, aa = Math.abs(a);
        // the forecourt: cracked asphalt with weeds in it
        final float n = fbm(sub(p.s.seed, 4), p.x, 0f, p.z, 0f, 14, 2, 0.5f), r = p.r(1);
        p.set(0, n > 0.3f ? (r < 0.5f ? Mat.GRASS : Mat.MOSS) : n > 0.18f ? (r < 0.5f ? Mat.GRAVEL : Mat.COARSE_DIRT) : Mat.GRAY_CONCRETE);
        if (n > 0.3f && p.r(2) < 0.4f)
            p.set(1, Mat.SHORT_GRASS);
        // the shop at the back
        final boolean in = aa < 7 && b > -8 && b < -2, on = aa <= 7 && b >= -8 && b <= -2 && !in;
        if (in || on) {
            p.set(0, Mat.SMOOTH_STONE);
            for (int y = 1; y <= 4; y++)
                p.set(y, Mat.AIR);
            if (p.r(3) > 0.08f)
                p.set(5, on ? Mat.RED_CONCRETE : Mat.LIGHT_GRAY_CONCRETE);
            if (on)
                for (int y = 1; y <= 4; y++) {
                    final boolean corner = aa == 7 && (b == -8 || b == -2);
                    int m = corner || y == 4 || b == -8 ? Mat.WHITE_CONCRETE : y == 1 ? Mat.RED_CONCRETE : h01(p.s.seed, p.x, 30 + y, p.z) < 0.4f ? Mat.GLASS : Mat.AIR;
                    if (b == -2 && aa <= 1 && y <= 3)
                        m = Mat.AIR;
                    else if (!corner && h01(p.s.seed, p.x, 40 + y, p.z) < 0.06f)
                        m = Mat.AIR;
                    p.set(y, m);
                }
            else if (a == -5 && b == -7)
                p.set(1, Mat.loot(Mat.CHEST, p.dir(2), Mat.LOOT_STATION));
            else if (a == 5 && b == -7)
                p.set(1, Mat.loot(Mat.BARREL, p.dir(2), Mat.LOOT_STATION));
            else if (b == -5 && aa >= 2 && aa <= 5) // shelves
                for (int y = 1; y <= 2; y++)
                    p.set(y, h01(p.s.seed, p.x, 45 + y, p.z) < 0.25f ? Mat.AIR : Mat.BOOKSHELF);
            else if (p.r(4) < 0.06f)
                p.set(4, Mat.COBWEB);
            return;
        }
        // the canopy over the pumps
        if (aa <= 6 && b >= 1 && b <= 7) {
            final boolean post = aa == 5 && (b == 2 || b == 6);
            if (post)
                for (int y = 1; y <= 5; y++)
                    p.set(y, Mat.LIGHT_GRAY_CONCRETE);
            if (fbm(sub(p.s.seed, 5), p.x, 0f, p.z, 0f, 9, 2, 0.5f) < 0.3f || post)
                p.set(6, aa == 6 || b == 1 || b == 7 ? Mat.RED_CONCRETE : Mat.WHITE_CONCRETE);
            if (aa == 2 && (b == 3 || b == 5)) {
                p.set(1, Mat.RED_CONCRETE);
                p.set(2, Mat.IRON_BARS);
            }
        }
    }

    private static void well(final At p) {
        final int aa = Math.abs(p.a), ab = Math.abs(p.b);
        if (aa > 1 || ab > 1) {
            if (p.r(1) < 0.35f)
                p.set(0, p.r(2) < 0.5f ? Mat.COBBLE : Mat.GRAVEL);
            else
                weeds(p, 0.25f);
            return;
        }
        if (aa == 0 && ab == 0) {
            for (int y = 0; y >= -7; y--)
                p.set(y, y > -3 ? Mat.AIR : Mat.WATER);
            p.set(-8, Mat.COBBLE);
        } else {
            for (int y = 1; y >= -8; y--)
                p.set(y, h01(p.s.seed, p.x, 40 + y, p.z) < 0.4f ? Mat.MOSSY_COBBLE : Mat.COBBLE);
            if (aa == 1 && ab == 1)
                for (int y = 2; y <= 3; y++)
                    p.set(y, Mat.SPRUCE_FENCE);
        }
        if (p.r(3) > 0.15f)
            p.set(4, Mat.SPRUCE_SLAB);
    }

    // ------------------------------------------------------------------ far terrain

    /** Far-terrain stand-in for a building, at least {@code minHeight} tall. False stops the search. */
    static boolean far(final Civ.Site s, final float minHeight, final TerrainModel.BuildingSink sink) {
        final float hgt = switch (s.kind) {
            case CABIN -> 6f;
            case LODGE -> 8f;
            case LOOKOUT -> towerHeight(s) + 5f;
            case COTTAGE -> 3.5f;
            case CHAPEL -> 9f;
            case HOUSE -> 9f;
            case STATION -> 6f;
            case WELL -> 4f;
            default -> 5f;
        };
        if (hgt < minHeight)
            return true;
        final int wood = logs(s) == Mat.SPRUCE_LOG ? 0x4A3520 : 0x6B5434;
        return switch (s.kind) {
            case CABIN -> sink.building(s.x, s.z, 4f, hgt, wood, 0x4A3822, 0);
            case LODGE -> sink.building(s.x, s.z, 5.5f, hgt, wood, 0x3A2A1A, 0);
            case LOOKOUT -> sink.building(s.x, s.z, 3f, hgt, 0x5A4228, 0x6B5434, 1);
            case COTTAGE, CHAPEL -> sink.building(s.x, s.z, s.kind == COTTAGE ? 4.5f : 6f, hgt, 0x76786E, 0x66685E, s.kind == COTTAGE ? 1 : 0);
            case ADOBE -> sink.building(s.x, s.z, 4f, hgt, 0x8A6A4E, 0x7A5C42, 1);
            case STATION -> sink.building(s.x, s.z, 6f, hgt, 0xB8B8B4, 0x9A3A34, 1);
            case WELL -> sink.building(s.x, s.z, 1.5f, hgt, 0x76786E, 0x5A4228, 1);
            case HOUSE -> sink.building(s.x, s.z, 5f, hgt, PlanetTerrain.rgb(homeWall(s)), ROOF[(int) (h01(s.seed, 9, 8, 0) * ROOF.length)][2], 0);
            default -> sink.building(s.x, s.z, 3f, hgt, 0x7A6040, 0x42301A, 0);
        };
    }

    private SitePlan() {}
}
