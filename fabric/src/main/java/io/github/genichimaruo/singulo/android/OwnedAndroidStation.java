package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.RuinAndroidMemories;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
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
public abstract class OwnedAndroidStation extends BlockEntity implements ExtendedScreenHandlerFactory<BlockPos> {
    static final int MEMORY = 0, KIT = 1, PERMIT = 4;
    static final int PINNED_SLOT_COUNT = 5;
    static final int NO_MEMORY = 0, NO_KIT = 1, NO_ENERGY = 2, PRINTING = 3, ACTIVE = 4, CHARGING = 6,
            WAITING = 7, BLOCKED = 8, AWAY = 9, LOW_POWER = 10, JAMMED = 12, WRONG_KIT = 13;
    public static final int CAPACITY = 400_000, MAX_RECEIVE = 4_000, PRINT_FE = 40_000, CHARGE_FE = 100;
    public static final int REPRINT_DELAY = 100;
    private UUID owner, android;
    private int energy, delay, mode, retreat = 30, lastSignal;
    private boolean escort = true;
    private final SimpleContainer items = new SimpleContainer(PINNED_SLOT_COUNT) {
        @Override public void setChanged() { super.setChanged(); OwnedAndroidStation.this.setChanged(); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return accepts(slot, stack); }
    };
    private final Input input = new Input();
    final StationSupplyPort supplies = new StationSupplyPort(this);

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

    private boolean accessible(Player player) {
        return owner != null && player.level() == level && player.isAlive() && !player.isSpectator() && !isRemoved()
                && near(player) && level != null && level.isLoaded(worldPosition) && level.getBlockEntity(worldPosition) == this;
    }

    /** Before the protected production registry is enabled there is no open-to-public station. */
    protected boolean useOriginalSharing() { return false; }
    /** Original server configuration defaults to sharing with the owner's vanilla team. */
    protected boolean shareWithTeam() { return true; }

    public final boolean mayOperate(Player player) {
        if (!accessible(player)) return false;
        if (owner.equals(player.getUUID())) return true;
        if (!useOriginalSharing()) return false;
        var permit = items.getItem(PERMIT);
        return ShieldPermitItem.members(permit).isEmpty() || trusted(player);
    }

    public final boolean mayEditPermit(Player player) { return accessible(player) && owner.equals(player.getUUID()); }

    private boolean trusted(Player player) {
        if (owner.equals(player.getUUID()) || ShieldPermitItem.allows(items.getItem(PERMIT), player)) return true;
        var team = player.getTeam();
        if (!shareWithTeam() || team == null || !(level instanceof ServerLevel server)) return false;
        var online = server.getServer().getPlayerList().getPlayer(owner);
        if (online != null) return team.getPlayers().contains(online.getScoreboardName());
        var cache = server.getServer().getProfileCache();
        return cache != null && cache.get(owner).map(profile -> team.getPlayers().contains(profile.getName())).orElse(false);
    }

    static int quickSlot(ItemStack stack) {
        if (stack.isEmpty()) return -1;
        if (accepts(MEMORY, stack)) return MEMORY;
        return accepts(KIT, stack) ? KIT : -1;
    }

    final void quickInsert(ServerPlayer player, ItemStack held, int slot) {
        if (slot < 0 || slot != quickSlot(held)) return;
        if (!mayOperate(player)) {
            player.displayClientMessage(Component.translatable("gui.singulo.android_station.locked"), true);
            return;
        }
        var existing = items.getItem(slot);
        int limit = slot == MEMORY ? 1 : Math.min(64, held.getMaxStackSize());
        int moved = Math.min(held.getCount(), limit - existing.getCount());
        var name = held.getHoverName();
        if (moved <= 0 || !existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, held)) {
            player.displayClientMessage(Component.translatable("message.singulo.android_station.full", name), true);
            return;
        }
        items.setItem(slot, held.copyWithCount(existing.getCount() + moved));
        if (!player.hasInfiniteMaterials()) held.shrink(moved);
        player.displayClientMessage(Component.translatable("message.singulo.android_station.inserted", name, moved), true);
        level.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.8F, 1.2F);
    }

    // Opt-in only for an actual design item with a matching registered entity.
    // Only the three original price bands are supported. No lookup by guessed item names.
    interface StationMemory {
        net.minecraft.world.entity.EntityType<? extends RuinAndroid> unitType();
        int printMultiplier();
    }

    private static StationMemory additionalMemory(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof StationMemory design ? design : null;
    }

    private static int printCost(ItemStack memory) {
        var design = additionalMemory(memory);
        if (design == null) return PRINT_FE;
        int factor = design.printMultiplier();
        return factor >= 1 && factor <= 3 ? factor * PRINT_FE : Integer.MAX_VALUE;
    }

    static boolean accepts(int slot, ItemStack stack) {
        return switch (slot) {
            case MEMORY -> RuinAndroidMemories.kindOf(stack) != null || additionalMemory(stack) != null;
            case KIT -> AndroidUpgrades.isAnyKit(stack);
            case PERMIT -> stack.getItem() instanceof ShieldPermitItem;
            default -> false;
        };
    }

    @Override public final Component getDisplayName() { return Component.translatable("block.singulo.android_station"); }
    @Override public final BlockPos getScreenOpeningData(ServerPlayer player) { return worldPosition; }

    /** Wired only together with a separately gated screen handler registration. */
    protected MenuType<OwnedAndroidStationMenu> menuType() { return null; }

    @Override public final AbstractContainerMenu createMenu(int syncId, Inventory inventory, Player player) {
        var type = menuType();
        return type != null && mayOperate(player) ? new OwnedAndroidStationMenu(type, syncId, inventory, this) : null;
    }

    final int menuStatus() {
        if (android != null) {
            var linked = level instanceof ServerLevel server ? server.getEntity(android) : null;
            if (!(linked instanceof RuinAndroid unit) || !serves(unit)) return AWAY;
            if (!unit.printed()) return PRINTING;
            if (unit.jammed()) return JAMMED;
            return switch (unit.state()) {
                case RuinAndroid.STATE_CHARGING -> CHARGING;
                case RuinAndroid.STATE_LOW_POWER -> LOW_POWER;
                default -> ACTIVE;
            };
        }
        if (delay > 0) return WAITING;
        var memory = items.getItem(MEMORY);
        if (!accepts(MEMORY, memory)) return NO_MEMORY;
        var kit = items.getItem(KIT);
        if (!AndroidUpgrades.kitFits(memory, kit)) return AndroidUpgrades.isAnyKit(kit) ? WRONG_KIT : NO_KIT;
        return energy < printCost(memory) ? NO_ENERGY : BLOCKED;
    }

    final int menuDelay() { return delay; }

    final int menuMode() { return mode; }
    final int menuRetreat() { return retreat; }
    final boolean menuEscort() { return escort; }

    final boolean control(Player player, int button) {
        if (!mayOperate(player)) return false;
        switch (button) {
            case 0, 1, 2 -> mode = button;
            case 3 -> retreat = Math.max(0, retreat - 10);
            case 4 -> retreat = Math.min(90, retreat + 10);
            case 5 -> {
                var unit = linkedUnit();
                if (unit != null) unit.recallToOwnedStation();
                return true;
            }
            case 7 -> escort = false;
            case 8 -> escort = true;
            default -> { return false; }
        }
        var unit = linkedUnit();
        if (unit != null) unit.configureOwnedMode(mode, retreat, escort);
        setChanged();
        return true;
    }

    private RuinAndroid linkedUnit() {
        return level instanceof ServerLevel server && android != null
                && server.getEntity(android) instanceof RuinAndroid unit && unit.isAlive() && serves(unit) ? unit : null;
    }

    final int comparatorSignal() {
        var unit = linkedUnit();
        return unit == null ? 0 : Math.clamp((int) Math.ceil(15F * unit.getHealth() / unit.getMaxHealth()), 1, 15);
    }

    final void unbindOnBreak(ServerLevel level) {
        var unit = linkedUnit();
        if (unit != null) unit.loseOwnedHome();
        android = null;
        setChanged();
    }

    private void updateComparator(ServerLevel server) {
        int value = comparatorSignal();
        if (lastSignal != value) {
            lastSignal = value;
            server.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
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
            if (entity != null && (!(entity instanceof RuinAndroid candidate) || !candidate.isAlive() || !serves(candidate))) forget(android);
            else if (entity instanceof RuinAndroid candidate) candidate.configureOwnedMode(mode, retreat, escort);
            updateComparator(level);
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
        int cost = printCost(memory);
        if (energy < cost) return;
        var design = additionalMemory(memory);
        if ((kind == null && design == null) || !AndroidUpgrades.kitFits(memory, kit)) return;
        AABB above = new AABB(worldPosition.above()).expandTowards(0, 1, 0).deflate(0.05);
        if (!level.noCollision(above) || !level.getEntitiesOfClass(Entity.class, above, e -> !e.isSpectator()).isEmpty()) return;

        RuinAndroid candidate;
        if (kind != null) {
            candidate = createAndroid(level, kind);
            if (candidate == null || candidate.kind() != kind) return;
        } else {
            var type = design.unitType();
            if (type == null) return;
            candidate = type.create(level);
            if (candidate == null || candidate.getType() != type || candidate.isGuard()) return;
        }
        candidate.assignOwner(owner, GlobalPos.of(level.dimension(), worldPosition.immutable()));
        candidate.configureOwnedMode(mode, retreat, escort);
        candidate.applyStationUpgrades(AndroidUpgrades.of(memory));
        candidate.setCharge(candidate.maxCharge());
        Vec3 top = Vec3.atBottomCenterOf(worldPosition.above());
        candidate.moveTo(top.x, top.y, top.z, level.random.nextFloat() * 360, 0);
        candidate.startPrinting();
        // No charge or kit is paid for a cancelled spawn. Server tick and inventory are single-threaded.
        if (!level.addFreshEntity(candidate)) return;
        energy -= cost;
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
        tag.putInt("mode", mode);
        tag.putInt("retreat", retreat);
        tag.putBoolean("escort", escort);
        var envelope = new CompoundTag();
        envelope.putInt("Size", PINNED_SLOT_COUNT);
        var slots = new ListTag();
        for (int slot = 0; slot < PINNED_SLOT_COUNT; slot++) {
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
        mode = RuinAndroid.supportedOwnedMode(tag.getInt("mode"));
        retreat = tag.contains("retreat") ? Math.clamp(tag.getInt("retreat"), 0, 90) : 30;
        escort = !tag.contains("escort") || tag.getBoolean("escort");
        items.clearContent();
        var slots = tag.getCompound("items").getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < slots.size(); i++) {
            var data = slots.getCompound(i);
            int slot = data.getInt("Slot");
            var item = ItemStack.parseOptional(registries, data);
            if (data.contains("Slot") && accepts(slot, item)) items.setItem(slot, slot != KIT ? item.copyWithCount(1) : item);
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
