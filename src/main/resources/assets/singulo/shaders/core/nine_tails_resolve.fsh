#version 330

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
#ifdef SEPARATE_LAYERS
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;
uniform sampler2D Sampler5;
#else
uniform sampler2D Sampler2;
#endif
in vec4 vertexColor;
out vec4 fragColor;

const int levels[16] = int[16](0,8,2,10, 12,4,14,6, 3,11,1,9, 15,7,13,5);
int rankAt(ivec2 p) {
    ivec2 q = p & ivec2(3);
    return levels[q.x + 4 * q.y];
}

bool occupied(ivec2 p, float alpha) {
    return float(rankAt(p)) + 0.5 < 16.0 * alpha;
}

float foregroundDepth(ivec2 p) {
#ifndef SEPARATE_LAYERS
    return texelFetch(Sampler2, p, 0).r;
#else
    // Fabulous' final screen quad replaces main depth. The terrain and particle targets received
    // opaque entity depth before that composite; each layer then added its own nearer surfaces.
    return min(texelFetch(Sampler3, p, 0).r,
               min(texelFetch(Sampler4, p, 0).r, texelFetch(Sampler5, p, 0).r));
#endif
}

void main() {
    vec2 alphaSlope = vec2(dFdx(vertexColor.a), dFdy(vertexColor.a));
    bool gradient = dot(alphaSlope, alphaSlope) > 1.0e-10;
    int coverage = int(floor(vertexColor.a * 16.0 + 0.5));
    if (coverage <= 0 || coverage >= 16) discard;
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    // Opaque bodies and walls must not acquire any color from a neighboring visible effect.
    if (texelFetch(Sampler1, pixel, 0).r + 0.0000005 < gl_FragCoord.z) discard;
    ivec2 edge = textureSize(Sampler0, 0) - 1;
    vec3 lit = vec3(0), open = vec3(0);
    float litCount = 0.0;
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
            float localAlpha = vertexColor.a + dot(vec2(x, y), alphaSlope);
            if (gradient ? occupied(p, localAlpha) : rankAt(p) < coverage) {
                lit += c;
                litCount++;
            } else open += c;
        }
    }
    vec4 scene = texelFetch(Sampler0, pixel, 0);
    if (litCount < 0.5 || litCount > 15.5) discard;
    vec3 mean = (lit + open) * (1.0 / 16.0);
    vec3 difference = lit / litCount - open / (16.0 - litCount);
    if (gradient) mean = mix(open / (16.0 - litCount), lit / litCount, vertexColor.a);
    // A real coverage pattern repeats one cell away, even when several colored layers overlap.
    // A foreground edge does not. Keep its contrast and prevent unrelated texture from being softened.
    float continuity = 0.0;
    const ivec2 directions[4] = ivec2[4](ivec2(4,0), ivec2(0,4), ivec2(4,4), ivec2(4,-4));
    // On a narrow feather the adjacent cell across its width may already be solid white or open
    // background. Follow the direction of most nearly constant coverage to check the same surface.
    ivec2 along = directions[0];
    if (gradient) {
        float best = abs(alphaSlope.x);
        for (int i = 1; i < 4; i++) {
            float change = abs(dot(normalize(vec2(directions[i])), alphaSlope));
            if (change < best) { best = change; along = directions[i]; }
        }
    }
    int comparisons = gradient ? 2 : 4;
    for (int i = 0; i < comparisons; i++) {
        ivec2 offset = (gradient ? along : directions[i / 2]) * ((i % 2 == 0) ? -1 : 1);
        float neighborAlpha = vertexColor.a + dot(vec2(offset), alphaSlope);
        if (gradient && occupied(pixel, vertexColor.a) != occupied(pixel + offset, neighborAlpha)) continue;
        vec3 across = texelFetch(Sampler0, clamp(pixel + offset, ivec2(0), edge), 0).rgb - scene.rgb;
        continuity = max(continuity, dot(across, across));
    }
    vec3 span = high - low;
    float pattern = smoothstep(0.0008, 0.008, dot(difference, difference));
    float strength = pattern * (1.0 - smoothstep(0.004, 0.02 + 0.38 * dot(span, span), continuity));
    if (strength <= 0.0) discard;
    fragColor = vec4(mix(scene.rgb, mean, strength), scene.a);
}
