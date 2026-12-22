#version 330 core
#extension GL_ARB_conservative_depth : enable
#include common.glsl
in vec3 vColor;
in vec3 vNormal;
in vec3 vRel;
in float vW;
in float vAlpha;
in float vWater;
out vec4 oColor;
#ifdef GL_ARB_conservative_depth
layout(depth_greater) out float gl_FragDepth; // see depth.glsl
#endif
uniform vec3 uAmbient;
void main() {
    vec3 n = normalize(vNormal);
    vec3 viewDir = normalize(vRel);
    float ndl = max(dot(n, uSunDir), 0.0);
    float shadow = ndl > 0.0 ? tv_terrainShadow(vRel + n * 2.0) : 0.0;
    // vertical faces also get some light bounced from the ground and sky, so 1-block steps do not read as black lines
    vec3 light = uAmbient * (0.78 + 0.22 * n.y) + uSunColor * (ndl * shadow * 1.08 + 0.16 * (1.0 - abs(n.y)));
    // vanilla shows a block's own colour in full daylight: keep sunlit far ground at that, so it matches the chunks near by
    light /= max(1.0, 0.83 + 0.555 * dot(light, vec3(0.30, 0.59, 0.11)));
    vec3 col = vColor * light;
    float alpha = vAlpha;
    if (vWater > 0.5) {
        // water: sky reflection at grazing angles, sun glint
        float cosv = clamp(-viewDir.y, 0.0, 1.0);
        float fres = 0.02 + 0.98 * pow(1.0 - cosv, 5.0);
        vec3 sky = mix(uFogColor, uSunColor * 0.6 + uFogColor * 0.4, 0.25);
        col = mix(col, sky, fres * 0.6);
        vec3 hv = normalize(uSunDir - viewDir);
        col += uSunColor * pow(max(hv.y, 0.0), 300.0) * 0.8 * shadow * uDay;
        alpha = mix(alpha, 1.0, fres);
    }
    col = tv_haze(col, vRel, viewDir);
    oColor = vec4(col, alpha);
    gl_FragDepth = tv_logDepth(vW);
}
