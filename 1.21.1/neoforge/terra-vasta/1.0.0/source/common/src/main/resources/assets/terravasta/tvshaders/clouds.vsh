#version 330 core
#include noise.glsl
#include weather.glsl
uniform sampler2DArray uHeights;
uniform int uRings;
uniform int uTex;
uniform vec2 uRingOrigin[8];
uniform float uRingCell[8];

uniform int uN;               // cells per ring side
uniform float uCellF;         // cloud cell size
uniform ivec2 uOriginW;       // world min corner of cell 0 (absolute)
uniform vec2 uOriginRel;      // same, relative to camera
uniform ivec4 uHole;          // finer ring cells (minI, minJ, maxI, maxJ), none if minI > maxI
uniform float uBase;          // cloud base Y (absolute)
uniform float uCamYc;
uniform float uSeaC;
uniform mat4 uProj;
uniform mat4 uView;
out vec3 vRel;
out vec3 vN;
out float vShade;
out float vRainC;
out float vCurtain;
out float vW;

const vec2 Q[6] = vec2[6](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));

float groundAt(vec2 rel) {
    for (int L = 0; L < 8; L++) {
        if (L >= uRings) break;
        vec2 t = (rel - uRingOrigin[L]) / uRingCell[L];
        if (t.x > 1.0 && t.y > 1.0 && t.x < float(uTex) - 1.0 && t.y < float(uTex) - 1.0)
            return max(texture(uHeights, vec3(t / float(uTex), float(L))).r, uSeaC);
    }
    return uSeaC;
}

void kill() { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); }

void main() {
    int i = gl_InstanceID % uN, j = gl_InstanceID / uN;
    if (i >= uHole.x && j >= uHole.y && i < uHole.z && j < uHole.w) { kill(); return; }
    int wx = uOriginW.x + i * int(uCellF) + int(uCellF) / 2;
    int wz = uOriginW.y + j * int(uCellF) + int(uCellF) / 2;
    float cov = tv_coverage(wx, wz);
    float d = tv_cloud(cov);
    float rain = tv_rain(cov);
    if (d < 0.12) { kill(); return; }
    float thick = (28.0 + 230.0 * pow(d, 1.6)) * (1.0 + rain * 0.7);
    float base = uBase + (1.0 - d) * 26.0 - rain * 60.0;
    float topY = base + thick;
    // blocky but less boxy: shrink thin cells
    float inset = (1.0 - smoothstep(0.12, 0.3, d)) * 0.12;

    int f = gl_VertexID / 6, k = gl_VertexID % 6;
    vec2 q = Q[k];
    vec3 p;
    vec3 n;
    float curtain = 0.0;
    vec2 c0 = uOriginRel + vec2(i, j) * uCellF;
    if (f < 6) {
        float x0 = inset, x1 = 1.0 - inset;
        if (f == 0) { p = vec3(mix(x0, x1, q.x), topY, mix(x0, x1, q.y)); n = vec3(0, 1, 0); }
        else if (f == 1) { p = vec3(mix(x0, x1, q.x), base, mix(x0, x1, q.y)); n = vec3(0, -1, 0); }
        else {
            float y = mix(base, topY, q.y);
            if (f == 2) { p = vec3(x1, y, mix(x0, x1, q.x)); n = vec3(1, 0, 0); }
            else if (f == 3) { p = vec3(x0, y, mix(x0, x1, q.x)); n = vec3(-1, 0, 0); }
            else if (f == 4) { p = vec3(mix(x0, x1, q.x), y, x1); n = vec3(0, 0, 1); }
            else { p = vec3(mix(x0, x1, q.x), y, x0); n = vec3(0, 0, -1); }
        }
    } else {
        // rain curtain under raining cells
        if (rain < 0.15) { kill(); return; }
        float ground = groundAt(c0 + uCellF * 0.5);
        if (ground >= base) { kill(); return; }
        float y = mix(ground, base, q.y);
        float a = 0.15, b = 0.85;
        int s = f - 6;
        if (s == 0) { p = vec3(b, y, mix(a, b, q.x)); n = vec3(1, 0, 0); }
        else if (s == 1) { p = vec3(a, y, mix(a, b, q.x)); n = vec3(-1, 0, 0); }
        else if (s == 2) { p = vec3(mix(a, b, q.x), y, b); n = vec3(0, 0, 1); }
        else { p = vec3(mix(a, b, q.x), y, a); n = vec3(0, 0, -1); }
        curtain = rain;
    }
    vec3 rel = vec3(c0.x + p.x * uCellF, p.y - uCamYc, c0.y + p.z * uCellF);
    vRel = rel;
    vN = n;
    vShade = clamp((p.y - base) / max(thick, 1.0), 0.0, 1.0) * (1.0 - min(1.0, thick / 400.0) * 0.5);
    vRainC = rain;
    vCurtain = curtain;
    vec4 clip = uProj * uView * vec4(rel, 1.0);
    vW = clip.w;
    gl_Position = clip;
}
