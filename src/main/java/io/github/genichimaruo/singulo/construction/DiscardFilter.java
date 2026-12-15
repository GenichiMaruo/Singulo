package io.github.genichimaruo.singulo.construction;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloTags;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 廃棄フィルターモジュールが捨てる物。選び直すまでは、タグ singulo:station_discard の物を捨てる。
 * 入れていたMODを外してもモジュールごと読めなくならないよう、アイテムは名前で覚える。
 */
public record DiscardFilter(List<ResourceLocation> items) {
    public static final int LIMIT = 64;
    public static final Codec<DiscardFilter> CODEC = ResourceLocation.CODEC.listOf(0, LIMIT).xmap(DiscardFilter::new, DiscardFilter::items);
    public static final StreamCodec<ByteBuf, DiscardFilter> STREAM_CODEC = ResourceLocation.STREAM_CODEC
            .apply(ByteBufCodecs.list(LIMIT)).map(DiscardFilter::new, DiscardFilter::items);

    public DiscardFilter {
        items = List.copyOf(items);
    }

    private static ResourceLocation name(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }

    /** モジュールが捨てる物の一覧。 */
    static List<ResourceLocation> listed(ItemStack module) {
        var chosen = module.get(SinguloComponents.DISCARD_FILTER.get());
        if (chosen != null) return chosen.items;
        var items = new ArrayList<ResourceLocation>();
        for (var item : BuiltInRegistries.ITEM.getTagOrEmpty(SinguloTags.STATION_DISCARD)) items.add(name(item.value()));
        return items;
    }

    /** 名前やエンチャントなどの情報が付いた物は、一覧にあっても捨てない。 */
    static boolean matches(ItemStack module, ItemStack stack) {
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) return false;
        var chosen = module.get(SinguloComponents.DISCARD_FILTER.get());
        return chosen == null ? stack.is(SinguloTags.STATION_DISCARD) : chosen.items.contains(name(stack.getItem()));
    }

    /** 一覧に足す。もうあれば外す。いっぱいなら変えない。 */
    static boolean toggle(ItemStack module, Item item) {
        var items = new ArrayList<>(listed(module));
        if (!items.remove(name(item))) {
            if (items.size() >= LIMIT) return false;
            items.add(name(item));
        }
        module.set(SinguloComponents.DISCARD_FILTER.get(), new DiscardFilter(items));
        return true;
    }
}
