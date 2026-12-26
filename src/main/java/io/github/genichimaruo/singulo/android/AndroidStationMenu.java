package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.network.SinguloNetwork;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;

/** アンドロイド組立ステーションの画面。設計メモリ・キットなどと許可証のスロット、アンドロイドの様子、動き方の設定。 */
public class AndroidStationMenu extends AbstractContainerMenu {
    public static final int WIDTH = 248;
    public static final int HEIGHT = 240;
    /** 左の列（中心 x=26。見出しの文字はなく、空のスロットに入れる物の見本）。強化の段だけは、転送と生産のアップグレードを横に2つ並べる。 */
    public static final int MEMORY_X = 18, MEMORY_Y = 24;
    /** キットの段は、キットと工場式印刷ユニットを横に2つ並べる。 */
    public static final int KIT_X = 8, KIT_Y = 46;
    public static final int PRINT_UNIT_X = 28, PRINT_UNIT_Y = 46;
    public static final int UPGRADE_X = 8, UPGRADE_Y = 68;
    public static final int PRODUCTION_X = 28, PRODUCTION_Y = 68;
    public static final int STOCK_X = 8, STOCK_Y = 90;
    /** 武装モジュール（補充の右。上の段と同じ左右の並び）。 */
    public static final int WEAPON_X = 28, WEAPON_Y = 90;
    /** 装甲板（補充と武装の下の段の真ん中。設計メモリと同じ並び）。 */
    public static final int PLATE_X = 18, PLATE_Y = 112;
    /** シールド許可証は右レールの2段目（枠の外のタブ。作業指令台・ドローン・ステーションと同じ）。 */
    public static final int PERMIT_X = io.github.genichimaruo.singulo.machine.GuiFrame.railSlotX(WIDTH),
            PERMIT_Y = io.github.genichimaruo.singulo.machine.GuiFrame.railSlotY(io.github.genichimaruo.singulo.machine.GuiFrame.RAIL_UPGRADE);
    /** 巡回路の欄（動き方が巡回のとき、追従の設定の段に8つ並べる）。 */
    public static final int ROUTE_X = 61, ROUTE_Y = 104;
    /** プログラムカードの欄（動き方がプログラムのとき、場所の欄の下の段の左に置く）。 */
    public static final int PROGRAM_X = 53, PROGRAM_Y = 124;
    /** 経路のページ（右レールの設定の段で切り替える）: 4行（経由地点・対象範囲・進入禁止ゾーン2つ）。 */
    public static final int RULE_Y = 36, RULE_ROW = 19;
    public static final int[] RULE_COL_X = {66, 106, 146, 164};
    /** 持ち物は横幅の中央に。 */
    public static final int INV_X = io.github.genichimaruo.singulo.machine.GuiFrame.inventoryX(WIDTH);
    public static final int INV_Y = io.github.genichimaruo.singulo.machine.GuiFrame.inventoryY(HEIGHT);
    public static final int HOTBAR_Y = io.github.genichimaruo.singulo.machine.GuiFrame.hotbarY(HEIGHT);

    private final BlockPos pos;
    private final IItemHandler items;
    private final Player viewer;
    private int syncedPermissions;
    private final SyncedInts data;
    /** 経路のページを見ているか（クライアント）。 */
    private boolean ruleView;

    public AndroidStationMenu(int containerId, Inventory inventory, BlockPos pos, IItemHandler items, SyncedInts data) {
        super(SinguloMenus.ANDROID_STATION.get(), containerId);
        this.pos = pos;
        this.items = items;
        this.viewer = inventory.player;
        this.data = data;
        addSlot(new SlotItemHandler(items, AndroidStationBlockEntity.SLOT_MEMORY, MEMORY_X, MEMORY_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return AndroidStationBlockEntity.memoryKind(stack) != null;
            }
        });
        addSlot(new SlotItemHandler(items, AndroidStationBlockEntity.SLOT_KIT, KIT_X, KIT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return AndroidStationBlockEntity.isKit(stack);
            }
        });
        addSlot(new SlotItemHandler(items, AndroidStationBlockEntity.SLOT_UPGRADE, UPGRADE_X, UPGRADE_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return AndroidStationBlockEntity.isTransferUpgrade(stack);
            }
        });
        addSlot(new SlotItemHandler(items, AndroidStationBlockEntity.SLOT_REPAIR_STOCK, STOCK_X, STOCK_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return RuinAndroid.isRepairKit(stack);
            }
        });
        addSlot(new SettingSlot(AndroidStationBlockEntity.SLOT_PERMIT, PERMIT_X, PERMIT_Y, AndroidStationBlockEntity::isPermit));
        addSlot(new SlotItemHandler(items, AndroidStationBlockEntity.SLOT_PRODUCTION, PRODUCTION_X, PRODUCTION_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return AndroidStationBlockEntity.isProductionUpgrade(stack);
            }
        });
        for (int i = 0; i < AndroidStationBlockEntity.ROUTE_SLOTS; i++) {
            addSlot(new SettingSlot(AndroidStationBlockEntity.SLOT_ROUTE + i, ROUTE_X + i * 18, ROUTE_Y,
                    io.github.genichimaruo.singulo.android.work.WorkLocationCardItem::isCard) {
                @Override
                public boolean isActive() {
                    return (patrolling() || programming()) && !ruleView;
                }
            });
        }
        for (int i = 0; i < io.github.genichimaruo.singulo.android.work.PathRule.SLOTS; i++) {
            int col = i % io.github.genichimaruo.singulo.android.work.PathRule.COLS;
            addSlot(new SettingSlot(AndroidStationBlockEntity.SLOT_RULES + i, RULE_COL_X[col],
                    RULE_Y + (i / io.github.genichimaruo.singulo.android.work.PathRule.COLS) * RULE_ROW,
                    stack -> io.github.genichimaruo.singulo.android.work.PathRule.fits(col, stack)) {
                @Override
                public boolean isActive() {
                    return ruleView;
                }
            });
        }
        addSlot(new SlotItemHandler(items, AndroidStationBlockEntity.SLOT_PRINT_UNIT, PRINT_UNIT_X, PRINT_UNIT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return AndroidStationBlockEntity.isPrintUnit(stack);
            }
        });
        addSlot(new SlotItemHandler(items, AndroidStationBlockEntity.SLOT_WEAPON, WEAPON_X, WEAPON_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return RuinAndroid.isWeaponModule(stack);
            }
        });
        addSlot(new SettingSlot(AndroidStationBlockEntity.SLOT_PROGRAM, PROGRAM_X, PROGRAM_Y,
                io.github.genichimaruo.singulo.android.program.ProgramCardItem::isCard) {
            @Override
            public boolean isActive() {
                return programming() && !ruleView;
            }
        });
        addSlot(new SlotItemHandler(items, AndroidStationBlockEntity.SLOT_PLATE, PLATE_X, PLATE_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return RuinAndroid.isArmorPlate(stack);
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
        addDataSlot(new DataSlot() {
            @Override public int get() { return permissions(); }
            @Override public void set(int value) { syncedPermissions = value; }
        });
    }

    private int permissions() {
        if (viewer.level().isClientSide) return syncedPermissions;
        if (viewer.isSpectator() || !(viewer.level().getBlockEntity(pos) instanceof AndroidStationBlockEntity station)
                || station.items() != items) return 0;
        if (viewer.getUUID().equals(station.owner())) return 3;
        return station.mayProgram(viewer) ? 1 : 0;
    }

    public boolean mayProgram() {
        return (permissions() & 1) != 0;
    }

    private class SettingSlot extends SlotItemHandler {
        private final int requiredPermission;
        private final java.util.function.Predicate<ItemStack> accepts;

        SettingSlot(int slot, int x, int y, java.util.function.Predicate<ItemStack> accepts) {
            super(AndroidStationMenu.this.items, slot, x, y);
            this.requiredPermission = slot == AndroidStationBlockEntity.SLOT_PERMIT ? 2 : 1;
            this.accepts = accepts;
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return (permissions() & requiredPermission) != 0 && accepts.test(stack);
        }

        @Override public boolean mayPickup(Player player) {
            return (permissions() & requiredPermission) != 0 && super.mayPickup(player);
        }
    }

    public static AndroidStationMenu client(int containerId, Inventory inventory, FriendlyByteBuf buf) {
        return new AndroidStationMenu(containerId, inventory, buf.readBlockPos(), new ItemStackHandler(AndroidStationBlockEntity.SLOTS),
                SyncedInts.client(AndroidStationBlockEntity.COUNT));
    }

    public int value(int index) {
        return data.getInt(index);
    }

    /** 経路のページを見ているか。 */
    public boolean ruleView() {
        return ruleView;
    }

    public void setRuleView(boolean ruleView) {
        this.ruleView = ruleView;
    }

    /** 動き方が巡回か（巡回路の欄を出す）。 */
    public boolean patrolling() {
        return data.getInt(AndroidStationBlockEntity.D_MODE) == RuinAndroid.MODE_PATROL;
    }

    /** 動き方がプログラムか（場所の欄とプログラムカードの欄を出す）。 */
    public boolean programming() {
        return data.getInt(AndroidStationBlockEntity.D_MODE) == RuinAndroid.MODE_PROGRAM;
    }

    /** ステーションの場所（クライアントで、名前を読むため）。 */
    public BlockPos pos() {
        return pos;
    }

    /** プログラムの欄のカードに文を書く（サーバー。SaveProgramPayload から）。 */
    public void saveProgram(Player player, String source) {
        AndroidStationBlockEntity station = accessibleStation(player);
        if (station != null && player.containerMenu == this && station.mayProgram(player) && !player.isSpectator()) {
            station.saveProgram(source);
        }
    }

    /** 名前を付け直す（サーバー。RenameAndroidPayload から）。 */
    public void rename(Player player, String name) {
        AndroidStationBlockEntity station = accessibleStation(player);
        if (station != null && !player.isSpectator()) {
            station.rename(name);
        }
    }

    /** 書く画面の変数の見張りを頼まれているか（サーバー。0.26.0）。 */
    private boolean watching;

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (watching && viewer instanceof net.minecraft.server.level.ServerPlayer sp && sp.tickCount % 10 == 0) {
            AndroidStationBlockEntity station = accessibleStation(sp);
            if (station != null && station.mayProgram(sp)) {
                io.github.genichimaruo.singulo.network.SinguloNetwork.sendToPlayer(sp, new io.github.genichimaruo.singulo.network.ProgramWatchPayload(
                        containerId, -1, 0, "", java.util.List.of(), station.programWatch()));
            }
        }
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player)) return false;
        AndroidStationBlockEntity station = accessibleStation(player);
        if (station != null && !player.isSpectator() && (id == AndroidStationBlockEntity.BUTTON_WATCH_ON || id == AndroidStationBlockEntity.BUTTON_WATCH_OFF)) {
            watching = id == AndroidStationBlockEntity.BUTTON_WATCH_ON && station.mayProgram(player);
            return true;
        }
        if (station != null && !player.isSpectator()) {
            if ((id == AndroidStationBlockEntity.BUTTON_MODE_PROGRAM || id == AndroidStationBlockEntity.BUTTON_PROGRAM_RESTART)
                    && !station.mayProgram(player)) return false;
            if (id == AndroidStationBlockEntity.BUTTON_RECALL_ALL) {
                // 近くのステーション（この人が操作できるもの）のアンドロイドを、みな呼び戻す
                int n = 0;
                for (AndroidStationBlockEntity s : AndroidStationBlockEntity.nearby(player.level(), pos, AndroidStationBlockEntity.RECALL_ALL_RANGE, player)) {
                    n += s.recallAll();
                }
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("gui.singulo.android_station.recall_all.done", n), true);
                return true;
            }
            station.press(id);
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int own = AndroidStationBlockEntity.SLOTS;
        if (index < own) {
            if (!moveItemStackTo(stack, own, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, 0, own, false)) {
            return ItemStack.EMPTY;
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
        return accessibleStation(player) != null;
    }

    @Nullable
    private AndroidStationBlockEntity accessibleStation(Player player) {
        if (!io.github.genichimaruo.singulo.multiblock.Blueprints.withinMenuReach(player, pos)
                || !(LoadedChunks.blockEntity(player.level(), pos) instanceof AndroidStationBlockEntity station)
                || !station.mayOperate(player)) return null;
        // A replacement at the same coordinates owns different slots. Client menus use a local slot mirror.
        return player.level().isClientSide || station.items() == items ? station : null;
    }
}
