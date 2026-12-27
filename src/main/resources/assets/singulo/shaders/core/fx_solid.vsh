#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

// 不透明な白い部品（FxBatch の SOLID）。1件の並びは fx_batch.vsh と同じで、箱（棒も向きを変えた箱）と、4頂点で受け取った面だけを扱う。
// 明るさと色の決め方はバニラの rendertype_entity_cutout_no_cull と同じ（絵は白いので、絵の位置は使わない）。
in vec4 M0;
in vec4 M1;
in vec4 M2;
in vec4 Param;  // 角ごとの、明るさ（ブロックの光・空の光）と重ねる色（被弾の赤など）の位置を詰めた整数
in vec4 C0;
in vec4 C1;
in vec4 C2;
in vec4 C3;
in vec4 N0;     // w: 部品の種類（0: 面、6: 箱）
in vec4 N1;
in vec4 N2;
in vec4 N3;

uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 IViewRotMat;
uniform int FogShape;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;

out float vertexDistance;
out vec4 vertexColor;
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;

void main() {
    int quad = gl_VertexID / 4;
    int corner = gl_VertexID - quad * 4;
    vec3 pos;
    vec3 normal;
    vec4 color = C0;
    bool used = true;
    if (N0.w * 127.0 < 0.5) {
        used = quad == 0;
        pos = corner == 0 ? M0.xyz : corner == 1 ? vec3(M0.w, M1.xy) : corner == 2 ? vec3(M1.zw, M2.x) : M2.yzw;
        normal = corner == 0 ? N0.xyz : corner == 1 ? N1.xyz : corner == 2 ? N2.xyz : N3.xyz;
        color = corner == 0 ? C0 : corner == 1 ? C1 : corner == 2 ? C2 : C3;
    } else {
        float along = corner >= 2 ? 1.0 : 0.0;
        float across = corner == 1 || corner == 2 ? 1.0 : 0.0;
        int axis = quad - quad / 3 * 3;
        float high = quad < 3 ? 0.0 : 1.0;
        vec3 at = axis == 0 ? vec3(high, along, across) : axis == 1 ? vec3(along, high, across) : vec3(along, across, high);
        pos = vec3(dot(M0, vec4(at, 1.0)), dot(M1, vec4(at, 1.0)), dot(M2, vec4(at, 1.0)));
        normal = (axis == 0 ? N0.xyz : axis == 1 ? N1.xyz : N2.xyz) * (high * 2.0 - 1.0);
    }
    gl_Position = used ? ProjMat * ModelViewMat * vec4(pos, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
    vertexDistance = fog_distance(ModelViewMat, IViewRotMat * pos, FogShape);
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, normal, color);
    int shade = int((corner == 0 ? Param.x : corner == 1 ? Param.y : corner == 2 ? Param.z : Param.w) + 0.5);
    lightMapColor = texelFetch(Sampler2, ivec2(shade & 255, shade >> 8 & 255) / 16, 0);
    overlayColor = texelFetch(Sampler1, ivec2(shade >> 16 & 15, shade >> 20 & 15), 0);
    texCoord0 = vec2(0.5);
}
