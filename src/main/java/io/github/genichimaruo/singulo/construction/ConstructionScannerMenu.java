package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/** 所持品を直接参照する。画面を閉じても設計図の移動や返却は発生しない。 */
public final class ConstructionScannerMenu extends BlockEntityMenu {
    public static final int WIDTH = 248, HEIGHT = 240;
    public static final int START = 0, STOP = 1, SELECT = 10;
    private static final int CARD = 0, STATUS = 1, TICKS = 2, TOTAL = 3, ERROR = 4, X = 5, Y = 6, Z = 7, BLOCK = 8;
    private static final int DATA = 9;
    private static final String MSG = "message.singulo.construction.";
    private final BlockPos pos;
    private final Inventory inventory;
    private final SyncedInts data;
    private int selection = -1, error, errorBlock;
    private BlockPos errorPos = BlockPos.ZERO;

    ConstructionScannerMenu(int id, Inventory inv, ConstructionScannerBlockEntity scanner) {
        this(id, inv, scanner.getBlockPos(), scanner);
    }

    private ConstructionScannerMenu(int id, Inventory inv, BlockPos pos, @Nullable ConstructionScannerBlockEntity scanner) {
        super(SinguloMenus.CONSTRUCTION_SCANNER.get(), id, inv, pos);
        this.pos = pos;
        inventory = inv;
        if (scanner != null) {
            selection = scanner.activeSlot(inv.player);
            if (selection < 0) selection = initialSlot();
        }
        data = inv.player.level().isClientSide ? SyncedInts.client(DATA) : SyncedInts.server(DATA, i -> switch (i) {
            case CARD -> selection + 1;
            case STATUS -> scanner == null || !scanner.busy() ? 0 : scanner.activeSlot(inv.player) >= 0 ? 2 : 1;
            case TICKS -> scanner != null && scanner.busy() ? scanner.progressTicks() : 0;
            case TOTAL -> scanner == null || scanner.scanBounds() == null ? 0
                    : (int) scanner.scanBounds().getYsize() * ConstructionScannerBlockEntity.TICKS_PER_LAYER;
            case ERROR -> error;
            case X -> errorPos.getX();
            case Y -> errorPos.getY();
            case Z -> errorPos.getZ();
            case BLOCK -> errorBlock;
            default -> 0;
        });
        addDataSlots(data);
        int x = GuiFrame.inventoryX(WIDTH);
        for (int i = 0; i < 27; i++) addCardSlot(i + 9, x + i % 9 * 18, GuiFrame.inventoryY(HEIGHT) + i / 9 * 18);
        for (int i = 0; i < 9; i++) addCardSlot(i, x + i * 18, GuiFrame.hotbarY(HEIGHT));
        // オフハンドに書いた結果も通常のコンテナ同期に含める。表示は選択欄で行う。
        addCardSlot(Inventory.SLOT_OFFHAND, -1000, -1000);
    }

    private void addCardSlot(int slot, int x, int y) {
        addSlot(new Slot(inventory, slot, x, y) {
            @Override public boolean isActive() { return slot != Inventory.SLOT_OFFHAND; }
            @Override public boolean mayPickup(Player player) { return false; }
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
    }

    public static ConstructionScannerMenu client(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        return new ConstructionScannerMenu(id, inv, buf.readBlockPos(), null);
    }

    static boolean allowedAt(Player player, BlockPos pos) {
        return player.level() instanceof ServerLevel server && player.isAlive() && !player.isSpectator()
                && player.distanceToSqr(pos.getCenter()) <= 64 && server.isLoaded(pos) && server.mayInteract(player, pos)
                && !ShieldTowerBlockEntity.locked(server, pos, player);
    }

    static boolean validSlot(int slot) { return slot >= 0 && slot < 36 || slot == Inventory.SLOT_OFFHAND; }

    private int initialSlot() {
        // 手にした原本を開きたい場合に、別の範囲選択済みの設計図へ飛ばないようにする。
        if (!card(inventory.selected).isEmpty()) return inventory.selected;
        if (!card(Inventory.SLOT_OFFHAND).isEmpty()) return Inventory.SLOT_OFFHAND;
        int best = -1;
        for (int slot = 0; slot < 36; slot++) {
            if (card(slot).isEmpty()) continue;
            if (selectionIssue(card(slot)) == null) return slot;
            if (best < 0) best = slot;
        }
        return best;
    }

    public BlockPos scanner() { return pos; }
    public int selected() { return data.getInt(CARD) - 1; }
    public boolean busy() { return data.getInt(STATUS) != 0; }
    public boolean ownScan() { return data.getInt(STATUS) == 2; }
    public float progress() { return data.getInt(TICKS) / (float) Math.max(1, data.getInt(TOTAL)); }
    public ItemStack card() { return card(selected()); }

    public ItemStack card(int slot) {
        if (!validSlot(slot)) return ItemStack.EMPTY;
        var stack = inventory.getItem(slot);
        return stack.getItem() instanceof ConstructionBlueprintItem ? stack : ItemStack.EMPTY;
    }

    @Nullable
    private Component selectionIssue(ItemStack card) {
        if (card.isEmpty()) return Component.translatable("gui.singulo.construction_scanner.empty");
        var a = card.get(SinguloComponents.CONSTRUCTION_CORNER.get());
        var b = card.get(SinguloComponents.CONSTRUCTION_END.get());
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
        var min = BlockPos.min(a.pos(), b.pos());
        var max = BlockPos.max(a.pos(), b.pos());
        if (!level.isInWorldBounds(min) || !level.isInWorldBounds(max)
                || !level.getWorldBorder().isWithinBounds(min) || !level.getWorldBorder().isWithinBounds(max)
                || !level.hasChunksAt(min, max)) {
            return Component.translatable(MSG + "unloaded", min.getX(), min.getY(), min.getZ());
        }
        return null;
    }

    public boolean canStart() { return !busy() && selectionIssue(card()) == null; }

    @Nullable
    public BlockPos failedAt() {
        if (data.getInt(ERROR) != 1 && data.getInt(ERROR) != 2) return null;
        return new BlockPos(data.getInt(X), data.getInt(Y), data.getInt(Z));
    }

    @Nullable
    public Component issue() {
        if (busy()) return ownScan() ? null : Component.translatable(MSG + "busy");
        var problem = selectionIssue(card());
        if (problem != null) return problem;
        return switch (data.getInt(ERROR)) {
            case 1 -> Component.translatable(MSG + "unsupported", Block.stateById(data.getInt(BLOCK)).getBlock().getName(),
                    data.getInt(X), data.getInt(Y), data.getInt(Z));
            case 2 -> Component.translatable(MSG + "unloaded", data.getInt(X), data.getInt(Y), data.getInt(Z));
            case 3 -> Component.translatable(MSG + "empty");
            default -> null;
        };
    }

    void failed(RecordedStructure.Invalid failure) {
        errorPos = failure.pos() == null ? pos : failure.pos();
        error = switch (failure.reason()) {
            case "unsupported" -> 1;
            case "unloaded" -> 2;
            default -> 3;
        };
        if (error == 1) errorBlock = Block.getId(inventory.player.level().getBlockState(errorPos));
    }

    @Override
    public boolean stillValid(Player player) {
        if (player != inventory.player) return false;
        if (player.level().isClientSide) return true;
        if (!super.stillValid(player)) return false;
        return ownerEntity() instanceof ConstructionScannerBlockEntity be && be.allowed(player);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (player.level().isClientSide || !stillValid(player)) return false;
        if (button == STOP) return ownerEntity() instanceof ConstructionScannerBlockEntity be && be.cancel(player);
        if (button >= SELECT) {
            if (ownScan() || card(button - SELECT).isEmpty()) return false;
            selection = button - SELECT;
        } else if (ownerEntity() instanceof ConstructionScannerBlockEntity be && !be.busy()) {
            if (button == START) {
                if (!canStart() || !be.start(player, selection, null)) return false;
            } else return false;
        } else return false;
        error = 0;
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
