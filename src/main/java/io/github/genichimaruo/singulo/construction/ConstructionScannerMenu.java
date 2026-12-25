package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.items.SlotItemHandler;

/** 装置内の原本を編集する。機械の参照元は設計図台を開いた人の所持品だけ。 */
public final class ConstructionScannerMenu extends BlockEntityMenu {
    public static final int WIDTH = 248, HEIGHT = 240;
    // 既存のプレイヤー36枠とオフハンドの後ろに原本を追加する。
    public static final int CARD_SLOT = 37;
    public static final int START = 0, STOP = 1, WRITE = 2, CONTROLLER = 52, SET_SIZE = 95;
    private static final int TABLE = 0, STATUS = 1, TICKS = 2, TOTAL = 3, ERROR = 4, X = 5, Y = 6, Z = 7, BLOCK = 8;
    private static final int KIND = 9, SOURCE = 10, SIZE = 11, READY = 12, ENERGY = 13, SCAN_COST = 14, CAPACITY = 15, DATA = 16;
    private static final Blueprints.Kind[] KINDS = Blueprints.Kind.values();
    private static final String MSG = "message.singulo.construction.";
    public static final Component POSITION_ISSUE = Component.translatable(MSG + "scanner_position");
    private final BlockPos pos;
    private final Inventory inventory;
    private final SyncedInts data;
    private int error, errorBlock;
    private BlockPos errorPos = BlockPos.ZERO;
    @Nullable private ConstructionDesign design;

    ConstructionScannerMenu(int id, Inventory inv, ConstructionScannerBlockEntity scanner) {
        this(id, inv, scanner.getBlockPos(), scanner, null);
    }

    ConstructionScannerMenu(int id, Inventory inv, BlueprintTableBlockEntity table) {
        this(id, inv, table.getBlockPos(), null, table);
    }

    private ConstructionScannerMenu(int id, Inventory inv, BlockPos pos, @Nullable ConstructionScannerBlockEntity scanner,
                                    @Nullable BlueprintTableBlockEntity table) {
        super(SinguloMenus.CONSTRUCTION_SCANNER.get(), id, inv, pos);
        this.pos = pos;
        inventory = inv;
        data = inv.player.level().isClientSide ? SyncedInts.client(DATA) : SyncedInts.server(DATA, i -> switch (i) {
            case TABLE -> table == null ? 0 : 1;
            case STATUS -> scanner == null || !scanner.busy() ? 0 : scanner.scanningFor(inv.player) ? 2 : 1;
            case TICKS -> scanner != null && scanner.busy() ? scanner.progressTicks() : 0;
            case TOTAL -> scanner == null ? 0 : scanner.totalTicks();
            case ERROR -> error;
            case X -> errorPos.getX();
            case Y -> errorPos.getY();
            case Z -> errorPos.getZ();
            case BLOCK -> errorBlock;
            case KIND -> design == null ? 0 : design.kind.ordinal() + 1;
            case SOURCE -> design == null ? 0 : design.source + 1;
            case SIZE -> design == null ? 0 : design.size();
            case READY -> design != null && design.ready(inv, card()) ? 1 : 0;
            case ENERGY -> scanner == null ? 0 : scanner.energy().getEnergyStored();
            case SCAN_COST -> scanner == null ? 0 : scanner.scanCost();
            case CAPACITY -> scanner == null ? 0 : scanner.energy().getMaxEnergyStored();
            default -> 0;
        });
        addDataSlots(data);
        int x = GuiFrame.inventoryX(WIDTH);
        for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, x + i % 9 * 18, GuiFrame.inventoryY(HEIGHT) + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, x + i * 18, GuiFrame.hotbarY(HEIGHT)));
        addSlot(new Slot(inv, Inventory.SLOT_OFFHAND, 14, GuiFrame.hotbarY(HEIGHT)));
        var input = scanner != null ? scanner.inventory() : table != null ? table.inventory()
                : new BlueprintSlot(() -> {}, () -> false);
        addSlot(new SlotItemHandler(input, 0, 10, 25) {
            @Override public boolean mayPlace(ItemStack stack) { return !busy() && super.mayPlace(stack); }
            @Override public boolean mayPickup(Player player) { return !busy() && super.mayPickup(player); }
            @Override public void setChanged() {
                super.setChanged();
                error = 0;
                if (design != null) design.select(getItem());
                if (ownerEntity() != null) ownerEntity().setChanged();
            }
        });
        if (table != null && !chooseController(inv.selected) && !chooseController(Inventory.SLOT_OFFHAND)) {
            for (int i = 0; i < 36; i++) if (chooseController(i)) break;
        }
    }

    public static ConstructionScannerMenu client(int id, Inventory inv, FriendlyByteBuf buf) {
        return new ConstructionScannerMenu(id, inv, buf.readBlockPos(), null, null);
    }

    static boolean allowedAt(Player player, BlockPos pos) {
        return player.level() instanceof ServerLevel server && player.isAlive() && !player.isSpectator()
                && player.distanceToSqr(pos.getCenter()) <= 64 && LoadedChunks.at(server, pos) && server.mayInteract(player, pos)
                && !ShieldTowerBlockEntity.locked(server, pos, player);
    }

    private static boolean validSlot(int slot) { return slot >= 0 && slot < 36 || slot == Inventory.SLOT_OFFHAND; }

    public BlockPos scanner() { return pos; }
    public boolean table() { return data.getInt(TABLE) != 0; }
    public boolean busy() { return data.getInt(STATUS) != 0; }
    public boolean ownScan() { return data.getInt(STATUS) == 2; }
    public float progress() { return data.getInt(TICKS) / (float) Math.max(1, data.getInt(TOTAL)); }
    public ItemStack card() { return getSlot(CARD_SLOT).getItem(); }

    @Nullable
    static Blueprints.Kind controllerKind(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem block ? Blueprints.kindOf(block.getBlock()) : null;
    }

    @Nullable
    public Blueprints.Kind controllerAt(int slot) {
        return validSlot(slot) ? controllerKind(inventory.getItem(slot)) : null;
    }

    @Nullable
    public Blueprints.Kind controller() {
        int id = data.getInt(KIND) - 1;
        return id >= 0 && id < KINDS.length ? KINDS[id] : null;
    }

    public int controllerSlot() { return data.getInt(SOURCE) - 1; }
    public int designSize() { return data.getInt(SIZE); }
    public boolean canWrite() { return !busy() && data.getInt(READY) != 0; }

    private boolean chooseController(int slot) {
        var kind = controllerAt(slot);
        if (kind == null) return false;
        design = new ConstructionDesign(kind, slot, inventory, card());
        return true;
    }

    @Nullable
    private Component selectionIssue(ItemStack card) {
        if (card.isEmpty()) return Component.translatable("gui.singulo.construction_scanner.empty");
        var a = SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_CORNER.get());
        var b = SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_END.get());
        if (a == null || b == null) return Component.translatable(MSG + "scanner_hint");
        var level = inventory.player.level();
        if (!level.dimension().equals(a.dimension()) || !level.dimension().equals(b.dimension())) {
            return Component.translatable(MSG + "dimension");
        }
        try {
            RecordedStructure.validateBounds(a.pos(), b.pos());
        } catch (RecordedStructure.Invalid invalid) {
            return Component.translatable(MSG + "large", RecordedStructure.MAX_SIDE);
        }
        var min = io.github.genichimaruo.singulo.compat.Legacy.min(a.pos(), b.pos());
        var max = io.github.genichimaruo.singulo.compat.Legacy.max(a.pos(), b.pos());
        if (!ConstructionScannerBlockEntity.validPosition(pos, min, max)) return POSITION_ISSUE;
        if (!level.isInWorldBounds(min) || !level.isInWorldBounds(max)
                || !level.getWorldBorder().isWithinBounds(min) || !level.getWorldBorder().isWithinBounds(max)
                || !LoadedChunks.between(level, min, max)) {
            return Component.translatable(MSG + "unloaded", min.getX(), min.getY(), min.getZ());
        }
        return null;
    }

    public int energy() { return data.getInt(ENERGY); }
    public int capacity() { return data.getInt(CAPACITY); }

    public int scanCost() { return data.getInt(SCAN_COST); }

    public boolean canStart() {
        return !table() && !busy() && selectionIssue(card()) == null && energy() >= scanCost();
    }

    @Nullable
    public BlockPos failedAt() {
        if (data.getInt(ERROR) != 1 && data.getInt(ERROR) != 2) return null;
        return new BlockPos(data.getInt(X), data.getInt(Y), data.getInt(Z));
    }

    @Nullable
    public Component issue() {
        if (busy()) return ownScan() ? null : Component.translatable(MSG + "busy");
        if (table()) return card().isEmpty() ? Component.translatable("gui.singulo.construction_scanner.empty") : null;
        var problem = selectionIssue(card());
        if (problem != null) return problem;
        if (energy() < scanCost()) return Component.translatable("gui.singulo.construction.power");
        return switch (data.getInt(ERROR)) {
            case 1 -> Component.translatable(MSG + "unsupported", Block.stateById(data.getInt(BLOCK)).getBlock().getName(),
                    data.getInt(X), data.getInt(Y), data.getInt(Z));
            case 2 -> Component.translatable(MSG + "unloaded", data.getInt(X), data.getInt(Y), data.getInt(Z));
            case 3 -> Component.translatable(MSG + "empty");
            case 4 -> Component.translatable(MSG + "data_limit");
            default -> null;
        };
    }

    void failed(RecordedStructure.Invalid failure) {
        errorPos = failure.pos() == null ? pos : failure.pos();
        error = switch (failure.reason()) {
            case "unsupported" -> 1;
            case "unloaded" -> 2;
            case "data_limit" -> 4;
            default -> 3;
        };
        if (error == 1) errorBlock = Block.getId(inventory.player.level().getBlockState(errorPos));
    }

    @Override
    public boolean stillValid(Player player) {
        if (player != inventory.player) return false;
        if (player.level().isClientSide) return true;
        if (!super.stillValid(player)) return false;
        if (ownerEntity() instanceof ConstructionScannerBlockEntity be) return be.allowed(player);
        return ownerEntity() instanceof BlueprintTableBlockEntity table && table.allowed(player);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (player.level().isClientSide || player.containerMenu != this || !stillValid(player)) return false;
        if (ownerEntity() instanceof ConstructionScannerBlockEntity scanner) {
            if (button == STOP) return scanner.cancel(player);
            if (button != START || !canStart() || !scanner.start(player)) return false;
            error = 0;
            return true;
        }
        if (button >= SET_SIZE) return design != null && design.resize(button - SET_SIZE);
        if (button >= CONTROLLER) return chooseController(button - CONTROLLER);
        if (button != WRITE || design == null || !canWrite()) return false;
        var output = card();
        ConstructionBlueprintItem.design(output, design.kind, design.size());
        getSlot(CARD_SLOT).setChanged();
        player.displayClientMessage(Component.translatable(MSG + "designed", ConstructionBlueprintItem.description(output)), true);
        if (ownerEntity() instanceof BlueprintTableBlockEntity table) {
            SinguloSounds.playAt(player.level(), table.getBlockPos(), "blueprint_table.write", 1.0F, 1.0F);
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index > CARD_SLOT || busy() || !stillValid(player)) return ItemStack.EMPTY;
        var slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        if (index != CARD_SLOT && !getSlot(CARD_SLOT).mayPlace(slot.getItem())) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        if (index == CARD_SLOT) {
            if (!moveItemStackTo(stack, 0, 36, true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, CARD_SLOT, CARD_SLOT + 1, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }
}
