package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.NotifyingItemSlot;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/** 設置型ブラックホール爆弾の画面。質量ペレットの枠、起爆までの秒数、起爆と解除のボタン。 */
public class BlackHoleChargeMenu extends BlockEntityMenu {
    public static final int WIDTH = 176, HEIGHT = 194;
    public static final int SLOT_X = 14, SLOT_Y = 27;
    private static final int INV_X = GuiFrame.inventoryX(WIDTH), INV_Y = GuiFrame.inventoryY(HEIGHT), HOTBAR_Y = GuiFrame.hotbarY(HEIGHT);

    /** 同期する数。FUSE は起爆までの残り（tick。秒読みをしていなければ負）。 */
    public static final int SECONDS = 0, FUSE = 1, FLAGS = 2, DATA = 3;
    /** FLAGS の中身。GUARD_MINE は、この画面を開いた人が持ち主専用の設定を変えられるか。 */
    public static final int SILENT_ON = 1, GUARD_ON = 2, GUARD_MINE = 4;
    /** ボタン。秒数は STEPS の分だけ変える。 */
    public static final int ARM = 0, DISARM = 1, STEP = 2;
    public static final int[] STEPS = {-10, -1, 1, 10};
    public static final int SILENT = STEP + STEPS.length, GUARD = SILENT + 1;

    private final BlockPos pos;
    private final SyncedInts data;

    public BlackHoleChargeMenu(int id, Inventory inventory, BlockPos pos, IItemHandler items, SyncedInts data) {
        super(SinguloMenus.BLACK_HOLE_CHARGE.get(), id, inventory, pos);
        this.pos = pos;
        this.data = data;
        addSlot(new NotifyingItemSlot(items, 0, SLOT_X, SLOT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !armed() && BlackHoleChargeBlockEntity.isPellet(stack);
            }

            @Override
            public boolean mayPickup(Player player) {
                return !armed();
            }
        });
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

    public static BlackHoleChargeMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        return new BlackHoleChargeMenu(id, inventory, buf.readBlockPos(), new ItemStackHandler(1), SyncedInts.client(DATA));
    }

    public int seconds() {
        return data.getInt(SECONDS);
    }

    public int fuse() {
        return data.getInt(FUSE);
    }

    public boolean armed() {
        return fuse() >= 0;
    }

    public boolean flag(int flag) {
        return (data.getInt(FLAGS) & flag) != 0;
    }

    public int pellets() {
        return Math.min(ChargeYield.MAX_PELLETS, getSlot(0).getItem().getCount());
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player) || !(ownerEntity() instanceof BlackHoleChargeBlockEntity be)) {
            return false;
        }
        if (id == ARM) {
            be.arm();
        } else if (id == DISARM) {
            be.disarm();
        } else if (id >= STEP && id < STEP + STEPS.length) {
            be.setSeconds(be.seconds() + STEPS[id - STEP]);
        } else if (id == SILENT) {
            be.toggleSilent();
        } else if (id == GUARD) {
            be.toggleGuarded(player);
        } else {
            return false;
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        // 既存のスタックへの合流では moveItemStackTo が mayPlace を呼ばない。
        if (armed()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        ItemStack original = slot.getItem().copy(), stack = original.copy();
        if (!(index == 0 ? moveItemStackTo(stack, 1, slots.size(), true) : moveItemStackTo(stack, 0, 1, false))) {
            return ItemStack.EMPTY;
        }
        slot.setByPlayer(stack.isEmpty() ? ItemStack.EMPTY : stack);
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return super.stillValid(player) && Blueprints.withinMenuReach(player, pos)
                && (!(ownerEntity() instanceof BlackHoleChargeBlockEntity be) || player.level().isClientSide() || be.mayUse(player));
    }
}
