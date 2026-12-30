package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import org.jspecify.annotations.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 護衛のアンドロイドの画面。2ページある。
 * <ul>
 * <li>様子: 体力・充電・動き方の表示と、自己修理キット（1スタック）・装甲板（1枚）のスロット。</li>
 * <li>装備と持ち物: アップグレード（バッテリー2個まで・バックパック・採掘）、作業のオン／オフ、
 * 持ち物（5スロット）とバックパックの中（縦4×横6。バックパックを積んでいるときだけ）。</li>
 * </ul>
 * ページは画面（クライアント）だけが切り替え、見えないページのスロットは隠す。
 */
public class AndroidMenu extends AbstractContainerMenu {
    public static final int WIDTH = 212;
    public static final int HEIGHT = 216;
    /** 修理・装甲のスロットと解体のボタンを、同じ間隔（22）で並べる。 */
    public static final int REPAIR_X = 96, REPAIR_Y = 98;
    public static final int PLATE_X = 118, PLATE_Y = 98;
    /** 武装モジュールの枠（装甲板の右。修理・装甲と同じ間隔）。 */
    public static final int WEAPON_X = 140;
    public static final int DISMANTLE_X = 172, DISMANTLE_Y = 100;
    /**
     * 装備と持ち物のページ: 左にアップグレードの列、中ほどにバックパック（6×4）、右に持ち物の列（5）。上の段をそろえる。
     * 左の装備の欄（x 5〜50、バックパック欄と同じ高さ）の中は、左右の余白を3ドットずつにし、電池の段の上端をバックパックの1段目に、
     * 道具の段の下端をバックパックの最後の段にそろえ、間の2つの隙間を等しくする。
     */
    public static final int UPGRADE_X = 20, BATTERY_Y = 24, BACKPACK_Y = 51, MINING_Y = 78;
    /** 道具の枠（採掘・伐採）と、収納の枠（バックパック・タンク）は、左右に並べる。 */
    public static final int MINING_X = 10, FELLING_X = 30, BACKPACK_X = 10, TANK_X = 30;
    public static final int PACK_X = 58, PACK_Y = 24;
    public static final int CARRY_X = 186, CARRY_Y = 24;
    /** 作業のボタン（装備の欄の下。欄と左右の端をそろえる）。 */
    public static final int WORK_X = 5, WORK_Y = 102, WORK_W = 46, WORK_H = 14;
    public static final int INV_X = io.github.genichimaruo.singulo.machine.GuiFrame.inventoryX(WIDTH);
    public static final int INV_Y = io.github.genichimaruo.singulo.machine.GuiFrame.inventoryY(HEIGHT);
    public static final int HOTBAR_Y = io.github.genichimaruo.singulo.machine.GuiFrame.hotbarY(HEIGHT);

    public static final int PAGE_STATUS = 0, PAGE_GEAR = 1, PAGE_DECOR = 2, PAGE_LOG = 3, PAGES = 4;
    /** 装飾のページ: 姿の右に、頭・背中/腰・手の枠を縦に並べる。 */
    public static final int DECOR_X = 96, DECOR_Y = 34, DECOR_STEP = 28;
    /**
     * 装飾の枠の位置（部位の番号の順: 頭・首/背中・手・顔・腰・服）。体の並びに合わせて、左の列に上から頭・首/背中・腰、
     * 右の列に顔（頭のとなり）・服（胴のとなり）・手（腰のとなり）。
     */
    private static final int[][] DECOR_AT = {{0, 0}, {0, 1}, {1, 2}, {1, 0}, {0, 2}, {1, 1}};

    public static int decorX(int part) {
        return DECOR_X + DECOR_AT[part][0] * DECOR_STEP;
    }

    public static int decorY(int part) {
        return DECOR_Y + DECOR_AT[part][1] * DECOR_STEP;
    }

    public static final int D_HP = 0, D_MAX_HP = 1, D_CHARGE = 2, D_MODE = 3, D_STATE = 4, D_ARMOR = 5, D_ALERT = 6, D_WORK = 7,
            D_STALL = 8, D_COLLECT = 9, D_STORE = 10, D_FLUID = 11, D_CHEMICAL = 13, D_INTERCEPT = 15, COUNT = 16;
    public static final int BUTTON_DISMANTLE = 0, BUTTON_ESCORT = 1, BUTTON_WORK = 2, BUTTON_SORT = 3, BUTTON_STASH = 4;
    /** 落ちている物を拾う（オン／オフ）・拾った物の預け先を切り替える（0.21.0）。 */
    public static final int BUTTON_COLLECT = 5, BUTTON_STORE = 6;
    /** 防衛戦: 迎撃に参加するか、今の作業を続けるか（0.25.0）。 */
    public static final int BUTTON_INTERCEPT = 7;
    /** タンク i に、カーソルの入れ物を使う（BUTTON_TANK_USE + i）・中身を捨てる（BUTTON_TANK_CLEAR + i）。 */
    public static final int BUTTON_TANK_USE = 10, BUTTON_TANK_CLEAR = 20;
    /** 化学物質のタンク i に、カーソルの入れ物を使う・中身を捨てる。 */
    public static final int BUTTON_CHEM_USE = 30, BUTTON_CHEM_CLEAR = 40;

    @Nullable
    private final RuinAndroid android;
    private final Container items;
    private final SyncedInts data;
    /** 見ているページ（クライアント）。 */
    private int page = PAGE_STATUS;

    public AndroidMenu(int containerId, Inventory inventory, RuinAndroid android) {
        this(containerId, inventory, android, android.inventory(), SyncedInts.server(COUNT, i -> switch (i) {
            case D_HP -> Math.round(android.getHealth() * 10);
            case D_MAX_HP -> Math.round(android.getMaxHealth() * 10);
            case D_CHARGE -> Math.round(100 * android.chargeFraction());
            case D_MODE -> android.mode() == RuinAndroid.MODE_FOLLOW && !android.escort() ? AndroidStationBlockEntity.MODE_FOLLOW_ONLY
                    : android.mode();
            case D_STATE -> android.state();
            case D_ARMOR -> android.getArmorValue();
            case D_ALERT -> android.alert() ? 1 : 0;
            case D_WORK -> android.workEnabled() ? 1 : 0;
            case D_STALL -> android.stall();
            case D_COLLECT -> android.collects() ? 1 : 0;
            case D_STORE -> android.storeMode();
            case D_FLUID, D_FLUID + 1 -> android.storedFluid(i - D_FLUID);
            case D_CHEMICAL, D_CHEMICAL + 1 -> android.storedChemical(i - D_CHEMICAL);
            case D_INTERCEPT -> android.raidIntercept() ? 1 : 0;
            default -> 0;
        }));
    }

    private boolean swappingPack = true;

    private AndroidMenu(int containerId, Inventory inventory, @Nullable RuinAndroid android, Container items, SyncedInts data) {
        super(SinguloMenus.ANDROID.get(), containerId);
        this.android = android;
        this.items = items;
        this.data = data;
        addSlot(new PageSlot(items, RuinAndroid.SLOT_REPAIR, REPAIR_X, REPAIR_Y, PAGE_STATUS, 64) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return RuinAndroid.isRepairKit(stack);
            }
        });
        addSlot(new PageSlot(items, RuinAndroid.SLOT_PLATE, PLATE_X, PLATE_Y, PAGE_STATUS, 1) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return RuinAndroid.isArmorPlate(stack);
            }
        });
        addSlot(new PageSlot(items, RuinAndroid.SLOT_BATTERY, UPGRADE_X, BATTERY_Y, PAGE_GEAR, RuinAndroid.MAX_BATTERIES) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !working() && RuinAndroid.isBatteryUpgrade(stack);
            }
        });
        addSlot(new PageSlot(items, RuinAndroid.SLOT_BACKPACK, BACKPACK_X, BACKPACK_Y, PAGE_GEAR, 1) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !working() && RuinAndroid.isBackpackUpgrade(stack) && !builtInPack();
            }

            /** 中に物が入っている間は、バックパックを外せない。中身がそのまま入るバックパックへの付け替えだけはできる。 */
            @Override
            public boolean mayPickup(Player player) {
                return !working() && (packEmpty() || swappingPack && RuinAndroid.backpackSlots(player.containerMenu.getCarried()) > lastUsedPackSlot());
            }
        });
        addSlot(new PageSlot(items, RuinAndroid.SLOT_MINING, MINING_X, MINING_Y, PAGE_GEAR, 1) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !working() && toolFits(stack, RuinAndroid.SLOT_FELLING);
            }
        });
        for (int i = 0; i < RuinAndroid.CARRY_SLOTS; i++) {
            addSlot(new PageSlot(items, RuinAndroid.CARRY_START + i, CARRY_X, CARRY_Y + i * 18, PAGE_GEAR, 64));
        }
        for (int i = 0; i < RuinAndroid.PACK_SLOTS; i++) {
            addSlot(new PageSlot(items, RuinAndroid.PACK_START + i, PACK_X + (i % 6) * 18, PACK_Y + (i / 6) * 18, PAGE_GEAR, 64) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return !working() && getContainerSlot() - RuinAndroid.PACK_START < packSlots();
                }
            });
        }
        addSlot(new PageSlot(items, RuinAndroid.SLOT_FELLING, FELLING_X, MINING_Y, PAGE_GEAR, 1) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !working() && toolFits(stack, RuinAndroid.SLOT_MINING);
            }
        });
        addSlot(new PageSlot(items, RuinAndroid.SLOT_TANK, TANK_X, BACKPACK_Y, PAGE_GEAR, 1) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                // Mekanism がなければ、化学物質だけのタンク（ガスタンク）は何もできないので積まない
                return !working() && RuinAndroid.isTankUpgrade(stack)
                        && (RuinAndroid.fluidCapacity(stack) > 0 || RuinAndroid.chemCapacity(stack) > 0);
            }

            /** 中に流体が残っている間は、タンクを外せない。 */
            @Override
            public boolean mayPickup(Player player) {
                return !working() && (android == null || android.tanksEmpty());
            }
        });
        // スロットの番号は持ち物の位置と同じにする（服の枠は武装モジュールのうしろ）
        for (int i = 0; i < AndroidAccessoryItem.OUTFIT; i++) {
            addSlot(decorSlot(items, i));
        }
        addSlot(new PageSlot(items, RuinAndroid.SLOT_WEAPON, WEAPON_X, PLATE_Y, PAGE_STATUS, 1) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return RuinAndroid.isWeaponModule(stack);
            }
        });
        addSlot(decorSlot(items, AndroidAccessoryItem.OUTFIT));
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

    private Slot decorSlot(Container items, int part) {
        return new PageSlot(items, RuinAndroid.decorSlot(part), decorX(part), decorY(part), PAGE_DECOR, 1) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return AndroidAccessoryItem.isAccessory(stack, part);
            }
        };
    }

    /** ページごとに出し入れするスロット（見えないページのものは隠す）。 */
    private class PageSlot extends Slot {
        private final int slotPage;
        private final int limit;

        PageSlot(Container container, int index, int x, int y, int page, int limit) {
            super(container, index, x, y);
            this.slotPage = page;
            this.limit = limit;
        }

        @Override
        public boolean isActive() {
            return page == slotPage;
        }

        @Override
        public int getMaxStackSize() {
            return limit;
        }

        /** 作業中は、アップグレード・持ち物・バックパックの中を出し入れできない（修理キットと装甲板はできる）。 */
        private boolean locked() {
            return slotPage == PAGE_GEAR && android != null && android.isWorking();
        }

        @Override
        public boolean mayPickup(Player player) {
            return !locked() && super.mayPickup(player);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return !locked() && super.mayPlace(stack);
        }
    }

    public static AndroidMenu client(int containerId, Inventory inventory, RegistryFriendlyByteBuf buf) {
        int id = buf.readVarInt();
        RuinAndroid android = inventory.player.level().getEntity(id) instanceof RuinAndroid a ? a : null;
        return new AndroidMenu(containerId, inventory, android, new SimpleContainer(RuinAndroid.INVENTORY_SIZE), SyncedInts.client(COUNT));
    }

    /** 画面に描くアンドロイド（クライアント。見つからなければ null）。 */
    @Nullable
    public RuinAndroid android() {
        return android;
    }

    public int value(int index) {
        return data.getInt(index);
    }

    public int page() {
        return page;
    }

    /** 見るページを変える（クライアント）。 */
    public void setPage(int page) {
        this.page = page;
    }

    /** バックパックの欄が使えるか（アップグレードを積んでいるか、内蔵している。スロットの中身で見るので、クライアントでも分かる）。 */
    public boolean hasBackpack() {
        return packSlots() > 0;
    }

    /** 使えるバックパックの枠の数（ティアごと。内蔵なら全部）。 */
    public int packSlots() {
        return builtInPack() ? RuinAndroid.PACK_SLOTS : RuinAndroid.backpackSlots(items.getItem(RuinAndroid.SLOT_BACKPACK));
    }

    /** 物が入っているバックパックの一番後ろの枠（何も入っていなければ -1）。 */
    public int lastUsedPackSlot() {
        for (int i = RuinAndroid.PACK_SLOTS - 1; i >= 0; i--) {
            if (!items.getItem(RuinAndroid.PACK_START + i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    /** バックパックを内蔵している型か（バックパックアップグレードは要らない）。 */
    public boolean builtInPack() {
        return android != null && android.builtInPack();
    }

    /** 作業中か（持ち物を出し入れできない）。 */
    public boolean working() {
        return android != null && android.isWorking();
    }

    /** バックパックの中が空か。 */
    public boolean packEmpty() {
        for (int i = 0; i < RuinAndroid.PACK_SLOTS; i++) {
            if (!items.getItem(RuinAndroid.PACK_START + i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** 名前を付け直す（サーバー。RenameAndroidPayload から）。操作できる人だけ。 */
    public void rename(Player player, String name) {
        if (android != null && android.mayOperate(player)) {
            android.rename(name);
        }
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player)) return false;
        if (android == null || !android.mayOperate(player)) {
            return false;
        }
        if (id == BUTTON_DISMANTLE) {
            android.dismantle();
            player.closeContainer();
            return true;
        }
        if (id == BUTTON_ESCORT && android.mode() == RuinAndroid.MODE_FOLLOW) {
            android.chooseEscort(!android.escort());
            return true;
        }
        if (id == BUTTON_WORK) {
            android.setWorkEnabled(!android.workEnabled());
            return true;
        }
        if (id == BUTTON_COLLECT) {
            android.setCollect(!android.collects());
            return true;
        }
        if (id == BUTTON_STORE) {
            android.cycleStoreMode();
            return true;
        }
        if (id == BUTTON_SORT) {
            return android.sortCarry();
        }
        if (id == BUTTON_INTERCEPT) {
            android.setRaidIntercept(!android.raidIntercept());
            return true;
        }
        if (id == BUTTON_STASH) {
            net.minecraft.network.chat.Component why = android.requestStash();
            player.sendOverlayMessage(why != null ? why : net.minecraft.network.chat.Component.translatable("gui.singulo.android.stash.going"));
            if (why == null) {
                player.closeContainer();               // 歩いて箱へ行くので、画面を閉じる
            }
            return why == null;
        }
        if (id >= BUTTON_TANK_USE && id < BUTTON_TANK_USE + RuinAndroid.TANKS) {
            return android.useTankContainer(player, id - BUTTON_TANK_USE);
        }
        if (id >= BUTTON_TANK_CLEAR && id < BUTTON_TANK_CLEAR + RuinAndroid.TANKS) {
            return android.clearTank(id - BUTTON_TANK_CLEAR);
        }
        if (id >= BUTTON_CHEM_USE && id < BUTTON_CHEM_USE + RuinAndroid.TANKS) {
            return android.useChemContainer(player, id - BUTTON_CHEM_USE);
        }
        if (id >= BUTTON_CHEM_CLEAR && id < BUTTON_CHEM_CLEAR + RuinAndroid.TANKS) {
            return android.clearChem(id - BUTTON_CHEM_CLEAR);
        }
        return false;
    }

    /** 道具の枠に入るか: 道具のアップグレードで、もう一方の枠（other）に同じ種類の道具がない。 */
    private boolean toolFits(ItemStack stack, int other) {
        if (!RuinAndroid.isToolUpgrade(stack)) {
            return false;
        }
        ItemStack there = items.getItem(other);
        return there.isEmpty() || there.getItem() != stack.getItem();
    }

    @Override
    public void clicked(int slot, int button, ContainerInput type, Player player) {
        if (!stillValid(player)) return;
        swappingPack = slot == RuinAndroid.SLOT_BACKPACK && type == ContainerInput.PICKUP && button == 0;
        try {
            handleClick(slot, button, type, player);
        } finally {
            swappingPack = true;
        }
    }

    private void handleClick(int slot, int button, ContainerInput type, Player player) {
        if (type == ContainerInput.QUICK_CRAFT && getQuickcraftHeader(button) == 2 && items instanceof AndroidCargoInventory cargo) {
            cargo.addByDrag(() -> super.clicked(slot, button, type, player));
        } else {
            super.clicked(slot, button, type, player);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (index == RuinAndroid.SLOT_BACKPACK && !packEmpty() || !slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int own = RuinAndroid.INVENTORY_SIZE;
        if (index < own) {
            if (!moveItemStackTo(stack, own, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!(RuinAndroid.isToolUpgrade(stack) && (moveIntoAndroid(stack, RuinAndroid.SLOT_MINING, RuinAndroid.SLOT_MINING + 1)
                        || moveIntoAndroid(stack, RuinAndroid.SLOT_FELLING, RuinAndroid.SLOT_FELLING + 1)))
                && !(RuinAndroid.isTankUpgrade(stack) && moveIntoAndroid(stack, RuinAndroid.SLOT_TANK, RuinAndroid.SLOT_TANK + 1))
                && !(RuinAndroid.isWeaponModule(stack) && moveIntoAndroid(stack, RuinAndroid.SLOT_WEAPON, RuinAndroid.SLOT_WEAPON + 1))
                && !(stack.getItem() instanceof AndroidAccessoryItem acc
                        && moveIntoAndroid(stack, RuinAndroid.decorSlot(acc.part()), RuinAndroid.decorSlot(acc.part()) + 1))
                && !moveIntoAndroid(stack, 0, RuinAndroid.CARRY_START)          // 修理キット・装甲板・アップグレードの枠
                && !moveIntoAndroid(stack, RuinAndroid.CARRY_START, RuinAndroid.SLOT_FELLING)) {     // 持ち物、バックパックの中
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    private boolean moveIntoAndroid(ItemStack stack, int start, int end) {
        boolean moved = false;
        for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
            boolean fillExisting = pass == 0;
            for (int i = start; i < end && !stack.isEmpty(); i++) {
                Slot slot = slots.get(i);
                if (slot.hasItem() == fillExisting && slot.mayPlace(stack)) {
                    moved |= moveItemStackTo(stack, i, i + 1, false);
                }
            }
        }
        return moved;
    }

    @Override
    public boolean stillValid(Player player) {
        // 許可証から外された人の画面は、開いたままでも閉じる（持ち物を動かしたり、名前を変えたりできないように）
        return android == null || android.isAlive() && !android.dismantling() && android.level() == player.level()
                && android.distanceToSqr(player) < 8 * 8 && android.mayOperate(player);
    }
}
