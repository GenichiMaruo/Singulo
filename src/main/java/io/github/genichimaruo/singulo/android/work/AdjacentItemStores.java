package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumMap;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

/** 各面につき1つ、隣の機械と窓口が有効な間だけ作業者向けの在庫表示を再利用する。 */
final class AdjacentItemStores {
    private record Entry(BlockEntity target, LazyOptional<IItemHandler> port, IItemHandler view) {}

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
        if (target == null || target.isRemoved()) {
            views.remove(direction);
            return null;
        }
        // 監視役を登録すると指令台を読み直すたびに隣に残る。明示的な無効化は isPresent で分かる。
        var cached = views.get(direction);
        if (cached != null && cached.target() == target && cached.port().isPresent()) return cached.view();

        var side = direction.getOpposite();
        var port = target.getCapability(ForgeCapabilities.ITEM_HANDLER, side);
        var handler = port.orElse(null);
        if (handler == null) {
            views.remove(direction);
            return null;
        }
        var view = ExtractableItems.of(target instanceof AndroidStorageView storage ? storage.androidItems(side) : handler);
        views.put(direction, new Entry(target, port, view));
        return view;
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
