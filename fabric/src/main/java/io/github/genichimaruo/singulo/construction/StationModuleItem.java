package io.github.genichimaruo.singulo.construction;

import java.util.List;
import java.util.EnumMap;
import java.util.Map;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** 建設ステーションと露天採掘ステーションに積むモジュール。 */
public class StationModuleItem extends Item {
    public enum Kind {
        /** 作業中のアンドロイドを、ステーションの電力で充電し続ける。重ねても速くならないので1台に1つ。 */
        WIRELESS_POWER("wireless_power_module", 1, false),
        /** 採掘・撤去の動作を速くする。 */
        MINING_SPEED("mining_speed_module", 4, false),
        /** アンドロイドが足場を使わず、浮いたまま掘る。 */
        ANTIGRAVITY("antigravity_module", 1, true),
        /** 丸石や土など、選んだ物を収納へ入れずに捨てる。 */
        DISCARD_FILTER("discard_filter_module", 1, true),
        /** 地形を残し、鉱石だけを地表から抜き取る。 */
        ORE_EXTRACTION("ore_extraction_module", 1, true),
        /** 廃棄フィルターの上位。選んだ物を捨てる代わりに、質量ペレットへ変える。 */
        MASS_PELLET("mass_pellet_module", 1, true);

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

        /** 要らない物を選ぶ設定を持つか。 */
        public boolean filters() { return this == DISCARD_FILTER || this == MASS_PELLET; }

        /** 同じ枠を取り合うか。要らない物の扱いは1台に1つに決める。 */
        boolean rivals(Kind other) { return this == other || filters() && other.filters(); }
    }

    private static final int NAMES_PER_LINE = 3, LINES = 5;
    public final Kind kind;

    public StationModuleItem(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public static StationModuleItem registerOreExtraction() {
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(Kind.ORE_EXTRACTION.id),
                new StationModuleItem(Kind.ORE_EXTRACTION, new Properties()));
    }

    /** Only the other module kinds and filter component are exclusive to GameTest. */
    public static Map<Kind, StationModuleItem> registerIsolated() {
        DiscardFilter.register();
        var values = new EnumMap<Kind, StationModuleItem>(Kind.class);
        for (var kind : Kind.values()) {
            if (kind == Kind.ORE_EXTRACTION) {
                values.put(kind, SinguloFabric.ORE_EXTRACTION_MODULE);
                continue;
            }
            values.put(kind, Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(kind.id),
                    new StationModuleItem(kind, kind.filters() ? new Properties().stacksTo(1) : new Properties())));
        }
        return Map.copyOf(values);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = "tooltip.singulo." + kind.id;
        tooltip.add((switch (kind) {
            case MINING_SPEED -> Component.translatable(key, StationModules.speedBonus(), StationModules.SPEED_FE_PERCENT);
            case ORE_EXTRACTION -> Component.translatable(key, StationModules.ORE_TICKS, StationModules.ORE_FE);
            default -> Component.translatable(key);
        }).withStyle(ChatFormatting.GRAY));
        if (kind == Kind.MASS_PELLET) tooltip.add(Component.translatable(key + ".mass").withStyle(ChatFormatting.GRAY));
        if (kind.filters()) listed(key, stack, tooltip);
        tooltip.add(Component.translatable("tooltip.singulo.station_module." + (kind.pitOnly ? "pit_slot" : "slot"), kind.limit)
                .withStyle(ChatFormatting.DARK_GRAY));
        if (kind == Kind.MASS_PELLET) tooltip.add(Component.translatable(key + ".exclusive").withStyle(ChatFormatting.DARK_GRAY));
    }

    private static void listed(String key, ItemStack stack, List<Component> tooltip) {
        tooltip.add(Component.translatable("tooltip.singulo.discard_filter_module.edit").withStyle(ChatFormatting.GRAY));
        var filter = DiscardFilter.of(stack);
        var names = filter.items().stream().map(Item::getDescription).toList();
        tooltip.add(Component.translatable(key + "." + (names.isEmpty() ? "empty" : filter.whitelist() ? "whitelist" : "blacklist"))
                .withStyle(ChatFormatting.DARK_AQUA));
        int shown = Math.min(names.size(), NAMES_PER_LINE * LINES);
        for (int i = 0; i < shown; i += NAMES_PER_LINE) {
            var line = Component.literal("· ");
            for (int j = i; j < Math.min(shown, i + NAMES_PER_LINE); j++) line.append(j == i ? "" : " / ").append(names.get(j));
            tooltip.add(line.withStyle(ChatFormatting.DARK_AQUA));
        }
        if (names.size() > shown) tooltip.add(Component.literal("+" + (names.size() - shown)).withStyle(ChatFormatting.DARK_AQUA));
    }
}
