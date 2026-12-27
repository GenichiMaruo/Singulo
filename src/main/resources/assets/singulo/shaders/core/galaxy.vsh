#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

// 銀河の雲と星（GalaxyMesh）。形は銀河ごとに一度だけ送り、回転・目への正対・またたき・誕生の広がりをここで計算する。
// 長さの単位は銀河の半径。
in vec4 Place;      // 円盤の上の位置（x・厚み・z）と、中心からの距離
in vec4 Corner;     // 星: 角の向き xy・大きさ・またたきの位相。雲: すべて 0
in vec4 Tint;
in vec4 Cell;       // 雲: 升目の中心 xy。星: またたきの速さ。z: 重ねる順（0: 雲、奥の写し -1、手前の写し 1。光芒は ±2）、w: 星の番号

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 IViewRotMat;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
uniform int FogShape;
uniform float Look;
uniform mat4 Pose;      // 銀河の座標から視点座標へ
uniform vec3 AxisX;     // 円盤の x・z の軸と法線（目に正対する座標系と同じ空間）
uniform vec3 AxisZ;
uniform vec3 Normal;
uniform vec3 Right;     // 目に正対する右・上・手前
uniform vec3 Up;
uniform vec3 Toward;
uniform vec4 Cloud;     // 広がり・明るさの係数・熱・手前と奥を分ける位置
uniform vec4 Stars;     // 数・大きさの倍率・現れ具合・時刻
uniform vec4 Mode;      // x: 分ける側（0 全部、-1 奥だけ、1 手前だけ）、y: 影の半径（0 なら影なし）、z: 光芒を描くか、w: 全体の明るさ
uniform vec4 Extra;     // x: 重ねる光（影の向こうを消し、またたかない）、y: 星の不透明度、z: 中心に近い星を描かない半径

out vec4 vertexColor;
out vec3 topColor;
out vec3 disc;
out float layers;
out float vertexDistance;

vec3 orient(vec3 p) {
    return AxisX * p.x + Normal * p.y + AxisZ * p.z;
}

bool behindShadow(vec3 p) {
    vec2 seen = vec2(dot(Right, p), dot(Up, p));
    return Mode.y > 0.0 && dot(seen, seen) < Mode.y * Mode.y && dot(Toward, p) < 0.0;
}

void main() {
    vec3 at;
    vec3 color = Tint.rgb;
    float alpha = Tint.a;
    bool used = true;
    float side;
    if (Cell.z == 0.0) {
        at = orient(vec3(Place.x, 0.0, Place.z)) * Cloud.x;
        side = dot(Toward, orient(vec3(Cell.x, 0.0, Cell.y))) * Cloud.x;
        alpha *= Cloud.y;
        if (Extra.x > 0.5 && behindShadow(at)) {
            alpha = 0.0;
        }
    } else {
        vec3 center = orient(Place.xyz);
        side = dot(Toward, center);
        // 円盤の面より奥の星は雲の前に、手前の星は雲のあとに描く
        used = (Place.y * dot(Normal, Toward) < 0.0) == (Cell.z < 0.0) && Cell.w < Stars.x && Place.w >= Extra.z
                && (abs(Cell.z) < 1.5 || Mode.z > 0.5) && !(Extra.x > 0.5 && behindShadow(center));
        float visible = 1.0;
        if (Stars.z < 1.0) {
            float k = clamp((Stars.z - Place.w * 0.7) / 0.25, 0.0, 1.0);
            visible = k * k * (3.0 - 2.0 * k);
        }
        if (Extra.x < 0.5) {
            visible *= 0.84 + 0.16 * sin(Stars.w * Cell.x + Corner.w);
            if (Corner.z > 0.036) {
                color = mix(color, vec3(1.0), 0.49);
            }
            if (abs(Cell.z) > 1.5) {
                visible *= 0.65;
            }
        }
        alpha *= visible * Extra.y;
        vec2 size = Corner.xy * Corner.z * Stars.y;
        at = center + Right * size.x + Up * size.y;
    }
    if (Mode.x != 0.0 && (side < Cloud.w) != (Mode.x < 0.0)) {
        used = false;
    }
    color = mix(color, vec3(1.0), Cloud.z);
    alpha = clamp(alpha * Mode.w, 0.0, 1.0);

    vec3 pos = (Pose * vec4(at, 1.0)).xyz;
    vertexDistance = Look < 0.5 ? length((ModelViewMat * vec4(pos, 1.0)).xyz) : Look < 1.5 ? -1.0e9 : fog_distance(ModelViewMat, IViewRotMat * pos, FogShape);
    vertexColor = vec4(Look < 0.5 ? minecraft_mix_light(Light0_Direction, Light1_Direction, vec3(0.0, 1.0, 0.0), vec4(color, 1.0)).rgb : color, alpha);
    topColor = vertexColor.rgb;
    disc = vec3(0.0, 0.0, -1.0);
    layers = 1.0;
    gl_Position = used ? ProjMat * ModelViewMat * vec4(pos, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
