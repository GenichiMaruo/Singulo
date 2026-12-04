package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import net.caffeinemc.mods.sodium.client.gl.shader.GlProgram;
import net.caffeinemc.mods.sodium.client.gl.shader.GlShader;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderLoader;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderParser;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderType;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ChunkFogMode;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ChunkShaderOptions;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ChunkShaderTextureSlot;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.DefaultShaderInterface;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.impl.CompactChunkVertex;
import net.caffeinemc.mods.sodium.client.render.helper.ColorHelper;
import org.lwjgl.system.MemoryUtil;

/** Exercises the real mixed-in Sodium encoder and model-light merger, not a duplicate codec. */
public final class SodiumNoonReviewHarness {
    public static void verifyEmissive(io.github.genichimaruo.singulo.ruin.lab.RayleighSky.LightSnapshot sunlight) {
        var pos = new net.minecraft.core.BlockPos(10, 241, 10);
        if (!sunlight.near(pos) || sunlight.light(pos.getX(), pos.getY(), pos.getZ()) != 0) {
            throw new AssertionError("Emissive test must be near a panel but outside its sunlight field: near=" + sunlight.near(pos)
                    + " light=" + sunlight.light(pos.getX(), pos.getY(), pos.getZ())
                    + " roomLight=" + sunlight.light(3,241,3)
                    + " aboveProbe=" + net.minecraft.client.Minecraft.getInstance().level.getBlockState(pos.atY(246)));
        }
        var view = (net.minecraft.client.renderer.block.BlockAndTintGetter) java.lang.reflect.Proxy.newProxyInstance(
                SodiumNoonReviewHarness.class.getClassLoader(),
                new Class<?>[] {net.minecraft.client.renderer.block.BlockAndTintGetter.class, SodiumRayleighView.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "singulo$sunlight" -> sunlight;
                    case "singulo$lightEpoch" -> 1L;
                    case "getShade" -> 1F;
                    case "cardinalLighting" -> new net.minecraft.world.level.CardinalLighting(1, 1, 1, 1, 1, 1);
                    default -> throw new AssertionError("Unexpected live view access: " + method.getName());
                });
        for (boolean selfEmissive : new boolean[] {false, true}) {
            var cache = new net.caffeinemc.mods.sodium.client.model.light.data.LightDataAccess() {
                { level = view; }
                @Override public int get(int x, int y, int z) {
                    return packAO(1) | packEM(selfEmissive || !pos.equals(new net.minecraft.core.BlockPos(x, y, z)));
                }
            };
            var original = new net.caffeinemc.mods.sodium.client.model.light.smooth.SmoothLightPipeline(cache);
            var pipeline = new SodiumRayleighPipeline(cache, net.caffeinemc.mods.sodium.client.model.light.LightMode.SMOOTH, original);
            var quad = new net.caffeinemc.mods.sodium.client.model.quad.ModelQuad();
            quad.setFlags(net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFlags.IS_ALIGNED);
            var expected = new net.caffeinemc.mods.sodium.client.model.light.data.QuadLightData();
            var actual = new net.caffeinemc.mods.sodium.client.model.light.data.QuadLightData();
            original.calculate(quad, pos, expected, null, net.minecraft.core.Direction.UP, true, false);
            pipeline.calculate(quad, pos, actual, null, net.minecraft.core.Direction.UP, true, false);
            for (int i = 0; i < 4; i++) {
                if (actual.lm[i] != expected.lm[i]) throw new AssertionError("Emissive geometry invented sunlight or changed native lighting");
            }
        }
        Singulo.LOGGER.info("SINGULO_SODIUM_NOON_EMISSIVE_COMPLETE");
    }

    private static final String TERRAIN_VERTEX = "blocks/block_layer_opaque.vsh";

    private static String originalVertexSource() throws IOException {
        try (var file = ShaderLoader.class.getResourceAsStream("/assets/sodium/shaders/" + TERRAIN_VERTEX)) {
            if (file == null) throw new AssertionError("Missing Sodium terrain vertex shader");
            return new String(file.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void verifyShader() throws IOException {
        String original = originalVertexSource();
        String patched = SodiumLightmapShader.patch(original);
        if (original.equals(patched) || !patched.equals(ShaderLoader.getShaderSource(ResourceLocation.fromNamespaceAndPath("sodium", TERRAIN_VERTEX)))) {
            throw new AssertionError("The installed Sodium shader did not receive the lightmap adapter");
        }

        String call = "texture(u_LightTex, _vert_tex_light_coord)";
        String tinted = "tint * texture( /* coordinates */ u_LightTex,\n\t_vert_tex_light_coord )";
        String macro = "#define GENERATED_COLOR_TABLE " + "0,".repeat(8192) + "0";
        String reformatted = original.replace(call, tinted).replace("#import <sodium:include/chunk_vertex.glsl>",
                "  #import   <sodium:include/chunk_vertex.glsl>  // vertex layout").replace("\n", "\r\n")
                + "\n" + macro + "\n// " + call + "\n/* " + call + " */";
        String adapted = SodiumLightmapShader.patch(reformatted);
        if (!adapted.contains(tinted.replace("texture(", "singulo_sample_chunk_light(").replace("\n", "\r\n"))
                || !adapted.endsWith(macro + "\n// " + call + "\n/* " + call + " */")) {
            throw new AssertionError("Reformatting or external tint changed the lightmap adapter");
        }
        for (String custom : new String[] {original.replace(call, call + " * " + call),
                original.replace(call, call + " + texelFetch(u_LightTex, customUV, 0)"),
                original + "\n#define EXTRA_LIGHTMAP u_LightTex\n",
                original.replace(call, "texture(u_LightTex, customUV)"), original.replace("chunk_vertex.glsl", "other_vertex.glsl")}) {
            if (!SodiumLightmapShader.patch(custom).equals(custom)) throw new AssertionError("Modified an unknown shader layout");
        }
        Singulo.LOGGER.info("SINGULO_SODIUM_LIGHTMAP_SHADER_COMPLETE");
    }

    private static GlProgram<DefaultShaderInterface> linkTerrain(String vertexSource, GlShader fragment, ChunkShaderOptions options) {
        var id = ResourceLocation.fromNamespaceAndPath("singulo", "review_terrain");
        var vertex = new GlShader(ShaderType.VERTEX, id, ShaderParser.parseShader(vertexSource, options.constants()));
        try {
            return GlProgram.builder(id).attachShader(vertex).attachShader(fragment)
                    .link(context -> new DefaultShaderInterface(context, options));
        } finally {
            vertex.delete();
        }
    }

    private static int boundLightmap(GlProgram<DefaultShaderInterface> program, int requested) {
        RenderSystem.setShaderTexture(2, requested);
        program.bind();
        program.getInterface().setupState();
        GlStateManager._activeTexture(GL32C.GL_TEXTURE0 + ChunkShaderTextureSlot.LIGHT.ordinal());
        return GL32C.glGetInteger(GL32C.GL_TEXTURE_BINDING_2D);
    }

    private static int[] readBoundLightmap(int height) {
        if (GL32C.glGetTexLevelParameteri(GL32C.GL_TEXTURE_2D, 0, GL32C.GL_TEXTURE_WIDTH) != 16
                || GL32C.glGetTexLevelParameteri(GL32C.GL_TEXTURE_2D, 0, GL32C.GL_TEXTURE_HEIGHT) != height) {
            throw new AssertionError("Expected a 16x" + height + " Sodium lightmap");
        }
        int[] pixels = new int[16 * height];
        GL32C.glGetTexImage(GL32C.GL_TEXTURE_2D, 0, GL32C.GL_RGBA, GL32C.GL_UNSIGNED_BYTE, pixels);
        return pixels;
    }

    public static void verifyUnpoweredTexture(NativeImage source) throws ReflectiveOperationException {
        var field = LightTexture.class.getDeclaredField("lightTexture");
        field.setAccessible(true);
        var texture = (DynamicTexture) field.get(Minecraft.getInstance().gameRenderer.lightTexture());
        int previous = GL32C.glGetInteger(GL32C.GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._bindTexture(texture.getId());
            int[] pixels = readBoundLightmap(512);
            for (int y = 0; y < 512; y++) for (int x = 0; x < 16; x++) {
                if (pixels[y * 16 + x] != source.getPixelRGBA(x, y)) {
                    throw new AssertionError("Power-off terrain lightmap differs on the GPU at " + x + "," + y);
                }
            }
            Singulo.LOGGER.info("SINGULO_SODIUM_UNPOWERED_LIGHTMAP_COMPLETE 8192 sky0={} sky15={} noon15={}",
                    Integer.toHexString(pixels[0]), Integer.toHexString(pixels[15 * 16]), Integer.toHexString(pixels[271 * 16]));
        } finally {
            GlStateManager._bindTexture(previous);
        }
    }

    public static void verifyLightmapBinding() throws IOException {
        String original = originalVertexSource();
        String patched = ShaderLoader.getShaderSource(ResourceLocation.fromNamespaceAndPath("sodium", TERRAIN_VERTEX));
        int activeUnit = GL32C.glGetInteger(GL32C.GL_ACTIVE_TEXTURE);
        int currentProgram = GL32C.glGetInteger(GL32C.GL_CURRENT_PROGRAM);
        int shaderLight = RenderSystem.getShaderTexture(2);
        int[] bindings = new int[3];
        for (int unit = 0; unit < bindings.length; unit++) {
            GlStateManager._activeTexture(GL32C.GL_TEXTURE0 + unit);
            bindings[unit] = GL32C.glGetInteger(GL32C.GL_TEXTURE_BINDING_2D);
        }
        var options = new ChunkShaderOptions(ChunkFogMode.SMOOTH, DefaultTerrainRenderPasses.SOLID, new CompactChunkVertex());
        var fragmentId = ResourceLocation.fromNamespaceAndPath("sodium", "blocks/block_layer_opaque.fsh");
        GlShader fragment = null;
        GlProgram<DefaultShaderInterface> vanilla = null, expanded = null;
        try (var foreign = new DynamicTexture(16, 16, false)) {
            fragment = ShaderLoader.loadShader(ShaderType.FRAGMENT, fragmentId, options.constants());
            vanilla = linkTerrain(original, fragment, options);
            expanded = linkTerrain(patched, fragment, options);
            int location = GL32C.glGetUniformLocation(expanded.handle(), SodiumLightmapShader.HEIGHT_UNIFORM);
            if (location < 0 || GL32C.glGetUniformi(expanded.handle(), location) != 512) {
                throw new AssertionError("The linked Sodium shader is missing its expanded-lightmap height");
            }
            Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
            int world = RenderSystem.getShaderTexture(2);

            if (boundLightmap(expanded, world) != world) throw new AssertionError("Patched Sodium terrain lost the expanded world lightmap");
            int[] worldPixels = readBoundLightmap(512);
            if (boundLightmap(vanilla, world) == world) throw new AssertionError("Unpatched Sodium terrain retained the expanded lightmap");
            int[] natural = readBoundLightmap(16);
            if (!Arrays.equals(worldPixels, 0, natural.length, natural, 0, natural.length)) {
                throw new AssertionError("Unpatched Sodium terrain lightmap differs from the world's 256 natural light colors");
            }
            for (var program : java.util.List.of(vanilla, expanded)) {
                if (boundLightmap(program, foreign.getId()) != foreign.getId()) throw new AssertionError("Replaced a foreign lightmap");
            }
        } finally {
            GL32C.glUseProgram(currentProgram);
            if (expanded != null) expanded.delete();
            if (vanilla != null) vanilla.delete();
            if (fragment != null) fragment.delete();
            RenderSystem.setShaderTexture(2, shaderLight);
            for (int unit = 0; unit < bindings.length; unit++) {
                GlStateManager._activeTexture(GL32C.GL_TEXTURE0 + unit);
                GlStateManager._bindTexture(bindings[unit]);
            }
            GlStateManager._activeTexture(activeUnit);
        }
        Singulo.LOGGER.info("SINGULO_SODIUM_LIGHTMAP_BIND_COMPLETE 256");
    }

    public static void verify() throws IOException {
        verifyShader();
        var vertices = ChunkVertexEncoder.Vertex.uninitializedQuad();
        var encoder = new CompactChunkVertex().getEncoder();
        long ptr = MemoryUtil.nmemAlloc(80);
        try {
            for (int i = 0; i < 4; i++) {
                vertices[i].x = 1 + i;
                vertices[i].y = 2 + i;
                vertices[i].z = 3 + i;
                vertices[i].ao = 1;
                vertices[i].color = -1;
            }
            long[] base = new long[4];
            for (var vertex : vertices) vertex.light = 0x00A00070;
            encoder.write(ptr, 5, vertices, 173);
            for (int i = 0; i < 4; i++) base[i] = MemoryUtil.memGetLong(ptr + i * 20L);
            for (int sun = 0; sun <= 240; sun++) {
                for (var vertex : vertices) vertex.light = ColorHelper.maxBrightness(0x00C00030, (sun << 24) | 0x00A00070);
                encoder.write(ptr, 5, vertices, 173);
                for (int i = 0; i < 4; i++) {
                    long at = ptr + i * 20L;
                    int hi = MemoryUtil.memGetInt(at), lo = MemoryUtil.memGetInt(at + 4), data = MemoryUtil.memGetInt(at + 16);
                    int decoded = (hi >>> 30) | (lo >>> 30) << 2 | ((data >>> 20) & 15) << 4;
                    if (decoded != sun || (hi & 0x3FFFFFFF) != ((int) base[i] & 0x3FFFFFFF)
                            || (lo & 0x3FFFFFFF) != ((int) (base[i] >>> 32) & 0x3FFFFFFF)
                            // Sodium 0.9.2 encodes native light at texel centers: clamp(raw + 8, 8, 248).
                            // Raw max sky C0 / block70 therefore becomes C8 /78, not the old C0 /70.
                            || (data & 0xFF0FFFFF) != 0xAD05C878) {
                        throw new AssertionError("Sodium noon vertex roundtrip/preservation failed at " + sun + " vertex=" + i
                                + " decoded=" + decoded + " data=" + Integer.toHexString(data)
                                + " hi=" + Integer.toHexString(hi) + " lo=" + Integer.toHexString(lo));
                    }
                }
            }
        } finally { MemoryUtil.nmemFree(ptr); }
        Singulo.LOGGER.info("SINGULO_SODIUM_NOON_VERTEX_COMPLETE 241");
    }
}
