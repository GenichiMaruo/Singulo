package io.github.genichimaruo.singulo.android.work;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * 測量メガネ。頭に掛けると（右クリックか、防具の頭の欄へ）、手に持った範囲カード・作業位置カードの記録した場所が、世界の中に枠で見える。
 * 作業中のアンドロイドの頭の上の、今していることの印も、掛けているときだけ見える。
 *
 * <p>掛ける高さはピクセル単位で上下に変えられる（持ってスニークして使うと、高さを決める画面が開く）。高さはメガネに残り、
 * 頭に掛けた模型を高さごとに切り替える（アイテムの絵の切り替え {@code singulo:height}）ので、ほかの人にも同じ高さで見える。
 *
 * <p>0.26.0: 診断の表示（{@link #MODE_STANDARD} ほか）。ドローンの行き先、液体パイプの流れと詰まり、防衛設備の過密の範囲、
 * シールドの境目を切り替えて見る。表示はメガネに残る（調整の画面か、掛けたままキーで切り替える）。
 */
public class SurveyGlassesItem extends io.github.genichimaruo.singulo.compat.LegacyItem {
    /** 掛ける高さの範囲（ピクセル。上が正）。 */
    public static final int MIN_HEIGHT = -4, MAX_HEIGHT = 4;
    private static final String HEIGHT_KEY = "glasses_height";
    /** 診断の表示: 標準（カード・作業の印・パイプ）、ドローン、パイプ、防衛、シールド。 */
    public static final int MODE_STANDARD = 0, MODE_DRONES = 1, MODE_PIPES = 2, MODE_DEFENSE = 3, MODE_SHIELD = 4, MODES = 5;
    private static final String MODE_KEY = "survey_mode";

    public SurveyGlassesItem(Properties properties) {
        super(properties.stacksTo(1).component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setDamageOnHurt(false).build()));
    }

    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    public Holder<SoundEvent> getEquipSound() {
        return SoundEvents.ARMOR_EQUIP_GENERIC;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player.isSecondaryUseActive()) {
            if (level.isClientSide()) {
                io.github.genichimaruo.singulo.client.GlassesHeightScreen.open(hand);
            }
            return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
        }
        return player.getItemInHand(hand).get(DataComponents.EQUIPPABLE).swapWithEquipmentSlot(player.getItemInHand(hand), player);
    }

    /** 掛ける高さ（ピクセル。上が正）。 */
    public static int height(ItemStack stack) {
        var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        int h = data == null ? 0 : data.copyTag().getIntOr(HEIGHT_KEY, 0);
        return Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, h));
    }

    public static void setHeight(ItemStack stack, int height) {
        int h = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, height));
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stack, t -> {
            if (h == 0) {
                t.remove(HEIGHT_KEY);
            } else {
                t.putInt(HEIGHT_KEY, h);
            }
        });
    }

    /** 診断の表示（知らない値は標準）。 */
    public static int mode(ItemStack stack) {
        var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        int m = data == null ? 0 : data.copyTag().getIntOr(MODE_KEY, 0);
        return m >= 0 && m < MODES ? m : MODE_STANDARD;
    }

    public static void setMode(ItemStack stack, int mode) {
        int m = mode >= 0 && mode < MODES ? mode : MODE_STANDARD;
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stack, t -> {
            if (m == MODE_STANDARD) {
                t.remove(MODE_KEY);
            } else {
                t.putInt(MODE_KEY, m);
            }
        });
    }

    /** 掛けているメガネの診断の表示（掛けていなければ -1）。 */
    public static int wornMode(Player player) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        return head.getItem() instanceof SurveyGlassesItem ? mode(head) : -1;
    }

    /** アイテムの絵の切り替えの値（高さ MIN〜MAX を 0〜1 に）。 */
    public static float heightPredicate(ItemStack stack) {
        return (height(stack) - MIN_HEIGHT) / (float) (MAX_HEIGHT - MIN_HEIGHT);
    }

    /** この人が測量メガネを掛けているか。 */
    public static boolean wearing(Player player) {
        return player.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof SurveyGlassesItem;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.singulo.survey_glasses").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.singulo.survey_glasses.mode",
                Component.translatable("gui.singulo.glasses.mode." + mode(stack))).withStyle(ChatFormatting.AQUA));
        int h = height(stack);
        if (h != 0) {
            tooltip.add(Component.translatable("tooltip.singulo.survey_glasses.height", (h > 0 ? "+" : "") + h).withStyle(ChatFormatting.AQUA));
        }
        tooltip.add(Component.translatable("tooltip.singulo.survey_glasses.adjust").withStyle(ChatFormatting.DARK_GRAY));
    }
}
