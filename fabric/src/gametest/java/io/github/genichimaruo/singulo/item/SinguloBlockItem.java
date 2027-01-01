package io.github.genichimaruo.singulo.item;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

/**
 * Stage affects the tooltip only. The lamp uses vanilla BlockItem placement.
 * Horizon Vault's stack-specific VAULT_COUNT check is not applicable to lamps.
 */
public final class SinguloBlockItem extends BlockItem {
    private final int stage;

    public SinguloBlockItem(Block block, Properties properties, int stage) {
        super(block, properties);
        this.stage = stage;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        SinguloItem.addStageLine(tooltip, stage);
        if (stack.has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA)
                && Integer.valueOf(1).equals(stack.get(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE))) {
            tooltip.add(Component.translatable("tooltip.singulo.packed_device").withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        if (Boolean.TRUE.equals(stack.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.MIXED_SOURCE))) {
            tooltip.add(Component.translatable("tooltip.singulo.mixed_source")
                    .withStyle(net.minecraft.ChatFormatting.GREEN));
        }
    }
}
