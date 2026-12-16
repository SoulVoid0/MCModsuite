#version 330 core
in vec2 vUv;
uniform sampler2D uSrc;
uniform sampler2D uSrcDepth;
out vec4 oColor;
void main() {
    float d = texture(uSrcDepth, vUv).r;
    if (d >= 1.0) discard;
    oColor = vec4(texture(uSrc, vUv).rgb, 1.0);
}
