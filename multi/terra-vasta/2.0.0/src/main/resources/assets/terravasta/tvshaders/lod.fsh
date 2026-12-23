#version 330 core
#extension GL_ARB_conservative_depth : enable
#include common.glsl
in vec3 vColor;
in vec3 vNormal;
in vec3 vRel;
in float vW;
in float vAlpha;
in float vWater;
#ifdef VOXY
in float vSunk;                    // 1 = ground drawn lower, under what Voxy draws
#endif
out vec4 oColor;
#ifdef GL_ARB_conservative_depth
layout(depth_greater) out float gl_FragDepth; // see depth.glsl
#endif
uniform vec3 uLight;               // vanilla's light on open ground right now (client.FarLight)
#ifdef VOXY
uniform sampler2D uVoxy;           // 1 = Voxy draws this 128 x 128 tile (client.VoxyMask), wrapping round every 512 tiles
uniform vec2 uVoxyCam;             // the camera in that texture, in blocks
uniform vec2 uVoxyReach;           // how far Voxy draws, and the height it draws up to
#endif
void main() {
#ifdef VOXY
    if (vSunk < 0.5 && dot(vRel.xz, vRel.xz) < uVoxyReach.x * uVoxyReach.x && vRel.y + uCamY < uVoxyReach.y
        && texelFetch(uVoxy, ivec2(floor((vRel.xz - vNormal.xz * step(abs(vNormal.y), 0.001) * 0.01 + uVoxyCam) / 128.0)) & 511, 0).r > 0.5)
        discard;
#endif
    vec3 n = normalize(vNormal);
    vec3 viewDir = normalize(vRel);
    float dist = length(vRel);
    // Minecraft's own light: the colour of the sky's light times a fixed shade per face. Nothing else, so the ground
    // looks the same on both sides of the edge of the render distance.
    vec3 col = vColor * uLight;
    vec3 face = n;
    if (n.y > 0.0) {
        // level cells at first; the lie of the land comes in with distance, where single blocks can no longer show it
        float far = smoothstep(600.0, 4000.0, dist);
        face = normalize(mix(vec3(0.0, 1.0, 0.0), n, far));
        col *= 1.0 + 0.6 * far * max(uDay, 0.3) * clamp(dot(n, uSunDir) - uSunDir.y, -0.25, 0.2);
    } else {
        col *= n.y < -0.5 ? 0.5 : n.x * n.x * 0.6 + n.z * n.z * 0.8;
    }
    float shade = tv_shade(vRel, face);
    col *= shade;
    float alpha = vAlpha;
    if (vWater > 0.5) {
        // near by it is vanilla's water; far out it mirrors the sky at grazing angles and glints in the sun
        float far = smoothstep(500.0, 4000.0, dist);
        float cosv = clamp(-viewDir.y, 0.0, 1.0);
        float fres = (0.02 + 0.98 * pow(1.0 - cosv, 5.0)) * far;
        vec3 sky = mix(uFogColor, uSunColor * 0.6 + uFogColor * 0.4, 0.25);
        col = mix(col, sky, fres * 0.6);
        vec3 hv = normalize(uSunDir - viewDir);
        col += uSunColor * pow(max(hv.y, 0.0), 300.0) * 0.8 * shade * uDay * far;
        alpha = mix(alpha, 1.0, fres);
    }
    col = tv_haze(col, vRel, viewDir);
    oColor = vec4(col, alpha);
    gl_FragDepth = tv_logDepth(vW);
}
