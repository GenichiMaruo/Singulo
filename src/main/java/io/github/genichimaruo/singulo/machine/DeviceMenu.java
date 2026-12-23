package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.item.ExoticCharge;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

/**
 * スロットの少ない装置の画面をまとめたもの（ワームホール生成器・口・ポート、閉じ込めタンク、ハロー捕集器、ミュオン収集器、重力波検出器）。
 * 装置ごとの並び（Kind）で、スロットの位置・同期する数・ボタンが決まる。描くのはクライアントの DeviceScreen。
 */
public class DeviceMenu extends BlockEntityMenu {
    /** 装置の種類。slots はスロットの数、data は同期する数の数、space は暗い宇宙の配色（ワームホール系）。 */
    public enum Kind {
        WORMHOLE_GENERATOR(2, Gen.COUNT, true),
        WORMHOLE_MOUTH(1, Mouth.COUNT, true),
        WORMHOLE_PORT(0, Port.COUNT, true),
        CONTAINMENT_TANK(0, Tank.COUNT, false),
        HALO_COLLECTOR(0, Halo.COUNT, false),
        MUON_COLLECTOR(1, Muon.COUNT, false),
        DETECTOR(0, Detector.COUNT, false),
        JET_FORGE(7, Forge.COUNT, true),
        FLUID_PUMP(0, Pump.COUNT, false),
        STRANGE_MATTER_COLLECTOR(1, Strange.COUNT, false);

        public final int slots;
        public final int data;
        public final boolean space;

        Kind(int slots, int data, boolean space) {
            this.slots = slots;
            this.data = data;
            this.space = space;
        }
    }

    /** 同期する数の並び（装置ごと）。 */
    public static final class Gen {
        public static final int PROGRESS = 0, FORMED = 1, RECEIVED = 2, REMAIN_0 = 3, REMAIN_1 = 4, REQUIRED = 5, COUNT = 6;
    }

    public static final class Mouth {
        public static final int SIZE = 0, TARGET = 1, PARTNER = 2, PX = 3, PY = 4, PZ = 5, CROSS = 6, STARVE = 7,
                TICKS_PER_MATTER = 8, GRACE = 9, PORTS = 10, PORT_LIMIT = 11, PASSAGE = 12, COUNT = 13;
        public static final int BUTTON_SMALLER = 0, BUTTON_BIGGER = 1;
    }

    public static final class Port {
        /** STATE: 0 口がない・1 口に対がない・2 つながっている・3 口のポートの上限を超えて止まっている。 */
        public static final int STATE = 0, SIZE = 1, ENERGY = 2, ITEMS = 3, FLUIDS = 4, CHANNEL = 5, RANK = 6, LIMIT = 7,
                COUNT = 8;
        public static final int STATE_NO_MOUTH = 0, STATE_NO_PARTNER = 1, STATE_LINKED = 2, STATE_OVER_LIMIT = 3;
        /** ポート番号は7つの丸（ビット）のオンオフで決める（BUTTON_BIT + ビットの番号で切り替え）。 */
        public static final int BITS = 7;
        public static final int BUTTON_BIT = 0;
        public static final int MAX_CHANNEL = (1 << BITS) - 1;
    }

    public static final class Pump {
        public static final int INTAKE = 0, CLOSED = 1, ACTIVE = 2, FLOW = 3, POWER = 5, COUNT = 7;
    }

    public static final class Tank {
        public static final int AMOUNT = 0, CAPACITY = 1, CONTAINED = 2, ENERGY = 3, ENERGY_MAX = 4, EJECT = 5, COUNT = 6;
        public static final int BUTTON_EJECT = 0;
    }

    public static final class Halo {
        public static final int RATE = 0, AMOUNT = 1, BUFFER = 2, ENERGY = 3, ENERGY_MAX = 4, CORE = 5, CORE_MASS = 6, COUNT = 7;
    }

    public static final class Muon {
        public static final int RATE = 0, Y = 1, SKY = 2, PROGRESS = 3, COUNT = 4;
    }

    public static final class Strange {
        /** SIZE は接続先の加速器の一辺（未接続なら 0）。PROGRESS はこの回収機が数えた加工回数。 */
        public static final int SIZE = 0, PROGRESS = 1, REQUIRED = 2, FULL = 3, COUNT = 4;
    }

    public static final class Detector {
        public static final int ENERGY = 0, ENERGY_MAX = 1, OBSERVED = 2, FOUND = 3, DIRECTION = 4, BAND = 5, COST = 6, COUNT = 7;
        public static final int BUTTON_OBSERVE = 0;
    }

    /** 降着ジェット鍛造炉。電力は MFE 単位（int に収まるように）。 */
    public static final class Forge {
        public static final int PHASE = 0, ELAPSED = 1, TOTAL = 2, HOLD = 3, FORMED = 4, CORE = 5, COOLANT = 6, BUFFER_MFE = 7,
                CAPACITY_MFE = 8, INTAKE_MFE = 9, DEMAND_MFE = 10, BH = 11, SEED = 12, IGNITION_PCT = 13, IGNITION_SECS = 14,
                IGNITION_GFE = 15, BATCH = 16, PHASE_TICK = 17, IRRADIATE_FE = 18, FIRST_DURATION = 19,
                PAYMENT_FE = FIRST_DURATION + 6, COUNT = PAYMENT_FE + 1;
        /** 画面のボタン: 点火。 */
        public static final int BUTTON_IGNITE = 0;
        /** スロット: 種・材料3つ・完成品・空の容器（JetForgeBlockEntity と同じ並び）。 */
        public static final int SLOT_CORE = 0, SLOT_OUT = 4, SLOT_EMPTY = 5, SLOT_CASSETTE = 6;
    }

    /** ボタンを受け取る装置。 */
    public interface Host {
        boolean onButton(ServerPlayer player, int id);
    }

    public static final int WIDTH = 212;
    public static final int HEIGHT = 206;
    /** 中身は幅200で設計してあり、枠の中央に置くために右へずらす量。 */
    public static final int CONTENT_X = (WIDTH - 200) / 2;
    public static final int INV_X = GuiFrame.inventoryX(WIDTH);
    public static final int INV_Y = GuiFrame.inventoryY(HEIGHT);
    public static final int HOTBAR_Y = GuiFrame.hotbarY(HEIGHT);

    /** スロットの位置（menu と screen で共有）。 */
    public static int[][] slotPos(Kind kind) {
        return switch (kind) {
            case WORMHOLE_GENERATOR -> new int[][]{{CONTENT_X + 62, 84}, {CONTENT_X + 122, 84}};
            case WORMHOLE_MOUTH -> new int[][]{{CONTENT_X + 20, 84}};
            case MUON_COLLECTOR, STRANGE_MATTER_COLLECTOR -> new int[][]{{CONTENT_X + 150, 60}};
            // コア（炉心の下）・材料3つ（左）・完成品（右）
            case JET_FORGE -> new int[][]{{CONTENT_X + 54, 84}, {CONTENT_X + 12, 30}, {CONTENT_X + 12, 50}, {CONTENT_X + 12, 70},
                    {CONTENT_X + 160, 36}, {CONTENT_X + 160, 68},
                    // 並列カセット（ほかの装置と同じ、右のレールのアップグレード枠）
                    {GuiFrame.railSlotX(WIDTH), GuiFrame.railSlotY(GuiFrame.RAIL_UPGRADE)}};
            default -> new int[0][];
        };
    }

    private final Kind kind;
    private final BlockPos pos;
    private final SyncedInts data;
    @Nullable
    private final Host host;

    public DeviceMenu(int containerId, Inventory inventory, Kind kind, BlockPos pos, IItemHandler items, SyncedInts data,
                      @Nullable Host host) {
        super(SinguloMenus.DEVICE.get(), containerId, inventory, pos);
        this.kind = kind;
        this.pos = pos;
        this.data = data;
        this.host = host;
        int[][] at = slotPos(kind);
        for (int i = 0; i < kind.slots; i++) {
            addSlot(new NotifyingItemSlot(items, i, at[i][0], at[i][1]) {
                @Override
                public int getMaxStackSize() {
                    return kind == Kind.JET_FORGE && getSlotIndex() == Forge.SLOT_CASSETTE ? 1 : super.getMaxStackSize();
                }

                @Override
                public int getMaxStackSize(ItemStack stack) {
                    return kind == Kind.JET_FORGE && getSlotIndex() == Forge.SLOT_CASSETTE ? 1 : super.getMaxStackSize(stack);
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    // 燃料を入れられるのは口だけ。生成器と収集器・回収機は取り出すだけ。鍛造炉はコアと材料を入れ、完成品は取り出すだけ
                    if (kind == Kind.JET_FORGE && getSlotIndex() == Forge.SLOT_CASSETTE) {
                        return isCassette(stack);
                    }
                    if (kind == Kind.JET_FORGE) {
                        // 加工中のコアは、サーバー側の口が取り出しを断る（SlotItemHandler の mayPickup）
                        return getSlotIndex() == Forge.SLOT_CORE ? io.github.genichimaruo.singulo.forge.JetForgeBlockEntity.isCore(stack)
                                : getSlotIndex() < Forge.SLOT_OUT && items.isItemValid(getSlotIndex(), stack);
                    }
                    return kind == Kind.WORMHOLE_MOUTH && ExoticCharge.isExoticMatter(stack);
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

    /** サーバー側で開く。 */
    public static void open(ServerPlayer player, BlockEntity be, Kind kind, IItemHandler items,
                            java.util.function.IntUnaryOperator values, Host host) {
        net.minecraftforge.network.NetworkHooks.openScreen(player, new net.minecraft.world.SimpleMenuProvider((id, inv, p) -> new DeviceMenu(id, inv, kind, be.getBlockPos(),
                        items, SyncedInts.server(kind.data, values), host),
                net.minecraft.network.chat.Component.translatable(be.getBlockState().getBlock().getDescriptionId())),
                buf -> {
                    buf.writeVarInt(kind.ordinal());
                    buf.writeBlockPos(be.getBlockPos());
                });
    }

    public static DeviceMenu client(int containerId, Inventory inventory, FriendlyByteBuf buf) {
        Kind kind = Kind.values()[buf.readVarInt()];
        return new DeviceMenu(containerId, inventory, kind, buf.readBlockPos(), new ItemStackHandler(Math.max(1, kind.slots)),
                SyncedInts.client(kind.data), null);
    }

    private static boolean isCassette(ItemStack stack) {
        return stack.is(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(io.github.genichimaruo.singulo.Singulo.id("collapsar_parallel_cassette")));
    }

    public Kind kind() {
        return kind;
    }

    public BlockPos pos() {
        return pos;
    }

    public int value(int index) {
        return data.getInt(index);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player)) return false;
        return host != null && player instanceof ServerPlayer sp && host.onButton(sp, id);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int machine = kind.slots;
        if (index < machine) {
            if (!moveItemStackTo(stack, machine, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (kind == Kind.WORMHOLE_MOUTH && ExoticCharge.isExoticMatter(stack)) {
            if (!moveItemStackTo(stack, 0, 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (kind == Kind.JET_FORGE && isCassette(stack)) {
            if (!moveItemStackTo(stack, Forge.SLOT_CASSETTE, Forge.SLOT_CASSETTE + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (kind == Kind.JET_FORGE && slots.get(Forge.SLOT_CORE).mayPlace(stack)) {
            if (!moveItemStackTo(stack, Forge.SLOT_CORE, Forge.SLOT_CORE + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (kind == Kind.JET_FORGE && slots.get(1).mayPlace(stack)) {
            if (!moveItemStackTo(stack, 1, Forge.SLOT_OUT, false)) {
                return ItemStack.EMPTY;
            }
        } else {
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
        if (!super.stillValid(player)) return false;
        BlockEntity be = player.level().getBlockEntity(pos);
        return be != null && io.github.genichimaruo.singulo.multiblock.Blueprints.withinMenuReach(player, pos);
    }
}
