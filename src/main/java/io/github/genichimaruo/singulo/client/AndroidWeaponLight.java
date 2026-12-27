package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.GlStateBackup;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Translucent weapon surfaces, drawn after opaque entities and block entities. */
public final class AndroidWeaponLight extends RenderType {
    private AndroidWeaponLight(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                               boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

    private static boolean capturingWeapons;
    private static final OutputStateShard WEAPON_TARGET = new OutputStateShard("singulo_weapon_layer", () -> {
        if (!capturingWeapons) ITEM_ENTITY_TARGET.setupRenderState();
    }, () -> {
        if (!capturingWeapons) ITEM_ENTITY_TARGET.clearRenderState();
    });
    private static final RenderType BLADE = material("blade", true, false);
    private static final RenderType CORE = material("core", false, false);
    private static final RenderType GLOW = material("glow", false, false);
    private static final RenderType LAYER_BLADE = material("blade", true, true);
    private static final RenderType LAYER_CORE = material("core", false, true);
    private static final RenderType LAYER_GLOW = material("glow", false, true);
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

        private RenderType layered() {
            return switch (this) {
                case SURFACE -> LAYER_BLADE;
                case CORE -> LAYER_CORE;
                case GLOW -> LAYER_GLOW;
            };
        }
    }

    private static final Layer[] DRAW_ORDER = Layer.values();

    static VertexConsumer buffer(MultiBufferSource buffers, Layer layer) {
        return buffers.getBuffer(layer.base());
    }

    private static final MultiBufferSource.BufferSource BATCH = weaponBuffers();
    private static boolean queued;
    private static boolean weaponsQueued;
    private static boolean lensPending;
    private static boolean lensedForTerrain;
    private static boolean drawingTerrain;
    private static boolean queuedJets;
    private static boolean jetsForParticles;

    private static MultiBufferSource.BufferSource weaponBuffers() {
        var layers = new LinkedHashMap<RenderType, ByteBufferBuilder>();
        // Finish the textured surface and white core before blending the wider colored glow.
        for (Layer role : DRAW_ORDER) layers.put(role.layered(), new ByteBufferBuilder(1536));
        for (RenderType type : java.util.List.of(NineTailsLight.LAYER_PLASMA, JetForgeRenderTypes.LAYER_FLOW,
                NineTailsLight.PLASMA_DEPTH, NineTailsLight.LAYER_STREAM))
            layers.put(type, new ByteBufferBuilder(1536));
        return MultiBufferSource.immediateWithBuffers(layers, new ByteBufferBuilder(256));
    }

    private static RenderType material(String name, boolean textured, boolean layered) {
        // ITEM_ENTITY_TARGET binds Minecraft's separate layer in Fabulous. In Fast/Fancy it leaves
        // the bound target alone, so the same batches can draw to our private weapon layer.
        var state = CompositeState.builder()
                .setShaderState(textured ? RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER : RENDERTYPE_LIGHTNING_SHADER)
                .setTransparencyState(textured ? TRANSLUCENT_TRANSPARENCY : LIGHTNING_TRANSPARENCY)
                .setOutputState(layered ? WEAPON_TARGET : MAIN_TARGET)
                .setWriteMaskState(layered ? COLOR_DEPTH_WRITE : COLOR_WRITE);
        if (textured) {
            state.setTextureState(new TextureStateShard(AndroidRenderer.Variant.BLADE.texture, false, false))
                    .setOverlayState(OVERLAY).setCullState(NO_CULL);
        }
        return create("singulo_weapon_" + name + (layered ? "_layered" : ""),
                textured ? DefaultVertexFormat.NEW_ENTITY : DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS, 1536, false, true, state.createCompositeState(false));
    }

    private static boolean worldLayerActive() {
        // Fast/Fancy batches are drawn only from the terrain wrap.
        return GlowDepth.inWorld() && !AndroidRenderer.inGui && !GravitationalLensing.shaderPackInUse()
                && (Minecraft.useShaderTransparency() || WeaponTransparency.available() && WeaponTerrainHook.active());
    }

    /** Android equipment drawn with vanilla lightning outside the layered world pass. */
    static VertexConsumer lightning(MultiBufferSource buffers, Layer layer) {
        return worldLayerActive() ? buffer(buffers, layer) : buffers.getBuffer(RenderType.lightning());
    }

    static MultiBufferSource worldBuffers(MultiBufferSource original) {
        if (!worldLayerActive()) return original;
        float[][] box = {null};
        return type -> {
            if (type == NineTailsLight.RAY_PLASMA) {
                queued = true;
                queuedJets = !Minecraft.useShaderTransparency();
                // Sorting whole quads cannot order every pixel where two long, sloped jets cross.
                // Record the nearest depth only after all of their colors have reached the layer.
                return VertexMultiConsumer.create(BATCH.getBuffer(NineTailsLight.LAYER_PLASMA),
                        BATCH.getBuffer(NineTailsLight.PLASMA_DEPTH));
            }
            if (type == NineTailsLight.RAY_STREAM) {
                queued = true;
                return BATCH.getBuffer(NineTailsLight.LAYER_STREAM);
            }
            if (type == JetForgeRenderTypes.FLOW) {
                queued = true;
                return BATCH.getBuffer(JetForgeRenderTypes.LAYER_FLOW);
            }
            for (Layer role : DRAW_ORDER) {
                if (type != role.base()) continue;
                weaponsQueued = queued = true;
                if (box[0] == null) box[0] = WeaponArea.box();
                return new WeaponArea.Tracker(BATCH.getBuffer(role.layered()), box[0]);
            }
            return AndroidBatches.getBuffer(original, type);
        };
    }

    static void clear() {
        WeaponArea.clear();
        capturingWeapons = queued = weaponsQueued = lensPending = lensedForTerrain = drawingTerrain = queuedJets = jetsForParticles = false;
    }

    static boolean hasQueuedLayer() {
        return queued && Minecraft.useShaderTransparency();
    }

    static void afterBlockEntities() {
        if (hasQueuedLayer()) {
            weaponsQueued = queued = false;
            BATCH.endBatch();
        }
    }

    static boolean canPrepareLensing() {
        return weaponsQueued && WeaponTransparency.available();
    }

    /** Only android surfaces enter the lens. The forge and Nine Tails keep their own composition order. */
    static void prepareLensing(RenderTarget main) {
        capturingWeapons = true;
        try {
            WeaponTransparency.capture(main, () -> {
                for (Layer role : DRAW_ORDER) BATCH.endBatch(role.layered());
            });
            weaponsQueued = false;
            lensPending = true;
        } finally {
            capturingWeapons = false;
        }
    }

    @Nullable
    static RenderTarget lensTarget() {
        return lensPending ? WeaponTransparency.lensedLayer() : null;
    }

    static void finishLensing() {
        if (!lensPending) return;
        lensPending = false;
        if (Minecraft.useShaderTransparency()) {
            var target = Minecraft.getInstance().levelRenderer.getItemEntityTarget();
            WeaponTransparency.resolveInto(target != null ? target : Minecraft.getInstance().getMainRenderTarget());
            // The remaining effects still draw to vanilla's layer after weapons, as in the normal batch.
            var state = new GlStateBackup();
            GlStateManager._backupGlState(state);
            try (var bindings = new FramebufferBindings()) {
                RenderSystem.disableScissor();
                afterBlockEntities();
            } finally {
                GlStateManager._restoreGlState(state);
            }
        } else {
            lensedForTerrain = true;
        }
    }

    public static boolean beginTerrain() {
        if (!queued || Minecraft.useShaderTransparency()) return false;
        weaponsQueued = queued = false;
        WeaponTransparency.begin(Minecraft.getInstance().getMainRenderTarget(), BATCH::endBatch, lensedForTerrain);
        lensedForTerrain = false;
        drawingTerrain = true;
        return true;
    }

    /** レンズを掛け終えた画面に、武器の光（あれば）と、残りの透ける地形 rest を重ねる（{@link GravitationalLensing}）。 */
    static void finishLensedTerrain(RenderTarget main, List<LensTerrainCells.Cell> rest) {
        finishLensing();
        boolean weapons = queued, lensed = lensedForTerrain;
        weaponsQueued = queued = lensedForTerrain = false;
        WeaponTransparency.finishLensTerrain(main, rest, weapons ? BATCH::endBatch : null, lensed);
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

    public static void drawParticleBatch(ParticleRenderType type, Runnable draw) {
        if (jetsForParticles && (type == ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT || type == ParticleRenderType.TERRAIN_SHEET)) {
            WeaponTransparency.drawParticles(draw);
        } else {
            draw.run();
        }
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) finishTerrain();
        // Fast/Fancy clouds come between these two stages and would otherwise paint over the weapon layer.
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            WeaponTransparency.captureBeforeClouds(Minecraft.getInstance().getMainRenderTarget());
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            WeaponTransparency.redrawOverClouds(Minecraft.getInstance().getMainRenderTarget());
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            WeaponTransparency.endFrame();
            WeaponArea.clear();
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES || event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            jetsForParticles = queuedJets = false;
            lensPending = lensedForTerrain = false;
        }
    }
}
