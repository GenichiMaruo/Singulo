package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.gl.shader.ShaderLoader", remap = false)
public abstract class SodiumRayleighShaderMixin {
    // A shader-source cache can return early, before an injection at the original return.
    // Wrap the whole lookup so both raw and cached sources receive the same adaptation.
    @WrapMethod(method = "getShaderSource", require = 0)
    private static String singulo$sampleNoon(ResourceLocation name, Operation<String> original) {
        String shader = original.call(name);
        if (!name.getNamespace().equals("sodium")) return shader;
        if (name.getPath().equals("include/chunk_vertex.glsl")) {
            shader = shader.replace("in uint a_LightCoord;", "in uvec2 a_LightCoord;")
                    .replace("(a_LightCoord &", "(a_LightCoord.x &")
                    .replace("(a_LightCoord >>", "(a_LightCoord.x >>");
            return shader;
        } else if (name.getPath().equals("blocks/block_layer_opaque.vsh")) {
            String sample = "v_Color = _vert_color * _sample_lightmap(u_LightTex, _vert_tex_light_coord);";
            String replacement = """
                    float singuloHeight = float(textureSize(u_LightTex, 0).y);
                    uint singuloSun;
                    #ifdef USE_VERTEX_COMPRESSION
                    singuloSun = uint(_vert_tex_light_coord.y) >> 8u;
                    #else
                    singuloSun = a_LightCoord.y;
                    #endif
                    ivec2 singuloNatural = ivec2(_vert_tex_light_coord.x, _vert_tex_light_coord.y & 255);
                    vec2 singuloUv = clamp(vec2(singuloNatural) / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0));
                    vec4 singuloLight = texture(u_LightTex, singuloUv * vec2(1.0, 16.0 / singuloHeight));
                    if (singuloSun != 0u) {
                        vec4 noon = texture(u_LightTex, vec2(singuloUv.x,
                            (256.0 + clamp(float(singuloSun) / 16.0, 0.5, 15.5)) / singuloHeight));
                        singuloLight = max(singuloLight, noon);
                    }
                    v_Color = _vert_color * singuloLight;
                    """;
            return shader.replace(sample, replacement);
        }
        return shader;
    }
}
