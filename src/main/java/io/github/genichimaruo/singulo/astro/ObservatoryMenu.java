package io.github.genichimaruo.singulo.astro;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 天文観測所の画面（0.26.0）。記録の一覧と、観測の様子、合わせる形のボタン。ボタンは、開いたときのコアがまだそこにあり、
 * 届く距離にいる、観戦者でない生きた人のときだけ効く。
 */
public class ObservatoryMenu extends BlockEntityMenu {
    public static final int WIDTH = 212, HEIGHT = 206;
    public static final int INV_X = GuiFrame.inventoryX(WIDTH), INV_Y = GuiFrame.inventoryY(HEIGHT), HOTBAR_Y = GuiFrame.hotbarY(HEIGHT);

    private final BlockPos pos;
    private final ContainerData data;

    public ObservatoryMenu(int id, Inventory inventory, BlockPos pos, ContainerData data) {
        super(SinguloMenus.OBSERVATORY.get(), id, inventory, pos);
        this.pos = pos;
        this.data = data;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INV_X + col * 18, HOTBAR_Y));
        }
        addDataSlots(data);
    }

    public static ObservatoryMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        return new ObservatoryMenu(id, inventory, buf.readBlockPos(), new SimpleContainerData(ObservatoryBlockEntity.D_COUNT));
    }

    public BlockPos pos() {
        return pos;
    }

    public int value(int index) {
        return data.get(index);
    }

    /** 開いたときのコア（なくなった・置き換わった・届かないなら null。サーバー）。 */
    @Nullable
    private ObservatoryBlockEntity observatory(Player player) {
        if (!super.stillValid(player) || !io.github.genichimaruo.singulo.multiblock.Blueprints.withinMenuReach(player, pos)) return null;
        return ownerEntity() instanceof ObservatoryBlockEntity be && !be.isRemoved() ? be : null;
    }

    @Override
    public boolean stillValid(Player player) {
        if (player.level().isClientSide()) return true;
        return observatory(player) != null;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player instanceof ServerPlayer sp) || sp.isSpectator() || !sp.isAlive() || !stillValid(player)) return false;
        if (io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity.locked(sp.level(), pos, sp)) return false;
        ObservatoryBlockEntity be = observatory(player);
        return be != null && be.button(id, sp);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
