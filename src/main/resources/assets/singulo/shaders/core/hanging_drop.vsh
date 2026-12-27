#version 330

#moj_import <minecraft:light.glsl>
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:sample_lightmap.glsl>

// 重力懸垂タンクにぶら下がる液体（HangingDrop）。頂点は番号だけで、「角度と、上端からの割合」の格子から形をここで作る。
// 半径の式は CosmicChamberRenderer.dropRadius と同じ。
uniform sampler2D Sampler2;

layout(std140) uniform Drop {
    mat4 Pose;
    vec4 Shape;     // 長さ、半径、波の高さ、上端の高さ
    vec4 Sway;      // xy: 先端のふらつき、zw: 2つの波の位相
    vec4 Tint;
    vec4 Sprite;    // 絵の左上と大きさ
    vec4 Place;     // xy: 明るさ、z: 軸の z
    vec4 Grid;      // 1周の枚数、段の数、下の段から描くか
};

out float sphericalVertexDistance;
out float cylindricalVertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;

void main() {
    int quad = gl_VertexID / 4;
    int corner = gl_VertexID & 3;
    int segments = int(Grid.x + 0.5);
    int column = quad % segments;
    int row = quad / segments;
    if (Grid.z > 0.5) {
        row = int(Grid.y + 0.5) - 1 - row;
    }
    float right = corner == 1 || corner == 2 ? 1.0 : 0.0;
    float low = corner >= 2 ? 1.0 : 0.0;
    vec2 uv = (vec2(column % 4, row % 4) + vec2(right, low)) / 4.0;     // 流体の絵を4マスごとに繰り返す
    float s = (float(row) + low) / Grid.y;
    float angle = (float(column) + right) / Grid.x * 6.28318530718;
    float rise = clamp(s / 0.7, 0.0, 1.0);
    float neck = 0.5 + 0.5 * rise * rise * (3.0 - 2.0 * rise);
    float past = (s - 0.7) / 0.3;
    float tip = s <= 0.7 ? 1.0 : sqrt(max(0.0, 1.0 - past * past));
    float wave = Shape.z * (sin(s * 11.0 - Sway.z + angle * 2.0) + 0.6 * sin(s * 5.0 + Sway.w - angle * 3.0));
    float radius = max(0.0, Shape.y * tip * (neck + wave));
    vec3 outward = vec3(cos(angle), 0.0, sin(angle));
    vec3 local = outward * radius + vec3(Sway.x * s * s, Shape.w - Shape.x * s, Place.z + Sway.y * s * s);
    vec3 pos = (Pose * vec4(local, 1.0)).xyz;
    // 上は冠の影で暗く、先端は光を集めて明るい
    vec4 color = vec4(mix(Tint.rgb, vec3(1.0), 0.03 + 0.25 * s * s), Tint.a);

    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, normalize(mat3(Pose) * outward), color)
            * sample_lightmap(Sampler2, ivec2(Place.xy + 0.5));
    texCoord0 = Sprite.xy + uv * Sprite.zw;
}
