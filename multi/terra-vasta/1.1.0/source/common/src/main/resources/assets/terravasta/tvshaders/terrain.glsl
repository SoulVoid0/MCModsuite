// Mirror of dev.soulvoid.terravasta.core.terrain.TerrainModel#compute (keep in sync). Needs noise.glsl.
uniform uint uSeed;          // TerrainModel.s
uniform ivec4 uTerrainI;     // seaLevel, floorY, ceilingY, continentPeriod
uniform vec4 uTerrainF;      // oceanDepth, mountainHeight, landBias, mountainScale
uniform ivec3 uClimateP;     // tPeriod, hPeriod, wPeriod
uniform int uShape;          // TerrainSettings.shape (1 = Terra Vasta 1.0 to 1.5, 2 = continents)

struct TvColumn {
    float height;
    float elevation;
    float continent;
    float mountain;
    float ridge;
    float river;
    float temperature;
    float humidity;
    float lakeLevel;   // shape 2: lake water level, or -1e9 = no lake
    int rock;          // shape 2: 0 none, 1 fold, 2 fault, 3 dome, 4 plateau, 5 volcanic
    float rockWeight;
};

TvColumn tv_column2(int x, int z);

TvColumn tv_column(int x, int z) {
    if (uShape >= 2) return tv_column2(x, z);
    TvColumn o;
    o.lakeLevel = -1e9;
    o.rock = 0;
    o.rockWeight = 0.0;
    uint s = uSeed;
    float wx = tv_fbm(tv_sub(s, 1), x, 0.0, z, 0.0, 8192, 3, 0.5) * 1100.0
        + tv_fbm(tv_sub(s, 3), x, 0.0, z, 0.0, 1024, 2, 0.5) * 140.0;
    float wz = tv_fbm(tv_sub(s, 2), x, 0.0, z, 0.0, 8192, 3, 0.5) * 1100.0
        + tv_fbm(tv_sub(s, 4), x, 0.0, z, 0.0, 1024, 2, 0.5) * 140.0;
    float fwx = floor(wx), fwz = floor(wz);
    int xi = x + int(fwx), zi = z + int(fwz);
    float xf = wx - fwx, zf = wz - fwz;

    float oceanDepth = uTerrainF.x, mountainHeight = uTerrainF.y;
    float c = tv_fbm(tv_sub(s, 10), xi, xf, zi, zf, uTerrainI.w, 5, 0.5) * 1.35 + uTerrainF.z;
    float inland = smoothstep(0.0, 0.45, c);
    float eOcean = 0.0, eLand = 0.0, hillN = 0.0, M = 0.0, R = 0.0, plateau = 0.0, river = 0.0;
    if (c < 0.02) {
        float slopeT = smoothstep(0.035, 0.11, -c);
        float depth = mix(3.0, 140.0, smoothstep(0.0, 0.04, -c));
        depth = mix(depth, oceanDepth, slopeT);
        depth -= slopeT * 45.0 * tv_fbm(tv_sub(s, 11), xi, xf, zi, zf, 2048, 3, 0.5);
        float sm = tv_ridged(tv_sub(s, 12), xi, xf, zi, zf, 4096, 3);
        float chain = smoothstep(0.2, 0.6, tv_fbm(tv_sub(s, 13), xi, xf, zi, zf, 16384, 2, 0.5));
        float peak = smoothstep(0.72, 1.0, sm) * slopeT * chain * (oceanDepth + 260.0);
        eOcean = -depth + peak;
    }
    if (c > -0.02) {
        float landT = smoothstep(0.0, 0.035, c);
        plateau = smoothstep(0.45, 0.75, tv_fbm(tv_sub(s, 20), xi, xf, zi, zf, 6144, 2, 0.5)) * inland * 220.0;
        float base = 2.0 + inland * 160.0 + plateau;
        hillN = tv_fbm(tv_sub(s, 21), xi, xf, zi, zf, 1536, 4, 0.5);
        float h01 = hillN * 0.5 + 0.5;
        float hills = h01 * h01 * 80.0 * (0.35 + inland);
        float detail = tv_fbm(tv_sub(s, 22), xi, xf, zi, zf, 256, 3, 0.5) * 5.0;
        int ms = int(uTerrainF.w + 0.5);
        float mm = tv_fbm(tv_sub(s, 23), xi, xf, zi, zf, 12288 * ms, 3, 0.5);
        M = smoothstep(-0.08, 0.30, mm) * smoothstep(-0.01, 0.14, c);
        if (M > 0.0) {
            R = tv_ridged(tv_sub(s, 24), xi, xf, zi, zf, 4096 * ms, ms > 1 ? 8 : 7);
            float rangeVar = 0.7 + 0.45 * (tv_fbm(tv_sub(s, 25), xi, xf, zi, zf, 16384 * ms, 2, 0.5) * 0.5 + 0.5);
            float rn = smoothstep(0.12, 0.62, R);
            eLand = pow(M, 1.2) * mountainHeight * pow(rn, 1.4) * rangeVar + M * 140.0 * R;
        }
        eLand += base + hills * landT + detail;
        float rv = abs(tv_fbm(tv_sub(s, 30), xi, xf, zi, zf, 6144, 3, 0.5));
        float w = 0.010 + 0.008 * inland;
        float channel = 1.0 - smoothstep(0.0, w, rv);
        float valley = 1.0 - smoothstep(0.0, w * 7.0, rv);
        float k = (1.0 - smoothstep(0.25, 0.6, M)) * smoothstep(0.01, 0.05, c);
        float valleyBed = min(eLand, max(-2.0, eLand * 0.3));
        eLand = mix(eLand, valleyBed, valley * k);
        eLand = mix(eLand, -6.0, channel * k);
        river = channel * k;
    }
    float e;
    if (c <= -0.02) e = eOcean;
    else if (c >= 0.02) e = eLand;
    else e = mix(eOcean, eLand, smoothstep(-0.02, 0.02, c));
    float height = clamp(float(uTerrainI.x) + e, float(uTerrainI.y), float(uTerrainI.z));
    o.height = height;
    o.elevation = height - float(uTerrainI.x);
    o.continent = c;
    o.mountain = M;
    o.ridge = R;
    o.river = river;
    float t = tv_fbm(tv_sub(s, 40), xi, xf, zi, zf, uClimateP.x, 2, 0.4) * 1.3;
    t -= max(0.0, o.elevation - 300.0) / 800.0;
    o.temperature = clamp(t, -1.0, 1.0);
    o.humidity = clamp(tv_fbm(tv_sub(s, 41), xi, xf, zi, zf, uClimateP.y, 2, 0.4) * 1.3, -1.0, 1.0);
    return o;
}

// ---------------------------------------------------------------- shape 2: continents (mirror of TerrainModel#computeContinental)
float tv_rnd(uint seed, int cx, int cz, int k) {
    return float(tv_hash2(tv_sub(seed, k), cx, cz) >> 8u) * (1.0 / 16777216.0);
}
float tv_ridgedStretch(uint seed, int xi, float xf, int zi, float zf, int period, int octaves, bool alongX) {
    if (alongX) return tv_ridged(seed, tv_fdiv(xi, 3), (float(tv_fmod(xi, 3)) + xf) / 3.0, zi, zf, period, octaves);
    return tv_ridged(seed, xi, xf, tv_fdiv(zi, 3), (float(tv_fmod(zi, 3)) + zf) / 3.0, period, octaves);
}
float tv_cone(float d, float p) {
    const float cr = 0.07;
    if (d < cr) {
        float q = d / cr;
        return pow(1.0 - cr, p) - 0.10 * (1.0 - q * q);
    }
    return pow(1.0 - d, p);
}

struct TvBase {
    TvColumn c;
    int xi, zi;
    float xf, zf;
};

TvBase tv_base2(int x, int z) {
    TvBase b;
    uint s = uSeed;
    float wx = tv_fbm(tv_sub(s, 1), x, 0.0, z, 0.0, 8192, 3, 0.5) * 1100.0
        + tv_fbm(tv_sub(s, 3), x, 0.0, z, 0.0, 1024, 2, 0.5) * 140.0;
    float wz = tv_fbm(tv_sub(s, 2), x, 0.0, z, 0.0, 8192, 3, 0.5) * 1100.0
        + tv_fbm(tv_sub(s, 4), x, 0.0, z, 0.0, 1024, 2, 0.5) * 140.0;
    float fwx = floor(wx), fwz = floor(wz);
    int xi = x + int(fwx), zi = z + int(fwz);
    float xf = wx - fwx, zf = wz - fwz;
    b.xi = xi; b.zi = zi; b.xf = xf; b.zf = zf;

    float oceanDepth = uTerrainF.x, mh = uTerrainF.y;
    int ms = int(uTerrainF.w + 0.5);
    float c = tv_fbm(tv_sub(s, 10), xi, xf, zi, zf, uTerrainI.w, 6, 0.5) * 1.35 + uTerrainF.z
        + tv_fbm(tv_sub(s, 14), xi, xf, zi, zf, 6144, 4, 0.55) * 0.10;
    float inland = smoothstep(0.0, 0.35, c);

    int vc = 4096 * ms;
    int vcx = tv_fdiv(x, vc), vcz = tv_fdiv(z, vc);
    float vd = 2.0, vh = 0.0;
    if (tv_rnd(s, vcx, vcz, 110) < 0.14) {
        float vr = (650.0 + 850.0 * tv_rnd(s, vcx, vcz, 111)) * float(ms);
        vh = (0.3 + 0.45 * tv_rnd(s, vcx, vcz, 112)) * mh;
        int px = vcx * vc + int(vr + tv_rnd(s, vcx, vcz, 113) * (float(vc) - 2.0 * vr));
        int pz = vcz * vc + int(vr + tv_rnd(s, vcx, vcz, 114) * (float(vc) - 2.0 * vr));
        float dx = float(x - px), dz = float(z - pz);
        vd = sqrt(dx * dx + dz * dz) / vr;
    }

    float eOcean = 0.0, eLand = 0.0, M = 0.0, ridge = 0.0, river = 0.0, rockW = 0.0;
    int rock = 0;
    if (c < 0.02) {
        float slopeT = smoothstep(0.03, 0.09, -c);
        float depth = mix(3.0, 160.0, smoothstep(0.0, 0.03, -c));
        depth = mix(depth, oceanDepth, slopeT);
        depth -= slopeT * 45.0 * tv_fbm(tv_sub(s, 11), xi, xf, zi, zf, 2048, 3, 0.5);
        float sm = tv_ridged(tv_sub(s, 12), xi, xf, zi, zf, 4096, 3);
        float chain = smoothstep(0.2, 0.6, tv_fbm(tv_sub(s, 13), xi, xf, zi, zf, 16384, 2, 0.5));
        eOcean = -depth + smoothstep(0.72, 1.0, sm) * slopeT * chain * oceanDepth * 0.8;
        float arch = smoothstep(0.2, 0.55, tv_fbm(tv_sub(s, 16), xi, xf, zi, zf, 24576, 2, 0.5)) * smoothstep(0.005, 0.04, -c);
        if (arch > 0.0) {
            float isl = tv_fbm(tv_sub(s, 15), xi, xf, zi, zf, 2304, 3, 0.5) + (arch - 1.0) * 0.8;
            if (isl > 0.18) {
                float top = 5.0 + 60.0 * smoothstep(0.55, 0.85, isl) * (0.6 + 0.4 * tv_fbm(tv_sub(s, 17), xi, xf, zi, zf, 384, 2, 0.5));
                float pedestal = mix(eOcean, -24.0, smoothstep(0.18, 0.42, isl));
                eOcean = max(eOcean, mix(pedestal, top, smoothstep(0.42, 0.62, isl)));
            }
        }
        if (vd < 1.0) eOcean = max(eOcean, mix(eOcean, vh * 0.3, tv_cone(vd, 0.9)));
    }
    if (c > -0.02) {
        float landT = smoothstep(0.0, 0.03, c);
        float hillN = tv_fbm(tv_sub(s, 21), xi, xf, zi, zf, 1536, 4, 0.5);
        float h01 = hillN * 0.5 + 0.5;
        float lowland = 2.0 + inland * 110.0 + h01 * h01 * 70.0 * (0.35 + inland) * landT
            + tv_fbm(tv_sub(s, 22), xi, xf, zi, zf, 256, 3, 0.5) * 5.0;
        float mm = tv_fbm(tv_sub(s, 23), xi, xf, zi, zf, 12288 * ms, 3, 0.5);
        M = smoothstep(-0.08, 0.30, mm) * smoothstep(-0.01, 0.12, c);
        float relief = 0.0;
        if (M > 0.0) {
            float pa = smoothstep(-0.12, 0.12, tv_fbm(tv_sub(s, 50), xi, xf, zi, zf, 32768 * ms, 2, 0.5));
            float pb = smoothstep(-0.12, 0.12, tv_fbm(tv_sub(s, 51), xi, xf, zi, zf, 32768 * ms, 2, 0.5));
            float wFold = pa * pb, wFault = pa * (1.0 - pb), wDome = (1.0 - pa) * pb, wPlat = (1.0 - pa) * (1.0 - pb);
            float m12 = pow(M, 1.2);
            if (wFold > 0.0) {
                float o = smoothstep(-0.15, 0.15, tv_fbm(tv_sub(s, 52), xi, xf, zi, zf, 65536 * ms, 1, 0.5));
                int oct = ms > 1 ? 8 : 7;
                float rf = 0.0;
                if (o > 0.0) rf += o * tv_ridgedStretch(tv_sub(s, 24), xi, xf, zi, zf, 4096 * ms, oct, true);
                if (o < 1.0) rf += (1.0 - o) * tv_ridgedStretch(tv_sub(s, 24), xi, xf, zi, zf, 4096 * ms, oct, false);
                float rangeVar = 0.7 + 0.45 * (tv_fbm(tv_sub(s, 25), xi, xf, zi, zf, 16384 * ms, 2, 0.5) * 0.5 + 0.5);
                float rn = smoothstep(0.12, 0.62, rf);
                relief += wFold * (m12 * mh * pow(rn, 1.4) * rangeVar + M * 140.0 * rf);
                ridge += wFold * rf;
            }
            if (wFault > 0.0) {
                int p = 2400 * ms;
                float sh = tv_fbm(tv_sub(s, 53), xi, xf, zi, zf, 6144 * ms, 2, 0.5) * float(p) * 0.8;
                float fsh = floor(sh);
                int u = xi + int(fsh);
                float t = (float(tv_fmod(u, p)) + xf + (sh - fsh)) / float(p);
                int blk = tv_fdiv(u, p);
                float hb = 0.55 + 0.45 * (tv_fbm(tv_sub(s, 54), blk * 977, 0.0, zi, zf, 8192 * ms, 2, 0.5) * 0.5 + 0.5);
                float prof = smoothstep(0.0, 0.8, t) * (1.0 - smoothstep(0.86, 1.0, t));
                relief += wFault * (m12 * mh * 0.6 * hb * prof + M * 40.0 * tv_fbm(tv_sub(s, 58), xi, xf, zi, zf, 512, 2, 0.5));
                ridge += wFault * (0.35 + 0.5 * prof);
            }
            if (wDome > 0.0) {
                float dv = smoothstep(-0.05, 0.55, tv_fbm(tv_sub(s, 55), xi, xf, zi, zf, 5120 * ms, 2, 0.4));
                relief += wDome * m12 * mh * 0.5 * (1.0 - (1.0 - dv) * (1.0 - dv));
                ridge += wDome * 0.2;
            }
            if (wPlat > 0.0) {
                float v = smoothstep(-0.15, 0.35, tv_fbm(tv_sub(s, 56), xi, xf, zi, zf, 4096 * ms, 3, 0.5)) * 4.0;
                float fl = floor(v);
                float terr = (fl + smoothstep(0.72, 1.0, v - fl)) * 0.25;
                float canyon = 1.0 - smoothstep(0.0, 0.045, abs(tv_fbm(tv_sub(s, 57), xi, xf, zi, zf, 3072 * ms, 3, 0.5)));
                relief += wPlat * m12 * mh * 0.42 * terr * (1.0 - 0.85 * canyon);
                ridge += wPlat * 0.6;
            }
            float wMax = wFold;
            rock = 1;
            if (wFault > wMax) { wMax = wFault; rock = 2; }
            if (wDome > wMax) { wMax = wDome; rock = 3; }
            if (wPlat > wMax) { wMax = wPlat; rock = 4; }
            rockW = M * wMax;
        }
        eLand = lowland + relief;
        if (vd < 1.0) {
            float p = tv_cone(vd, 1.7) * (0.92 + 0.08 * tv_fbm(tv_sub(s, 62), xi, xf, zi, zf, 128, 2, 0.5));
            float v = lowland + vh * p;
            if (v > eLand) {
                eLand = v;
                rock = 5;
                rockW = smoothstep(0.0, 0.25, p);
            }
            M = max(M, smoothstep(0.0, 0.3, p));
            ridge = max(ridge, 0.4 * smoothstep(0.0, 0.3, p));
        }
        float rv = abs(tv_fbm(tv_sub(s, 30), xi, xf, zi, zf, 6144, 3, 0.5));
        float w = 0.010 + 0.008 * inland;
        float channel = 1.0 - smoothstep(0.0, w, rv);
        float valley = 1.0 - smoothstep(0.0, w * 7.0, rv);
        float k = (1.0 - smoothstep(0.25, 0.6, M)) * smoothstep(0.01, 0.05, c);
        float valleyBed = min(eLand, max(-2.0, eLand * 0.3));
        eLand = mix(eLand, valleyBed, valley * k);
        eLand = mix(eLand, -6.0, channel * k);
        river = channel * k;
    } else if (vd < 1.0) {
        rock = 5;
        rockW = smoothstep(0.6, 0.9, tv_cone(vd, 0.9));
    }
    float e;
    if (c <= -0.02) e = eOcean;
    else if (c >= 0.02) e = eLand;
    else e = mix(eOcean, eLand, smoothstep(-0.02, 0.02, c));
    b.c.height = float(uTerrainI.x) + e;
    b.c.elevation = e;
    b.c.continent = c;
    b.c.mountain = M;
    b.c.ridge = clamp(ridge, 0.0, 1.0);
    b.c.river = river;
    b.c.rock = rock;
    b.c.rockWeight = rockW;
    b.c.lakeLevel = -1e9;
    b.c.temperature = 0.0;
    b.c.humidity = 0.0;
    return b;
}

const int TV_LAKE_CELL[2] = int[2](3072, 512);
const float TV_LAKE_CHANCE[2] = float[2](0.45, 0.35);
const float TV_LAKE_R0[2] = float[2](140.0, 10.0);
const float TV_LAKE_R1[2] = float[2](520.0, 30.0);
const float TV_RIM_X[8] = float[8](1.0, 0.70710677, 0.0, -0.70710677, -1.0, -0.70710677, 0.0, 0.70710677);
const float TV_RIM_Z[8] = float[8](0.0, 0.70710677, 1.0, 0.70710677, 0.0, -0.70710677, -1.0, -0.70710677);

// lake level of a lake cell, or -1e9 when it has no lake (TerrainModel#lake)
float tv_lakeLevel(int g, int lx, int lz, float r) {
    int sea = uTerrainI.x;
    TvColumn col = tv_base2(lx, lz).c;
    if (col.continent < 0.03 || col.mountain > 0.45 || col.rock == 5 || col.river > 0.02 || col.height < float(sea) + 4.0)
        return -1e9;
    float centre = col.height;
    float level = 3.4e38;
    for (int i = 0; i < 8; i++) {
        TvColumn rc = tv_base2(lx + int(floor(TV_RIM_X[i] * 1.15 * r + 0.5)), lz + int(floor(TV_RIM_Z[i] * 1.15 * r + 0.5))).c;
        level = min(level, rc.height);
    }
    level = floor(level) - 1.0;
    if (level < float(sea) + 3.0 || centre > level + 10.0 + 0.08 * r) return -1e9;
    return level;
}

TvColumn tv_column2(int x, int z) {
    uint s = uSeed;
    TvBase b = tv_base2(x, z);
    TvColumn o = b.c;
    for (int g = 0; g < 2; g++) {
        int cell = TV_LAKE_CELL[g];
        int cx = tv_fdiv(x, cell), cz = tv_fdiv(z, cell);
        if (tv_rnd(s, cx, cz, 100 + 10 * g) >= TV_LAKE_CHANCE[g]) continue;
        float r = TV_LAKE_R0[g] + TV_LAKE_R1[g] * tv_rnd(s, cx, cz, 101 + 10 * g);
        int lx = cx * cell + int(1.5 * r + tv_rnd(s, cx, cz, 102 + 10 * g) * (float(cell) - 3.0 * r));
        int lz = cz * cell + int(1.5 * r + tv_rnd(s, cx, cz, 103 + 10 * g) * (float(cell) - 3.0 * r));
        float dx = float(x - lx), dz = float(z - lz);
        float d = sqrt(dx * dx + dz * dz);
        if (d >= 1.45 * r) continue;
        float level = tv_lakeLevel(g, lx, lz, r);
        if (level < -1e8) continue;
        float q = d / (r * (0.85 + 0.25 * tv_fbm(tv_sub(s, 104 + 10 * g), x, 0.0, z, 0.0, g == 0 ? 256 : 48, 2, 0.5)));
        if (q >= 1.3) continue;
        float base = o.height, h;
        if (q < 1.0) {
            float depth = g == 0 ? 5.0 + 0.05 * r : 2.0 + 0.1 * r;
            float bed = level + 1.5 - (depth + 1.5) * min(1.0, (1.0 - q * q) * 2.5);
            h = min(base, bed);
            o.lakeLevel = level;
        } else {
            h = level + 1.5 + (base - level - 1.5) * smoothstep(1.0, 1.3, q);
        }
        o.height = h;
        o.river = 0.0;
        break;
    }
    float height = clamp(o.height, float(uTerrainI.y), float(uTerrainI.z));
    o.height = height;
    o.elevation = height - float(uTerrainI.x);
    int xi = b.xi, zi = b.zi;
    float xf = b.xf, zf = b.zf;
    float t = tv_fbm(tv_sub(s, 40), xi, xf, zi, zf, uClimateP.x, 2, 0.4) * 1.3;
    t -= max(0.0, o.elevation - 300.0) / 800.0;
    o.temperature = clamp(t, -1.0, 1.0);
    o.humidity = clamp(tv_fbm(tv_sub(s, 41), xi, xf, zi, zf, uClimateP.y, 2, 0.4) * 1.3, -1.0, 1.0);
    return o;
}
