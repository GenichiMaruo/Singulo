package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.client.renderer.RenderPipelines;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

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

    private static final RenderPipeline JET_PARTICLES = RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
            .withLocation(Singulo.id("pipeline/jet_particles"))
            .withFragmentShader(Singulo.id("core/jet_particles"))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withSampler("JetColor").withSampler("JetDepth").build();

    private static TextureTarget weapons;
    private static TextureTarget terrain;
    private static TextureTarget lensedWeapons;
    private static RenderTarget captureTarget;

    private WeaponTransparency() {}

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(COMPOSITE);
        event.registerPipeline(RESOLVE_WEAPONS);
        event.registerPipeline(JET_PARTICLES);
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

    static void capture(RenderTarget main, RenderTarget itemLayer, Runnable drawWeapons) {
        lensedWeapons = sized(lensedWeapons, main, "Singulo weapon lens");
        seed(lensedWeapons, main);
        if (itemLayer == null) {
            captureTarget = lensedWeapons;
        } else {
            weapons = sized(weapons, itemLayer, "Singulo translucent weapons");
            seed(weapons, itemLayer);
            captureTarget = weapons;
        }
        try {
            drawWeapons.run();
        } finally {
            captureTarget = null;
        }
        if (itemLayer != null) resolve(weapons, lensedWeapons);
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
        }
    }
}
