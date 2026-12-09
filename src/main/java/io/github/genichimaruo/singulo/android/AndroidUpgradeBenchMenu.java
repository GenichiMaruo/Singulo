package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * アンドロイドメモリ改良台の画面。左にメモリの枠と改良の段数、まんなかに項目の行（押して選ぶ）、右に材料の3つの枠と、
 * 「改良」のボタン・進み・蓄電。
 */
public class AndroidUpgradeBenchMenu extends BlockEntityMenu {
    public static final int WIDTH = 176, HEIGHT = 190;
    public static final int MEMORY_X = 12, MEMORY_Y = 26;
    /** 項目の行（上から体力・基礎攻撃力・走りの速さ・武器の改造）。 */
    public static final int ROW_X = 38, ROW_Y = 21, ROW_W = 82, ROW_H = 14;
    public static final int MATERIAL_X = 128, MATERIAL_Y = 21, MATERIAL_STEP = 19;
    public static final int START_X = 38, START_Y = 79, START_W = 82, START_H = 12;
    public static final int ENERGY_X = 152, ENERGY_Y = 21, ENERGY_W = 10, ENERGY_H = 70;
    public static final int INV_X = GuiFrame.inventoryX(WIDTH), INV_Y = GuiFrame.inventoryY(HEIGHT), HOTBAR_Y = GuiFrame.hotbarY(HEIGHT);

    private final BlockPos pos;
    private final SyncedInts data;

    public AndroidUpgradeBenchMenu(int id, Inventory inventory, BlockPos pos, IItemHandler items, SyncedInts data) {
        super(SinguloMenus.ANDROID_UPGRADE_BENCH.get(), id, inventory, pos);
        this.pos = pos;
        this.data = data;
        addSlot(new SlotItemHandler(items, AndroidUpgradeBenchBlockEntity.SLOT_MEMORY, MEMORY_X, MEMORY_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return AndroidUpgradeBenchBlockEntity.accepts(AndroidUpgradeBenchBlockEntity.SLOT_MEMORY, stack);
            }
        });
        for (int i = 0; i < AndroidUpgradeBenchBlockEntity.MATERIALS; i++) {
            int slot = AndroidUpgradeBenchBlockEntity.SLOT_CIRCUIT + i;
            addSlot(new SlotItemHandler(items, slot, MATERIAL_X, MATERIAL_Y + i * MATERIAL_STEP) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return AndroidUpgradeBenchBlockEntity.accepts(slot, stack);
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

    public static AndroidUpgradeBenchMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        return new AndroidUpgradeBenchMenu(id, inventory, buf.readBlockPos(), new ItemStackHandler(AndroidUpgradeBenchBlockEntity.SLOTS),
                SyncedInts.client(AndroidUpgradeBenchBlockEntity.COUNT));
    }

    public int value(int index) {
        return data.getInt(index);
    }

    public BlockPos pos() {
        return pos;
    }

    /** メモリの枠の中身。 */
    public ItemStack memory() {
        return getSlot(0).getItem();
    }

    /** 材料の枠の中身（融合回路・精密アクチュエーター・コラプサー・インゴット）。 */
    public ItemStack[] materials() {
        ItemStack[] out = new ItemStack[AndroidUpgradeBenchBlockEntity.MATERIALS];
        for (int i = 0; i < out.length; i++) {
            out[i] = getSlot(1 + i).getItem();
        }
        return out;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player)) return false;
        if (player.level().getBlockEntity(pos) instanceof AndroidUpgradeBenchBlockEntity bench) {
            bench.press(id);
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int own = AndroidUpgradeBenchBlockEntity.SLOTS;
        if (index < own) {
            if (!moveItemStackTo(stack, own, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = false;
            for (int i = 0; i < own && !moved; i++) {
                if (AndroidUpgradeBenchBlockEntity.accepts(i, stack)) {
                    moved = moveItemStackTo(stack, i, i + 1, false);
                }
            }
            if (!moved) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        if (!super.stillValid(player)) return false;
        return io.github.genichimaruo.singulo.multiblock.Blueprints.withinMenuReach(player, pos)
                && player.level().getBlockEntity(pos) instanceof AndroidUpgradeBenchBlockEntity;
    }
}
