package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

/** Issues one fullscreen projection pass directly into the camera feed texture. */
final class CameraAtlas implements AutoCloseable {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/camera_atlas"))
            .withVertexShader(Singulo.id("core/camera_atlas")).withFragmentShader(Singulo.id("core/camera_atlas"))
            .withSampler("Sampler0").withUniform("CameraProjectionData", UniformType.UNIFORM_BUFFER)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES).withCull(false)
            .build();
    private @Nullable DynamicTexture output;

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(PIPELINE);
    }

    static boolean available() {
        return !GravitationalLensing.shaderPackInUse();
    }

    boolean begin(DynamicTexture target) {
        output = target.getTextureView() == null ? null : target;
        return output != null;
    }

    void project(RenderTarget source, @Nullable CameraProjection map) {
        var destination = output;
        if (destination == null) throw new IllegalStateException("No active camera feed target");
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder data = Std140Builder.onStack(stack, 80);
            data.putMat4f(map == null ? new Matrix4f() : new Matrix4f().rotation(map.inverse));
            data.putVec4(map == null ? 2F : map.preview ? 1F : 0F, (float) ArtificialSkyTexture.RADIUS, 0F, 0F);
            try (GpuBuffer uniform = RenderSystem.getDevice().createBuffer(() -> "Singulo camera atlas data",
                    GpuBuffer.USAGE_UNIFORM, data.get());
                 var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                         () -> "Singulo camera atlas", destination.getTextureView(), OptionalInt.empty(),
                         null, OptionalDouble.empty())) {
                pass.setPipeline(PIPELINE);
                pass.setUniform("CameraProjectionData", uniform);
                pass.bindTexture("Sampler0", source.getColorTextureView(),
                        RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.draw(0, 3);
            }
        }
    }

    void detach() { output = null; }
    @Override public void close() { detach(); }
}
