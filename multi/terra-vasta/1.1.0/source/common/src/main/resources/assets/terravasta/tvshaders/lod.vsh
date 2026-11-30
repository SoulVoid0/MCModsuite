#version 330 core
uniform sampler2DArray uHeights;
uniform sampler2DArray uColors;
uniform int uRing;
uniform int uN;              // cells per side
uniform float uCellF;        // cell size (blocks)
uniform vec3 uOriginRel;     // texel-0 min corner relative to camera; y = -camera Y
uniform ivec4 uHole;         // cells covered by the finer ring: minI, minJ, maxI, maxJ (exclusive); minI > maxI = none
uniform float uInner;        // unused (kept for old callers)
uniform sampler2D uMask;     // 128x128 chunks, 1 = vanilla draws this chunk
uniform vec2 uMaskRel;       // world min corner of mask texel 0, relative to camera
uniform float uSea;
uniform mat4 uProj;
uniform mat4 uView;
out vec3 vColor;
out vec3 vNormal;
out vec3 vRel;
out float vW;

const vec2 Q[6] = vec2[6](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));

float hAt(int i, int j) {
    return texelFetch(uHeights, ivec3(i + 1, j + 1, uRing), 0).r;
}
bool vanillaAt(vec2 rel) {
    ivec2 t = ivec2(floor((rel - uMaskRel) / 16.0));
    if (t.x < 0 || t.y < 0 || t.x >= 128 || t.y >= 128) return false;
    return texelFetch(uMask, t, 0).r > 0.5;
}
// cell drawn by a finer ring, or entirely covered by chunks vanilla is drawing
bool inHole(int i, int j) {
    if (i >= uHole.x && j >= uHole.y && i < uHole.z && j < uHole.w) return true;
    vec2 a = uOriginRel.xz + vec2(i + 1, j + 1) * uCellF;
    if (uCellF <= 16.0) return vanillaAt(a + 0.5 * uCellF);
    float e = uCellF - 1.0;
    return vanillaAt(a + 1.0) && vanillaAt(a + vec2(e, 1.0)) && vanillaAt(a + vec2(1.0, e)) && vanillaAt(a + vec2(e))
        && vanillaAt(a + 0.5 * uCellF);
}

void main() {
    int i = gl_InstanceID % uN, j = gl_InstanceID / uN;
    int f = gl_VertexID / 6, k = gl_VertexID % 6;
    vec2 cc = uOriginRel.xz + (vec2(i, j) + 1.5) * uCellF;
    if (inHole(i, j)) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    float h = hAt(i, j);
    bool water = h < uSea - 0.5;
    float top = floor((water ? uSea : h) + 0.5);
    vec4 cdata = texelFetch(uColors, ivec3(i + 1, j + 1, uRing), 0);
    vec3 base = cdata.rgb;
    float T = cdata.a * 2.0 - 1.0;

    float hx1 = hAt(i + 1, j), hx0 = hAt(i - 1, j), hz1 = hAt(i, j + 1), hz0 = hAt(i, j - 1);
    vec3 nTop = normalize(vec3(hx0 - hx1, 2.0 * uCellF, hz0 - hz1));
    float slope = 1.0 - nTop.y;

    vec3 col = base;
    if (!water) {
        vec3 rock = vec3(0.47, 0.46, 0.45);
        col = mix(col, rock, smoothstep(0.25, 0.45, slope));
        float snowy = smoothstep(-0.38, -0.5, T) * (1.0 - smoothstep(0.45, 0.7, slope));
        col = mix(col, vec3(0.93, 0.95, 0.98), snowy);
    }

    vec3 p;
    vec3 n;
    vec2 q = Q[k];
    if (f == 0) {
        p = vec3(q.x, top, q.y);
        n = water ? vec3(0, 1, 0) : nTop;
    } else {
        int di = f == 1 ? 1 : (f == 2 ? -1 : 0);
        int dj = f == 3 ? 1 : (f == 4 ? -1 : 0);
        int ni = i + di, nj = j + dj;
        float hn = hAt(ni, nj);
        float bottom = floor(max(hn, uSea) + 0.5);
        bool edge = ni < 0 || nj < 0 || ni >= uN || nj >= uN || inHole(ni, nj);
        if (edge) bottom = min(bottom, top) - uCellF * 2.0;
        if (bottom >= top) {
            gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
            return;
        }
        float y = mix(bottom, top, q.y);
        if (di != 0) p = vec3(di > 0 ? 1.0 : 0.0, y, q.x);
        else p = vec3(q.x, y, dj > 0 ? 1.0 : 0.0);
        n = vec3(float(di), 0.0, float(dj));
        col = mix(col, vec3(0.45, 0.43, 0.40), 0.5) * 0.92;
    }
    vec3 rel = vec3(uOriginRel.x + (float(i + 1) + p.x) * uCellF, uOriginRel.y + p.y, uOriginRel.z + (float(j + 1) + p.z) * uCellF);
    vRel = rel;
    vNormal = n;
    vColor = col;
    vec4 clip = uProj * uView * vec4(rel, 1.0);
    vW = clip.w;
    gl_Position = clip;
}
