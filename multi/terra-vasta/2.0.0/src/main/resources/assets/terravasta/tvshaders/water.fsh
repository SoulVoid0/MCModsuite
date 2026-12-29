#version 330 core
#include common.glsl
// The game's water lets the same share of light through however deep it is, so from above one saw the floor of a deep sea.
// Here the floor fades with the length of the way through the water; the far terrain (lod.vsh) and Voxy's land
// (client.VoxyTint) do the same.
in vec2 vUv;
uniform sampler2D uAfter;        // the picture with the water
uniform sampler2D uAfterDepth;
uniform sampler2D uBefore;       // and without
uniform sampler2D uBeforeDepth;
uniform mat4 uInvProj;
uniform mat4 uInvView;
uniform vec2 uPixel;             // a pixel's width and height in uv
uniform float uPixelAngle;       // and its height as seen from one block away
uniform int uLayer;              // 1: the water is in a layer of its own (Fabulous graphics), its colour times its alpha
out vec4 oColor;

const float ALPHA = 0.706;       // of vanilla's water

vec3 place(vec2 uv, float d) {
    vec4 v = uInvProj * vec4(uv * 2.0 - 1.0, tv_vanillaNdcZ(d), 1.0);
    return (uInvView * vec4(v.xyz / v.w, 1.0)).xyz;
}

void main() {
    float d1 = texture(uAfterDepth, vUv).r, d0 = texture(uBeforeDepth, vUv).r;
    if (uDepthMode.x > 0.5 ? d1 <= d0 : d1 >= d0) discard; // nothing see-through here
    vec3 p = place(vUv, d1);
    if (p.y >= 0.0) discard;
    // the surface of still water lies 8/9 up its block and is level; glass, ice and the like are not
    float z = length(p), err = 0.012 + 2.5e-6 * z * z;
    if (abs(fract(p.y + uCamY) - 0.8889) > err) discard;
    float up = place(vUv + vec2(0.0, uPixel.y), texture(uAfterDepth, vUv + vec2(0.0, uPixel.y)).r).y;
    float down = place(vUv - vec2(0.0, uPixel.y), texture(uAfterDepth, vUv - vec2(0.0, uPixel.y)).r).y;
    if (min(abs(up - p.y), abs(down - p.y)) > 0.3 * z * uPixelAngle + 2.5e-6 * z * z) discard;

    float through = tv_vanillaSky(d0) ? 1e4 : max(length(place(vUv, d0)) - z, 0.0);
    float clear = exp(-through / 9.0);
    float dim = mix(0.85, 1.0, exp(-through / 25.0));
    if (uLayer == 1) {
        vec4 own = texture(uAfter, vUv);
        if (own.a <= 0.0) discard;
        float a = 1.0 - clear * (1.0 - own.a);
        oColor = vec4(min(own.rgb / own.a, 1.0) * mix(dim, 1.0, clear) * a, a);
        return;
    }
    vec3 after = texture(uAfter, vUv).rgb, before = texture(uBefore, vUv).rgb;
    vec3 water = clamp((after - (1.0 - ALPHA) * before) / ALPHA, 0.0, 1.0) * dim;
    oColor = vec4(mix(water, after, clear), 1.0);
}
