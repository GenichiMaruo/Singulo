package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;

/** ジェット鍛造炉の赤熱と半透明の重ね描きを、頂点ごとに明度を渡す標準処理と比べる。 */
final class JetTintReview {
    static void verify() {
        var pose = new PoseStack();
        pose.translate(2.5, -1.2, 3.25);
        pose.mulPose(Axis.YP.rotation(0.63F));
        pose.scale(0.9F, 0.9F, 1.5F);
        var format = DefaultVertexFormat.NEW_ENTITY;
        int stride = format.getVertexSize();
        try (var memory = new ByteBufferBuilder(4 * stride)) {
            for (int start = 0; start < 256; start += 4) {
                var quad = quad(start);
                for (boolean hot : new boolean[]{true, false}) {
                    byte[] expected = draw(memory, pose, quad, hot, true);
                    byte[] actual = draw(memory, pose, quad, hot, false);
                    if (expected.length != 4 * stride || actual.length != expected.length) {
                        throw new AssertionError("鍛造炉の素材の頂点数が違う");
                    }
                    for (int i = 0; i < actual.length; i++) {
                        // 末尾の1バイトは法線の後の余白。
                        if (i % stride != stride - 1 && actual[i] != expected[i]) {
                            throw new AssertionError("鍛造炉の頂点が標準処理と異なる " + start + " / " + hot + " / " + i);
                        }
                    }
                }
            }
        }
        Singulo.LOGGER.info("SINGULO_JET_TINT_COMPLETE 512 vertices");
    }

    private static BakedQuad quad(int start) {
        int[] data = new int[32];
        for (int j = 0; j < 4; j++) {
            int v = start + j, i = j * 8;
            data[i] = Float.floatToIntBits(j & 1);
            data[i + 1] = Float.floatToIntBits(j >> 1);
            data[i + 2] = Float.floatToIntBits(v / 10F);
            data[i + 3] = v | (v ^ 85) << 8 | (255 - v) << 16 | v << 24;
            data[i + 4] = Float.floatToIntBits(v / 255F);
            data[i + 5] = Float.floatToIntBits(1 - v / 255F);
            data[i + 6] = v | (255 - v) << 16;
            data[i + 7] = j % 2 == 0 ? 0 : (v | (255 - v) << 8 | 64 << 16);
        }
        var sprite = Minecraft.getInstance().getModelManager().getMissingModel().getParticleIcon();
        return new BakedQuad(data, -1, Direction.NORTH, sprite, true);
    }

    private static byte[] draw(ByteBufferBuilder memory, PoseStack pose, BakedQuad quad, boolean hot, boolean reference) {
        var buffer = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        var writer = hot ? new JetForgeRenderer.Tinted(buffer, 0.45F, 0.173F, 0.06F, 1)
                : new JetForgeRenderer.Tinted(buffer, 1, 1, 1, 0.38F);
        int light = 0x006000A0, overlay = 0x000A0001;
        if (reference) {
            writer.putBulkData(pose.last(), quad, new float[]{1, 1, 1, 1}, 1, 1, 1, 1,
                    new int[]{light, light, light, light}, overlay, true);
        } else {
            writer.putBulkData(pose.last(), quad, 1, 1, 1, 1, light, overlay, true);
        }
        try (var mesh = buffer.buildOrThrow()) {
            var vertices = mesh.vertexBuffer();
            byte[] result = new byte[vertices.remaining()];
            vertices.get(result);
            return result;
        }
    }
}
