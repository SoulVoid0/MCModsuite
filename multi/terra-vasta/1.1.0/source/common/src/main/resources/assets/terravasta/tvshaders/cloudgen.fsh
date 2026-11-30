#version 330 core
#include noise.glsl
#include weather.glsl
// One texel per cloud column: r = cloud density 0..1, g = rain 0..1 (shared weather field, see weather.glsl).
uniform ivec2 uOrigin;   // world x/z of texel 0's min corner
uniform int uCell;       // column width in blocks
layout(location = 0) out vec2 oCloud;
void main() {
    ivec2 t = ivec2(gl_FragCoord.xy);
    int x = uOrigin.x + t.x * uCell + uCell / 2;
    int z = uOrigin.y + t.y * uCell + uCell / 2;
    float cov = tv_coverage(x, z);
    oCloud = vec2(tv_cloud(cov), tv_rain(cov));
}
