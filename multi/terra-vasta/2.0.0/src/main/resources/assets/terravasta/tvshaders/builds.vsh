#version 330 core
#include depth.glsl
// Player builds in the far terrain (FarBuilds): one instance per cube, 6 faces of 2 triangles; faces another built
// cube covers are dropped (face mask), and so is everything in chunks vanilla draws itself.
layout(location = 0) in ivec3 aCell;   // cube position in cubes, relative to the region and the world bottom
layout(location = 1) in uvec2 aColor;  // top colour | face mask << 24, side colour
uniform vec3 uOrigin;                  // region / world-bottom origin relative to the camera
uniform float uScale;                  // cube size in blocks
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
#endif

const vec2 Q[6] = vec2[6](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));

bool vanillaAt(vec2 rel) {
    ivec2 t = ivec2(floor((rel - uMaskRel) / 16.0));
    if (t.x < 0 || t.y < 0 || t.x >= 128 || t.y >= 128) return false;
    return texelFetch(uMask, t, 0).r > 0.5;
}
vec3 rgb(uint p) {
    return vec3(float((p >> 16) & 255u), float((p >> 8) & 255u), float(p & 255u)) / 255.0;
}

void main() {
    vAlpha = 1.0;
    vWater = 0.0;
#ifdef VOXY
    vSunk = 0.0;
#endif
    int f = gl_VertexID / 6, k = gl_VertexID % 6;
    uint mask = aColor.x >> 24;
    vec3 base = uOrigin + vec3(aCell) * uScale;
    if ((mask & (1u << uint(f))) == 0u || vanillaAt(base.xz + 0.5 * uScale)) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    vec2 q = Q[k];
    vec3 p, n;
    if (f == 0) { p = vec3(q.x, 1.0, q.y); n = vec3(0, 1, 0); }
    else if (f == 1) { p = vec3(q.x, 0.0, q.y); n = vec3(0, -1, 0); }
    else if (f == 2) { p = vec3(1.0, q.y, q.x); n = vec3(1, 0, 0); }
    else if (f == 3) { p = vec3(0.0, q.y, q.x); n = vec3(-1, 0, 0); }
    else if (f == 4) { p = vec3(q.x, q.y, 1.0); n = vec3(0, 0, 1); }
    else { p = vec3(q.x, q.y, 0.0); n = vec3(0, 0, -1); }
    vec3 col = f == 0 ? rgb(aColor.x) : rgb(aColor.y);
    vec3 rel = base + p * uScale;
    vRel = rel;
    vNormal = n;
    vColor = col;
    vec4 clip = uProjView * vec4(rel, 1.0);
    vW = clip.w;
    gl_Position = tv_boundDepth(clip, (uProjView * vec4(base + 0.5 * uScale, 1.0)).w);
}
