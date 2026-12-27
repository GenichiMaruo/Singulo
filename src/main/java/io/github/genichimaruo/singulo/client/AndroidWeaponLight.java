package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.RenderPipelines;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import io.github.genichimaruo.singulo.Singulo;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.jspecify.annotations.Nullable;

/** Translucent weapon surfaces, drawn after opaque entities and block entities. */
public final class AndroidWeaponLight {
    private AndroidWeaponLight() {}
    private static final OutputTarget LAYER = new OutputTarget("singulo_weapon", () -> {
        RenderTarget capture = WeaponTransparency.captureTarget();
        return capture != null ? capture : Minecraft.useShaderTransparency()
                ? Minecraft.getInstance().levelRenderer.getItemEntityTarget() : WeaponTransparency.weaponTarget();
    });
    private static final RenderPipeline BLADE_PIPELINE = blade(false);
    private static final RenderPipeline LAYER_BLADE_PIPELINE = blade(true);
    private static final RenderPipeline DEPTH_GLOW_PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withLocation(Singulo.id("pipeline/fabulous_weapon_glow"))
            .withVertexShader("core/rendertype_lightning")
            .withFragmentShader(Singulo.id("core/fabulous_weapon_glow"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
            .withColorTargetState(new ColorTargetState(new BlendFunction(
                    SourceFactor.ONE, DestFactor.ONE, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA)))
            .withDepthStencilState(DepthStencilState.DEFAULT)
            .withCull(false).build();

    static void register(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(BLADE_PIPELINE);
        event.registerPipeline(LAYER_BLADE_PIPELINE);
        event.registerPipeline(DEPTH_GLOW_PIPELINE);
    }

    private static RenderPipeline blade(boolean depthWrite) {
        return RenderPipeline.builder(RenderPipelines.ENTITY_EMISSIVE_SNIPPET)
                .withLocation(Singulo.id(depthWrite ? "pipeline/weapon_blade_layer" : "pipeline/weapon_blade"))
                .withSampler("Sampler1").withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, depthWrite))
                .withCull(false).build();
    }
    private static final RenderType BLADE = material("blade", true, false);
    private static final RenderType CORE = material("core", false, false);
    private static final RenderType GLOW = material("glow", false, false);
    private static final RenderType LAYER_BLADE = material("blade", true, true);
    private static final RenderType LAYER_CORE = material("core", false, true);
    private static final RenderType LAYER_GLOW = material("glow", false, true);
    private static final RenderType FABULOUS_GLOW = RenderType.create("singulo_fabulous_weapon_glow",
            RenderSetup.builder(DEPTH_GLOW_PIPELINE).setOutputTarget(LAYER).sortOnUpload().bufferSize(1536).createRenderSetup());
    /** Draw order within the weapon batch; effects choose a role, not a render target. */
    enum Layer {
        SURFACE, CORE, GLOW;

        private RenderType base() {
            return switch (this) {
                case SURFACE -> AndroidWeaponLight.BLADE;
                case CORE -> AndroidWeaponLight.CORE;
                case GLOW -> AndroidWeaponLight.GLOW;
            };
        }

        private RenderType layered(boolean fabulous) {
            return switch (this) {
                case SURFACE -> LAYER_BLADE;
                case CORE -> LAYER_CORE;
                case GLOW -> fabulous ? FABULOUS_GLOW : LAYER_GLOW;
            };
        }
    }

    private static final Layer[] DRAW_ORDER = Layer.values();

    static VertexConsumer buffer(MultiBufferSource buffers, Layer layer) {
        return buffers.getBuffer(layer.base());
    }

    // The 26.1 feature dispatcher submits vanilla eyes with translucent features, after the early lens.
    // Keep Android body emissive overlays with their opaque body instead of painting their old screen positions later.
    private static final java.util.Map<RenderType, MultiBufferSource.BufferSource> BODY_LIGHTS = new LinkedHashMap<>();

    private static final RenderType BODY_LIGHTNING = EffectRenderTypes.color(
            "singulo_android_equipment_light", "add", false, false, true, OutputTarget.MAIN_TARGET);

    static VertexConsumer bodyLightning(MultiBufferSource buffers) {
        return bodyLight(buffers, RenderTypes.lightning(), BODY_LIGHTNING);
    }

    private static final RenderType MOUNTED_GLOW = RenderType.create("singulo_android_mounted_glow",
            RenderSetup.builder(DEPTH_GLOW_PIPELINE).setOutputTarget(OutputTarget.MAIN_TARGET)
                    .sortOnUpload().bufferSize(1536).createRenderSetup());

    static VertexConsumer mountedGlow(MultiBufferSource buffers) {
        // Unlike a skin decal, a mounted lamp can extend past the casing silhouette.
        // Nonzero emission needs a depth value so a distortion behind the lamp cannot bend it.
        return bodyLight(buffers, GLOW, MOUNTED_GLOW);
    }

    static VertexConsumer bodyLight(MultiBufferSource buffers, RenderType type) {
        return bodyLight(buffers, type, type);
    }

    private static VertexConsumer bodyLight(MultiBufferSource buffers, RenderType fallback, RenderType type) {
        if (!GlowDepth.inWorld() || AndroidRenderer.inGui || GravitationalLensing.shaderPackInUse()) {
            return buffers.getBuffer(fallback);
        }
        var source = BODY_LIGHTS.computeIfAbsent(type, key -> MultiBufferSource.immediateWithBuffers(
                new LinkedHashMap<>(java.util.Map.of(key, new ByteBufferBuilder(1536))), new ByteBufferBuilder(256)));
        return GlowDepth.route(buffers, source, type);
    }

    static void flushBodyLights(org.joml.Matrix4fc view) {
        if (BODY_LIGHTS.isEmpty()) return;
        var stack = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        stack.pushMatrix();
        try {
            stack.set(view);
            BODY_LIGHTS.values().forEach(MultiBufferSource.BufferSource::endBatch);
        } finally {
            stack.popMatrix();
        }
    }

    private static final MultiBufferSource.BufferSource BATCH = weaponBuffers();
    private static boolean queued;
    private static boolean weaponsQueued;
    private static boolean lensPending;
    private static boolean lensedForTerrain;
    private static boolean lensedForFabulous;
    private static boolean drawingTerrain;
    private static boolean queuedJets, jetsForParticles;
    private static final org.joml.Matrix4f terrainView = new org.joml.Matrix4f();

    private static MultiBufferSource.BufferSource weaponBuffers() {
        var layers = new LinkedHashMap<RenderType, ByteBufferBuilder>();
        // Finish the textured surface and white core before blending the wider colored glow.
        for (Layer role : DRAW_ORDER) layers.put(role.layered(false), new ByteBufferBuilder(1536));
        layers.put(NineTailsLight.LAYER_PLASMA, new ByteBufferBuilder(4096));
        layers.put(NineTailsLight.PLASMA_DEPTH, new ByteBufferBuilder(4096));
        layers.put(JetForgeRenderTypes.LAYER_FLOW, new ByteBufferBuilder(16384));
        layers.put(NineTailsLight.LAYER_STREAM, new ByteBufferBuilder(4096));
        layers.put(FABULOUS_GLOW, new ByteBufferBuilder(1536));
        return MultiBufferSource.immediateWithBuffers(layers, new ByteBufferBuilder(256));
    }

    private static RenderType material(String name, boolean textured, boolean layered) {
        String id = "singulo_weapon_" + name + (layered ? "_layered" : "");
        OutputTarget target = layered ? LAYER : OutputTarget.MAIN_TARGET;
        if (!textured) return EffectRenderTypes.color(id, "add", layered, false, true, target);
        return RenderType.create(id, RenderSetup.builder(layered ? LAYER_BLADE_PIPELINE : BLADE_PIPELINE)
                .setOutputTarget(target).withTexture("Sampler0", AndroidRenderer.Variant.BLADE.texture)
                .useOverlay().sortOnUpload().bufferSize(1536).createRenderSetup());
    }

    private static boolean worldLayerActive() {
        // Fast/Fancy batches are drawn only from the terrain wrap.
        return GlowDepth.inWorld() && !AndroidRenderer.inGui && !GravitationalLensing.shaderPackInUse()
                && (Minecraft.useShaderTransparency() || WeaponTerrainHook.active());
    }

    /** Android equipment drawn with vanilla lightning outside the layered world pass. */
    static VertexConsumer lightning(MultiBufferSource buffers, Layer layer) {
        return worldLayerActive() ? buffer(buffers, layer) : buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.lightning());
    }

    static MultiBufferSource worldBuffers(MultiBufferSource original) {
        if (!GlowDepth.inWorld() || AndroidRenderer.inGui || GravitationalLensing.shaderPackInUse()
                // Fast/Fancy batches are drawn only from the terrain wrap; without it, keep vanilla buffers.
                || !Minecraft.useShaderTransparency() && !WeaponTerrainHook.active()) return original;
        return type -> {
            if (type == NineTailsLight.RAY_PLASMA) {
                return VertexMultiConsumer.create(
                        GlowDepth.route(original, BATCH, NineTailsLight.LAYER_PLASMA),
                        GlowDepth.route(original, BATCH, NineTailsLight.PLASMA_DEPTH));
            }
            if (type == JetForgeRenderTypes.FLOW) {
                return GlowDepth.route(original, BATCH, JetForgeRenderTypes.LAYER_FLOW);
            }
            if (type == NineTailsLight.RAY_STREAM) {
                return GlowDepth.route(original, BATCH, NineTailsLight.LAYER_STREAM);
            }
            for (Layer role : DRAW_ORDER) {
                if (type != role.base()) continue;
                return GlowDepth.route(original, BATCH, role.layered(Minecraft.useShaderTransparency()));
            }
            return original.getBuffer(type);
        };
    }

    static void noteDeferred(MultiBufferSource.BufferSource source, RenderType actual) {
        if (source != BATCH) return;
        queued = true;
        if (actual == NineTailsLight.LAYER_PLASMA && !Minecraft.useShaderTransparency()) queuedJets = true;
        for (Layer layer : DRAW_ORDER) if (actual == layer.layered(Minecraft.useShaderTransparency())) weaponsQueued = true;
    }

    /** アンドロイドの武器の光なら、画面のどこにあるか（{@link WeaponArea}）を頂点から集める。 */
    static VertexConsumer track(MultiBufferSource.BufferSource source, RenderType actual, VertexConsumer output) {
        if (source != BATCH) return output;
        for (Layer layer : DRAW_ORDER) {
            if (actual == layer.layered(Minecraft.useShaderTransparency())) return new WeaponArea.Tracker(output, WeaponArea.box());
        }
        return output;
    }

    private static void flush(org.joml.Matrix4fc view) {
        var stack = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        stack.pushMatrix();
        try {
            stack.set(view);
            BATCH.endBatch();
        } finally {
            stack.popMatrix();
        }
    }

    static void afterBlockEntities(org.joml.Matrix4fc view) {
        terrainView.set(view);
        if (lensedForFabulous) {
            lensedForFabulous = false;
            // The 26.1 framegraph seeds the item target from main depth AFTER the early lens.
            // Resolve once that copy has completed so the stock Fabulous compositor sees weapon depth.
            WeaponTransparency.resolveLensed(Minecraft.getInstance().levelRenderer.getItemEntityTarget());
        }
        if (queued && Minecraft.useShaderTransparency()) {
            queued = false;
            weaponsQueued = false;
            flush(view);
        }
    }

    static boolean canPrepareLensing() {
        return weaponsQueued && (Minecraft.useShaderTransparency() || WeaponTerrainHook.active());
    }

    /** Only android surfaces enter the lens. The forge and Nine Tails keep their own composition order. */
    static void prepareLensing(RenderTarget main, org.joml.Matrix4fc view) {
        boolean fabulous = Minecraft.useShaderTransparency();
        RenderTarget itemLayer = fabulous ? Minecraft.getInstance().levelRenderer.getItemEntityTarget() : null;
        if (fabulous && itemLayer == null) return;
        var stack = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        stack.pushMatrix();
        try {
            stack.set(view);
            WeaponTransparency.capture(main, () -> {
                for (Layer role : DRAW_ORDER) BATCH.endBatch(role.layered(fabulous));
            });
            terrainView.set(view);
            weaponsQueued = false;
            lensPending = true;
        } finally {
            stack.popMatrix();
        }
    }

    @Nullable
    static RenderTarget lensTarget() {
        return lensPending ? WeaponTransparency.capturedLayer() : null;
    }

    static void finishLensing() {
        if (!lensPending) return;
        lensPending = false;
        if (Minecraft.useShaderTransparency()) {
            lensedForFabulous = true;
        } else {
            lensedForTerrain = true;
        }
    }

    public static boolean beginTerrain() {
        if (!queued || Minecraft.useShaderTransparency()) return false;
        queued = false;
        WeaponTransparency.begin(Minecraft.getInstance().getMainRenderTarget(), () -> flush(terrainView), lensedForTerrain);
        lensedForTerrain = false;
        weaponsQueued = false;
        drawingTerrain = true;
        return true;
    }

    /** レンズを掛け終えた画面に、武器の光（あれば）と、残りの透ける地形 rest を重ねる（{@link GravitationalLensing}）。 */
    static void finishLensedTerrain(RenderTarget main, List<LensTerrainCells.Cell> rest) {
        finishLensing();
        boolean weapons = queued, lensed = lensedForTerrain;
        weaponsQueued = queued = lensedForTerrain = false;
        WeaponTransparency.finishLensTerrain(main, rest, weapons ? () -> flush(terrainView) : null, lensed);
        if (!weapons) return;
        jetsForParticles = queuedJets;
        queuedJets = false;
    }

    public static void finishTerrain() {
        if (drawingTerrain) {
            drawingTerrain = false;
            WeaponTransparency.finish(Minecraft.getInstance().getMainRenderTarget());
            jetsForParticles = queuedJets;
            queuedJets = false;
        }
    }

    public static void setParticlePipeline(RenderPass pass, RenderPipeline vanilla, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        if (jetsForParticles) WeaponTransparency.setParticlePipeline(pass, vanilla, original);
        else original.call(pass, vanilla);
    }

    static void resetParticleComposition() {
        queuedJets = jetsForParticles = false;
        WeaponArea.clear();
    }

    public static @Nullable RenderTarget terrainTarget() {
        return drawingTerrain ? WeaponTransparency.terrainTarget() : null;
    }
}
