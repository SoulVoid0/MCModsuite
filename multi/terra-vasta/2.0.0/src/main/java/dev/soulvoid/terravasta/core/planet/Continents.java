package dev.soulvoid.terravasta.core.planet;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.ArrayList;
import java.util.List;

/**
 * The land masses of a planet: 14 to 20 continents (never more than {@link #MAX}), each a lobed, warped blob sized to
 * the planet (about a sixth of its width on a 16,000,000 block world) with peninsula arms reaching out from its coast,
 * and large islands scattered off the coasts. {@link #value} is the continent field: 0 at the coast, positive on land (about 1.25 at a continent's heart),
 * negative at sea. Pure function of the seed; thread safe.
 */
public final class Continents {

    public static final int MAX = 20;
    private static final int HARM = 5, SAMPLES = 10;

    /** One land shape: a continent (index < count) or a large island. */
    private static final class Shape {
        float cx, cz, r, reach;
        /** Continent this lobe belongs to; -1 for an island. */
        int owner = -1;
        final float[] amp = new float[HARM], phase = new float[HARM];
        // peninsula arms: polyline points and widths
        final List<float[]> arms = new ArrayList<>();
    }

    public final int count;
    /** Number of continent lobes (shapes before the islands). */
    private final int blobs;
    public final float[] cx, cz, radius;
    /** Radius around each continent's centre that holds all of it (lobes, peninsulas, coast warp). */
    public final float[] bound;
    private final Shape[] shapes;
    private final int s;
    // index: shapes whose reach overlaps each cell
    private final int cell, i0, ni;
    private final int[][] index;
    // coastline warp: octaves from the continent scale down to 2048 blocks
    private final int[] warpP;
    private final float[] warpA;
    /** Most a warped position strays from the real one (sum of the warp amplitudes). */
    private final float warpReach;

    Continents(final int seed, final int half, final float L) {
        this.s = sub(seed, 200);
        final List<int[]> oct = new ArrayList<>();
        float reach = 0f;
        for (float p = 131_072f * L; p >= 2048f; p /= 4f) {
            oct.add(new int[] {Math.round(p)});
            reach += 0.4f * p;
        }
        warpP = new int[oct.size()];
        warpA = new float[oct.size()];
        for (int k = 0; k < warpP.length; k++) {
            warpP[k] = oct.get(k)[0];
            warpA[k] = 0.4f * warpP[k];
        }
        warpReach = reach * 1.06f;
        final List<Shape> list = new ArrayList<>();
        // each continent: a core and 2 to 5 lobes strung out from it, so continents come out long and irregular
        final List<float[]> placed = new ArrayList<>(); // x, z, bounding radius
        final List<Integer> firstBlob = new ArrayList<>();
        final int want = 14 + (int) (Planet.rnd(s, 0, 0, 1) * 7f); // 14..20
        float scale = 1f;
        int attempt = 0;
        while (placed.size() < want && attempt < 20_000) {
            final int a = attempt++;
            if (a % 600 == 599)
                scale *= 0.93f; // crowded: allow smaller continents
            final float x0 = (Planet.rnd(s, a, 1, 2) * 2f - 1f) * half * 0.86f;
            final float z0 = (Planet.rnd(s, a, 1, 3) * 2f - 1f) * half * 0.8f;
            final float r0 = (150_000f + 130_000f * Planet.rnd(s, a, 1, 4)) * L * scale;
            final int lobes = 2 + (int) (Planet.rnd(s, a, 1, 5) * 4f);
            final float[] bx = new float[lobes + 1], bz = new float[lobes + 1], br = new float[lobes + 1];
            bx[0] = x0;
            bz[0] = z0;
            br[0] = r0;
            double dir = Planet.rnd(s, a, 1, 6) * Math.PI * 2;
            float bound = r0;
            for (int j = 1; j <= lobes; j++) {
                // a random walk: mostly onward, sometimes branching back from the core
                final int from = Planet.rnd(s, a * 8 + j, 1, 7) < 0.3f ? 0 : j - 1;
                dir += (Planet.rnd(s, a * 8 + j, 1, 8) - 0.5f) * 1.8f;
                br[j] = r0 * (0.55f + 0.4f * Planet.rnd(s, a * 8 + j, 1, 9));
                final float step = (br[from] + br[j]) * (0.5f + 0.2f * Planet.rnd(s, a * 8 + j, 1, 10));
                bx[j] = bx[from] + (float) Math.cos(dir) * step;
                bz[j] = bz[from] + (float) Math.sin(dir) * step;
                bound = Math.max(bound, (float) Math.hypot(bx[j] - x0, bz[j] - z0) + br[j]);
            }
            boolean ok = Math.abs(x0) + bound < half * 0.97f && Math.abs(z0) + bound * 0.8f < half;
            for (final float[] o : placed) {
                if (!ok)
                    break;
                if (sq(x0 - o[0]) + sq(z0 - o[1]) < sq((bound + o[2]) * 0.9f + 28_000f * L))
                    ok = false;
            }
            if (!ok)
                continue;
            placed.add(new float[] {x0, z0, bound});
            firstBlob.add(list.size());
            for (int j = 0; j <= lobes; j++) {
                final Shape c = new Shape();
                c.cx = bx[j];
                c.cz = bz[j];
                c.r = br[j];
                c.owner = placed.size() - 1;
                lobes(c, a * 8 + j);
                list.add(c);
            }
        }
        count = placed.size();
        blobs = list.size();
        // peninsula arms: 2 to 5 per continent, reaching out from the coast of one of its lobes
        for (int i = 0; i < count; i++) {
            final int nb = (i + 1 < count ? firstBlob.get(i + 1) : blobs) - firstBlob.get(i);
            final int arms = 2 + (int) (Planet.rnd(s, i, 2, 1) * 4f);
            for (int k = 0; k < arms; k++) {
                final Shape c = list.get(firstBlob.get(i) + (int) (Planet.rnd(s, i * 16 + k, 2, 7) * nb) % nb);
                final double th = Planet.rnd(s, i * 16 + k, 2, 2) * Math.PI * 2;
                final float edge = c.r * shapeF(c, (float) th);
                final double dir = th + (Planet.rnd(s, i * 16 + k, 2, 3) - 0.5f) * 1.2f;
                final float len = c.r * (0.5f + 0.7f * Planet.rnd(s, i * 16 + k, 2, 4));
                final float w0 = c.r * (0.12f + 0.12f * Planet.rnd(s, i * 16 + k, 2, 5));
                final float bend = (Planet.rnd(s, i * 16 + k, 2, 6) - 0.5f) * 0.7f;
                final float bx = c.cx + (float) Math.cos(th) * edge * 0.82f, bz = c.cz + (float) Math.sin(th) * edge * 0.82f;
                final float dx = (float) Math.cos(dir), dz = (float) Math.sin(dir);
                final float[] arm = new float[SAMPLES * 3];
                for (int j = 0; j < SAMPLES; j++) {
                    final float u = j / (SAMPLES - 1f);
                    // a gently curving arm (quadratic bend), narrowing to its tip
                    final float side = bend * len * 4f * u * (1f - u);
                    arm[j * 3] = bx + dx * len * u - dz * side;
                    arm[j * 3 + 1] = bz + dz * len * u + dx * side;
                    arm[j * 3 + 2] = w0 * (1f - 0.7f * u);
                }
                c.arms.add(arm);
                c.reach = Math.max(c.reach, edge * 0.82f + len + w0);
            }
        }
        // large islands off the coasts (not continents): 25 to 45
        final int isles = (int) ((25 + Planet.rnd(s, 0, 3, 1) * 21f) * Math.pow(L, 0.75));
        for (int k = 0; k < isles && count > 0; k++) {
            final Shape host = list.get((int) (Planet.rnd(s, k, 3, 2) * blobs) % blobs);
            final double th = Planet.rnd(s, k, 3, 3) * Math.PI * 2;
            final float off = host.r * shapeF(host, (float) th) + (15_000f + 160_000f * Planet.rnd(s, k, 3, 4)) * L;
            final Shape i = new Shape();
            i.cx = host.cx + (float) Math.cos(th) * off;
            i.cz = host.cz + (float) Math.sin(th) * off;
            i.r = (10_000f + 55_000f * sq(Planet.rnd(s, k, 3, 5))) * (float) Math.sqrt(L);
            lobes(i, 1000 + k);
            list.add(i);
        }
        shapes = list.toArray(new Shape[0]);
        cx = new float[count];
        cz = new float[count];
        radius = new float[count];
        for (int i = 0; i < count; i++) {
            final float[] pl = placed.get(i);
            cx[i] = pl[0];
            cz[i] = pl[1];
            radius[i] = pl[2];
        }
        bound = new float[count];
        for (final Shape sh : shapes)
            if (sh.owner >= 0)
                bound[sh.owner] = Math.max(bound[sh.owner], (float) Math.hypot(sh.cx - cx[sh.owner], sh.cz - cz[sh.owner]) + sh.reach + warpReach);
        // spatial index: square cells over the planet and a margin of ocean
        cell = Math.round(131_072f * L);
        i0 = -(int) Math.ceil(half * 1.15f / cell);
        ni = -2 * i0;
        index = new int[ni * ni][];
        final List<Integer> tmp = new ArrayList<>();
        for (int iz = 0; iz < ni; iz++)
            for (int ix = 0; ix < ni; ix++) {
                tmp.clear();
                final float x0 = (ix + i0) * (float) cell, z0 = (iz + i0) * (float) cell;
                for (int k = 0; k < shapes.length; k++) {
                    final Shape sh = shapes[k];
                    final float r = sh.reach + warpReach;
                    final float nx = Math.max(x0, Math.min(sh.cx, x0 + cell)), nz = Math.max(z0, Math.min(sh.cz, z0 + cell));
                    if (sq(nx - sh.cx) + sq(nz - sh.cz) < r * r)
                        tmp.add(k);
                }
                index[iz * ni + ix] = tmp.stream().mapToInt(Integer::intValue).toArray();
            }
    }

    private void lobes(final Shape c, final int id) {
        float sum = 0f;
        for (int k = 0; k < HARM; k++) {
            c.amp[k] = (0.22f / (k + 1)) * (0.4f + 0.6f * Planet.rnd(s, id, 4, k));
            c.phase[k] = (float) (Planet.rnd(s, id, 5, k) * Math.PI * 2);
            sum += c.amp[k];
        }
        c.reach = c.r * (1f + sum);
    }

    private static float shapeF(final Shape c, final float th) {
        float f = 1f;
        for (int k = 0; k < HARM; k++)
            f += c.amp[k] * (float) Math.cos((k + 2) * th + c.phase[k]);
        return f;
    }

    /** The continent whose bounding circle holds (x, z) most deeply, or -1. */
    public int nearest(final int x, final int z) {
        int best = -1;
        float bq = 1f;
        for (int i = 0; i < count; i++) {
            final float q = (float) Math.hypot(x - cx[i], z - cz[i]) / bound[i];
            if (q < bq) {
                bq = q;
                best = i;
            }
        }
        return best;
    }

    /**
     * Continent field at (x, z): 0 on the coast, up to ~1.25 inland, negative at sea (~ -1 far out). Also reports which
     * continent ({@code which[0]}, -1 for an island or the open sea).
     */
    public float value(final int x, final int z, final int[] which) {
        if (which != null)
            which[0] = -1;
        final int ix = Math.floorDiv(x, cell) - i0, iz = Math.floorDiv(z, cell) - i0;
        if (ix < 0 || iz < 0 || ix >= ni || iz >= ni)
            return -1f;
        final int[] near = index[iz * ni + ix];
        if (near.length == 0)
            return -1f;
        // fractal coastline: warp the position at every scale from the continents' down to 2048 blocks
        float wx = x, wz = z;
        for (int k = 0; k < warpP.length; k++) {
            wx += fbm(sub(s, 20 + 2 * k), x, 0f, z, 0f, warpP[k], 2, 0.5f) * warpA[k];
            wz += fbm(sub(s, 21 + 2 * k), x, 0f, z, 0f, warpP[k], 2, 0.5f) * warpA[k];
        }
        float best = -1f;
        for (final int k : near) {
            final Shape sh = shapes[k];
            final float dx = wx - sh.cx, dz = wz - sh.cz;
            final float d2 = dx * dx + dz * dz;
            if (d2 > sq(sh.reach + 1f))
                continue;
            final float d = (float) Math.sqrt(d2);
            float v = 1f - d / (sh.r * shapeF(sh, (float) Math.atan2(dz, dx)));
            for (final float[] arm : sh.arms)
                v = Math.max(v, armValue(arm, wx, wz));
            // islands stay low: a gentler field so they do not rise like continents
            if (sh.owner < 0)
                v *= 0.6f;
            if (v > best) {
                best = v;
                if (which != null)
                    which[0] = sh.owner;
            }
        }
        return Math.max(-1f, best * 1.25f);
    }

    /** Peninsula arm field: 1 on its spine falling to 0 at its shore (capped so arms stay narrow lowland ridges). */
    private static float armValue(final float[] arm, final float x, final float z) {
        float best = -1f;
        for (int j = 0; j + 1 < SAMPLES; j++) {
            final float ax = arm[j * 3], az = arm[j * 3 + 1], bx = arm[j * 3 + 3], bz = arm[j * 3 + 4];
            final float ex = bx - ax, ez = bz - az, l2 = ex * ex + ez * ez;
            final float u = l2 > 0f ? clamp(((x - ax) * ex + (z - az) * ez) / l2, 0f, 1f) : 0f;
            final float qx = ax + ex * u - x, qz = az + ez * u - z;
            final float w = lerp(arm[j * 3 + 2], arm[j * 3 + 5], u);
            best = Math.max(best, 1f - (float) Math.sqrt(qx * qx + qz * qz) / w);
        }
        return Math.min(best, 0.42f);
    }

    private static float sq(final float v) {
        return v * v;
    }
}
