#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

// 重力懸垂タンクにぶら下がる液体（HangingDrop）。頂点は「角度と、上端からの割合」だけの決まった格子で、形はここで作る。
// 半径の式は CosmicChamberRenderer.dropRadius と同じ。
in vec3 Position;   // x: 角度（1周が 1）、y: 上端 0 〜 先端 1
in vec2 UV0;        // 絵の中の位置（0〜1）

uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 IViewRotMat;
uniform mat4 Pose;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
uniform int FogShape;
uniform vec4 Shape;     // 長さ、半径、波の高さ、上端の高さ
uniform vec4 Sway;      // xy: 先端のふらつき、zw: 2つの波の位相
uniform float AxisZ;
uniform vec4 Tint;
uniform vec4 Sprite;    // 絵の左上と大きさ
uniform vec2 Light;

out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
out vec2 texCoord1;

void main() {
    float s = Position.y;
    float angle = Position.x * 6.28318530718;
    float rise = clamp(s / 0.7, 0.0, 1.0);
    float neck = 0.5 + 0.5 * rise * rise * (3.0 - 2.0 * rise);
    float past = (s - 0.7) / 0.3;
    float tip = s <= 0.7 ? 1.0 : sqrt(max(0.0, 1.0 - past * past));
    float wave = Shape.z * (sin(s * 11.0 - Sway.z + angle * 2.0) + 0.6 * sin(s * 5.0 + Sway.w - angle * 3.0));
    float radius = max(0.0, Shape.y * tip * (neck + wave));
    vec3 outward = vec3(cos(angle), 0.0, sin(angle));
    vec3 local = outward * radius + vec3(Sway.x * s * s, Shape.w - Shape.x * s, AxisZ + Sway.y * s * s);
    vec3 pos = (Pose * vec4(local, 1.0)).xyz;
    // 上は冠の影で暗く、先端は光を集めて明るい
    vec4 color = vec4(mix(Tint.rgb, vec3(1.0), 0.03 + 0.25 * s * s), Tint.a);

    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    vertexDistance = fog_distance(ModelViewMat, IViewRotMat * pos, FogShape);
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, normalize(mat3(Pose) * outward), color)
            * texelFetch(Sampler2, ivec2(Light + 0.5) / 16, 0);
    texCoord0 = Sprite.xy + UV0 * Sprite.zw;
    texCoord1 = vec2(0.0);
}
