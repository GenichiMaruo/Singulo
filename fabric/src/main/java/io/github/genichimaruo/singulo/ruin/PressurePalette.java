package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.ruin.lab.PressureGlassBlock;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import java.util.List;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** Original pressure-room materials. Registration alone does not enable any facility worldgen. */
public final class PressurePalette {
    static PressureHullBlock HULL, HATCH;
    static PressureGlassBlock GLASS;

    private PressurePalette() {}

    public static void register(List<Item> creativeItems) {
        HULL = register("pressure_hull", new PressureHullBlock(properties(MapColor.COLOR_GRAY, 75.0F, SoundType.NETHERITE_BLOCK)));
        HATCH = register("welded_hatch", new PressureHullBlock(properties(MapColor.METAL, 20.0F, SoundType.NETHERITE_BLOCK)));
        GLASS = register("pressure_glass", new PressureGlassBlock(properties(MapColor.NONE, 75.0F, SoundType.GLASS)
                .noOcclusion().isValidSpawn((s, l, p, e) -> false).isRedstoneConductor((s, l, p) -> false)
                .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));
        creativeItems.addAll(List.of(HULL.asItem(), GLASS.asItem(), HATCH.asItem()));
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, expected, entity) -> {
            if (!(expected.getBlock() instanceof PressureHullBlock)) return true;
            if (!world.isLoaded(pos) || !world.getBlockState(pos).equals(expected)) return false;
            return !PressureHullBlock.isSealed(expected) || player != null && player.isCreative();
        });
    }

    public static PressureGlassBlock glass() { return GLASS; }

    private static BlockBehaviour.Properties properties(MapColor color, float strength, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(strength, 3_600_000.0F)
                .requiresCorrectToolForDrops().sound(sound).pushReaction(PushReaction.BLOCK);
    }

    private static <T extends PressureHullBlock> T register(String name, T block) {
        var id = SinguloFabric.id(name);
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()) {
            @Override public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context,
                    java.util.List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
                super.appendHoverText(stack, context, tooltip, flag);
                SinguloItem.addStageLine(tooltip, 1);
            }
        });
        return block;
    }
}
