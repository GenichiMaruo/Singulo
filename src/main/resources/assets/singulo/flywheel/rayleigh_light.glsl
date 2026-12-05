// Flat-lit instances pass the packed sky coordinate divided by 256. Give the
// material its natural sky value and keep the panel level separate from then on.
float singulo_unpackPanel(sampler2D lightMap, inout float sky) {
    if (any(notEqual(textureSize(lightMap, 0), ivec2(16, 512)))) return -1.0;
    float panel = floor(sky);
    sky -= panel;
    return panel;
}

vec4 singulo_sampleLight(sampler2D lightMap, vec2 light, float panel) {
    const float lo = 0.5 / 16.0;
    const float hi = 15.5 / 16.0;
    vec2 uv = clamp(light, lo, hi);
    if (panel < 0.0) return texture(lightMap, uv);
    vec4 natural = texture(lightMap, vec2(uv.x, uv.y * (16.0 / 512.0)));
    if (panel == 0.0) return natural;
    vec2 noon = vec2(uv.x, (256.0 + clamp(panel, 0.5, 15.5)) / 512.0);
    return max(natural, texture(lightMap, noon));
}
