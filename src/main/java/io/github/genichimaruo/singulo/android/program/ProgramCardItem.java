package io.github.genichimaruo.singulo.android.program;

import io.github.genichimaruo.singulo.registry.SinguloComponents;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * プログラムカード（0.24.0）。持って使うと、プログラムを書く画面が開く。アンドロイド組立ステーションのプログラムの欄に入れ、
 * 動き方を「プログラム」にすると、受け持つアンドロイドがその通りに動く。最初の行がコメント（{@code # …}）なら、それを説明として出す。
 */
public class ProgramCardItem extends Item {
    public ProgramCardItem(Properties properties) {
        super(properties);
    }

    public static boolean isCard(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ProgramCardItem;
    }

    /** 書いてある文（なければ空）。 */
    public static String source(ItemStack stack) {
        if (!isCard(stack)) return "";
        String text = stack.getOrDefault(SinguloComponents.PROGRAM.get(), "");
        return text.length() <= Program.MAX_SOURCE ? text : "";
    }

    public static void setSource(ItemStack stack, String source) {
        if (!isCard(stack) || source.length() > Program.MAX_SOURCE) return;
        if (source.isBlank()) {
            stack.remove(SinguloComponents.PROGRAM.get());
        } else {
            stack.set(SinguloComponents.PROGRAM.get(), source);
        }
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) {
            io.github.genichimaruo.singulo.client.ProgramEditorScreen.open(hand);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        String source = source(stack);
        if (source.isBlank()) {
            tooltip.accept(Component.translatable("tooltip.singulo.program_card.empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        String title = title(source);
        if (!title.isEmpty()) {
            tooltip.accept(Component.literal(title).withStyle(ChatFormatting.AQUA));
        }
        long lines = source.lines().filter(l -> !l.isBlank()).count();
        tooltip.accept(Component.translatable("tooltip.singulo.program_card.lines", lines).withStyle(ChatFormatting.GRAY));
        ProgramError e = checked(source);
        if (e != null) {
            tooltip.accept(e.describe().copy().withStyle(ChatFormatting.RED));
        }
    }

    /** 説明は毎フレーム作り直すので、最後に確かめた文の結果を覚えておく。 */
    private static String lastChecked = "";
    @javax.annotation.Nullable
    private static ProgramError lastError;

    @javax.annotation.Nullable
    private static synchronized ProgramError checked(String source) {
        if (!source.equals(lastChecked)) {
            lastChecked = source;
            lastError = Program.check(source);
        }
        return lastError;
    }

    /** 最初の行のコメント（{@code # } を除いたもの。なければ空）。 */
    public static String title(String source) {
        for (String line : source.lines().toList()) {
            String s = line.strip();
            if (s.isEmpty()) {
                continue;
            }
            return s.startsWith("#") ? s.substring(1).strip() : "";
        }
        return "";
    }
}
