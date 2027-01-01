package io.github.genichimaruo.singulo.fabric.probe;

import io.github.genichimaruo.singulo.client.RayleighLighting;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.lab.RayleighLightListener;
import io.github.genichimaruo.singulo.ruin.lab.RayleighSky;
import net.fabricmc.fabric.impl.client.indigo.renderer.aocalc.AoCalculator;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;

/** A sealed cell under a night panel has public SKY=15, natural sky=0 and artificial brightness=6. */
final class Rc2SkyCheck {
    static void place(ServerLevel world, BlockPos sample) {
        world.setBlockAndUpdate(sample, Blocks.AIR.defaultBlockState());
        for (var direction : Direction.values()) {
            if (direction != Direction.UP) world.setBlockAndUpdate(sample.relative(direction), Blocks.STONE.defaultBlockState());
        }
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                .setValue(ArtificialSkyPanelBlock.SKY, ArtificialSkyPanelBlock.Sky.NIGHT)
                .setValue(ArtificialSkyPanelBlock.LIT, true);
        world.setBlockAndUpdate(sample.above(), panel);
    }

    static boolean ready(Level world, BlockPos sample) {
        var listener = world.getLightEngine().getLayerListener(LightLayer.SKY);
        return listener instanceof RayleighLightListener sky && sky.nativeLight().getLightValue(sample) == 0
                && RayleighSky.light(world, sample) == 6;
    }

    static void verify(Level world, BlockPos sample) {
        var state = world.getBlockState(sample);
        int vanilla = LevelRenderer.getLightColor(world, sample);
        int smooth = AoCalculator.getLightmapCoordinates(world, state, sample);
        int face = RayleighLighting.faceLight(RayleighSky.snapshot(world), sample.below(), 2, 4, 2, Direction.UP);
        if (world.getBrightness(LightLayer.SKY, sample) != 15 || vanilla >>> 16 != (6 << 8)
                || smooth != (vanilla & ~RayleighLighting.NOON) || face != 6 << 24) {
            throw new IllegalStateException("Artificial light leaked into the sky interpolation: vanilla="
                    + Integer.toHexString(vanilla) + " smooth=" + Integer.toHexString(smooth) + " face=" + Integer.toHexString(face));
        }
    }
}
