package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.UsesData;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Default stage-one restoration balance; later machines will pay these stored uses. */
final class ControlUnitItem extends Item {
    private static final int MAX_USES = 16, MAX_REPAIRS = 3;
    private static final double REPAIR_WEAR = 0.75;

    ControlUnitItem() { super(new Properties().stacksTo(1)); }
    static int repairs(ItemStack stack) {
        UsesData data = stack.get(SinguloFabric.USES);
        return data == null ? 0 : data.repairs();
    }
    private static UsesData uses(ItemStack stack) { return stack.getOrDefault(SinguloFabric.USES, new UsesData(0, MAX_USES, 0)); }
    static boolean canSpend(ItemStack stack, int count) {
        return stack.is(SinguloFabric.CONTROL_UNIT) && stack.getCount() == 1 && uses(stack).remaining() >= count;
    }
    static ItemStack spend(ItemStack stack, int count) {
        var data = uses(stack);
        boolean depleted = data.remaining() == count;
        var result = depleted ? new ItemStack(SinguloFabric.DEGRADED_CONTROL_UNIT) : stack.copyWithCount(1);
        result.set(SinguloFabric.USES, depleted ? new UsesData(0, 0, data.repairs() + 1)
                : new UsesData(data.used() + count, data.max(), data.repairs()));
        return result;
    }

    static boolean canRestore(ItemStack input) {
        int repairs = repairs(input);
        return input.is(SinguloFabric.DEGRADED_CONTROL_UNIT) && input.getCount() == 1
                && repairs >= 0 && repairs <= MAX_REPAIRS;
    }
    static ItemStack restore(ItemStack input, ItemStack result) {
        int repairs = repairs(input);
        var unit = result.copyWithCount(1);
        unit.set(SinguloFabric.USES, new UsesData(0, Math.max(1, (int) Math.floor(MAX_USES * Math.pow(REPAIR_WEAR, repairs))), repairs));
        return unit;
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        var data = stack.getOrDefault(SinguloFabric.USES, new UsesData(0, MAX_USES, 0));
        tooltip.add(Component.translatable("tooltip.singulo.uses", data.remaining(), data.max()));
        if (data.repairs() > 0) tooltip.add(Component.translatable("tooltip.singulo.repairs", data.repairs(), MAX_REPAIRS));
    }
}
