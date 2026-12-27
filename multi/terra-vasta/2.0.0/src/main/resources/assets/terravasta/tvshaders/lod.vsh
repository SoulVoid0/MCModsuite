#version 330 core
#include depth.glsl
uniform sampler2DArray uHeights;
uniform sampler2DArray uColors;
uniform usampler2DArray uBiomes; // biome index per ring cell (FarBiomes), 65535 = unknown
uniform sampler2D uPalette;      // biome colours, see FarBiomes.putRow
uniform int uBiomeOk;            // 1 = this ring has biome data
uniform vec2 uBiomeOrigin;       // texel-0 min corner of this ring's biome layer, relative to the camera
uniform int uRing;
uniform int uN;              // cells per side
uniform int uTexN;           // ring texture size (uN + 2)
uniform float uCellF;        // cell size (blocks)
uniform vec3 uOriginRel;     // texel-0 min corner relative to camera; y = -camera Y
uniform ivec2 uOriginW;      // texel-0 min corner in world blocks (for stable per-cell variation)
uniform ivec4 uHole;         // cells covered by the finer ring: minI, minJ, maxI, maxJ (exclusive); minI > maxI = none
uniform ivec3 uTile;         // the cells of this draw: first i, first j, cells per row
uniform int uFaces;          // the faces to draw, 3 bits each: 0 = top, 1 = +x, 2 = -x, 3 = +z, 4 = -z
uniform sampler2D uMask;     // 128x128 chunks, 1 = vanilla draws this chunk
uniform float uVanillaFloor; // lowest Y vanilla draws (render distance below the camera); under it the far terrain fills in
uniform vec2 uMaskRel;       // world min corner of mask texel 0, relative to camera
uniform float uSea;
uniform int uPlanet;         // 1 = no biomes: snow lies where the climate is polar (temperature under -0.45, core.planet.Climate)
uniform int uPass;           // 0 = ground (sea floor under water), 1 = water surface
uniform int uTreeRings;      // rings that draw tree instances; further rings show forests as canopy colour
uniform mat4 uProjView;
out vec3 vColor;
out vec3 vNormal;
out vec3 vRel;
out float vW;
out float vAlpha;
out float vWater;
#ifdef VOXY
out float vSunk;
#include voxy.glsl
#endif

const vec2 Q[6] = vec2[6](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));

float hAt(int i, int j) {
    return texelFetch(uHeights, ivec3(i + 1, j + 1, uRing), 0).r;
}
bool vanillaAt(vec2 rel) {
    ivec2 t = ivec2(floor((rel - uMaskRel) / 16.0));
    if (t.x < 0 || t.y < 0 || t.x >= 128 || t.y >= 128) return false;
    return texelFetch(uMask, t, 0).r > 0.5;
}
bool ringHole(int i, int j) {
    return i >= uHole.x && j >= uHole.y && i < uHole.z && j < uHole.w;
}
// cell entirely covered by chunks vanilla is drawing
bool covered(int i, int j) {
    vec2 a = uOriginRel.xz + vec2(i + 1, j + 1) * uCellF;
    if (uCellF <= 16.0) return vanillaAt(a + 0.5 * uCellF);
    float e = uCellF - 1.0;
    return vanillaAt(a + 1.0) && vanillaAt(a + vec2(e, 1.0)) && vanillaAt(a + vec2(1.0, e)) && vanillaAt(a + vec2(e))
        && vanillaAt(a + 0.5 * uCellF);
}
bool inHole(int i, int j) {
    return ringHole(i, j) || covered(i, j);
}
// height the far terrain draws a cell to: under chunks vanilla draws, only up to where vanilla stops drawing
float drawH(int i, int j) {
    float h = hAt(i, j);
    return covered(i, j) ? min(h, uVanillaFloor) : h;
}
int biomeAt(vec2 relCenter) {
    if (uBiomeOk == 0) return 65535;
    ivec2 t = ivec2(floor((relCenter - uBiomeOrigin) / uCellF));
    if (t.x < 0 || t.y < 0 || t.x >= uTexN || t.y >= uTexN) return 65535;
    return int(texelFetch(uBiomes, ivec3(t, uRing), 0).r);
}
vec4 pal(int b, int row) {
    return texelFetch(uPalette, ivec2(b, row), 0);
}
uint ihash(ivec2 c) {
    uint h = uint(c.x) * 0x8da6b343u ^ uint(c.y) * 0xd8163841u;
    h ^= h >> 16; h *= 0x7feb352du; h ^= h >> 15; h *= 0x846ca68bu; h ^= h >> 16;
    return h;
}
// height above which a biome is snowy (vanilla: temperature drops 0.05 per 40 blocks above y 80, snow below 0.15)
float snowLine(float temperature) {
    return 80.0 + (temperature - 0.15) * 800.0;
}

void main() {
    int i = uTile.x + gl_InstanceID % uTile.z, j = uTile.y + gl_InstanceID / uTile.z;
    int f = (uFaces >> (gl_VertexID / 6 * 3)) & 7, k = gl_VertexID % 6;
    vec2 cc = uOriginRel.xz + (vec2(i, j) + 1.5) * uCellF;
    vAlpha = 1.0;
    vWater = 0.0;
    bool cov = !ringHole(i, j) && covered(i, j);
    if (ringHole(i, j) || (cov && (uPass == 1 || hAt(i, j) <= uVanillaFloor))) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    float h = cov ? uVanillaFloor : hAt(i, j);
    // ring data: height, water surface (sea or a lake above it), mountain kind + weight
    vec4 hd = texelFetch(uHeights, ivec3(i + 1, j + 1, uRing), 0);
    float wl = hd.g != 0.0 ? hd.g : uSea;
    int rk = int(floor(hd.b));
    float rw = hd.b - floor(hd.b);
    bool water = hAt(i, j) < wl - 0.5;
    if (uPass == 1 && (!water || f != 0)) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    float top = floor(h + 0.5);
    vec4 cdata = texelFetch(uColors, ivec3(i + 1, j + 1, uRing), 0);
    float T = cdata.a * 2.0 - 1.0;
    int b = biomeAt(cc);
    bool known = b != 65535;
    // per cell brightness variation (like block textures: shows how far away the ground is)
    uint hv = ihash(uOriginW / int(uCellF) + ivec2(i, j));
    float vary = 0.93 + 0.14 * float(hv & 255u) / 255.0;

    float hx1 = hAt(i + 1, j), hx0 = hAt(i - 1, j), hz1 = hAt(i, j + 1), hz0 = hAt(i, j - 1);
    vec3 nTop = normalize(vec3(hx0 - hx1, 2.0 * uCellF, hz0 - hz1));
    float slope = 1.0 - nTop.y;

    vec3 col;
    vec3 rock = vec3(0.47, 0.46, 0.45);
    // each kind of mountain has its own look, so ranges can be told apart from far away
    if (rk == 5) rock = mix(rock, vec3(0.20, 0.19, 0.20), rw);                         // volcanic: dark basalt and ash
    else if (rk == 4) rock = mix(rock, mix(vec3(0.70, 0.40, 0.26), vec3(0.82, 0.64, 0.46),
        step(0.5, fract(floor(h + 0.5) / 23.0))), rw);                                // plateau: banded sandstone cliffs
    else if (rk == 3) rock = mix(rock, vec3(0.66, 0.62, 0.58), rw);                    // dome: pale granite
    else if (rk == 2) rock = mix(rock, vec3(0.52, 0.48, 0.44), rw);                    // fault-block: bare brown scarps
    float rockSlope = rk == 5 ? 0.0 : (rk == 2 || rk == 4 ? 0.12 : 0.3);
    vec3 snowC = vec3(0.93, 0.95, 0.98);
    if (uPass == 1) {
        vec3 wc = known ? pal(b, 2).rgb : vec3(0.15, 0.35, 0.65);
        // vanilla's water: the biome's colour times the mean of the water texture, and as see-through as that texture
        col = wc * 0.69;
        // over a deep bed, which is black, it is painted as one with it: at a flat angle that bed lies tens of kilometres
        // off, pale with haze or past the last ring, and the sea had light and dark stripes
        float deep = smoothstep(15.0, 40.0, wl - h);
        vAlpha = mix(0.7, 1.0, deep);
#ifdef VOXY
        col *= mix(1.0, 0.9, deep); // Voxy lays its water under the game's, which makes both lighter
#else
        col *= mix(1.0, 0.73, deep);
#endif
        vWater = 1.0;
        bool frozen = known && (uPlanet == 1 ? T < -0.45 : pal(b, 2).a > 0.5 && wl >= snowLine(pal(b, 0).a));
        if (frozen) { col = vec3(0.62, 0.74, 0.92); vAlpha = 0.97; vWater = 0.0; }
        top = floor(wl + 0.5) - 0.12;
    } else if (known) {
        vec4 t0 = pal(b, 0);
        col = water ? pal(b, 1).rgb : t0.rgb;
        // tufts of grass stand on green ground and darken it a little (measured against the chunks near by)
        if (!water) col *= 1.0 - 0.08 * smoothstep(0.02, 0.10, t0.g - max(t0.r, t0.b));
        if (!water) {
            // far rings: forests as canopy colour
            if (uRing >= uTreeRings) {
                float canopy = pal(b, 1).a;
                col = mix(col, pal(b, 3).rgb * 0.82, canopy);
            }
            col = mix(col, rock, max(smoothstep(0.3, 0.5, slope), rw * smoothstep(rockSlope, rockSlope + 0.2, slope)));
            bool precip = pal(b, 2).a > 0.5;
            float sl = snowLine(t0.a) + (float((hv >> 8) & 15u) - 7.5);
            if (uPlanet == 1 ? T < -0.45 : precip && top >= sl) col = mix(col, snowC, 1.0 - smoothstep(0.55, 0.8, slope));
        }
    } else {
        col = cdata.rgb;
        if (!water) {
            col = mix(col, rock, max(smoothstep(0.25, 0.45, slope), rw * smoothstep(rockSlope, rockSlope + 0.2, slope)));
            float snowy = smoothstep(-0.38, -0.5, T) * (1.0 - smoothstep(0.45, 0.7, slope));
            col = mix(col, snowC, snowy);
        }
    }
    // built ground (ruined cities, roads, farm fields; its share of the cell comes from FarSample): its own colour, not
    // the biome's
    if (uPass == 0 && hd.a > 0.0 && !water)
        col = mix(col, cdata.rgb, min(hd.a, 1.0));
    if (uPass == 0 && water) {
        // the bed: skylight fades by one level a block, as in vanilla
        float s = clamp(1.0 - (wl - h) / 15.0, 0.0, 1.0);
        col *= max(s / (4.0 - 3.0 * s), 0.04);
    }
    if (uPass == 0) col *= vary;

    vec3 p;
    vec3 n;
    vec2 q = Q[k];
    if (f == 0) {
        p = vec3(q.x, top, q.y);
        n = uPass == 1 ? vec3(0, 1, 0) : nTop;
    } else {
        int di = f == 1 ? 1 : (f == 2 ? -1 : 0);
        int dj = f == 3 ? 1 : (f == 4 ? -1 : 0);
        int ni = i + di, nj = j + dj;
        bool outside = ni < 0 || nj < 0 || ni >= uN || nj >= uN || ringHole(ni, nj);
        float hn = outside ? hAt(ni, nj) : drawH(ni, nj);
        float bottom = floor(hn + 0.5);
        bool edge = outside;
        if (edge) bottom = min(bottom, top) - uCellF * 2.0;
        if (bottom >= top) {
            gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
            return;
        }
        float y = mix(bottom, top, q.y);
        if (di != 0) p = vec3(di > 0 ? 1.0 : 0.0, y, q.x);
        else p = vec3(q.x, y, dj > 0 ? 1.0 : 0.0);
        n = vec3(float(di), 0.0, float(dj));
        // low steps look like the top block's side; tall cliffs turn to rock with a darker foot (ambient occlusion)
        float stepH = top - bottom;
        float cliff = smoothstep(2.0, 7.0, stepH);
        col = mix(col, rock * vary, cliff * 0.6);
        col *= mix(mix(1.0, 0.86, cliff), 1.0, clamp((y - bottom) / max(4.0, uCellF), 0.0, 1.0));
    }
    vec3 rel = vec3(uOriginRel.x + (float(i + 1) + p.x) * uCellF, uOriginRel.y + p.y, uOriginRel.z + (float(j + 1) + p.z) * uCellF);
    vRel = rel;
    vNormal = n;
    vColor = col;
    float sink = 0.0;
#ifdef VOXY
    // where Voxy draws this land, keep it, but lower: a gap in Voxy's shows ground and not the sky, and what of Voxy's
    // lies deep under it is left out (client.VoxyDepth)
    vSunk = 1.0;
    if (top < uVoxyReach.z && voxyAt(cc))
        sink = 2.0 + 0.125 * uCellF;
    rel.y -= sink;
#endif
    vec4 clip = uProjView * vec4(rel, 1.0);
    vW = clip.w;
    gl_Position = tv_boundDepth(clip, (uProjView * vec4(cc.x, uOriginRel.y + top - sink, cc.y, 1.0)).w);
}
