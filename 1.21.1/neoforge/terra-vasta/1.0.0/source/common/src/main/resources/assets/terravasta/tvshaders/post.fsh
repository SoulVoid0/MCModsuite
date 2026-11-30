#version 330 core
#include common.glsl
in vec2 vUv;
out vec4 oColor;
uniform sampler2D uScene;        // copy of the frame
uniform sampler2D uSceneDepth;   // vanilla depth
uniform sampler2D uLodDepthTex;  // far terrain log depth
uniform sampler2D uCloudDist;    // cloud distance (0 = none)
uniform mat4 uInvProj;           // vanilla projection inverse
uniform mat4 uInvView;           // view rotation inverse
uniform mat4 uProjView;          // vanilla proj * view (for screen-space shadows)
uniform vec2 uScreen;
uniform vec3 uSunScreen;         // sun position in uv (xy), z = 1 when in front of the camera
uniform float uRays;             // god ray strength
uniform float uShadows;          // shadow strength (0 = off)
uniform float uHazeVanilla;      // 1 = haze vanilla geometry
uniform float uUnderFluid;       // camera in water/lava: skip sky effects

vec3 viewPosAt(vec2 uv, float d) {
    vec4 v = uInvProj * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
    return v.xyz / v.w;
}

bool isSky(vec2 uv) {
    return texture(uSceneDepth, uv).r >= 1.0 && texture(uLodDepthTex, uv).r >= 1.0 && texture(uCloudDist, uv).r <= 0.0;
}

float contactShadow(vec3 vpos) {
    // march towards the sun in view space and test against the depth buffer
    vec3 sunV = (inverse(uInvView) * vec4(uSunDir, 0.0)).xyz;
    float occl = 0.0;
    float t = 0.15;
    for (int k = 0; k < 14; k++) {
        vec3 p = vpos + sunV * t;
        vec4 c = inverse(uInvProj) * vec4(p, 1.0);
        vec2 uv = c.xy / c.w * 0.5 + 0.5;
        if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) break;
        float sd = texture(uSceneDepth, uv).r;
        if (sd < 1.0) {
            float sceneZ = viewPosAt(uv, sd).z;
            float diff = sceneZ - p.z; // > 0: scene is in front of the ray point
            if (diff > 0.02 && diff < 1.5 + t * 0.3) { occl = 1.0; break; }
        }
        t = t * 1.45 + 0.05;
    }
    return 1.0 - occl;
}

void main() {
    vec3 col = texture(uScene, vUv).rgb;
    float d = texture(uSceneDepth, vUv).r;
    vec4 vdir4 = uInvProj * vec4(vUv * 2.0 - 1.0, 1.0, 1.0);
    vec3 viewDir = normalize((uInvView * vec4(normalize(vdir4.xyz / vdir4.w), 0.0)).xyz);

    if (d < 1.0 && uUnderFluid < 0.5) {
        vec3 vpos = viewPosAt(vUv, d);
        vec3 rel = (uInvView * vec4(vpos, 1.0)).xyz;
        if (uShadows > 0.0 && uDay > 0.0) {
            vec3 dx = dFdx(rel), dy = dFdy(rel);
            vec3 n = normalize(cross(dy, dx));
            if (dot(n, -viewDir) < 0.0) n = -n;
            float facing = smoothstep(-0.05, 0.15, dot(n, uSunDir));
            float lit = facing;
            if (lit > 0.0) lit *= tv_terrainShadow(rel + n * 0.6);
            if (lit > 0.0 && length(rel) < 96.0) lit *= mix(1.0, contactShadow(vpos), 1.0 - smoothstep(48.0, 96.0, length(rel)));
            col *= mix(1.0, 1.0 - uShadows, (1.0 - lit) * uDay);
        }
        if (uHazeVanilla > 0.5) col = tv_haze(col, rel, viewDir);
    }

    // god rays: march towards the sun on screen and count sky samples
    if (uRays > 0.0 && uSunScreen.z > 0.5 && uUnderFluid < 0.5) {
        vec2 delta = (uSunScreen.xy - vUv) / 40.0;
        vec2 uv = vUv;
        float illum = 0.0, decay = 1.0;
        for (int k = 0; k < 40; k++) {
            uv += delta;
            if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) break;
            if (isSky(uv)) illum += decay;
            decay *= 0.965;
        }
        float facing = pow(max(dot(viewDir, uSunDir), 0.0), 3.0);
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
    oColor = vec4(col, 1.0);
}
