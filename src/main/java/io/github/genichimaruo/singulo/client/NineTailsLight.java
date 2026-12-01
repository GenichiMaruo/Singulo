package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.ruin.NineTails;
import io.github.genichimaruo.singulo.ruin.NineTailsOrb;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Write the flame's sample coverage before entities, glass and particles populate their depth layers. */
final class NineTailsLight extends RenderType {
    private static ShaderInstance shader;
    private static ShaderInstance resolveShader;
    private static TextureTarget scene;
    private static int colorFramebuffer;
    private static boolean pending;
    private static boolean earlyStage;
    private static VertexBuffer mesh;
    private static final Set<Entity> visibleEffects = new HashSet<>();
    private static final ByteBufferBuilder storage = new ByteBufferBuilder(8192);
    private static final ByteBufferBuilder coreStorage = new ByteBufferBuilder(4096);
    static final RenderType RAY_PLASMA = plasma("plasma", false);
    static final RenderType LAYER_PLASMA = plasma("plasma", true);
    static final RenderType RAY_STREAM = plasma("stream", false);
    static final RenderType LAYER_STREAM = plasma("stream", true);
    static final RenderType PLASMA_DEPTH = create("singulo_nine_tails_plasma_depth",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, false,
            CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setCullState(NO_CULL)
                    .setOutputState(ITEM_ENTITY_TARGET).setWriteMaskState(DEPTH_WRITE).createCompositeState(false));

    // Blend every sheath before recording its nearest surface for the terrain and filament passes.
    private static RenderType plasma(String name, boolean layered) {
        return create("singulo_nine_tails_" + name + (layered ? "_layered" : ""),
                DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, true,
                CompositeState.builder().setShaderState(RENDERTYPE_LIGHTNING_SHADER).setCullState(NO_CULL)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setOutputState(layered ? ITEM_ENTITY_TARGET : MAIN_TARGET)
                        .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    }
    private static final RenderType COVERAGE = create("singulo_nine_tails_coverage",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 8192, false, false,
            CompositeState.builder().setShaderState(new ShaderStateShard(() -> shader)).setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_DEPTH_WRITE).createCompositeState(false));
    private static final RenderType RESOLVE = create("singulo_nine_tails_resolve",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 8192, false, false,
            CompositeState.builder().setShaderState(new ShaderStateShard(() -> resolveShader)).setCullState(NO_CULL)
                    .setDepthTestState(NO_DEPTH_TEST).setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    private NineTailsLight(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                          boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

    static void registerShader(RegisterShadersEvent event) {
        shader = null;
        resolveShader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("nine_tails_coverage"),
                    DefaultVertexFormat.POSITION_COLOR), loaded -> shader = loaded);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("nine_tails_resolve"),
                    DefaultVertexFormat.POSITION_COLOR), loaded -> resolveShader = loaded);
        } catch (IOException error) {
            Singulo.LOGGER.error("Could not load Nine Tails' effect shader", error);
        }
    }

    static boolean drawWithEntity() {
        return !earlyStage;
    }

    static void join(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        if (event.getLevel().isClientSide() && (e instanceof NineTails || e instanceof NineTailsOrb)) {
            visibleEffects.add(e);
        }
    }

    static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) visibleEffects.remove(event.getEntity());
    }

    static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            if (pending) resolve();
            earlyStage = false;
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || visibleEffects.isEmpty()) return;
        if (shader == null || resolveShader == null || GravitationalLensing.shaderPackInUse()) return;
        earlyStage = true;
        var mc = Minecraft.getInstance();
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var vertices = new BufferBuilder(storage, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        BufferBuilder cores = null;
        for (Entity e : visibleEffects) {
            if (e.level() != mc.level || e.isRemoved() || !mc.getEntityRenderDispatcher()
                    .shouldRender(e, event.getFrustum(), camera.x, camera.y, camera.z)) continue;
            float pt = event.getPartialTick().getGameTimeDeltaPartialTick(!e.level().tickRateManager().isEntityFrozen(e));
            var offset = (e.tickCount == 0 ? e.position() : e.getPosition(pt)).subtract(camera);
            pose.pushPose();
            pose.mulPose(event.getModelViewMatrix());
            pose.translate(offset.x, offset.y, offset.z);
            if (e instanceof NineTails boss) {
                if (NineTailsBeams.firing(boss, pt)) {
                    if (cores == null) cores = new BufferBuilder(coreStorage, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                    NineTailsBeams.drawCores(boss, pt, pose, cores);
                }
                NineTailsFx.draw(boss, pt, pose, vertices);
            } else if (e instanceof NineTailsOrb orb) {
                NineTailsOrbRenderer.draw(orb, pt, pose, vertices, event.getCamera().rotation());
            }
            pose.popPose();
        }
        if (cores != null) {
            var solid = cores.build();
            if (solid != null) drawCoverage(solid);
        }
        var data = vertices.build();
        if (data == null) return;
        var main = mc.getMainRenderTarget();
        if (scene == null || scene.width != main.width || scene.height != main.height ||
                scene.isStencilEnabled() != main.isStencilEnabled()) {
            if (scene != null) scene.destroyBuffers();
            scene = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            if (main.isStencilEnabled()) scene.enableStencil();
        }
        // Include solid beam cores with terrain, so even another ray's halo resolves behind them.
        copyAttachment(main, GL11.GL_DEPTH_BUFFER_BIT);
        drawCoverage(data);
        pending = true;
    }

    private static void drawCoverage(MeshData data) {
        if (mesh == null) mesh = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        mesh.bind();
        mesh.upload(data);
        drawMesh(COVERAGE);
    }

    private static void drawMesh(RenderType material) {
        material.setupRenderState();
        try {
            mesh.drawWithShader(RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
        } finally {
            VertexBuffer.unbind();
            material.clearRenderState();
        }
    }

    // The final image contains both the samples occupied by the effect and their open neighbors.
    // Reconstruct their mixed color only inside effect geometry, leaving scene depth untouched.
    private static void resolve() {
        pending = false;
        var main = Minecraft.getInstance().getMainRenderTarget();
        copyAttachment(main, GL11.GL_COLOR_BUFFER_BIT);
        int previous = RenderSystem.getShaderTexture(0);
        int previousDepth = RenderSystem.getShaderTexture(1);
        int previousFinalDepth = RenderSystem.getShaderTexture(2);
        int previousItems = RenderSystem.getShaderTexture(3);
        int previousTerrain = RenderSystem.getShaderTexture(4);
        int previousParticles = RenderSystem.getShaderTexture(5);
        try {
            RenderSystem.setShaderTexture(0, scene.getColorTextureId());
            RenderSystem.setShaderTexture(1, scene.getDepthTextureId());
            // This framebuffer aliases only main's color. Its completed depth texture can therefore
            // be sampled without a feedback loop, extra depth copy, or change to vanilla attachments.
            if (colorFramebuffer == 0) colorFramebuffer = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, colorFramebuffer);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
            RenderSystem.setShaderTexture(2, main.getDepthTextureId());
            var level = Minecraft.getInstance().levelRenderer;
            boolean separate = Minecraft.useShaderTransparency();
            resolveShader.safeGetUniform("SeparateLayers").set(separate ? 1 : 0);
            if (separate) {
                RenderSystem.setShaderTexture(3, level.getItemEntityTarget().getDepthTextureId());
                RenderSystem.setShaderTexture(4, level.getTranslucentTarget().getDepthTextureId());
                RenderSystem.setShaderTexture(5, level.getParticlesTarget().getDepthTextureId());
            }
            mesh.bind();
            drawMesh(RESOLVE);
        } finally {
            main.bindWrite(false);
            RenderSystem.setShaderTexture(0, previous);
            RenderSystem.setShaderTexture(1, previousDepth);
            RenderSystem.setShaderTexture(2, previousFinalDepth);
            RenderSystem.setShaderTexture(3, previousItems);
            RenderSystem.setShaderTexture(4, previousTerrain);
            RenderSystem.setShaderTexture(5, previousParticles);
        }
    }

    private static void copyAttachment(RenderTarget main, int mask) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scene.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, scene.width, scene.height,
                mask, GL11.GL_NEAREST);
        main.bindWrite(false);
    }

    static void clear() {
        visibleEffects.clear();
        earlyStage = pending = false;
        if (mesh != null) mesh.close();
        mesh = null;
        if (scene != null) scene.destroyBuffers();
        scene = null;
        if (colorFramebuffer != 0) GlStateManager._glDeleteFramebuffers(colorFramebuffer);
        colorFramebuffer = 0;
    }
}
