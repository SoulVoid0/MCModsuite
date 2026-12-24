#version 330 core
#include depth.glsl
// Far trees (FarBiomes): one instance per tree or clump, drawn as up to three blocky boxes (trunk, crown, crown top).
uniform sampler2DArray uTrees;   // 2 RGBA32F texels per tree: (x, y, z, scale), (biome, kind, height jitter, hash)
uniform sampler2D uPalette;
uniform int uRing;
uniform vec2 uTreeOrigin;        // world origin of the tree positions, relative to the camera
uniform float uCamYNeg;          // -camera Y
uniform vec4 uDrawRect;          // area this ring draws (relative to the camera): min x, min z, max x, max z
uniform vec4 uFinerRect;         // area a finer ring draws (min > max = none)
uniform float uCellF;
uniform int uBoxes;              // 3 = trunk + two crown boxes, 2 = crowns only
uniform int uFirst;              // first tree of this draw
uniform int uFaces;              // the faces to draw, 3 bits each: 0 = top, 1 = +x, 2 = -x, 3 = +z, 4 = -z
uniform int uFaceN;              // how many faces
uniform sampler2D uMask;
uniform vec2 uMaskRel;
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

bool vanillaAt(vec2 rel) {
    ivec2 t = ivec2(floor((rel - uMaskRel) / 16.0));
    if (t.x < 0 || t.y < 0 || t.x >= 128 || t.y >= 128) return false;
    return texelFetch(uMask, t, 0).r > 0.5;
}
vec4 tex(int idx) {
    return texelFetch(uTrees, ivec3(idx % 1024, idx / 1024, uRing), 0);
}
vec3 unpackRgb(float v) {
    int p = int(v + 0.5);
    return vec3(float((p >> 16) & 255), float((p >> 8) & 255), float(p & 255)) / 255.0;
}
void cullV() {
    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
}

void main() {
    vAlpha = 1.0;
    vWater = 0.0;
#ifdef VOXY
    vSunk = 0.0;
#endif
    int inst = uFirst + gl_InstanceID;
    vec4 a = tex(inst * 2);
    vec2 pos = uTreeOrigin + a.xz;
    if (pos.x < uDrawRect.x || pos.y < uDrawRect.y || pos.x >= uDrawRect.z || pos.y >= uDrawRect.w
        || (pos.x >= uFinerRect.x && pos.y >= uFinerRect.y && pos.x < uFinerRect.z && pos.y < uFinerRect.w)
        || vanillaAt(pos)) {
        cullV();
        return;
    }
    vec4 d = tex(inst * 2 + 1);
#ifdef VOXY
    if (d.y > -0.5) { // a tree: whole or not at all; a building ends where Voxy's begins
        if (a.y < uVoxyReach.z && voxyAt(pos)) {
            cullV();
            return;
        }
        vSunk = 1.0;
    }
#endif
    int vid = gl_VertexID, per = uFaceN * 6;
    int box = vid / per + (3 - uBoxes);
    int f = (uFaces >> ((vid % per) / 6 * 3)) & 7, k = vid % 6;
    float y0, y1, w;
    vec3 col;
    float base = a.y;
    if (d.y < -0.5) {
        // structure building (FarStructures): body box + roof box; colours packed as 0xRRGGBB
        int st = int(-d.y + 0.5) - 1;
        if (box == 0) { cullV(); return; }
        float w0 = a.w, hb = d.z;
        if (box == 1) {
            w = w0; y0 = base - 3.0; y1 = base + hb;
            col = unpackRgb(d.x);
        } else {
            col = unpackRgb(d.w);
            y0 = base + hb;
            if (st == 0) { w = max(1.5, w0 * 0.7); y1 = y0 + max(2.0, w0 * 0.6); }
            else if (st == 1) { w = w0 + 0.5; y1 = y0 + 1.0; }
            else if (st == 2) { w = w0 + 1.0; y1 = y0 + 2.0; }
            else { w = max(1.5, w0 * 0.55); y1 = y0 + max(2.0, hb * 0.9); }
        }
    } else {
        int b = int(d.x + 0.5), kind = int(d.y + 0.5);
        vec4 leaves = texelFetch(uPalette, ivec2(b, 3 + kind * 2), 0);
        vec4 trunk = texelFetch(uPalette, ivec2(b, 4 + kind * 2), 0);
        float scale = a.w;
        float h = leaves.a * d.z * min(1.6, pow(scale, 0.18));
        int shape = int(trunk.a / 100.0);
        float r = mod(trunk.a, 100.0) + 0.5;
        r = min(r * sqrt(scale), uCellF * 0.55);

        if (box == 0) {
            w = max(0.5, r * 0.22);
            y0 = base; y1 = base + h * 0.75;
            col = trunk.rgb;
        } else if (box == 1) {
            if (shape == 1) { w = r; y0 = base + h * 0.25; y1 = base + h * 0.68; }
            else if (shape == 2) { w = r * 1.15; y0 = base + h * 0.72; y1 = base + h * 0.92; }
            else { w = r; y0 = base + h * 0.38; y1 = base + h * 0.88; }
            col = leaves.rgb;
        } else {
            if (shape == 1) { w = r * 0.55; y0 = base + h * 0.68; y1 = base + h * 1.05; }
            else if (shape == 2) { cullV(); return; }
            else { w = r * 0.6; y0 = base + h * 0.88; y1 = base + h * 1.02; }
            col = leaves.rgb * 1.05;
        }
    }
    // blocky: whole blocks
    w = floor(w) + 0.5;
    y0 = floor(y0); y1 = max(y0 + 1.0, floor(y1 + 0.5));
    col *= 0.9 + 0.2 * fract(d.w * 0.6180339);

    vec2 q = Q[k];
    vec3 p, n;
    if (f == 0) {
        p = vec3(-w + 2.0 * w * q.x, y1, -w + 2.0 * w * q.y);
        n = vec3(0, 1, 0);
    } else {
        int di = f == 1 ? 1 : (f == 2 ? -1 : 0);
        int dj = f == 3 ? 1 : (f == 4 ? -1 : 0);
        float y = mix(y0, y1, q.y);
        float s = -w + 2.0 * w * q.x;
        if (di != 0) p = vec3(float(di) * w, y, s);
        else p = vec3(s, y, float(dj) * w);
        n = vec3(float(di), 0.0, float(dj));
    }
    vec3 rel = vec3(pos.x + p.x, uCamYNeg + p.y, pos.y + p.z);
    vRel = rel;
    vNormal = n;
    vColor = col;
    vec4 clip = uProjView * vec4(rel, 1.0);
    vW = clip.w;
    gl_Position = tv_boundDepth(clip, (uProjView * vec4(pos.x, uCamYNeg + 0.5 * (y0 + y1), pos.y, 1.0)).w);
}
