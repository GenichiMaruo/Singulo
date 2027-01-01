package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.ruin.FactoryConveyorBlock;
import io.github.genichimaruo.singulo.ruin.lab.InstrumentPanelBlock;
import io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock;
import io.github.genichimaruo.singulo.ruin.lab.LabFacingBlock;
import io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock;
import io.github.genichimaruo.singulo.ruin.lab.LabTerminalBlock;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Original passive lab palette, independent of the future LabPower/encounter controller. */
final class LabFacilityPalette {
    private LabFacilityPalette() {}

    static void register(List<Item> tab) {
        for (String id : List.of("lab_panel", "lab_panel_lined", "lab_tiles", "control_cabinet", "coolant_cladding")) {
            register(tab, id, new Block(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                    .strength(8, 30).requiresCorrectToolForDrops().sound(SoundType.METAL)));
        }
        register(tab, "lab_frame", new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
                .strength(8, 30).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK)));
        register(tab, "dial_panel", new InstrumentPanelBlock(decor(SoundType.METAL)
                .requiresCorrectToolForDrops().lightLevel(s -> 2)));
        register(tab, "mimic_panel", new InstrumentPanelBlock(decor(SoundType.METAL)
                .requiresCorrectToolForDrops().lightLevel(s -> 4)));
        fitting(tab, "annunciator_panel", Shapes.block(), 4);
        fitting(tab, "operator_desk", Block.box(0, 0, 0, 16, 14, 16), 1);
        fitting(tab, "operator_chair", Block.box(2, 0, 2, 14, 9, 14), 0);
        register(tab, "paper_stack", new LabDecorBlock(decor(SoundType.WOOL).strength(.3F),
                Block.box(3, 0, 3, 13, 5, 13), null, null));
        register(tab, "trash_bin", new LabDecorBlock(decor(SoundType.METAL),
                Block.box(4, 0, 4, 12, 10, 12), null, null));
        register(tab, "server_rack", new LabFacingBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                .strength(4, 9).requiresCorrectToolForDrops().sound(SoundType.METAL)
                .lightLevel(s -> s.getValue(LabFacingBlock.POWERED) ? 4 : 0)));
        register(tab, "facility_light", new LabPoweredBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                .strength(3, 9).requiresCorrectToolForDrops().sound(SoundType.GLASS)
                .lightLevel(s -> s.getValue(LabPoweredBlock.POWERED) ? 15 : 0), true));
        register(tab, "emergency_light", new LabPoweredBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED)
                .strength(3, 9).requiresCorrectToolForDrops().sound(SoundType.GLASS)
                .lightLevel(s -> s.getValue(LabPoweredBlock.POWERED) ? 0 : 7)));
        register(tab, "lab_reactor_core", new LabPoweredBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE)
                .strength(8, 30).requiresCorrectToolForDrops().sound(SoundType.METAL)
                .lightLevel(s -> s.getValue(LabPoweredBlock.POWERED) ? 15 : 3)));
        register(tab, "power_conduit", new LabPoweredBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN)
                .strength(8, 30).requiresCorrectToolForDrops().sound(SoundType.METAL)
                .lightLevel(s -> s.getValue(LabPoweredBlock.POWERED) ? 10 : 0), true));
        register(tab, "lab_terminal", new LabTerminalBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                .strength(4, 9).requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(s -> 4)));
        register(tab, "factory_conveyor", new FactoryConveyorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
                .strength(2, 6).sound(SoundType.METAL)));
    }

    private static BlockBehaviour.Properties decor(SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(1, 3).sound(sound).noOcclusion();
    }

    private static void fitting(List<Item> tab, String id, VoxelShape shape, int light) {
        register(tab, id, new LabDecorBlock(decor(SoundType.METAL).requiresCorrectToolForDrops()
                .lightLevel(s -> light), shape, null, null));
    }

    private static void register(List<Item> tab, String name, Block block) {
        var id = SinguloFabric.id(name);
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        tab.add(Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext context,
                    List<Component> tooltip, TooltipFlag flag) {
                super.appendHoverText(stack, context, tooltip, flag);
                SinguloItem.addStageLine(tooltip, 1);
            }
        }));
    }
}
