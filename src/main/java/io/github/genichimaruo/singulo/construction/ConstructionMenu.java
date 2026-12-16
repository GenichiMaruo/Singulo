package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.construction.ConstructionRoster.Worker;
import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;
import static io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.SLOTS;

public class ConstructionMenu extends BlockEntityMenu {
    private static final int PLAYER_END = SLOTS + 36;
    public static final int MODULES_X = 185, GRID_X = 10, GRID_Y = 103;
    public static final int WIDTH = 248, HEIGHT = 240;
    public static final int OFFSET = 13 + 2 * 18, MIN_OFFSET = OFFSET + 1, MAX_OFFSET = OFFSET + 2;
    public static final int CLEAR_ENABLED = OFFSET + 3, TO_REMOVE = OFFSET + 4, EXCLUDED = OFFSET + 5;
    public static final int EXCAVATING = OFFSET + 6, EXAMPLE_X = OFFSET + 7, EXAMPLE_Y = OFFSET + 8;
    public static final int EXAMPLE_Z = OFFSET + 9, OPENING_APPROACH = OFFSET + 10, MANUAL_BLOCK = OFFSET + 11;
    public static final int MODE = OFFSET + 12, ETA = OFFSET + 13, CREW_LIMIT = OFFSET + 14;
    public static final int CREW_MAX = OFFSET + 15, RECRUIT_RANGE = OFFSET + 16, PLACE_FE = OFFSET + 17;
    public static final int REMOVE_FE = OFFSET + 18, FLIGHT_FE = OFFSET + 19, FLIGHT_CAPACITY = OFFSET + 20;
    public static final int RECRUIT_LIMIT = OFFSET + 21, DATA = OFFSET + 22;
    public static final int CANCEL = 0, START = 1, PAUSE = 2, RESUME = 3, AUTO = 4, SELECT = 5, LEFT = 6, RIGHT = 7;
    public static final int CLEAR = 8, EXCAVATE = 9;
    public static final int BUILD = 10, REPAIR = 11, SALVAGE = 12, PREV = 13, NEXT = 14, START_SALVAGE = 15;
    public static final int FEWER_WORKERS = 16, MORE_WORKERS = 17, START_REPAIR = 18;
    private int page;
    private final SyncedInts data;
    private final BlockPos pos;
    private final Player viewer;
    private ConstructionRoster roster;
    private long nextRefresh;

    ConstructionMenu(int id, Inventory inv, BlockPos pos, ItemStackHandler items, StationModules modules, SyncedInts data) {
        super(SinguloMenus.CONSTRUCTION_STATION.get(), id, inv, pos);
        this.pos = pos;
        viewer = inv.player;
        roster = new ConstructionRoster(id, true, List.of(), 0, 1, List.of());
        this.data = data;
        addDataSlots(data);
        int x = GuiFrame.inventoryX(WIDTH);
        for (int i = 0; i < SLOTS; i++) {
            int index = i;
            addSlot(new SlotItemHandler(items, i, i == 0 ? 22 : GRID_X + (i - 1) % 9 * 18,
                    i == 0 ? 26 : GRID_Y + (i - 1) / 9 * 18) {
                @Override
                public boolean mayPickup(Player player) {
                    if (player.level().isClientSide()) return index != 0 || value(7) == 0;
                    return stillValid(player) && ownerEntity() instanceof ConstructionStationBlockEntity be && !be.locked(index);
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return (index == 0 ? value(7) == 0 && isDesign(stack)
                            : !stack.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get())) && super.mayPlace(stack);
                }
            });
        }
        for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, x + i % 9 * 18, GuiFrame.inventoryY(HEIGHT) + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, x + i * 18, GuiFrame.hotbarY(HEIGHT)));
        // 既存の枠番号を変えないよう、モジュールは最後に足す。
        for (int i = 0; i < StationModules.SLOTS; i++) {
            addSlot(modules.slot(i, MODULES_X, GRID_Y));
        }
    }

    public static ConstructionMenu client(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        return new ConstructionMenu(id, inv, buf.readBlockPos(), new ItemStackHandler(SLOTS), new StationModules(false, () -> {}), SyncedInts.client(DATA));
    }

    public int value(int i) { return data.getInt(i); }
    private static boolean isDesign(ItemStack card) {
        return card.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) && !ConstructionBlueprintItem.isBlank(card);
    }
    public boolean hasDesign() { return isDesign(getSlot(0).getItem()); }
    /** 表示とクリックで同じ範囲を使う。サーバー側で整地の要求を掘削に拡大しない。 */
    public int clearanceAction(boolean shift) {
        return shift || value(0) == ConstructionStationBlockEntity.Status.NEEDS_DIG.ordinal() ? EXCAVATE : CLEAR;
    }
    public BlockPos station() { return pos; }
    public int firstModule() { return PLAYER_END; }
    public ConstructionRoster roster() { return roster; }
    void receive(ConstructionRoster update) { roster = update; }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || player.containerMenu != this
                || player.level().getGameTime() < nextRefresh || !stillValid(player)
                || !(ownerEntity() instanceof ConstructionStationBlockEntity be)) return;
        nextRefresh = player.level().getGameTime() + 10;
        var view = snapshot(be);
        if (!view.equals(roster)) {
            roster = view;
            PacketDistributor.sendToPlayer(player, roster);
        }
    }

    ConstructionRoster snapshot(ConstructionStationBlockEntity be) {
        List<UUID> selected = be.automatic() ? List.of() : be.selected();
        var workers = new TreeMap<UUID, Worker>();
        for (var a : be.candidates()) {
            UUID id = a.getUUID();
            workers.put(id, new Worker(id, a.nickname(), a.accent(), selected.contains(id), pos.equals(a.constructionStation()),
                    be.action(id).ordinal()));
        }
        // 離れた個体も選択を解除できる。再び近づけば同じ行に本名が戻る。
        for (UUID id : selected) {
            workers.computeIfAbsent(id, key -> new Worker(key,
                    Component.translatable("gui.singulo.work_console.worker.away"), 0x8A949E, true, false, 0));
        }
        var rows = be.materialReport();
        int pages = Math.max(1, Math.ceilDiv(rows.size(), ConstructionRoster.PAGE_SIZE));
        page = Math.clamp(page, 0, pages - 1);
        int first = page * ConstructionRoster.PAGE_SIZE;
        return new ConstructionRoster(containerId, be.automatic(), List.copyOf(workers.values()), page, pages,
                List.copyOf(rows.subList(first, Math.min(first + ConstructionRoster.PAGE_SIZE, rows.size()))));
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().isClientSide() || super.stillValid(player)
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64
                && ownerEntity() instanceof ConstructionStationBlockEntity be && be.allowed(player);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (player.level().isClientSide() || !stillValid(player)
                || !(ownerEntity() instanceof ConstructionStationBlockEntity be)) return false;
        nextRefresh = 0;
        return switch (button) {
            case START -> be.mode() == ConstructionStationBlockEntity.Mode.BUILD && be.start();
            case START_REPAIR -> be.mode() == ConstructionStationBlockEntity.Mode.REPAIR && be.start();
            case START_SALVAGE -> be.mode() == ConstructionStationBlockEntity.Mode.SALVAGE && be.start();
            case BUILD -> be.selectMode(ConstructionStationBlockEntity.Mode.BUILD);
            case REPAIR -> be.selectMode(ConstructionStationBlockEntity.Mode.REPAIR);
            case SALVAGE -> be.selectMode(ConstructionStationBlockEntity.Mode.SALVAGE);
            case PREV, NEXT -> {
                int next = page + (button == NEXT ? 1 : -1);
                if (next < 0 || next >= roster.pages()) yield false;
                page = next;
                yield true;
            }
            case CLEAR -> be.toggleClearance();
            case EXCAVATE -> be.toggleExcavation();
            case PAUSE -> be.pause();
            case RESUME -> be.resume();
            case CANCEL -> {
                if (!be.active()) yield false;
                be.cancel();
                yield true;
            }
            case AUTO, SELECT -> be.setAutomatic(button == AUTO);
            case FEWER_WORKERS, MORE_WORKERS -> be.changeCrewLimit(button == MORE_WORKERS ? 1 : -1);
            case LEFT, RIGHT -> be.shift(button == LEFT ? -1 : 1);
            default -> false;
        };
    }

    boolean pick(Player player, UUID id) {
        if (player.level().isClientSide() || !stillValid(player)
                || !(ownerEntity() instanceof ConstructionStationBlockEntity be) || be.automatic()) return false;
        nextRefresh = 0;
        return be.toggleWorker(id);
    }

    boolean edit(Player player, int action, String name) {
        if (player != viewer || player.level().isClientSide() || !stillValid(player)
                || !(ownerEntity() instanceof ConstructionStationBlockEntity be)
                || be.active() || be.status() == ConstructionStationBlockEntity.Status.FINISHED) return false;
        var card = be.inventory().getStackInSlot(0);
        if (!isDesign(card) || card.getCount() != 1) return false;
        switch (action) {
            case BlueprintEdit.RENAME -> {
                if (name.length() > BlueprintEdit.NAME_LIMIT || name.chars().anyMatch(c -> Character.isISOControl(c) || c == '§')) return false;
                // 改名だけでは設計位置・整地承認を無効にしない。
                if (name.isBlank()) card.remove(DataComponents.CUSTOM_NAME);
                else card.set(DataComponents.CUSTOM_NAME, Component.literal(name.strip()));
                be.setChanged();
            }
            case BlueprintEdit.COPY -> {
                var inventory = player.getInventory();
                int slot = BlueprintEdit.blankSlot(inventory);
                if (slot < 0) return false;
                inventory.setItem(slot, BlueprintEdit.duplicate(card));
                inventory.setChanged();
                player.sendOverlayMessage(Component.translatable("gui.singulo.construction.copied"));
            }
            case BlueprintEdit.ROTATE, BlueprintEdit.MIRROR -> {
                if (action == BlueprintEdit.MIRROR && !BlueprintEdit.canMirror(card)) return false;
                return be.transformBlueprint(BlueprintEdit.transform(card, action == BlueprintEdit.MIRROR));
            }
            default -> { return false; }
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !stillValid(player)) return ItemStack.EMPTY;
        var slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), original = stack.copy();
        if (index < SLOTS || index >= PLAYER_END) {
            if (!moveItemStackTo(stack, SLOTS, PLAYER_END, true)) return ItemStack.EMPTY;
        } else if (stack.getItem() instanceof StationModuleItem) {
            if (!moveItemStackTo(stack, PLAYER_END, slots.size(), false)) return ItemStack.EMPTY;
        } else if (stack.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get())) {
            if (!moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 1, SLOTS, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
