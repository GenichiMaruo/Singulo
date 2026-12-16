package io.github.genichimaruo.singulo.construction;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.phys.AABB;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Isolated station foundation: imported active jobs are parked and locked until real workers are implemented. */
public final class ConstructionStationBlockEntity extends BlockEntity {
    static final int CAPACITY = 1_000_000, RECEIVE = 32_000, COST = 200, SLOTS = 19;
    enum Mode { BUILD, REPAIR, SALVAGE }
    enum Status { IDLE, READY, PAUSED, PROTECTED, UNLOADED, BLOCKED }
    interface Protection { boolean allowed(ServerLevel level, BlockPos pos, Player actor); }
    record Preview(ConstructionPlan plan, ConstructionMaterialSurvey.Counts counts, Map<Block, Integer> stock,
                   @Nullable BlockPos obstruction) { }

    private final Protection protection;
    private final NonNullList<ItemStack> slots = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private final Input input = new Input();
    @Nullable private UUID owner;
    @Nullable private CompoundTag parked;
    private int offset;
    private Status status = Status.IDLE;
    private Mode mode = Mode.BUILD;
    private int crewLimit = 4;
    private final LinkedHashSet<UUID> selected = new LinkedHashSet<>();

    ConstructionStationBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Protection protection) {
        super(type, pos, state);
        this.protection = protection;
    }

    EnergyStorage power() { return input; }
    UUID owner() { return owner; }
    Status status() { return status; }
    Mode mode() { return mode; }
    ItemStack item(int slot) { return slots.get(slot).copy(); }
    boolean locked(int slot) { return slot == 0 && (parked != null || !selected.isEmpty()); }

    void claim(Player player) {
        if (owner == null && level instanceof ServerLevel server && player.level() == server
                && server.getPlayerByUUID(player.getUUID()) == player && permitted(server, worldPosition, player)) {
            owner = player.getUUID();
            setChanged();
        }
    }

    boolean allowed(Player player) {
        return level instanceof ServerLevel server && !isRemoved() && player.level() == server
                && owner != null && owner.equals(player.getUUID()) && player.isAlive() && !player.isSpectator()
                && player.distanceToSqr(worldPosition.getCenter()) <= 64 && server.getPlayerByUUID(owner) == player
                && server.isLoaded(worldPosition) && server.getBlockEntity(worldPosition) == this
                && permitted(server, worldPosition, player);
    }

    /** Owned construction staging only; no work job, cargo reservation or placement is started. */
    boolean selectWorker(Player actor, RuinAndroid worker) {
        if (!allowed(actor) || parked != null || !worker.canBuild(owner) || selected.size() >= crewLimit
                || worker.level() != level || !new AABB(worldPosition).inflate(12).intersects(worker.getBoundingBox())) return false;
        var plan = preview(actor, offset, mode);
        if (plan == null || plan.obstruction() != null || !selected.add(worker.getUUID())) return false;
        if (!worker.bindConstruction(this, actor)) {
            selected.remove(worker.getUUID());
            return false;
        }
        setChanged();
        return true;
    }

    boolean cancelWorker(Player actor, UUID workerId) {
        if (!allowed(actor) || parked != null || !selected.contains(workerId)) return false;
        if (((ServerLevel) level).getEntity(workerId) instanceof RuinAndroid worker
                && worldPosition.equals(worker.constructionStation()) && !worker.releaseConstruction(this, actor)) return false;
        selected.remove(workerId);
        setChanged();
        return true;
    }

    public boolean mayBindWorker(RuinAndroid worker, Player actor) {
        return allowed(actor) && parked == null && worker.level() == level && owner.equals(worker.owner())
                && selected.contains(worker.getUUID()) && new AABB(worldPosition).inflate(12).intersects(worker.getBoundingBox());
    }

    public boolean mayReleaseWorker(RuinAndroid worker, Player actor) {
        return mayBindOrReleaseOwned(worker, actor) && worldPosition.equals(worker.constructionStation());
    }

    private boolean mayBindOrReleaseOwned(RuinAndroid worker, Player actor) {
        return allowed(actor) && parked == null && worker.level() == level && owner.equals(worker.owner())
                && selected.contains(worker.getUUID());
    }

    /** A real bound actor may relinquish its own selection; never remove another worker. */
    public void workerWithdrawn(RuinAndroid worker) {
        if (level instanceof ServerLevel server && server.getEntity(worker.getUUID()) == worker
                && hasAuthorizedWorker(worker) && selected.remove(worker.getUUID())) setChanged();
    }

    public boolean hasAuthorizedWorker(RuinAndroid worker) {
        return !isRemoved() && parked == null && worker.level() == level && owner != null && owner.equals(worker.owner())
                && worldPosition.equals(worker.constructionStation()) && selected.contains(worker.getUUID())
                && authoredCard(slots.getFirst());
    }

    public @Nullable BlockPos workerApproach(RuinAndroid worker) {
        if (!hasAuthorizedWorker(worker) || !(level instanceof ServerLevel server)) return null;
        var actor = server.getPlayerByUUID(owner);
        if (actor == null || !actor.isAlive() || actor.isSpectator() || actor.level() != server
                || !permitted(server, worldPosition, actor)) return null;
        var back = getBlockState().getValue(ConstructionStationBlock.FACING).getOpposite();
        var target = worldPosition.relative(back.getClockWise()).relative(back.getOpposite());
        return permitted(server, target, actor) && ConstructionPlan.entranceStand(server, target) ? target : null;
    }

    private boolean permitted(ServerLevel server, BlockPos pos, Player actor) {
        return server.isInWorldBounds(pos) && server.getWorldBorder().isWithinBounds(pos)
                && server.isLoaded(pos) && server.mayInteract(actor, pos) && protection.allowed(server, pos, actor);
    }

    private static boolean authoredCard(ItemStack card) {
        if (!(card.getItem() instanceof ConstructionBlueprintItem) || card.getCount() != 1) return false;
        var kind = card.get(ConstructionComponents.KIND);
        return ConstructionDesign.KIND.equals(kind) || "recorded".equals(kind) && card.has(ConstructionComponents.RECORD);
    }

    private static boolean acceptable(int slot, ItemStack item) {
        if (item.isEmpty()) return false;
        if (slot == 0) return authoredCard(item);
        return item.getComponentsPatch().isEmpty()
                && (item.getItem() instanceof BlockItem || item.is(Items.BUCKET) || RecordedPlacement.block(item) != null);
    }

    int insert(Player player, int slot, ItemStack source) {
        if (slot < 0 || slot >= SLOTS || !allowed(player) || locked(slot) || !acceptable(slot, source)) return 0;
        var target = slots.get(slot);
        if (!target.isEmpty() && !ItemStack.isSameItemSameComponents(source, target)) return 0;
        int count = Math.min(source.getCount(), (slot == 0 ? 1 : source.getMaxStackSize()) - target.getCount());
        if (count <= 0) return 0;
        if (target.isEmpty()) slots.set(slot, source.split(count));
        else { target.grow(count); source.shrink(count); }
        inventoryChanged(slot);
        return count;
    }

    ItemStack take(Player player, int slot, int count) {
        if (slot < 0 || slot >= SLOTS || count <= 0 || !allowed(player) || locked(slot)) return ItemStack.EMPTY;
        var taken = slots.get(slot).split(count);
        if (slots.get(slot).isEmpty()) slots.set(slot, ItemStack.EMPTY);
        if (!taken.isEmpty()) inventoryChanged(slot);
        return taken;
    }

    private void inventoryChanged(int slot) {
        if (slot == 0) { offset = 0; mode = Mode.BUILD; status = Status.IDLE; }
        setChanged();
    }

    @Nullable Preview preview(Player player, int requestedOffset, Mode request) {
        if (!allowed(player) || parked != null || !authoredCard(slots.getFirst()) || request == Mode.SALVAGE) return null;
        var server = (ServerLevel) level;
        var plan = new ConstructionPlan(worldPosition, getBlockState().getValue(ConstructionStationBlock.FACING).getOpposite(),
                slots.getFirst(), requestedOffset);
        if (!plan.loaded(server)) { status = Status.UNLOADED; return null; }
        var obstruction = ConstructionMaterialSurvey.firstUnavailable(plan, server, pos -> permitted(server, pos, player));
        status = obstruction == null ? Status.READY : permitted(server, obstruction, player) ? Status.BLOCKED : Status.PROTECTED;
        var quantities = new LinkedHashMap<Block, Integer>();
        for (int i = 1; i < SLOTS; i++) {
            var stack = slots.get(i);
            var block = RecordedPlacement.block(stack);
            if (block != null) quantities.merge(block, stack.getCount(), Integer::sum);
        }
        offset = plan.offset;
        mode = request;
        setChanged();
        return new Preview(plan, ConstructionMaterialSurvey.estimate(plan, server, request == Mode.REPAIR), Map.copyOf(quantities), obstruction);
    }

    @Override protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (level == null || parked != null) return;
        var tag = new CompoundTag();
        saveStorage(tag, level.registryAccess());
        tag.putBoolean("stopped", true);
        BlockEntity.addEntityType(tag, getType());
        components.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(tag));
    }

    private void saveStorage(CompoundTag tag, HolderLookup.Provider registries) {
        var items = new CompoundTag();
        items.putInt("Size", SLOTS);
        var entries = new ListTag();
        for (int i = 0; i < SLOTS; i++) if (!slots.get(i).isEmpty()) {
            var entry = (CompoundTag) slots.get(i).save(registries);
            entry.putInt("Slot", i);
            entries.add(entry);
        }
        items.put("Items", entries);
        tag.put("items", items);
        tag.putInt("energy", (int) input.getAmount());
        tag.putInt("crewLimit", crewLimit);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (parked != null) tag.merge(parked.copy()); // Preserve original worker/cargo fields, never execute them yet.
        saveStorage(tag, registries);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putBoolean("running", parked != null);
        tag.putBoolean("stopped", parked == null);
        tag.putBoolean("paused", parked != null);
        if (parked != null) tag.putString("workMode", mode.name());
        tag.putLong("origin", worldPosition.asLong());
        tag.putInt("offset", offset);
        if (parked == null) {
            var ids = new ListTag();
            for (UUID id : selected) ids.add(NbtUtils.createUUID(id));
            tag.put("selected", ids);
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        slots.clear();
        input.restore(tag.getInt("energy"));
        crewLimit = tag.contains("crewLimit", Tag.TAG_INT) ? Math.clamp(tag.getInt("crewLimit"), 1, 24) : 3;
        boolean samePosition = tag.contains("origin", Tag.TAG_LONG) && tag.getLong("origin") == worldPosition.asLong();
        parked = samePosition && tag.getBoolean("running") && owner != null ? tag.copy() : null;
        if (parked != null) for (String key : new String[]{"id","x","y","z","components","items","energy","owner"}) parked.remove(key);
        for (Tag raw : tag.getCompound("items").getList("Items", Tag.TAG_COMPOUND)) {
            if (!(raw instanceof CompoundTag entry)) continue;
            int slot = entry.getInt("Slot");
            if (slot < 0 || slot >= SLOTS || !slots.get(slot).isEmpty()) continue;
            var item = ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY);
            if (slot == 0 && (parked != null || !selected.isEmpty()) && item.getItem() instanceof ConstructionBlueprintItem
                    && !item.has(ConstructionComponents.KIND)) item.set(ConstructionComponents.KIND, ConstructionDesign.KIND);
            if (slot == 0 ? BlueprintCardNbt.accepts(item) : acceptable(slot, item)) slots.set(slot, item);
        }
        offset = samePosition ? tag.getInt("offset") : 0;
        mode = parked == null ? Mode.BUILD : switch (tag.getString("workMode")) {
            case "REPAIR" -> Mode.REPAIR;
            case "SALVAGE" -> Mode.SALVAGE;
            default -> Mode.BUILD;
        };
        selected.clear();
        if (samePosition && parked == null && owner != null && authoredCard(slots.getFirst())) {
            for (Tag id : tag.getList("selected", Tag.TAG_INT_ARRAY)) {
                if (selected.size() >= crewLimit) break;
                if (id instanceof net.minecraft.nbt.IntArrayTag array && array.size() == 4) selected.add(NbtUtils.loadUUID(id));
            }
        }
        status = parked == null ? Status.IDLE : Status.PAUSED;
    }

    private final class Input extends SimpleEnergyStorage {
        Input() { super(CAPACITY, RECEIVE, 0); }
        @Override protected void onFinalCommit() { setChanged(); }
        void restore(int saved) { amount = Math.clamp(saved, 0, CAPACITY); }
    }
}
