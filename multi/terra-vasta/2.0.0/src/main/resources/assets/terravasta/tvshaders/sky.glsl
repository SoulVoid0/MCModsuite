// Sky colour model (mirrored in Java SkyColors for the fog colour).
uniform vec3 uSun;      // true sun direction
uniform float uRain;
vec3 tv_sky(vec3 dir) {
    float s = uSun.y;
    float day = smoothstep(-0.18, 0.25, s);
    float sunset = (1.0 - smoothstep(0.02, 0.38, abs(s - 0.03))) * smoothstep(-0.25, -0.02, s);
    vec3 zenith = mix(vec3(0.008, 0.012, 0.035), vec3(0.18, 0.40, 0.85), day);
    vec3 horizon = mix(vec3(0.035, 0.045, 0.09), vec3(0.68, 0.80, 0.95), day);
    horizon = mix(horizon, vec3(1.0, 0.52, 0.24), sunset * 0.85);
    float t = clamp(dir.y, 0.0, 1.0);
    vec3 col = mix(horizon, zenith, pow(t, 0.45));
    vec2 hd = normalize(dir.xz + 1e-5), hs = normalize(uSun.xz + 1e-5);
    float toward = max(dot(hd, hs), 0.0);
    col += vec3(1.0, 0.38, 0.12) * pow(toward, 5.0) * pow(1.0 - t, 3.0) * sunset * 0.9;
    float mu = max(dot(dir, uSun), 0.0);
    col += vec3(1.0, 0.85, 0.6) * (0.18 * pow(mu, 12.0) + 0.6 * pow(mu, 120.0)) * smoothstep(-0.1, 0.05, s);
    if (dir.y < 0.0) col = mix(col, horizon * 0.6, smoothstep(0.0, -0.25, dir.y));
    vec3 grey = vec3(0.42, 0.44, 0.47) * (0.15 + 0.85 * day);
    col = mix(col, grey, uRain * 0.75);
    return col;
}
