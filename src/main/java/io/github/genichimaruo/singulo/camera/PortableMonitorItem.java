package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.item.SinguloItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** 端末を持っている間だけ、プレイヤーの現在位置で受信する。 */
public final class PortableMonitorItem extends SinguloItem {
    public PortableMonitorItem(Properties properties, int stage) {
        super(properties.stacksTo(1), stage, false);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) io.github.genichimaruo.singulo.client.MonitorScreen.open(hand);
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(stack, level.isClientSide());
    }
}
