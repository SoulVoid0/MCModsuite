#version 330 core
#include common.glsl
// Blocky volumetric clouds: the view ray walks a voxel grid (3D DDA) through the cloud layer. Each column's density
// (from the weather field, cloudgen.fsh) decides how tall its stack of voxels is, so clouds have real height: thin
// fair-weather puffs, thick rain clouds and storm towers. Three nested grids (32, 128, 512 blocks) keep the step count
// low out to the horizon. Voxels are opaque, like Minecraft blocks, so the march stops at the first hit.
in vec2 vUv;
uniform sampler2DArray uCloudTex;  // r = density, g = rain
uniform int uCloudN;               // texels per side
uniform float uCellL[3];           // column width per level
uniform vec2 uOffL[3];             // level origin relative to the camera (x, z)
uniform float uVoxY;               // voxel height
uniform float uBaseRel;            // cloud base Y relative to the camera
uniform float uMaxTop;             // highest possible cloud top above the base
uniform mat4 uInvProj;
uniform mat4 uInvView;
uniform sampler2D uSceneDepth;     // vanilla depth
uniform sampler2D uLodDepthTex;    // far terrain log depth
uniform mat4 uVanillaInvProj;
uniform vec3 uAmbient;
uniform float uMaxDist;
uniform uint uVoxSeed;
layout(location = 0) out vec4 oColor;
layout(location = 1) out float oDist;

uint vhash(ivec3 c) {
    uint h = uVoxSeed ^ (uint(c.x) * 0x8da6b343u) ^ (uint(c.y) * 0xd8163841u) ^ (uint(c.z) * 0xcb1ab31fu);
    h ^= h >> 16; h *= 0x7feb352du; h ^= h >> 15; h *= 0x846ca68bu; h ^= h >> 16;
    return h;
}

vec2 column(int L, ivec2 c) {
    return texelFetch(uCloudTex, ivec3(c, L), 0).rg;
}

// voxel rows [bottom, top) of a column with density d; carved tops for a less boxy outline
bool solid(int L, ivec3 v, vec2 dr) {
    float d = dr.x;
    if (d < 0.1) return false;
    float rain = dr.y;
    float h = (120.0 + 1500.0 * d * d + 900.0 * rain * d) / uVoxY;      // stack height in voxels
    float b = floor((1.0 - d) * 1.5 + 0.5) - floor(rain * 2.0);        // rain clouds hang lower
    float top = b + max(1.0, floor(h));
    if (float(v.y) < b || float(v.y) >= top) return false;
    // erode the upper part a little, per voxel, so towers get irregular blocky tops
    float f = (float(v.y) - b) / max(1.0, top - b);
    float keep = 1.0 - smoothstep(0.55, 1.0, f) * 0.55;
    if (L == 0 && float(vhash(v) & 1023u) / 1023.0 > keep) return false;
    return true;
}

void main() {
    vec4 v4 = uInvProj * vec4(vUv * 2.0 - 1.0, 1.0, 1.0);
    vec3 rd = normalize((uInvView * vec4(normalize(v4.xyz / v4.w), 0.0)).xyz);

    // scene distance along this pixel (vanilla terrain, or far terrain)
    float sceneDist = 1e30;
    float vd = texture(uSceneDepth, vUv).r;
    if (!tv_vanillaSky(vd)) {
        vec4 vp = uVanillaInvProj * vec4(vUv * 2.0 - 1.0, tv_vanillaNdcZ(vd), 1.0);
        float voxy = tv_voxyDist(vUv, vd);
        sceneDist = voxy > 0.0 ? voxy : length(vp.xyz / vp.w);
    }
    float ld = texture(uLodDepthTex, vUv).r;
    if (ld < 1.0) {
        // log depth stores clip w (view depth); convert to distance along this ray
        vec4 vv = uInvProj * vec4(vUv * 2.0 - 1.0, 1.0, 1.0);
        vec3 dirV = normalize(vv.xyz / vv.w);
        sceneDist = min(sceneDist, tv_logDepthToW(ld) / max(1e-4, -dirV.z));
    }

    // slab of the cloud layer
    float y0 = uBaseRel - uVoxY * 3.0, y1 = uBaseRel + uMaxTop;
    float tIn, tOut;
    if (abs(rd.y) < 1e-5) {
        if (0.0 < y0 || 0.0 > y1) discard;
        tIn = 0.0; tOut = uMaxDist;
    } else {
        float ta = (y0 - 0.0) / rd.y, tb = (y1 - 0.0) / rd.y;
        tIn = max(0.0, min(ta, tb));
        tOut = min(uMaxDist, max(ta, tb));
    }
    tOut = min(tOut, sceneDist);
    if (tIn >= tOut) discard;

    const float LEVEL_END[3] = float[3](3600.0, 14000.0, 1e9);
    const float NEAR = 112.0;
    float fogT = 0.0, fogRain = 0.0, tFirst = 1e30;
    float t = tIn;
    bool hit = false;
    vec3 n = vec3(0.0);
    vec2 hitDR = vec2(0.0);
    float hitF = 0.0;
    int steps = 0;
    for (int L = 0; L < 3 && !hit && t < tOut; L++) {
        float tEnd = min(tOut, LEVEL_END[L]);
        if (t >= tEnd) continue;
        vec3 cs = vec3(uCellL[L], uVoxY, uCellL[L]);
        vec3 org = vec3(uOffL[L].x, uBaseRel - uVoxY * 3.0, uOffL[L].y); // grid origin relative to the camera
        vec3 p = rd * (t + 0.01) - org;
        ivec3 c = ivec3(floor(p / cs));
        ivec3 stp = ivec3(sign(rd));
        vec3 inv = 1.0 / max(abs(rd), vec3(1e-6));
        vec3 nextB = (vec3(c) + max(vec3(stp), vec3(0.0))) * cs;
        vec3 tMax = vec3(t) + (nextB - p) * vec3(stp) * inv;
        tMax = mix(vec3(1e30), tMax, notEqual(stp, ivec3(0)));
        vec3 tDelta = cs * inv;
        // the face we entered through: the slab top/bottom when starting at the layer edge
        vec3 lastN = vec3(0.0, -float(stp.y), 0.0);
        for (int k = 0; k < 300; k++) {
            steps++;
            if (c.x < 0 || c.z < 0 || c.x >= uCloudN || c.z >= uCloudN) break;
            float tn = min(tMax.x, min(tMax.y, tMax.z));
            if (c.y >= 0) {
                vec2 dr = column(L, c.xz);
                ivec3 vv = ivec3(c.x, c.y - 3, c.z);
                if (solid(L, vv, dr)) {
                    if (t < NEAR) {
                        // close voxels (and the one the camera is in) are thin mist, not a wall
                        float seg = min(min(tn, tEnd), NEAR) - t;
                        fogT += seg;
                        fogRain = max(fogRain, dr.y);
                        tFirst = min(tFirst, t);
                    } else {
                        hit = true;
                        n = lastN;
                        hitDR = dr;
                        hitF = float(vv.y);
                        break;
                    }
                }
            }
            if (tn >= tEnd) { t = tEnd; break; }
            if (tMax.x <= tMax.y && tMax.x <= tMax.z) { c.x += stp.x; tMax.x += tDelta.x; lastN = vec3(-float(stp.x), 0.0, 0.0); }
            else if (tMax.y <= tMax.z) { c.y += stp.y; tMax.y += tDelta.y; lastN = vec3(0.0, -float(stp.y), 0.0); }
            else { c.z += stp.z; tMax.z += tDelta.z; lastN = vec3(0.0, 0.0, -float(stp.z)); }
            t = tn;
            if (c.y < 0 || float(c.y) * uVoxY > uMaxTop + uVoxY * 6.0) { t = tEnd; break; }
        }
        if (!hit) t = max(t, tEnd);
    }
    // mist of the near cloud voxels the ray passed through: you can see about 150 blocks inside a cloud
    float fogA = fogT > 0.0 ? (1.0 - exp(-fogT / 150.0)) * 0.85 : 0.0;
    vec3 fogCol = (uAmbient * 1.15 + uSunColor * 0.35) * (1.0 - fogRain * 0.45);
    if (!hit) {
        if (fogA <= 0.002) discard;
        oColor = vec4(fogCol * fogA, fogA);
        oDist = tFirst;
        return;
    }

    vec3 rel = rd * t;
    float d = hitDR.x, rain = hitDR.y;
    // light: sun on the faces that see it, sky light from above, darker towards the bottom of tall/rainy clouds
    float ndl = max(dot(n, uSunDir), 0.0);
    float height = clamp(hitF * uVoxY / (120.0 + 1500.0 * d * d + 900.0 * rain * d), 0.0, 1.0);
    float self = mix(0.78, 1.0, height) * (1.0 - rain * 0.5);
    vec3 col = vec3(1.0) * (uAmbient * (1.05 + 0.35 * n.y) * self + uSunColor * ndl * mix(0.6, 1.0, height) * (1.0 - rain * 0.3));
    if (n.y < -0.5) col *= mix(0.86, 0.6, rain);
    col = tv_haze(col, rel, rd);
    float fade = 1.0 - smoothstep(uMaxDist * 0.75, uMaxDist, t);
    float alpha = 0.97 * fade;
    // premultiplied (the half-res target is filtered when scaled up), with the near mist in front
    oColor = vec4(fogCol * fogA + (1.0 - fogA) * col * alpha, fogA + (1.0 - fogA) * alpha);
    oDist = min(t, tFirst);
}
