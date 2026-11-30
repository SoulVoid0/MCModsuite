#version 330 core
#include common.glsl
in vec3 vColor;
in vec3 vNormal;
in vec3 vRel;
in float vW;
out vec4 oColor;
uniform vec3 uAmbient;
void main() {
    vec3 n = normalize(vNormal);
    float ndl = max(dot(n, uSunDir), 0.0);
    float shadow = ndl > 0.0 ? tv_terrainShadow(vRel + n * 2.0) : 0.0;
    vec3 light = uAmbient * (0.75 + 0.25 * n.y) + uSunColor * ndl * shadow;
    vec3 col = vColor * light;
    col = tv_haze(col, vRel, normalize(vRel));
    oColor = vec4(col, 1.0);
    gl_FragDepth = tv_logDepth(vW);
}
