#version 150

// Fast/Fancy の雲は武器の層（WeaponTransparency）を合成したあとで描かれ、武器の奥行きを知らない。
// 雲が描かれた所（描く前より描いたあとの奥行きが手前）のうち、武器が雲より手前の所だけ、
// 武器の色を雲の上から重ね直す。雲が武器より手前の所と、雲のない所はそのまま。
uniform sampler2D WeaponColor;
uniform sampler2D WeaponDepth;
uniform sampler2D BeforeClouds;
uniform sampler2D AfterClouds;

out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 weapon = texelFetch(WeaponColor, pixel, 0);
    // Additive halo pixels can retain RGB even when their alpha rounds to zero.
    if (all(equal(weapon, vec4(0.0)))) discard;
    float before = texelFetch(BeforeClouds, pixel, 0).r;
    float after = texelFetch(AfterClouds, pixel, 0).r;
    if (after >= before || texelFetch(WeaponDepth, pixel, 0).r >= after) discard;
    // The layer holds premultiplied color over transparent black.
    fragColor = weapon;
}
