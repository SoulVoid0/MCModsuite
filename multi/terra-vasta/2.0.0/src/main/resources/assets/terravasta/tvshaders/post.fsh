#version 330 core
#include common.glsl
in vec2 vUv;
out vec4 oColor;
uniform sampler2D uScene;        // copy of the frame
uniform sampler2D uSceneDepth;   // vanilla depth
uniform sampler2D uWaterDepth;   // the same with the water, which Fabulous graphics keep apart
uniform sampler2D uLodDepthTex;  // far terrain log depth
uniform sampler2D uCloudDist;    // cloud distance (0 = none)
uniform sampler2D uCloudColor;   // clouds: colour times alpha, alpha
uniform mat4 uInvProj;           // vanilla projection inverse
uniform mat4 uInvView;           // view rotation inverse
uniform mat4 uProjView;          // vanilla proj * view (for screen-space shadows)
uniform vec2 uScreen;
uniform vec3 uSunScreen;         // sun position in uv (xy), z = 1 when in front of the camera
uniform float uRays;             // god ray strength
uniform float uHazeVanilla;      // 1 = haze vanilla geometry
uniform float uUnderFluid;       // camera in water/lava: skip sky effects
uniform float uDeepGrey;         // 0..1: how much colour vision dark deep water takes away

vec3 viewPosAt(vec2 uv, float d) {
    vec4 v = uInvProj * vec4(uv * 2.0 - 1.0, tv_vanillaNdcZ(d), 1.0);
    return v.xyz / v.w;
}

bool isSky(vec2 uv) {
    return tv_vanillaSky(texture(uSceneDepth, uv).r) && texture(uLodDepthTex, uv).r >= 1.0 && texture(uCloudDist, uv).r <= 0.0;
}

void main() {
    vec3 col = texture(uScene, vUv).rgb;
    float d = texture(uSceneDepth, vUv).r, dw = texture(uWaterDepth, vUv).r;
    d = uDepthMode.x > 0.5 ? max(d, dw) : min(d, dw);
    vec4 vdir4 = uInvProj * vec4(vUv * 2.0 - 1.0, 1.0, 1.0);
    vec3 viewDir = normalize((uInvView * vec4(normalize(vdir4.xyz / vdir4.w), 0.0)).xyz);

    if (!tv_vanillaSky(d) && uUnderFluid < 0.5) {
        vec3 vpos = viewPosAt(vUv, d);
        vec3 rel = (uInvView * vec4(vpos, 1.0)).xyz;
        float voxy = tv_voxyDist(vUv, d);
        if (voxy > 0.0) rel = viewDir * voxy;
        // clouds that hang in front of it were drawn over it already and have a haze of their own: they stay as they are
        vec4 cloud = texture(uCloudDist, vUv).r > 0.0 ? texture(uCloudColor, vUv) : vec4(0.0);
        float seen = 1.0 - cloud.a;
        col = seen > 0.01 ? max(col - cloud.rgb, 0.0) / seen : vec3(0.0);
        if (uShadows > 0.0 && uDay > 0.0) {
            vec3 dx = dFdx(rel), dy = dFdy(rel);
            vec3 n = normalize(cross(dy, dx));
            if (dot(n, -viewDir) < 0.0) n = -n;
            // only the terrain (mountain) shadow: block-scale shadows need a real shadow map, which shaderpacks do
            col *= tv_shade(rel, n);
        }
        if (uHazeVanilla > 0.5) col = tv_haze(col, rel, viewDir);
        col = cloud.rgb + col * seen;
    }

    // god rays: march towards the sun on screen and count sky samples
    float facing = pow(max(dot(viewDir, uSunDir), 0.0), 3.0);
    if (uRays * facing > 0.004 && uSunScreen.z > 0.5 && uUnderFluid < 0.5) { // weaker than that nobody can see them
        vec2 delta = (uSunScreen.xy - vUv) / 40.0;
        vec2 uv = vUv;
        float illum = 0.0, decay = 1.0;
        for (int k = 0; k < 40; k++) {
            uv += delta;
            if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) break;
            if (isSky(uv)) illum += decay;
            decay *= 0.965;
        }
        col += uSunColor * illum / 40.0 * uRays * facing;
    }

    // spooky grading
    if (uSpooky > 0.0) {
        float l = dot(col, vec3(0.299, 0.587, 0.114));
        vec3 g = mix(col, vec3(l) * vec3(0.82, 0.92, 0.88), 0.55 * uSpooky);
        g *= 1.0 - 0.75 * uSpooky;
        vec2 c = vUv - 0.5;
        g *= 1.0 - dot(c, c) * 1.6 * uSpooky;
        col = g;
    }
    // dark deep water: the eye loses colour where light is scarce. Bright pixels (a torch's pool of light, glowing
    // blocks, a lamp in hand) keep theirs, so colour comes back wherever there is light.
    if (uDeepGrey > 0.0) {
        float l = dot(col, vec3(0.299, 0.587, 0.114));
        float lit = smoothstep(0.06, 0.30, l);
        col = mix(col, vec3(l) * vec3(0.92, 0.97, 1.0), uDeepGrey * (1.0 - lit));
    }
    oColor = vec4(col, 1.0);
}
