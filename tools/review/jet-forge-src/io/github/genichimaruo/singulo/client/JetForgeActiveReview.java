package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.forge.JetForgeBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.LinkedHashMap;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.fml.ModList;

/** Exercise the registered Forge renderer and real legacy BufferBuilder on a live client. */
final class JetForgeActiveReview {
    private JetForgeActiveReview() {}

    static void verify(Minecraft mc) {
        var forge = new JetForgeBlockEntity(mc.player.blockPosition(),
                SinguloBlocks.JET_FORGE_CORE.get().defaultBlockState());
        forge.setLevel(mc.level);
        var active = new CompoundTag();
        active.putBoolean("sync", true);
        active.putBoolean("formed", true);
        // The machine body does not need to register a second gravitational lens in the review scene.
        active.putInt("back", Direction.NORTH.get3DDataValue());
        active.putInt("phase", JetForgeBlockEntity.IRRADIATE);
        active.putInt("phase_ticks", 400);
        active.putInt("irradiate_ticks", 1200);
        forge.load(active);
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(forge);
        if (renderer == null || !forge.formed() || forge.phase() != JetForgeBlockEntity.IRRADIATE
                || JetForgeRenderTypes.beam(null) != JetForgeRenderTypes.BEAM_TYPE) {
            throw new AssertionError("Active textured Jet Forge fixture unavailable");
        }
        var previous = mc.options.graphicsMode().get();
        mc.options.graphicsMode().set(GraphicsStatus.FANCY);
        var batches = new LinkedHashMap<RenderType, BufferBuilder>();
        try {
            renderer.render(forge, 0.5F, new PoseStack(), type -> batches.computeIfAbsent(type, material -> {
                var builder = new BufferBuilder(4096);
                builder.begin(material.mode(), material.format());
                return builder;
            }), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            var beam = batches.get(JetForgeRenderTypes.BEAM_TYPE);
            var glow = batches.get(JetForgeRenderTypes.GLOW);
            if (beam == null || glow == null) throw new AssertionError("Active Jet Forge did not emit both materials");
            int beams = finish(beam), untextured = finish(glow);
            if (beams < 100 || untextured < 4 || beams % 4 != 0 || untextured % 4 != 0) {
                throw new AssertionError("Incomplete active Jet Forge geometry: beam=" + beams + "; glow=" + untextured);
            }
            Singulo.LOGGER.info("SINGULO_ACTIVE_JET_FORGE_COMPLETE fancy embeddium={} beam={} glow={}",
                    ModList.get().isLoaded("embeddium"), beams, untextured);
        } finally {
            for (var builder : batches.values()) {
                if (builder.building()) finish(builder);
            }
            mc.options.graphicsMode().set(previous);
        }
    }

    private static int finish(BufferBuilder builder) {
        var built = builder.end();
        int count = built.drawState().vertexCount();
        built.release();
        return count;
    }
}