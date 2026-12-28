#version 330

#moj_import <minecraft:light.glsl>
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// 光の部品（FxBatch）。CPU は部品ごとに1件（位置・向き・大きさ・色）だけを送り、面の頂点はここで作る。
// 1件は四角形の並びで、gl_VertexID / 4 が何枚目か、余りが角（0: 始点の内側、1: 始点の外側、2: 終点の外側、3: 終点の内側）。
// 1件は 24 テクセル（4バイトずつ）。ModelOffset.x は、この描画の最初の件の番号。
uniform samplerBuffer Parts;

// M0〜M2 は部品の座標からカメラ相対の座標への変換（行ごと）。面と棒と筒は、位置をそのまま入れる。
vec4 M0, M1, M2, Param;
vec4 C0, C1;
vec4 N0;        // w: 部品の種類（FxBatch の定数と同じ）
vec4 N1;        // w: 重ねる枚数（両面の部品は 2）。筒では模様の種類 + 1
vec4 N2;        // w: 筒の角の数

out vec4 vertexColor;   // 1枚目の色
out vec2 texCoord0;     // 筒の模様の位置（jet_beam.fsh）
out vec3 topColor;      // 2枚目の色。4頂点で受け取った面では、裏から見た色
out vec3 disc;          // xy: 丸い光の中心からの位置、z: 途中の明るさ（-1 は丸い光ではない、-2 は4頂点で受け取った面）
out float layers;
out float sphericalVertexDistance;
out float cylindricalVertexDistance;

const int QUAD = 0, RING = 1, DISC = 2, BEAM = 3, CABLE = 4, SHEATH = 5, BOX = 6, PULSE = 7, TUBE = 8;

float word(int at) {
    uvec4 b = uvec4(texelFetch(Parts, at) * 255.0 + 0.5);
    return uintBitsToFloat(b.x | b.y << 8 | b.z << 16 | b.w << 24);
}

vec4 words(int at) {
    return vec4(word(at), word(at + 1), word(at + 2), word(at + 3));
}

// 符号つきの4バイト（-1〜1）
vec4 signs(int at) {
    vec4 b = floor(texelFetch(Parts, at) * 255.0 + 0.5);
    return (b - 256.0 * step(127.5, b)) / 127.0;
}

vec3 place(vec3 p) {
    vec4 q = vec4(p, 1.0);
    return vec3(dot(M0, q), dot(M1, q), dot(M2, q));
}

// 面の表がカメラを向くとき（seen が 1）の色と、裏が向くとき（-1）の色。バニラの entity の PER_FACE_LIGHTING と同じ
vec3 lit(vec3 normal, float seen, vec3 color) {
#ifdef LOOK_LIT
    return minecraft_mix_light(Light0_Direction, Light1_Direction, normal * seen, vec4(color, 1.0)).rgb;
#else
    return color;
#endif
}

void main() {
    int quad = gl_VertexID / 4;
    int corner = gl_VertexID - quad * 4;
    int part = (gl_InstanceID + int(ModelOffset.x + 0.5)) * 24;
    M0 = words(part);
    M1 = words(part + 4);
    M2 = words(part + 8);
    Param = words(part + 12);
    C0 = texelFetch(Parts, part + 16);
    C1 = texelFetch(Parts, part + 17);
    N0 = signs(part + 20);
    N1 = signs(part + 21);
    N2 = signs(part + 22);
    int kind = int(round(N0.w * 127.0));
    float along = corner >= 2 ? 1.0 : 0.0;
    float across = corner == 1 || corner == 2 ? 1.0 : 0.0;

    bool used = quad == 0;
    vec3 pos = vec3(0.0);
    vec4 color = C0;
    vec3 normal = N0.xyz;
    float seen = 1.0;           // 1枚目の面の表が見えるか
    float topSeen = 1.0;        // 2枚目の面の表が見えるか
    layers = N1.w * 127.0;
    disc = vec3(0.0, 0.0, -1.0);
    texCoord0 = vec2(0.0);

    if (kind == QUAD) {
        if (corner == 0) {
            pos = M0.xyz;
        } else if (corner == 1) {
            pos = vec3(M0.w, M1.xy);
            color = C1;
            normal = N1.xyz;
        } else if (corner == 2) {
            pos = vec3(M1.zw, M2.x);
            color = texelFetch(Parts, part + 18);
            normal = N2.xyz;
        } else {
            pos = M2.yzw;
            color = texelFetch(Parts, part + 19);
            normal = signs(part + 23).xyz;
        }
        topSeen = -1.0;
        disc.z = -2.0;
        layers = 1.0;
    } else if (kind == RING) {
        used = quad < 8;
        float angle = mix(Param.z, Param.w, (float(quad) + along) / 8.0);
        float radius = mix(Param.x, Param.y, across);
        pos = place(vec3(cos(angle) * radius, 0.0, sin(angle) * radius));
        color = across > 0.5 ? C1 : C0;
        if (layers > 1.5) {
            // 表と裏のどちらの面も、カメラ側の法線の明るさになる
            seen = topSeen = dot(N0.xyz, place(vec3(0.0))) < 0.0 ? 1.0 : -1.0;
        }
    } else if (kind == DISC) {
        disc = vec3(along * 2.0 - 1.0, across * 2.0 - 1.0, Param.y);
        pos = place(vec3(disc.xy * Param.x, 0.0));
    } else if (kind == BEAM) {
        used = quad < 4;
        float turn = float(quad) * 0.78539816339;
        vec3 side = vec3(M0.w, M1.w, M2.w);
        vec3 offset = (side * cos(turn) + M2.xyz * sin(turn)) * (across * 2.0 - 1.0);
        pos = (along > 0.5 ? M1.xyz : M0.xyz) + offset;
        normal = quad == 0 ? N0.xyz : quad == 1 ? N1.xyz : quad == 2 ? N2.xyz : signs(part + 23).xyz;
        vec3 wide = side * cos(turn) + M2.xyz * sin(turn);
        seen = dot(cross(wide, M1.xyz - M0.xyz), M0.xyz) < 0.0 ? 1.0 : -1.0;
        topSeen = -seen;        // 裏の面は、同じ法線で逆向きに並ぶ
    } else if (kind == CABLE || kind == SHEATH) {
        used = quad < 4;
        float flip = quad == 1 || quad == 3 ? -1.0 : 1.0;
        float wide = kind == CABLE ? 0.0625 : Param.x;
        float z = mix(kind == CABLE ? 0.0 : Param.x, 0.5, along);
        float w = (across * 2.0 - 1.0) * wide;
        pos = place(quad < 2 ? vec3(Param.x * flip, w, z) : vec3(w, Param.x * flip, z));
        normal = (quad < 2 ? N0.xyz : N1.xyz) * flip;
        seen = dot(normal, place(quad < 2 ? vec3(Param.x * flip, 0.0, z) : vec3(0.0, Param.x * flip, z))) < 0.0 ? 1.0 : -1.0;
        topSeen = -seen;
        float wave = sin(Param.y + Param.z * z);
        if (kind == CABLE) {
            color.rgb *= 1.0 - Param.w * (0.5 + 0.5 * wave);
        } else {
            wave = 0.55 + 0.45 * wave;
            color.rgb *= 0.75 + 0.25 * wave;
            color.a *= 0.7 + 0.6 * wave;
        }
    } else if (kind == BOX) {
        // カメラから見て奥の3面を先に、手前の3面をあとに重ねる
        used = quad < 6;
        int axis = quad - quad / 3 * 3;
        vec3 unit = axis == 0 ? vec3(1.0, 0.0, 0.0) : axis == 1 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
        normal = axis == 0 ? N0.xyz : axis == 1 ? N1.xyz : N2.xyz;
        bool front = dot(place(unit), place(unit) - place(vec3(0.0))) < 0.0;
        bool high = (quad < 3) != front;
        vec3 at = axis == 0 ? vec3(0.0, along, across) : axis == 1 ? vec3(along, 0.0, across) : vec3(along, across, 0.0);
        pos = place(high ? at + unit : at);
        normal *= high ? 1.0 : -1.0;
        seen = dot(normal, place(unit * (high ? 1.0 : 0.0))) < 0.0 ? 1.0 : -1.0;
        layers = 1.0;
    } else if (kind == PULSE) {
        used = quad < 16;
        int arc = quad - quad / 8 * 8;
        float angle = mix(Param.z, Param.w, (float(arc) + along) / 8.0);
        float radius = across > 0.5 ? (Param.x + Param.y) * 0.5 : quad < 8 ? Param.x : Param.y;
        pos = place(vec3(cos(angle) * radius, 0.0, sin(angle) * radius));
        vec4 C2 = texelFetch(Parts, part + 18);
        float phase = (C2.x * 65280.0 + C2.y * 255.0) / 65536.0 * 6.28318530718;
        color.a *= across * (0.35 + 0.65 * max(0.0, sin(angle * round(C2.z * 255.0) - phase)));
    } else if (kind == TUBE) {
        float sides = round(N2.w * 127.0);
        used = float(quad) < sides;
        bool end = along > 0.5;
        vec3 center = end ? M1.xyz : M0.xyz;
        vec3 axis = normalize(end ? N1.xyz : N0.xyz);
        vec3 first = end ? Param.xyz : M2.xyz;
        vec3 second = normalize(cross(axis, first));
        float angle = (float(quad) + across) * 6.28318530718 / sides;
        vec3 radial = first * cos(angle) + second * sin(angle);
        vec3 side = cross(axis, center);
        side = dot(side, side) < 1.0e-8 ? first : normalize(side);
        pos = center + radial * (end ? M1.w : M0.w);
        color = end ? C1 : C0;
        texCoord0 = vec2(end ? Param.w : M2.w, 4.0 * round(N1.w * 127.0 - 1.0) + dot(radial, side));
        layers = 1.0;
    }

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
    vertexColor = vec4(lit(normal, seen, color.rgb), color.a);
    topColor = lit(normal, topSeen, color.rgb);
    gl_Position = used ? ProjMat * ModelViewMat * vec4(pos, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
