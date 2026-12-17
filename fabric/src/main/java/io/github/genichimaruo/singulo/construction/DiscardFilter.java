package io.github.genichimaruo.singulo.construction;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 廃棄フィルターモジュールの設定。質量ペレット変換モジュールも同じ形で持つ。ブラックリストは一覧の物を捨て、ホワイトリストは一覧の物だけを残す。
 * 切り替えた途端に意味が逆になって大事な物を捨てないよう、一覧はモードごとに持つ。
 * 入れていたMODを外してもモジュールごと読めなくならないよう、アイテムは名前で覚える。
 *
 * @param discarded ブラックリスト。選び直すまでは空で、タグ singulo:station_discard の物を捨てる
 * @param kept ホワイトリスト。空の間は何も捨てない
 */
public record DiscardFilter(boolean whitelist, Optional<List<ResourceLocation>> discarded, List<ResourceLocation> kept) {
    /** 1つの一覧に入る種類。 */
    public static final int LIMIT = 55;
    public static final TagKey<Item> STATION_DISCARD = TagKey.create(Registries.ITEM, SinguloFabric.id("station_discard"));
    public static final DiscardFilter DEFAULT = new DiscardFilter(false, Optional.empty(), List.of());
    private static final Codec<List<ResourceLocation>> LIST = ResourceLocation.CODEC.listOf();
    /** ブラックリストだけを並べていた頃のモジュールも読む。 */
    public static final Codec<DiscardFilter> CODEC = Codec.withAlternative(RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("whitelist", false).forGetter(DiscardFilter::whitelist),
            LIST.optionalFieldOf("discard").forGetter(DiscardFilter::discarded),
            LIST.optionalFieldOf("keep", List.of()).forGetter(DiscardFilter::kept)).apply(i, DiscardFilter::new)),
            LIST, list -> new DiscardFilter(false, Optional.of(list), List.of()));
    private static final StreamCodec<ByteBuf, List<ResourceLocation>> STREAM_LIST = ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list(LIMIT));
    public static final StreamCodec<ByteBuf, DiscardFilter> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, DiscardFilter::whitelist,
            ByteBufCodecs.optional(STREAM_LIST), DiscardFilter::discarded, STREAM_LIST, DiscardFilter::kept, DiscardFilter::new);

    static final DataComponentType<DiscardFilter> COMPONENT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            SinguloFabric.id("discard_filter"), DataComponentType.<DiscardFilter>builder()
                    .persistent(CODEC).networkSynchronized(STREAM_CODEC).build());

    static void register() { }

    public DiscardFilter {
        discarded = discarded.map(DiscardFilter::clip);
        kept = clip(kept);
    }

    private static List<ResourceLocation> clip(List<ResourceLocation> items) {
        return items.stream().distinct().limit(LIMIT).toList();
    }

    private static ResourceLocation name(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }

    public static DiscardFilter of(ItemStack module) {
        return module.getOrDefault(COMPONENT, DEFAULT);
    }

    void save(ItemStack module) {
        if (equals(DEFAULT)) module.remove(COMPONENT);
        else module.set(COMPONENT, this);
    }

    /** 今のモードの一覧。 */
    private List<ResourceLocation> listed() {
        if (whitelist) return kept;
        return discarded.orElseGet(() -> {
            var items = new ArrayList<ResourceLocation>();
            for (var item : BuiltInRegistries.ITEM.getTagOrEmpty(STATION_DISCARD)) items.add(name(item.value()));
            return clip(items);
        });
    }

    /** 今のモードの一覧のうち、今あるアイテム。 */
    public List<Item> items() {
        return listed().stream().flatMap(id -> BuiltInRegistries.ITEM.getOptional(id).stream()).toList();
    }

    /** 今のモードの一覧を、初めの状態から変えているか。 */
    public boolean changed() {
        return whitelist ? !kept.isEmpty() : discarded.isPresent();
    }

    private DiscardFilter with(List<ResourceLocation> items) {
        return whitelist ? new DiscardFilter(true, discarded, items) : new DiscardFilter(false, Optional.of(items), kept);
    }

    DiscardFilter mode(boolean whitelist) {
        return new DiscardFilter(whitelist, discarded, kept);
    }

    DiscardFilter reset() {
        return whitelist ? with(List.of()) : new DiscardFilter(false, Optional.empty(), kept);
    }

    DiscardFilter clear() {
        return with(List.of());
    }

    /** 一覧がいっぱいのときだけ、外したMODの見えない項目を1つ置き換える。 */
    DiscardFilter add(Item item) {
        var items = new ArrayList<>(listed());
        if (items.contains(name(item))) return this;
        if (items.size() >= LIMIT) {
            int i = 0;
            while (i < items.size() && BuiltInRegistries.ITEM.containsKey(items.get(i))) i++;
            if (i == items.size()) return this;
            items.remove(i);
        }
        items.add(name(item));
        return with(items);
    }

    DiscardFilter remove(Item item) {
        var items = new ArrayList<>(listed());
        return items.remove(name(item)) ? with(items) : this;
    }

    /** データパックで初期値が増えても、画面に並ぶ先頭の55種類だけを対象にする。 */
    static boolean defaultDiscards(HolderSet<Item> tag, ItemStack stack) {
        if (!stack.is(tag)) return false;
        if (tag.size() <= LIMIT) return true;
        for (int i = 0; i < LIMIT; i++) if (stack.is(tag.get(i))) return true;
        return false;
    }

    /** 捨てる物か。名前やエンチャントなどの情報が付いた物は、どちらのモードでも捨てない。 */
    boolean discards(ItemStack stack) {
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) return false;
        if (!whitelist && discarded.isEmpty()) {
            var tag = BuiltInRegistries.ITEM.getTag(STATION_DISCARD).orElse(null);
            return tag != null && defaultDiscards(tag, stack);
        }
        var name = name(stack.getItem());
        if (!whitelist) return discarded.orElseThrow().contains(name);
        // 残す物のMODを外したときに、全部を捨て始めないようにする。
        return !kept.contains(name) && kept.stream().anyMatch(BuiltInRegistries.ITEM::containsKey);
    }
}
