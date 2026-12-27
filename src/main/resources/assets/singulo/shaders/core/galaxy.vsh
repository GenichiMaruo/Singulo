#version 330

#moj_import <minecraft:light.glsl>
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// 銀河の雲と星（GalaxyMesh）。形は銀河ごとに一度だけ送り、回転・目への正対・またたき・誕生の広がりをここで計算する。
// 長さの単位は銀河の半径。四角形1枚が 10 テクセル。
uniform samplerBuffer Quads;

layout(std140) uniform GalaxyView {
    mat4 Pose;      // 銀河の座標からカメラ相対の座標へ
    vec4 AxisX;     // 円盤の x・z の軸と法線（目に正対する座標系と同じ空間）
    vec4 AxisZ;
    vec4 Normal;
    vec4 Right;     // 目に正対する右・上・手前
    vec4 Up;
    vec4 Toward;
    vec4 Cloud;     // 広がり・明るさの係数・熱・手前と奥を分ける位置
    vec4 Stars;     // 数・大きさの倍率・現れ具合・時刻
    vec4 Mode;      // x: 分ける側（0 全部、-1 奥だけ、1 手前だけ）、y: 影の半径（0 なら影なし）、z: 光芒を描くか、w: 全体の明るさ
    vec4 Extra;     // x: 重ねる光（影の向こうを消し、またたかない）、y: 星の不透明度、z: 中心に近い星を描かない半径
};

out vec4 vertexColor;
out vec3 topColor;
out vec3 disc;
out float layers;
out float sphericalVertexDistance;
out float cylindricalVertexDistance;

float word(int at) {
    uvec4 b = uvec4(texelFetch(Quads, at) * 255.0 + 0.5);
    return uintBitsToFloat(b.x | b.y << 8 | b.z << 16 | b.w << 24);
}

vec3 orient(vec3 p) {
    return AxisX.xyz * p.x + Normal.xyz * p.y + AxisZ.xyz * p.z;
}

bool behindShadow(vec3 p) {
    vec2 seen = vec2(dot(Right.xyz, p), dot(Up.xyz, p));
    return Mode.y > 0.0 && dot(seen, seen) < Mode.y * Mode.y && dot(Toward.xyz, p) < 0.0;
}

void main() {
    int quad = gl_VertexID / 4 * 10;
    int corner = gl_VertexID & 3;
    bool right = corner == 1 || corner == 2;
    bool top = corner >= 2;
    vec4 place = vec4(word(quad), word(quad + 1), word(quad + 2), word(quad + 3));  // 星: 位置と中心からの距離。雲: 升目の両端
    float order = word(quad + 8);       // 重ねる順（0: 雲、奥の写しは負、手前の写しは正。絶対値 2・3 は横・縦の光芒）
    float kind = abs(order);
    vec4 tint = texelFetch(Quads, quad + (order == 0.0 ? 4 + corner : 7));
    vec3 at;
    vec3 color = tint.rgb;
    float alpha = tint.a;
    bool used = true;
    float side;
    if (order == 0.0) {
        at = orient(vec3(right ? place.z : place.x, 0.0, top ? place.w : place.y)) * Cloud.x;
        side = dot(Toward.xyz, orient(vec3(place.x + place.z, 0.0, place.y + place.w) * 0.5)) * Cloud.x;
        alpha *= Cloud.y;
        if (Extra.x > 0.5 && behindShadow(at)) {
            alpha = 0.0;
        }
    } else {
        vec3 center = orient(place.xyz);
        side = dot(Toward.xyz, center);
        // 円盤の面より奥の星は雲の前に、手前の星は雲のあとに描く
        used = (place.y * dot(Normal.xyz, Toward.xyz) < 0.0) == (order < 0.0) && word(quad + 9) < Stars.x && place.w >= Extra.z
                && (kind < 1.5 || Mode.z > 0.5) && !(Extra.x > 0.5 && behindShadow(center));
        float starSize = word(quad + 4);
        float visible = 1.0;
        if (Stars.z < 1.0) {
            float k = clamp((Stars.z - place.w * 0.7) / 0.25, 0.0, 1.0);
            visible = k * k * (3.0 - 2.0 * k);
        }
        if (Extra.x < 0.5) {
            visible *= 0.84 + 0.16 * sin(Stars.w * word(quad + 6) + word(quad + 5));
            if (starSize > 0.036) {
                color = mix(color, vec3(1.0), 0.49);
            }
            if (kind > 1.5) {
                visible *= 0.65;
            }
        }
        alpha *= visible * Extra.y;
        vec2 extent = kind < 1.5 ? vec2(1.0) : kind < 2.5 ? vec2(2.6, 0.22) : vec2(0.22, 2.6);
        vec2 size = vec2(right ? 1.0 : -1.0, top ? 1.0 : -1.0) * extent * starSize * Stars.y;
        at = center + Right.xyz * size.x + Up.xyz * size.y;
    }
    if (Mode.x != 0.0 && (side < Cloud.w) != (Mode.x < 0.0)) {
        used = false;
    }
    color = mix(color, vec3(1.0), Cloud.z);
    alpha = clamp(alpha * Mode.w, 0.0, 1.0);

    vec3 pos = (Pose * vec4(at, 1.0)).xyz;
    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
#ifdef LOOK_LIT
    color = minecraft_mix_light(Light0_Direction, Light1_Direction, vec3(0.0, 1.0, 0.0), vec4(color, 1.0)).rgb;
#endif
    vertexColor = vec4(color, alpha);
    topColor = color;
    disc = vec3(0.0, 0.0, -1.0);
    layers = 1.0;
    gl_Position = used ? ProjMat * ModelViewMat * vec4(pos, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
