// Mirror of dev.soulvoid.terravasta.core.weather.WeatherField (keep in sync). Needs noise.glsl.
uniform uint uWeatherSeed;
uniform ivec4 uWindI;    // ceil(ox), ceil(oz), ceil(1.6 ox), ceil(1.6 oz)   (ox = windX * gameTime)
uniform vec4 uWindF;     // ceil(ox) - ox, ... (fractions in [0,1))
uniform vec2 uWeatherT;  // cloud threshold, rain threshold (> 2 = no rain)

float tv_coverage(int x, int z) {
    float big = tv_fbm(tv_sub(uWeatherSeed, 1), x - uWindI.x, uWindF.x, z - uWindI.y, uWindF.y, 14336, 3, 0.5);
    float cells = tv_fbm(tv_sub(uWeatherSeed, 2), x - uWindI.z, uWindF.z, z - uWindI.w, uWindF.w, 3584, 3, 0.55);
    return big * 0.75 + cells * 0.45;
}
float tv_cloud(float cov) {
    return smoothstep(uWeatherT.x - 0.1, uWeatherT.x + 0.35, cov);
}
float tv_rain(float cov) {
    return uWeatherT.y > 2.0 ? 0.0 : smoothstep(uWeatherT.y, uWeatherT.y + 0.12, cov);
}
