package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Isolated port of the station wire layout; unavailable original job modes remain rejected. */
public final class ConstructionMenu extends AbstractContainerMenu {
    static final int STATION_END = ConstructionStationBlockEntity.SLOTS, PLAYER_END = STATION_END + 36;
    static final int MODULE_END = PLAYER_END + StationModules.SLOTS;
    static final int WIDTH = 248, HEIGHT = 240, GRID_X = 10, GRID_Y = 103, MODULES_X = 185;
    public static final int CANCEL = 0, START = 1, PAUSE = 2, RESUME = 3, AUTO = 4, SELECT = 5;
    public static final int OFFSET = 49, MODE = 61, ETA = 62, CREW_LIMIT = 63, CREW_MAX = 64, RECRUIT_RANGE = 65,
            PLACE_FE = 66, RECRUIT_LIMIT = 70, DATA = 71;

    private final Player viewer;
    private final ConstructionStationBlockEntity station;
    private final BlockPos pos;
    private final SyncedInts values;

    static MenuType<ConstructionMenu> registerIsolated() {
        final class Holder { MenuType<ConstructionMenu> type; }
        var holder = new Holder();
        holder.type = Registry.register(BuiltInRegistries.MENU, SinguloFabric.id("construction_station"),
                new ExtendedScreenHandlerType<>((id, inv, pos) -> new ConstructionMenu(holder.type, id, inv, pos, null), BlockPos.STREAM_CODEC));
        PayloadTypeRegistry.playC2S().register(Pick.TYPE, Pick.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, context) -> {
            var player = context.player();
            if (player.containerMenu instanceof ConstructionMenu menu && menu.containerId == payload.containerId())
                menu.pick(player, payload.worker());
        });
        return holder.type;
    }

    record Pick(int containerId, UUID worker) implements CustomPacketPayload {
        static final Type<Pick> TYPE = new Type<>(SinguloFabric.id("construction_pick"));
        static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Pick::containerId, UUIDUtil.STREAM_CODEC, Pick::worker, Pick::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    ConstructionMenu(MenuType<?> type, int id, Inventory inv, ConstructionStationBlockEntity station) {
        this(type, id, inv, station.getBlockPos(), station);
    }

    private ConstructionMenu(MenuType<?> type, int id, Inventory inv, BlockPos pos, ConstructionStationBlockEntity station) {
        super(type, id);
        viewer = inv.player;
        this.station = station;
        this.pos = pos.immutable();
        values = station == null ? SyncedInts.client(DATA) : SyncedInts.server(DATA, station::menuValue);
        addDataSlots(values);
        var clientStock = new SimpleContainer(STATION_END);
        for (int i = 0; i < STATION_END; i++) {
            int index = i;
            addSlot(new Slot(clientStock, i, i == 0 ? 22 : GRID_X + (i - 1) % 9 * 18,
                    i == 0 ? 26 : GRID_Y + (i - 1) / 9 * 18) {
                @Override public ItemStack getItem() { return station == null ? super.getItem() : station.item(index); }
                // Station stock is defensively copied. All server mutations go through checked station methods below.
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean mayPlace(ItemStack item) { return false; }
            });
        }
        int x = GuiFrame.inventoryX(WIDTH);
        for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, x + i % 9 * 18, GuiFrame.inventoryY(HEIGHT) + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, x + i * 18, GuiFrame.hotbarY(HEIGHT)));
        // Keep the original trailing indices. As for stock, route server writes through the station.
        var modules = new SimpleContainer(StationModules.SLOTS);
        for (int i = 0; i < StationModules.SLOTS; i++) {
            int moduleIndex = i;
            addSlot(new Slot(modules, i, MODULES_X + i % StationModules.COLUMNS * 18,
                    GRID_Y + i / StationModules.COLUMNS * 18) {
                @Override public ItemStack getItem() { return station == null ? super.getItem() : station.module(moduleIndex); }
                @Override public int getMaxStackSize() { return 1; }
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            });
        }
    }

    public int value(int index) { return values.getInt(index); }
    public BlockPos station() { return pos; }

    @Override public boolean stillValid(Player player) {
        return player == viewer && (station != null ? station.allowed(player)
                : viewer.level().isClientSide && viewer.distanceToSqr(pos.getCenter()) <= 64);
    }

    private boolean active(Player player) { return station != null && player.containerMenu == this && stillValid(player); }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!active(player)) return false;
        return switch (button) {
            case START -> station.menuStart(player);
            case PAUSE -> station.menuPause(player);
            case RESUME -> station.menuResume(player);
            case CANCEL -> station.menuCancel(player);
            case AUTO, SELECT -> station.menuAutomatic(player, button == AUTO);
            default -> false;
        };
    }

    boolean pick(Player player, UUID worker) { return active(player) && station.menuPick(player, worker); }

    @Override public void clicked(int slot, int button, ClickType kind, Player player) {
        if (!active(player)) return;
        if (slot >= 0 && slot < STATION_END) {
            if (kind == ClickType.QUICK_MOVE) quickMoveStack(player, slot);
            else if (kind == ClickType.PICKUP && (button == 0 || button == 1)) {
                var held = getCarried();
                if (held.isEmpty()) {
                    int count = station.menuAvailable(slot);
                    setCarried(station.take(player, slot, button == 1 ? (count + 1) / 2 : count));
                } else {
                    int amount = station.insert(player, slot, held.copyWithCount(button == 1 ? 1 : held.getCount()));
                    held.shrink(amount);
                    if (held.isEmpty()) setCarried(ItemStack.EMPTY);
                }
            }
            return;
        }
        if (slot >= PLAYER_END && slot < MODULE_END) {
            int index = slot - PLAYER_END;
            if (kind == ClickType.QUICK_MOVE) quickMoveStack(player, slot);
            else if (kind == ClickType.PICKUP && (button == 0 || button == 1)) {
                var held = getCarried();
                if (held.isEmpty()) setCarried(station.removeModule(player, index));
                else if (station.installModule(player, index, held) && held.isEmpty()) setCarried(ItemStack.EMPTY);
            }
            return;
        }
        if (slot == -999 || slot >= STATION_END && slot < PLAYER_END) super.clicked(slot, button, kind, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!active(player) || index < 0 || index >= MODULE_END) return ItemStack.EMPTY;
        if (index < STATION_END || index >= PLAYER_END) {
            boolean module = index >= PLAYER_END;
            int number = module ? index - PLAYER_END : index;
            var stored = module ? station.module(number) : station.item(number);
            int movable = module ? stored.getCount() : station.menuAvailable(number);
            if (movable == 0) return ItemStack.EMPTY;
            // Capacity computed from the same live player slots that will receive the removed stock.
            int space = 0;
            for (int i = STATION_END; i < PLAYER_END; i++) {
                var s = getSlot(i);
                var current = s.getItem();
                if (current.isEmpty() || ItemStack.isSameItemSameComponents(stored, current))
                    space += Math.max(0, s.getMaxStackSize(stored) - current.getCount());
            }
            var removed = module ? (space >= movable ? station.removeModule(player, number) : ItemStack.EMPTY)
                    : station.take(player, number, Math.min(space, movable));
            if (removed.isEmpty()) return ItemStack.EMPTY;
            var result = removed.copy();
            moveItemStackTo(removed, STATION_END, PLAYER_END, true);
            if (!removed.isEmpty()) {
                if (module) station.installModule(player, number, removed);
                else station.insert(player, number, removed);
            }
            return result;
        }
        var slot = getSlot(index);
        var stack = slot.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        var original = stack.copy();
        if (stack.getItem() instanceof StationModuleItem) {
            for (int i = 0; i < StationModules.SLOTS && !stack.isEmpty(); i++) station.installModule(player, i, stack);
        } else if (stack.getItem() instanceof ConstructionBlueprintItem) station.insert(player, 0, stack);
        else for (int i = 1; i < STATION_END && !stack.isEmpty(); i++) station.insert(player, i, stack);
        if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }
}
