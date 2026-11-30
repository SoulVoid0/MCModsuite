// Mirror of dev.soulvoid.terravasta.core.terrain.TerrainModel#compute (keep in sync). Needs noise.glsl.
uniform uint uSeed;          // TerrainModel.s
uniform ivec4 uTerrainI;     // seaLevel, floorY, ceilingY, continentPeriod
uniform vec4 uTerrainF;      // oceanDepth, mountainHeight, landBias, mountainScale
uniform ivec3 uClimateP;     // tPeriod, hPeriod, wPeriod

struct TvColumn {
    float height;
    float elevation;
    float continent;
    float mountain;
    float ridge;
    float river;
    float temperature;
    float humidity;
};

TvColumn tv_column(int x, int z) {
    TvColumn o;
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
