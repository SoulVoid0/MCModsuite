package dev.soulvoid.terravasta.core.planet;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.noise.Noise;

/**
 * The landforms the plate boundaries build, by kind of fault:
 * <ul>
 * <li><b>reverse and thrust</b> (plates converging head on): an asymmetric mountain belt on the overriding plate, a
 * steep front at the fault and a long back slope, with ridges running parallel to the fault (imbricate thrust sheets,
 * wider and more regular where it is a thrust); a foreland basin in front of it; where the diving plate is ocean, a
 * deep trench offshore and a line of volcanoes behind the front (a volcanic arc, or an island arc at sea);</li>
 * <li><b>normal</b> (plates moving apart): on land a rift valley (a graben, deep enough to hold rift lakes) between
 * raised shoulders, and beyond them basin-and-range country, tilted fault blocks (horsts and half-grabens) in bands
 * parallel to the rift; at sea a broad mid-ocean ridge with a rift valley along its crest;</li>
 * <li><b>strike-slip</b> (plates sliding past): a long straight trough along the fault, pressure ridges and sag ponds
 * along it, and everything across it offset sideways: ridges, hills and rivers break at the fault and continue a few
 * thousand blocks further along;</li>
 * <li><b>oblique-slip</b>: transpression (also converging) pushes up ridges set en echelon, slanting across the fault;
 * transtension (also diverging) opens pull-apart basins, rhomb-shaped hollows along it.</li>
 * </ul>
 * Heights are in blocks, scaled by the world's mountain height and ocean depth. Pure functions; thread safe.
 */
public final class Faults {

    /** Results for one column. Mutable; reused per thread. */
    public static final class Out {
        /** Elevation added on land and to the sea floor (blocks). */
        public float land, sea;
        /** 0..1 how mountainous; 0..1 ridge value inside mountains. */
        public float mountain, ridge;
        /** Domain shift across strike-slip faults (blocks): add to the position used by the detail noise. */
        public float shiftX, shiftZ;
        /** Dominant fault kind here ({@link Plates#KIND_NONE} away from the faults), and distance to the nearest fault. */
        public int kind;
        public float faultDist;
        /** Rock kind (0 none, 1 fold belt, 2 fault blocks, 5 volcanic) and its weight. */
        public int rock;
        public float rockWeight;
        /** 0..1 inside a fault-built basin that can hold water (rift graben, sag pond, pull-apart basin). */
        public float basin;
    }

    private final int s;
    private final float mh, ocean, wScale;
    private final int ms;

    /**
     * @param mountainHeight tallest belts above the land around them; {@code oceanDepth} abyssal depth;
     *                       {@code mountainScale} widens everything for very tall worlds; {@code geo} widens the belts
     *                       with the planet's size ({@link Planet#geo})
     */
    public Faults(final int seed, final float mountainHeight, final float oceanDepth, final int mountainScale, final float geo) {
        this.s = sub(seed, 500);
        this.mh = mountainHeight;
        this.ocean = oceanDepth;
        this.ms = mountainScale;
        this.wScale = (1f + 0.15f * (mountainScale - 1)) * geo;
    }

    /** Width of the mountain belt on the overriding plate of a converging edge (blocks, unscaled). */
    static float beltWidth(final Plates.Edge e) {
        return 28_000f + 52_000f * e.thrust;
    }

    /** Belt envelope 0..1 across a converging edge: steep front at the fault, crest, long back slope. */
    static float beltProfile(final float u, final float w, final float thrust) {
        final float front = lerp(0.06f, 0.14f, thrust) * w;
        return smoothstep(-0.04f * w, front, u) * (1f - smoothstep(lerp(0.30f, 0.42f, thrust) * w, w, u));
    }

    /** Strength of convergence 0..1. */
    static float convStrength(final Plates.Edge e) {
        return smoothstep(0.05f, 0.9f, e.conv) * (0.6f + 0.4f * smoothstep(0.3f, 1.5f, e.rate));
    }

    /**
     * Rough height 0..~1.5 of the fault-built mountains (for rain shadows; no detail): the convergent belts and the
     * transpression ridges.
     */
    public static float envelope(final Plates.Hit h, final float geo) {
        float sum = 0f;
        for (int i = 0; i < h.n; i++) {
            final Plates.Edge e = h.e[i];
            if (e.conv <= 0f)
                continue;
            final float wc = e.wReverse + 0.5f * e.wOblique;
            if (wc <= 0f)
                continue;
            sum += e.weight * wc * convStrength(e) * beltProfile(e.u, beltWidth(e) * geo, e.thrust);
        }
        return sum;
    }

    /** Noise sampled at float coordinates (a frame along a fault). */
    private static float n2(final int seed, final float x, final float z, final int period, final int oct) {
        final float fx = (float) Math.floor(x), fz = (float) Math.floor(z);
        return fbm(seed, (int) fx, x - fx, (int) fz, z - fz, period, oct, 0.5f);
    }

    private static float r2(final int seed, final float x, final float z, final int period, final int oct, final Noise.Sample tmp) {
        final float fx = (float) Math.floor(x), fz = (float) Math.floor(z);
        return ridged(seed, (int) fx, x - fx, (int) fz, z - fz, period, oct, tmp);
    }

    private static float bump(final float v, final float lo, final float hi) {
        // 0 outside [lo, hi], 1 in the middle
        final float m = (lo + hi) * 0.5f;
        return smoothstep(lo, m, v) * (1f - smoothstep(m, hi, v));
    }

    /** Volcano cone 0..1 at normalised distance d, with a summit crater. */
    public static float cone(final float d, final float pow) {
        if (d >= 1f)
            return 0f;
        final float cr = 0.07f;
        if (d < cr) {
            final float q = d / cr;
            return (float) Math.pow(1f - cr, pow) - 0.10f * (1f - q * q);
        }
        return (float) Math.pow(1f - d, pow);
    }

    /** Fills {@code o} for a column; {@code land} (continent field > 0 there) picks land or sea forms for the arcs. */
    public void apply(final Plates.Hit h, final Noise.Sample tmp, final Out o) {
        o.land = o.sea = o.mountain = o.ridge = o.shiftX = o.shiftZ = o.rockWeight = o.basin = 0f;
        o.rock = 0;
        o.kind = Plates.KIND_NONE;
        o.faultDist = h.e[0].dist;
        float kindMag = 0f;
        for (int i = 0; i < h.n; i++) {
            final Plates.Edge e = h.e[i];
            final float w = e.weight;
            if (w <= 0f)
                continue;
            float mag = 0f; // how strongly this edge shapes the column, for the dominant kind
            int kind = Plates.kind(e);
            final int es = sub(s, e.id);

            // ---- reverse / thrust
            if (e.wReverse > 0f && e.conv > 0f) {
                final float str = convStrength(e) * e.wReverse;
                final float W = beltWidth(e) * wScale;
                final float u = e.u;
                if (u > -0.6f * W && u < 1.05f * W) {
                    final float env = beltProfile(u, W, e.thrust);
                    // the belt rises and falls along its length
                    final float along = 0.55f + 0.45f * (n2(sub(es, 1), e.along, 0f, 65_536 * ms, 2) * 0.5f + 0.5f);
                    float ridges = 0f;
                    if (env > 0f) {
                        // ridges parallel to the fault: ridged noise stretched four times along the strike
                        final float rr = r2(sub(s, 2), e.along / 4f, u, 4096 * ms, ms > 1 ? 7 : 6, tmp);
                        // imbricate thrust sheets: regular steps, each with a steep face to the foreland
                        final float p = (3_500f + 2_500f * e.thrust) * wScale;
                        final float f = u / p + 0.25f * n2(sub(es, 3), e.along, 0f, 16_384, 2);
                        final float saw = f - (float) Math.floor(f);
                        final float sheet = smoothstep(0f, 0.7f, saw) * (1f - smoothstep(0.85f, 1f, saw));
                        // the sheets show in stretches, not as endless stripes
                        final float show = 0.35f * e.thrust * smoothstep(-0.1f, 0.5f, n2(sub(es, 4), e.along, u, 24_576, 2));
                        ridges = lerp(rr, sheet * rr * 1.4f, show);
                    }
                    // peaks: a second ridged layer, unstretched, raises summits along the crest
                    final float pk = env > 0.4f ? r2(sub(s, 5), e.along, u, 2048 * ms, 4, tmp) : 0f;
                    final float hgt = mh * str * along * env * (0.38f + 0.5f * (float) Math.pow(ridges, 1.3) + 0.25f * pk * pk * smoothstep(0.4f, 0.9f, env));
                    o.land += w * hgt;
                    o.mountain = Math.max(o.mountain, str * env);
                    o.ridge = Math.max(o.ridge, ridges * env);
                    if (env * str > o.rockWeight * 0.8f) {
                        o.rock = 1;
                        o.rockWeight = Math.max(o.rockWeight, smoothstep(0.1f, 0.5f, env * str));
                    }
                    // foreland basin in front of the belt
                    o.land -= w * str * (30f + 0.02f * mh) * bump(u, -0.45f * W, -0.03f * W);
                    // the trench where an ocean plate dives
                    o.sea -= w * str * 0.45f * ocean * bump(u, -0.16f * W, 0.0f);
                    // the volcanic arc behind the front
                    final float arcU = lerp(0.42f, 0.5f, e.thrust) * W;
                    final float cell = 26_000f * wScale;
                    final float ci = (float) Math.floor(e.along / cell);
                    for (int k = -1; k <= 1; k++) {
                        final int c = (int) ci + k;
                        if (Planet.rnd(es, c, 7, 1) > 0.55f * smoothstep(0.15f, 0.5f, str) + 0.1f)
                            continue;
                        final float va = (c + 0.2f + 0.6f * Planet.rnd(es, c, 7, 2)) * cell;
                        final float vu = arcU + (Planet.rnd(es, c, 7, 3) - 0.5f) * 0.12f * W;
                        final float vr = (1_400f + 1_600f * Planet.rnd(es, c, 7, 4)) * ms;
                        final float da = e.along - va, du = u - vu;
                        final float d = (float) Math.sqrt(da * da + du * du) / vr;
                        if (d >= 1f)
                            continue;
                        final float vh = (0.35f + 0.45f * Planet.rnd(es, c, 7, 5)) * mh;
                        final float p = cone(d, 1.7f);
                        o.land += w * vh * p * 0.6f;
                        // at sea the arc's volcanoes rise as islands
                        o.sea += w * (ocean + vh * 0.25f) * cone(d, 0.9f);
                        if (p > 0.05f && p * str > o.rockWeight * 0.5f) {
                            o.rock = 5;
                            o.rockWeight = smoothstep(0f, 0.25f, p);
                        }
                        o.mountain = Math.max(o.mountain, smoothstep(0f, 0.3f, p));
                        o.ridge = Math.max(o.ridge, 0.4f * smoothstep(0f, 0.3f, p));
                    }
                    mag += str * Math.max(env, bump(u, -0.16f * W, 0f));
                }
            }

            // ---- normal: rifts, basin and range, mid-ocean ridges
            if (e.wNormal > 0f && e.conv < 0f) {
                final float str = smoothstep(0.05f, 0.9f, -e.conv) * e.wNormal;
                final float t = e.t, d = e.dist;
                final float g = (2_500f + 3_000f * str) * wScale; // graben half width
                final float W = (22_000f + 26_000f * str) * wScale;
                if (d < 1.2f * W) {
                    // rift valley floor, deep enough to drop below the sea in the strongest rifts (rift lakes)
                    final float graben = 1f - smoothstep(0.7f * g, g, d);
                    // rifts come in segments: deep basins (rift lakes) linked by shallower sills
                    final float seg = 0.3f + 0.7f * smoothstep(-0.25f, 0.35f, n2(sub(es, 15), e.along, 0f, 49_152, 2));
                    final float depth = (120f + 0.14f * mh) * str * seg;
                    o.land -= w * depth * graben;
                    o.basin = Math.max(o.basin, graben * str);
                    // raised shoulders either side
                    o.land += w * 0.22f * mh * str * bump(d, 0.85f * g, 3.2f * g);
                    // basin and range: tilted blocks in bands parallel to the rift
                    final float fade = smoothstep(1.6f * g, 2.6f * g, d) * (1f - smoothstep(0.6f * W, 1.2f * W, d));
                    if (fade > 0f) {
                        final float p = (4_500f + 3_000f * (n2(sub(es, 11), e.along, 0f, 131_072, 1) * 0.5f + 0.5f)) * wScale;
                        final float f = t / p + 0.3f * n2(sub(es, 12), e.along, t, 32_768, 2);
                        final float fl = (float) Math.floor(f), fr = f - fl;
                        final float hb = 0.45f + 0.55f * Planet.rnd(es, (int) fl, 13, 1);
                        // tilt direction alternates by side
                        final float tf = t > 0f ? fr : 1f - fr;
                        final float prof = smoothstep(0f, 0.78f, tf) * (1f - smoothstep(0.86f, 1f, tf));
                        o.land += w * fade * str * 0.32f * mh * hb * prof;
                        o.ridge = Math.max(o.ridge, fade * str * (0.35f + 0.5f * prof));
                        o.mountain = Math.max(o.mountain, fade * str * 0.6f * prof);
                        if (fade * str > o.rockWeight) {
                            o.rock = 2;
                            o.rockWeight = fade * str;
                        }
                    }
                }
                // mid-ocean ridge: a broad swell with a rift along its crest, and ridge-parallel abyssal hills
                final float Wr = 130_000f * wScale;
                if (d < Wr) {
                    final float sw = 1f - d / Wr;
                    o.sea += w * str * ocean * (0.52f * sw * sw * (3f - 2f * sw) - 0.09f * (1f - smoothstep(1_000f, 4_000f, d)));
                    o.sea += w * str * ocean * 0.05f * sw * (r2(sub(s, 14), e.along / 5f, t, 6_144, 3, tmp) - 0.5f);
                }
                mag += str * Math.max(1f - smoothstep(g, W, d), 0.5f * (1f - smoothstep(0f, Wr, d)));
            }

            // ---- strike-slip and the shear part of oblique slip
            final float shearW = e.wStrike + 0.5f * e.wOblique;
            if (shearW > 0f) {
                final float str = smoothstep(0.05f, 0.9f, Math.abs(e.shear)) * shearW;
                final float d = e.dist;
                final float tw = 2_400f * wScale;
                if (d < 4f * tw) {
                    // the trough along the fault trace
                    o.land -= w * str * (40f + 0.04f * mh) * (1f - smoothstep(0.15f * tw, tw, d));
                    o.sea -= w * str * 0.05f * ocean * (1f - smoothstep(0.5f * tw, 2f * tw, d));
                    // pressure ridges and sag ponds, alternating along the fault
                    final float m = n2(sub(es, 21), e.along, 0f, 9_216, 2);
                    o.land += w * str * (50f + 0.06f * mh) * smoothstep(0.2f, 0.5f, m) * bump(d, -1.6f * tw, 1.6f * tw);
                    final float sag = smoothstep(0.2f, 0.5f, -m) * (1f - smoothstep(0.3f * tw, 0.9f * tw, d));
                    o.land -= w * str * (20f + 0.02f * mh) * sag;
                    o.basin = Math.max(o.basin, sag * str);
                }
                // offset: the two sides slide apart; the shift fades within ~30k blocks of the fault
                final float off = (1_500f + 3_500f * Planet.rnd(es, 0, 23, 1)) * wScale * Math.signum(e.shear) * str;
                final float side = e.onB ? 0.5f : -0.5f;
                final float fade = 1f - smoothstep(0f, 30_000f * wScale, d);
                o.shiftX += w * off * side * fade * e.sx;
                o.shiftZ += w * off * side * fade * e.sz;
                mag += str * (1f - smoothstep(0f, 4f * tw, d)) * (e.wStrike >= e.wOblique ? 1f : 0.6f);
            }

            // ---- oblique: transpression ridges en echelon, transtension pull-apart basins
            if (e.wOblique > 0f) {
                final float W = 20_000f * wScale, d = e.dist;
                if (d < W) {
                    if (e.conv > 0f) {
                        final float str = smoothstep(0.05f, 0.9f, e.conv + 0.5f * Math.abs(e.shear)) * e.wOblique;
                        // ridges slanting ~35 degrees from the fault, the slant set by the sense of shear
                        final float sn = Math.signum(e.shear) * 0.5736f, cs = 0.8192f;
                        final float X = e.along * cs + e.t * sn, Z = -e.along * sn + e.t * cs;
                        final float rr = r2(sub(s, 31), X / 3f, Z, 3_072 * ms, ms > 1 ? 6 : 5, tmp);
                        final float env = 1f - smoothstep(0.25f * W, W, d);
                        o.land += w * str * env * 0.5f * mh * (0.25f + 0.75f * rr * rr);
                        o.mountain = Math.max(o.mountain, str * env * 0.8f);
                        o.ridge = Math.max(o.ridge, rr * env);
                        if (str * env > o.rockWeight) {
                            o.rock = 1;
                            o.rockWeight = str * env;
                        }
                        mag += str * env;
                    } else {
                        final float str = smoothstep(0.05f, 0.9f, -e.conv + 0.5f * Math.abs(e.shear)) * e.wOblique;
                        // pull-apart basins: rhomb-shaped hollows at intervals along the fault
                        final float cell = 34_000f * wScale;
                        final float ci = (float) Math.floor(e.along / cell);
                        for (int k = -1; k <= 1; k++) {
                            final int c = (int) ci + k;
                            if (Planet.rnd(es, c, 33, 1) > 0.6f)
                                continue;
                            final float ca = (c + 0.3f + 0.4f * Planet.rnd(es, c, 33, 2)) * cell;
                            final float len = (7_000f + 9_000f * Planet.rnd(es, c, 33, 3)) * wScale;
                            final float wid = (2_000f + 2_500f * Planet.rnd(es, c, 33, 4)) * wScale;
                            // rhomb: the sides slant with the along-strike position
                            final float da = e.along - ca, dt = e.t - da * 0.25f * Math.signum(e.shear);
                            final float q = Math.max(Math.abs(da) / len, Math.abs(dt) / wid);
                            final float in = 1f - smoothstep(0.75f, 1f, q);
                            if (in <= 0f)
                                continue;
                            o.land -= w * str * in * (70f + 0.07f * mh);
                            o.sea -= w * str * in * 0.08f * ocean;
                            o.basin = Math.max(o.basin, in * str);
                            mag += str * in;
                        }
                    }
                }
            }

            if (mag * w > kindMag) {
                kindMag = mag * w;
                o.kind = kind;
            }
        }
        if (kindMag < 0.08f)
            o.kind = Plates.KIND_NONE;
        // stacked belts at junctions: soften what rises above the tallest single belt
        if (o.land > mh)
            o.land = mh + (o.land - mh) * 0.35f;
    }
}
