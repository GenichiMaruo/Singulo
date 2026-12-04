package io.github.genichimaruo.singulo.client;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adapts Sodium's compact terrain light sample, leaving other mods' color calculations in place. */
public final class SodiumLightmapShader {
    public static final String HEIGHT_UNIFORM = "singulo_RayleighLightmapHeight";
    private static final String NAME = "singulo_sample_chunk_light";
    private static final Pattern COMMENTS = Pattern.compile("//[^\\r\\n]*|/\\*(?s:.*?)\\*/");
    private static final Pattern VERTEX_IMPORT = Pattern.compile("(?m)^\\h*#\\h*import\\h+<sodium:include/chunk_vertex\\.glsl>\\h*$");
    private static final Pattern DIRECTIVES = Pattern.compile("(?m)^\\h*#(?:\\\\\\R|[^\\r\\n])*+");
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void\\s*)?\\)\\s*\\{");
    private static final Pattern LIGHTMAP = Pattern.compile("\\bu_LightTex\\b");
    private static final Pattern UNIFORM = Pattern.compile("\\buniform\\s+sampler2D\\s+u_LightTex\\s*;");
    private static final Pattern SAMPLE = Pattern.compile("\\btexture\\s*\\(\\s*u_LightTex\\s*,\\s*_vert_tex_light_coord\\s*\\)");
    private static final String FUNCTION = """
            uniform int %s = 512;
            vec4 singulo_sample_chunk_light(sampler2D lightMap, vec2 uv) {
                ivec2 size = textureSize(lightMap, 0);
                if (size.x != 16 || size.y != %s) return texture(lightMap, uv);
                float height = float(size.y);
                vec4 naturalLight = texture(lightMap, uv * vec2(1.0, 16.0 / height));
                uint sun = (a_Position.x >> 30u) | ((a_Position.y >> 30u) << 2u) | ((a_LightAndData.z >> 4u) << 4u);
                if (sun == 0u) return naturalLight;
                vec2 noonUV = vec2(uv.x, (256.0 + clamp(float(sun) / 16.0 + 0.5, 0.5, 15.5)) / height);
                return max(naturalLight, texture(lightMap, noonUV));
            }
            """.formatted(HEIGHT_UNIFORM, HEIGHT_UNIFORM);

    private SodiumLightmapShader() {}

    /** Returns the original source if its vertex layout or lightmap sampling cannot be identified uniquely. */
    public static String patch(String source) {
        StringBuilder code = new StringBuilder(source);
        mask(code, COMMENTS);
        Matcher vertex = VERTEX_IMPORT.matcher(code);
        if (!vertex.find() || code.indexOf(NAME) >= 0 || code.indexOf(HEIGHT_UNIFORM) >= 0) return source;
        int vertexEnd = vertex.end();
        if (vertex.find()) return source;
        // An alias in a macro, texelFetch, or another helper may still expect ordinary 16×16 coordinates.
        if (LIGHTMAP.matcher(code).results().limit(3).count() != 2) return source;

        mask(code, DIRECTIVES);
        if (!UNIFORM.matcher(code).find()) return source;
        Matcher main = MAIN.matcher(code);
        if (!main.find() || main.start() < vertexEnd) return source;
        int insert = main.start();
        int body = main.end();
        if (main.find()) return source;

        Matcher sample = SAMPLE.matcher(code);
        if (!sample.find() || sample.start() < body) return source;
        int call = sample.start();

        return new StringBuilder(source).replace(call, call + "texture".length(), NAME)
                .insert(insert, "\n" + FUNCTION).toString();
    }

    /** Keep offsets and line breaks so the edits apply to the original, including any comments. */
    private static void mask(StringBuilder code, Pattern ignored) {
        Matcher matches = ignored.matcher(code);
        while (matches.find()) {
            for (int i = matches.start(); i < matches.end(); i++) {
                char c = code.charAt(i);
                if (c != '\r' && c != '\n') code.setCharAt(i, ' ');
            }
        }
    }
}
