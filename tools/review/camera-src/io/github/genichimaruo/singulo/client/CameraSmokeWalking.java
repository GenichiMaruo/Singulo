package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.mixin.GameRendererAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Check the actual panel mesh against vanilla's walking transform at several points in a stride. */
final class CameraSmokeWalking {
    private record Vertex(float x, float y, float z, float u, float v) {}

    static void check(Minecraft mc, BlockPos skyPanel, BlockPos monitor) {
        var player = mc.player;
        if (mc.getCameraEntity() != player) throw new AssertionError("walking test needs a player camera");
        var option = mc.options.bobView();
        boolean enabled = option.get();
        float walk = player.walkDist, prevWalk = player.walkDistO, bob = player.bob, prevBob = player.oBob;
        try {
            player.oBob = 0.085F;
            player.bob = 0.12F;
            List<Vertex> fixedMonitor = null;
            int checked = 0;
            for (float phase : new float[]{0.5F, 0.5F, 1.0F, 1.5F, 1.75F}) {
                // Start with bobbing disabled, even though the player is walking.
                option.set(fixedMonitor != null);
                player.walkDist = phase;
                player.walkDistO = phase - 0.06F;
                ArtificialSkyPanelRenderer.resetView();
                var panel = vertices(mc, skyPanel);
                verifySky(mc, skyPanel, panel);
                checked += panel.size();
                var screen = vertices(mc, monitor);
                if (fixedMonitor == null) fixedMonitor = screen;
                else if (!fixedMonitor.equals(screen)) throw new AssertionError("walking changed monitor mesh or UV");
            }
            Singulo.LOGGER.info("CAMERA_SMOKE walking: {} sky vertices, continuous hemispheres and fixed monitor UV", checked);
        } finally {
            player.walkDist = walk;
            player.walkDistO = prevWalk;
            player.bob = bob;
            player.oBob = prevBob;
            option.set(enabled);
            ArtificialSkyPanelRenderer.resetView();
        }
    }

    private static List<Vertex> vertices(Minecraft mc, BlockPos pos) {
        var be = mc.level.getBlockEntity(pos);
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(be);
        var format = DefaultVertexFormat.NEW_ENTITY;
        try (var memory = new ByteBufferBuilder(256 * 1024)) {
            var output = new BufferBuilder(memory, VertexFormat.Mode.QUADS, format);
            renderer.render(be, mc.gameRenderer.getMainCamera().getPartialTickTime(), new PoseStack(), type -> output, 0, 0);
            try (var mesh = output.buildOrThrow()) {
                var data = mesh.vertexBuffer();
                int count = mesh.drawState().vertexCount();
                if (count == 0 || count % 4 != 0) throw new AssertionError("invalid quad count at " + pos);
                List<Vertex> result = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    int xyz = i * format.getVertexSize() + format.getOffset(VertexFormatElement.POSITION);
                    int uv = i * format.getVertexSize() + format.getOffset(VertexFormatElement.UV0);
                    result.add(new Vertex(data.getFloat(xyz), data.getFloat(xyz + 4), data.getFloat(xyz + 8),
                            data.getFloat(uv), data.getFloat(uv + 4)));
                }
                return result;
            }
        }
    }

    private static void verifySky(Minecraft mc, BlockPos pos, List<Vertex> panel) {
        var camera = mc.gameRenderer.getMainCamera();
        var eye = camera.getPosition();
        var inverse = camera.rotation().conjugate(new Quaternionf());
        var bob = new PoseStack();
        if (mc.options.bobView().get()) {
            ((GameRendererAccessor) mc.gameRenderer).singulo$bobView(bob, camera.getPartialTickTime());
        }
        boolean upperSeen = false, lowerSeen = false;
        double area = 0;
        for (int i = 0; i < panel.size(); i++) {
            Vertex p = panel.get(i);
            boolean lower = p.u > 0.5F;
            if ((panel.get(i - i % 4).u > 0.5F) != lower) throw new AssertionError("quad spans both sky disks");
            // The supplied isolated south-facing panel must still fill its original 14 x 14 opening.
            Vertex next = panel.get(i % 4 == 3 ? i - 3 : i + 1);
            area += (double) p.x * next.y - (double) p.y * next.x;
            var ray = new Vector3f((float) (pos.getX() - eye.x + p.x), (float) (pos.getY() - eye.y + p.y),
                    (float) (pos.getZ() - eye.z + p.z));
            inverse.transform(ray);
            bob.last().pose().transformPosition(ray);
            camera.rotation().transform(ray);
            if (lower ? ray.y > 0.00002F : ray.y < -0.00002F) throw new AssertionError("wrong hemisphere at " + p);
            lowerSeen |= lower;
            upperSeen |= !lower;
            double scale = ArtificialSkyTexture.RADIUS / (ray.length() + Math.abs(ray.y));
            double u = (lower ? 0.75 : 0.25) + ray.x * scale * 0.5;
            double v = 0.5 + ray.z * scale;
            if (!(Math.abs(p.u - u) < 0.00001 && Math.abs(p.v - v) < 0.00001)) {
                throw new AssertionError("walking UV drift at " + p + ", expected " + u + ", " + v);
            }
        }
        if (!upperSeen || !lowerSeen || Math.abs(Math.abs(area) * 0.5 - 0.875 * 0.875) > 0.00002) {
            throw new AssertionError("walking lost sky coverage, area=" + area * 0.5);
        }
    }
}
