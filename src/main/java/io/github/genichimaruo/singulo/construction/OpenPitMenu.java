package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import static io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity.SLOTS;

public class OpenPitMenu extends BlockEntityMenu {
    public static final int WIDTH = 248, HEIGHT = 240;
    public static final int STATUS = 0, ENERGY = 1, RUNNING = 2;
    public static final int WIDTH_SETTING = 3, LENGTH_SETTING = 4, DEPTH_SETTING = 5, STEP_SETTING = 6, OFFSET_SETTING = 7;
    public static final int MAX_SIDE = 8, MAX_DEPTH = 9, CREW = 10, CREW_LIMIT = 11, CREW_MAX = 12, RECRUIT_RANGE = 13;
    public static final int PROGRESS = 14, MINED = 15, EXCLUDED = 16, LIFT = 17, BLOCK_FE = 18, BLOCK_TICKS = 19, CHUNKS = 20;
    public static final int PROBLEM = 21, PROBLEM_X = 22, PROBLEM_Y = 23, PROBLEM_Z = 24, OUTLINE = 25, FLIGHT = 26, ORES = 27, DISCARDED = 28, CONVERTED = 29, PELLETS = 30;
    public static final int CAPACITY = 31, DATA = 32;

    public static final int CANCEL = 0, START = 1, PAUSE = 2, RESUME = 3, FEWER_WORKERS = 4, MORE_WORKERS = 5, TOGGLE_OUTLINE = 6, EDIT_FILTER = 7;
    /** ADJUST + 項目×4 + (大きく変える ? 2 : 0) + (増やす ? 1 : 0)。項目は WIDTH_SETTING からの順。 */
    public static final int ADJUST = 16, SETTINGS = 5, BIG_STEP = 8;
    private static final int PLAYER_END = SLOTS + 36;
    private final SyncedInts data;
    private final BlockPos pos;

    OpenPitMenu(int id, Inventory inv, BlockPos pos, ItemStackHandler items, StationModules modules, SyncedInts data) {
        super(SinguloMenus.OPEN_PIT_STATION.get(), id, inv, pos);
        this.pos = pos;
        this.data = data;
        addDataSlots(data);
        for (int i = 0; i < SLOTS; i++) {
            addSlot(new SlotItemHandler(items, i, ConstructionMenu.GRID_X + i % 9 * 18, ConstructionMenu.GRID_Y + i / 9 * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            });
        }
        int x = GuiFrame.inventoryX(WIDTH);
        for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, x + i % 9 * 18, GuiFrame.inventoryY(HEIGHT) + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, x + i * 18, GuiFrame.hotbarY(HEIGHT)));
        for (int i = 0; i < StationModules.SLOTS; i++) {
            addSlot(modules.slot(i, ConstructionMenu.MODULES_X, ConstructionMenu.GRID_Y, this::modulesLocked));
        }
    }

    public static OpenPitMenu client(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        return new OpenPitMenu(id, inv, buf.readBlockPos(), new ItemStackHandler(SLOTS), new StationModules(true, () -> {}), SyncedInts.client(DATA));
    }

    public int value(int i) { return data.getInt(i); }
    public BlockPos station() { return pos; }
    public int firstModule() { return PLAYER_END; }
    /** 作業中は、積んだモジュールを外せない。一時停止か中止をすれば外せる。 */
    public boolean modulesLocked() {
        return value(RUNNING) != 0 && value(STATUS) != OpenPitStationBlockEntity.Status.PAUSED.ordinal();
    }

    public OpenPitPlan.Settings settings() {
        return new OpenPitPlan.Settings(value(WIDTH_SETTING), value(LENGTH_SETTING), value(DEPTH_SETTING), value(STEP_SETTING), value(OFFSET_SETTING));
    }

    /** ボタンを押した後の形。範囲の端では元と同じ値になる。 */
    public static OpenPitPlan.Settings adjusted(OpenPitPlan.Settings s, int button) {
        int code = button - ADJUST, by = (code & 1) == 0 ? -1 : 1;
        int big = (code & 2) == 0 ? by : by * BIG_STEP;
        return switch (code >> 2) {
            case 0 -> new OpenPitPlan.Settings(s.width() + big, s.length(), s.depth(), s.step(), s.offset());
            case 1 -> new OpenPitPlan.Settings(s.width(), s.length() + big, s.depth(), s.step(), s.offset());
            case 2 -> new OpenPitPlan.Settings(s.width(), s.length(), s.depth() + big, s.step(), s.offset());
            case 3 -> new OpenPitPlan.Settings(s.width(), s.length(), s.depth(), s.step() + by, s.offset());
            case 4 -> new OpenPitPlan.Settings(s.width(), s.length(), s.depth(), s.step(), s.offset() + big);
            default -> s;
        };
    }

    public boolean canAdjust(int button) {
        int maxSide = value(MAX_SIDE), maxDepth = value(MAX_DEPTH);
        if (value(RUNNING) != 0 || maxSide < OpenPitPlan.MIN_SIDE || maxDepth < OpenPitPlan.MIN_DEPTH) return false;
        var current = settings().clamp(maxSide, maxDepth);
        return !adjusted(current, button).clamp(maxSide, maxDepth).equals(current);
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().isClientSide() || super.stillValid(player)
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64
                && ownerEntity() instanceof OpenPitStationBlockEntity be && be.allowed(player);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (player.level().isClientSide() || !stillValid(player) || !(ownerEntity() instanceof OpenPitStationBlockEntity be)) return false;
        if (button >= ADJUST && button < ADJUST + SETTINGS * 4) return be.configure(adjusted(be.settings(), button));
        return switch (button) {
            case START -> be.start();
            case PAUSE -> be.pause();
            case RESUME -> be.resume();
            case CANCEL -> be.cancel();
            case FEWER_WORKERS, MORE_WORKERS -> be.changeCrewLimit(button == MORE_WORKERS ? 1 : -1);
            case TOGGLE_OUTLINE -> {
                be.toggleOutline();
                yield true;
            }
            case EDIT_FILTER -> {
                boolean installed = player instanceof ServerPlayer && !be.modules().filter().isEmpty();
                if (installed) DiscardFilterMenu.open((ServerPlayer) player, be);
                yield installed;
            }
            default -> false;
        };
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !stillValid(player)) return ItemStack.EMPTY;
        var slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), original = stack.copy();
        if (index < SLOTS || index >= PLAYER_END) {
            if (!moveItemStackTo(stack, SLOTS, PLAYER_END, true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, PLAYER_END, slots.size(), false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
