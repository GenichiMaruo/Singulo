#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform sampler2D JetColor;
uniform sampler2D JetDepth;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in float vertexDistance;
in vec2 texCoord0;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    if (color.a < 0.1) discard;
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    if (texelFetch(JetDepth, pixel, 0).r < gl_FragCoord.z) {
        // With source-alpha blending, this inserts each particle behind the premultiplied jet
        // already in the scene. Each particle keeps its own opacity and real depth.
        vec4 jet = texelFetch(JetColor, pixel, 0);
        fragColor.rgb = jet.rgb + (1.0 - jet.a) * fragColor.rgb;
    }
}
