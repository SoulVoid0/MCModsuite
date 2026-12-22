// Vertex side of the far terrain's log depth (tv_logDepth in common.glsl, which the fragment shader writes).
// The rasterised depth is made a little nearer than the log depth everywhere on the triangle, so the graphics card can
// throw hidden pixels away before the costly fragment shader runs (layout(depth_greater) in lod.fsh). The log depth is
// convex in 1/w, so its tangent at the instance's own distance w0 lies under it and touches it there.
uniform float uFar;
uniform vec2 uDepthMode;           // y: clip space z runs 0..1

vec4 tv_boundDepth(vec4 clip, float w0) {
    w0 = max(w0, 8.0);
    float c = 1.0 / log2(uFar + 1.0);
    float g1 = -c * 1.4426951 * w0 * w0 / (1.0 + w0);
    float z = (c * log2(1.0 + w0) - g1 / w0 - 1e-5) * clip.w + g1;
    gl_ClipDistance[0] = clip.w - 8.0; // the near plane: the depth itself is clamped, not clipped
    return vec4(clip.xy, uDepthMode.y > 0.5 ? z : 2.0 * z - clip.w, clip.w);
}
