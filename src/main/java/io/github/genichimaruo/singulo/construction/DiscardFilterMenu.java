package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.construction.StationModuleItem.Kind;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 廃棄フィルターと質量ペレット変換のモジュールの設定画面。手に持ったモジュールか、露天採掘ステーションに積んだモジュールを書き換える。
 * 一覧の枠はアイテムの見本で、入れても外しても持ち物は増減しない。
 */
public final class DiscardFilterMenu extends AbstractContainerMenu {
    public static final int WIDTH = 212, HEIGHT = 230, COLUMNS = 11, GRID_X = 8, GRID_Y = 40;
    public static final int BLACKLIST = 0, WHITELIST = 1, RESET = 2, CLEAR = 3, BACK = 4;
    /** ADD + アイテムの番号。JEI から見本を置くときに使う。 */
    public static final int ADD = 16;
    private static final int LIMIT = DiscardFilter.LIMIT, MODE = 0, CHANGED = 1, CONVERTS = 2, DATA = 3;

    private final Player player;
    /** 手に持ったモジュールを開いたときの手。ステーションから開いたなら null。 */
    @Nullable private final InteractionHand hand;
    private final Supplier<ItemStack> module;
    private final Runnable edited;
    @Nullable private final OpenPitStationBlockEntity station;
    private final SimpleContainer samples = new SimpleContainer(LIMIT);
    private final ContainerData data;
    @Nullable private DiscardFilter shown;

    private DiscardFilterMenu(int id, Inventory inventory, @Nullable InteractionHand hand, @Nullable OpenPitStationBlockEntity station,
                              Supplier<ItemStack> module, Runnable edited) {
        super(SinguloMenus.DISCARD_FILTER.get(), id);
        this.player = inventory.player;
        this.hand = hand;
        this.station = station;
        this.module = module;
        this.edited = edited;
        for (int i = 0; i < LIMIT; i++) {
            int sampleX = GRID_X + i % COLUMNS * 18, sampleY = GRID_Y + i / COLUMNS * 18;
            addSlot(new GuardedSlot(samples, i, sampleX, sampleY, true));
        }
        int x = GuiFrame.inventoryX(WIDTH), held = hand == InteractionHand.MAIN_HAND ? inventory.selected : -1;
        for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, i + 9, x + i % 9 * 18, GuiFrame.inventoryY(HEIGHT) + i / 9 * 18));
        for (int i = 0; i < 9; i++) {
            boolean locked = i == held;
            int slotX = x + i * 18, slotY = GuiFrame.hotbarY(HEIGHT);
            addSlot(new GuardedSlot(inventory, i, slotX, slotY, locked));
        }
        data = client() ? new SimpleContainerData(DATA) : new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case MODE -> filter().whitelist();
                    case CHANGED -> filter().changed();
                    default -> module.get().getItem() instanceof StationModuleItem item && item.kind == Kind.MASS_PELLET;
                } ? 1 : 0;
            }

            @Override
            public void set(int index, int value) {}

            @Override
            public int getCount() { return DATA; }
        };
        addDataSlots(data);
        if (!client()) refresh();
    }

    public static DiscardFilterMenu client(int id, Inventory inventory, FriendlyByteBuf buf) {
        return new DiscardFilterMenu(id, inventory, buf.readBoolean() ? buf.readEnum(InteractionHand.class) : null, null, () -> ItemStack.EMPTY, () -> {});
    }

    private static boolean editable(ItemStack stack) {
        return stack.getItem() instanceof StationModuleItem item && item.kind.filters();
    }

    /** 手に持ったモジュールを開く。開いた現物だけを書き換える。 */
    static DiscardFilterMenu held(int id, Inventory inventory, InteractionHand hand) {
        var player = inventory.player;
        var opened = player.getItemInHand(hand);
        return new DiscardFilterMenu(id, inventory, hand, null,
                () -> player.isAlive() && player.getItemInHand(hand) == opened && editable(opened) ? opened : ItemStack.EMPTY, inventory::setChanged);
    }

    /** ステーションに積んだモジュールを開く。 */
    static DiscardFilterMenu installed(int id, Inventory inventory, OpenPitStationBlockEntity station) {
        return new DiscardFilterMenu(id, inventory, null, station,
                () -> station.reachable(inventory.player) ? station.modules().filter() : ItemStack.EMPTY, station.modules()::edited);
    }

    static void open(ServerPlayer player, InteractionHand hand) {
        var title = player.getItemInHand(hand).getHoverName();
        show(player, title, (id, inv, p) -> held(id, inv, hand), buf -> { buf.writeBoolean(true); buf.writeEnum(hand); });
    }

    static void open(ServerPlayer player, OpenPitStationBlockEntity station) {
        show(player, station.modules().filter().getHoverName(), (id, inv, p) -> installed(id, inv, station), buf -> buf.writeBoolean(false));
    }

    /** 画面から画面へ移るときに一度閉じると、カーソルが中央へ飛ぶ。閉じずに差し替える。 */
    private static void show(ServerPlayer player, Component title, net.minecraft.world.inventory.MenuConstructor menu, Consumer<FriendlyByteBuf> extra) {
        net.minecraftforge.network.NetworkHooks.openScreen(player, new MenuProvider() {
            @Override
            public Component getDisplayName() { return title; }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inventory, Player p) { return menu.createMenu(id, inventory, p); }

        }, extra);
    }

    private static final class GuardedSlot extends Slot {
        private final boolean locked;

        private GuardedSlot(net.minecraft.world.Container container, int index, int x, int y, boolean locked) {
            super(container, index, x, y);
            this.locked = locked;
        }

        @Override public boolean mayPlace(ItemStack stack) { return !locked; }
        @Override public boolean mayPickup(Player player) { return !locked; }
    }

    private boolean client() { return player.level().isClientSide; }
    private DiscardFilter filter() { return DiscardFilter.of(module.get()); }
    public boolean whitelist() { return data.get(MODE) != 0; }
    /** 今のモードの一覧を、初めの状態から変えているか。 */
    public boolean changed() { return data.get(CHANGED) != 0; }
    /** 選んだ物を、捨てずに質量ペレットへ変えるモジュールか。 */
    public boolean converts() { return data.get(CONVERTS) != 0; }
    /** ステーションの画面から開いたか。 */
    public boolean fromStation() { return hand == null; }

    /** 一覧に並んでいる数。 */
    public int listed() {
        int count = 0;
        for (int i = 0; i < LIMIT; i++) if (!samples.getItem(i).isEmpty()) count++;
        return count;
    }

    private void fill(List<Item> items) {
        for (int i = 0; i < LIMIT; i++) samples.setItem(i, i < items.size() ? new ItemStack(items.get(i)) : ItemStack.EMPTY);
    }

    /** ほかの人が同じモジュールを変えたときも、一覧を出し直す。 */
    private void refresh() {
        var now = filter();
        if (now == shown) return;
        shown = now;
        fill(now.items());
    }

    private boolean save(DiscardFilter next) {
        var stack = module.get();
        if (stack.isEmpty() || next.equals(DiscardFilter.of(stack))) return false;
        next.save(stack);
        edited.run();
        refresh();
        return true;
    }

    /** 見本を足す・外す。クライアントでは、届くまでの間だけ先に並べておく。 */
    private void edit(Item item, boolean add) {
        if (!client()) {
            save(add ? filter().add(item) : filter().remove(item));
            return;
        }
        var items = new ArrayList<Item>();
        for (int i = 0; i < LIMIT; i++) if (!samples.getItem(i).isEmpty()) items.add(samples.getItem(i).getItem());
        if (!add) items.remove(item);
        else if (items.size() < LIMIT && !items.contains(item)) items.add(item);
        fill(items);
    }

    @Override
    public void clicked(int slotId, int button, ClickType type, Player p) {
        if (!stillValid(p)) return;
        if (slotId >= 0 && slotId < LIMIT) {
            if (type == ClickType.PICKUP || type == ClickType.QUICK_MOVE) {
                var sample = samples.getItem(slotId);
                if (!getCarried().isEmpty()) edit(getCarried().getItem(), true);
                else if (!sample.isEmpty()) edit(sample.getItem(), false);
            }
            return;
        }
        // 開いているモジュールを、数字キーやオフハンドの入れ替えで動かさない。
        if (type == ClickType.SWAP && hand != null && button == (hand == InteractionHand.OFF_HAND ? Inventory.SLOT_OFFHAND : p.getInventory().selected)) return;
        super.clicked(slotId, button, type, p);
    }

    /** 持ち物の Shift+クリックは、一覧に足すだけで動かさない。 */
    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        if (index >= LIMIT && index < slots.size() && slots.get(index).hasItem()) edit(slots.get(index).getItem().getItem(), true);
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != samples && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return slot.container != samples;
    }

    @Override
    public boolean clickMenuButton(Player p, int button) {
        if (!(p instanceof ServerPlayer sp) || !stillValid(p)) return false;
        if (button >= ADD) {
            var item = BuiltInRegistries.ITEM.byId(button - ADD);
            return item != net.minecraft.world.item.Items.AIR && save(filter().add(item));
        }
        return switch (button) {
            case BLACKLIST, WHITELIST -> save(filter().mode(button == WHITELIST));
            case RESET -> save(filter().reset());
            case CLEAR -> save(filter().clear());
            case BACK -> {
                if (station != null) show(sp, station.getDisplayName(), station, buf -> buf.writeBlockPos(station.getBlockPos()));
                yield station != null;
            }
            default -> false;
        };
    }

    @Override
    public void broadcastChanges() {
        if (!client()) refresh();
        super.broadcastChanges();
    }

    @Override
    public boolean stillValid(Player p) {
        return p == player && (client() || !module.get().isEmpty());
    }
}
