package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.reactor.BlackHoleBomb;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** ブラックホール爆弾: 右クリックで投げる。当たった所に6秒ほど小さなブラックホールが開く。 */
public class BlackHoleBombItem extends SinguloItem {
    public BlackHoleBombItem(Properties properties, int stage) {
        super(properties.stacksTo(16), stage, false);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        var cooldowns = player.getCooldowns();
        if (!stack.is(this) || cooldowns.isOnCooldown(stack)) return io.github.genichimaruo.singulo.compat.Interactions.fail(stack);
        if (level.isClientSide()) return io.github.genichimaruo.singulo.compat.Interactions.success(stack);
        // 出現イベント中の再投擲も防ぐ。拒否された場合は待ち時間を戻し、消費や投擲音を発生させない。
        var group = cooldowns.getCooldownGroup(stack);
        cooldowns.addCooldown(group, 30);
        if (!BlackHoleBomb.launch(level, player, hand)) {
            cooldowns.removeCooldown(group);
            return io.github.genichimaruo.singulo.compat.Interactions.fail(player.getItemInHand(hand));
        }
        stack.consume(1, player);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_PEARL_THROW, SoundSource.PLAYERS, 0.6F, 0.5F);
        return io.github.genichimaruo.singulo.compat.Interactions.consume(stack);
    }
}
