#version 150

// 別の画面に描いた透ける地形のうち、terrainRange の奥行きの物だけを重ねる（WeaponTransparency）。
// REST では画面の奥行きにも地形の奥行きを書く（重ね終えた所は奥行きだけ）
uniform sampler2D TerrainColor;
uniform sampler2D TerrainDepth;

flat in vec2 terrainRange;

out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 surface = texelFetch(TerrainColor, pixel, 0);
    float depth = texelFetch(TerrainDepth, pixel, 0).r;
    bool here = surface.a > 0.0 && depth >= terrainRange.x && depth < terrainRange.y;
#ifndef REST
    if (!here) discard;
#endif
    fragColor = here ? surface : vec4(0.0);
    gl_FragDepth = depth;
}
