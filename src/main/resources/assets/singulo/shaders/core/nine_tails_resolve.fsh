#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;
uniform sampler2D Sampler5;
uniform int SeparateLayers;
in vec4 vertexColor;
out vec4 fragColor;

const int levels[16] = int[16](0,8,2,10, 12,4,14,6, 3,11,1,9, 15,7,13,5);
int rankAt(ivec2 p) {
    ivec2 q = p & ivec2(3);
    return levels[q.x + 4 * q.y];
}

float foregroundDepth(ivec2 p) {
    if (SeparateLayers == 0) return texelFetch(Sampler2, p, 0).r;
    // Fabulous' final screen quad replaces main depth. The terrain and particle targets received
    // opaque entity depth before that composite; each layer then added its own nearer surfaces.
    return min(texelFetch(Sampler3, p, 0).r,
               min(texelFetch(Sampler4, p, 0).r, texelFetch(Sampler5, p, 0).r));
}

void main() {
    int coverage = int(floor(vertexColor.a * 16.0 + 0.5));
    if (coverage <= 0 || coverage >= 16) discard;
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    // Opaque bodies and walls must not acquire any color from a neighboring visible effect.
    if (texelFetch(Sampler1, pixel, 0).r + 0.0000005 < gl_FragCoord.z) discard;
    ivec2 edge = textureSize(Sampler0, 0) - 1;
    vec3 lit = vec3(0), open = vec3(0);
    vec3 low = vec3(1), high = vec3(0);
    float front = foregroundDepth(pixel);
    bool underSurface = front + 0.000002 < gl_FragCoord.z;
    float depthTolerance = max(0.000002, (1.0 - front) * 0.025);
    for (int y = -1; y <= 2; y++) {
        for (int x = -1; x <= 2; x++) {
            ivec2 p = pixel + ivec2(x, y);
            // A foreground surface can be translucent. Resolve through its interior, but never carry
            // an uncovered neighbor across that surface's silhouette onto a solid or glass edge.
            if (underSurface && abs(foregroundDepth(clamp(p, ivec2(0), edge)) - front) > depthTolerance) discard;
            vec3 c = texelFetch(Sampler0, clamp(p, ivec2(0), edge), 0).rgb;
            low = min(low, c);
            high = max(high, c);
            if (rankAt(p) < coverage) lit += c;
            else open += c;
        }
    }
    vec4 scene = texelFetch(Sampler0, pixel, 0);
    vec3 mean = (lit + open) * (1.0 / 16.0);
    vec3 difference = lit / float(coverage) - open / float(16 - coverage);
    // A real coverage pattern repeats one cell away, even when several colored layers overlap.
    // A foreground edge does not. Keep its contrast and prevent unrelated texture from being softened.
    float continuity = 0.0;
    const ivec2 directions[4] = ivec2[4](ivec2(-4,0), ivec2(4,0), ivec2(0,-4), ivec2(0,4));
    for (int i = 0; i < 4; i++) {
        vec3 across = texelFetch(Sampler0, clamp(pixel + directions[i], ivec2(0), edge), 0).rgb - scene.rgb;
        continuity = max(continuity, dot(across, across));
    }
    vec3 span = high - low;
    float pattern = smoothstep(0.0008, 0.008, dot(difference, difference));
    float strength = pattern * (1.0 - smoothstep(0.004, 0.02 + 0.38 * dot(span, span), continuity));
    if (strength <= 0.0) discard;
    fragColor = vec4(mix(scene.rgb, mean, strength), scene.a);
}
