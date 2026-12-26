package io.github.genichimaruo.singulo.fabric;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import team.reborn.energy.api.EnergyStorage;

/** The two tier-three CatalystDevice machines with no extra slot. RC2 defaults outside time fields. */
public final class CatalystDevice extends BlockEntity implements MachinePorts {
    enum Kind {
        ENGINE("quantum_heat_engine", 4_000_000, 0, 400_000, 200_000, 0),
        STABILIZER("inertial_stabilizer", 100_000, 10_000, 0, 0, 16);

        final String id;
        final int capacity, receive, export, generation, radius;

        Kind(String id, int capacity, int receive, int export, int generation, int radius) {
            this.id = id;
            this.capacity = capacity;
            this.receive = receive;
            this.export = export;
            this.generation = generation;
            this.radius = radius;
        }
    }

    private static final Map<Level, Set<CatalystDevice>> FIELDS = new WeakHashMap<>();
    private final Kind kind;
    private final MachineEnergy energy;
    final Slots slots = new Slots();
    private final PortCatalystMagazine magazine = new PortCatalystMagazine(this::setChanged);
    private boolean enabled = true, standby, protecting;
    private double wear, fraction;

    CatalystDevice(BlockEntityType<?> type, BlockPos pos, BlockState state, Kind kind) {
        super(type, pos, state);
        this.kind = kind;
        energy = new MachineEnergy(this, () -> kind.capacity, kind.receive, kind.export);
    }

    @Override public EnergyStorage energyPort(Direction side) { return energy; }
    @Override public Storage<FluidVariant> fluidPort(Direction side) { return null; }

    final class Slots extends SimpleContainer implements WorldlyContainer {
        Slots() { super(2); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0, 1}; }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            return !isRemoved() && slot == 0 && PortCatalystMagazine.accepts(stack);
        }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
            return canPlaceItem(slot, stack);
        }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            return !isRemoved();
        }
        @Override public void setChanged() { CatalystDevice.this.setChanged(); }
    }

    private ItemStack returnToOutput(ItemStack stack) {
        var old = slots.getItem(1);
        if (!old.isEmpty() && !ItemStack.isSameItemSameComponents(old, stack)) return stack;
        int moved = Math.min(stack.getCount(), stack.getMaxStackSize() - old.getCount());
        if (moved > 0) {
            slots.setItem(1, stack.copyWithCount(old.getCount() + moved));
            stack.shrink(moved);
        }
        return stack;
    }

    void togglePower() { enabled = !enabled; setChanged(); }

    static void tick(Level level, BlockPos pos, BlockState state, CatalystDevice be) {
        be.magazine.tick(be.slots, 0, be::returnToOutput);
        boolean active = be.enabled && be.work();
        if (be.kind.export > 0) EnergyTransfer.pushToNeighbors(level, pos, be.energy, be.kind.export);
        if (be.kind.radius > 0) be.setProtection(active);
        if (!be.isRemoved() && active != state.getValue(BlockStateProperties.LIT))
            level.setBlock(pos, state.setValue(BlockStateProperties.LIT, active), Block.UPDATE_ALL);
    }

    private static double powerMultiplier(double fill) {
        if (fill > 0.5) return 1 + 0.25 * (1 - fill) / 0.5;
        return fill > 0.1 ? 1.25 + 0.35 * (0.5 - fill) / 0.4 : 1.6;
    }

    private boolean work() {
        if (kind.generation != 0) {
            double fill = (double) energy.stored() / kind.capacity;
            if (standby ? fill < 0.75 : fill >= 0.98) standby = !standby;
            if (standby) return false;
        }
        ItemStack active = magazine.loaded();
        if (!(active.getItem() instanceof PortCatalystItem c) || c.stage < 2) return false;
        var data = c.data(active);
        if (data.remaining() <= 0) return false;
        int steps = Math.min(2, c.stage - 3);
        int demand = (int) Math.ceil(2 * kind.radius * kind.radius
                * powerMultiplier((double) data.remaining() / data.max()));
        int draw = Math.min(demand, energy.stored());
        if (demand > 0 && draw == 0) return false;
        if (draw > 0) energy.spend(draw);
        double supply = demand == 0 ? 1 : (double) draw / demand;
        double factor = supply >= 0.8 ? 1 : supply <= 0.4 ? 1.5 : 1 + 0.5 * (0.8 - supply) / 0.4;
        wear += (steps < 0 ? 2 : 1 - 0.2 * steps) * factor;
        int whole = (int) wear;
        if (whole > 0) {
            wear -= whole;
            // Unlike a recipe reservation, RC2 drains the last partial charge even if wear exceeds it.
            var pooled = magazine.pooled(slots, 0);
            int payable = Math.min(whole, c.data(pooled).remaining());
            if (!magazine.consume(payable, slots, 0)) throw new IllegalStateException("Catalyst supply changed");
        }
        if (kind.generation > 0) {
            // RC2 evaluates generatorOutput against the post-consumption catalyst and the pre-payment effect.
            boolean lower = !(magazine.loaded().getItem() instanceof PortCatalystItem next) || next.stage < 3;
            double rate = kind.generation * (lower ? 0.25 : 1 + 0.25 * steps);
            int amount = (int) rate;
            fraction += rate - amount;
            if (fraction >= 1) { fraction--; amount++; }
            try (var tx = Transaction.openOuter()) {
                energy.generate(Math.min(amount, kind.capacity - energy.stored()), tx);
                tx.commit();
            }
        }
        setChanged();
        return true;
    }

    private void setProtection(boolean on) {
        if (protecting == on || level == null) return;
        protecting = on;
        if (on) FIELDS.computeIfAbsent(level, l -> Collections.newSetFromMap(new WeakHashMap<>())).add(this);
        else {
            var fields = FIELDS.get(level);
            if (fields != null) fields.remove(this);
        }
    }

    public static void filterDamage(Level level, List<BlockPos> affected) {
        var fields = FIELDS.get(level);
        if (fields == null || fields.isEmpty()) return;
        affected.removeIf(p -> {
            for (var be : fields) {
                if (be.protecting && !be.isRemoved() && be.worldPosition.distSqr(p) <= be.kind.radius * be.kind.radius)
                    return true;
            }
            return false;
        });
    }

    static void forget(Level level) { FIELDS.remove(level); }

    @Override public void setRemoved() {
        setProtection(false);
        super.setRemoved();
    }

    void release(Level level, BlockPos pos) {
        setProtection(false);
        for (int i = 0; i < 2; i++) Block.popResource(level, pos, slots.removeItemNoUpdate(i));
        for (var stack : magazine.contents()) Block.popResource(level, pos, stack);
        magazine.clear();
    }

    private CompoundTag saveSlot(int i, HolderLookup.Provider registry) {
        var tag = ContainerHelper.saveAllItems(new CompoundTag(), NonNullList.of(ItemStack.EMPTY, slots.getItem(i)), registry);
        tag.putInt("Size", 1);
        var list = tag.getList("Items", Tag.TAG_COMPOUND);
        if (!list.isEmpty()) list.getCompound(0).putInt("Slot", 0);
        return tag;
    }

    private void loadSlot(int i, CompoundTag tag, HolderLookup.Provider registry) {
        var stacks = NonNullList.withSize(1, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, stacks, registry);
        slots.setItem(i, stacks.get(0));
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registry) {
        super.saveAdditional(tag, registry);
        tag.put("catalyst", saveSlot(0, registry));
        tag.put("magazine", magazine.save(registry));
        tag.put("spent", saveSlot(1, registry));
        tag.putInt("energy", energy.stored());
        if (fraction > 0) tag.putDouble("generation_fraction", fraction);
        tag.putDouble("wear", wear);
        tag.putBoolean("enabled", enabled);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registry) {
        super.loadAdditional(tag, registry);
        setProtection(false);
        loadSlot(0, tag.getCompound("catalyst"), registry);
        magazine.load(tag.get("magazine"), registry);
        loadSlot(1, tag.getCompound("spent"), registry);
        energy.restore(tag.getInt("energy"), kind.capacity);
        double f = tag.getDouble("generation_fraction");
        fraction = f >= 0 && f < 1 ? f : 0;
        double w = tag.getDouble("wear");
        wear = w >= 0 && w < 1 ? w : 0;
        enabled = !tag.contains("enabled") || tag.getBoolean("enabled");
        standby = false;
    }
}
