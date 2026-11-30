package dev.soulvoid.terravasta.core.noise;

/**
 * Seeded gradient noise on an integer-period lattice.
 *
 * <p>Every function here is mirrored line for line in {@code assets/terravasta/shaders/include/tv_noise.glsl}, so the
 * GPU far-terrain renderer computes the same terrain as the server. To keep the CPU and GPU results equal at any world
 * coordinate (float precision would break down far from 0,0), a position is passed as an integer block coordinate plus
 * a float fraction in [0,1), and every noise period is an integer number of blocks: the lattice cell is found with
 * integer arithmetic and only the position inside the cell is a float. All hashing is 32-bit integer math, which wraps
 * the same way in Java ({@code int}) and GLSL ({@code uint}).
 */
public final class Noise {

    /** lowbias32 by Chris Wellons (public domain). */
    public static int hash(int x) {
        x ^= x >>> 16;
        x *= 0x7feb352d;
        x ^= x >>> 15;
        x *= 0x846ca68b;
        x ^= x >>> 16;
        return x;
    }

    public static int hash2(int seed, int x, int z) {
        return hash(seed ^ hash(x * 0x8da6b343 ^ hash(z * 0xd8163841)));
    }

    public static int hash3(int seed, int x, int y, int z) {
        return hash(seed ^ hash(x * 0x8da6b343 ^ hash(y * 0xcb1ab31f ^ hash(z * 0xd8163841))));
    }

    /** Derives the seed of octave/layer {@code i} of a noise. */
    public static int sub(int seed, int i) {
        return hash(seed + 0x9e3779b9 * (i + 1));
    }

    private static final float D = 0.70710677f;
    private static final float[] GX = {1f, -1f, 0f, 0f, D, -D, D, -D};
    private static final float[] GZ = {0f, 0f, 1f, -1f, D, D, -D, -D};

    /** Result slots of {@link #grad2}: value, d/dx, d/dz (derivatives per block). */
    public static final class Sample {
        public float v, dx, dz;
    }

    /**
     * 2D gradient noise in about [-1, 1] at (xi + xf, zi + zf) with lattice period {@code period} blocks.
     * Fills value and analytic derivatives (per block) into {@code out}.
     */
    public static void grad2(int seed, int xi, float xf, int zi, float zf, int period, Sample out) {
        xi += (seed >>> 12) & 0xffff;
        zi += (seed >>> 4) & 0xffff;
        final int cx = Math.floorDiv(xi, period);
        final int cz = Math.floorDiv(zi, period);
        final float inv = 1f / period;
        final float lx = (Math.floorMod(xi, period) + xf) * inv;
        final float lz = (Math.floorMod(zi, period) + zf) * inv;

        final int h00 = hash2(seed, cx, cz) & 7;
        final int h10 = hash2(seed, cx + 1, cz) & 7;
        final int h01 = hash2(seed, cx, cz + 1) & 7;
        final int h11 = hash2(seed, cx + 1, cz + 1) & 7;

        final float g00x = GX[h00], g00z = GZ[h00];
        final float g10x = GX[h10], g10z = GZ[h10];
        final float g01x = GX[h01], g01z = GZ[h01];
        final float g11x = GX[h11], g11z = GZ[h11];

        final float v00 = g00x * lx + g00z * lz;
        final float v10 = g10x * (lx - 1f) + g10z * lz;
        final float v01 = g01x * lx + g01z * (lz - 1f);
        final float v11 = g11x * (lx - 1f) + g11z * (lz - 1f);

        final float ux = lx * lx * lx * (lx * (lx * 6f - 15f) + 10f);
        final float uz = lz * lz * lz * (lz * (lz * 6f - 15f) + 10f);
        final float dux = 30f * lx * lx * (lx * (lx - 2f) + 1f);
        final float duz = 30f * lz * lz * (lz * (lz - 2f) + 1f);

        final float k0 = v00;
        final float k1 = v10 - v00;
        final float k2 = v01 - v00;
        final float k3 = v00 - v10 - v01 + v11;

        final float v = k0 + k1 * ux + k2 * uz + k3 * ux * uz;
        // d/dl of the interpolated dot products: gradient blend + fade derivative terms
        final float gx = g00x + (g10x - g00x) * ux + (g01x - g00x) * uz + (g00x - g10x - g01x + g11x) * ux * uz
            + dux * (k1 + k3 * uz);
        final float gz = g00z + (g10z - g00z) * ux + (g01z - g00z) * uz + (g00z - g10z - g01z + g11z) * ux * uz
            + duz * (k2 + k3 * ux);
        out.v = v * 1.4142135f;
        out.dx = gx * 1.4142135f * inv;
        out.dz = gz * 1.4142135f * inv;
    }

    /** Value only. */
    public static float grad2(int seed, int xi, float xf, int zi, float zf, int period) {
        xi += (seed >>> 12) & 0xffff;
        zi += (seed >>> 4) & 0xffff;
        final int cx = Math.floorDiv(xi, period);
        final int cz = Math.floorDiv(zi, period);
        final float inv = 1f / period;
        final float lx = (Math.floorMod(xi, period) + xf) * inv;
        final float lz = (Math.floorMod(zi, period) + zf) * inv;
        final int h00 = hash2(seed, cx, cz) & 7;
        final int h10 = hash2(seed, cx + 1, cz) & 7;
        final int h01 = hash2(seed, cx, cz + 1) & 7;
        final int h11 = hash2(seed, cx + 1, cz + 1) & 7;
        final float v00 = GX[h00] * lx + GZ[h00] * lz;
        final float v10 = GX[h10] * (lx - 1f) + GZ[h10] * lz;
        final float v01 = GX[h01] * lx + GZ[h01] * (lz - 1f);
        final float v11 = GX[h11] * (lx - 1f) + GZ[h11] * (lz - 1f);
        final float ux = lx * lx * lx * (lx * (lx * 6f - 15f) + 10f);
        final float uz = lz * lz * lz * (lz * (lz * 6f - 15f) + 10f);
        final float a = v00 + (v10 - v00) * ux;
        final float b = v01 + (v11 - v01) * ux;
        return (a + (b - a) * uz) * 1.4142135f;
    }

    /**
     * Fractal sum of {@code octaves} layers, period halving each octave (integer division, minimum 2 blocks),
     * amplitude multiplied by {@code gain}. Normalised to about [-1, 1].
     */
    public static float fbm(int seed, int xi, float xf, int zi, float zf, int period, int octaves, float gain) {
        float sum = 0f, amp = 1f, norm = 0f;
        int p = period;
        for (int i = 0; i < octaves; i++) {
            sum += amp * grad2(sub(seed, i), xi, xf, zi, zf, p);
            norm += amp;
            amp *= gain;
            p = Math.max(2, p >> 1);
        }
        return sum / norm;
    }

    /**
     * Ridged multifractal with derivative damping (an erosion look: sharp ridges, smooth valleys and fewer bumps on
     * steep slopes). Returns about [0, 1].
     */
    public static float ridged(int seed, int xi, float xf, int zi, float zf, int period, int octaves, Sample tmp) {
        float sum = 0f, amp = 0.5f, norm = 0f, weight = 1f, ddx = 0f, ddz = 0f;
        int p = period;
        for (int i = 0; i < octaves; i++) {
            grad2(sub(seed, i), xi, xf, zi, zf, p, tmp);
            float r = 1f - Math.abs(tmp.v);
            r = r * r;
            // IQ-style derivative damping: accumulate the noise gradient (in first-octave cells) and lower the
            // contribution of detail octaves where the surface is already steep.
            ddx += tmp.dx * period * weight;
            ddz += tmp.dz * period * weight;
            final float damp = 1f / (1f + 0.35f * (ddx * ddx + ddz * ddz));
            sum += r * amp * weight * damp;
            norm += amp;
            weight = Math.min(1f, Math.max(0f, r * 1.6f));
            amp *= 0.5f;
            p = Math.max(2, p >> 1);
        }
        return Math.min(1f, sum / norm * 1.25f);
    }

    public static float smoothstep(float e0, float e1, float x) {
        float t = (x - e0) / (e1 - e0);
        t = t < 0f ? 0f : (t > 1f ? 1f : t);
        return t * t * (3f - 2f * t);
    }

    public static float clamp(float x, float lo, float hi) {
        return x < lo ? lo : (x > hi ? hi : x);
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    // ---- 3D (server only: overhangs and caves) ----

    private static float grad3dot(int h, float x, float y, float z) {
        switch (h & 15) {
            case 0: return x + y;
            case 1: return -x + y;
            case 2: return x - y;
            case 3: return -x - y;
            case 4: return x + z;
            case 5: return -x + z;
            case 6: return x - z;
            case 7: return -x - z;
            case 8: return y + z;
            case 9: return -y + z;
            case 10: return y - z;
            case 11: return -y - z;
            case 12: return x + y;
            case 13: return -y + z;
            case 14: return -x + y;
            default: return -y - z;
        }
    }

    /** 3D gradient noise in about [-1, 1]; coordinates are plain doubles (server side only). */
    public static float grad3(int seed, double x, double y, double z) {
        final int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        final float fx = (float) (x - ix), fy = (float) (y - iy), fz = (float) (z - iz);
        final float u = fx * fx * fx * (fx * (fx * 6f - 15f) + 10f);
        final float v = fy * fy * fy * (fy * (fy * 6f - 15f) + 10f);
        final float w = fz * fz * fz * (fz * (fz * 6f - 15f) + 10f);
        final float n000 = grad3dot(hash3(seed, ix, iy, iz), fx, fy, fz);
        final float n100 = grad3dot(hash3(seed, ix + 1, iy, iz), fx - 1, fy, fz);
        final float n010 = grad3dot(hash3(seed, ix, iy + 1, iz), fx, fy - 1, fz);
        final float n110 = grad3dot(hash3(seed, ix + 1, iy + 1, iz), fx - 1, fy - 1, fz);
        final float n001 = grad3dot(hash3(seed, ix, iy, iz + 1), fx, fy, fz - 1);
        final float n101 = grad3dot(hash3(seed, ix + 1, iy, iz + 1), fx - 1, fy, fz - 1);
        final float n011 = grad3dot(hash3(seed, ix, iy + 1, iz + 1), fx, fy - 1, fz - 1);
        final float n111 = grad3dot(hash3(seed, ix + 1, iy + 1, iz + 1), fx - 1, fy - 1, fz - 1);
        final float x00 = lerp(n000, n100, u), x10 = lerp(n010, n110, u);
        final float x01 = lerp(n001, n101, u), x11 = lerp(n011, n111, u);
        final float y0 = lerp(x00, x10, v), y1 = lerp(x01, x11, v);
        return lerp(y0, y1, w) * 0.9f;
    }

    private Noise() {}
}
