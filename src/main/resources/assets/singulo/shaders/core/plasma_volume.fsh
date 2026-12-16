#version 150

// 立体のプラズマ（PlasmaVolume）。画素ごとに光線を球の中へ進め、通った所の光と濃さを積もらせる。厚みがあるので、どこから
// 見ても奥行きのある形になり、手前の物と地形には自然に隠れる。
// 種類（AxisY.w）:
//  0 コロナ: ブラックホールを包む渦・落ち込む3本の腕・両極の二重らせんのジェット・影の縁を這う放電。光線そのものを
//    シュバルツシルト時空の式で曲げるので、奥のプラズマは影の縁へ回り込んで見え、影に入った光は返ってこない
//  1 新星: 外へ広がる（または内へつぶれる）殻。縁は白く、後ろは紫に冷える
//  2 弾: 投げた爆弾を包む放電の球
// 色はあらかじめ濃さを掛けた値で返す（ONE, ONE_MINUS_SRC_ALPHA で重ねる）。昼の空の前でも色が飛ばないよう、少し景色を隠す。
uniform sampler2D Noise;        // 乱数。G と A は、R と B を (37, 17) ずらしたもの（1回の読み取りで立体のノイズになる）
uniform sampler2D SceneDepth;   // 固体と雲の奥行き
uniform mat4 InvProj;
uniform vec2 DepthParams;
uniform vec4 Center;            // カメラから見た中心 xyz（ブロック）、長さの単位（ブロック）
uniform vec4 AxisX;             // カメラから見た横の軸 xyz、乱数の種
uniform vec4 AxisY;             // カメラから見た回転の軸 xyz、種類
uniform vec4 Shape;             // 描く球の半径（単位）、時計（秒）、明るさ、熱さ 0〜1
// コロナ: ジェットの長さ、ジェットの強さ、降着円盤が奥を隠す強さ、歩幅の倍率
// 新星: 殻の半径、殻の厚み、白さ、歩幅の倍率 / 弾: 使わない ×3、歩幅の倍率
uniform vec4 Extra;

in vec2 texCoord;

out vec4 fragColor;

// 地平線の半径 ÷ 影の半径（コロナの長さの単位は影の半径）
const float HORIZON = 0.3849;
const vec3 WHITE = vec3(0.92, 0.97, 1.0);
const vec3 CYAN = vec3(0.30, 0.78, 1.0);
const vec3 BLUE = vec3(0.12, 0.42, 1.0);
const vec3 DEEP = vec3(0.14, 0.22, 1.0);

vec2 noise2(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    vec4 s = textureLod(Noise, (i.xy + vec2(37.0, 17.0) * i.z + f.xy + 0.5) / 256.0, 0.0);
    return mix(s.rb, s.ga, f.z);
}

float ridge(float n) {
    return 1.0 - abs(2.0 * n - 1.0);
}

vec4 corona(vec3 p, vec3 v) {
    float r = length(p);
    float rho = max(length(p.xz), 1e-3);
    float phi = atan(p.z, p.x);
    float t = Shape.y;
    float seed = AxisX.w;
    float heat = Shape.w;
    vec3 e = vec3(0.0);
    float k = 0.0;

    // 渦: 円盤の面のまわりに厚みを持ち、外ほど波打つ。外側は3本の腕に分かれ、内へ落ちながら回る
    float y = p.y - 0.24 * (rho - 1.0) * sin(phi + 0.8 * t + seed);
    float h = 0.08 + 0.17 * max(rho - 0.9, 0.0);
    float outer = 1.0 - smoothstep(1.5, 3.4, rho);
    float slab = exp(-y * y / (h * h)) * smoothstep(0.9, 1.2, rho) * outer * (2.0 - outer);
    if (slab > 0.01) {
        float lr = log(rho);
        float a = phi + 2.4 * t - 2.8 * lr;
        vec3 q = vec3(cos(a) * 1.7, sin(a) * 1.7, 3.0 * lr + 1.6 * t + 2.2 * y) + seed;
        vec2 n1 = noise2(q);
        vec2 n2 = noise2(q * 2.3 + 4.7);
        vec2 n3 = noise2(q * 4.9 + 9.1);
        float n = 0.55 * n1.x + 0.3 * n2.x + 0.15 * n3.x;
        float thread = pow(ridge(0.6 * n2.y + 0.4 * n3.y), 7.0);
        float arms = mix(0.75, 0.05 + 1.9 * pow(0.5 + 0.5 * cos(3.0 * a), 3.0), smoothstep(1.15, 2.1, rho));
        float d = slab * arms * (1.7 * smoothstep(0.38, 0.80, n) + 4.6 * thread * n1.y);
        vec3 c = mix(mix(WHITE, CYAN, smoothstep(1.0, 1.35, rho)), BLUE, smoothstep(1.25, 1.9, rho));
        c = mix(c, DEEP, smoothstep(1.9, 3.0, rho) * (1.0 - 0.7 * heat));
        // 近づいてくる側が明るい
        float beam = 1.0 + 0.5 * dot(vec3(p.z, 0.0, -p.x) / rho, -normalize(v));
        e += c * d * beam * 2.0;
        k += d * 1.1;
    }

    // 影の縁を這う放電と、うすい暈
    float shell = smoothstep(0.96, 1.08, r) * (1.0 - smoothstep(1.2, 2.0, r));
    if (shell > 0.01) {
        float w = 1.3 * t;
        vec3 q = vec3(cos(w) * p.x - sin(w) * p.z, p.y, sin(w) * p.x + cos(w) * p.z) * 2.1 + seed;
        vec2 n1 = noise2(q + vec3(0.0, 0.0, 1.1 * t));
        vec2 n2 = noise2(q * 2.2 - vec3(0.0, 1.7 * t, 0.0));
        float web = pow(ridge(0.66 * n1.x + 0.34 * n2.x), 12.0) * smoothstep(0.42, 0.72, n1.y);
        e += shell * (mix(CYAN, WHITE, 0.5) * web * (3.4 + 4.0 * heat) + BLUE * (0.10 + 0.25 * heat) * n2.y);
        k += shell * web;
    }

    // 両極のジェット: 細い芯に、2本の流れが巻きつく
    float up = abs(p.y);
    float along = smoothstep(0.5, 0.95, up) * (1.0 - smoothstep(0.3 * Extra.x, Extra.x, up)) * Extra.y;
    if (along > 0.01 && rho < 1.1) {
        float s = sign(p.y);
        float wide = 0.07 + 0.06 * up;
        float flow = 0.35 + 1.5 * noise2(vec3(p.x * 4.0, up * 2.4 - 6.5 * t, p.z * 4.0) + seed).x;
        float core = exp(-rho * rho / (wide * wide));
        float a = 4.2 * up - 8.0 * t + seed;
        vec2 o = (0.10 + 0.13 * up) * vec2(cos(a), s * sin(a));
        float thin = 0.0030 + 0.0034 * up;
        vec2 d1 = p.xz - o, d2 = p.xz + o;
        float s1 = exp(-dot(d1, d1) / thin), s2 = exp(-dot(d2, d2) / thin);
        e += along * flow * (mix(WHITE, CYAN, smoothstep(0.8, 2.2, up)) * core * 4.2 + BLUE * s1 * 6.5 + DEEP * s2 * 5.5);
        k += along * flow * (core + s1 + s2);
    }
    return vec4(e, k);
}

vec4 nova(vec3 p) {
    float r = max(length(p), 1e-3);
    vec3 d = p / r;
    float seed = AxisX.w;
    vec2 n1 = noise2(d * 2.7 + vec3(0.0, 0.5 * Shape.y, 0.8 * r) + seed);
    vec2 n2 = noise2(d * 6.1 + vec3(1.3 * r, 0.0, -0.6 * Shape.y) + seed);
    vec2 n3 = noise2(d * 13.0 + 2.0 * r + seed);
    float n = 0.55 * n1.x + 0.3 * n2.x + 0.15 * n3.x;
    // 縁は、太いうねりと、外へ突き出す細い指
    float front = Extra.x * (0.78 + 0.26 * n1.x + 0.30 * pow(ridge(0.7 * n2.x + 0.3 * n3.x), 4.0));
    float s = (r - front) / Extra.y;
    // 外側は鋭く、内側へ長く尾を引く
    float body = s > 0.0 ? exp(-9.0 * s * s) : exp(-1.1 * s * s);
    float thread = pow(ridge(0.6 * n2.y + 0.4 * n3.y), 6.0);
    float streak = pow(ridge(0.7 * n1.y + 0.3 * n2.x), 9.0) * smoothstep(front, 0.1 * front, r);
    float dens = body * (0.10 + 2.3 * thread + 0.7 * smoothstep(0.5, 0.78, n)) + 0.8 * streak;
    vec3 c = mix(DEEP, BLUE, smoothstep(-2.2, -0.8, s));
    c = mix(c, CYAN, smoothstep(-0.7, 0.25, s));
    c = mix(c, WHITE, clamp(Extra.z, 0.0, 1.0));
    return vec4(c * dens * 3.4, dens * 1.5);
}

vec4 orb(vec3 p) {
    float r = max(length(p), 1e-3);
    vec3 d = p / r;
    float t = Shape.y;
    float seed = AxisX.w;
    vec2 n1 = noise2(d * 2.4 + vec3(0.0, 1.9 * t, 0.7 * r) + seed);
    vec2 n2 = noise2(d * 5.2 + vec3(1.5 * r, 0.0, -2.6 * t) + seed);
    float web = pow(ridge(0.62 * n1.x + 0.38 * n2.x), 18.0) * smoothstep(0.35, 0.7, n2.y);
    float inside = 1.0 - smoothstep(0.55, 1.0, r);
    float rim = smoothstep(0.5, 0.8, r) * (1.0 - smoothstep(0.82, 1.0, r));
    vec3 e = mix(CYAN, WHITE, 0.45) * web * inside * 7.0;
    e += BLUE * rim * (0.15 + 1.3 * n2.y * n2.y) + DEEP * rim * web * 4.0;
    return vec4(e, 0.3 * rim + 1.2 * web * inside);
}

void main() {
    vec2 ndc = texCoord * 2.0 - 1.0;
    vec4 a = InvProj * vec4(ndc, -1.0, 1.0);
    vec4 b = InvProj * vec4(ndc, 1.0, 1.0);
    vec3 eye = a.xyz / a.w;
    vec3 look = normalize(b.xyz / b.w - eye);
    float unit = Center.w;
    float reach = Shape.x;
    vec3 ax = AxisX.xyz, ay = AxisY.xyz, az = cross(ax, ay);
    vec3 rel = (eye - Center.xyz) / unit;
    vec3 p = vec3(dot(rel, ax), dot(rel, ay), dot(rel, az));
    vec3 v = vec3(dot(look, ax), dot(look, ay), dot(look, az));
    float mid = dot(p, v);
    float disc = mid * mid - dot(p, p) + reach * reach;
    if (disc <= 0.0) discard;
    float leave = sqrt(disc) - mid;
    float enter = max(-sqrt(disc) - mid, 0.0);
    if (leave <= 0.0) discard;

    // 視線の先の固体（または雲）までの奥行き
    float z = texelFetch(SceneDepth, ivec2(gl_FragCoord.xy), 0).r * 2.0 - 1.0;
    float wall = DepthParams.y / min(z + DepthParams.x, -1e-6);
    if ((enter * unit) * -look.z > wall) discard;

    p += v * enter;
    float kind = AxisY.w;
    bool hole = kind < 0.5;
    vec3 spin = cross(p, v);
    float bend = -1.5 * HORIZON * dot(spin, spin);
    // 画素ごとに歩き始めをずらして、層の縞を消す
    float start = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    vec3 light = vec3(0.0);
    float clear = 1.0;
    for (int i = 0; i < 88; i++) {
        float r = length(p);
        float stride = (hole ? clamp(0.065 * r, 0.03, 0.2) : 0.036) * Extra.w;
        if (i == 0) stride *= start;
        vec3 last = p;
        if (hole) {
            float r2 = r * r;
            v += bend * p / (r2 * r2 * r) * stride;
        }
        p += v * stride;
        r = length(p);
        if (hole && r < HORIZON) break;                 // 地平線に落ちた
        if (r > reach && dot(p, v) > 0.0) break;
        float depth = -(Center.z + unit * (p.x * ax.z + p.y * ay.z + p.z * az.z));
        float seen = clamp((wall - depth) * 5.0, 0.0, 1.0);
        if (seen <= 0.0) break;
        if (hole && last.y * p.y < 0.0) {
            // 降着円盤（レンズのシェーダーが描く）の後ろは隠れる
            float rh = length(mix(last, p, last.y / (last.y - p.y)));
            if (rh > 1.1 && rh < 2.2) clear *= 1.0 - Extra.z * (2.2 - rh) / 1.1;
        }
        vec4 here = hole ? corona(p, v) : kind < 1.5 ? nova(p) : orb(p);
        // 球の縁でなめらかに消す
        float rim = (1.0 - smoothstep(0.86 * reach, reach, r)) * seen;
        light += clear * here.rgb * rim * stride;
        clear *= exp(-here.a * rim * stride);
        if (clear < 0.02) break;
    }
    // 色合いを保ったまま明るさだけを抑え、特にまぶしい所だけ白くする
    light *= Shape.z * 2.0;
    float peak = max(light.r, max(light.g, light.b));
    vec3 col = mix(light / max(peak, 1e-4), vec3(1.0), 0.85 * smoothstep(1.4, 6.0, peak)) * (1.0 - exp(-peak));
    float cover = (1.0 - clear) * clamp(Shape.z, 0.0, 1.0);
    // 奥を隠す分は、光っている所だけ（円盤が隠した分は含めない）
    cover = min(cover, max(col.r, max(col.g, col.b)));
    if (cover <= 0.002 && max(col.r, max(col.g, col.b)) <= 0.004) discard;
    fragColor = vec4(col, 0.75 * cover);
}
