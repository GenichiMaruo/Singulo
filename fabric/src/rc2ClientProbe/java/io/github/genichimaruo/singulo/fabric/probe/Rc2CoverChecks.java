package io.github.genichimaruo.singulo.fabric.probe;

import io.github.genichimaruo.singulo.block.MixedPanelGlassSlab;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.platform.MixedSlab;
import io.github.genichimaruo.singulo.platform.client.model.BakedModelWrapper;
import io.github.genichimaruo.singulo.platform.client.model.data.ModelData;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Exercise actual server snapshots, including a light source and a biome-tinted inlay. */
final class Rc2CoverChecks {
    private static final List<Block> MATERIALS = List.of(Blocks.OAK_PLANKS, Blocks.GLOWSTONE, Blocks.GRASS_BLOCK, Blocks.GLASS);

    static void place(ServerLevel world, BlockPos origin) {
        var frame = SinguloBlocks.COPPER_WIRE.get().defaultBlockState().setValue(ConduitCover.PROPERTY, ConduitCover.State.FRAME);
        for (int i = 0; i < MATERIALS.size(); ++i) {
            var pos = origin.west(i + 2);
            var material = MATERIALS.get(i).defaultBlockState();
            require(ConduitCover.accepts(material), "Unexpected inlay fixture " + material);
            world.setBlockAndUpdate(pos, frame);
            var holder = (ConduitCover.Holder) world.getBlockEntity(pos);
            holder.setCoverState(material);
            ConduitCover.settle(world.getBlockState(pos), world, pos);
        }
    }

    static boolean ready(Level world, BlockPos origin) {
        for (int i = 0; i < MATERIALS.size(); ++i) {
            var pos = origin.west(i + 2);
            if (ConduitCover.materialAt(world.getBlockState(pos), world, pos) != MATERIALS.get(i).defaultBlockState()) return false;
        }
        return world.getBlockState(origin.east(2)).is(SinguloBlocks.MIXED_PANEL_GLASS_SLAB.get());
    }

    static void verify(Minecraft client, BlockPos origin) {
        var world = client.level;
        var renderer = client.getBlockRenderer();
        for (int i = 0; i < MATERIALS.size(); ++i) {
            var pos = origin.west(i + 2);
            var material = MATERIALS.get(i).defaultBlockState();
            var state = world.getBlockState(pos);
            var model = (BakedModelWrapper) renderer.getBlockModel(state);
            var data = model.getModelData(world, pos, state, ModelData.EMPTY);
            var layer = ItemBlockRenderTypes.getChunkRenderType(material);
            var source = renderer.getBlockModel(material);
            var sprite = source.getQuads(material, Direction.UP, RandomSource.create(42)).getFirst().getSprite();
            var camera = model.forLayer(state, data, layer);
            require(model.getRenderTypes(state, RandomSource.create(42), data).contains(layer)
                    && model.getQuads(state, Direction.UP, RandomSource.create(42), data, layer).stream()
                        .anyMatch(quad -> quad.getSprite() == sprite)
                    && camera.getQuads(state, Direction.UP, RandomSource.create(42)).stream()
                        .anyMatch(quad -> quad.getSprite() == sprite), "Missing inlay texture " + material);
            if (ConduitCover.of(state) == ConduitCover.State.BLOCK) {
                boolean expected = material.getLightEmission() == 0 && source.useAmbientOcclusion();
                require(model.useAmbientOcclusion(state, data, layer) == expected && camera.useAmbientOcclusion() == expected,
                        "Incorrect ambient occlusion for " + material);
            }
            require(ConduitCover.lightEmission(state, world, pos) == material.getLightEmission(),
                    "Light source not synced for " + material);
            if (material.is(Blocks.GRASS_BLOCK)) {
                var colors = client.getBlockColors();
                int grass = colors.getColor(material, world, pos, 0);
                require(grass != -1 && colors.getColor(state, world, pos, 0) == grass, "Grass cover lost biome tint");
            }
            require(MixedSlab.sound(state, world, pos, client.player) == material.getSoundType()
                    && MixedSlab.sound(state, world, pos, null) == material.getSoundType(), "Wrong sound surface " + material);
        }

        var pos = origin.east(2);
        var slab = world.getBlockState(pos);
        for (boolean glassOnTop : new boolean[]{true, false}) {
            var mixed = slab.setValue(MixedPanelGlassSlab.GLASS_ON_TOP, glassOnTop);
            require(MixedSlab.soundState(mixed, world, pos, null) == MixedPanelGlassSlab.half(mixed, true),
                    "Break sound did not use the upper slab of " + mixed);
        }
    }

    private static void require(boolean result, String message) {
        if (!result) throw new IllegalStateException("Singulo RC2 cover probe: " + message);
    }
}
