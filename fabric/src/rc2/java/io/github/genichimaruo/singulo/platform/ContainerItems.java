package io.github.genichimaruo.singulo.platform;

import io.github.genichimaruo.singulo.drone.DroneCrateItem;
import io.github.genichimaruo.singulo.item.SinguloBlockItem;
import net.minecraft.world.item.ItemStack;

/** Empty crates/vaults may nest. Packed ones must never create recursive payloads. */
public final class ContainerItems {
    private ContainerItems() {}

    public static boolean canFit(ItemStack stack) {
        if (stack.getItem() instanceof DroneCrateItem crate) return crate.canFitInsideContainerItems(stack);
        if (stack.getItem() instanceof SinguloBlockItem block) return block.canFitInsideContainerItems(stack);
        return stack.getItem().canFitInsideContainerItems();
    }

    public static boolean packed(ItemStack stack) {
        return (stack.getItem() instanceof DroneCrateItem || stack.getItem() instanceof SinguloBlockItem)
                && !canFit(stack);
    }
}
