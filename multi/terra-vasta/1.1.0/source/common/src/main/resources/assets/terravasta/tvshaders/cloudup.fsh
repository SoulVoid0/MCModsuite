#version 330 core
in vec2 vUv;
uniform sampler2D uSrc;   // half resolution clouds: colour + alpha
out vec4 oColor;
void main() {
    vec4 c = texture(uSrc, vUv);
    if (c.a <= 0.001) discard;
    oColor = c; // premultiplied alpha
}
