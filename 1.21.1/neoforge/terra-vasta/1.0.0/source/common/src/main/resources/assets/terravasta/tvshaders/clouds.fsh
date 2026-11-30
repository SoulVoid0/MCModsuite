#version 330 core
#include common.glsl
in vec3 vRel;
in vec3 vN;
in float vShade;
in float vRainC;
in float vCurtain;
in float vW;
uniform sampler2D uSceneDepth;   // copy of the vanilla depth buffer
uniform sampler2D uLodDepthTex;  // far terrain log depth
uniform mat4 uVanillaInvProj;
uniform vec2 uScreen;
uniform vec3 uAmbient;
uniform float uMaxDist;
layout(location = 0) out vec4 oColor;
layout(location = 1) out float oDist;
void main() {
    vec2 uv = gl_FragCoord.xy / uScreen;
    float vd = texture(uSceneDepth, uv).r;
    if (vd < 1.0) {
        vec4 v = uVanillaInvProj * vec4(uv * 2.0 - 1.0, vd * 2.0 - 1.0, 1.0);
        if (-v.z / v.w < vW) discard;
    }
    float ld = texture(uLodDepthTex, uv).r;
    if (ld < 1.0 && tv_logDepthToW(ld) < vW) discard;
    float dist = length(vRel);
    float fade = 1.0 - smoothstep(uMaxDist * 0.7, uMaxDist, dist);
    vec3 n = normalize(vN);
    if (vCurtain > 0.0) {
        float streak = 0.6 + 0.4 * sin(vRel.y * 0.15 + (vRel.x + vRel.z) * 0.9);
        vec3 c = mix(vec3(0.45, 0.47, 0.5), uFogColor, 0.4) * (0.4 + 0.6 * uDay);
        oColor = vec4(tv_haze(c, vRel, normalize(vRel)), vCurtain * 0.32 * streak * fade);
        oDist = 0.0;
        gl_FragDepth = tv_logDepth(vW);
        return;
    }
    float ndl = max(dot(n, uSunDir), 0.0);
    float shade = mix(0.55, 1.0, vShade);
    vec3 white = vec3(1.0);
    vec3 col = white * (uAmbient * 1.15 * shade + uSunColor * ndl * mix(0.5, 1.0, vShade));
    if (n.y < -0.5) col *= 0.7;
    col *= 1.0 - vRainC * 0.55;
    col = tv_haze(col, vRel, normalize(vRel));
    oColor = vec4(col, 0.93 * fade);
    oDist = dist;
    gl_FragDepth = tv_logDepth(vW);
}
