package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

/** 撮影を最初の頂点の途中でやめた後、同じメモリの先頭から新しい区画を書けるか。 */
final class CameraSmokeBuffers {
    static void check() {
        var failed = CameraTerrain.Memory.take();
        try {
            failed.solid.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            failed.solid.vertex(77, 66, 55);
            failed.glass.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            failed.glass.defaultColor(1, 2, 3, 4);
            failed.glass.vertex(77, 66, 55);
        } finally {
            failed.recycle();
        }
        var next = CameraTerrain.Memory.take();
        try {
            if (next != failed) throw new AssertionError("地形のメモリを再利用しなかった");
            checkFirstVertex(next.solid);
            checkFirstVertex(next.glass);
        } finally {
            next.recycle();
        }
    }

    private static void checkFirstVertex(BufferBuilder builder) {
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        for (int i = 0; i < 4; i++) {
            builder.vertex(11, 22, 33).color(255, 255, 255, 255).uv(0, 0).uv2(0, 0).normal(0, 1, 0).endVertex();
        }
        var mesh = builder.end();
        try {
            var vertices = mesh.vertexBuffer();
            if (vertices.getFloat(0) != 11 || vertices.getFloat(4) != 22 || vertices.getFloat(8) != 33) {
                throw new AssertionError("前の撮影の頂点が区画の先頭に残った");
            }
        } finally {
            mesh.release();
        }
    }
}
