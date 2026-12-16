package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.RuinAndroidMemories;
import java.util.UUID;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

/** Original single-unit powered station core, kept unregistered until the complete integration. */
public abstract class OwnedAndroidStation extends BlockEntity {
    static final int MEMORY = 0, KIT = 1;
    public static final int CAPACITY = 400_000, MAX_RECEIVE = 4_000, PRINT_FE = 40_000, CHARGE_FE = 100;
    public static final int REPRINT_DELAY = 100;
    private UUID owner, android;
    private int energy, delay;
    private final SimpleContainer items = new SimpleContainer(2) {
        @Override public void setChanged() { super.setChanged(); OwnedAndroidStation.this.setChanged(); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return accepts(slot, stack); }
    };
    private final Input input = new Input();

    protected OwnedAndroidStation(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    /** Only server-side block placement should set the initial owner. */
    public final boolean claim(Player player) {
        if (!(level instanceof ServerLevel) || player.level() != level || player.isSpectator() || owner != null
                || !player.isAlive() || !near(player)) return false;
        owner = player.getUUID();
        setChanged();
        return true;
    }

    private boolean near(Player player) {
        return player.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 64;
    }

    public final boolean mayOperate(Player player) {
        return owner != null && owner.equals(player.getUUID()) && player.level() == level
                && player.isAlive() && !player.isSpectator() && !isRemoved() && near(player)
                && level != null && level.isLoaded(worldPosition) && level.getBlockEntity(worldPosition) == this;
    }

    static boolean accepts(int slot, ItemStack stack) {
        return slot == MEMORY ? RuinAndroidMemories.kindOf(stack) != null : slot == KIT && AndroidUpgrades.isAnyKit(stack);
    }

    final SimpleContainer slots() { return items; }
    public final EnergyStorage powerInput() { return input; }
    final UUID linkedAndroid() { return android; }

    protected abstract RuinAndroid createAndroid(ServerLevel level, RuinAndroidKind kind);

    public final void tick(ServerLevel level) {
        if (this.level != level || owner == null || isRemoved()) return;
        if (android != null) {
            Entity entity = level.getEntity(android);
            // Absence does not establish death or detachment: keep the link through unload or dimension changes.
            if (entity != null && (!(entity instanceof RuinAndroid candidate) || !candidate.isAlive())) forget(android);
            return;
        }
        if (delay > 0) {
            delay--;
            setChanged();
            return;
        }
        if (level.getGameTime() % 10 != 0 || energy < PRINT_FE) return;
        ItemStack memory = items.getItem(MEMORY), kit = items.getItem(KIT);
        RuinAndroidKind kind = RuinAndroidMemories.kindOf(memory);
        if (kind == null || !AndroidUpgrades.kitFits(memory, kit)) return;
        AABB above = new AABB(worldPosition.above()).expandTowards(0, 1, 0).deflate(0.05);
        if (!level.noCollision(above) || !level.getEntitiesOfClass(Entity.class, above, e -> !e.isSpectator()).isEmpty()) return;

        RuinAndroid candidate = createAndroid(level, kind);
        if (candidate == null || candidate.kind() != kind) return;
        candidate.assignOwner(owner, GlobalPos.of(level.dimension(), worldPosition.immutable()));
        candidate.applyStationUpgrades(AndroidUpgrades.of(memory));
        candidate.setCharge(candidate.maxCharge());
        Vec3 top = Vec3.atBottomCenterOf(worldPosition.above());
        candidate.moveTo(top.x, top.y, top.z, level.random.nextFloat() * 360, 0);
        candidate.startPrinting();
        // No charge or kit is paid for a cancelled spawn. Server tick and inventory are single-threaded.
        if (!level.addFreshEntity(candidate)) return;
        energy -= PRINT_FE;
        items.removeItem(KIT, 1);
        android = candidate.getUUID();
        level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.8F, 1.6F);
        setChanged();
    }

    final boolean serves(RuinAndroid entity) {
        return android != null && android.equals(entity.getUUID()) && owner != null && owner.equals(entity.owner()) && entity.isGuard()
                && worldPosition.equals(entity.home()) && entity.level() == level;
    }

    final boolean payForCharge(RuinAndroid entity) {
        if (!serves(entity) || energy < CHARGE_FE) return false;
        energy -= CHARGE_FE;
        setChanged();
        return true;
    }

    final void forget(UUID id) {
        if (id.equals(android)) {
            android = null;
            delay = REPRINT_DELAY;
            setChanged();
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", energy);
        if (owner != null) tag.putUUID("owner", owner);
        if (android != null) tag.putUUID("android0", android);
        tag.putInt("delay0", delay);
        var envelope = new CompoundTag();
        envelope.putInt("Size", 2);
        var slots = new ListTag();
        for (int slot = 0; slot < 2; slot++) {
            if (items.getItem(slot).isEmpty()) continue;
            var item = (CompoundTag) items.getItem(slot).save(registries);
            item.putInt("Slot", slot);
            slots.add(item);
        }
        envelope.put("Items", slots);
        tag.put("items", envelope);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy = Math.clamp(tag.getInt("energy"), 0, CAPACITY);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        android = tag.hasUUID("android0") ? tag.getUUID("android0") : null;
        delay = Math.max(0, tag.getInt("delay0"));
        items.clearContent();
        var slots = tag.getCompound("items").getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < slots.size(); i++) {
            var data = slots.getCompound(i);
            int slot = data.getInt("Slot");
            var item = ItemStack.parseOptional(registries, data);
            if (data.contains("Slot") && accepts(slot, item)) items.setItem(slot, slot == MEMORY ? item.copyWithCount(1) : item);
        }
    }

    private record Snapshot(int energy, int inserted) {}
    private final class Input extends SnapshotParticipant<Snapshot> implements EnergyStorage {
        private long tick = Long.MIN_VALUE;
        private int inserted;

        @Override public long insert(long max, TransactionContext transaction) {
            if (max <= 0 || !(level instanceof ServerLevel) || isRemoved()) return 0;
            if (tick != level.getGameTime()) {
                tick = level.getGameTime();
                inserted = 0;
            }
            int amount = (int) Math.min(max, Math.min(MAX_RECEIVE - inserted, CAPACITY - energy));
            if (amount <= 0) return 0;
            updateSnapshots(transaction);
            energy += amount;
            inserted += amount;
            return amount;
        }
        @Override public long extract(long max, TransactionContext transaction) { return 0; }
        @Override public boolean supportsExtraction() { return false; }
        @Override public long getAmount() { return energy; }
        @Override public long getCapacity() { return CAPACITY; }
        @Override protected Snapshot createSnapshot() { return new Snapshot(energy, inserted); }
        @Override protected void readSnapshot(Snapshot snapshot) { energy = snapshot.energy; inserted = snapshot.inserted; }
        @Override protected void onFinalCommit() { setChanged(); }
    }
}
