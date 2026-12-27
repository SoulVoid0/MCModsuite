package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.Arrays;

import dev.soulvoid.terravasta.core.noise.Noise;

/**
 * The blocks of the abandoned roads and fences, as a pure function of the position. Highways are 18 blocks of cracked
 * asphalt with a double yellow line, lane marks and what is left of the guard rails; country roads are 7 wide, lanes
 * 3. Lanes, side roads and the streets of small towns are gravel. All of them are broken up: moss and grass grow over some stretches, others have crumbled to gravel and
 * cobble, there are potholes and ragged edges. Over water and deep hollows they run on bridges with piers, some of
 * whose deck has fallen in.
 */
final class RoadPlan {

    private static float h01(final int seed, final int x, final int y, final int z) {
        return (Noise.hash3(seed, x, y, z) >>> 8) * 0x1.0p-24f;
    }

    /** True where the ground (column height, top block Y) has dropped away under a road bed: the road needs a deck there. */
    static boolean gone(final float ground, final int y, final float bed) {
        // the second case is the lip of a river bank, where the blocks already slope off under a level column
        return Math.min(ground, y + 1f) < bed - 1.2f || y + 1f < bed - 0.7f && y < ground - 1.5f;
    }

    /**
     * The road surface at a column whose top block is at {@code y}.
     *
     * @param across signed distance from the middle of the road
     * @param along  distance along it
     * @param gravel laid with gravel, not asphalt
     * @param deck   on a bridge: no potholes, nothing grows through
     */
    static void surface(final int s, final int x, final int y, final int z, final int cls, final boolean gravel, final float across, final float along, final boolean deck,
                        final Mat.Sink sink) {
        final float r = h01(s, x, 1, z), r2 = h01(s, x, 2, z);
        // growth and wear come in patches; the edges go first
        final float edge = smoothstep(0.55f, 1f, Math.abs(across) / RoadNet.HALF[cls]);
        final float green = fbm(sub(s, 1), x, 0f, z, 0f, 46, 3, 0.5f) + 0.16f * edge + 0.22f * (r - 0.5f);
        final float worn = fbm(sub(s, 2), x, 0f, z, 0f, 27, 3, 0.5f) + 0.12f * edge + 0.18f * (r2 - 0.5f);
        if (gravel) {
            // two wheel tracks, and between them and at the edges what has grown up since; washed out to dirt and stones in places
            final float a = Math.abs(across), track = cls == RoadNet.LANE ? 0.6f : 1.6f;
            final float grown = green + (a < 0.4f * track ? 0.10f : 0f) + (a > RoadNet.HALF[cls] - 0.9f ? 0.12f : 0f);
            final int m = !deck && grown > 0.30f ? (r < 0.6f ? Mat.GRASS : r < 0.85f ? Mat.COARSE_DIRT : Mat.MOSS)
                : worn > 0.24f && r2 < 0.45f ? (r < 0.6f ? Mat.COARSE_DIRT : r < 0.85f ? Mat.COBBLE : Mat.ANDESITE) : r2 < 0.05f ? Mat.COBBLE : r2 < 0.09f ? Mat.ANDESITE : Mat.GRAVEL;
            sink.set(x, y, z, m);
            if (m == Mat.GRASS && r2 < 0.35f)
                sink.set(x, y + 1, z, Mat.SHORT_GRASS);
            return;
        }
        if (!deck && green > 0.31f) {
            final int m = r < 0.42f ? Mat.MOSS : r < 0.75f ? Mat.GRASS : r < 0.9f ? Mat.COARSE_DIRT : Mat.GRAVEL;
            sink.set(x, y, z, m);
            if (m == Mat.GRASS || m == Mat.MOSS) {
                if (r2 < 0.4f)
                    sink.set(x, y + 1, z, r2 < 0.32f ? Mat.SHORT_GRASS : Mat.FERN);
                else if (r2 < 0.5f)
                    sink.set(x, y + 1, z, Mat.MOSS_CARPET);
            }
            return;
        }
        if (worn > 0.26f) {
            if (!deck && worn > 0.42f && r < 0.8f) { // a pothole
                sink.set(x, y - 1, z, r < 0.5f ? Mat.GRAVEL : Mat.COARSE_DIRT);
                sink.set(x, y, z, Mat.AIR);
                return;
            }
            // loose stones here and there; the road keeps its colour
            sink.set(x, y, z, r2 >= 0.18f ? Mat.GRAY_CONCRETE : r < 0.6f ? Mat.GRAVEL : r < 0.85f ? Mat.COBBLE : Mat.MOSSY_COBBLE);
            return;
        }
        int m;
        final float a = Math.abs(across);
        if (cls == RoadNet.HIGHWAY) {
            if (a < 1f)
                m = Mat.YELLOW_CONCRETE;
            else if (a > 4f && a < 5f && mod(along, 14f) < 6f)
                m = Mat.WHITE_CONCRETE;
            else
                m = Mat.GRAY_CONCRETE;
        } else
            m = a < 0.5f && mod(along, 10f) < 4f ? Mat.WHITE_CONCRETE : Mat.GRAY_CONCRETE;
        // paint wears off
        if ((m == Mat.YELLOW_CONCRETE || m == Mat.WHITE_CONCRETE) && (r2 < 0.22f || green > 0.2f))
            m = Mat.GRAY_CONCRETE;
        sink.set(x, y, z, m);
        if (r2 < 0.045f || green > 0.24f && r2 < 0.3f)
            sink.set(x, y + 1, z, Mat.MOSS_CARPET);
    }

    private static float mod(final float a, final float b) {
        return a - b * (float) Math.floor(a / b);
    }

    /** Builds the road at a column {@code h} found it on. {@code water}: the water surface there, NaN if dry. */
    static void build(final int s, final TerrainModel model, final Civ civ, final int x, final int z, final Civ.RoadHit h, final float ground, final float water,
                      final Mat.Sink sink) {
        final int c = h.cls;
        final float half = RoadNet.HALF[c], bed = h.y[c], v = h.v[c], along = h.along[c];
        final boolean wet = water > ground;
        // the ground as it is really built: it slopes down for a few blocks where a bridge begins
        final int y = model.top(x, z);
        if (wet || gone(ground, y, bed)) {
            bridge(s, civ, x, z, c, h.gravel[c], v, along, Math.max(Math.round(bed), wet ? (int) Math.ceil(water) + 2 : Integer.MIN_VALUE) - 1,
                wet ? ground : Math.min(ground, y + 1f), sink);
            return;
        }
        for (int up = 1; up <= 3; up++)
            sink.set(x, y + up, z, Mat.AIR);
        surface(s, x, y, z, c, h.gravel[c], v, along, false, sink);
        // guard rails along the highways, open where another road comes in
        if (c == RoadNet.HIGHWAY && model.column(x, z).city == 0 && rail(s, civ, x, z, null))
            sink.set(x, y + 1, z, Mat.fence(Mat.ANDESITE_WALL, rail(s, civ, x, z - 1, null), rail(s, civ, x + 1, z, null), rail(s, civ, x, z + 1, null),
                rail(s, civ, x - 1, z, null)));
    }

    /**
     * A road under the land: a lined tube with its bed on the road's grade. {@code c}: the class of the road; columns just
     * past its surface get the wall. Where the land lies lower than the roof the tube is open: its portal.
     */
    static void tunnel(final int s, final TerrainModel model, final int x, final int z, final Civ.RoadHit h, final int c, final int sea, final Mat.Sink sink) {
        final float half = RoadNet.HALF[c], a = Math.abs(h.v[c]);
        final int y = Math.max(Math.round(h.y[c]), sea + 2) - 1, top = model.top(x, z);
        final int roof = y + (c == RoadNet.HIGHWAY ? a < 5f ? 7 : a < 7.2f ? 6 : 5 : c == RoadNet.COUNTRY ? a < 2.2f ? 5 : 4 : 3);
        if (h.d[c] > half) {
            for (int py = y - 1; py <= roof + 1 && py <= top; py++)
                sink.set(x, py, z, lining(s, x, py, z));
            return;
        }
        sink.set(x, y - 1, z, lining(s, x, y - 1, z));
        surface(s, x, y, z, c, h.gravel[c], h.v[c], h.along[c], true, sink);
        // a row of lamps down the middle (one down each side of a highway); in most stretches they are long gone
        final boolean lamp = top > roof && mod(h.along[c], 14f) < 1f && Math.abs(c == RoadNet.HIGHWAY ? a - 3.5f : h.v[c]) < 0.5f
            && fbm(sub(s, 9), x, 0f, z, 0f, 60, 2, 0.5f) > 0.02f && h01(s, x, 11, z) < 0.6f;
        // rubble where some of the lining has come down
        final float fallen = fbm(sub(s, 8), x, 0f, z, 0f, 13, 2, 0.5f);
        final int heap = top > roof && fallen > 0.4f ? 1 + (int) ((fallen - 0.4f) * 9f) : 0;
        for (int py = y + 1; py <= roof; py++) {
            final float r = h01(s, x, py, z);
            if (py - y <= heap)
                sink.set(x, py, z, r < 0.4f ? Mat.COBBLE : r < 0.65f ? Mat.GRAVEL : r < 0.85f ? Mat.MOSSY_COBBLE : Mat.CRACKED);
            else if (lamp && py == roof)
                sink.set(x, py, z, Mat.LANTERN);
            else if (py <= top + 2)
                sink.set(x, py, z, py == roof && top > roof && r < 0.05f ? Mat.COBWEB : Mat.AIR);
        }
        if (top > roof)
            sink.set(x, roof + 1, z, lining(s, x, roof + 1, z));
    }

    private static int lining(final int s, final int x, final int y, final int z) {
        final float r = h01(s, x, y, z);
        return r < 0.16f ? Mat.CRACKED : r < 0.34f ? Mat.MOSSY : r < 0.38f ? Mat.COBBLE : Mat.STONE_BRICKS;
    }

    /** True if a piece of guard rail (or bridge parapet, {@code cls} given) stands at (x, z). */
    private static boolean rail(final int s, final Civ civ, final int x, final int z, final Integer cls) {
        final Civ.RoadHit h = HIT.get();
        Civ.roads(civ.tile(x, z), x, z, h);
        final int c = cls == null ? RoadNet.HIGHWAY : cls;
        if (h.cls != c || h.d[c] > RoadNet.HALF[c] || Math.abs(h.v[c]) < RoadNet.HALF[c] - 1f)
            return false;
        for (int k = 0; k < 3; k++)
            if (k != c && h.d[k] < RoadNet.HALF[k] + 1.5f)
                return false;
        final float gone = fbm(sub(s, 3), x, 0f, z, 0f, cls == null ? 70 : 22, 2, 0.5f);
        return cls == null ? gone > 0.02f && h01(s, x, 4, z) > 0.07f : gone < 0.32f;
    }

    private static final ThreadLocal<Civ.RoadHit> HIT = ThreadLocal.withInitial(Civ.RoadHit::new);

    private static void bridge(final int s, final Civ civ, final int x, final int z, final int c, final boolean gravel, final float v, final float along, final int y, final float ground,
                               final Mat.Sink sink) {
        final float half = RoadNet.HALF[c];
        // parts of the deck have fallen in, rarely all across it
        final boolean hole = ground < y - 4f && fbm(sub(s, 5), x, 0f, z, 0f, 15, 2, 0.5f) > 0.36f;
        final int floor = (int) Math.floor(ground) - 3;
        if (c == RoadNet.LANE) {
            if (!hole)
                sink.set(x, y, z, Mat.SPRUCE); // planks: gravel would not stay up
            if (Math.abs(v) > half - 0.8f && mod(along, 8f) < 1f)
                for (int py = y + 1; py > floor && py > y - 40; py--)
                    sink.set(x, py, z, py == y + 1 ? Mat.SPRUCE_FENCE : Mat.SPRUCE_LOG);
            return;
        }
        if (!hole) {
            surface(s, x, y, z, c, gravel, v, along, true, sink);
            sink.set(x, y - 1, z, h01(s, x, 7, z) < 0.2f ? Mat.MOSSY : Mat.STONE_BRICKS);
            if (rail(s, civ, x, z, c))
                sink.set(x, y + 1, z, Mat.fence(Mat.STONE_BRICK_WALL, rail(s, civ, x, z - 1, c), rail(s, civ, x + 1, z, c), rail(s, civ, x, z + 1, c), rail(s, civ, x - 1, z, c)));
        }
        // piers every 28 blocks: two under a highway, one under a country road
        if (mod(along, 28f) < 2.5f && (c == RoadNet.HIGHWAY ? Math.abs(Math.abs(v) - 5f) < 1.6f : Math.abs(v) < 1.6f))
            for (int py = y - 2; py > floor && py > y - 220; py--) {
                final float r = h01(s, x, py, z);
                sink.set(x, py, z, r < 0.15f ? Mat.MOSSY : r < 0.3f ? Mat.CRACKED : Mat.STONE_BRICKS);
            }
    }

    // ------------------------------------------------------------------ fences

    /** The fences of one chunk: posts follow the ground as the chunk's terrain is really built, and join their neighbours. */
    static final class Fences {
        private static final int N = 20;
        private final TerrainModel model;
        private final Civ civ;
        private final int x0, z0;
        private final int[] tops = new int[N * N];

        /** @param x0 the chunk's first column */
        Fences(final TerrainModel model, final Civ civ, final int x0, final int z0) {
            this.model = model;
            this.civ = civ;
            this.x0 = x0 - 2;
            this.z0 = z0 - 2;
            Arrays.fill(tops, Integer.MIN_VALUE);
        }

        private int top(final int x, final int z) {
            final int i = (z - z0) * N + x - x0;
            int t = tops[i];
            if (t == Integer.MIN_VALUE)
                t = tops[i] = model.top(x, z);
            return t;
        }

        /** True if this fence still has a post at (x, z). */
        private boolean post(final Civ.Fence f, final int x, final int z) {
            if (!f.on(x, z) || h01(f.seed(), x, 1, z) < 0.05f || fbm(sub(f.seed(), 2), x, 0f, z, 0f, 24, 2, 0.5f) > 0.2f)
                return false;
            final Column c = model.column(x, z);
            return c.city == 0 && c.road <= 0f && c.farm == 0 && c.site == 0 && c.riverKind == 0 && c.lakeLevel != c.lakeLevel && c.height > civ.sea + 1f;
        }

        void build(final Civ.Tile t, final int x, final int z, final Mat.Sink sink) {
            for (final Civ.Fence f : t.fences) {
                if (!post(f, x, z))
                    continue;
                final int y = top(x, z) + 1;
                int hi = y;
                final int[] level = new int[4];
                for (int d = 0; d < 4; d++) {
                    final int nx = x + (d == 1 ? 1 : d == 3 ? -1 : 0), nz = z + (d == 0 ? -1 : d == 2 ? 1 : 0);
                    level[d] = Integer.MIN_VALUE;
                    if (!post(f, nx, nz))
                        continue;
                    final int ny = top(nx, nz) + 1;
                    if (Math.abs(ny - y) <= 3) {
                        level[d] = Math.max(y, ny);
                        hi = Math.max(hi, ny);
                    }
                }
                for (int py = y; py <= hi; py++) {
                    final int m = f.mat() == Mat.COBBLE_WALL && h01(f.seed(), x, 3, z) < 0.3f ? Mat.MOSSY_COBBLE_WALL : f.mat();
                    sink.set(x, py, z, Mat.fence(m, level[0] == py, level[1] == py, level[2] == py, level[3] == py));
                }
                return;
            }
        }
    }

    private RoadPlan() {}
}
