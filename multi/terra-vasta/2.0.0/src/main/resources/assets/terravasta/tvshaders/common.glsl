// Shared by the far-terrain, cloud and post shaders.
uniform sampler2DArray uHeights;   // ring heightfields (R32F), one layer per ring
uniform int uRings;                // number of rings with data (0 = no Terra Vasta terrain)
uniform int uTex;                  // ring texture size (cells + 2)
uniform vec2 uRingOrigin[20];       // world min corner of texel 0 of each ring, relative to the camera (x, z)
uniform float uRingCell[20];        // cell size of each ring (blocks)
uniform float uCamY;               // camera Y (absolute)
uniform float uTopY;               // highest terrain (shadow rays above it are lit)
uniform vec3 uSunDir;              // direction to the sun (moon at night), world space
uniform vec3 uSunColor;
uniform vec3 uFogColor;
uniform float uHaze;               // haze density per block at sea level
uniform float uFar;                // far plane of the log depth
uniform float uDay;                // 0 night .. 1 day
uniform float uSpooky;             // 0..1
uniform vec2 uDepthMode;           // x: vanilla depth reversed (1 = near), y: clip space z runs 0..1

bool tv_vanillaSky(float d) {
    return uDepthMode.x > 0.5 ? d <= 0.0 : d >= 1.0;
}

float tv_vanillaNdcZ(float d) {
    return uDepthMode.y > 0.5 ? d : d * 2.0 - 1.0;
}

uniform sampler2D uVoxyDist;       // how far away Voxy's land is (0 = none)

// Voxy draws far beyond the game's far plane and leaves the depth of that plane there. For a pixel like that (d: its
// vanilla depth) this is the distance of what it shows, else 0.
float tv_voxyDist(vec2 uv, float d) {
    bool atFar = uDepthMode.x > 0.5 ? d < 4e-7 : d > 1.0 - 4e-7;
    return atFar && !tv_vanillaSky(d) ? texture(uVoxyDist, uv).r : 0.0;
}

float tv_heightAt(vec2 rel) {
    // the rings are centred on the camera and double in size: start at the first one that can reach this far
    float far = max(abs(rel.x), abs(rel.y)) / (0.55 * float(uTex) * uRingCell[0]);
    for (int L = far > 1.0 ? int(ceil(log2(far))) : 0; L < uRings; L++) {
        vec2 t = (rel - uRingOrigin[L]) / uRingCell[L];
        if (t.x > 1.0 && t.y > 1.0 && t.x < float(uTex) - 1.0 && t.y < float(uTex) - 1.0)
            return texture(uHeights, vec3(t / float(uTex), float(L))).r;
    }
    return -1e9;
}

// 1 = lit, 0 = in the shadow of terrain (mountains) between this point and the sun.
float tv_terrainShadow(vec3 rel) {
    if (uRings == 0 || uSunDir.y < 0.015) return 1.0;
    float t = 3.0;
    float lit = 1.0;
    for (int k = 0; k < 32; k++) {
        vec3 p = rel + uSunDir * t;
        float y = p.y + uCamY;
        if (y > uTopY) break;
        float h = tv_heightAt(p.xz);
        if (h < -1e8) break;
        // the heightfield is bilinear over 8+ block cells, so it can sit a few blocks above the real surface:
        // allow that much before calling it shadow (no self-shadowing stripes on slopes)
        float tol = 3.0 + uRingCell[0] * 0.75;
        lit = min(lit, clamp((y - h + tol) / (t * 0.04 + 4.0), 0.0, 1.0));
        if (lit <= 0.0) break;
        t = t * 1.32 + 3.0;
    }
    return lit;
}

uniform float uShadows;            // strength of the terrain shadows (0 = off)

// How much of the daylight reaches the ground at rel (n: its face). The chunks near by (post.fsh) and the far terrain
// (lod.fsh) both use this, so the ground does not change where one hands over to the other.
float tv_shade(vec3 rel, vec3 n) {
    float strength = uShadows * uDay * smoothstep(0.01, 0.10, uSunDir.y);
    if (strength <= 0.0) return 1.0;
    // screen-space normals are noisy on grass and leaves: only trust them on big, far surfaces. Level ground counts as
    // facing the sun however low it stands
    float lit = mix(1.0, smoothstep(-0.05, 0.15, dot(n, uSunDir) + 0.15 * max(n.y, 0.0)), smoothstep(64.0, 160.0, length(rel)));
    if (lit > 0.0) lit *= tv_terrainShadow(rel + n * 0.6);
    return 1.0 - strength * (1.0 - lit);
}

vec3 tv_haze(vec3 col, vec3 rel, vec3 viewDir) {
    float d = length(rel);
    float hAbs = uCamY + rel.y * 0.5;
    float dens = uHaze * exp(-max(hAbs - 63.0, 0.0) / 1400.0);
    // aerial perspective: blue light scatters out (and in) sooner than red, so distance turns things bluer and
    // paler step by step, which is how the eye judges how far away a mountain is
    vec3 ext = exp(-d * dens * vec3(1.05, 1.3, 1.7));
    float sunAmt = pow(max(dot(viewDir, uSunDir), 0.0), 8.0) * uDay;
    vec3 fogC = mix(uFogColor, uSunColor, sunAmt * 0.45);
    return col * ext + fogC * (1.0 - ext);
}

float tv_logDepth(float w) {
    return log2(max(1e-6, 1.0 + w)) / log2(uFar + 1.0);
}
float tv_logDepthToW(float d) {
    return exp2(d * log2(uFar + 1.0)) - 1.0;
}
