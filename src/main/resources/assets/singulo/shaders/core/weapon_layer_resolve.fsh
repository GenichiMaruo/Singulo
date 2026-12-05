#version 330

uniform sampler2D WeaponColor;
uniform sampler2D WeaponDepth;

out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 weapon = texelFetch(WeaponColor, pixel, 0);
    if (all(equal(weapon, vec4(0.0)))) discard;
    fragColor = weapon;
    gl_FragDepth = texelFetch(WeaponDepth, pixel, 0).r;
}
