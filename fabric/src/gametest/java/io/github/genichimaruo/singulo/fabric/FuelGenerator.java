package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;

/** RC2 default balance. One fuel slot and a protected return slot on every face. */
final class FuelGenerator extends BlockEntity implements MachinePorts {
    enum Kind {
        TURBINE("cryogenic_turbine", 200_000, 32_000, 4_500, "coolant_cartridge", "empty_coolant_cartridge"),
        FUSION("muon_fusion_reactor", 400_000, 8_000, 4_000, "muon_catalyst", "spent_muon_catalyst");

        final String id, input, output;
        final int capacity, tankMb, power;

        Kind(String id, int capacity, int tankMb, int power, String input, String output) {
            this.id = id;
            this.capacity = capacity;
            this.tankMb = tankMb;
            this.power = power;
            this.input = input;
            this.output = output;
        }
    }

    static final long MB = FluidConstants.BUCKET / 1_000;
    private static final int EXPORT = 20_000;
    private final Kind kind;
    private final Item fuel, returned;
    private final MachineEnergy energy;
    private final MachineTank tank;
    final Slots slots = new Slots();
    private int hot, burn, burnTotal;
    private double credit, fraction;
    private boolean standby, legacyNotice;

    FuelGenerator(BlockEntityType<?> type, BlockPos pos, BlockState state, Kind kind) {
        super(type, pos, state);
        this.kind = kind;
        fuel = BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(kind.input)).orElseThrow();
        returned = BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(kind.output)).orElseThrow();
        if (kind == Kind.FUSION && (!(fuel instanceof PortCatalystItem catalyst) || catalyst.spent != returned))
            throw new IllegalStateException("Missing RC2 muon catalyst pair");
        energy = new MachineEnergy(this, () -> kind.capacity, 0, EXPORT);
        tank = new MachineTank(this, this::setChanged, kind.tankMb * MB,
                FluidVariant.of(kind == Kind.TURBINE ? SinguloFabric.NITROGEN : Fluids.WATER), true);
    }

    @Override public EnergyStorage energyPort(Direction side) { return energy; }
    @Override public MachineTank fluidPort(Direction side) { return tank; }

    final class Slots extends SimpleContainer implements WorldlyContainer {
        Slots() { super(2); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0, 1}; }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            return !isRemoved() && slot == 0 && stack.is(fuel);
        }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
            return canPlaceItem(slot, stack);
        }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            return !isRemoved() && slot == 1;
        }
        @Override public void setChanged() { FuelGenerator.this.setChanged(); }
    }

    private boolean room() {
        var out = slots.getItem(1);
        return out.isEmpty() || ItemStack.isSameItemSameComponents(out, new ItemStack(returned))
                && out.getCount() < out.getMaxStackSize();
    }

    private void returnOne() {
        if (slots.getItem(1).isEmpty()) slots.setItem(1, new ItemStack(returned));
        else slots.getItem(1).grow(1);
        setChanged();
    }

    static void tick(Level level, BlockPos pos, BlockState state, FuelGenerator be) {
        if (be.kind == Kind.TURBINE) {
            if (level.getGameTime() % 10 == 0) be.sampleHeat((ServerLevel) level, pos);
            be.emptyCartridge();
        }
        double fill = (double) be.energy.stored() / be.kind.capacity;
        if (be.standby ? fill < 0.75 : fill >= 0.98) be.standby = !be.standby;
        boolean active = !be.standby && (be.kind == Kind.TURBINE ? be.recover() : be.fuse());
        EnergyTransfer.pushToNeighbors(level, pos, be.energy, EXPORT);
        if (!be.isRemoved() && active != state.getValue(BlockStateProperties.LIT))
            level.setBlock(pos, state.setValue(BlockStateProperties.LIT, active), Block.UPDATE_ALL);
    }

    private void sampleHeat(ServerLevel level, BlockPos pos) {
        hot = 0;
        for (var side : Direction.values()) {
            var p = pos.relative(side);
            var chunk = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
            if (chunk == null) continue;
            var source = ThermalData.INSTANCE.hot(chunk.getBlockState(p));
            if (source != null) hot = Math.max(hot, source.temperature());
        }
    }

    private void emptyCartridge() {
        if (!slots.getItem(0).is(fuel) || !room()) return;
        try (var tx = Transaction.openOuter()) {
            if (tank.insert(tank.accepted, 100 * MB, tx) != 100 * MB) return;
            tx.commit();
        }
        slots.removeItem(0, 1);
        returnOne();
    }

    private boolean recover() {
        long available = tank.getAmount() / MB;
        if (hot <= 77 || available == 0 && credit <= 0) return false;
        double perMb = 250 * 0.9 * Math.min(1.0, (hot - 77) / 1223.0);
        double target = Math.min(kind.power, kind.capacity - energy.stored());
        double needed = target - credit;
        long use = needed > 0 ? Math.min(available, Math.max(1L, (long) Math.floor(needed / perMb))) : 0;
        double balance = credit + use * perMb;
        double rate = Math.min(target, balance);
        if (!generate(use, rate)) return false;
        credit = balance - rate;
        return true;
    }

    private boolean fuse() {
        if (tank.getAmount() < MB) return false;
        var stack = slots.getItem(0);
        boolean starting = burn <= 0;
        if (starting && (!stack.is(fuel) || !room())) return false;
        int remaining = starting ? Math.max(1, (int) ((((PortCatalystItem) fuel).data(stack).remaining() + 1L) / 2)) : burn;
        if (remaining == 1 && !room()) return false;
        if (!generate(remaining % 4 == 0 ? 1 : 0, kind.power)) return false;
        if (starting) {
            slots.removeItem(0, 1);
            burnTotal = remaining;
        }
        burn = remaining - 1;
        if (burn == 0) returnOne();
        return true;
    }

    private boolean generate(long mb, double rate) {
        int whole = (int) rate;
        double next = fraction + (rate - whole);
        if (next >= 1) {
            next--;
            whole++;
        }
        try (var tx = Transaction.openOuter()) {
            if (mb > 0 && !tank.consume(tank.accepted, mb * MB, tx)) return false;
            energy.generate(whole, tx);
            tx.commit();
        }
        fraction = next;
        setChanged();
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registry) {
        super.saveAdditional(tag, registry);
        tag.putInt("energy", energy.stored());
        if (fraction > 0) tag.putDouble("generation_fraction", fraction);
        CompoundTag liquid = new CompoundTag();
        long droplets = tank.getAmount();
        if (droplets >= MB) {
            liquid.putString("id", BuiltInRegistries.FLUID.getKey(tank.accepted.getFluid()).toString());
            liquid.putInt("amount", (int) (droplets / MB));
        }
        tag.put("tank", liquid);
        if (droplets % MB != 0) tag.putInt("tank_remainder_droplets", (int) (droplets % MB));
        var stacks = NonNullList.of(ItemStack.EMPTY, slots.getItem(0), slots.getItem(1));
        var items = ContainerHelper.saveAllItems(new CompoundTag(), stacks, registry);
        items.putInt("Size", 2);
        var entries = items.getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.getCompound(i);
            entry.putInt("Slot", entry.getByte("Slot"));
        }
        tag.put("items", items);
        if (kind == Kind.TURBINE) {
            tag.putDouble("coolant_credit", credit);
            if (legacyNotice) tag.putBoolean("legacy_notice", true);
        } else {
            tag.putInt("burn", burn);
            tag.putInt("burn_total", burnTotal);
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registry) {
        super.loadAdditional(tag, registry);
        energy.restore(tag.getInt("energy"), kind.capacity);
        double saved = tag.getDouble("generation_fraction");
        fraction = saved > 0 && saved < 1 ? saved : 0;
        var liquid = tag.getCompound("tank");
        int rest = tag.getInt("tank_remainder_droplets");
        boolean valid = liquid.isEmpty() || liquid.getString("id").equals(
                BuiltInRegistries.FLUID.getKey(tank.accepted.getFluid()).toString());
        tank.restore(valid ? MB * Math.max(0, liquid.getInt("amount")) + (rest >= 0 && rest < MB ? rest : 0) : 0);
        var stacks = NonNullList.withSize(2, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("items"), stacks, registry);
        for (int i = 0; i < 2; i++) slots.setItem(i, stacks.get(i));
        hot = 0;
        standby = false;
        if (kind == Kind.TURBINE) {
            double old = tag.getDouble("coolant_credit");
            credit = Double.isFinite(old) ? Math.max(0, old) : 0;
            legacyNotice = tag.getBoolean("legacy_notice") || tag.contains("tank") && !tag.contains("items");
        } else {
            burn = Math.max(0, tag.getInt("burn"));
            burnTotal = tag.contains("burn_total") ? tag.getInt("burn_total") : Math.max(burn, 12_000);
        }
    }
}
