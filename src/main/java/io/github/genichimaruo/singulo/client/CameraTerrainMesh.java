package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import org.jspecify.annotations.Nullable;

/** GPU-owned geometry for a camera terrain pass; uniforms and attachments are supplied by that pass. */
final class CameraTerrainMesh implements AutoCloseable {
    private final GpuBuffer vertices;
    private final @Nullable GpuBuffer indices;
    private final VertexFormat.IndexType indexType;
    private final int indexCount;

    private CameraTerrainMesh(GpuBuffer vertices, @Nullable GpuBuffer indices, VertexFormat.IndexType indexType, int indexCount) {
        this.vertices = vertices;
        this.indices = indices;
        this.indexType = indexType;
        this.indexCount = indexCount;
    }

    static @Nullable CameraTerrainMesh upload(BufferBuilder builder, ByteBufferBuilder memory, boolean translucent) {
        try (var mesh = builder.build()) {
            if (mesh == null) return null;
            if (translucent) mesh.sortQuads(memory, VertexSorting.DISTANCE_TO_ORIGIN);
            var device = RenderSystem.getDevice();
            var vertices = device.createBuffer(() -> "Singulo camera terrain vertices", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
            GpuBuffer indices = null;
            try {
                var sorted = mesh.indexBuffer();
                if (sorted != null) indices = device.createBuffer(() -> "Singulo camera terrain indices", GpuBuffer.USAGE_INDEX, sorted);
                return new CameraTerrainMesh(vertices, indices, mesh.drawState().indexType(), mesh.drawState().indexCount());
            } catch (RuntimeException ex) {
                if (indices != null) indices.close();
                vertices.close();
                throw ex;
            }
        }
    }

    void draw(RenderPass pass) {
        pass.setVertexBuffer(0, vertices);
        if (indices != null) {
            pass.setIndexBuffer(indices, indexType);
        } else {
            var shared = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
            pass.setIndexBuffer(shared.getBuffer(indexCount), shared.type());
        }
        pass.drawIndexed(0, 0, indexCount, 1);
    }

    @Override public void close() {
        try {
            if (indices != null) indices.close();
        } finally {
            vertices.close();
        }
    }
}
