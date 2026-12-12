package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.Property;

/** 記録できる状態のうち、建材1個で安全に設置できる状態だけを選ぶ。 */
public final class RecordedPlacement {
    private RecordedPlacement() {}

    /** null のマスも図面と投影に残し、仕上げはプレイヤーに任せる。 */
    @Nullable
    static BlockState placement(BlockState recorded) {
        if (RecordedStructure.ordinaryMaterial(recorded)) return recorded;
        var block = recorded.getBlock();
        if (!recorded.getFluidState().isEmpty() || !(block.asItem() instanceof BlockItem item)
                || item.getBlock() != block) return null;
        var namespace = BuiltInRegistries.BLOCK.getKey(block).getNamespace();
        if (namespace.equals(Singulo.MODID)) {
            if (!(block instanceof AbstractMachineBlock || block instanceof ConstructionScannerBlock
                    || block instanceof ConstructionStationBlock)) return null;
        } else if (!namespace.equals("minecraft") || !singleBlock(block, recorded)) {
            return null;
        }
        // 火・動作中・開閉・電源などの状態や内部データは持ち込まない。
        var fresh = orient(block.defaultBlockState(), recorded, BlockStateProperties.HORIZONTAL_FACING);
        return orient(fresh, recorded, BlockStateProperties.FACING);
    }

    private static boolean singleBlock(Block block, BlockState state) {
        if (block instanceof ChestBlock) return state.getValue(ChestBlock.TYPE) == ChestType.SINGLE;
        return block instanceof BarrelBlock || block instanceof EnderChestBlock || block instanceof ShulkerBoxBlock
                || block instanceof AbstractFurnaceBlock || block instanceof HopperBlock || block instanceof DispenserBlock
                || block instanceof CraftingTableBlock || block == Blocks.CRAFTER || block == Blocks.STONECUTTER
                || block == Blocks.CARTOGRAPHY_TABLE || block == Blocks.LOOM || block == Blocks.SMITHING_TABLE
                || block == Blocks.FLETCHING_TABLE || block == Blocks.GRASS_BLOCK || block == Blocks.PODZOL
                || block == Blocks.MYCELIUM || block == Blocks.MOSS_BLOCK || block == Blocks.MELON;
    }

    private static <T extends Comparable<T>> BlockState orient(BlockState fresh, BlockState original, Property<T> property) {
        return fresh.hasProperty(property) ? fresh.setValue(property, original.getValue(property)) : fresh;
    }

    public static boolean manual(BlockState state) {
        return !state.isAir() && placement(state) == null;
    }

    static boolean matches(BlockState want, BlockState have) {
        if (!want.is(have.getBlock())) return false;
        if (RecordedStructure.matches(want, have)) return true;
        var target = placement(want);
        return target != null && target == placement(have);
    }
}
