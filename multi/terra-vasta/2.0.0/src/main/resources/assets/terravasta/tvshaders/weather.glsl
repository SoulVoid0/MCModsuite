// Mirror of dev.soulvoid.terravasta.core.weather.WeatherField (keep in sync). Needs noise.glsl.
uniform uint uWeatherSeed;
uniform ivec4 uWindI;    // ceil(ox), ceil(oz), ceil(1.6 ox), ceil(1.6 oz)   (ox = windX * weather clock)
uniform vec4 uWindF;     // ceil(ox) - ox, ... (fractions in [0,1))
uniform vec2 uWeatherT;  // cloud threshold, rain threshold (> 2 = no rain)

uniform float uBias[100]; // what the climate adds to the coverage, on a grid of 2^14 blocks
uniform ivec2 uBiasO;     // grid point of uBias[0]

float tv_biasAt(ivec2 g) {
    g = clamp(g - uBiasO, ivec2(0), ivec2(9));
    return uBias[g.y * 10 + g.x];
}
float tv_bias(int x, int z) {
    ivec2 g = ivec2(x >> 14, z >> 14);
    vec2 f = vec2(ivec2(x, z) & 16383) / 16384.0;
    return mix(mix(tv_biasAt(g), tv_biasAt(g + ivec2(1, 0)), f.x), mix(tv_biasAt(g + ivec2(0, 1)), tv_biasAt(g + ivec2(1, 1)), f.x), f.y);
}

float tv_coverage(int x, int z) {
    float big = tv_fbm(tv_sub(uWeatherSeed, 1), x - uWindI.x, uWindF.x, z - uWindI.y, uWindF.y, 14336, 3, 0.5);
    float cells = tv_fbm(tv_sub(uWeatherSeed, 2), x - uWindI.z, uWindF.z, z - uWindI.w, uWindF.w, 3584, 3, 0.55);
    return big * 0.75 + cells * 0.45 + tv_bias(x, z);
}
float tv_cloud(float cov) {
    return smoothstep(uWeatherT.x - 0.1, uWeatherT.x + 0.35, cov);
}
float tv_rain(float cov) {
    return uWeatherT.y > 2.0 ? 0.0 : smoothstep(uWeatherT.y, uWeatherT.y + 0.12, cov);
}
