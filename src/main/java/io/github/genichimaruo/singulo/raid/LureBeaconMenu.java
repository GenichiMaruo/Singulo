package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * 誘引ビーコンの画面（0.25.0）。左に誘引触媒の枠、まんなかに防衛戦のようす（波・ビーコンの耐久・次の波の数・次の波まで）、
 * 右にボタン（起動／撤収と、降下範囲のホログラムの切り替え）。その下に報酬の枠（2段。取り出すだけ）。
 */
public class LureBeaconMenu extends BlockEntityMenu {
    public static final int WIDTH = 176, HEIGHT = 250;
    public static final int CATALYST_X = 14, CATALYST_Y = 28;
    public static final int STATS_X = 40, STATS_Y = 24;
    public static final int BUTTON_X = 116, BUTTON_W = 50, BUTTON_H = 14, BUTTON_Y = 24;
    /** 降下範囲のホログラムの切り替え（起動のボタンの下）。 */
    public static final int PREVIEW_Y = BUTTON_Y + BUTTON_H + 4;
    /** 壊せる区画の半径（左クリックで広く、右クリックで狭く）と、建て直しの印を消すボタン。 */
    public static final int ZONE_Y = PREVIEW_Y + BUTTON_H + 4, MARKS_Y = ZONE_Y + BUTTON_H + 4;
    /** 指揮官の報酬を選ぶ防衛素材の枠（報酬の枠の上、右寄せ）。 */
    public static final int CHOICE_X = WIDTH - 8 - 4 * 18, CHOICE_Y = 94;
    /** 報酬の枠（9×2）。 */
    public static final int REWARD_X = GuiFrame.inventoryX(WIDTH), REWARD_Y = 114, REWARD_COLS = 9;
    /** 自分の枠の数（触媒1つと報酬）。 */
    static final int OWN = 1 + LureBeaconBlockEntity.REWARD_SLOTS;
    public static final int INV_X = GuiFrame.inventoryX(WIDTH), INV_Y = GuiFrame.inventoryY(HEIGHT), HOTBAR_Y = GuiFrame.hotbarY(HEIGHT);

    private final BlockPos pos;
    private final SyncedInts data;

    public LureBeaconMenu(int id, Inventory inventory, BlockPos pos, IItemHandler catalyst, IItemHandler rewards, SyncedInts data) {
        super(SinguloMenus.LURE_BEACON.get(), id, inventory, pos);
        this.pos = pos;
        this.data = data;
        addSlot(new SlotItemHandler(catalyst, 0, CATALYST_X, CATALYST_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return LureBeaconBlockEntity.stageOf(stack) > 0;
            }
        });
        for (int i = 0; i < LureBeaconBlockEntity.REWARD_SLOTS; i++) {
            addSlot(new SlotItemHandler(rewards, i, REWARD_X + i % REWARD_COLS * 18, REWARD_Y + i / REWARD_COLS * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;                          // 取り出すだけ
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

    public static LureBeaconMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        return new LureBeaconMenu(id, inventory, buf.readBlockPos(), new ItemStackHandler(1),
                new ItemStackHandler(LureBeaconBlockEntity.REWARD_SLOTS), SyncedInts.client(LureBeaconBlockEntity.COUNT));
    }

    public int value(int index) {
        return data.getInt(index);
    }

    public BlockPos pos() {
        return pos;
    }

    /** 枠の誘引触媒。 */
    public ItemStack catalyst() {
        return getSlot(0).getItem();
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player)) return false;
        if (player instanceof ServerPlayer sp && player.level() instanceof ServerLevel level
                && level.getBlockEntity(pos) instanceof LureBeaconBlockEntity beacon) {
            beacon.press(level, sp, id);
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
        ItemStack original = slot.getItem().copy();
        ItemStack stack = original.copy();
        if (index < OWN) {
            if (!moveItemStackTo(stack, OWN, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (LureBeaconBlockEntity.stageOf(stack) == 0 || !moveItemStackTo(stack, 0, 1, false)) {
            return ItemStack.EMPTY;
        }
        slot.setByPlayer(stack.isEmpty() ? ItemStack.EMPTY : stack);
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        if (!super.stillValid(player)) return false;
        return io.github.genichimaruo.singulo.multiblock.Blueprints.withinMenuReach(player, pos)
                && player.level().getBlockEntity(pos) instanceof LureBeaconBlockEntity;
    }
}
