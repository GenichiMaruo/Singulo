#version 330
#moj_import <minecraft:dynamictransforms.glsl>

in vec4 vertexColor;
out vec4 fragColor;

void main() {
    vec4 color = vertexColor * ColorModulator;
    // A fixed 4x4 ordered mask. At the dense center every sample writes real scene depth.
    // At the rim, open samples admit the real world, including later particle/terrain passes.
    const int levels[16] = int[16](0,8,2,10, 12,4,14,6, 3,11,1,9, 15,7,13,5);
    ivec2 cell = ivec2(gl_FragCoord.xy) & ivec2(3);
    if (color.a * 16.0 <= float(levels[cell.x + 4 * cell.y]) + 0.5) discard;
    fragColor = vec4(color.rgb, 1.0);
}
