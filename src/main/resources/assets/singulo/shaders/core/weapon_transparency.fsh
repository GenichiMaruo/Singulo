#version 150

uniform sampler2D WeaponColor;
uniform sampler2D WeaponDepth;
uniform sampler2D TerrainColor;
uniform sampler2D TerrainDepth;
uniform int WeaponOnly;
// レンズと透ける地形の重ね方（WeaponTransparency）。0 なら武器の光との合成
//  1: terrainRange の奥行きの地形だけを重ねる、2: 同じ。画面の奥行きにも地形の奥行きを書く（重ね終えた所は奥行きだけ）
uniform int TerrainPass;

flat in vec2 terrainRange;

out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    if (TerrainPass != 0) {
        vec4 surface = texelFetch(TerrainColor, pixel, 0);
        float depth = texelFetch(TerrainDepth, pixel, 0).r;
        bool here = surface.a > 0.0 && depth >= terrainRange.x && depth < terrainRange.y;
        if (TerrainPass == 1 && !here) discard;
        fragColor = here ? surface : vec4(0.0);
        gl_FragDepth = depth;
        return;
    }
    vec4 weapon = texelFetch(WeaponColor, pixel, 0);
    if (WeaponOnly != 0) {
        if (all(equal(weapon, vec4(0.0)))) discard;
        fragColor = weapon;
        gl_FragDepth = texelFetch(WeaponDepth, pixel, 0).r;
        return;
    }

    float terrainZ = texelFetch(TerrainDepth, pixel, 0).r;
    // レンズを掛けながら重ね終えた地形は数えない
    vec4 terrain = terrainZ < terrainRange.y ? texelFetch(TerrainColor, pixel, 0) : vec4(0.0);
    // Additive halo pixels can retain RGB even when their alpha rounds to zero.
    if (all(equal(weapon, vec4(0.0))) && all(equal(terrain, vec4(0.0)))) discard;

    float weaponZ = texelFetch(WeaponDepth, pixel, 0).r;
    gl_FragDepth = gl_FragCoord.z;
    // Each target has accumulated premultiplied colors over transparent black.
    fragColor = weaponZ < terrainZ
        ? weapon + terrain * (1.0 - weapon.a)
        : terrain + weapon * (1.0 - terrain.a);
}
