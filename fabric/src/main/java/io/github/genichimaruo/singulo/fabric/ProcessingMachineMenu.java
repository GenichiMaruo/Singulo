package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class ProcessingMachineMenu extends AbstractContainerMenu {
    public static final int WIDTH = 176, HEIGHT = 176;
    public static final int ENERGY = 0, PROGRESS = 1, DURATION = 2, STATUS = 3, WATER_MB = 4, MASS = 5, MASS_TARGET = 6, MASS_OUTPUT = 7, HYDROGEN_MB = 8, OXYGEN_MB = 9, COUNT = 10;
    // Vertical-gauge stations have no hydrogen output. The compressor's only product tank holds helium.
    public static final int POWER_USAGE = HYDROGEN_MB, KILN_USAGE = POWER_USAGE, HELIUM_MB = OXYGEN_MB;
    // The assembler and isolated cooler have no mass buffer. Reuse those three words for the loaded catalyst.
    public static final int NITROGEN_MB = WATER_MB, LOADED_ITEM = MASS, LOADED_FILL = MASS_TARGET, LOADED_USES = MASS_OUTPUT;
    public static final int EJECT_CATALYST = 4;
    public static final int CYCLE_MASS = 0, TOGGLE_POWER = 1, TOGGLE_MAKE_FREE = 2;
    // The tower has no mass buffer. Reuse its unused word without shifting other menu data.
    static final int TOWER_FLAGS = MASS_TARGET, MAKE_FREE = 2, HAS_FREE = 4;
    private final Slot capacitySlot;
    private final int playerStart;

    public Slot capacitySlot() { return capacitySlot; }
    public int capacity() {
        return capacitySlot != null && station.acceptsCapacity(capacitySlot.getItem())
                ? ProcessingStation.MK1_CAPACITY : station.capacity();
    }
    public int screenHeight() {
        if (station.assembly()) return 234;
        return hasVerticalGauges() || hasWaterTank() || isCoolingTower() ? 184 : HEIGHT;
    }
    public boolean hasAssemblyBoard() { return station.assembly(); }
    private final BlockPos pos;
    private final ProcessingMachine source;
    private final ProcessingStation station;
    private final SyncedInts data;

    record Opening(BlockPos pos, ProcessingStation station) {
        static final StreamCodec<RegistryFriendlyByteBuf, Opening> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Opening::pos,
                ByteBufCodecs.STRING_UTF8.map(ProcessingStation::fromId, ProcessingStation::getSerializedName), Opening::station,
                Opening::new);
    }

    ProcessingMachineMenu(int id, Inventory inventory, BlockPos pos, ProcessingStation station, ProcessingMachine source, ProcessingMachine.Slots items, SyncedInts data) {
        super(SinguloFabric.MACHINE_MENU, id);
        this.pos = pos.immutable();
        this.source = source;
        this.station = station;
        this.data = data;
        addDataSlots(data);
        // MachineLayout(COMPRESSOR) leaves room for the mode button below the arrow.
        int rowY = hasVerticalGauges() ? 44 : 56;
        for (int i = 0; i < outputSlot(); i++) {
            if (station.assembly()) {
                int square = ProcessingStation.assemblySquare(i);
                addSlot(new Slot(items, i, 13 + square % 5 * 18, 44 + square / 5 * 18));
                continue;
            }
            if (isLaserCooler()) {
                addSlot(new Slot(items, i, 68 + 18 * (i % 2), 35 + 18 * (i / 2)) {
                    @Override public boolean mayPlace(ItemStack stack) { return items.canPlaceItem(getContainerSlot(), stack); }
                });
                continue;
            }
            int x = hasOxygenInput() ? 60 + i * 18 : supportsMassMode() ? 50 : (station == ProcessingStation.ARCHIVE_TERMINAL || station.coolingTower() || station.catalyticReactor()
                    || station.entanglement() ? 99 : 61) - 21 * (outputSlot() - i - 1);
            addSlot(new Slot(items, i, x, rowY) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return !items.returning(getContainerSlot())
                            && (!items.archiveOriginal(stack) || items.canPlaceItem(getContainerSlot(), stack));
                }
                @Override public int getMaxStackSize(ItemStack stack) {
                    return items.archiveOriginal(stack) ? 1 : super.getMaxStackSize(stack);
                }
            });
        }
        for (int i = 0; i < station.outputCount(); i++) {
            int x = isLaserCooler() ? 136 : hasOxygenInput() ? 128 : station.assembly() ? 139 : supportsMassMode() ? 100 : 121 + i * 21;
            addSlot(new Slot(items, outputSlot() + i, x, station.assembly() ? 80 : rowY) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            });
        }
        if (isLaserCooler()) {
            addSlot(new Slot(items, station.catalystSlot(), 111, 66) {
                @Override public boolean mayPlace(ItemStack stack) { return LaserCooler.activeMuon(stack); }
                @Override public int getMaxStackSize() { return PortCatalystMagazine.SUPPLY_LIMIT; }
            });
        }
        addSlot(new Slot(items, station.upgradeSlot(),
                hasVerticalGauges() ? GuiFrame.railSlotX(WIDTH) : 151,
                hasVerticalGauges() ? GuiFrame.railSlotY(GuiFrame.RAIL_UPGRADE) : 22) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(SinguloFabric.OVERCLOCK_CHIP); }
            @Override public int getMaxStackSize() { return 1; }
        });
        capacitySlot = station.capacitySlot() < 0 ? null : new Slot(items, station.capacitySlot(),
                hasCapacityRail() ? GuiFrame.railSlotX(WIDTH) : 151,
                hasCapacityRail() ? GuiFrame.railSlotY(GuiFrame.RAIL_AUTOMATION) : 44) {
            @Override public boolean mayPlace(ItemStack stack) { return station.acceptsCapacity(stack); }
            @Override public boolean mayPickup(Player player) {
                return hasCapacityRail() || source == null || source.energy().getAmount() <= station.capacity();
            }
            @Override public int getMaxStackSize() { return 1; }
        };
        if (station.assembly()) {
            addSlot(capacitySlot);
            addSlot(new Slot(items, station.catalystSlot(), 151, 104) {
                @Override public boolean mayPlace(ItemStack stack) { return PortCatalystMagazine.accepts(stack); }
                @Override public int getMaxStackSize() { return PortCatalystMagazine.SUPPLY_LIMIT; }
            });
            addSlot(new Slot(items, station.spentSlot(), 151, 126) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            });
        }
        if (isLaserCooler()) addSlot(capacitySlot);
        playerStart = slots.size();
        int x = GuiFrame.inventoryX(WIDTH), y = GuiFrame.inventoryY(screenHeight());
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col + row * 9 + 9, x + col * 18, y + row * 18));
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, x + col * 18, GuiFrame.hotbarY(screenHeight())));
        }
        // Append the new rail after the hotbar so all v4 menu indices remain stable.
        if (supportsMassMode()) addSlot(capacitySlot);
    }

    static ProcessingMachineMenu client(int id, Inventory inventory, Opening opening) {
        return new ProcessingMachineMenu(id, inventory, opening.pos(), opening.station(), null,
                new ProcessingMachine.Slots(opening.station(), null), SyncedInts.client(COUNT));
    }

    public boolean hasWaterTank() { return station.hasWaterTank(); }
    public int outputCount() { return station.outputCount(); }
    public boolean isCatalyticReactor() { return station.catalyticReactor(); }
    public boolean isCoolingTower() { return station.coolingTower(); }
    public boolean showsFreeSwitch() { return isCoolingTower() && (value(TOWER_FLAGS) & HAS_FREE) != 0; }
    public boolean makesFree() { return isCoolingTower() && (value(TOWER_FLAGS) & MAKE_FREE) != 0; }
    public boolean hasOxygenInput() { return station == ProcessingStation.KILN; }
    public boolean isElectrolyzer() { return station == ProcessingStation.ELECTROLYZER; }
    public boolean supportsMassMode() { return station == ProcessingStation.COMPRESSOR; }
    public boolean isLaserCooler() { return station.laserMenu(); }
    public Slot catalystSlot() { return getSlot(station.catalystSlot()); }
    public Slot laserCatalystSlot() { return catalystSlot(); }
    public boolean hasCapacityRail() { return supportsMassMode() || isLaserCooler(); }
    public boolean hasVerticalGauges() { return hasCapacityRail() || hasOxygenInput(); }
    public int gasAmountMb() { return value(supportsMassMode() ? HELIUM_MB : WATER_MB); }
    public ItemStack modeIcon() {
        int output = value(MASS_OUTPUT);
        return new ItemStack(output <= 0 ? Items.PISTON : BuiltInRegistries.ITEM.byId(output));
    }
    public Component modeLabel() {
        int output = value(MASS_OUTPUT);
        if (output <= 0) return Component.translatable("gui.singulo.mode.normal");
        return Component.translatable("gui.singulo.mode.mass", BuiltInRegistries.ITEM.byId(output).getDescription());
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (source == null || !stillValid(player)) return false;
        if ((station.coolingTower() || isElectrolyzer()) && id == TOGGLE_POWER && player.containerMenu != this) return false;
        if (id == EJECT_CATALYST)
            return player.containerMenu == this && getCarried().isEmpty() && source.ejectCatalyst(player);
        if (isLaserCooler()) return player.containerMenu == this && id == TOGGLE_POWER && source.togglePower();
        return switch (id) {
            case CYCLE_MASS -> source.cycleMassMode();
            case TOGGLE_POWER -> source.togglePower();
            case TOGGLE_MAKE_FREE -> source.toggleMakeFree();
            default -> false;
        };
    }

    public int waterCapacityMb() { return ProcessingMachine.WATER_CAPACITY_MB; }
    public Slot upgradeSlot() { return getSlot(station.upgradeSlot()); }
    public int assemblyCatalystSlot() { return station.assembly() ? station.catalystSlot() : -1; }
    public int assemblySpentSlot() { return station.spentSlot(); }
    public int outputSlot() { return station.outputSlot(); }
    public int value(int i) { return data.getInt(i); }
    public boolean supportsPowerSwitch() { return station.supportsPowerSwitch(); }
    public boolean powered() { return value(STATUS) != ProcessingMachine.OFF; }
    public String statusKey() {
        if (value(STATUS) == ProcessingMachine.UNFORMED) return "gui.singulo.reactor.state.unformed";
        return "gui.singulo.status." + switch (value(STATUS)) {
            case ProcessingMachine.RUNNING -> "running";
            case ProcessingMachine.OFF -> "off";
            case ProcessingMachine.OUTPUT_FULL -> "output_full";
            case ProcessingMachine.NO_POWER -> "no_power";
            default -> "idle";
        };
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        if (isLaserCooler() && (player.containerMenu != this || !stillValid(player))) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), copy = stack.copy();
        int playerEnd = playerStart + 36;
        boolean moved = index < playerStart || index >= playerEnd ? moveItemStackTo(stack, playerStart, playerEnd, true)
                : (station.assembly() && PortCatalystMagazine.accepts(stack) || isLaserCooler() && LaserCooler.activeMuon(stack))
                        ? moveItemStackTo(stack, station.catalystSlot(), station.catalystSlot()+1, false)
                : station.acceptsCapacity(stack) ? moveItemStackTo(stack, capacitySlot.index, capacitySlot.index + 1, false)
                        || supportsMassMode() && moveItemStackTo(stack, 0, outputSlot(), false)
                : stack.is(SinguloFabric.OVERCLOCK_CHIP) ? moveItemStackTo(stack, station.upgradeSlot(), station.upgradeSlot()+1, false)
                : !station.assembly() && outputSlot() > 0 && moveItemStackTo(stack, 0, outputSlot(), false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return copy;
    }

    @Override public boolean stillValid(Player player) {
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64) return false;
        return player.level().isClientSide || (source != null && player.level().isLoaded(pos)
                && player.level().getBlockEntity(pos) == source);
    }
}
