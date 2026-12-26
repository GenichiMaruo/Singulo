package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Binds server-side slots and actions to the instance present when the menu opened. */
public abstract class BlockEntityMenu extends AbstractContainerMenu {
    private final BlockEntity menuOwner;

    protected BlockEntityMenu(MenuType<?> type, int id, Inventory inventory, BlockPos pos) {
        super(type, id);
        var level = inventory.player.level();
        menuOwner = LoadedChunks.blockEntity(level, pos);
    }

    /** 開いたときのブロックエンティティ（なければ null。サーバー）。 */
    protected BlockEntity ownerEntity() {
        return menuOwner;
    }

    @Override
    public boolean stillValid(Player player) {
        var level = player.level();
        return level.isClientSide() || menuOwner != null && !menuOwner.isRemoved() && menuOwner.getLevel() == level
                && LoadedChunks.blockEntity(level, menuOwner.getBlockPos()) == menuOwner;
    }
}
