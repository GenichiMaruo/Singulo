package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Translucent weapon surfaces, drawn after opaque entities and block entities. */
public final class AndroidWeaponLight extends RenderType {
    private AndroidWeaponLight(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                               boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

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
                .setOutputState(layered ? ITEM_ENTITY_TARGET : MAIN_TARGET)
                .setWriteMaskState(layered ? COLOR_DEPTH_WRITE : COLOR_WRITE);
        if (textured) {
            state.setTextureState(new TextureStateShard(AndroidRenderer.Variant.BLADE.texture, false, false))
                    .setOverlayState(OVERLAY).setCullState(NO_CULL);
        }
        return create("singulo_weapon_" + name + (layered ? "_layered" : ""),
                textured ? DefaultVertexFormat.NEW_ENTITY : DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS, 1536, false, true, state.createCompositeState(false));
    }

    static MultiBufferSource worldBuffers(MultiBufferSource original) {
        if (!GlowDepth.inWorld() || AndroidRenderer.inGui || GravitationalLensing.shaderPackInUse()
                // Fast/Fancy batches are drawn only from the terrain wrap; without it, keep vanilla buffers.
                || !Minecraft.useShaderTransparency() && !(WeaponTransparency.available() && WeaponTerrainHook.active()))
            return original;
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
                queued = true;
                return BATCH.getBuffer(role.layered());
            }
            return original.getBuffer(type);
        };
    }

    static boolean hasQueuedLayer() {
        return queued && Minecraft.useShaderTransparency();
    }

    static void afterBlockEntities() {
        if (hasQueuedLayer()) {
            queued = false;
            BATCH.endBatch();
        }
    }

    public static boolean beginTerrain() {
        if (!queued || Minecraft.useShaderTransparency()) return false;
        queued = false;
        WeaponTransparency.begin(Minecraft.getInstance().getMainRenderTarget(), BATCH::endBatch);
        drawingTerrain = true;
        return true;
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
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES || event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            jetsForParticles = queuedJets = false;
        }
    }
}
