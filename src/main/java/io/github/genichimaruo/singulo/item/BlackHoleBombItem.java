package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.reactor.BlackHoleBomb;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** ブラックホール爆弾: 右クリックで投げる。当たった所に6秒ほど小さなブラックホールが開く。 */
public class BlackHoleBombItem extends SinguloItem {
    public BlackHoleBombItem(Properties properties, int stage) {
        super(properties.stacksTo(16), stage, false);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(this) || player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        // 出現イベント中の再投擲も防ぐ。拒否された場合は待ち時間を戻し、消費や投擲音を発生させない。
        player.getCooldowns().addCooldown(this, 30);
        if (!BlackHoleBomb.launch(level, player, hand)) {
            player.getCooldowns().removeCooldown(this);
            return InteractionResultHolder.fail(player.getItemInHand(hand));
        }
        stack.shrink(player.getAbilities().instabuild ? 0 : 1);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_PEARL_THROW, SoundSource.PLAYERS, 0.6F, 0.5F);
        return InteractionResultHolder.consume(stack);
    }
}
