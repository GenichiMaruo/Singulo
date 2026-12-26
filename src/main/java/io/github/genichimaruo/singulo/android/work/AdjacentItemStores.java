package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumMap;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

/** 隣の窓口は毎回調べる。同じ入れ物を包む表示だけを各面1つまで再利用する。 */
final class AdjacentItemStores {
    private record Entry(IItemHandler handler, IItemHandler view) {}

    private final BlockEntity owner;
    private final EnumMap<Direction, Entry> views = new EnumMap<>(Direction.class);

    AdjacentItemStores(BlockEntity owner) {
        this.owner = owner;
    }

    void clear() {
        views.clear();
    }

    IItemHandler get(Direction direction) {
        if (!(owner.getLevel() instanceof ServerLevel level) || owner.isRemoved()) return null;
        var target = LoadedChunks.blockEntity(level, owner.getBlockPos().relative(direction));
        var side = direction.getOpposite();
        // LazyOptional に監視役を登録すると、作業指令台だけが読み直されるたびに隣の入れ物に残る。
        var handler = target == null || target.isRemoved() ? null
                : target.getCapability(ForgeCapabilities.ITEM_HANDLER, side).orElse(null);
        if (handler != null && target instanceof AndroidStorageView storage) handler = storage.androidItems(side);
        if (handler == null) {
            views.remove(direction);
            return null;
        }
        var cached = views.get(direction);
        if (cached == null || cached.handler() != handler) {
            cached = new Entry(handler, ExtractableItems.of(handler));
            views.put(direction, cached);
        }
        return cached.view();
    }

    /**
     * pos の入れ物を、アンドロイドの素材置き場として見たもの（AndroidStorageView なら専用の見え方）。
     * どちらも、取り出せない欄は空に見せる（{@link ExtractableItems}）。
     */
    static IItemHandler androidView(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, Direction side, IItemHandler handler) {
        if (handler != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof AndroidStorageView view) {
            return ExtractableItems.of(view.androidItems(side));
        }
        return ExtractableItems.of(handler);
    }

}
