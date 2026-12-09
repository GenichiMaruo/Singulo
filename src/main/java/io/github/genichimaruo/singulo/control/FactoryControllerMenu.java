package io.github.genichimaruo.singulo.control;

import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.android.work.WorkLocationCardItem;
import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * 制御ターミナルの画面（0.26.0）。左上にプログラムカード、その下に場所（作業位置カード）8枚。ボタンは動かす・止める、もう一度、
 * 変数の見張り。どれも、開いたときのブロックエンティティがまだそこにあり、届く距離にいて、持ち主かその仲間のときだけ効く。
 */
public class FactoryControllerMenu extends BlockEntityMenu {
    public static final int WIDTH = 194, HEIGHT = 206;
    public static final int CARD_X = 12, CARD_Y = 24, POINT_X = 12, POINT_Y = 50;
    public static final int INV_X = GuiFrame.inventoryX(WIDTH), INV_Y = GuiFrame.inventoryY(HEIGHT), HOTBAR_Y = GuiFrame.hotbarY(HEIGHT);

    private final BlockPos pos;
    private final ContainerData data;
    /** 変数の見張りを頼まれているか（サーバー）。 */
    private boolean watching;

    public FactoryControllerMenu(int id, Inventory inventory, BlockPos pos, IItemHandler items, ContainerData data) {
        super(SinguloMenus.FACTORY_CONTROLLER.get(), id, inventory, pos);
        this.pos = pos;
        this.data = data;
        addSlot(new SlotItemHandler(items, FactoryControllerBlockEntity.SLOT_PROGRAM, CARD_X, CARD_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return ProgramCardItem.isCard(stack);
            }
        });
        for (int i = 0; i < FactoryControllerBlockEntity.POINTS; i++) {
            addSlot(new SlotItemHandler(items, 1 + i, POINT_X + (i % 4) * 18, POINT_Y + (i / 4) * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return WorkLocationCardItem.isCard(stack);
                }
            });
        }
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

    public static FactoryControllerMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        return new FactoryControllerMenu(id, inventory, buf.readBlockPos(), new ItemStackHandler(FactoryControllerBlockEntity.SLOTS),
                new SimpleContainerData(FactoryControllerBlockEntity.D_COUNT));
    }

    public BlockPos pos() {
        return pos;
    }

    public int value(int index) {
        return data.get(index);
    }

    boolean watching() {
        return watching;
    }

    /** このメニューが、そのブロックエンティティに開かれたものか（サーバー）。 */
    boolean boundTo(FactoryControllerBlockEntity be) {
        return controller(null) == be;
    }

    /** 開いたときのターミナル（なくなった・別の物に置き換わったなら null）。player を渡すと、届く距離と持ち主も確かめる。 */
    private FactoryControllerBlockEntity controller(Player player) {
        if (player != null && (!super.stillValid(player) || !io.github.genichimaruo.singulo.multiblock.Blueprints.withinMenuReach(player, pos))) {
            return null;
        }
        return ownerEntity() instanceof FactoryControllerBlockEntity be && !be.isRemoved()
                && (player == null || be.mayUse(player)) ? be : null;
    }

    @Override
    public boolean stillValid(Player player) {
        if (player.level().isClientSide()) return true;
        return controller(player) != null;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (player.isSpectator() || !player.isAlive() || !stillValid(player)) return false;
        FactoryControllerBlockEntity be = controller(player);
        if (be == null) return false;
        switch (id) {
            case FactoryControllerBlockEntity.BUTTON_WATCH_ON -> {
                watching = true;
                return true;
            }
            case FactoryControllerBlockEntity.BUTTON_WATCH_OFF -> {
                watching = false;
                return true;
            }
            default -> {
                return be.button(id);
            }
        }
    }

    /** 書く画面から保存（SaveProgramPayload）。 */
    public void saveProgram(Player player, String source) {
        if (player.isSpectator() || !player.isAlive() || player.containerMenu != this) return;
        FactoryControllerBlockEntity be = controller(player);
        if (be != null) be.saveProgram(source);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int own = FactoryControllerBlockEntity.SLOTS;
        if (index < own) {
            if (!moveItemStackTo(stack, own, slots.size(), true)) return ItemStack.EMPTY;
        } else if (ProgramCardItem.isCard(stack)) {
            if (!moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
        } else if (WorkLocationCardItem.isCard(stack)) {
            if (!moveItemStackTo(stack, 1, own, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }
}
