#version 330 core
#include sky.glsl
in vec2 vUv;
out vec4 oColor;
uniform mat4 uInvProj;
uniform mat4 uInvView;
uniform vec3 uMoon;
uniform float uMoonPhase;   // 0 full .. 1 new
uniform float uStars;
uniform float uSpookyS;

float h3(vec3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

void main() {
    vec4 v = uInvProj * vec4(vUv * 2.0 - 1.0, 1.0, 1.0);
    vec3 dir = normalize((uInvView * vec4(normalize(v.xyz / v.w), 0.0)).xyz);
    vec3 col = tv_sky(dir);
    float mu = dot(dir, uSun);
    // sun disk
    col += vec3(1.0, 0.92, 0.75) * smoothstep(0.99955, 0.99975, mu) * 12.0 * (1.0 - uRain);
    // stars
    if (uStars > 0.0 && dir.y > 0.0) {
        vec3 g = floor(dir * 260.0);
        float r = h3(g);
        if (r > 0.9965) {
            vec3 c = (g + 0.5) / 260.0;
            float d = length(dir - normalize(c)) * 260.0;
            col += vec3(0.9, 0.92, 1.0) * smoothstep(0.6, 0.0, d) * (r - 0.9965) / 0.0035 * uStars * (1.0 - uRain);
        }
    }
    // moon
    float mm = dot(dir, uMoon);
    float disk = smoothstep(0.99935, 0.9996, mm);
    if (disk > 0.0) {
        vec3 side = normalize(cross(uMoon, vec3(0.0, 0.0, 1.0)) + 1e-4);
        float off = dot(dir - uMoon * mm, side) / 0.028;
        float lit = smoothstep(-0.2, 0.2, off + (1.0 - 2.0 * (1.0 - abs(uMoonPhase * 2.0 - 1.0))));
        col = mix(col, vec3(0.85, 0.87, 0.92) * (0.15 + 0.85 * lit), disk * (1.0 - uRain * 0.8));
    }
    col += vec3(0.6, 0.65, 0.8) * pow(max(mm, 0.0), 200.0) * 0.15 * uStars;
    oColor = vec4(col, 1.0);
}
