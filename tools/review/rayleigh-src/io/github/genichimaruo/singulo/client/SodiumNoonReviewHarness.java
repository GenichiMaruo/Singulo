package io.github.genichimaruo.singulo.client;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderLoader;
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
        if (original.equals(patched) || !patched.equals(ShaderLoader.getShaderSource(Identifier.fromNamespaceAndPath("sodium", TERRAIN_VERTEX)))) {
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

    public static void verifyLightmapSelection(NativeImage reference) {
        var expanded = Minecraft.getInstance().gameRenderer.levelLightmap();
        var natural = RayleighLightmapBanks.naturalView(expanded);
        if (expanded == natural || expanded.texture().getWidth(0) != 16 || expanded.texture().getHeight(0) != 512
                || natural.texture().getWidth(0) != 16 || natural.texture().getHeight(0) != 16) {
            throw new AssertionError("Missing expanded and natural GPU lightmaps");
        }
        try (var original = ReviewLightmap.read(natural); var full = ReviewLightmap.read(expanded)) {
            for (int y = 0; y < 512; y++) for (int x = 0; x < 16; x++) {
                if (full.getPixel(x, y) != reference.getPixel(x, y)
                        || y < 16 && original.getPixel(x, y) != reference.getPixel(x, y)) {
                    throw new AssertionError("Sodium lightmap selection did not preserve GPU texels at " + x + "," + y);
                }
            }
        }
        var device = RenderSystem.getDevice();
        try (var foreign = device.createTexture("Sodium review foreign lightmap", 13,
                    com.mojang.blaze3d.textures.TextureFormat.RGBA8, 16, 16, 1, 1);
             var view = device.createTextureView(foreign)) {
            if (RayleighLightmapBanks.naturalView(view) != view) throw new AssertionError("Replaced a foreign lightmap");
        }
        Singulo.LOGGER.info("SINGULO_SODIUM_LIGHTMAP_SELECTION_COMPLETE 8192 256");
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
