package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.HashSet;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Check the actual model layers and the empty update sent when a cable inlay is removed. */
final class CameraSmokeCovers {
    private final Block[] cables = {SinguloBlocks.VIDEO_CABLE.get(), SinguloBlocks.SKY_PANEL_CABLE.get()};
    private final Block[] inlays = {Blocks.GLASS, Blocks.OAK_PLANKS};
    private final BlockPos start;
    private CompletableFuture<Void> pending;
    private int stage;

    CameraSmokeCovers(Minecraft mc) {
        start = mc.player.blockPosition().above(3);
        update(mc, false);
    }

    private void update(Minecraft mc, boolean remove) {
        var server = mc.getSingleplayerServer();
        pending = CompletableFuture.runAsync(() -> {
            var level = server.overworld();
            for (int i = 0; i < cables.length; i++) {
                var pos = start.east(i);
                if (remove) {
                    ConduitCover.takeOne(level, pos);
                } else {
                    var inlay = inlays[i].defaultBlockState();
                    level.setBlockAndUpdate(pos, cables[i].defaultBlockState()
                            .setValue(ConduitCover.PROPERTY, ConduitCover.stateFor(inlay)));
                    // An isolated cable has only end caps. Add a real connection to exercise the arm too.
                    level.setBlockAndUpdate(pos.south(), cables[i].defaultBlockState());
                    ((ConduitCover.Holder) level.getBlockEntity(pos)).setCoverState(inlay);
                }
            }
        }, server);
    }

    boolean step(Minecraft mc) {
        if (!pending.isDone()) return false;
        pending.join();
        for (int i = 0; i < cables.length; i++) {
            var pos = start.east(i);
            var state = mc.level.getBlockState(pos);
            var inlay = inlays[i].defaultBlockState();
            if (!state.is(cables[i]) || ConduitCover.of(state) != (stage == 0
                    ? ConduitCover.stateFor(inlay) : ConduitCover.State.FRAME)) return false;
            var model = mc.getBlockRenderer().getBlockModel(state);
            var data = model.getModelData(mc.level, pos, state, mc.level.getModelData(pos));
            if (data.get(ConduitCover.MODEL_STATE) != (stage == 0 ? inlay : null)) return false;
            var textures = new HashSet<String>();
            var random = RandomSource.create(0);
            for (var layer : model.getRenderTypes(state, random, data)) {
                for (int face = -1; face < 6; face++) {
                    Direction side = face < 0 ? null : Direction.from3DDataValue(face);
                    for (var quad : model.getQuads(state, side, random, data, layer)) {
                        textures.add(quad.getSprite().contents().name().getPath());
                    }
                }
            }
            boolean frame = stage == 1 || i == 0;
            String wire = i == 0 ? "block/video_cable" : "block/sky_panel_cable";
            if (textures.contains("block/cover_frame") != frame || textures.contains(wire) != frame
                    || textures.contains(wire + "_end") != frame
                    || textures.contains(i == 0 ? "block/glass" : "block/oak_planks") != (stage == 0)) {
                throw new AssertionError("incorrect cable cover textures " + textures);
            }
        }
        if (stage++ == 1) return true;
        update(mc, true);
        return false;
    }
}
