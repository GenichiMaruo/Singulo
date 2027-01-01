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
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Isolated station: imported original active jobs stay parked while Fabric work types are ported. */
public final class ConstructionStationBlockEntity extends BlockEntity implements net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory<BlockPos> {
    static final int CAPACITY = 1_000_000, RECEIVE = 32_000, COST = 200, SLOTS = 19;
    enum Mode { BUILD, REPAIR, SALVAGE }
    enum Status { IDLE, READY, PAUSED, PROTECTED, UNLOADED, BLOCKED }
    interface Protection { boolean allowed(ServerLevel level, BlockPos pos, Player actor); }
    record Preview(ConstructionPlan plan, ConstructionMaterialSurvey.Counts counts, Map<Block, Integer> stock,
                   @Nullable BlockPos obstruction) { }

    private final Protection protection;
    private final net.minecraft.world.inventory.MenuType<ConstructionMenu> menu;
    private final NonNullList<ItemStack> slots = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private final Input input = new Input();
    private final StationModules modules = new StationModules(false, this::setChanged);
    @Nullable private RuinAndroid siteChargeTransfer;
    @Nullable private UUID owner;
    @Nullable private CompoundTag parked;
    private int offset;
    private Status status = Status.IDLE;
    private Mode mode = Mode.BUILD;
    private int crewLimit = 4;
    private final LinkedHashSet<UUID> selected = new LinkedHashSet<>();
    private UUID custodyId = UUID.randomUUID();
    private record Claim(int slot, Block block, int count) { }
    private final Map<UUID, Claim> reservations = new LinkedHashMap<>();
    private final Map<UUID, Claim> withdrawn = new LinkedHashMap<>();
    private final LinkedHashSet<UUID> returning = new LinkedHashSet<>();
    private final LinkedHashSet<UUID> emptyWaterBuckets = new LinkedHashSet<>();
    private final LinkedHashSet<BlockPos> scaffoldFloor = new LinkedHashSet<>();

    boolean keepsScaffold(BlockPos pos) {
        return !isRemoved() && parked == null && !selected.isEmpty() && scaffoldFloor.contains(pos);
    }

    void scaffoldRecovered(BlockPos pos) {
        if (scaffoldFloor.remove(pos)) setChanged();
    }

    /** Temporary station-laid floor, as in original construction. This does not implement the higher-floor planner. */
    boolean stageScaffold(Player actor, RuinAndroid worker, BlockPos pos) {
        if (!allowed(actor) || !actor.getAbilities().mayBuild || !hasAuthorizedWorker(worker)
                || !worker.workEnabled() || !worker.readyForConstructionPlacement() || dryCompleted
                || !(level instanceof ServerLevel server) || server.getEntity(worker.getUUID()) != worker
                || !permitted(server, pos, actor) || !server.isLoaded(pos.above())
                || !server.getBlockState(pos).isAir() || server.getBlockEntity(pos) != null
                || ConstructionScaffoldBlock.occupied(server, pos)
                || !server.getEntities(null, new AABB(pos)).isEmpty()) return false;
        var plan = currentPlan();
        int layer = pos.getY() - plan.low.getY();
        // Do not install on a recorded target or adopt pre-existing floor from another station.
        boolean stage = pos.equals(stagingStand().below());
        if (!stage && (layer < -1 || pos.getY() >= plan.high.getY() || !plan.onFloor(pos, layer)
                || plan.part(pos) != null || pos.getX() == plan.shaft.getX() && pos.getZ() == plan.shaft.getZ())) return false;
        var registered = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                io.github.genichimaruo.singulo.fabric.SinguloFabric.id("construction_scaffold"));
        if (!(registered instanceof ConstructionScaffoldBlock scaffold)) return false;
        var before = server.getBlockState(pos);
        var state = stage || pos.getY() < plan.low.getY() ? scaffold.connected(server, pos)
                : scaffold.connected(server, pos, plan.low, plan.high, plan.shaft);
        int flags = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        if (!server.setBlock(pos, state, flags)) return false;
        if (!(server.getBlockEntity(pos) instanceof ConstructionScaffoldBlock.Anchor anchor)) {
            if (server.getBlockState(pos).is(scaffold)) server.setBlock(pos, before, flags);
            return false;
        }
        anchor.stamp(this);
        scaffoldFloor.add(pos.immutable());
        setChanged();
        server.sendBlockUpdated(pos, before, state, Block.UPDATE_CLIENTS);
        server.updateNeighborsAt(pos, scaffold);
        for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var neighbor = pos.relative(dir);
            if (server.isLoaded(neighbor) && server.getBlockState(neighbor).is(scaffold)
                    && server.getBlockEntity(neighbor) instanceof ConstructionScaffoldBlock.Anchor adjacent && adjacent.belongs(this)) {
                var prior = server.getBlockState(neighbor);
                var joined = scaffold.updateShape(prior, dir.getOpposite(), state, server, neighbor, pos);
                if (prior != joined) server.setBlock(neighbor, joined, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
        return true;
    }

    private BlockPos stagingStand() {
        var back = getBlockState().getValue(ConstructionStationBlock.FACING).getOpposite();
        return worldPosition.relative(back.getClockWise()).relative(back.getOpposite());
    }
    @Nullable private UUID pickupTransfer, returnTransfer, placeTransfer;
    private record DryOrder(BlockPos target, BlockPos stand) { }
    private final Map<UUID, DryOrder> dryOrders = new LinkedHashMap<>();
    private final java.util.Set<BlockPos> placedDry = new java.util.HashSet<>();

    // The production station remains unregistered until protection and the complete work scheduler are wired.
    boolean orderDryPlacement(Player actor, RuinAndroid worker, BlockPos target, BlockPos stand) {
        if (!allowed(actor) || placedDry.contains(target) || dryOrders.containsKey(worker.getUUID())
                || dryOrders.values().stream().anyMatch(x -> x.target().equals(target) || x.stand().equals(stand))) return false;
        var order = new DryOrder(target.immutable(), stand.immutable());
        if (authorizedDryWrites((ServerLevel) level, actor, worker, order) == null) return false;
        dryOrders.put(worker.getUUID(), order);
        setChanged();
        return true;
    }

    @Nullable private UUID dryJob;
    private int dryLayer;
    private boolean dryCompleted, dryPaused;
    private boolean automatic = true;
    private long nextDryScan;

    boolean startDryJob(Player actor, RuinAndroid worker) {
        if (!allowed(actor) || dryJob != null || dryCompleted || !hasAuthorizedWorker(worker)
                || worker.hasConstructionCargo() || !reservations.isEmpty() || !dryOrders.isEmpty()
                || selected.size() != 1 || mode != Mode.BUILD) return false;
        var plan = currentPlan();
        var server = (ServerLevel) level;
        if (!plan.recorded() || !plan.loaded(server) || plan.hasManual()
                || plan.drawing().values().stream().anyMatch(state -> !simpleDry(state) && !RecordedPlacement.paired(state) && !RecordedWater.source(state))) return false;
        dryJob = worker.getUUID();
        dryPaused = false;
        nextDryScan = 0;
        dryLayer = 0;
        setChanged();
        return true;
    }

    @Override public BlockPos getScreenOpeningData(net.minecraft.server.level.ServerPlayer actor) { return worldPosition; }
    @Override public net.minecraft.network.chat.Component getDisplayName() { return getBlockState().getBlock().getName(); }
    @Override public @Nullable ConstructionMenu createMenu(int id, net.minecraft.world.entity.player.Inventory inv, Player player) {
        return inv.player == player && allowed(player) ? new ConstructionMenu(menu, id, inv, this) : null;
    }

    boolean menuStart(Player player) {
        if (!allowed(player) || dryJob != null || parked != null || dryCompleted || !authoredCard(slots.getFirst())
                || mode != Mode.BUILD || !(level instanceof ServerLevel server)) return false;
        if (selected.size() == 1 && server.getEntity(selected.getFirst()) instanceof RuinAndroid worker)
            return startDryJob(player, worker);
        if (!automatic || !selected.isEmpty()) return false;
        var candidate = server.getEntitiesOfClass(RuinAndroid.class, new AABB(worldPosition).inflate(12), worker -> worker.canBuild(owner))
                .stream().min(java.util.Comparator.<RuinAndroid>comparingDouble(worker -> worker.distanceToSqr(worldPosition.getCenter()))
                        .thenComparing(RuinAndroid::getUUID)).orElse(null);
        if (candidate == null || !selectWorker(player, candidate)) return false;
        if (startDryJob(player, candidate)) return true;
        cancelWorker(player, candidate.getUUID()); // A rejected start must not leave the card locked.
        return false;
    }

    boolean menuPause(Player player) {
        if (!allowed(player) || dryJob == null || dryPaused) return false;
        dryPaused = true;
        dryOrders.remove(dryJob);
        reservations.remove(dryJob);
        if (withdrawn.containsKey(dryJob)) returning.add(dryJob);
        setChanged();
        return true;
    }

    boolean menuResume(Player player) {
        if (!allowed(player) || dryJob == null || !dryPaused || returning.contains(dryJob)
                || !(level instanceof ServerLevel server) || !(server.getEntity(dryJob) instanceof RuinAndroid worker)
                || !hasAuthorizedWorker(worker) || !worker.workEnabled() || !worker.readyForConstructionPlacement()
                || !currentPlan().loaded(server)) return false;
        dryPaused = false;
        nextDryScan = 0;
        setChanged();
        return true;
    }

    boolean menuCancel(Player player) {
        if (!allowed(player) || dryJob == null) return false;
        return cancelWorker(player, dryJob);
    }

    boolean menuAutomatic(Player player, boolean next) {
        if (!allowed(player) || dryJob != null || parked != null || !selected.isEmpty() || next == automatic) return false;
        automatic = next;
        setChanged();
        return true;
    }

    boolean menuPick(Player player, UUID id) {
        if (!allowed(player) || automatic || dryJob != null || parked != null || !(level instanceof ServerLevel server)) return false;
        if (selected.contains(id)) return cancelWorker(player, id);
        return selected.isEmpty() && server.getEntity(id) instanceof RuinAndroid worker && selectWorker(player, worker);
    }

    int menuAvailable(int slot) {
        return locked(slot) ? 0 : Math.max(0, slots.get(slot).getCount() - reservedAt(slot));
    }

    int menuValue(int index) {
        // Original ConstructionStationBlockEntity.Status ordinals, not the smaller Fabric preview enum.
        return switch (index) {
            case 0 -> !returning.isEmpty() ? 7 : parked != null || dryPaused ? 11 : dryCompleted ? 9 : dryJob != null ? 3 : switch (status) {
                case IDLE -> 0;
                case READY -> 10;
                case PAUSED -> 11;
                case PROTECTED -> 8;
                case UNLOADED -> 6;
                case BLOCKED -> 4;
            };
            case 1 -> (int) input.getAmount();
            case 2 -> dryLayer;
            case 3 -> authoredCard(slots.getFirst()) ? currentPlan().layers.size() : 0;
            case 4 -> selected.size();
            case 5 -> dryProgress();
            case 6 -> authoredCard(slots.getFirst()) ? currentPlan().total : 0;
            case 7 -> locked(0) ? 1 : 0;
            case ConstructionMenu.OFFSET -> offset;
            case ConstructionMenu.MODE -> mode.ordinal();
            case ConstructionMenu.PLACE_FE -> COST;
            case ConstructionMenu.RECRUIT_RANGE -> 12;
            case ConstructionMenu.CREW_LIMIT, ConstructionMenu.CREW_MAX, ConstructionMenu.RECRUIT_LIMIT -> 1;
            case ConstructionMenu.ETA -> -1;
            default -> 0;
        };
    }

    boolean dryComplete() { return dryCompleted; }
    int dryLayer() { return dryLayer; }

    private ConstructionPlan currentPlan() {
        return new ConstructionPlan(worldPosition, getBlockState().getValue(ConstructionStationBlock.FACING).getOpposite(),
                slots.getFirst(), offset);
    }

    private static boolean simpleDry(BlockState state) {
        return state != null && state.getBlock().getClass() == Block.class && !state.isAir()
                && !state.hasBlockEntity() && state.getFluidState().isEmpty();
    }

    // Original Builder's ground-adjacent stand order and score, restricted to supported dry full-block work.
    private @Nullable BlockPos dryStand(ServerLevel server, Player actor, RuinAndroid worker,
                                        ConstructionPlan plan, BlockPos target, DryWrites work) {
        if (work.water() || work.waterBase()) {
            var here = worker.blockPosition();
            var rimStand = plan.shore(target).stream()
                    .filter(rim -> rim.getY() == target.getY() && rim.distManhattan(target) == 1)
                    .map(BlockPos::above)
                    .filter(stand -> validWaterStand(server, actor, plan, target, stand))
                    .filter(stand -> {
                        if (stand.equals(here)) return true;
                        var path = worker.getNavigation().createPath(stand, 0);
                        return path != null && path.canReach();
                    })
                    .min(java.util.Comparator.comparingInt(here::distManhattan)).orElse(null);
            if (rimStand != null || work.water()) return rimStand;
        }
        var front = plan.back.getOpposite();
        var right = plan.back.getClockWise();
        var here = worker.blockPosition();
        var options = java.util.List.of(here, target.relative(front), target.relative(right),
                target.relative(right.getOpposite()), target.relative(plan.back));
        BlockPos best = null;
        int lowest = Integer.MAX_VALUE;
        for (int i = 0; i < options.size(); i++) {
            var stand = options.get(i);
            int score = i == 0 ? -8 : here.distManhattan(stand) + (i == 1 ? 0 : 3);
            if (score >= lowest || stand.getY() != target.getY() || stand.distManhattan(target) != 1
                    || !server.isLoaded(stand.above()) || !server.isLoaded(stand.below())
                    || !permitted(server, stand, actor) || !ConstructionPlan.entranceStand(server, stand)
                    || !server.isEmptyBlock(stand.above())
                    || plan.part(target).getBlock() instanceof BedBlock && stand.equals(RecordedPlacement.other(target, plan.part(target)))) continue;
            if (!here.equals(stand)) {
                var path = worker.getNavigation().createPath(stand, 0);
                if (path == null || !path.canReach()) continue;
            }
            best = stand;
            lowest = score;
        }
        return best;
    }

    private boolean validWaterStand(ServerLevel server, Player actor, ConstructionPlan plan, BlockPos target, BlockPos stand) {
        return stand.getY() == target.getY() + 1 && stand.below().distManhattan(target) == 1
                && plan.shore(target).contains(stand.below()) && server.isLoaded(stand.below()) && server.isLoaded(stand.above())
                && permitted(server, stand, actor) && ConstructionPlan.entranceStand(server, stand) && server.isEmptyBlock(stand.above());
    }

    // Called only after the exact selected worker reaches the existing authorized pickup/return stand.
    private void advanceDryJob(ServerLevel server, RuinAndroid worker) {
        UUID id = worker.getUUID();
        if (!id.equals(dryJob) || dryPaused || returning.contains(id) || reservations.containsKey(id)
                || dryOrders.containsKey(id) || !worker.readyForConstructionPlacement() || !worker.workEnabled()) return;
        var actor = server.getPlayerByUUID(owner);
        if (actor == null || !allowed(actor) || !actor.getAbilities().mayBuild) return;
        if (server.getGameTime() < nextDryScan) return;
        nextDryScan = server.getGameTime() + 5;
        var plan = currentPlan();
        if (!plan.loaded(server)) return;
        // Re-derive the first incomplete layer from live states. Removed lower-layer work must not be ignored.
        int layer = 0;
        while (layer < plan.layers.size() && plan.parts(layer).stream().allMatch(pos -> plan.matches(server, pos))) layer++;
        if (dryLayer != layer) { dryLayer = layer; setChanged(); }
        if (layer == plan.layers.size()) {
            dryJob = null;
            dryCompleted = true;
            cancelWorker(actor, id);
            setChanged();
            return;
        }
        var claim = withdrawn.get(id);
        for (var target : plan.parts(layer)) {
            if (placedDry.contains(target) || plan.matches(server, target)) continue;
            var work = dryWrites(server, actor, plan, target);
            if (work == null) continue;
            var material = work.water() ? net.minecraft.world.level.block.Blocks.WATER : plan.part(target).getBlock();
            var stand = dryStand(server, actor, worker, plan, target, work);
            if (stand == null) continue;
            if (claim != null) {
                if (claim.block() == material && orderDryPlacement(actor, worker, target, stand)) return;
            } else {
                for (int slot = 1; slot < SLOTS; slot++) {
                    if (RecordedPlacement.block(slots.get(slot)) == material && reservePickup(actor, worker, slot, 64)) return;
                }
            }
        }
        // Different material needed on this layer: send the current load back before drawing another type.
        if (claim != null && plan.parts(layer).stream().noneMatch(pos -> !plan.matches(server, pos)
                && plan.material(server, pos) == claim.block())) {
            returning.add(id);
            setChanged();
        }
    }

    int dryProgress() { return placedDry.size(); }

    private record CellWrite(BlockPos pos, BlockState prior, BlockState next) { }
    private enum PlacementPhase { DRY, WATER_BASE, FILL }
    private record DryWrites(ConstructionPlan plan, java.util.List<CellWrite> cells, PlacementPhase phase) {
        boolean water() { return phase == PlacementPhase.FILL; }
        boolean waterBase() { return phase == PlacementPhase.WATER_BASE; }
    }

    private boolean supportedWaterBase(ServerLevel server, BlockPos target) {
        var below = target.below();
        if (!server.isLoaded(below)) return false;
        var support = server.getBlockState(below);
        return !RecordedPlacement.isScaffold(support) && support.getFluidState().isEmpty()
                && support.isFaceSturdy(server, below, net.minecraft.core.Direction.UP);
    }

    private boolean emptyWritable(ServerLevel server, BlockPos pos, Player actor) {
        return permitted(server, pos, actor) && server.getBlockState(pos).isAir() && server.getBlockEntity(pos) == null;
    }

    @Nullable private DryWrites dryWrites(ServerLevel server, Player actor, ConstructionPlan plan, BlockPos target) {
        var recorded = plan.part(target);
        if (!plan.recorded() || recorded == null || plan.manual(target) || !permitted(server, target, actor)
                || !server.isLoaded(target.below())) return null;
        if (RecordedWater.source(recorded)) {
            var pool = plan.pool(target);
            var prior = server.getBlockState(target);
            if (pool == null || plan.matches(server, target) || server.getBlockEntity(target) != null) return null;
            // Place the original dry form first; the cell still needs its own bucket transaction at the shore.
            if (prior.isAir() && RecordedWater.logged(recorded)) {
                var wanted = RecordedPlacement.placement(recorded);
                if (wanted == null || !(wanted.getBlock() instanceof net.minecraft.world.level.block.SlabBlock)
                        || wanted.hasBlockEntity() || RecordedPlacement.cost(wanted) != 1
                        || !supportedWaterBase(server, target)) return null;
                return new DryWrites(plan, java.util.List.of(new CellWrite(target, prior, RecordedWater.dry(wanted))),
                        PlacementPhase.WATER_BASE);
            }
            if (!pool.ready(server, plan)
                    || !(recorded.is(net.minecraft.world.level.block.Blocks.WATER) && prior.isAir()
                        || RecordedWater.partial(recorded, prior))) return null;
            // Use the captured original source or the matching already installed dry material. Never replace another block.
            var next = recorded.is(net.minecraft.world.level.block.Blocks.WATER) ? recorded
                    : prior.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
            return new DryWrites(plan, java.util.List.of(new CellWrite(target, prior, next)), PlacementPhase.FILL);
        }
        if (!emptyWritable(server, target, actor)) return null;
        if (simpleDry(recorded)) {
            return recorded.isCollisionShapeFullBlock(server, target) && recorded.canSurvive(server, target)
                    ? new DryWrites(plan, java.util.List.of(new CellWrite(target, server.getBlockState(target), recorded)), PlacementPhase.DRY) : null;
        }
        if (!RecordedPlacement.paired(recorded) || RecordedPlacement.secondary(recorded)) return null;
        var other = RecordedPlacement.other(target, recorded);
        var otherRecorded = plan.part(other);
        if (otherRecorded == null || !otherRecorded.is(recorded.getBlock()) || !RecordedPlacement.secondary(otherRecorded)
                || !emptyWritable(server, other, actor)
                || !RecordedPlacement.supported(server, target, recorded)) return null;
        var first = RecordedPlacement.placement(recorded);
        var second = RecordedPlacement.placement(otherRecorded);
        if (first == null || second == null) return null;
        if (first.getBlock() instanceof DoorBlock) {
            boolean powered = server.hasNeighborSignal(target) || server.hasNeighborSignal(other);
            boolean open = powered || recorded.getValue(DoorBlock.OPEN) && !recorded.getValue(DoorBlock.POWERED);
            first = first.setValue(DoorBlock.POWERED, powered).setValue(DoorBlock.OPEN, open);
            second = first.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        }
        return new DryWrites(plan, java.util.List.of(new CellWrite(target, server.getBlockState(target), first),
                new CellWrite(other, server.getBlockState(other), second)), PlacementPhase.DRY);
    }

    @Nullable private DryWrites authorizedDryWrites(ServerLevel server, Player actor, RuinAndroid worker, DryOrder order) {
        var id = worker.getUUID();
        var claim = withdrawn.get(id);
        var target = order.target();
        var stand = order.stand();
        if (!allowed(actor) || !actor.getAbilities().mayBuild || !hasAuthorizedWorker(worker) || !worker.workEnabled()
                || !worker.readyForConstructionPlacement() || returning.contains(id) || claim == null
                || !worker.matchesConstructionCargo(claim.block(), claim.count(), claim.slot())
                || !permitted(server, stand, actor) || !server.isLoaded(stand.below()) || !server.isLoaded(stand.above())
                || !ConstructionPlan.entranceStand(server, stand) || !server.isEmptyBlock(stand.above())) return null;
        var plan = currentPlan();
        var state = plan.part(target);
        var writes = dryWrites(server, actor, plan, target);
        if (state == null || writes == null || writes.cells().stream().anyMatch(cell -> cell.pos().equals(stand))) return null;
        if (writes.water()) return claim.block() == net.minecraft.world.level.block.Blocks.WATER && claim.count() == 1
                && validWaterStand(server, actor, plan, target, stand) ? writes : null;
        return state.getBlock() == claim.block() && (stand.getY() == target.getY() && stand.distManhattan(target) == 1
                || writes.waterBase() && validWaterStand(server, actor, plan, target, stand)) ? writes : null;
    }

    public boolean authorizesDryDebit(RuinAndroid worker) {
        return worker.getUUID().equals(placeTransfer) && hasAuthorizedWorker(worker);
    }

    private void placeDry(ServerLevel server, RuinAndroid worker, DryOrder order) {
        if (placeTransfer != null || server.getEntity(worker.getUUID()) != worker || !worker.onGround()
                || worker.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(order.stand())) > 0.04) return;
        var actor = server.getPlayerByUUID(owner);
        var writes = actor == null ? null : authorizedDryWrites(server, actor, worker, order);
        var pos = order.target();
        if (writes == null || input.getAmount() < COST) return;
        for (var cell : writes.cells()) if (!server.isUnobstructed(cell.next(), cell.pos(), CollisionContext.empty())
                || !server.getEntities(null, new AABB(cell.pos())).isEmpty()) return;
        var id = worker.getUUID();
        var claim = withdrawn.get(id);
        boolean placed = false;
        int flags = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        var applied = new java.util.ArrayList<CellWrite>(writes.cells().size());
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            placeTransfer = id;
            try {
                if (!worker.debitConstructionCargo(this, tx, writes.water())) return;
                input.reserveWork(tx);
                for (var cell : writes.cells()) {
                    if (!permitted(server, cell.pos(), actor) || server.getBlockState(cell.pos()) != cell.prior()
                            || server.getBlockEntity(cell.pos()) != null) return;
                    applied.add(cell);
                    if (!server.setBlock(cell.pos(), cell.next(), flags) || server.getBlockState(cell.pos()) != cell.next()) return;
                }
                if (!allowed(actor) || !hasAuthorizedWorker(worker) || !RecordedPlacement.supported(server, pos, writes.cells().getFirst().next())
                        || (writes.waterBase()
                            ? !supportedWaterBase(server, pos) || !RecordedWater.partial(writes.plan().part(pos), server.getBlockState(pos))
                            : !writes.plan().matches(server, pos))
                        || writes.water() && !writes.plan().pool(pos).ready(server, writes.plan())) return;
                tx.commit();
                placed = true;
            } finally {
                placeTransfer = null;
                if (!placed) for (var cell : applied.reversed()) {
                    if (server.getBlockState(cell.pos()) == cell.next()) server.setBlock(cell.pos(), cell.prior(), flags);
                }
            }
        }
        if (placed) {
            if (writes.water()) {
                emptyWaterBuckets.add(id);
                returning.add(id);
                server.scheduleTick(pos, net.minecraft.world.level.material.Fluids.WATER,
                        net.minecraft.world.level.material.Fluids.WATER.getTickDelay(server));
            } else if (claim.count() == 1) withdrawn.remove(id);
            else withdrawn.put(id, new Claim(claim.slot(), claim.block(), claim.count() - 1));
            dryOrders.remove(id);
            if (!writes.waterBase()) placedDry.add(pos); // Dry base is an operation but not yet a completed recorded cell.
            setChanged();
            for (var cell : writes.cells()) {
                server.sendBlockUpdated(cell.pos(), cell.prior(), cell.next(), Block.UPDATE_CLIENTS);
                server.updateNeighborsAt(cell.pos(), cell.next().getBlock());
            }
        }
    }

    public UUID custodyIdentity() { return custodyId; }

    ConstructionStationBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Protection protection,
                                   net.minecraft.world.inventory.MenuType<ConstructionMenu> menu) {
        super(type, pos, state);
        this.protection = protection;
        this.menu = menu;
    }

    EnergyStorage power() { return input; }
    UUID owner() { return owner; }
    Status status() { return status; }
    Mode mode() { return mode; }
    ItemStack item(int slot) { return slots.get(slot).copy(); }
    ItemStack module(int slot) { return modules.item(slot); }

    boolean installModule(Player player, int slot, ItemStack stack) {
        return allowed(player) && player.getAbilities().mayBuild && parked == null && modules.insert(slot, stack);
    }

    ItemStack removeModule(Player player, int slot) {
        if (!allowed(player) || !player.getAbilities().mayBuild || parked != null) return ItemStack.EMPTY;
        return modules.remove(slot, false);
    }

    // Stock placement still costs the original 200 FE. The speed module applies to removal, not placement.
    int removalSpeedPercent() { return modules.speedPercent(); }
    int removalFe() { return Math.min(CAPACITY, modules.miningFe(COST)); }

    void tickModules(ServerLevel server) {
        if (server.getGameTime() % 10 != 0 || dryJob == null || dryPaused || parked != null || !modules.wireless()
                || !(server.getEntity(dryJob) instanceof RuinAndroid worker) || !hasAuthorizedWorker(worker)) return;
        var actor = server.getPlayerByUUID(owner);
        if (actor == null || !actor.isAlive() || actor.isSpectator() || !actor.getAbilities().mayBuild
                || server.getBlockEntity(worldPosition) != this || !permitted(server, worldPosition, actor)) return;
        siteChargeTransfer = worker;
        try {
            worker.receiveConstructionSiteCharge(this, 10);
        } finally {
            siteChargeTransfer = null;
        }
    }

    /** Pay before changing the worker's charge, preserving enough FE for one work action. */
    public boolean payForSiteCharge(RuinAndroid worker, int amount) {
        if (siteChargeTransfer != worker || amount <= 0 || input.getAmount() - Math.max(COST, removalFe()) < amount)
            return false;
        input.paySiteCharge(amount);
        return true;
    }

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

    boolean reservePickup(Player actor, RuinAndroid worker, int slot, int requested) {
        if (!allowed(actor) || !hasAuthorizedWorker(worker) || !worker.workEnabled() || worker.hasConstructionCargo()
                || requested <= 0 || slot <= 0 || slot >= SLOTS || returning.contains(worker.getUUID())
                || reservations.containsKey(worker.getUUID()) || withdrawn.containsKey(worker.getUUID())) return false;
        var stack = slots.get(slot);
        var block = RecordedPlacement.block(stack);
        if (block == null) return false;
        var survey = preview(actor, offset, mode);
        if (survey == null || survey.obstruction() != null) return false;
        int inFlight = java.util.stream.Stream.concat(reservations.values().stream(), withdrawn.values().stream())
                .filter(claim -> claim.block() == block).mapToInt(Claim::count).sum();
        int needed = survey.counts().remaining().getOrDefault(block, 0) - inFlight;
        int available = stack.getCount() - reservedAt(slot);
        int count = Math.min(requested, Math.min(needed, available));
        if (count <= 0) return false;
        reservations.put(worker.getUUID(), new Claim(slot, block, count));
        setChanged();
        return true;
    }

    private int reservedAt(int slot) {
        return reservations.values().stream().filter(claim -> claim.slot() == slot).mapToInt(Claim::count).sum();
    }

    boolean cancelWorker(Player actor, UUID workerId) {
        if (!allowed(actor) || parked != null || !selected.contains(workerId)) return false;
        if (workerId.equals(dryJob)) { dryJob = null; dryPaused = false; }
        dryOrders.remove(workerId);
        if (withdrawn.containsKey(workerId)) {
            returning.add(workerId);
            setChanged();
            return true;
        }
        reservations.remove(workerId);
        if (((ServerLevel) level).getEntity(workerId) instanceof RuinAndroid worker
                && worldPosition.equals(worker.constructionStation()) && !worker.releaseConstruction(this, actor)) return false;
        selected.remove(workerId);
        setChanged();
        return true;
    }

    public boolean mayBindWorker(RuinAndroid worker, Player actor) {
        return mayBindOrReleaseOwned(worker, actor) && new AABB(worldPosition).inflate(12).intersects(worker.getBoundingBox());
    }

    public boolean mayReleaseWorker(RuinAndroid worker, Player actor) {
        return mayBindOrReleaseOwned(worker, actor) && custodyId.equals(worker.constructionStationIdentity())
                && worldPosition.equals(worker.constructionStation()) && !worker.hasConstructionCargo();
    }

    private boolean mayBindOrReleaseOwned(RuinAndroid worker, Player actor) {
        return allowed(actor) && parked == null && worker.level() == level && owner.equals(worker.owner())
                && selected.contains(worker.getUUID());
    }

    public void workerWithdrawn(RuinAndroid worker) {
        if (level instanceof ServerLevel server && server.getEntity(worker.getUUID()) == worker
                && hasAuthorizedWorker(worker) && !worker.hasConstructionCargo() && !withdrawn.containsKey(worker.getUUID())) {
            reservations.remove(worker.getUUID());
            returning.remove(worker.getUUID());
            if (worker.getUUID().equals(dryJob)) { dryJob = null; dryPaused = false; }
            selected.remove(worker.getUUID());
            setChanged();
        }
    }

    public void requestWorkerReturn(RuinAndroid worker) {
        if (hasAuthorizedWorker(worker) && withdrawn.containsKey(worker.getUUID()) && returning.add(worker.getUUID())) {
            dryOrders.remove(worker.getUUID());
            if (worker.getUUID().equals(dryJob)) { dryJob = null; dryPaused = false; }
            setChanged();
        }
    }

    public boolean hasAuthorizedWorker(RuinAndroid worker) {
        return !isRemoved() && parked == null && worker.level() == level && owner != null && owner.equals(worker.owner())
                && worldPosition.equals(worker.constructionStation()) && custodyId.equals(worker.constructionStationIdentity())
                && selected.contains(worker.getUUID()) && authoredCard(slots.getFirst());
    }

    public @Nullable BlockPos workerApproach(RuinAndroid worker) {
        if (!hasAuthorizedWorker(worker) || !(level instanceof ServerLevel server)) return null;
        var actor = server.getPlayerByUUID(owner);
        if (actor == null || !actor.isAlive() || actor.isSpectator() || actor.level() != server
                || !permitted(server, worldPosition, actor)) return null;
        if (dryPaused && worker.getUUID().equals(dryJob) && !returning.contains(worker.getUUID())) return null;
        var order = returning.contains(worker.getUUID()) ? null : dryOrders.get(worker.getUUID());
        if (order != null) return permitted(server, order.stand(), actor) && ConstructionPlan.entranceStand(server, order.stand())
                ? order.stand() : null;
        var target = stagingStand();
        return permitted(server, target, actor) && ConstructionPlan.entranceStand(server, target) ? target : null;
    }

    private boolean isAtApproach(RuinAndroid worker) {
        var pos = workerApproach(worker);
        return pos != null && worker.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos)) <= 1.0;
    }

    public void workerArrived(RuinAndroid worker) {
        if (!isAtApproach(worker) || pickupTransfer != null || returnTransfer != null) return;
        UUID id = worker.getUUID();
        if (level instanceof ServerLevel server && !returning.contains(id) && dryOrders.containsKey(id) && worker.workEnabled()) {
            placeDry(server, worker, dryOrders.get(id));
            return;
        }
        if (!worker.workEnabled() && worker.hasConstructionCargo() && withdrawn.containsKey(id)) requestWorkerReturn(worker);
        if (returning.contains(id)) {
            returnTransfer = id;
            boolean returned;
            try { returned = worker.returnConstructionCargo(this); }
            finally { returnTransfer = null; }
            if (returned) {
                withdrawn.remove(id);
                emptyWaterBuckets.remove(id);
                returning.remove(id);
                if (!id.equals(dryJob)) worker.finishConstructionReturn(this);
                setChanged();
            }
            return;
        }
        if (!reservations.containsKey(id) && level instanceof ServerLevel server) advanceDryJob(server, worker);
        var claim = reservations.get(id);
        if (claim == null || !worker.workEnabled() || worker.hasConstructionCargo()) return;
        var source = slots.get(claim.slot());
        if (RecordedPlacement.block(source) != claim.block() || source.getCount() < claim.count()) return;
        var cargo = source.copyWithCount(claim.count());
        pickupTransfer = id;
        boolean accepted;
        try { accepted = worker.receiveConstructionCargo(this, cargo, claim.slot()); }
        finally { pickupTransfer = null; }
        if (!accepted) return;
        source.shrink(claim.count());
        if (source.isEmpty()) slots.set(claim.slot(), ItemStack.EMPTY);
        reservations.remove(id);
        withdrawn.put(id, claim); // provenance, not a second physical stack
        setChanged();
    }

    public boolean authorizesPickup(RuinAndroid worker, ItemStack cargo, int sourceSlot) {
        var claim = reservations.get(worker.getUUID());
        return worker.getUUID().equals(pickupTransfer) && isAtApproach(worker) && claim != null
                && claim.slot() == sourceSlot && claim.count() == cargo.getCount() && RecordedPlacement.block(cargo) == claim.block();
    }

    public boolean acceptReturn(RuinAndroid worker, ItemStack cargo, int sourceSlot) {
        var id = worker.getUUID();
        var claim = withdrawn.get(id);
        if (!id.equals(returnTransfer) || !returning.contains(id) || !isAtApproach(worker)
                || claim == null || claim.slot() != sourceSlot || claim.count() != cargo.getCount()
                || !(emptyWaterBuckets.contains(id) ? cargo.is(Items.BUCKET) && cargo.getComponentsPatch().isEmpty()
                        && claim.block() == net.minecraft.world.level.block.Blocks.WATER && claim.count() == 1
                        : RecordedPlacement.block(cargo) == claim.block())
                || !ItemStack.matches(worker.constructionCargo(), cargo)) return false;
        int capacity = 0;
        for (int i = 1; i < SLOTS; i++) capacity += room(i, cargo);
        if (capacity < cargo.getCount()) return false; // Do not partially remove the worker's only physical copy.
        var rest = cargo.copy();
        storeReturned(sourceSlot, rest);
        for (int i = 1; i < SLOTS && !rest.isEmpty(); i++) if (i != sourceSlot) storeReturned(i, rest);
        setChanged();
        return true;
    }

    private int room(int slot, ItemStack item) {
        var current = slots.get(slot);
        if (current.isEmpty()) return item.getMaxStackSize();
        return ItemStack.isSameItemSameComponents(current, item) ? Math.max(0, item.getMaxStackSize() - current.getCount()) : 0;
    }

    private void storeReturned(int slot, ItemStack rest) {
        int count = Math.min(room(slot, rest), rest.getCount());
        if (count <= 0) return;
        if (slots.get(slot).isEmpty()) slots.set(slot, rest.split(count));
        else { slots.get(slot).grow(count); rest.shrink(count); }
    }

    public void cargoOrphaned(RuinAndroid worker) {
        if (hasAuthorizedWorker(worker)) {
            withdrawn.remove(worker.getUUID());
            emptyWaterBuckets.remove(worker.getUUID());
            dryOrders.remove(worker.getUUID());
            if (worker.getUUID().equals(dryJob)) { dryJob = null; dryPaused = false; }
            returning.remove(worker.getUUID());
            reservations.remove(worker.getUUID());
            selected.remove(worker.getUUID());
            setChanged();
        }
    }

    private boolean permitted(ServerLevel server, BlockPos pos, Player actor) {
        return server.isInWorldBounds(pos) && server.getWorldBorder().isWithinBounds(pos)
                && server.isLoaded(pos) && server.mayInteract(actor, pos)
                && !io.github.genichimaruo.singulo.fabric.ShieldTower.locked(server, pos, actor) && protection.allowed(server, pos, actor);
    }

    private static boolean authoredCard(ItemStack card) {
        if (!(card.getItem() instanceof ConstructionBlueprintItem) || card.getCount() != 1) return false;
        var kind = card.get(ConstructionComponents.KIND);
        return ConstructionDesign.KIND.equals(kind) || "recorded".equals(kind) && card.has(ConstructionComponents.RECORD);
    }

    static boolean acceptable(int slot, ItemStack item) {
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
        var taken = slots.get(slot).split(Math.min(count, Math.max(0, slots.get(slot).getCount() - reservedAt(slot))));
        if (slots.get(slot).isEmpty()) slots.set(slot, ItemStack.EMPTY);
        if (!taken.isEmpty()) inventoryChanged(slot);
        return taken;
    }

    private void inventoryChanged(int slot) {
        if (slot == 0) { placedDry.clear(); dryCompleted = false; dryLayer = 0; offset = 0; mode = Mode.BUILD; status = Status.IDLE; }
        setChanged();
    }

    @Nullable Preview preview(Player player, int requestedOffset, Mode request) {
        if (!allowed(player) || parked != null || !authoredCard(slots.getFirst()) || request == Mode.SALVAGE
                || !selected.isEmpty() && (requestedOffset != offset || request != mode)) return null;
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
        modules.save(registries, tag);
        tag.putInt("energy", (int) input.getAmount());
        tag.putInt("crewLimit", crewLimit);
    }

    private static ListTag saveClaims(Map<UUID, Claim> claims) {
        var result = new ListTag();
        claims.forEach((id, claim) -> {
            var entry = new CompoundTag();
            entry.putUUID("worker", id);
            entry.putInt("slot", claim.slot());
            entry.putInt("count", claim.count());
            entry.putString("block", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(claim.block()).toString());
            result.add(entry);
        });
        return result;
    }

    private void loadClaims(ListTag entries, Map<UUID, Claim> claims) {
        for (Tag raw : entries) if (raw instanceof CompoundTag entry && entry.hasUUID("worker")) {
            var id = entry.getUUID("worker");
            int slot = entry.getInt("slot");
            int count = entry.getInt("count");
            var key = net.minecraft.resources.ResourceLocation.tryParse(entry.getString("block"));
            if (!selected.contains(id) || slot <= 0 || slot >= SLOTS || count <= 0 || count > 64 || key == null) continue;
            net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(key)
                    .ifPresent(block -> claims.putIfAbsent(id, new Claim(slot, block, count)));
        }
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
        tag.putUUID("fabric_construction_station_id", custodyId);
        if (parked == null) {
            var orders = new ListTag();
            dryOrders.forEach((id, order) -> {
                var data = new CompoundTag();
                data.putUUID("worker", id);
                data.putLong("target", order.target().asLong());
                data.putLong("stand", order.stand().asLong());
                orders.add(data);
            });
            tag.put("fabric_dry_orders", orders);
            if (dryJob != null) tag.putUUID("fabric_dry_job", dryJob);
            tag.putBoolean("fabric_dry_complete", dryCompleted);
            tag.putBoolean("fabric_dry_paused", dryPaused);
            tag.putBoolean("automatic", automatic);
            tag.putInt("fabric_dry_layer", dryLayer);
            tag.putLongArray("fabric_dry_placed", placedDry.stream().mapToLong(BlockPos::asLong).sorted().toArray());
            tag.putLongArray("fabric_scaffold_floor", scaffoldFloor.stream().mapToLong(BlockPos::asLong).toArray());
            tag.put("fabric_worker_reservations", saveClaims(reservations));
            tag.put("fabric_worker_withdrawals", saveClaims(withdrawn));
            var cancelled = new ListTag();
            for (UUID id : returning) cancelled.add(NbtUtils.createUUID(id));
            tag.put("fabric_worker_returning", cancelled);
            var residues = new ListTag();
            for (UUID id : emptyWaterBuckets) residues.add(NbtUtils.createUUID(id));
            tag.put("fabric_water_residue", residues);
            var ids = new ListTag();
            for (UUID id : selected) ids.add(NbtUtils.createUUID(id));
            tag.put("selected", ids);
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        slots.clear();
        modules.load(registries, tag);
        input.restore(tag.getInt("energy"));
        crewLimit = tag.contains("crewLimit", Tag.TAG_INT) ? Math.clamp(tag.getInt("crewLimit"), 1, 24) : 3;
        boolean samePosition = tag.contains("origin", Tag.TAG_LONG) && tag.getLong("origin") == worldPosition.asLong();
        parked = samePosition && tag.getBoolean("running") && owner != null ? tag.copy() : null;
        if (parked != null) for (String key : new String[]{"id","x","y","z","components","items","modules","energy","owner"}) parked.remove(key);
        for (Tag raw : tag.getCompound("items").getList("Items", Tag.TAG_COMPOUND)) {
            if (!(raw instanceof CompoundTag entry)) continue;
            int slot = entry.getInt("Slot");
            if (slot < 0 || slot >= SLOTS || !slots.get(slot).isEmpty()) continue;
            var item = ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY);
            if (slot == 0 && parked != null && item.getItem() instanceof ConstructionBlueprintItem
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
        reservations.clear();
        withdrawn.clear();
        returning.clear();
        emptyWaterBuckets.clear();
        scaffoldFloor.clear();
        dryOrders.clear();
        placedDry.clear();
        dryJob = null;
        dryCompleted = false;
        dryPaused = false;
        automatic = true;
        dryLayer = 0;
        nextDryScan = 0;
        if (samePosition && tag.hasUUID("fabric_construction_station_id")) custodyId = tag.getUUID("fabric_construction_station_id");
        if (samePosition && parked == null && owner != null && authoredCard(slots.getFirst())) {
            for (Tag id : tag.getList("selected", Tag.TAG_INT_ARRAY)) {
                if (selected.size() >= crewLimit) break;
                if (id instanceof net.minecraft.nbt.IntArrayTag array && array.size() == 4) selected.add(NbtUtils.loadUUID(id));
            }
        }
        if (samePosition && parked == null) {
            for (long position : tag.getLongArray("fabric_scaffold_floor")) scaffoldFloor.add(BlockPos.of(position));
            if (tag.hasUUID("fabric_dry_job") && selected.contains(tag.getUUID("fabric_dry_job"))) dryJob = tag.getUUID("fabric_dry_job");
            dryCompleted = tag.getBoolean("fabric_dry_complete");
            dryPaused = dryJob != null && tag.getBoolean("fabric_dry_paused");
            automatic = !tag.contains("automatic") || tag.getBoolean("automatic");
            dryLayer = Math.max(0, tag.getInt("fabric_dry_layer"));
            loadClaims(tag.getList("fabric_worker_withdrawals", Tag.TAG_COMPOUND), withdrawn);
            loadClaims(tag.getList("fabric_worker_reservations", Tag.TAG_COMPOUND), reservations);
            reservations.keySet().removeAll(withdrawn.keySet());
            for (Tag raw : tag.getList("fabric_dry_orders", Tag.TAG_COMPOUND)) {
                if (raw instanceof CompoundTag order && order.hasUUID("worker")) {
                    UUID id = order.getUUID("worker");
                    if (selected.contains(id) && withdrawn.containsKey(id) && order.contains("target", Tag.TAG_LONG)
                            && order.contains("stand", Tag.TAG_LONG)) dryOrders.putIfAbsent(id,
                            new DryOrder(BlockPos.of(order.getLong("target")), BlockPos.of(order.getLong("stand"))));
                }
            }
            for (long encoded : tag.getLongArray("fabric_dry_placed")) placedDry.add(BlockPos.of(encoded));
            for (Tag raw : tag.getList("fabric_water_residue", Tag.TAG_INT_ARRAY)) {
                if (raw instanceof net.minecraft.nbt.IntArrayTag array && array.size() == 4) {
                    UUID id = NbtUtils.loadUUID(raw);
                    var claim = withdrawn.get(id);
                    if (selected.contains(id) && claim != null && claim.block() == net.minecraft.world.level.block.Blocks.WATER
                            && claim.count() == 1) { emptyWaterBuckets.add(id); returning.add(id); }
                }
            }
            for (Tag raw : tag.getList("fabric_worker_returning", Tag.TAG_INT_ARRAY)) {
                if (raw instanceof net.minecraft.nbt.IntArrayTag array && array.size() == 4) {
                    UUID id = NbtUtils.loadUUID(raw);
                    if (withdrawn.containsKey(id)) returning.add(id);
                }
            }
        }
        status = parked == null ? Status.IDLE : Status.PAUSED;
    }

    private final class Input extends SimpleEnergyStorage {
        Input() { super(CAPACITY, RECEIVE, 0); }
        @Override protected void onFinalCommit() { setChanged(); }
        void reserveWork(net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext tx) {
            updateSnapshots(tx);
            amount -= COST;
        }
        void paySiteCharge(int paid) {
            amount -= paid;
            setChanged();
        }
        void restore(int saved) { amount = Math.clamp(saved, 0, CAPACITY); }
    }
}
