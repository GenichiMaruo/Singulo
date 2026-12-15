package io.github.genichimaruo.singulo.construction;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** 建設ステーションと露天採掘ステーションに積むモジュール。 */
public class StationModuleItem extends Item {
    public enum Kind {
        /** 作業中の護衛を、ステーションの電力で充電し続ける。重ねても速くならないので1台に1つ。 */
        WIRELESS_POWER("wireless_power_module", 1, false),
        /** 採掘・撤去の動作を速くする。 */
        MINING_SPEED("mining_speed_module", 4, false),
        /** 護衛が足場を使わず、浮いたまま掘る。 */
        ANTIGRAVITY("antigravity_module", 1, true),
        /** 丸石や土など、選んだ物を収納へ入れずに捨てる。 */
        DISCARD_FILTER("discard_filter_module", 1, true),
        /** 地形を残し、鉱石だけを地表から抜き取る。 */
        ORE_EXTRACTION("ore_extraction_module", 1, true);

        public final String id;
        /** 1台に積める数。 */
        public final int limit;
        /** 露天採掘ステーションだけで使える。 */
        public final boolean pitOnly;

        Kind(String id, int limit, boolean pitOnly) {
            this.id = id;
            this.limit = limit;
            this.pitOnly = pitOnly;
        }
    }

    private static final int NAMES_PER_LINE = 3, LINES = 5;
    public final Kind kind;

    public StationModuleItem(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    /** 廃棄フィルターに、カーソルで持った物を右クリックで重ねると、捨てる物の一覧に足したり外したりする。持った物は減らない。 */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack held, Slot slot, ClickAction action, Player player, SlotAccess access) {
        if (kind != Kind.DISCARD_FILTER || action != ClickAction.SECONDARY || held.isEmpty() || held.getItem() instanceof StationModuleItem
                || !slot.allowModification(player)) return false;
        if (DiscardFilter.toggle(stack, held.getItem())) player.playSound(SoundEvents.BUNDLE_INSERT, 0.8F, 1);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = "tooltip.singulo." + kind.id;
        tooltip.add((switch (kind) {
            case MINING_SPEED -> Component.translatable(key, StationModules.speedBonus(), StationModules.SPEED_FE_PERCENT);
            case ORE_EXTRACTION -> Component.translatable(key, StationModules.ORE_TICKS, StationModules.ORE_FE);
            default -> Component.translatable(key);
        }).withStyle(ChatFormatting.GRAY));
        if (kind == Kind.DISCARD_FILTER) discarded(stack, tooltip);
        tooltip.add(Component.translatable("tooltip.singulo.station_module." + (kind.pitOnly ? "pit_slot" : "slot"), kind.limit)
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    private static void discarded(ItemStack stack, List<Component> tooltip) {
        tooltip.add(Component.translatable("tooltip.singulo.discard_filter_module.edit").withStyle(ChatFormatting.GRAY));
        var names = DiscardFilter.listed(stack).stream().flatMap(id -> BuiltInRegistries.ITEM.getOptional(id).stream())
                .map(Item::getDescription).toList();
        if (names.isEmpty()) tooltip.add(Component.translatable("tooltip.singulo.discard_filter_module.empty").withStyle(ChatFormatting.DARK_AQUA));
        int shown = Math.min(names.size(), NAMES_PER_LINE * LINES);
        for (int i = 0; i < shown; i += NAMES_PER_LINE) {
            var line = Component.literal("· ");
            for (int j = i; j < Math.min(shown, i + NAMES_PER_LINE); j++) line.append(j == i ? "" : " / ").append(names.get(j));
            tooltip.add(line.withStyle(ChatFormatting.DARK_AQUA));
        }
        if (names.size() > shown) tooltip.add(Component.literal("+" + (names.size() - shown)).withStyle(ChatFormatting.DARK_AQUA));
    }
}
