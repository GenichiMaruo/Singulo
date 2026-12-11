#version 150

// あとで足す光のための奥行き: 固体の奥行きに、雲の奥行きだけを重ねる（GlowDepth）。
// 雲は、描く前（BeforeClouds）より描いたあと（AfterClouds）が手前になった所。ガラスや水の奥行きは入れない
// （入れると、窓の奥の光が消える）。
uniform sampler2D SolidDepth;
uniform sampler2D BeforeClouds;
uniform sampler2D AfterClouds;

out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float solid = texelFetch(SolidDepth, pixel, 0).r;
    float before = texelFetch(BeforeClouds, pixel, 0).r;
    float after = texelFetch(AfterClouds, pixel, 0).r;
    gl_FragDepth = after < before ? min(after, solid) : solid;
    fragColor = vec4(0.0);
}
