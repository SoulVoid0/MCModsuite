#version 330 core
// Far trees (FarBiomes): one instance per tree or clump, drawn as up to three blocky boxes (trunk, crown, crown top).
uniform sampler2DArray uTrees;   // 2 RGBA32F texels per tree: (x, y, z, scale), (biome, kind, height jitter, hash)
uniform sampler2D uPalette;
uniform int uRing;
uniform vec2 uTreeOrigin;        // world origin of the tree positions, relative to the camera
uniform float uCamYNeg;          // -camera Y
uniform vec4 uDrawRect;          // area this ring draws (relative to the camera): min x, min z, max x, max z
uniform vec4 uBuildRect;         // the same for buildings: the last tree ring draws the cities of the rings beyond it too
uniform vec4 uFinerRect;         // area a finer ring draws (min > max = none)
uniform float uCellF;
uniform int uBoxes;              // 3 = trunk + two crown boxes, 2 = crowns only
uniform sampler2D uMask;
uniform vec2 uMaskRel;
uniform mat4 uProj;
uniform mat4 uView;
out vec3 vColor;
out vec3 vNormal;
out vec3 vRel;
out float vW;
out float vAlpha;
out float vWater;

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
    vec4 a = tex(gl_InstanceID * 2);
    vec4 d = tex(gl_InstanceID * 2 + 1);
    vec2 pos = uTreeOrigin + a.xz;
    vec4 area = d.y < -0.5 ? uBuildRect : uDrawRect;
    if (pos.x < area.x || pos.y < area.y || pos.x >= area.z || pos.y >= area.w
        || (pos.x >= uFinerRect.x && pos.y >= uFinerRect.y && pos.x < uFinerRect.z && pos.y < uFinerRect.w)
        || vanillaAt(pos)) {
        cullV();
        return;
    }
    int vid = gl_VertexID;
    int box = vid / 30 + (3 - uBoxes);
    int f = (vid % 30) / 6, k = vid % 6;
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
        col *= 0.88;
    }
    vec3 rel = vec3(pos.x + p.x, uCamYNeg + p.y, pos.y + p.z);
    vRel = rel;
    vNormal = n;
    vColor = col;
    vec4 clip = uProj * uView * vec4(rel, 1.0);
    vW = clip.w;
    gl_Position = clip;
}
