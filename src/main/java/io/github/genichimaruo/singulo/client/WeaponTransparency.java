package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.client.renderer.RenderPipelines;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.lwjgl.system.MemoryStack;

/** Fast/Fancy equivalent of Fabulous' depth-sorted weapon and translucent terrain layers. */
final class WeaponTransparency {
    private static final RenderPipeline COMPOSITE = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/weapon_transparency"))
            .withVertexShader(Singulo.id("core/weapon_transparency"))
            .withFragmentShader(Singulo.id("core/weapon_transparency"))
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
            .withSampler("WeaponColor").withSampler("WeaponDepth")
            .withSampler("TerrainColor").withSampler("TerrainDepth")
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withDepthStencilState(Optional.empty()).withCull(false).build();

    private static final RenderPipeline RESOLVE_WEAPONS = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/lensed_weapon_resolve"))
            .withVertexShader(Singulo.id("core/weapon_transparency"))
            .withFragmentShader(Singulo.id("core/weapon_layer_resolve"))
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
            .withSampler("WeaponColor").withSampler("WeaponDepth")
            .withDepthStencilState(new com.mojang.blaze3d.pipeline.DepthStencilState(com.mojang.blaze3d.platform.CompareOp.LESS_THAN_OR_EQUAL, true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();


    private static final RenderPipeline JET_TERRAIN = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/jet_terrain_split"))
            .withVertexShader(Singulo.id("core/weapon_transparency"))
            .withFragmentShader(Singulo.id("core/jet_terrain_split"))
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
            .withSampler("TerrainColor").withSampler("TerrainDepth").withUniform("JetTerrainData", UniformType.UNIFORM_BUFFER)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withDepthStencilState(new com.mojang.blaze3d.pipeline.DepthStencilState(com.mojang.blaze3d.platform.CompareOp.LESS_THAN_OR_EQUAL, true))
            .withCull(false).build();

    private static final RenderPipeline JET_PARTICLES = RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
            .withLocation(Singulo.id("pipeline/jet_particles"))
            .withFragmentShader(Singulo.id("core/jet_particles"))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withSampler("JetColor").withSampler("JetDepth").build();

    private static final RenderPipeline WEAPON_CLOUDS = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/weapon_clouds"))
            .withVertexShader(Singulo.id("core/weapon_transparency"))
            .withFragmentShader(Singulo.id("core/weapon_clouds"))
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
            .withSampler("WeaponColor").withSampler("WeaponDepth")
            .withSampler("BeforeClouds").withSampler("AfterClouds")
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withDepthStencilState(Optional.empty()).withCull(false).build();

    private static TextureTarget beforeClouds;
    private static TextureTarget afterClouds;
    private static boolean composited;
    private static TextureTarget weapons;
    private static TextureTarget terrain;
    private static TextureTarget lensedWeapons;
    private static RenderTarget captureTarget;

    private WeaponTransparency() {}

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(COMPOSITE);
        event.registerPipeline(WEAPON_CLOUDS);
        event.registerPipeline(RESOLVE_WEAPONS);
        event.registerPipeline(JET_PARTICLES);
        event.registerPipeline(JET_TERRAIN);
    }

    static void setParticlePipeline(RenderPass pass, RenderPipeline vanilla, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        if (weapons == null || vanilla != RenderPipelines.TRANSLUCENT_PARTICLE) {
            original.call(pass, vanilla);
            return;
        }
        original.call(pass, JET_PARTICLES);
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        pass.bindTexture("JetColor", weapons.getColorTextureView(), sampler);
        pass.bindTexture("JetDepth", weapons.getDepthTextureView(), sampler);
    }

    static void clear() {
        if (weapons != null) weapons.destroyBuffers();
        if (terrain != null) terrain.destroyBuffers();
        if (lensedWeapons != null) lensedWeapons.destroyBuffers();
        if (beforeClouds != null) beforeClouds.destroyBuffers();
        if (afterClouds != null) afterClouds.destroyBuffers();
        beforeClouds = afterClouds = null;
        composited = false;
        lensedWeapons = null;
        captureTarget = null;
        weapons = null;
        terrain = null;
    }

    static RenderTarget weaponTarget() { return weapons; }
    static RenderTarget terrainTarget() { return terrain; }

    static RenderTarget capturedLayer() { return lensedWeapons; }
    static RenderTarget captureTarget() { return captureTarget; }

    private static TextureTarget sized(TextureTarget target, RenderTarget ref, String name) {
        if (target != null && target.width == ref.width && target.height == ref.height && target.useStencil == ref.useStencil) return target;
        if (target != null) target.destroyBuffers();
        return new TextureTarget(name, ref.width, ref.height, true, ref.useStencil);
    }

    private static void seed(TextureTarget target, RenderTarget opaque) {
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(target.getColorTexture(), 0);
        target.copyDepthFrom(opaque);
    }

    static void capture(RenderTarget main, Runnable drawWeapons) {
        lensedWeapons = sized(lensedWeapons, main, "Singulo weapon lens");
        seed(lensedWeapons, main);
        captureTarget = lensedWeapons;
        try {
            drawWeapons.run();
        } finally {
            captureTarget = null;
        }
    }

    static void resolveLensed(RenderTarget destination) {
        if (lensedWeapons != null && destination != null) resolve(lensedWeapons, destination);
    }

    private static void resolve(RenderTarget source, RenderTarget destination) {
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Singulo resolve lensed weapons", destination.getColorTextureView(), OptionalInt.empty(),
                destination.getDepthTextureView(), java.util.OptionalDouble.empty())) {
            pass.setPipeline(RESOLVE_WEAPONS);
            pass.bindTexture("WeaponColor", source.getColorTextureView(), sampler);
            pass.bindTexture("WeaponDepth", source.getDepthTextureView(), sampler);
            pass.draw(0, 3);
        }
    }

    static void begin(RenderTarget main, Runnable drawWeapons, boolean lensed) {
        weapons = sized(weapons, main, "Singulo translucent weapons");
        terrain = sized(terrain, main, "Singulo translucent terrain");
        seed(weapons, main);
        seed(terrain, main);
        if (lensed) resolveLensed(weapons);
        drawWeapons.run();
    }

    static void beginJetTerrain(RenderTarget main) {
        terrain = sized(terrain, main, "Singulo translucent terrain");
        seed(terrain, main);
    }

    static void compositeJetTerrain(RenderTarget destination, float cutoff, boolean foreground) {
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        var device = RenderSystem.getDevice();
        try (var stack = MemoryStack.stackPush();
             var uniforms = device.createBuffer(() -> "Singulo translucent depth split", GpuBuffer.USAGE_UNIFORM,
                     Std140Builder.onStack(stack, 16).putVec4(cutoff, foreground ? 1F : 0F, 0F, 0F).get());
             var pass = device.createCommandEncoder().createRenderPass(
                     () -> "Singulo composite Jet Forge terrain", destination.getColorTextureView(), OptionalInt.empty(),
                     destination.getDepthTextureView(), java.util.OptionalDouble.empty())) {
            pass.setPipeline(JET_TERRAIN);
            pass.setUniform("JetTerrainData", uniforms);
            pass.bindTexture("TerrainColor", terrain.getColorTextureView(), sampler);
            pass.bindTexture("TerrainDepth", terrain.getDepthTextureView(), sampler);
            pass.draw(0, 3);
        }
    }

    static void finish(RenderTarget main) {
        // Subsequent particles and outlines use the vanilla terrain depth.
        main.copyDepthFrom(terrain);
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Singulo weapon and terrain composite", main.getColorTextureView(), OptionalInt.empty())) {
            pass.setPipeline(COMPOSITE);
            pass.bindTexture("WeaponColor", weapons.getColorTextureView(), sampler);
            pass.bindTexture("WeaponDepth", weapons.getDepthTextureView(), sampler);
            pass.bindTexture("TerrainColor", terrain.getColorTextureView(), sampler);
            pass.bindTexture("TerrainDepth", terrain.getDepthTextureView(), sampler);
            pass.draw(0, 3);
            composited = true;
        }
    }

    static void beginCloudFrame() {
        composited = false;
    }

    /** Separate Fabulous clouds already depth-sort; only repair the vanilla shared target. */
    static void aroundClouds(RenderTarget target, Runnable draw) {
        if (!composited || target != net.minecraft.client.Minecraft.getInstance().getMainRenderTarget()
                || weapons == null || weapons.width != target.width || weapons.height != target.height
                || target.getDepthTextureView() == null) {
            draw.run();
            return;
        }
        composited = false;
        beforeClouds = sized(beforeClouds, target, "Singulo weapon cloud depth (before)");
        beforeClouds.copyDepthFrom(target);
        draw.run();
        afterClouds = sized(afterClouds, target, "Singulo weapon cloud depth (after)");
        afterClouds.copyDepthFrom(target);
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Singulo depth-ordered weapons over clouds", target.getColorTextureView(), OptionalInt.empty())) {
            pass.setPipeline(WEAPON_CLOUDS);
            pass.bindTexture("WeaponColor", weapons.getColorTextureView(), sampler);
            pass.bindTexture("WeaponDepth", weapons.getDepthTextureView(), sampler);
            pass.bindTexture("BeforeClouds", beforeClouds.getDepthTextureView(), sampler);
            pass.bindTexture("AfterClouds", afterClouds.getDepthTextureView(), sampler);
            pass.draw(0, 3);
        }
    }
}
