#version 150
uniform sampler2D Sampler0;
layout(std140) uniform CameraProjectionData {
    mat4 Local;
    vec4 Params;
};
#define Projection int(Params.x)
#define Radius Params.y
in vec2 uv;
out vec4 fragColor;

vec3 direction() {
    if (Projection == 1) {
        // Equirectangular controller preview, looking along the lens axis at the center.
        const float PI = 3.14159265359;
        float longitude = (uv.x * 2.0 - 1.0) * PI;
        float latitude = uv.y * PI;
        return vec3(sin(longitude) * sin(latitude), cos(latitude), -cos(longitude) * sin(latitude));
    }
    // Inverse stereographic projection, with the upper hemisphere on the left.
    vec2 p = (vec2(fract(uv.x * 2.0), uv.y) - 0.5) / Radius;
    float h = max(0.0, 1.0 - dot(p, p));
    return normalize(vec3(2.0 * p.x, uv.x < 0.5 ? h : -h, 2.0 * p.y));
}

void main() {
    // Monitor output uses a top-left origin and opaque alpha, like the CPU fallback.
    if (Projection == 2) {
        fragColor = vec4(texture(Sampler0, vec2(uv.x, 1.0 - uv.y)).rgb, 1.0);
        return;
    }
    // One face of the panorama, copied as it is into its tile of the atlas.
    if (Projection == 3) {
        fragColor = texelFetch(Sampler0, ivec2(gl_FragCoord.xy) - ivec2(Params.zw), 0);
        return;
    }
    vec3 ray = mat3(Local) * direction();
    if (-ray.z < -0.3420201433) { // cos(110 degrees)
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    // CameraProjection.FACES in a 3 by 2 atlas. Rotate into the dominant face's local frame.
    ivec2 tile;
    vec3 f;
    if (-ray.z >= max(abs(ray.x), abs(ray.y))) {
        tile = ivec2(0, 0);
        f = ray;
    } else if (abs(ray.x) >= abs(ray.y)) {
        tile = ivec2(ray.x > 0.0 ? 1 : 2, 0);
        f = vec3(sign(ray.x) * ray.z, ray.y, -abs(ray.x));
    } else {
        tile = ivec2(ray.y > 0.0 ? 0 : 1, 1);
        f = vec3(ray.x, sign(ray.y) * ray.z, -abs(ray.y));
    }
    int size = textureSize(Sampler0, 0).y / 2;
    ivec2 pixel = clamp(ivec2((0.5 - 0.5 * f.xy / f.z) * float(size)), ivec2(0), ivec2(size - 1));
    fragColor = vec4(texelFetch(Sampler0, tile * size + pixel, 0).rgb, 1.0);
}
