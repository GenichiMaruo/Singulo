package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumMap;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 作業のブロックの隣（6方向）の入れ物を覚えておく（毎回探し直さない）。入れ物が置かれた・壊されたときの付け替えは NeoForge に任せる。
 * 覚えるのは入れ物そのものなので、中身の数はいつも今のもの。
 */
final class AdjacentItemStores {
    private final BlockEntity owner;
    private final EnumMap<Direction, BlockCapabilityCache<IItemHandler, Direction>> caches = new EnumMap<>(Direction.class);
    /** 通常の窓口の参照が同じでも、無効化通知でアンドロイド用の見え方を引き直す。 */
    private final EnumMap<Direction, IItemHandler> views = new EnumMap<>(Direction.class);

    AdjacentItemStores(BlockEntity owner) {
        this.owner = owner;
    }

    /** 覚えた入れ物を忘れる（持ち主が外された・戻ったとき）。 */
    void clear() {
        views.clear();
        caches.clear();
    }

    /** direction の隣の入れ物（なければ null）。 */
    IItemHandler get(Direction direction) {
        if (!(owner.getLevel() instanceof ServerLevel level) || owner.isRemoved()) {
            return null;
        }
        var cache = caches.get(direction);
        if (cache == null || cache.level() != level) {
            views.remove(direction);
            cache = BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, level,
                    owner.getBlockPos().relative(direction), direction.getOpposite(),
                    () -> !owner.isRemoved() && owner.getLevel() == level, () -> views.remove(direction));
            caches.put(direction, cache);
        }
        var pos = cache.pos();
        if (views.containsKey(direction)) return LoadedChunks.at(level, pos) ? views.get(direction) : null;
        var block = LoadedChunks.target(level, pos);
        if (block == null) return null;
        var handler = cache.getCapability();
        var view = block.connected() ? androidView(level, pos, direction.getOpposite(), handler) : null;
        if (owner.isRemoved() || !block.connected()) {
            // 照会中の交換は、次回も古い窓口を返さないようキャッシュごと破棄する。
            caches.remove(direction, cache);
            return null;
        }
        views.put(direction, view);
        return view;
    }

    /**
     * pos の入れ物を、アンドロイドの素材置き場として見たもの（AndroidStorageView なら専用の見え方）。
     * どちらも、取り出せない欄は空に見せる（{@link ExtractableItems}）。
     */
    static IItemHandler androidView(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, Direction side, IItemHandler handler) {
        if (handler != null && level.getBlockEntity(pos) instanceof AndroidStorageView view) {
            return ExtractableItems.of(view.androidItems(side));
        }
        return ExtractableItems.of(handler);
    }
}
