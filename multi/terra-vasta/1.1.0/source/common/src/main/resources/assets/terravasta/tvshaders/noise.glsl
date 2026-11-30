// Mirror of dev.soulvoid.terravasta.core.noise.Noise (keep in sync).
uint tv_hash(uint x) {
    x ^= x >> 16u; x *= 0x7feb352du; x ^= x >> 15u; x *= 0x846ca68bu; x ^= x >> 16u;
    return x;
}
uint tv_hash2(uint seed, int x, int z) {
    return tv_hash(seed ^ tv_hash(uint(x) * 0x8da6b343u ^ tv_hash(uint(z) * 0xd8163841u)));
}
uint tv_sub(uint seed, int i) {
    return tv_hash(seed + 0x9e3779b9u * uint(i + 1));
}
int tv_fdiv(int a, int b) {
    return a >= 0 ? a / b : -((-a + b - 1) / b);
}
int tv_fmod(int a, int b) {
    return a - tv_fdiv(a, b) * b;
}
const float TV_D = 0.70710677;
vec2 tv_g(uint h) {
    h &= 7u;
    if (h == 0u) return vec2(1.0, 0.0);
    if (h == 1u) return vec2(-1.0, 0.0);
    if (h == 2u) return vec2(0.0, 1.0);
    if (h == 3u) return vec2(0.0, -1.0);
    if (h == 4u) return vec2(TV_D, TV_D);
    if (h == 5u) return vec2(-TV_D, TV_D);
    if (h == 6u) return vec2(TV_D, -TV_D);
    return vec2(-TV_D, -TV_D);
}
// value, d/dx, d/dz (per block)
vec3 tv_grad2d(uint seed, int xi, float xf, int zi, float zf, int period) {
    xi += int((seed >> 12u) & 0xffffu);
    zi += int((seed >> 4u) & 0xffffu);
    int cx = tv_fdiv(xi, period), cz = tv_fdiv(zi, period);
    float inv = 1.0 / float(period);
    float lx = (float(tv_fmod(xi, period)) + xf) * inv;
    float lz = (float(tv_fmod(zi, period)) + zf) * inv;
    vec2 g00 = tv_g(tv_hash2(seed, cx, cz));
    vec2 g10 = tv_g(tv_hash2(seed, cx + 1, cz));
    vec2 g01 = tv_g(tv_hash2(seed, cx, cz + 1));
    vec2 g11 = tv_g(tv_hash2(seed, cx + 1, cz + 1));
    float v00 = g00.x * lx + g00.y * lz;
    float v10 = g10.x * (lx - 1.0) + g10.y * lz;
    float v01 = g01.x * lx + g01.y * (lz - 1.0);
    float v11 = g11.x * (lx - 1.0) + g11.y * (lz - 1.0);
    float ux = lx * lx * lx * (lx * (lx * 6.0 - 15.0) + 10.0);
    float uz = lz * lz * lz * (lz * (lz * 6.0 - 15.0) + 10.0);
    float dux = 30.0 * lx * lx * (lx * (lx - 2.0) + 1.0);
    float duz = 30.0 * lz * lz * (lz * (lz - 2.0) + 1.0);
    float k1 = v10 - v00, k2 = v01 - v00, k3 = v00 - v10 - v01 + v11;
    float v = v00 + k1 * ux + k2 * uz + k3 * ux * uz;
    float gx = g00.x + (g10.x - g00.x) * ux + (g01.x - g00.x) * uz + (g00.x - g10.x - g01.x + g11.x) * ux * uz + dux * (k1 + k3 * uz);
    float gz = g00.y + (g10.y - g00.y) * ux + (g01.y - g00.y) * uz + (g00.y - g10.y - g01.y + g11.y) * ux * uz + duz * (k2 + k3 * ux);
    return vec3(v, gx * inv, gz * inv) * 1.4142135;
}
float tv_grad2(uint seed, int xi, float xf, int zi, float zf, int period) {
    xi += int((seed >> 12u) & 0xffffu);
    zi += int((seed >> 4u) & 0xffffu);
    int cx = tv_fdiv(xi, period), cz = tv_fdiv(zi, period);
    float inv = 1.0 / float(period);
    float lx = (float(tv_fmod(xi, period)) + xf) * inv;
    float lz = (float(tv_fmod(zi, period)) + zf) * inv;
    vec2 g00 = tv_g(tv_hash2(seed, cx, cz));
    vec2 g10 = tv_g(tv_hash2(seed, cx + 1, cz));
    vec2 g01 = tv_g(tv_hash2(seed, cx, cz + 1));
    vec2 g11 = tv_g(tv_hash2(seed, cx + 1, cz + 1));
    float v00 = g00.x * lx + g00.y * lz;
    float v10 = g10.x * (lx - 1.0) + g10.y * lz;
    float v01 = g01.x * lx + g01.y * (lz - 1.0);
    float v11 = g11.x * (lx - 1.0) + g11.y * (lz - 1.0);
    float ux = lx * lx * lx * (lx * (lx * 6.0 - 15.0) + 10.0);
    float uz = lz * lz * lz * (lz * (lz * 6.0 - 15.0) + 10.0);
    float a = v00 + (v10 - v00) * ux;
    float b = v01 + (v11 - v01) * ux;
    return (a + (b - a) * uz) * 1.4142135;
}
float tv_fbm(uint seed, int xi, float xf, int zi, float zf, int period, int octaves, float gain) {
    float sum = 0.0, amp = 1.0, norm = 0.0;
    int p = period;
    for (int i = 0; i < octaves; i++) {
        sum += amp * tv_grad2(tv_sub(seed, i), xi, xf, zi, zf, p);
        norm += amp;
        amp *= gain;
        p = max(2, p >> 1);
    }
    return sum / norm;
}
float tv_ridged(uint seed, int xi, float xf, int zi, float zf, int period, int octaves) {
    float sum = 0.0, amp = 0.5, norm = 0.0, weight = 1.0, ddx = 0.0, ddz = 0.0;
    int p = period;
    for (int i = 0; i < octaves; i++) {
        vec3 n = tv_grad2d(tv_sub(seed, i), xi, xf, zi, zf, p);
        float r = 1.0 - abs(n.x);
        r = r * r;
        ddx += n.y * float(period) * weight;
        ddz += n.z * float(period) * weight;
        float damp = 1.0 / (1.0 + 0.35 * (ddx * ddx + ddz * ddz));
        sum += r * amp * weight * damp;
        norm += amp;
        weight = min(1.0, max(0.0, r * 1.6));
        amp *= 0.5;
        p = max(2, p >> 1);
    }
    return min(1.0, sum / norm * 1.25);
}
