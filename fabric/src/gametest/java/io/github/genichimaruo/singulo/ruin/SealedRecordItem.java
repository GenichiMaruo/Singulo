package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** 封印記録（封印コンテナの特異点錠から）。右クリックで読むと、封印された記録が1つハンドブックに加わる。 */
final class SealedRecordItem extends SinguloItem {
    // v0.30.1 GeneratedContent.HIDDEN_RECORDS. Keep the hidden sequence in GameTest only.
    private static final List<String> HIDDEN_RECORDS = List.of("h01", "h02", "h03");

    SealedRecordItem(Properties properties) {
        super(properties, 5, false);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            String id = AncientRecords.learnNext(sp, HIDDEN_RECORDS);
            if (id == null) {
                sp.displayClientMessage(Component.translatable("message.singulo.hidden_records_complete"), true);
                return InteractionResultHolder.fail(stack);
            }
            sp.displayClientMessage(Component.translatable("message.singulo.record_read",
                    Component.translatable("record.singulo." + id + ".title")).withStyle(ChatFormatting.LIGHT_PURPLE), false);
            level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.7F);
            if (!sp.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
