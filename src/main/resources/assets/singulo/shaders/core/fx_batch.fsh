#version 330

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// 光の部品（fx_batch.vsh）と銀河（galaxy.vsh）の色。DEPTH_ONLY は、明るい所だけ深度を書く（色は書かない）。
in vec4 vertexColor;
in vec3 topColor;
in vec3 disc;
in float layers;
in float sphericalVertexDistance;
in float cylindricalVertexDistance;

out vec4 fragColor;

void main() {
    float alpha = vertexColor.a;
    if (disc.z >= 0.0) {
        // 丸い光: 中心から途中（半径の 0.32）まで緩やかに、そこから縁で 0 まで
        float r = length(disc.xy);
        if (r >= 1.0) {
            discard;
        }
        alpha *= r < 0.32 ? mix(1.0, disc.z, r / 0.32) : disc.z * (1.0 - r) / 0.68;
    }
#ifdef DEPTH_ONLY
    // ぼんやりした光の縁は捨てて、後ろの景色を隠さない
    if (alpha < 0.6) {
        discard;
    }
    fragColor = vec4(0.0);
#else
    alpha *= ColorModulator.a;
    vec3 color = disc.z < -1.5 && !gl_FrontFacing ? topColor : vertexColor.rgb;
    if (layers > 1.5) {
        // 同じ位置に重なる表と裏の2枚を、1回で重ねた結果にする
        float total = 1.0 - (1.0 - alpha) * (1.0 - alpha);
        color = total > 0.0 ? (topColor * alpha + color * alpha * (1.0 - alpha)) / total : color;
        alpha = total;
    }
    color *= ColorModulator.rgb;
#ifdef LOOK_PLAIN
    fragColor = vec4(color, alpha);
#else
    float fog = total_fog_value(sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd,
            FogRenderDistanceStart, FogRenderDistanceEnd);
#ifdef LOOK_LIT
    fragColor = vec4(mix(color, FogColor.rgb, fog * FogColor.a), alpha);
#else
    fragColor = vec4(color, alpha) * (1.0 - fog);
#endif
#endif
#endif
}
