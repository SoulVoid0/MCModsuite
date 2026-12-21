package dev.soulvoid.terravasta.core.planet;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.noise.Noise;

/**
 * Faults that no longer move: the seams of older plates, long since welded into the continents of today. They form
 * their own, much finer network than today's {@link Plates} (cells about an eighth as wide, so there are many times
 * more of them). Every fault has an age, from tens of millions of years to over a billion, and the mountains it once
 * raised have been worn down for that long: young ones still stand high and jagged with a steep front, middle-aged
 * ones are long parallel ridges with valleys between them, the oldest are broad, rounded swells barely higher than the
 * plains. Old rifts leave a worn escarpment, old transform faults a straight shallow valley. No earthquakes, no
 * trenches, no volcanoes. Land only. Pure function of the seed; thread safe.
 */
public final class OldFaults {

    /** Results for one column; mutable, reused. */
    public static final class Out {
        /** Elevation added (blocks), how mountainous 0..1, ridge value 0..1. */
        public float land, mountain, ridge;
        public int rock;
        public float rockWeight;
        /** The nearest inactive fault: kind ({@code Plates.KIND_*}, 0 if there is none here), distance, age in million years. */
        public int kind;
        public float dist, age;
    }

    /** Youngest and oldest inactive faults (million years). */
    public static final float AGE_MIN = 40f, AGE_MAX = 1400f;

    private final int s;
    private final int cell, warpP, warpP2;
    private final float warpA, warpA2, junction, geo, mh;

    public OldFaults(final int seed, final float mountainHeight, final float scale, final float geo) {
        this.s = sub(seed, 700);
        this.mh = mountainHeight;
        this.geo = geo;
        this.cell = Math.round(40_000f * scale);
        this.warpP = Math.max(4096, cell / 2);
        this.warpA = 0.20f * cell;
        this.warpP2 = Math.max(2048, cell / 12);
        this.warpA2 = 0.022f * cell;
        this.junction = 0.10f * cell;
    }

    /** The age (million years) for an age value 0..1. */
    static float years(final float a) {
        return AGE_MIN + (AGE_MAX - AGE_MIN) * a * a;
    }

    /** Height of the tallest summits of a fault of age value {@code a}, as a share of the active belts' height. */
    static float wear(final float a) {
        return lerp(0.44f, 0.035f, (float) Math.pow(a, 0.7));
    }

    private static float n2(final int seed, final float x, final float z, final int period, final int oct) {
        final float fx = (float) Math.floor(x), fz = (float) Math.floor(z);
        return fbm(seed, (int) fx, x - fx, (int) fz, z - fz, period, oct, 0.5f);
    }

    private static float r2(final int seed, final float x, final float z, final int period, final int oct, final Noise.Sample tmp) {
        final float fx = (float) Math.floor(x), fz = (float) Math.floor(z);
        return ridged(seed, (int) fx, x - fx, (int) fz, z - fz, period, oct, tmp);
    }

    /** Fills {@code o} for block (x, z). */
    public void apply(final int x, final int z, final Noise.Sample tmp, final Out o) {
        o.land = o.mountain = o.ridge = o.rockWeight = 0f;
        o.rock = 0;
        o.kind = Plates.KIND_NONE;
        o.age = 0f;
        o.dist = Float.MAX_VALUE;
        final float wx = fbm(sub(s, 1), x, 0f, z, 0f, warpP, 3, 0.5f) * warpA + fbm(sub(s, 2), x, 0f, z, 0f, warpP2, 2, 0.5f) * warpA2;
        final float wz = fbm(sub(s, 3), x, 0f, z, 0f, warpP, 3, 0.5f) * warpA + fbm(sub(s, 4), x, 0f, z, 0f, warpP2, 2, 0.5f) * warpA2;
        // cell coordinates; positions relative to the centre cell keep float precision anywhere on the planet
        final int ix = x + (int) Math.floor(wx), iz = z + (int) Math.floor(wz);
        final int gx = Math.floorDiv(ix, cell), gz = Math.floorDiv(iz, cell);
        final float qx = ix - gx * cell + (wx - (float) Math.floor(wx)), qz = iz - gz * cell + (wz - (float) Math.floor(wz));
        float d1 = Float.MAX_VALUE, d2 = Float.MAX_VALUE, d3 = Float.MAX_VALUE;
        int i1 = 0, i2 = 0, i3 = 0;
        for (int k = 0; k < 9; k++) {
            final float dx = qx - px(gx, gz, k), dz = qz - pz(gx, gz, k), d = dx * dx + dz * dz;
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
        final float r1 = (float) Math.sqrt(d1), r2 = (float) Math.sqrt(d2), r3 = (float) Math.sqrt(d3);
        edge(gx, gz, i1, i2, qx, qz, 1f, tmp, o);
        final float w13 = 1f - smoothstep(0f, junction, r3 - r2), w23 = 1f - smoothstep(0f, junction, r3 - r1);
        if (w13 > 0f)
            edge(gx, gz, i1, i3, qx, qz, w13, tmp, o);
        if (w23 > 0f)
            edge(gx, gz, i2, i3, qx, qz, w23, tmp, o);
        final float cap = 0.6f * mh;
        if (o.land > cap)
            o.land = cap + (o.land - cap) * 0.3f;
    }

    private float px(final int gx, final int gz, final int k) {
        final int ax = k % 3 - 1, az = k / 3 - 1;
        return (ax + 0.2f + 0.6f * Planet.rnd(s, gx + ax, gz + az, 11)) * cell;
    }

    private float pz(final int gx, final int gz, final int k) {
        final int ax = k % 3 - 1, az = k / 3 - 1;
        return (az + 0.2f + 0.6f * Planet.rnd(s, gx + ax, gz + az, 12)) * cell;
    }

    /** One old seam between cells p and q of the 3 x 3 block around (gx, gz). */
    private void edge(final int gx, final int gz, final int p, final int q, final float qx, final float qz, final float weight,
                      final Noise.Sample tmp, final Out o) {
        // the same order on both sides: by cell coordinates
        final int pcx = gx + p % 3 - 1, pcz = gz + p / 3 - 1, qcx = gx + q % 3 - 1, qcz = gz + q / 3 - 1;
        final boolean pFirst = pcx != qcx ? pcx < qcx : pcz < qcz;
        final int a = pFirst ? p : q, b = pFirst ? q : p;
        final int es = sub(s, hash2(pFirst ? hash2(77, pcx, pcz) : hash2(77, qcx, qcz), pFirst ? qcx : pcx, pFirst ? qcz : pcz));
        // one seam in seven left no trace
        if (rnd(es, 1) < 0.14f)
            return;
        final float ax = px(gx, gz, a), az = pz(gx, gz, a);
        float nx = px(gx, gz, b) - ax, nz = pz(gx, gz, b) - az;
        final float len = (float) Math.sqrt(nx * nx + nz * nz);
        nx /= len;
        nz /= len;
        final float mx = ax + nx * len * 0.5f, mz = az + nz * len * 0.5f;
        final float t = (qx - mx) * nx + (qz - mz) * nz, d = Math.abs(t);
        final float along = -(qx - mx) * nz + (qz - mz) * nx;
        final float age = rnd(es, 2);
        final float kr = rnd(es, 3);
        final int kind = kr < 0.28f ? Plates.KIND_REVERSE : kr < 0.52f ? Plates.KIND_THRUST : kr < 0.74f ? Plates.KIND_NORMAL
            : kr < 0.88f ? Plates.KIND_STRIKE : Plates.KIND_OBLIQUE;
        if (d < o.dist && weight > 0.5f) {
            o.dist = d;
            o.kind = kind;
            o.age = years(age);
        }
        final float W = (4_200f + 9_500f * rnd(es, 4)) * geo * (0.85f + 0.4f * age);
        if (d > 1.3f * W)
            return;
        // the range swells and sinks along the fault, and is cut through by gaps
        final float seg = 0.18f + 0.82f * smoothstep(-0.35f, 0.3f, n2(sub(es, 5), along, 0f, Math.max(8192, cell / 5), 2));
        final float H = mh * wear(age) * (0.75f + 0.5f * rnd(es, 6)) * seg;
        final float u = rnd(es, 7) < 0.5f ? t : -t;
        final int oct = age > 0.7f ? 3 : age > 0.4f ? 4 : 6;
        float land = 0f, env = 0f, ridge = 0f;
        switch (kind) {
            case Plates.KIND_REVERSE, Plates.KIND_THRUST -> {
                // young: a steep front and a long back slope. Old: the front has worn back and both sides look alike
                final float young = Faults.beltProfile(u, W, kind == Plates.KIND_THRUST ? 0.8f : 0.2f);
                final float bell = smoothstep(-0.9f * W, 0.05f * W, u) * (1f - smoothstep(0.05f * W, 1.05f * W, u));
                env = lerp(young, bell, smoothstep(0.1f, 0.6f, age));
                if (env <= 0f)
                    return;
                // jagged crests, wearing round with age
                final float rr = r2(sub(es, 8), along / 2.6f, u, Math.round(lerp(3_800f, 6_600f, age)), oct, tmp);
                final float crest = lerp((float) Math.pow(rr, 1.35), 0.25f + 0.55f * smoothstep(0.1f, 0.9f, rr), age);
                // ridge and valley country: the edges of folded layers, parallel to the fault, cut by water gaps
                final float fold = smoothstep(0.18f, 0.4f, age) * (1f - smoothstep(0.72f, 0.95f, age)) * (kind == Plates.KIND_THRUST ? 1f : 0.55f);
                float form = crest;
                if (fold > 0f) {
                    final float bow = 1_400f * n2(sub(es, 10), along, 0f, 14_000, 2); // the ridges bend and wander together
                    final float bar = r2(sub(es, 9), along / 5.5f, u + bow, Math.round(2_400f + 1_800f * rnd(es, 9)), 3, tmp);
                    final float gap = smoothstep(-0.6f, -0.2f, n2(sub(es, 11), along, u, 3_600, 2));
                    form = lerp(crest, 0.08f + 0.92f * smoothstep(0.25f, 0.85f, bar) * (0.3f + 0.7f * gap), fold * 0.85f);
                }
                land = H * env * (0.22f + 0.78f * form);
                ridge = form * env * (1f - 0.7f * age);
            }
            case Plates.KIND_NORMAL -> {
                // a dead rift: the raised side ends in an escarpment that has worn back; the low side is filled with sediment
                final float face = lerp(500f, 4_200f, age) * geo * 0.5f;
                final float cut = 0.35f * face * n2(sub(es, 12), along, 0f, 2_600, 3); // a ragged edge, eaten back by streams
                env = smoothstep(-face, face, u + cut) * (1f - smoothstep(0.25f * W, W, u));
                final float rr = r2(sub(es, 13), along, u, Math.round(lerp(3_000f, 5_200f, age)), Math.min(oct, 5), tmp);
                land = H * 0.62f * env * (0.72f + 0.28f * rr);
                land -= Math.min(26f, 0.05f * H) * smoothstep(-0.5f * W, -0.12f * W, u) * (1f - smoothstep(-0.12f * W, 0f, u));
                ridge = 0.35f * env * rr;
                env *= 0.7f;
            }
            case Plates.KIND_STRIKE -> {
                // the fault line itself weathers out as a long straight valley between low shutter ridges
                final float vw = (700f + 900f * age) * geo;
                final float side = smoothstep(0.7f * vw, 1.8f * vw, d) * (1f - smoothstep(2f * vw, 5.5f * vw, d));
                final float m = n2(sub(es, 14), along, t > 0f ? 9_000f : 0f, 7_000, 3) * 0.5f + 0.5f;
                land = H * 0.4f * side * m * m;
                land -= (14f + 0.012f * mh) * (1f - 0.6f * age) * (1f - smoothstep(0f, vw, d));
                env = 0.4f * side * m;
                ridge = env;
            }
            default -> {
                // worn ridges set en echelon, slanting across the fault
                final float sn = (rnd(es, 15) < 0.5f ? 1f : -1f) * 0.5736f, cs = 0.8192f;
                final float X = along * cs + t * sn, Z = -along * sn + t * cs;
                final float rr = r2(sub(es, 16), X / 3.2f, Z, Math.round(lerp(2_600f, 4_600f, age)), oct, tmp);
                env = 1f - smoothstep(0.15f * W, 0.8f * W, d);
                land = H * 0.75f * env * (0.15f + 0.85f * lerp(rr * rr, rr, age));
                ridge = rr * env * (1f - 0.7f * age);
            }
        }
        o.land += weight * land;
        final float str = lerp(0.62f, 0.10f, (float) Math.sqrt(age));
        o.mountain = Math.max(o.mountain, weight * env * str);
        o.ridge = Math.max(o.ridge, weight * ridge * 0.8f);
        final float rw = weight * env * lerp(0.8f, 0.3f, age);
        if (rw > o.rockWeight) {
            o.rockWeight = rw;
            o.rock = kind == Plates.KIND_NORMAL ? 2 : 1;
        }
    }

    private static float rnd(final int es, final int k) {
        return (Noise.hash(es + k * 0x9e3779b9) >>> 8) * 0x1.0p-24f;
    }
}
