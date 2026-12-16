#version 330 core
#include noise.glsl
#include terrain.glsl
uniform ivec2 uOrigin;   // world min corner of texel 0
uniform int uCell;
layout(location = 0) out vec4 oHeight; // height, water level, rock kind + weight
layout(location = 1) out vec4 oColor;

vec3 tv_biomeColor(TvColumn c) {
    float T = c.temperature, H = c.humidity;
    if (c.lakeLevel > c.height) return vec3(0.14, 0.34, 0.50);
    if (c.elevation < 0.0) {
        float depth = -c.elevation;
        if (c.river > 0.3) return vec3(0.16, 0.36, 0.52);
        vec3 shallow = T > 0.3 ? vec3(0.10, 0.52, 0.58) : vec3(0.12, 0.40, 0.55);
        return mix(shallow, vec3(0.02, 0.07, 0.20), smoothstep(5.0, 400.0, depth));
    }
    vec3 plains = vec3(0.42, 0.60, 0.26);
    vec3 forest = vec3(0.20, 0.40, 0.15);
    vec3 jungle = vec3(0.12, 0.40, 0.08);
    vec3 savanna = vec3(0.64, 0.62, 0.33);
    vec3 desert = vec3(0.86, 0.79, 0.56);
    vec3 badlands = vec3(0.74, 0.43, 0.24);
    vec3 taiga = vec3(0.20, 0.34, 0.26);
    vec3 snow = vec3(0.93, 0.95, 0.98);
    vec3 col = mix(plains, forest, smoothstep(-0.05, 0.25, H));
    col = mix(col, mix(savanna, jungle, smoothstep(0.1, 0.4, H)), smoothstep(0.15, 0.35, T));
    vec3 dry = mix(desert, badlands, smoothstep(0.55, 0.8, -H) * smoothstep(80.0, 200.0, c.elevation));
    col = mix(col, dry, smoothstep(0.45, 0.65, T) * smoothstep(0.0, 0.2, -H));
    col = mix(col, taiga, smoothstep(-0.1, -0.3, T));
    col = mix(col, snow, smoothstep(-0.38, -0.5, T));
    // beaches
    col = mix(col, desert * 0.95, (1.0 - smoothstep(2.0, 5.0, c.elevation)) * (1.0 - smoothstep(0.02, 0.08, c.continent)));
    return col;
}

void main() {
    ivec2 t = ivec2(gl_FragCoord.xy);
    int x = uOrigin.x + t.x * uCell + uCell / 2;
    int z = uOrigin.y + t.y * uCell + uCell / 2;
    TvColumn c = tv_column(x, z);
    float water = c.lakeLevel > c.height ? c.lakeLevel : float(uTerrainI.x);
    oHeight = vec4(c.height, water, float(c.rock) + min(c.rockWeight, 0.99), 0.0);
    oColor = vec4(tv_biomeColor(c), clamp(c.temperature * 0.5 + 0.5, 0.0, 1.0));
}
