package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.*;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.ruin.NineTails;
import io.github.genichimaruo.singulo.ruin.NineTailsOrb;
import java.util.HashSet;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/** Depth-writing coverage before entities and a color-only resolve after the world composite. */
final class NineTailsLight {
    private static final OutputTarget WEAPON_LAYER = new OutputTarget("singulo_fox_rays", () -> Minecraft.useShaderTransparency()
            ? Minecraft.getInstance().levelRenderer.getItemEntityTarget() : WeaponTransparency.weaponTarget());
    static final RenderType RAY_PLASMA = plasma("plasma", false);
    static final RenderType LAYER_PLASMA = plasma("plasma", true);
    static final RenderType RAY_STREAM = plasma("stream", false);
    static final RenderType LAYER_STREAM = plasma("stream", true);
    private static final RenderPipeline RAY_DEPTH = pipeline("nine_tails_plasma_depth", "position_color")
            .withFragmentShader("core/position_color").withDepthStencilState(DepthStencilState.DEFAULT)
            .withColorTargetState(new ColorTargetState(Optional.empty(), 0)).build();
    static final RenderType PLASMA_DEPTH = RenderType.create("singulo_nine_tails_plasma_depth",
            RenderSetup.builder(RAY_DEPTH).setOutputTarget(WEAPON_LAYER).bufferSize(4096).createRenderSetup());
    private static final RenderPipeline COVERAGE = pipeline("nine_tails_coverage", "position_color")
            .withFragmentShader(Singulo.id("core/nine_tails_coverage")).withDepthStencilState(DepthStencilState.DEFAULT).build();
    private static final RenderPipeline RESOLVE = resolvePipeline(false);
    private static final RenderPipeline RESOLVE_LAYERS = resolvePipeline(true);

    private record Vertices(byte[] data, int indexCount) {}
    private record Frame(Vertices cores, Vertices coverage) {}
    private static final ContextKey<Frame> KEY = new ContextKey<>(Singulo.id("nine_tails_coverage"));
    private static final Set<Entity> visibleEffects = new HashSet<>();
    private static TextureTarget scene;
    private static GpuBuffer pending;
    private static int pendingCount;
    private static GpuBufferSlice transform;
    private static final DepthCopy[] fabulousDepth = {new DepthCopy(), new DepthCopy(), new DepthCopy()};
    private static boolean capturedFabulousDepth;

    private static final class DepthCopy {
        private GpuTexture texture;
        private GpuTextureView view;

        void update(GpuTexture source) {
            int width = source.getWidth(0), height = source.getHeight(0);
            var device = RenderSystem.getDevice();
            if (texture == null || texture.getWidth(0) != width || texture.getHeight(0) != height
                    || texture.getFormat() != source.getFormat()) {
                close();
                texture = device.createTexture(() -> "Singulo Nine Tails layer depth",
                        GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, source.getFormat(), width, height, 1, 1);
                view = device.createTextureView(texture);
            }
            device.createCommandEncoder().copyTextureToTexture(source, texture, 0, 0, 0, 0, 0, width, height);
        }

        void close() {
            if (view != null) view.close();
            if (texture != null) texture.close();
            view = null;
            texture = null;
        }
    }

    private NineTailsLight() {}

    private static RenderType plasma(String name, boolean layered) {
        return EffectRenderTypes.color("singulo_nine_tails_" + name + (layered ? "_layered" : ""),
                "alpha", false, false, true, layered ? WEAPON_LAYER : OutputTarget.MAIN_TARGET);
    }

    private static RenderPipeline.Builder pipeline(String name, String vertex) {
        return RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                .withLocation(Singulo.id("pipeline/" + name)).withVertexShader("core/" + vertex)
                .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS).withCull(false);
    }

    private static RenderPipeline resolvePipeline(boolean layers) {
        var b = pipeline(layers ? "nine_tails_resolve_layers" : "nine_tails_resolve", "position_color")
                .withFragmentShader(Singulo.id("core/nine_tails_resolve")).withDepthStencilState(Optional.empty())
                .withSampler("Sampler0").withSampler("Sampler1");
        if (layers) b.withShaderDefine("SEPARATE_LAYERS").withSampler("Sampler3").withSampler("Sampler4").withSampler("Sampler5");
        else b.withSampler("Sampler2");
        return b.build();
    }

    static void register(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(RAY_DEPTH);
        event.registerPipeline(COVERAGE);
        event.registerPipeline(RESOLVE);
        event.registerPipeline(RESOLVE_LAYERS);
    }

    static boolean drawWithEntity() {
        return GravitationalLensing.shaderPackInUse();
    }

    static void join(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (event.getLevel().isClientSide() && (entity instanceof NineTails || entity instanceof NineTailsOrb)) visibleEffects.add(entity);
    }

    static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) visibleEffects.remove(event.getEntity());
    }

    static void extract(ExtractLevelRenderStateEvent event) {
        event.getRenderState().setRenderData(KEY, new Frame(null, null));
        if (visibleEffects.isEmpty() || drawWithEntity()) return;
        var mc = Minecraft.getInstance();
        var camera = event.getCamera().position();
        var pose = new PoseStack();
        try (var storage = new ByteBufferBuilder(8192); var coreStorage = new ByteBufferBuilder(4096)) {
            var vertices = new BufferBuilder(storage, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            var cores = new BufferBuilder(coreStorage, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (var entity : visibleEffects) {
                if (entity.level() != event.getLevel() || entity.isRemoved() || !mc.getEntityRenderDispatcher()
                        .shouldRender(entity, event.getFrustum(), camera.x, camera.y, camera.z)) continue;
                float pt = event.getDeltaTracker().getGameTimeDeltaPartialTick(!entity.level().tickRateManager().isEntityFrozen(entity));
                var offset = (entity.tickCount == 0 ? entity.position() : entity.getPosition(pt)).subtract(camera);
                pose.pushPose();
                pose.translate(offset.x, offset.y, offset.z);
                if (entity instanceof NineTails boss) {
                    if (NineTailsBeams.firing(boss, pt)) NineTailsBeams.drawCores(boss, pt, pose, cores);
                    NineTailsFx.draw(boss, pt, pose, vertices);
                } else if (entity instanceof NineTailsOrb orb) {
                    NineTailsOrbRenderer.draw(orb, pt, pose, vertices, event.getCamera().rotation());
                }
                pose.popPose();
            }
            event.getRenderState().setRenderData(KEY, new Frame(copy(cores.build()), copy(vertices.build())));
        }
    }

    private static Vertices copy(MeshData mesh) {
        if (mesh == null) return null;
        try (mesh) {
            var buffer = mesh.vertexBuffer();
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            return new Vertices(bytes, mesh.drawState().indexCount());
        }
    }

    private static GpuBuffer upload(Vertices vertices) {
        var memory = MemoryUtil.memAlloc(vertices.data.length);
        try {
            memory.put(vertices.data).flip();
            return RenderSystem.getDevice().createBuffer(() -> "Singulo Nine Tails coverage", GpuBuffer.USAGE_VERTEX, memory);
        } finally {
            MemoryUtil.memFree(memory);
        }
    }

    static void cover(RenderLevelStageEvent.AfterOpaqueBlocks event) {
        dropPending();
        var frame = event.getLevelRenderState().getRenderData(KEY);
        if (frame == null || frame.cores == null && frame.coverage == null) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        transform = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(event.getModelViewMatrix()),
                new Vector4f(1), new Vector3f(), new Matrix4f());
        if (frame.cores != null) {
            try (var solid = upload(frame.cores)) { draw(main, COVERAGE, solid, frame.cores.indexCount, null); }
        }
        if (frame.coverage == null) return;
        if (scene == null || scene.width != main.width || scene.height != main.height || scene.useStencil != main.useStencil) {
            if (scene != null) scene.destroyBuffers();
            scene = new TextureTarget("Singulo Nine Tails resolve background", main.width, main.height, true, main.useStencil);
        }
        scene.copyDepthFrom(main);
        pending = upload(frame.coverage);
        pendingCount = frame.coverage.indexCount;
        try {
            draw(main, COVERAGE, pending, pendingCount, null);
        } catch (RuntimeException ex) {
            dropPending();
            throw ex;
        }
    }

    /** Frame-graph targets are no longer accessible when AfterLevel runs. */
    static void captureLayerDepth(RenderLevelStageEvent.AfterTranslucentParticles event) {
        if (pending == null || !Minecraft.useShaderTransparency()) return;
        var renderer = event.getLevelRenderer();
        var items = renderer.getItemEntityTarget();
        var terrain = renderer.getTranslucentTarget();
        var particles = renderer.getParticlesTarget();
        if (items == null || terrain == null || particles == null
                || items.getDepthTexture() == null || terrain.getDepthTexture() == null || particles.getDepthTexture() == null) return;
        fabulousDepth[0].update(items.getDepthTexture());
        fabulousDepth[1].update(terrain.getDepthTexture());
        fabulousDepth[2].update(particles.getDepthTexture());
        capturedFabulousDepth = true;
    }

    static void resolve(RenderLevelStageEvent.AfterLevel event) {
        if (pending == null) return;
        try {
            var main = Minecraft.getInstance().getMainRenderTarget();
            boolean separate = capturedFabulousDepth;
            RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                    main.getColorTexture(), scene.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
            draw(main, separate ? RESOLVE_LAYERS : RESOLVE, pending, pendingCount, pass -> {
                var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                pass.bindTexture("Sampler0", scene.getColorTextureView(), sampler);
                pass.bindTexture("Sampler1", scene.getDepthTextureView(), sampler);
                if (separate) {
                    pass.bindTexture("Sampler3", fabulousDepth[0].view, sampler);
                    pass.bindTexture("Sampler4", fabulousDepth[1].view, sampler);
                    pass.bindTexture("Sampler5", fabulousDepth[2].view, sampler);
                } else pass.bindTexture("Sampler2", main.getDepthTextureView(), sampler);
            });
        } finally {
            dropPending();
        }
    }

    private static void draw(RenderTarget main, RenderPipeline pipeline, GpuBuffer vertices, int count,
                             java.util.function.Consumer<com.mojang.blaze3d.systems.RenderPass> bind) {
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        var indexBuffer = indices.getBuffer(count);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Singulo Nine Tails lighting", main.getColorTextureView(), OptionalInt.empty(),
                bind == null ? main.getDepthTextureView() : null, OptionalDouble.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transform);
            if (bind != null) bind.accept(pass);
            pass.setVertexBuffer(0, vertices);
            pass.setIndexBuffer(indexBuffer, indices.type());
            pass.drawIndexed(0, 0, count, 1);
        }
    }

    private static void dropPending() {
        if (pending != null) pending.close();
        pending = null;
        transform = null;
        capturedFabulousDepth = false;
    }

    static void clear() {
        visibleEffects.clear();
        dropPending();
        if (scene != null) scene.destroyBuffers();
        scene = null;
        for (var copy : fabulousDepth) copy.close();
    }
}
