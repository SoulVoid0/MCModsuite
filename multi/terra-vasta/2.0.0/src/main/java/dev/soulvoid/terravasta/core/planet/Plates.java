package dev.soulvoid.terravasta.core.planet;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.noise.Noise;

/**
 * Tectonic plates of a planet: a domain-warped Voronoi diagram over jittered seed points, each plate moving with its own
 * velocity. The boundaries between plates are the fault lines; they form one connected network across the whole
 * planet. Where two plates meet, their relative motion against the boundary decides the kind of fault:
 * <ul>
 * <li>moving together, head on: reverse fault (a thrust fault where the push is strong: low angle, wide belts);</li>
 * <li>moving apart: normal fault (rifts, horsts and grabens, ocean ridges);</li>
 * <li>sliding past each other: strike-slip (transform) fault;</li>
 * <li>anything between: oblique-slip (transpression when also converging, transtension when also diverging).</li>
 * </ul>
 * A column sees the boundaries between its three nearest plates, each with a weight that fades in smoothly near the
 * triple junctions, so landforms never jump where the nearest pair of plates changes. Pure function of the seed;
 * thread safe.
 */
public final class Plates {

    /** One plate boundary near a column. */
    public static final class Edge {
        /** The two plates, lower id first, and whether the column is on b's side. */
        public int a, b;
        public boolean onB;
        /** How much this boundary counts here (0..1); 1 for the nearest boundary. */
        public float weight;
        /** Distance to the boundary (blocks, >= 0) and signed distance: negative on plate a's side, positive on b's. */
        public float dist, t;
        /** Position along the boundary (blocks), continuous along it. */
        public float along;
        /** Unit normal from a to b, and the strike direction (along the boundary). */
        public float nx, nz, sx, sz;
        /** Convergence speed (positive: the plates close; negative: they open) and shear speed, plate b relative to a. */
        public float conv, shear;
        /** Weights of the four fault kinds here (sum 1): reverse/thrust, normal, strike-slip, oblique. */
        public float wReverse, wNormal, wStrike, wOblique;
        /** 0..1: thrust (low-angle, wide imbricate belts) rather than steep reverse; relative speed 0..~2. */
        public float thrust, rate;
        /** Signed distance, positive on the overriding plate ({@link Plates#upper}). */
        public float u;
        /** A stable id for the boundary (same on both sides). */
        public int id;
    }

    /** A column's place among the plates. Mutable, reused per thread. */
    public static final class Hit {
        /** The plate the column is on. */
        public int plate;
        /** Boundaries near the column, nearest first ({@code n} of them, 1..3). */
        public final Edge[] e = {new Edge(), new Edge(), new Edge()};
        public int n;
    }

    public static final int KIND_NONE = 0, KIND_REVERSE = 1, KIND_THRUST = 2, KIND_NORMAL = 3, KIND_STRIKE = 4, KIND_OBLIQUE = 5;
    public static final String[] KIND_NAMES = {"none", "reverse", "thrust", "normal", "strike-slip", "oblique-slip"};

    /** Junction blend distance (warped blocks): the second and third boundaries fade in within this of a junction. */
    private final float junction;
    /** Boundary meander: period and amplitude of the large warp (blocks). */
    private final int warpP;
    private final float warpA;

    private final int s;
    private final float[] px, pz, vx, vz;
    private final boolean[] continental;
    public final int count;

    Plates(final int seed, final Continents continents, final int half, final float L) {
        this.s = sub(seed, 300);
        junction = 60_000f * L;
        warpP = Math.round(262_144f * L);
        warpA = 60_000f * L;
        // a grid of cells over the planet and a margin of ocean around it, one jittered plate per cell, plus microplates
        final int gx = 9, gz = 9, cell = Math.round(2.2f * half / 9f), micro = 16;
        count = gx * gz + micro;
        px = new float[count];
        pz = new float[count];
        vx = new float[count];
        vz = new float[count];
        continental = new boolean[count];
        int i = 0;
        for (int cz = 0; cz < gz; cz++)
            for (int cx = 0; cx < gx; cx++, i++) {
                px[i] = (cx - gx * 0.5f) * cell + cell * (0.15f + 0.7f * Planet.rnd(s, cx, cz, 1));
                pz[i] = (cz - gz * 0.5f) * cell + cell * (0.15f + 0.7f * Planet.rnd(s, cx, cz, 2));
            }
        for (int k = 0; k < micro; k++, i++) {
            px[i] = (Planet.rnd(s, k, -7, 3) * 2f - 1f) * half * 0.9f;
            pz[i] = (Planet.rnd(s, k, -7, 4) * 2f - 1f) * half * 0.9f;
        }
        for (int k = 0; k < count; k++) {
            final double ang = Planet.rnd(s, k, 11, 5) * Math.PI * 2;
            final float sp = 0.25f + 0.75f * Planet.rnd(s, k, 11, 6);
            vx[k] = (float) Math.cos(ang) * sp;
            vz[k] = (float) Math.sin(ang) * sp;
        }
        // a plate carrying a continent's heart is continental
        for (int c = 0; c < continents.count; c++)
            continental[nearest(continents.cx[c], continents.cz[c])] = true;
    }

    public boolean continental(final int plate) {
        return continental[plate];
    }

    private int nearest(final float x, final float z) {
        int best = 0;
        float bd = Float.MAX_VALUE;
        for (int k = 0; k < count; k++) {
            final float dx = x - px[k], dz = z - pz[k], d = dx * dx + dz * dz;
            if (d < bd) {
                bd = d;
                best = k;
            }
        }
        return best;
    }

    /** Fills {@code h} for block (x, z). */
    public void query(final int x, final int z, final Hit h) {
        // warped position: plate boundaries meander instead of running straight
        final float qx = x + fbm(sub(s, 10), x, 0f, z, 0f, warpP, 3, 0.5f) * warpA + fbm(sub(s, 12), x, 0f, z, 0f, 16_384, 2, 0.5f) * 1_800f;
        final float qz = z + fbm(sub(s, 11), x, 0f, z, 0f, warpP, 3, 0.5f) * warpA + fbm(sub(s, 13), x, 0f, z, 0f, 16_384, 2, 0.5f) * 1_800f;
        int i1 = 0, i2 = 1, i3 = 2;
        float d1 = Float.MAX_VALUE, d2 = Float.MAX_VALUE, d3 = Float.MAX_VALUE;
        for (int k = 0; k < count; k++) {
            final float dx = qx - px[k], dz = qz - pz[k], d = dx * dx + dz * dz;
            if (d < d1) {
                d3 = d2; i3 = i2;
                d2 = d1; i2 = i1;
                d1 = d; i1 = k;
            } else if (d < d2) {
                d3 = d2; i3 = i2;
                d2 = d; i2 = k;
            } else if (d < d3) {
                d3 = d; i3 = k;
            }
        }
        h.plate = i1;
        final float r1 = (float) Math.sqrt(d1), r2 = (float) Math.sqrt(d2), r3 = (float) Math.sqrt(d3);
        // the nearest boundary counts fully; the others fade in towards the junction of the three plates
        h.n = 0;
        edge(h, i1, i2, qx, qz, 1f);
        final float w13 = 1f - smoothstep(0f, junction, r3 - r2), w23 = 1f - smoothstep(0f, junction, r3 - r1);
        if (w13 > 0f)
            edge(h, i1, i3, qx, qz, w13);
        if (w23 > 0f)
            edge(h, i2, i3, qx, qz, w23);
    }

    private void edge(final Hit h, final int p, final int q, final float qx, final float qz, final float weight) {
        final Edge e = h.e[h.n++];
        final int a = Math.min(p, q), b = Math.max(p, q);
        float nx = px[b] - px[a], nz = pz[b] - pz[a];
        final float len = (float) Math.sqrt(nx * nx + nz * nz);
        nx /= len;
        nz /= len;
        final float mx = (px[a] + px[b]) * 0.5f, mz = (pz[a] + pz[b]) * 0.5f;
        e.a = a;
        e.b = b;
        e.id = a * 131 + b;
        e.weight = weight;
        // exact distance to the bisector of the two seeds (in the warped space)
        e.t = (qx - mx) * nx + (qz - mz) * nz;
        e.onB = e.t > 0f;
        e.dist = Math.abs(e.t);
        e.nx = nx;
        e.nz = nz;
        e.sx = -nz;
        e.sz = nx;
        e.along = (qx - mx) * e.sx + (qz - mz) * e.sz;
        final float rvx = vx[b] - vx[a], rvz = vz[b] - vz[a];
        e.conv = -(rvx * nx + rvz * nz);
        e.shear = rvx * e.sx + rvz * e.sz;
        e.rate = (float) Math.sqrt(rvx * rvx + rvz * rvz);
        // fault kind from the angle between the relative motion and the boundary normal (0 = head on, 90 = sliding)
        final float ang = (float) Math.toDegrees(Math.atan2(Math.abs(e.shear), Math.abs(e.conv)));
        final float dip = 1f - smoothstep(20f, 32f, ang), strike = smoothstep(58f, 70f, ang);
        e.wStrike = strike;
        e.wOblique = Math.max(0f, 1f - dip - strike);
        e.wReverse = e.conv > 0f ? dip : 0f;
        e.wNormal = e.conv > 0f ? 0f : dip;
        // thrust where the push is strong, varying along the belt
        final int al = (int) Math.floor(e.along);
        e.thrust = smoothstep(0.35f, 0.9f, e.conv + 0.25f * fbm(sub(s, 14), al, 0f, e.id, 0f, 131_072, 2, 0.5f));
        // which plate rides over the other: a continental plate over an oceanic one, otherwise the pair decides
        final boolean bUp = continental[a] != continental[b] ? continental[b] : hashPair(a, b) < 0;
        e.u = bUp == e.onB ? e.dist : -e.dist;
    }

    /** Dominant fault kind of an edge (for colours, stats and tests). */
    public static int kind(final Edge h) {
        float w = h.wReverse;
        int k = h.thrust > 0.5f ? KIND_THRUST : KIND_REVERSE;
        if (h.wNormal > w) {
            w = h.wNormal;
            k = KIND_NORMAL;
        }
        if (h.wStrike > w) {
            w = h.wStrike;
            k = KIND_STRIKE;
        }
        if (h.wOblique > w)
            k = KIND_OBLIQUE;
        return k;
    }

    static int hashPair(final int a, final int b) {
        return Noise.hash(a * 7919 + b * 104_729);
    }
}
