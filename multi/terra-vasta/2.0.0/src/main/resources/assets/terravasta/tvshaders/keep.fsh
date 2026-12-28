#version 330 core
// Keeps the picture and its depth as they are before the water is drawn (water.fsh).
in vec2 vUv;
uniform sampler2D uSrc;
uniform sampler2D uSrcDepth;
layout(location = 0) out vec4 oColor;
layout(location = 1) out float oDist;

void main() {
    oColor = texture(uSrc, vUv);
    oDist = texture(uSrcDepth, vUv).r;
}
