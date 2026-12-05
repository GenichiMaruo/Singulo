#version 150

uniform sampler2D TerrainColor;
uniform sampler2D TerrainDepth;
layout(std140) uniform JetTerrainData {
    vec4 Split; // window depth cutoff; 1 for foreground
};
out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 layer = texelFetch(TerrainColor, pixel, 0);
    if (all(equal(layer, vec4(0.0)))) discard;
    float z = texelFetch(TerrainDepth, pixel, 0).r;
    if ((z < Split.x) != (Split.y > 0.5)) discard;
    fragColor = layer;
    gl_FragDepth = z;
}
