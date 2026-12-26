package io.github.genichimaruo.singulo.construction;

import com.google.common.collect.Iterators;
import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.drone.ConstructionAirlift;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.RangedWrapper;

/** 設計図、施工予約、受取口と昇降路を共有する。各設置先は護衛が選び、現物は ConstructionMaterials が管理。 */
public class ConstructionStationBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements MenuProvider, MachineReport.Source, ScaffoldOwner {
    public static final int CAPACITY = 1_000_000, SLOTS = 19, COST = 200;
    public static final int MIN_CREW = 1, MAX_CREW = 24, DEFAULT_CREW = 4;
    private static final int LEGACY_CREW = 3;
    public enum Status { IDLE, WAITING, MISSING, BUILDING, BLOCKED, POWER, UNLOADED, RETURNING, PROTECTED,
        FINISHED, READY, PAUSED, CLEARING, FULL, NEEDS_DIG, NEEDS_CLEAR, MANUAL;
        public Component text() {
            return Component.translatable("gui.singulo.construction." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }
    public enum Action { PICKUP, PLACE, RETURN, WAIT, RISE, CLEAR }
    public enum Mode { BUILD, REPAIR, SALVAGE }
    private Mode mode = Mode.BUILD;
    @Nullable private Set<BlockPos> salvagePreview;
    @Nullable public Set<BlockPos> salvagePreview() { return salvagePreview; }
    private int removalTotal;
    private List<ConstructionRoster.Material> report = List.of();
    private long measuredFrom;
    private int operations;

    List<ConstructionRoster.Material> materialReport() { return report; }
    Action action(UUID worker) {
        var step = steps.get(worker);
        return step == null ? Action.WAIT : step.action();
    }

    /** 直近の着工・再開から実際に完了した作業で見積もる。待機中や未計測時は時間を表示しない。 */
    private int remainingSeconds() {
        if (!running || operations == 0 || plan == null || status != Status.BUILDING && status != Status.CLEARING) return -1;
        int remaining = clearance.size() + (mode == Mode.SALVAGE ? 0 : Math.max(0, plan.total - done));
        return (int) Math.ceil(Math.max(1, level.getGameTime() - measuredFrom) / 20.0 * remaining / operations);
    }
    public record Instruction(Action action, BlockPos stand, BlockPos target) {}
    private enum ReturnRoute { PENDING, RAISING, ROOF, DIRECT }

    private final SinguloEnergyStorage energy = new SinguloEnergyStorage(this, CAPACITY, 32_000, 0);
    private final ConstructionClearance clearance = new ConstructionClearance();
    private final ClearanceDeck clearanceDeck = new ClearanceDeck();
    private boolean demolishing, previewClearance, previewExcavation, previewApproach;
    private boolean clearanceDisabled;
    private final io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler inventory = new io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler(SLOTS) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            if (slot == 0) return !active() && stack.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get())
                    && !ConstructionBlueprintItem.isBlank(stack);
            // 持ち運び用データや収納入りブロックを建材にしない。
            return stack.getComponentsPatch().isEmpty() && (stack.getItem() instanceof BlockItem
                    || stack.is(net.minecraft.world.item.Items.BUCKET) || RecordedPlacement.block(stack) != null);
        }

        @Override
        protected void onContentsChanged(int slot) {
            if (slot == 0 && !active()) {
                clearance.reset();
                clearanceDisabled = !ConstructionSettings.clearByDefault();
                mode = Mode.BUILD;
                removalTotal = 0;
                report = List.of();
                done = 0;
                restoreFinishedProgress = false;
                missing.clear();
                problem = null;
                status = Status.IDLE;
                layer = height = offset = 0;
                plan = null;
                refreshStorage = 0;
            }
            if (slot > 0 && !fullOutputs.isEmpty()) {
                // 本体の変化は次の tick で確認できる。隣接収納だけの変化は定期確認で拾う。
                nextOutputCheck = 0;
                reschedule = true;
            }
            setChanged();
        }
    };
    private final IItemHandler input = new RangedWrapper(inventory, 1, SLOTS) {
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
    };
    private final StationModules modules = new StationModules(false, this::setChanged);
    private UUID owner;
    private ConstructionPlan plan;
    @Nullable private AABB syncedBounds;
    private int layer, height, done, offset;
    private boolean restoreFinishedProgress;
    private ConstructionZones zones;
    private boolean reschedule;
    private boolean running, canceling, transitioning, pausing, paused, dismantling;
    private ReturnRoute returnRoute = ReturnRoute.PENDING;
    private boolean automatic = true;
    // 保存するのは個別設定。サーバー上限を一時的に下げても、選択済みの名前や元の台数は失わない。
    private int crewLimit = ConstructionSettings.defaultCrew();
    private final LinkedHashSet<UUID> selected = new LinkedHashSet<>();
    private Status status = Status.IDLE;
    private BlockPos problem;
    private final Map<Block, Integer> missing = new LinkedHashMap<>();
    private Map<Block, Integer> adjacent = Map.of();
    private long refreshStorage;
    private final Set<BlockPos> floor = new LinkedHashSet<>();
    private Iterator<BlockPos> ground;
    private Iterator<BlockPos> paving;
    private int scaffoldsLeft;
    private final Set<UUID> crew = new LinkedHashSet<>();
    private final Map<UUID, Instruction> steps = new HashMap<>();
    private int workRevision;
    private final Set<UUID> needSupply = new HashSet<>();
    private final Map<UUID, Long> lastActive = new HashMap<>();
    private final Map<UUID, Long> nextPickup = new HashMap<>();
    private record Failure(Status reason, long until) {}
    private final Map<BlockPos, Failure> failures = new LinkedHashMap<>();
    // 同じ回収品で別の座標や別の護衛が採掘をやり直さないよう、空き待ちは品目ごとに共有する。
    private final Map<Block, BlockPos> fullOutputs = new LinkedHashMap<>();
    private long nextOutputCheck;
    private final ConstructionMaterials materials = new ConstructionMaterials(inventory);
    private final Map<Block, Integer> pickup = new LinkedHashMap<>();
    private final Set<UUID> queue = new LinkedHashSet<>();
    private final Map<UUID, BlockPos> parking = new HashMap<>();
    private final List<BlockPos> later = new ArrayList<>();
    private Map<Block, Integer> stock = Map.of();
    private long nextSurvey;
    private final Set<UUID> home = new HashSet<>();
    private final Set<UUID> restoring = new HashSet<>();
    private long reconcileUntil;
    private final ConstructionAirlift airlift = new ConstructionAirlift();
    private final ConstructionFreight flightCargo = new ConstructionFreight();
    private final List<BlockPos> freight = new ArrayList<>();
    private boolean supplied;
    private long retry, nextRecruit;
    private long lastVisual = -1;

    public ConstructionStationBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.CONSTRUCTION_STATION.get(), pos, state);
    }

    public void setOwner(UUID id) { owner = id; refreshStorage = 0; setChanged(); }
    public ItemStackHandler inventory() { return inventory; }
    public StationModules modules() { return modules; }
    public IItemHandler input() { return input; }
    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems() {
        return new io.github.genichimaruo.singulo.compat.ItemTransferView(inventory, SLOTS - 1, slot -> slot + 1,
                (slot, resource) -> true, (slot, resource) -> false);
    }
    public SinguloEnergyStorage energy() { return energy; }
    public int layer() { return layer; }
    public int height() { return height; }
    public int offset() { return offset; }

    public boolean clearanceEnabled() { return level != null && level.isClientSide() ? previewClearance : clearance.enabled(); }
    public boolean excavating() { return level != null && level.isClientSide() ? previewExcavation : clearance.excavating(); }
    public boolean openingApproach() {
        if (level != null && level.isClientSide()) return previewApproach;
        return plan != null && clearance.excavating()
                && (clearance.expected(plan.approach) != null || clearance.expected(plan.approach.above()) != null);
    }
    public boolean demolishing() { return demolishing; }
    public Mode mode() { return mode; }

    public boolean selectMode(Mode next) {
        if (running || !(level instanceof ServerLevel server) || !prepare() || !plan.loaded(server)
                || !server.isInWorldBounds(plan.low) || !server.isInWorldBounds(plan.high)) return false;
        restoreFinishedProgress = false;
        clearance.reset();
        mode = next;
        clearanceDisabled = !ConstructionSettings.clearByDefault();
        lastVisual = -1;
        if (mode == Mode.SALVAGE) clearance.selectSalvage(server, plan);
        if (mode == Mode.BUILD && !clearanceDisabled) clearance.select(server, plan, false);
        removalTotal = clearance.size();
        refreshStorage = 0;
        layer = 0;
        stock(server);
        checkAccess(server);
        syncVisual(server);
        setChanged();
        return true;
    }

    public boolean toggleClearance() { return selectClearance(false); }
    public boolean toggleExcavation() { return selectClearance(true); }

    private boolean selectClearance(boolean excavate) {
        if (mode != Mode.BUILD || !(level instanceof ServerLevel server) || running || status == Status.FINISHED || !preview()) return false;
        if (clearance.enabled() && (!excavate || clearance.excavating())) clearance.reset();
        else {
            if (!plan.loaded(server) || excavate && (!LoadedChunks.at(server, plan.shaft) || !LoadedChunks.at(server, plan.approach))
                    || !server.isInWorldBounds(plan.low)
                    || !server.isInWorldBounds(excavate ? plan.high.above(2) : plan.high)) return false;
            clearance.select(server, plan, excavate);
        }
        clearanceDisabled = !clearance.enabled();
        checkAccess(server);
        setChanged();
        syncVisual(server);
        return true;
    }

    public Set<BlockPos> clearingTargets() {
        return clearance.positions();
    }

    @Nullable
    public BlockPos entranceTarget() {
        return demolishing ? clearance.entrance() : null;
    }

    /** 足場が切り替わるまでは次の段を予約させない。 */
    public int clearanceFeet() { return demolishing ? clearanceDeck.feet() : Integer.MAX_VALUE; }

    public boolean shift(int delta) {
        if (!(level instanceof ServerLevel server) || running || status == Status.FINISHED
                || (delta != -1 && delta != 1) || !prepare()) return false;
        int target = offset + delta;
        if (target < plan.minOffset || target > plan.maxOffset) return false;
        offset = target;
        refreshPlan(server);
        return true;
    }

    boolean transformBlueprint(ItemStack changed) {
        if (!(level instanceof ServerLevel server) || running || status == Status.FINISHED || !prepare()
                || !changed.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) || changed.getCount() != 1
                || ConstructionBlueprintItem.isBlank(changed)) return false;
        int previous = offset;
        Mode previousMode = mode;
        inventory.setStackInSlot(0, changed);
        offset = previous;
        mode = previousMode;
        refreshPlan(server);
        return true;
    }

    private void refreshPlan(ServerLevel server) {
        // 修復では位置・向きを変えても撤去を有効にしない。解体の承認は元の予定地だけ。
        if (mode == Mode.SALVAGE) mode = Mode.BUILD;
        removalTotal = 0;
        clearance.reset();
        clearanceDisabled = !ConstructionSettings.clearByDefault();
        plan = null;
        status = Status.READY;
        boolean ready = preview();
        done = layer = 0;
        missing.clear();
        problem = null;
        refreshStorage = 0;
        if (!ready) status = Status.IDLE;
        else {
            if (plan.loaded(server)) stock(server);
            checkAccess(server);
        }
        setChanged();
        syncVisual(server);
    }
    public boolean supplied() {
        return supplied || layer > 0 && steps.values().stream().anyMatch(s -> s.action == Action.PICKUP && s.stand.equals(landing()));
    }
    public boolean active() { return running; }
    public Status status() { return status; }
    private Direction back() { return getBlockState().getValue(ConstructionStationBlock.FACING).getOpposite(); }
    public BlockPos shaft() { return worldPosition.relative(back().getClockWise()); }
    public boolean raisingForReturn() { return returnRoute == ReturnRoute.RAISING; }
    private int walkLayer() { return returnRoute == ReturnRoute.ROOF ? layer + 1 : layer; }
    public BlockPos landing() { return shaft().relative(back()).above(walkLayer()); }
    /** 施工予約の可否にかかわらず、停電・段替え・退避中にも同じ外周を使う。 */
    @Nullable
    public AABB workBounds() { return plan == null ? syncedBounds : plan.bounds; }
    @Override
    public boolean ownsFloor(BlockPos pos) { return running && floor.contains(pos); }

    boolean allowed(Player p) {
        return p.isAlive() && !p.isSpectator() && p.getUUID().equals(owner) && p.level() instanceof ServerLevel server
                && server.mayInteract(p, worldPosition) && !ShieldTowerBlockEntity.locked(server, worldPosition, p);
    }

    boolean locked(int slot) {
        return slot == 0 && running;
    }

    public boolean automatic() { return automatic; }
    public int crewLimit() { return Math.min(crewLimit, ConstructionSettings.maxCrew()); }
    public boolean poweredForWork() {
        return energy.getEnergyStored() >= (demolishing ? removeFe() : ConstructionSettings.placeFe());
    }
    private int removeFe() { return Math.min(CAPACITY, modules.miningFe(ConstructionSettings.removeFe())); }

    /** 配属後に募集範囲を狭めても目的地まで探索する。実際の移動は区間ごとに行う。 */
    public boolean canWalkTo(RuinAndroid worker, BlockPos destination) {
        // 3引数の createPath は樽・階段などの上面を自動補正しない。実際に歩く高さに合わせる。
        double surface = ConstructionPlan.standHeight(worker.level(), destination);
        var goal = Double.isFinite(surface) ? destination.atY((int) Math.ceil(surface)) : destination;
        var here = worker.blockPosition();
        if (here.equals(goal)) return true;
        int distance = Math.clamp(here.distManhattan(goal) + 8, 26, 2 * ConstructionSettings.MAX_RANGE + 2);
        var path = worker.getNavigation().createPath(goal, 0, distance);
        return path != null && path.canReach();
    }
    public boolean paused() { return paused; }
    public List<UUID> selected() { return List.copyOf(selected); }

    public List<RuinAndroid> candidates() {
        if (!(level instanceof ServerLevel server) || owner == null) return List.of();
        var nearby = server.getEntitiesOfClass(RuinAndroid.class, new AABB(worldPosition).inflate(ConstructionSettings.recruitRange()),
                a -> a.canBuild(owner) && !crew.contains(a.getUUID()));
        if (crew.isEmpty()) return nearby;
        // 募集範囲を広げず、大型機械の奥で作業している担当者も一覧に残す。
        var workers = new ArrayList<>(nearby);
        for (var id : crew) {
            if (server.getEntity(id) instanceof RuinAndroid a && a.isAlive() && owner.equals(a.owner())
                    && worldPosition.equals(a.constructionStation())) workers.add(a);
        }
        return workers;
    }

    /** 配属済みの護衛や運搬中の資材を切り離さない。手動選択時は先に名前を外す。 */
    public boolean changeCrewLimit(int delta) {
        if (running && !paused || delta != -1 && delta != 1) return false;
        int next = crewLimit() + delta;
        if (next < MIN_CREW || next > ConstructionSettings.maxCrew() || !automatic && selected.size() > next) return false;
        crewLimit = next;
        // 自動に切り替える前の候補が残っている場合、選択順に上限まで覚えておく。
        while (selected.size() > crewLimit) selected.removeLast();
        setChanged();
        return true;
    }

    public boolean setAutomatic(boolean value) {
        if (running && !paused) return false;
        automatic = value;
        setChanged();
        return true;
    }

    public boolean toggleWorker(UUID id) {
        if (automatic || running && !paused) return false;
        if (!selected.remove(id)) {
            if (selected.size() >= crewLimit() || candidates().stream().noneMatch(a -> a.getUUID().equals(id))) return false;
            selected.add(id);
        }
        setChanged();
        return true;
    }

    private boolean prepare() {
        ItemStack card = inventory.getStackInSlot(0);
        if (owner == null || !card.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) || ConstructionBlueprintItem.isBlank(card)) return false;
        if (plan == null) {
            plan = new ConstructionPlan(worldPosition, back(), card, offset);
            offset = plan.offset;
            zones = null;
            height = plan.layers.size();
            layer = Math.clamp(layer, 0, height - 1);
            reconcileUntil = level.getGameTime() + 40;
        }
        return true;
    }

    /** 新しい予定地では建物内だけを一度選択。明示した解除と着工済みの撤去範囲を維持する。 */
    boolean preview() {
        if (!prepare()) return false;
        if (!running && mode == Mode.BUILD && status != Status.FINISHED && !clearanceDisabled && !clearance.enabled()
                && level instanceof ServerLevel server && plan.loaded(server)
                && server.isInWorldBounds(plan.low) && server.isInWorldBounds(plan.high)) {
            clearance.select(server, plan, false);
            setChanged();
        }
        return true;
    }

    public boolean start() {
        if (!(level instanceof ServerLevel server) || running || !preview() || !automatic && selected.isEmpty()) return false;
        if (mode == Mode.BUILD && !clearanceDisabled && !clearance.enabled() && status != Status.FINISHED) return false;
        if (clearance.enabled()) {
            if (!plan.loaded(server) || !LoadedChunks.at(server, plan.shaft) || openingApproach() && !LoadedChunks.at(server, plan.approach)) return false;
            clearance.discardChanged(server, plan);
            // 投影後に別の制御装置が接続されていないか、配属や足場の設置に先立って再確認する。
            for (var pos : clearance.positions()) {
                var state = server.getBlockState(pos);
                if (ConstructionRemoval.track(state) && !ConstructionRemoval.eligible(server, pos, state)) {
                    problem = pos;
                    status = Status.BLOCKED;
                    return false;
                }
            }
        }
        if (!checkAccess(server)) return false;
        removalTotal = clearance.size();
        layer = 0;
        returnRoute = ReturnRoute.PENDING;
        ground = null;
        demolishing = clearance.size() > 0;
        clearanceDeck.reset();
        running = true;
        return startWork(server);
    }

    /** 撤去範囲を勝手に広げない。手前が埋まっている時は着工前に掘削を選び直せるようにする。 */
    private boolean checkAccess(ServerLevel server) {
        status = Status.READY;
        problem = null;
        if (!plan.loaded(server) || !LoadedChunks.at(server, plan.shaft)) return plan.total > 0;
        // 投影後に蓄電・搬入された機械は、既にリングや塔の一部が外れていても保護する。
        problem = clearance.blockedTower(server);
        if (problem != null) {
            status = LoadedChunks.at(server, problem) ? Status.BLOCKED : Status.UNLOADED;
            return false;
        }
        if (mode == Mode.SALVAGE) {
            if (clearance.size() == 0) {
                status = Status.FINISHED;
                return false;
            }
            return true;
        }
        if (!ringAccess(server)) return false;
        if (mode == Mode.REPAIR) {
            boolean gaps = false;
            for (var row : plan.layers) for (var p : row) {
                if (plan.available(server, p)) gaps = true;
                else if (problem == null && !plan.matches(server, p)) problem = p;
            }
            if (!gaps) {
                if (problem == null) problem = plan.nextManual(server);
                if (problem == null && !ringFormed(server)) problem = plan.controller;
                status = problem == null ? Status.FINISHED : plan.manual(problem) ? Status.MANUAL : Status.BLOCKED;
                return false;
            }
            problem = null;
        }
        // 自動で置く物が残っていなければ、手作業のために整地や配属を始めない。
        if (plan.hasManual() && (plan.total == 0 || plan.layers.stream().flatMap(List::stream).allMatch(p -> plan.matches(server, p)))) {
            problem = plan.nextManual(server);
            status = problem == null ? Status.FINISHED : Status.MANUAL;
            return false;
        }
        var entry = plan.shaft.relative(plan.back);
        var access = new ArrayList<BlockPos>();
        if (plan.needsApproach(server)) {
            access.add(plan.approach);
            access.add(plan.approach.above());
        }
        for (int y = 0; y <= height; y++) access.add(plan.shaft.above(y));
        access.add(entry);
        if (server.isEmptyBlock(entry) && plan.sealedLanding(server)) access.add(entry.above());
        // 昇降路の頭上は外周を掘る必要がある。通常整地では建物上の低い天井を残し、従来の帰路を使える。
        if (!clearance.excavating()) {
            var head = plan.shaft.above(height + 1);
            var overhead = clearance.enabled() ? List.of(head) : List.of(head, entry.above(height), entry.above(height + 1));
            for (var p : overhead) {
                if (!server.isEmptyBlock(p) && ConstructionRemoval.eligible(server, p, server.getBlockState(p))) access.add(p);
            }
        }
        for (var p : access) {
            if (server.isEmptyBlock(p)) continue;
            if (excavating() && clearance.positions().contains(p)) continue;
            // 既設の1段に登って作業できるときは通路を削る必要がない。
            if (p.equals(entry) && Double.isFinite(ConstructionPlan.standHeight(server, entry))) continue;
            if (clearance.size() == 0 && plan.layers.stream().flatMap(List::stream).allMatch(q -> plan.matches(server, q))) {
                return true;
            }
            problem = p;
            status = !excavating() && ConstructionRemoval.eligible(server, p, server.getBlockState(p))
                    ? Status.NEEDS_DIG : Status.BLOCKED;
            return false;
        }
        if (openingApproach() && !plan.canOpenApproach(server)) {
            problem = plan.approach;
            status = Status.BLOCKED;
            return false;
        }
        if (!acceleratorAccess(server)) return false;
        if (clearance.enabled() || mode == Mode.REPAIR) return true;
        // 今の段に置ける空きマスがあれば、別の障害物で全員を止めない。
        for (var row : plan.layers) {
            BlockPos obstacle = null;
            for (var p : row) {
                if (plan.available(server, p)) return true;
                if (!plan.matches(server, p)) obstacle = p;
            }
            if (obstacle == null) continue;
            if (!ConstructionRemoval.eligible(server, obstacle, server.getBlockState(obstacle))) return true;
            problem = obstacle;
            status = Status.NEEDS_CLEAR;
            return false;
        }
        return true;
    }

    /** 最後の管を置く前でも、予定の輪の内外に余計な制御装置や分岐があれば着工しない。 */
    private boolean ringAccess(ServerLevel server) {
        if (plan.kind != Blueprints.Kind.PARTICLE_ACCELERATOR) return true;
        for (var tube : plan.parts(0)) {
            if (tube.equals(plan.controller)) continue;
            for (var side : Direction.Plane.HORIZONTAL) {
                var neighbor = tube.relative(side);
                if (plan.part(neighbor) != null || clearance.positions().contains(neighbor)
                        || !ConstructionRemoval.accelerator(server.getBlockState(neighbor))) continue;
                problem = neighbor;
                status = Status.BLOCKED;
                return false;
            }
        }
        return true;
    }

    private boolean ringFormed(ServerLevel server) {
        if (plan.kind != Blueprints.Kind.PARTICLE_ACCELERATOR) return true;
        var ring = Structures.inspectRing(server, plan.controller, false);
        return ring != null && ring.direction() == plan.machineBack && ring.side() == plan.size;
    }

    /** 設置先だけでなく設計上の空間に残る加速器も見落とさない。手動の修復・解体は対象外。 */
    private boolean acceleratorAccess(ServerLevel server) {
        if (mode != Mode.BUILD) return true;
        for (var pos : excavating() ? plan.excavationVolume() : plan.volume()) {
            var state = server.getBlockState(pos);
            if (!ConstructionRemoval.accelerator(state) || clearance.positions().contains(pos)
                    || plan.part(pos) != null && plan.matches(server, pos)) continue;
            problem = pos.immutable();
            status = !plan.manual(pos) && ConstructionRemoval.eligible(server, pos, state)
                    ? Status.NEEDS_CLEAR : Status.BLOCKED;
            return false;
        }
        return true;
    }

    public boolean resume() {
        if (!(level instanceof ServerLevel server) || !paused || !prepare() || !automatic && selected.isEmpty()) return false;
        paused = false;
        return startWork(server);
    }

    private boolean startWork(ServerLevel server) {
        restoreFinishedProgress = false;
        zones = null;
        measuredFrom = server.getGameTime();
        operations = 0;
        status = Status.WAITING;
        reschedule = true;
        problem = null;
        retry = nextRecruit = refreshStorage = nextSurvey = 0;
        syncVisual(server);
        setChanged();
        return true;
    }

    public boolean pause() {
        if (!(level instanceof ServerLevel server) || !running || paused || pausing || canceling) return false;
        pausing = true;
        beginReturn(server);
        return true;
    }

    /** 中止時にも帰りの床は全員が退避するまで残す。 */
    public void cancel() {
        if (!running || canceling || dismantling || !(level instanceof ServerLevel server)) return;
        canceling = true;
        paused = pausing = false;
        beginReturn(server);
    }

    private void beginReturn(ServerLevel server) {
        transitioning = true;
        retry = 0;
        reschedule = true;
        steps.clear();
        needSupply.clear();
        nextPickup.clear();
        failures.clear();
        fullOutputs.clear();
        pickup.clear();
        queue.clear();
        home.clear();
        // 一時停止でも現物は返す。既に支払った運賃だけは同じ階で再利用する。
        releaseFlight(server, pausing && supplied);
        status = pausing || canceling || layer + 1 == height || done == plan.total ? Status.RETURNING : Status.BUILDING;
        // 帰路の有無と建材の精算は別。段替えだけは次の段でも同じ荷を使う。
        if (canceling || pausing) {
            for (var id : List.copyOf(crew)) {
                if (server.getEntity(id) instanceof RuinAndroid worker) recoverCargo(worker);
            }
        }
        setChanged();
    }

    private ConstructionStorage storage(ServerLevel server) {
        return new ConstructionStorage(server, worldPosition, owner);
    }

    public void recoverCargo(RuinAndroid worker) {
        recoverCargo(worker, false);
    }

    /** 担当解除後は積み直さない。後から読み込まれた護衛の現物も、同じ所有者の本体で引き取る。 */
    public void recoverCargo(RuinAndroid worker, boolean releasing) {
        if (level instanceof ServerLevel server && worldPosition.equals(worker.constructionStation())
                && owner != null && owner.equals(worker.owner()) && (releasing || crew.contains(worker.getUUID()))) {
            materials.giveBack(worker, storage(server), dismantling,
                    () -> !canceling && !releasing && !dismantling && !isRemoved() && running && crew.contains(worker.getUUID()));
            refreshStorage = nextSurvey = 0;
            setChanged();
        }
    }

    private void releaseCrew(ServerLevel server) {
        for (UUID id : List.copyOf(crew)) {
            if (server.getEntity(id) instanceof RuinAndroid a && worldPosition.equals(a.constructionStation())) a.clearConstruction();
            materials.forget(id);
        }
        crew.clear();
        lastActive.clear();
        nextPickup.clear();
        needSupply.clear();
        failures.clear();
        fullOutputs.clear();
        steps.clear();
        queue.clear();
        pickup.clear();
        parking.clear();
        nextSurvey = 0;
        home.clear();
        restoring.clear();
    }

    void dismantle(ServerLevel server) {
        // ブロックのドロップには既に中身が記録されている。撤去中は新たに枠に戻さない。
        dismantling = true;
        releaseCrew(server);
        releaseFlight(server, false);
        removeOldFloor(server, Integer.MIN_VALUE);
        dismantling = false;
        running = false;
    }

    private void finish(ServerLevel server) {
        dismantle(server);
        clearance.reset();
        demolishing = false;
        clearanceDeck.reset();
        problem = canceling || plan == null || mode == Mode.SALVAGE ? null : plan.nextManual(server);
        status = canceling ? Status.READY : problem == null ? Status.FINISHED : Status.MANUAL;
        if (!canceling && mode == Mode.REPAIR) checkAccess(server);
        if (canceling) mode = Mode.BUILD;
        canceling = transitioning = pausing = paused = false;
        returnRoute = ReturnRoute.PENDING;
        ground = null;
        paving = null;
        missing.clear();
        setChanged();
    }

    private void syncVisual(ServerLevel server) {
        long key = (running ? 1 : 0) + (supplied() ? 2 : 0) + layer * 4L + height * 256L
                + (clearance.enabled() ? 1L << 15 : 0) + (clearance.excavating() ? 1L << 16 : 0)
                + (openingApproach() ? 1L << 17 : 0) + (returnRoute == ReturnRoute.ROOF ? 1L << 18 : 0) + ((long) offset << 19);
        if (!running && mode == Mode.SALVAGE) key ^= (1L + clearance.size()) << 35;
        if (key == lastVisual) return;
        lastVisual = key;
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** 帰還中も含め、担当している間は無線で充電する。 */
    private void chargeCrew(ServerLevel server) {
        if (!running || paused || crew.isEmpty() || !modules.wireless()) return;
        var workers = new ArrayList<RuinAndroid>();
        for (UUID id : crew) if (server.getEntity(id) instanceof RuinAndroid a && a.isAlive()) workers.add(a);
        modules.charge(workers, energy, Math.max(removeFe(), ConstructionSettings.placeFe()));
    }

    void tick(ServerLevel server) {
        if (server.getGameTime() % StationModules.CHARGE_INTERVAL == 0) chargeCrew(server);
        if (!reschedule && server.getGameTime() % 5 != 0) return;
        reschedule = false;
        if (!preview()) {
            restoreFinishedProgress = false;
            if (running) dismantle(server);
        } else if (!running || paused) {
            if (restoreFinishedProgress && status == Status.FINISHED && plan.loaded(server)) {
                // A completed save can also describe a site that was later modified or salvaged.
                done = (int) plan.layers.stream().flatMap(List::stream).filter(p -> plan.matches(server, p)).count();
                restoreFinishedProgress = false;
            }
            if (status != Status.FINISHED && (status == Status.IDLE || server.getGameTime() % 20 == 0)) {
                status = paused ? Status.PAUSED : Status.READY;
                if (plan.loaded(server) && (!excavating() || LoadedChunks.at(server, plan.shaft))
                        && (!openingApproach() || LoadedChunks.at(server, plan.approach))) {
                    if (clearance.size() > 0 && clearance.discardChanged(server, plan)) setChanged();
                    stock(server);
                    if (!running) checkAccess(server);
                }
            }
        } else {
            if (measuredFrom == 0) measuredFrom = server.getGameTime();
            advance(server);
        }
        syncVisual(server);
    }

    /** 不足数は建設済み・手持ち・隣接倉庫・本体を合わせて計算。出庫時は改めて現物を確認する。 */
    private void stock(ServerLevel server) {
        later.clear();
        missing.clear();
        done = 0;
        if (mode == Mode.SALVAGE) {
            done = Math.max(0, removalTotal - clearance.size());
            report = List.of();
            nextSurvey = server.getGameTime() + 20;
            return;
        }
        var required = new LinkedHashMap<Block, Integer>();
        var installed = new HashMap<Block, Integer>();
        for (var row : plan.layers) {
            for (var p : row) {
                var state = plan.part(p);
                var block = RecordedPlacement.material(state);
                int quantity = RecordedPlacement.cost(state);
                required.merge(block, quantity, Integer::sum);
                boolean logged = RecordedWater.logged(state);
                if (logged) required.merge(Blocks.WATER, 1, Integer::sum);
                if (plan.matches(server, p)) {
                    installed.merge(block, quantity, Integer::sum);
                    if (logged) installed.merge(Blocks.WATER, 1, Integer::sum);
                    done++;
                } else if (mode != Mode.REPAIR || plan.available(server, p)) {
                    if (logged && plan.partial(server, p)) installed.merge(block, quantity, Integer::sum);
                    else missing.merge(block, quantity, Integer::sum);
                    if (logged) {
                        if (plan.buildingInWater(server, p) && server.getFluidState(p).isSource()) {
                            installed.merge(Blocks.WATER, 1, Integer::sum);
                        } else missing.merge(Blocks.WATER, 1, Integer::sum);
                    }
                    // 囲いを確認する前に上階の溶岩で最後の空き枠を使わない。
                    if (p.getY() > worldPosition.getY() + layer && block != Blocks.LAVA) later.add(p);
                }
            }
        }
        // QIO の種類一覧を毎回走査しない。実際の出庫では窓口・権限・予約をその都度照合する。
        if (server.getGameTime() >= refreshStorage) {
            adjacent = storage(server).counts(required.keySet());
            refreshStorage = server.getGameTime() + 20;
        }
        var available = new HashMap<>(adjacent);
        materials.addLocal(available);
        flightCargo.countInto(available);
        var totals = new HashMap<>(available);
        for (var id : crew) {
            if (server.getEntity(id) instanceof RuinAndroid a) {
                for (var stack : a.constructionCargo()) ConstructionMaterials.count(totals, stack);
            }
        }
        missing.replaceAll((block, count) -> count - totals.getOrDefault(block, 0));
        missing.values().removeIf(n -> n <= 0);
        var rows = new ArrayList<ConstructionRoster.Material>(required.size());
        required.forEach((block, count) -> rows.add(new ConstructionRoster.Material(
                BuiltInRegistries.ITEM.getId(RecordedPlacement.stack(block).getItem()), count, totals.getOrDefault(block, 0),
                missing.getOrDefault(block, 0), installed.getOrDefault(block, 0))));
        rows.sort(java.util.Comparator.comparingInt(ConstructionRoster.Material::missing).reversed()
                .thenComparingInt(ConstructionRoster.Material::item));
        report = List.copyOf(rows);
        stock = available;
        nextSurvey = server.getGameTime() + 20;
    }

    private void advance(ServerLevel server) {
        scaffoldsLeft = ConstructionSettings.scaffoldsPerTick();
        if (!server.isInWorldBounds(plan.low) || !server.isInWorldBounds(plan.high.above())
                || !server.getWorldBorder().isWithinBounds(plan.low) || !server.getWorldBorder().isWithinBounds(plan.high)) {
            if (canceling && floor.isEmpty()) finish(server);
            else blocked(plan.high, Status.BLOCKED);
            return;
        }
        if (!plan.loaded(server) || !LoadedChunks.at(server, shaft()) || openingApproach() && !LoadedChunks.at(server, plan.approach)) {
            status = Status.UNLOADED;
            airlift.cancel(server);
            return;
        }
        prune(server);
        if (transitioning) {
            // 読み込み直後は建設済みの数も復元してから、段替えと帰還を判定する。
            if (nextSurvey == 0 && !pausing && !canceling) stock(server);
            transition(server);
            return;
        }
        if (server.getGameTime() < retry) return;
        problem = null;
        // 連続設置では現在の段だけを調べる。全段と外部収納は受取・段替え時と毎秒の再確認に限る。
        if (server.getGameTime() >= nextSurvey) {
            stock(server);
            // 以前の版で対象外とされたまま保存された工事にも、勝手に撤去対象を足さない。
            if (!demolishing && !acceleratorAccess(server)) {
                steps.clear();
                pickup.clear();
                retry = nextSurvey;
                return;
            }
            // 旧セーブの未着工・未配属の現場も、範囲を承認しないまま待ち続けない。
            if (layer == 0 && crew.isEmpty() && floor.isEmpty() && !clearance.enabled() && !checkAccess(server)) {
                running = false;
                setChanged();
                return;
            }
        }
        failures.values().removeIf(f -> f.until <= server.getGameTime());
        if (!prepareGround(server)) return;
        if (demolishing && clearing(server)) return;
        if (mode == Mode.SALVAGE) {
            beginReturn(server);
            return;
        }
        var todo = new ArrayList<BlockPos>();
        BlockPos unsealed = null;
        plan.checkWater(server, layer);
        for (BlockPos p : plan.layers.get(layer)) {
            if (!plan.matches(server, p)) {
                if (!plan.available(server, p)) {
                    if (mode != Mode.REPAIR) problem = p;
                    continue;
                }
                var material = part(p);
                if (material == Blocks.WATER && !plan.filling(p)
                        || material == Blocks.LAVA && !containedSource(server, p, plan.part(p))) {
                    unsealed = p;
                    continue;
                }
                todo.add(p);
            }
        }
        if (todo.isEmpty()) {
            if (problem == null) problem = unsealed;
            if (problem != null) {
                status = Status.BLOCKED;
                return;
            }
            stock(server);
            beginReturn(server);
            return;
        }
        if (!poweredForWork()) {
            status = Status.POWER;
            return;
        }
        if (!clearShaft(server, layer)) return;
        recruit(server);
        if (crew.isEmpty()) {
            status = problem == null ? Status.WAITING : Status.BLOCKED;
            return;
        }
        if (restoring.isEmpty()) dispatch(server, todo);
    }

    /** 整地が終わるまで建材を出庫しない。作業員は撤去可能なマスから各自で選ぶ。 */
    private boolean clearing(ServerLevel server) {
        if (server.getGameTime() % 20 == 0 && clearance.discardChanged(server, plan)) setChanged();
        steps.entrySet().removeIf(e -> e.getValue().action == Action.CLEAR
                && !clearance.refresh(server, plan, e.getValue().target));
        if (clearance.size() == 0) {
            // 選択後の差し替えなどで対象から外れた部品が残る間は建設に移行しない。
            if (!acceleratorAccess(server)) return true;
            // 整地用の上階だけを片付け、最下段の仮設床をそのまま施工に使う。
            if (!switchScaffolds(server, plan.low.getY() - 1)) return true;
            clearanceDeck.reset();
            demolishing = false;
            zones = null;
            failures.clear();
            fullOutputs.clear();
            refreshStorage = 0;
            stock(server);
            setChanged();
            return false;
        }
        if (!poweredForWork()) {
            status = Status.POWER;
            return true;
        }
        recruit(server);
        if (crew.isEmpty() || !restoring.isEmpty()) {
            status = Status.WAITING;
            return true;
        }
        var tower = clearance.blockedTower(server);
        if (tower != null) {
            steps.entrySet().removeIf(e -> e.getValue().action == Action.CLEAR);
            blocked(tower, LoadedChunks.at(server, tower) ? Status.PROTECTED : Status.UNLOADED);
            return true;
        }
        if (!fullOutputs.isEmpty() && server.getGameTime() >= nextOutputCheck) {
            nextOutputCheck = server.getGameTime() + 10;
            // 収納の権限イベントで作業が中止される可能性がある。予約は空きが戻った時だけ解禁する。
            for (var block : List.copyOf(fullOutputs.keySet())) {
                var pos = fullOutputs.get(block);
                if (pos == null) continue;
                var state = clearance.expected(pos);
                if (state == null || roomForRemoval(server, state)) {
                    fullOutputs.remove(block);
                    workRevision++;
                }
                if (!running || transitioning || paused) return true;
            }
        }
        status = Status.CLEARING;
        var entrance = entranceTarget();
        if (entrance == null && !clearanceDeck.prepare(server, plan, clearance, this)) return true;
        if (zones == null || !zones.matches(crew)) zones = new ConstructionZones(plan, crew, this::part);
        if (steps.values().stream().noneMatch(s -> s.action == Action.CLEAR)) {
            if (!fullOutputs.isEmpty()) {
                problem = fullOutputs.values().iterator().next();
                status = Status.FULL;
            } else if (!failures.isEmpty()) {
                problem = failures.keySet().iterator().next();
                status = failures.get(problem).reason;
            } else if (entrance != null) {
                boolean accessible = entrance.getY() < plan.shaft.getY() + 2
                        ? plan.hasEntranceStand(server, entrance.atY(plan.shaft.getY()))
                        : server.isEmptyBlock(entrance.below()) && server.isEmptyBlock(entrance.below(2));
                if (!accessible) {
                    problem = entrance;
                    status = Status.BLOCKED;
                }
            } else if (clearance.positions().stream().takeWhile(p -> p.getY() >= clearanceFeet())
                    .noneMatch(p -> canApproach(server, p))) {
                problem = clearance.positions().iterator().next();
                status = Status.BLOCKED;
            }
        }
        return true;
    }

    private boolean canApproach(ServerLevel server, BlockPos p) {
        for (var side : Direction.values()) {
            if (side == Direction.DOWN) continue;
            var q = p.relative(side);
            if (!loadedAir(server, q)) continue;
            if (loadedAir(server, q.above())) return true;
            if (p.getY() > clearanceFeet() && side != Direction.UP && loadedAir(server, q.below())) return true;
        }
        return false;
    }

    /** 未読み込みのチャンクを同期読み込みせず、足場候補から外す。 */
    private static boolean loadedAir(ServerLevel server, BlockPos pos) {
        return LoadedChunks.at(server, pos) && server.isEmptyBlock(pos);
    }

    private void prune(ServerLevel server) {
        for (var id : List.copyOf(crew)) {
            var entity = server.getEntity(id);
            if (entity == null && restoring.contains(id) && server.getGameTime() < reconcileUntil) continue;
            restoring.remove(id);
            if (entity instanceof RuinAndroid a && a.isAlive() && owner.equals(a.owner())
                    && worldPosition.equals(a.constructionStation())) {
                // 中止後にチャンクを読み込んだ場合も、昇降口に着くのを待たずに回収する。
                if (canceling && !a.constructionCargo().isEmpty()) recoverCargo(a);
                // 一時的な戦闘・充電には猶予を置く。長く離れた機体の予約と積み荷は引き継ぐ。
                long seen = lastActive.computeIfAbsent(id, ignored -> server.getGameTime());
                if (!a.isNoAi() && server.getGameTime() - seen < 100) continue;
                a.clearConstruction();
            }
            lastActive.remove(id);
            nextPickup.remove(id);
            needSupply.remove(id);
            discardStep(id);
            parking.remove(id);
            queue.remove(id);
            materials.forget(id);
            home.remove(id);
            crew.remove(id);
            setChanged();
        }
    }

    private void discardStep(UUID id) {
        Instruction step = steps.remove(id);
        if (step != null && step.action == Action.PICKUP) pickup.clear();
        if (step != null && (step.action == Action.PLACE || step.action == Action.CLEAR)) workRevision++;
    }

    /** 昇降口自体を掘る段階は、入口を横から開ける地上の足元まで歩けるかを調べる。 */
    private boolean canEnter(ServerLevel server, RuinAndroid worker) {
        var entrance = entranceTarget();
        if (entrance != null && entrance.getY() < plan.shaft.getY() + 2) {
            var base = entrance.atY(plan.shaft.getY());
            for (var side : Direction.Plane.HORIZONTAL) {
                var stand = base.relative(side);
                if (ConstructionPlan.entranceStand(server, stand) && canWalkTo(worker, stand)) return true;
            }
            return false;
        }
        if (demolishing && worker.getY() > plan.shaft.getY() + 0.5
                && plan.onFloor(worker.blockPosition().atY(plan.shaft.getY()), 0)) return true;
        return canWalkTo(worker, plan.shaft);
    }

    private int recruitLimit() {
        if (plan == null) return crewLimit();
        // 小さな塔でも段替えのときに全員が別々のマスへ上がれるよう、踊り場を1マス残す。
        int floorCells = (plan.high.getX() - plan.low.getX() + 1) * (plan.high.getZ() - plan.low.getZ() + 1);
        return Math.min(crewLimit(), floorCells - 1);
    }

    private void recruit(ServerLevel server) {
        int limit = recruitLimit();
        if (crew.size() >= limit || server.getGameTime() < nextRecruit) return;
        nextRecruit = server.getGameTime() + 20;
        for (var a : candidates()) {
            if (crew.size() >= limit) break;
            if (crew.contains(a.getUUID()) || !automatic && !selected.contains(a.getUUID())) continue;
            if (!canEnter(server, a)) {
                // 出現直後は地面にいてもナビが使えない。接地時にまとめて配属してから資材を割り当てる。
                if (!a.onGround()) {
                    nextRecruit = server.getGameTime() + 1;
                    if (a.tickCount < 3) reschedule = true;
                }
                continue;
            }
            if (a.assignConstruction(worldPosition)) {
                crew.add(a.getUUID());
                setChanged();
            }
        }
    }

    private Block part(BlockPos p) {
        return plan.material(level, p);
    }

    private Map<Block, Integer> cargo(RuinAndroid worker) {
        Map<Block, Integer> items = new HashMap<>();
        for (var stack : worker.constructionCargo()) ConstructionMaterials.count(items, stack);
        return items;
    }

    private void releaseFlight(ServerLevel server, boolean keepReceipt) {
        airlift.cancel(server);
        if (!keepReceipt) {
            if (supplied) setChanged();
            freight.clear();
            supplied = false;
        }
        if (!flightCargo.empty()) {
            flightCargo.refund(storage(server), materials, dismantling);
            refreshStorage = nextSurvey = 0;
            setChanged();
        }
    }

    private boolean awaitFlight(ServerLevel server, List<BlockPos> need) {
        // 支払済みでも再開までに在庫がなくなれば、再確保するまで受取指示を出さない。
        if (supplied && need.isEmpty() && flightCargo.empty()) return true;
        int fee = ConstructionSettings.flightFe();
        if (need.isEmpty() || !supplied && (layer == 0 || energy.getEnergyStored() < (long) fee + ConstructionSettings.placeFe())) {
            releaseFlight(server, false);
            return false;
        }
        // 旧データと一時停止には運賃の記録だけが残る。荷物がある場合は現物の種類・個数を優先する。
        var batch = flightCargo.batch(need, supplied ? freight : null, this::part);
        if (batch.isEmpty()) {
            releaseFlight(server, false);
            return true;
        }
        boolean arrived = !supplied && airlift.tick(server, worldPosition, owner, landing().below());
        if (!supplied && !arrived && !airlift.inFlight()) {
            releaseFlight(server, false);
            return false;
        }
        if (flightCargo.empty()) {
            var storage = storage(server);
            boolean loaded = flightCargo.reserve(batch, this::part, storage, inventory, materials,
                    () -> running && !transitioning && !isRemoved() && !dismantling && owner != null && owner.equals(storage.owner()));
            refreshStorage = nextSurvey = 0;
            setChanged();
            if (!loaded) {
                airlift.cancel(server);
                return true;
            }
        }
        if (arrived) {
            energy.consume(fee);
            supplied = true;
            setChanged();
        }
        if (supplied && !freight.equals(batch)) {
            freight.clear();
            freight.addAll(batch);
            setChanged();
        }
        return !supplied;
    }

    private void dispatch(ServerLevel server, List<BlockPos> todo) {
        // 受取待ちと担当は別。経路を断たれて荷を引き渡した護衛の分だけは、残る機体で引き継ぐ。
        var builders = nextPickup.isEmpty() ? crew : crew.stream()
                .filter(id -> server.getGameTime() >= nextPickup.getOrDefault(id, 0L)).toList();
        if (builders.isEmpty()) builders = crew;
        if (zones == null || !zones.matches(builders) || !zones.covers(todo)) {
            zones = new ConstructionZones(plan, builders, this::part,
                    p -> p.getY() >= worldPosition.getY() + layer && !plan.matches(server, p));
        }
        var loads = new LinkedHashMap<UUID, Map<Block, Integer>>();
        var busy = new HashSet<BlockPos>();
        var open = new HashSet<>(todo);
        for (var id : crew) {
            if (!(server.getEntity(id) instanceof RuinAndroid worker)) continue;
            var load = cargo(worker);
            loads.put(id, load);
            var step = steps.get(id);
            if (step != null && step.action == Action.PLACE) {
                if (!open.contains(step.target) || !load.containsKey(part(step.target))
                        || !walkable(server, step.stand) || !plan.inReach(server, step.stand, step.target)) discardStep(id);
                else {
                    busy.add(step.target);
                    busy.add(step.stand);
                }
            }
        }

        RuinAndroid blocker = null;
        if (pickup.isEmpty() && steps.values().stream().noneMatch(s -> s.action == Action.RETURN)) {
            blocker = issuePickup(server, loads, todo);
            // 外部倉庫への出庫・返却に伴うイベント内で帰還に転じた場合、待機指示で上書きしない。
            if (!running || transitioning || isRemoved()) return;
            // 窓口を空ける機体に先に待機場所を確保。資材担当機は窓口が空くまで呼ばない。
            if (blocker != null && !working(blocker.getUUID())) waitAside(server, blocker, busy);
        }
        for (var id : loads.keySet()) {
            // 出庫イベント内で機体が消えたり、チャンクごと読み込み外へ出たりする場合がある。
            if (working(id) || !(server.getEntity(id) instanceof RuinAndroid worker) || worker == blocker) continue;
            var current = worker.blockPosition();
            // 整地直後に外周で立ち止まると窓口までの移動が全員分直列になる。
            // 自分の資材を受け取る機体は、先の機体が移動中にそれぞれ別の待機位置へ進む。
            if (layer == 0 && !pickup.isEmpty() && loads.get(id).isEmpty() && atSite(current)
                    && todo.stream().anyMatch(p -> zones.owns(id, p) && stock.getOrDefault(part(p), 0) > 0)) {
                waitAside(server, worker, busy);
                continue;
            }
            // 次の作業を現場で待てるなら、受取口まで引き返さない。
            if (atSite(current) && !atDoor(worker) && !busy.contains(current) && !open.contains(current)
                    && (layer == 0 || server.isEmptyBlock(current.above(2)) && server.isEmptyBlock(current.above(3)))
                    && walkable(server, current)) {
                busy.add(current);
                steps.put(id, new Instruction(Action.WAIT, current, worldPosition));
            } else waitAside(server, worker, busy);
        }
        if (airlift.inFlight() || steps.values().stream().anyMatch(s -> s.action != Action.WAIT)) {
            status = Status.BUILDING;
        } else if (blocker != null) {
            if (steps.containsKey(blocker.getUUID())) status = Status.BUILDING;
            else blocked(blocker.blockPosition(), Status.BLOCKED);
        } else if (!failures.isEmpty()) {
            problem = failures.keySet().iterator().next();
            status = failures.get(problem).reason;
        } else if (problem != null) status = Status.BLOCKED;
        else if (loads.entrySet().stream().anyMatch(e -> !e.getValue().isEmpty() && !needSupply.contains(e.getKey()))) {
            status = Status.BUILDING;
        } else {
            // 現物を持っているのに全員が待機しているなら通路・干渉を表示する。
            problem = todo.stream().filter(p -> loads.values().stream().anyMatch(items -> items.containsKey(part(p))))
                    .findFirst().orElse(null);
            status = problem == null ? Status.MISSING : Status.BLOCKED;
        }
    }

    private boolean working(UUID id) {
        var step = steps.get(id);
        return step != null && step.action != Action.WAIT;
    }

    private boolean atSite(BlockPos pos) {
        return plan.onFloor(pos, layer);
    }

    /** 地上で積む便には後の段の必要数も含める。窓口が塞がれていれば、先に退く機体を返す。 */
    @Nullable
    private RuinAndroid issuePickup(ServerLevel server, Map<UUID, Map<Block, Integer>> loads, List<BlockPos> todo) {
        queue.addAll(loads.keySet());
        var waiting = new ArrayList<RuinAndroid>();
        for (var id : queue) {
            // 待ち列には今回読み込めなかった機体も残る。手荷物を数えた機体だけを呼ぶ。
            var load = loads.get(id);
            if (load != null && !working(id) && server.getGameTime() >= nextPickup.getOrDefault(id, 0L)
                    && (load.isEmpty() || needSupply.contains(id))
                    && server.getEntity(id) instanceof RuinAndroid worker) waiting.add(worker);
        }
        if (waiting.isEmpty() && !airlift.inFlight()) return null;
        // 上段へ持ち越す分も含めて一度だけ引き当て、ドローンには今の段の不足分だけを渡す。
        var all = new ArrayList<>(todo);
        all.addAll(later);
        var need = zones.uncovered(all, loads, new HashMap<>(stock));
        int current = 0;
        while (current < need.size() && need.get(current).getY() == worldPosition.getY() + layer) current++;
        if (awaitFlight(server, need.subList(0, current)) || waiting.isEmpty() || !running || transitioning || isRemoved()) return null;
        if (supplied) need = freight;
        else if (current == 0) {
            // 交代前の端数が複数の機体に分散していると、総数が足りても誰もダブルハーフを置けない。
            if (!needSupply.isEmpty() && steps.values().stream().noneMatch(s -> s.action != Action.WAIT)
                    && returnSplitSlab(todo, waiting, loads)) return null;
            if (layer > 0) return null;
            waiting.removeIf(a -> !loads.get(a.getUUID()).isEmpty() || atSite(a.blockPosition()));
            if (waiting.isEmpty()) return null;
        } else if (current < need.size()) {
            // 今の段の資材を取りに行く担当だけが、同じ便で上段の分も積み足す。
            // 先の段しか担当しない機体を呼ぶと荷を使えず、昇降口と待機列を往復してしまう。
            var here = need.subList(0, current);
            waiting.removeIf(a -> here.stream().noneMatch(p -> zones.owns(a.getUUID(), p)));
            if (waiting.isEmpty()) return null;
        }
        if (need.isEmpty()) return null;
        var batches = zones.divide(need, waiting);
        if (batches.isEmpty()) {
            if (current > 0 && steps.values().stream().noneMatch(s -> s.action != Action.WAIT)) {
                for (var worker : waiting) {
                    if (!loads.get(worker.getUUID()).isEmpty()
                            && need.stream().anyMatch(p -> zones.owns(worker.getUUID(), p))) {
                        steps.put(worker.getUUID(), new Instruction(Action.RETURN, shaft(), worldPosition));
                        break;
                    }
                }
            }
            return null;
        }
        // 受取口を使っている間は次の機体を呼ばない。別の階の踊り場は地上の受け取りを塞がない。
        var port = supplied ? landing() : shaft();
        var space = new AABB(port).expandTowards(0, 1, 0);
        for (var id : crew) {
            if (!batches.containsKey(id) && server.getEntity(id) instanceof RuinAndroid worker
                    && worker.getBoundingBox().intersects(space)) return worker;
        }
        // 窓口にいる機体を優先し、次に移動の短い順、同距離なら待ち列順にする。
        var center = net.minecraft.world.phys.Vec3.atBottomCenterOf(port);
        UUID first = null;
        double nearest = Double.MAX_VALUE;
        for (var worker : waiting) {
            if (!batches.containsKey(worker.getUUID())) continue;
            double distance = worker.getBoundingBox().intersects(space) ? 0 : worker.distanceToSqr(center);
            if (distance < nearest) {
                nearest = distance;
                first = worker.getUUID();
            }
        }
        if (first == null) return null;
        var vacancy = parking.remove(first);
        if (!supplied && vacancy != null && stableParking(server, vacancy)) {
            // 窓口は1体ずつ。空いた前方の待機位置へ、同じ便で未受取の近い1体だけを進める。
            RuinAndroid next = null;
            double gap = Double.MAX_VALUE;
            for (var worker : waiting) {
                var id = worker.getUUID();
                var spot = parking.get(id);
                if (spot == null || !batches.containsKey(id) || !loads.get(id).isEmpty()
                        || spot.distSqr(port) <= vacancy.distSqr(port) || worker.getY() > port.getY() + 0.5) continue;
                double distance = worker.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(vacancy));
                if (distance < gap) {
                    next = worker;
                    gap = distance;
                }
            }
            if (next != null) parking.put(next.getUUID(), vacancy);
        }
        queue.remove(first);
        needSupply.remove(first);
        pickup.putAll(batches.get(first));
        steps.put(first, new Instruction(Action.PICKUP, port, supplied ? port.below() : worldPosition));
        return null;
    }

    private boolean returnSplitSlab(List<BlockPos> todo, List<RuinAndroid> waiting, Map<UUID, Map<Block, Integer>> loads) {
        for (var pos : todo) {
            if (RecordedPlacement.cost(plan.part(pos)) != 2) continue;
            var block = part(pos);
            int total = stock.getOrDefault(block, 0);
            UUID donor = null;
            for (var a : waiting) {
                var id = a.getUUID();
                int held = loads.get(id).getOrDefault(block, 0);
                if (held >= 2) {
                    donor = null;
                    break;
                }
                total += held;
                if (held == 1 && !zones.owns(id, pos)) donor = id;
            }
            if (donor != null && total >= 2) {
                steps.put(donor, new Instruction(Action.RETURN, shaft(), worldPosition));
                return true;
            }
        }
        return false;
    }

    private boolean atDoor(RuinAndroid worker) {
        var pos = worker.blockPosition();
        return pos.atY(shaft().getY()).equals(shaft()) || walkLayer() > 0 && pos.equals(landing());
    }

    private boolean walkable(ServerLevel server, BlockPos spot) {
        if (plan != null && atSite(spot)) return Double.isFinite(ConstructionPlan.standHeight(server, spot));
        return LoadedChunks.at(server, spot) && server.isEmptyBlock(spot) && server.isEmptyBlock(spot.above())
                && !server.getBlockState(spot.below()).getCollisionShape(server, spot.below()).isEmpty();
    }

    private boolean stableParking(ServerLevel server, BlockPos pos) {
        // 古い床の座標に、プレイヤーが既に実ブロックを置いている場合がある。
        return walkable(server, pos) && !server.getBlockState(pos.below()).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get());
    }

    private AABB recallArea() {
        return new AABB(worldPosition).inflate(ConstructionSettings.recruitRange() - 1);
    }

    /** 昇降口から同じ高さか一段ずつ歩ける退避先を探す。地形の裏側や崖の向こうを予約しない。 */
    @Nullable
    private BlockPos parkingSpot(ServerLevel server, UUID id) {
        var existing = parking.get(id);
        // 大人数が細い通路に並ぶ場合も、休止後に再募集できる範囲に戻す。
        var recall = pausing ? recallArea() : null;
        if (existing != null && (recall == null || recall.contains(existing.getCenter())) && stableParking(server, existing)) return existing;
        parking.remove(id);
        var queue = new ArrayDeque<BlockPos>();
        var seen = new HashSet<BlockPos>();
        queue.add(plan.shaft);
        seen.add(plan.shaft);
        BlockPos fallback = null;
        var front = plan.back.getOpposite();
        var directions = List.of(front, front.getClockWise(), front.getCounterClockWise(), plan.back);
        int searchDepth = Math.max(10, crew.size() + 2);
        for (int distance = 0; distance < searchDepth && !queue.isEmpty(); distance++) {
            for (int n = queue.size(); n > 0; n--) {
                var from = queue.removeFirst();
                for (var dir : directions) {
                    var p = from.relative(dir);
                    // 背面の施工範囲に戻らず、昇降機の上階と誤認する高さには登らない。
                    if (dir == plan.back && from.get(plan.back.getAxis()) == plan.shaft.get(plan.back.getAxis())) continue;
                    if (!LoadedChunks.at(server, p)) continue;
                    if (!server.isEmptyBlock(p)) {
                        if (from.getY() == plan.shaft.getY() || !server.isEmptyBlock(from.above(2))) continue;
                        p = p.above();
                    } else if (server.isEmptyBlock(p.below())) {
                        if (!server.isEmptyBlock(p.above())) continue;
                        p = p.below();
                    }
                    if (!seen.add(p) || !walkable(server, p)) continue;
                    // 空中の現場では仮設の昇降口・通路を渡って、撤去後も残る地面に降りる。
                    if (server.getBlockState(p.below()).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get())) {
                        if (floor.contains(p.below())) queue.addLast(p);
                        continue;
                    }
                    if (ConstructionPlan.standHeight(server, p) != p.getY()) continue;
                    queue.addLast(p);
                    if (parking.containsValue(p) || recall != null && !recall.contains(p.getCenter())) continue;
                    if (p.equals(plan.approach)) {
                        fallback = p;
                        continue;
                    }
                    parking.put(id, p);
                    return p;
                }
            }
        }
        if (fallback != null) parking.put(id, fallback);
        return fallback;
    }

    /** 狭い現場や横にずらした現場では、手前の辺から両脇の通路まで順に探す。 */
    @Nullable
    private BlockPos perimeterWaitingSpot(ServerLevel server, Set<BlockPos> busy) {
        var start = landing();
        var seen = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            var from = queue.removeFirst();
            for (var side : Direction.Plane.HORIZONTAL) {
                var p = from.relative(side);
                if (!plan.onFloor(p, walkLayer()) || !seen.add(p)) continue;
                if (p.getX() != plan.low.getX() && p.getX() != plan.high.getX()
                        && p.getZ() != plan.low.getZ() && p.getZ() != plan.high.getZ()) continue;
                if (!server.isEmptyBlock(p) || !walkable(server, p)) continue;
                if (!busy.contains(p)) return p;
                queue.addLast(p);
            }
        }
        return null;
    }

    private void waitAside(ServerLevel server, RuinAndroid worker, Set<BlockPos> busy) {
        var id = worker.getUUID();
        var spot = walkLayer() > 0 && worker.getY() > worldPosition.getY() + 0.5
                ? perimeterWaitingSpot(server, busy) : parkingSpot(server, id);
        // 地上に空きがない時も、受取口を塞いで待たずに通路側へよける。
        if (spot == null && !transitioning && walkLayer() == 0 && atDoor(worker)
                && walkable(server, landing())) spot = perimeterWaitingSpot(server, busy);
        if (spot == null) steps.remove(id);
        else {
            busy.add(spot);
            steps.put(id, new Instruction(Action.WAIT, spot, worldPosition));
        }
    }

    @Nullable
    public Instruction instruction(RuinAndroid worker) {
        if (!running || !crew.contains(worker.getUUID()) || !worldPosition.equals(worker.constructionStation())
                || owner == null || !owner.equals(worker.owner())) {
            if (worldPosition.equals(worker.constructionStation())) worker.clearConstruction();
            return null;
        }
        if (plan == null || !plan.loaded(level)) return null;
        return steps.get(worker.getUUID());
    }

    /** 補給・昇降は共用。施工中は各機が同じ設計図を読み、自分で選んだ位置だけを予約する。 */
    @Nullable
    public ConstructionPlan blueprint(RuinAndroid worker) {
        if (!running || !crew.contains(worker.getUUID()) || !worldPosition.equals(worker.constructionStation())
                || owner == null || !owner.equals(worker.owner())) return null;
        lastActive.put(worker.getUUID(), level.getGameTime());
        if (plan == null || transitioning || paused || zones == null || !restoring.isEmpty()
                || demolishing && (clearance.size() == 0 || !LoadedChunks.at(level, plan.shaft)
                        || clearance.top() < clearanceFeet() && entranceTarget() == null)
                || level.getGameTime() < retry || !poweredForWork() || !plan.loaded(level)) return null;
        return plan;
    }

    public boolean inZone(UUID id, BlockPos pos) {
        return zones != null && zones.owns(id, pos);
    }

    public List<ConstructionStop> route(UUID id) {
        return zones == null ? List.of() : zones.route(id, layer);
    }

    /** 上段用に運んでいる分も、他の担当を手伝うための余剰には数えない。 */
    public void reserveLater(UUID id, Map<Block, Integer> spare) {
        for (var p : later) {
            if (spare.isEmpty()) return;
            if (!inZone(id, p)) continue;
            spare.computeIfPresent(part(p), (key, n) -> n <= RecordedPlacement.cost(plan.part(p))
                    ? null : n - RecordedPlacement.cost(plan.part(p)));
        }
    }

    /** 待機中の護衛が予約の解放を検知するための番号。施工順や割り当ては指定しない。 */
    public int workRevision() { return workRevision; }

    public List<Instruction> placements() {
        return steps.values().stream().filter(s -> s.action == Action.PLACE || s.action == Action.CLEAR).toList();
    }

    /** 建材を使い切った護衛にも退路を残す。立ち位置を予約していない機体も含める。 */
    public Set<BlockPos> crewOnFloor() {
        var feet = new HashSet<BlockPos>();
        if (level instanceof ServerLevel server) {
            int y = worldPosition.getY() + layer;
            for (var id : crew) {
                if (server.getEntity(id) instanceof RuinAndroid a && Math.abs(a.getY() - y) <= 1.01) {
                    feet.add(a.blockPosition().atY(y));
                }
            }
        }
        return feet;
    }

    private boolean reserved(UUID id, BlockPos pos) {
        for (var e : steps.entrySet()) {
            var step = e.getValue();
            if (!e.getKey().equals(id) && (step.action == Action.PLACE || step.action == Action.CLEAR)
                    && (pos.equals(step.stand) || pos.equals(step.target))) return true;
        }
        return false;
    }

    public boolean deferred(BlockPos pos) {
        if (!demolishing && plan != null) {
            var state = plan.part(pos);
            if (state != null && state.is(Blocks.LAVA) && level instanceof ServerLevel server
                    && !containedSource(server, pos, state)) return true;
        }
        if (demolishing && !fullOutputs.isEmpty()) {
            var state = clearance.expected(pos);
            if (state != null && fullOutputs.containsKey(state.getBlock())) return true;
        }
        var failure = failures.get(pos);
        return failure != null && level.getGameTime() < failure.until;
    }

    public void requestSupply(RuinAndroid worker) {
        if (crew.contains(worker.getUUID()) && needSupply.add(worker.getUUID())) reschedule = true;
    }

    /** 立ち位置を変えても移動できない機体の荷は、担当解除時と同じ手順で回収し別の機体に渡す。 */
    public void offerCargo(RuinAndroid worker) {
        UUID id = worker.getUUID();
        if (crew.size() < 2 || working(id) || blueprint(worker) == null) return;
        recoverCargo(worker);
        nextPickup.put(id, level.getGameTime() + 60);
        reschedule = true;
    }

    private boolean roomForRemoval(ServerLevel server, BlockState state) {
        var storage = storage(server);
        return ConstructionRemoval.hasRoom(storage, inventory, state,
                () -> !isRemoved() && running && demolishing && !transitioning && !paused && storage.owner().equals(owner));
    }

    private void waitForOutput(ServerLevel server, BlockPos pos, BlockState state) {
        if (fullOutputs.isEmpty()) nextOutputCheck = server.getGameTime() + 10;
        fullOutputs.putIfAbsent(state.getBlock(), pos);
        if (steps.values().removeIf(step -> {
            if (step.action != Action.CLEAR) return false;
            var expected = clearance.expected(step.target);
            return expected != null && expected.is(state.getBlock());
        })) workRevision++;
        if (steps.values().stream().noneMatch(step -> step.action == Action.CLEAR)) {
            problem = pos;
            status = Status.FULL;
        }
    }

    /** 予約時と現地で工具を振る前の両方で、移動中に埋まった回収先も確認する。 */
    public boolean canStartRemoval(RuinAndroid worker, Instruction step) {
        if (!(level instanceof ServerLevel server) || !demolishing || step.action != Action.CLEAR || deferred(step.target)) return false;
        var state = clearance.expected(step.target);
        if (state == null) return false;
        boolean room = roomForRemoval(server, state);
        if (isRemoved() || blueprint(worker) == null || clearance.expected(step.target) != state) return false;
        if (!room) waitForOutput(server, step.target, state);
        return room;
    }

    public boolean claimClearance(RuinAndroid worker, Instruction step) {
        UUID id = worker.getUUID();
        if (!(level instanceof ServerLevel server) || !demolishing || step.action != Action.CLEAR || working(id)
                || blueprint(worker) == null || deferred(step.target) || reserved(id, step.target)
                || reserved(id, step.stand) || !LoadedChunks.at(server, step.stand) || !server.isEmptyBlock(step.stand)
                || !server.isEmptyBlock(step.stand.above())) return false;
        var entrance = entranceTarget();
        if (entrance != null ? !step.target.equals(entrance) || step.stand.getY() < plan.shaft.getY()
                : step.target.getY() < clearanceFeet() || step.stand.getY() < clearanceFeet()) return false;
        // 直下からの掘削は昇降口に限る。通常の段では隣、真上、目の高さだけを許可。
        var face = step.stand.getY() < step.target.getY() ? step.stand.above() : step.stand;
        if (face.distManhattan(step.target) != 1 || entrance == null && face.getY() < step.target.getY()
                || !LoadedChunks.at(server, step.target)) return false;
        if (!clearance.refresh(server, plan, step.target)) {
            setChanged();
            reschedule = true;
            return false;
        }
        if (!canStartRemoval(worker, step)) return false;
        steps.put(id, step);
        status = Status.CLEARING;
        return true;
    }

    public boolean claim(RuinAndroid worker, Instruction step) {
        UUID id = worker.getUUID();
        if (!(level instanceof ServerLevel server) || step.action != Action.PLACE || demolishing || working(id)
                || blueprint(worker) == null || !atSite(step.stand) || !atSite(step.target)) return false;
        var state = plan.part(step.target);
        if (state == null || state.isAir() || plan.manual(step.target) || RecordedPlacement.secondary(state)
                || cargo(worker).getOrDefault(part(step.target), 0) < RecordedPlacement.cost(state)
                || !plan.available(server, step.target) || part(step.target) == Blocks.WATER && !plan.filling(step.target)
                || deferred(step.target) || reserved(id, step.target)
                || reserved(id, step.stand) || !walkable(server, step.stand)
                || !plan.inReach(server, step.stand, step.target)) return false;
        steps.put(id, step);
        needSupply.remove(id);
        status = Status.BUILDING;
        return true;
    }

    public void unreachable(RuinAndroid worker, Instruction step) {
        if (!step.equals(instruction(worker))) return;
        var id = worker.getUUID();
        reschedule = true;
        if (step.action == Action.CLEAR || step.action == Action.PLACE) {
            // 移動失敗はその機体だけが避ける。保護や回収枠不足とは違い、他の機体はすぐ引き継げる。
            discardStep(id);
            return;
        }
        if (step.action == Action.WAIT) {
            parking.remove(id);
            steps.remove(id);
            return;
        }
        if (worker.onGround() && worker.getY() < worldPosition.getY() + 0.5 && worker.constructionCargo().isEmpty()) {
            worker.clearConstruction();
            discardStep(id);
            setChanged();
            return;
        }
        discardStep(id);
        home.remove(id);
        parking.remove(id);
        problem = step.stand();
        status = Status.BLOCKED;
    }

    public void arrived(RuinAndroid worker, Instruction step) {
        if (!(level instanceof ServerLevel server) || !step.equals(instruction(worker))) return;
        double feet = step.action == Action.PLACE ? ConstructionPlan.standHeight(server, step.stand) : step.stand.getY();
        if (!Double.isFinite(feet) || worker.distanceToSqr(step.stand.getX() + 0.5, feet, step.stand.getZ() + 0.5)
                > (step.action == Action.PLACE ? 0.12 * 0.12 : 0.6 * 0.6)) return;
        UUID id = worker.getUUID();
        if (step.action == Action.CLEAR) {
            int cost = removeFe();
            if (!demolishing || energy.getEnergyStored() < cost || transitioning || !LoadedChunks.at(server, step.target)
                    || !clearance.refresh(server, plan, step.target)) {
                discardStep(id);
                reschedule = true;
                return;
            }
            var old = clearance.expected(step.target);
            var storage = storage(server);
            var result = ConstructionRemoval.remove(storage, step.target, old, inventory,
                    () -> !isRemoved() && running && !transitioning && !paused && storage.owner().equals(owner)
                            && step.equals(steps.get(id))
                            && worker.isAlive() && worldPosition.equals(worker.constructionStation())
                            && energy.getEnergyStored() >= cost && clearance.towerSafe(server, step.target));
            if (steps.remove(id, step)) workRevision++;
            if (result == ConstructionRemoval.Result.REMOVED) {
                clearance.remove(step.target);
                operations++;
                if (mode == Mode.SALVAGE) done = removalTotal - clearance.size();
                energy.consume(cost);
                nextSurvey = refreshStorage = 0;
                failures.remove(step.target);
            } else if (running && !transitioning && !paused && !isRemoved()) {
                // 撤去イベント内で中止・休止・段替えに移った場合は、帰還の表示や片付けを障害で上書きしない。
                if (result == ConstructionRemoval.Result.FULL) waitForOutput(server, step.target, old);
                else {
                    status = result == ConstructionRemoval.Result.PROTECTED ? Status.PROTECTED : Status.BLOCKED;
                    problem = step.target;
                    failures.put(step.target, new Failure(status, server.getGameTime() + 20));
                }
            }
            reschedule = true;
            setChanged();
            return;
        }
        if (step.action == Action.RISE) {
            if (home.add(id)) reschedule = true;
            return;
        }
        if (step.action == Action.RETURN) {
            if (step.stand.equals(shaft())) {
                recoverCargo(worker);
                if (!worker.constructionCargo().isEmpty()) {
                    blocked(worldPosition, Status.BLOCKED);
                    return;
                }
                var spot = parkingSpot(server, id);
                if (spot != null) {
                    steps.put(id, new Instruction(Action.RETURN, spot, worldPosition));
                    return;
                }
                // 窓口に到着しても退避は未完了。最後の1体だけは地上の昇降口で帰還を終えられる。
                steps.remove(id);
                reschedule = true;
                return;
            }
            steps.remove(id);
            if (transitioning && home.add(id)) reschedule = true;
            return;
        }
        if (step.action == Action.PICKUP) {
            var storage = storage(server);
            // 外部収納の権限イベントから中止されると、受取指示と予約がその場で消える。
            java.util.function.BooleanSupplier requested = () -> !isRemoved() && running && !transitioning
                    && step.equals(steps.get(id)) && worldPosition.equals(worker.constructionStation()) && owner.equals(worker.owner());
            var amounts = new LinkedHashMap<>(pickup);
            if (supplied) {
                amounts.entrySet().removeIf(e -> !requested.getAsBoolean()
                        || !flightCargo.handOver(worker, materials, e.getKey(), e.getValue()));
                // 渡せた品目だけをまとめて照合する。大口の便でも配達順を保ったままリストを一度だけ詰める。
                if (!amounts.isEmpty() && !flightCargo.empty()) freight.removeIf(p -> {
                    if (amounts.isEmpty()) return false;
                    var block = part(p);
                    int remaining = amounts.getOrDefault(block, 0);
                    if (remaining == 0) return false;
                    if (remaining == 1) amounts.remove(block);
                    else amounts.put(block, remaining - 1);
                    return true;
                });
            } else {
                for (var e : amounts.entrySet()) {
                    materials.load(worker, storage, e.getKey(), e.getValue(), requested);
                    if (!requested.getAsBoolean()) return;
                }
            }
            // 現物を渡し切ったら運賃の記録も終える。水没マスの手動設置などで材料が変わった設置先を
            // 残すと、次の荷を飛ばさずに上の段で受け取れてしまう。一時停止で返品した場合は運賃を再利用する。
            if (requested.getAsBoolean() && flightCargo.empty()) freight.clear();
            supplied = !freight.isEmpty();
            refreshStorage = nextSurvey = 0;
            reschedule = true;
            discardStep(id);
            setChanged();
            return;
        }
        int cost = ConstructionSettings.placeFe();
        if (step.action != Action.PLACE || energy.getEnergyStored() < cost || server.getGameTime() < retry) return;
        var pos = step.target;
        BlockState want = plan.layout.get(pos);
        var fresh = plan.recorded() ? RecordedPlacement.placement(want) : want;
        var material = part(pos);
        if (fresh == null || !plan.available(server, pos) || material == Blocks.WATER && !plan.filling(pos)) {
            discardStep(id);
            return;
        }
        boolean dry = material != Blocks.WATER && RecordedWater.logged(fresh)
                && !(plan.buildingInWater(server, pos) && server.getFluidState(pos).isSource());
        if (dry) fresh = RecordedWater.dry(fresh);
        var state = plan.recorded() && material != Blocks.WATER && !RecordedPlacement.paired(fresh)
                ? Block.updateFromNeighbourShapes(fresh, server, pos) : fresh;
        if (state.is(want.getBlock()) && plan.inReach(server, step.stand, pos) && !plan.matches(server, pos)
                && materials.place(worker, storage(server), material, RecordedPlacement.cost(want),
                () -> place(server, pos, state, worker))) {
            failures.remove(pos);
            if (!dry) done++;
            operations++;
            reschedule = true;
            energy.consume(cost);
            var sound = want.getSoundType();
            server.playSound(null, pos, sound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS,
                    (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8F);
        }
        discardStep(id);
    }

    private boolean rejected(@Nullable RuinAndroid worker, BlockPos pos, Status reason) {
        if (worker == null) return blocked(pos, reason);
        // 保護・干渉の再試行待ちはこの座標だけ。ほかの機体の到着を妨げない。
        failures.put(pos, new Failure(reason, level.getGameTime() + 20));
        reschedule = true;
        return false;
    }

    private boolean blocked(BlockPos pos, Status reason) {
        problem = pos;
        status = reason;
        retry = level.getGameTime() + 20;
        return false;
    }

    /** 通常施工は空気のみ。注水だけは同じ池の流水・記録に合う乾いた建材も認める。 */
    private boolean place(ServerLevel server, BlockPos pos, BlockState state, @Nullable RuinAndroid worker) {
        boolean water = worker != null && part(pos) == Blocks.WATER;
        boolean submerged = worker != null && plan.buildingInWater(server, pos);
        if (worker != null && plan.recorded() && (!RecordedPlacement.supported(server, pos, state)
                || state.is(Blocks.LAVA) && !containedSource(server, pos, state))) {
            return rejected(worker, pos, Status.BLOCKED);
        }
        if (!LoadedChunks.at(server, pos) || !server.isInWorldBounds(pos) || !server.getWorldBorder().isWithinBounds(pos)
                || !water && (!submerged && !server.isEmptyBlock(pos) || !state.canSurvive(server, pos)
                || !server.isUnobstructed(state, pos, CollisionContext.empty()))) return rejected(worker, pos, Status.BLOCKED);
        if (state.is(Blueprints.controllerBlock(Blueprints.Kind.PARTICLE_ACCELERATOR)) && Structures.controllerConflict(server, pos)) {
            return rejected(worker, pos, Status.BLOCKED);
        }
        var actor = FakePlayerFactory.get(server, new GameProfile(owner, "[Singulo]"));
        var source = worker == null ? worldPosition : worker.blockPosition();
        actor.snapTo(source.getX() + 0.5, source.getY(), source.getZ() + 0.5, back().toYRot(), 0);
        if (!server.mayInteract(actor, pos) || ShieldTowerBlockEntity.locked(server, pos, actor)) {
            return rejected(worker, pos, Status.PROTECTED);
        }
        if (water) {
            var pool = plan.pool(pos);
            if (pool == null || !pool.ready(server, plan)) return rejected(worker, pos, Status.BLOCKED);
            return pool.fill(server, plan, pos, actor) || rejected(worker, pos, Status.PROTECTED);
        }
        if (worker != null && RecordedPlacement.paired(state)) {
            return RecordedPlacement.placePair(server, plan.layout, pos, actor) || rejected(worker, pos, Status.BLOCKED);
        }
        var snapshot = capturePlacement(server, pos, state);
        if (snapshot == null) return rejected(worker, pos, Status.BLOCKED);
        boolean approved = false;
        try {
            if (EventHooks.onBlockPlace(actor, snapshot, Direction.UP)) return rejected(worker, pos, Status.PROTECTED);
            if (!server.getBlockState(pos).is(state.getBlock())) return rejected(worker, pos, Status.BLOCKED);
            approved = true;
        } finally {
            if (!approved && server.getBlockState(pos).is(state.getBlock())) restorePlacement(server, snapshot);
        }
        // 通常のプレイヤー設置と同じ順で通知する。確定後に物理更新で変化しても、現物を二重に返さない。
        var placed = server.getBlockState(pos);
        placed.onPlace(server, pos, snapshot.getState(), false);
        server.markAndNotifyBlock(pos, server.getChunkAt(pos), snapshot.getState(), placed, Block.UPDATE_ALL, Block.UPDATE_LIMIT);
        if (worker != null && server.getBlockState(pos).is(state.getBlock())) {
            state.getBlock().setPlacedBy(server, pos, server.getBlockState(pos), actor, RecordedPlacement.stack(RecordedPlacement.material(state)));
        }
        return true;
    }

    /** 設置の許可が下りるまで onPlace 自体も保留する。通知フラグだけでは松明が周囲に信号を送ってしまう。 */
    @Nullable
    private static BlockSnapshot capturePlacement(ServerLevel server, BlockPos pos, BlockState state) {
        if (server.captureBlockSnapshots || server.restoringBlockSnapshots) return null;
        var snapshots = server.capturedBlockSnapshots;
        int first = snapshots.size();
        server.captureBlockSnapshots = true;
        try {
            if (!server.setBlock(pos, state, Block.UPDATE_ALL) || snapshots.size() != first + 1) return null;
            return snapshots.removeLast();
        } finally {
            server.captureBlockSnapshots = false;
            // 通常の単体設置以外の変更まで記録された場合は今回の分だけ戻す。
            while (snapshots.size() > first) restorePlacement(server, snapshots.removeLast());
        }
    }

    private static void restorePlacement(ServerLevel server, BlockSnapshot snapshot) {
        boolean restoring = server.restoringBlockSnapshots;
        server.restoringBlockSnapshots = true;
        try {
            // 松明や配線は onRemove でも近隣を更新する。拒否時はその通知と形状更新も抑える。
            snapshot.restore(Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_MOVE_BY_PISTON);
        } finally {
            server.restoringBlockSnapshots = restoring;
        }
    }

    /** 仮設床を外した後にも流れ出ず、設置時に黒曜石や玄武岩にならない溶岩源だけを置く。 */
    private boolean containedSource(ServerLevel server, BlockPos pos, BlockState state) {
        if (!LoadedChunks.at(server, pos)) return false;
        boolean soulSoil = server.getBlockState(pos.below()).is(Blocks.SOUL_SOIL);
        for (var face : Direction.values()) {
            var neighbor = pos.relative(face);
            if (!LoadedChunks.at(server, neighbor)) return false;
            var wall = server.getBlockState(neighbor);
            // NeoForge は横と真上の水没ブロックや青氷にも反応する。
            if (face != Direction.DOWN && (wall.getFluidState().getFluidType() == NeoForgeMod.WATER_TYPE.value()
                    || soulSoil && wall.is(Blocks.BLUE_ICE))) return false;
            if (face == Direction.UP) continue;
            if (wall.is(state.getBlock()) && wall.getFluidState().isSource()) continue;
            if (wall.is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get()) || !wall.isFaceSturdy(server, neighbor, face.getOpposite())) return false;
        }
        return true;
    }

    private boolean clearShaft(ServerLevel server, int top) {
        BlockPos base = shaft();
        if (server.getBlockState(base.below()).getCollisionShape(server, base.below()).isEmpty()) {
            return blocked(base.below(), Status.BLOCKED);
        }
        for (int i = 0; i <= top + 1; i++) {
            if (!server.isEmptyBlock(base.above(i))) return blocked(base.above(i), Status.BLOCKED);
        }
        return true;
    }

    /** 作業中の機体は足場の上で1段だけ浮く。現場外の機体には従来の昇降路を残す。 */
    private boolean riseTogether(ServerLevel server) {
        if (!restoring.isEmpty()) return false;
        if (steps.values().stream().anyMatch(step -> step.action == Action.RETURN)) return false;
        boolean ready = true;
        Set<BlockPos> exits = null;
        // 配線・水面などの完成後は図面の面積よりも昇降できるマスが少ない。
        // 誰かを浮かせる前に、通路に近い機体から1体ずつ地上へ退避させる。
        if (steps.isEmpty() && crew.size() > 1) {
            var upstairs = new ArrayList<RuinAndroid>();
            for (var id : crew) {
                if (server.getEntity(id) instanceof RuinAndroid worker && onRisingFloor(worker)) upstairs.add(worker);
            }
            if (upstairs.size() > 1) {
                exits = connectedFloor(p -> canRise(server, p));
                if (!exits.isEmpty() && upstairs.size() > exits.size()) {
                    var entry = landing();
                    var first = upstairs.stream().min(java.util.Comparator.comparingDouble(
                            a -> a.blockPosition().distSqr(entry))).orElseThrow();
                    var id = first.getUUID();
                    var spot = parkingSpot(server, id);
                    if (spot == null) return blocked(plan.approach, Status.BLOCKED);
                    steps.put(id, new Instruction(Action.RETURN, spot, worldPosition));
                    return false;
                }
            }
        }
        var claimed = new HashSet<BlockPos>();
        for (var s : steps.values()) if (s.action == Action.RISE) claimed.add(s.target);
        for (var id : crew) {
            if (!(server.getEntity(id) instanceof RuinAndroid worker)) continue;
            Instruction step = steps.get(id);
            if (step != null && !worker.floating() && worker.getY() < worldPosition.getY() + layer - 0.5) {
                discardStep(id);
                home.remove(id);
                continue;
            }
            if (step == null) {
                var base = worker.blockPosition().atY(worldPosition.getY() + layer);
                // 昇降口で足先だけ次の床に重なる個体も先に上げる。中心点だけでは床の設置を塞ぐ。
                if (!onRisingFloor(worker)) continue;
                // 天井のくぼみに上がって帰れなくなるのを防ぐ。まず今の段で昇降可能な位置へ移動する。
                if (exits == null) exits = connectedFloor(p -> canRise(server, p));
                if (!exits.contains(base) || claimed.contains(base)) {
                    var from = base;
                    base = exits.stream().filter(p -> !claimed.contains(p))
                            .min(java.util.Comparator.comparingDouble(from::distSqr)).orElse(null);
                    if (base == null) return blocked(from.above(2), Status.BLOCKED);
                }
                claimed.add(base);
                step = new Instruction(Action.RISE, base.above(), base);
                steps.put(id, step);
            }
            if (!home.contains(id) || worker.getY() < step.stand.getY() - 0.001
                    || !worker.blockPosition().equals(step.stand)) ready = false;
        }
        return ready;
    }

    /** 今の床、または新しく張る床で踊り場とつながる位置。 */
    private Set<BlockPos> connectedFloor(java.util.function.Predicate<BlockPos> passable) {
        var result = new LinkedHashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        var start = landing();
        if (passable.test(start)) {
            result.add(start);
            queue.add(start);
        }
        while (!queue.isEmpty()) {
            var pos = queue.removeFirst();
            for (var side : Direction.Plane.HORIZONTAL) {
                var next = pos.relative(side);
                if (!result.contains(next) && passable.test(next)) {
                    result.add(next);
                    queue.addLast(next);
                }
            }
        }
        return result;
    }

    private boolean canRise(ServerLevel server, BlockPos p) {
        return atSite(p) && server.isEmptyBlock(p.above()) && server.isEmptyBlock(p.above(2))
                && (walkable(server, p) || floor.contains(p) && walkable(server, p.above()));
    }

    private boolean onRisingFloor(RuinAndroid worker) {
        return worker.getY() >= worldPosition.getY() + layer - 0.5
                && worker.getBoundingBox().intersects(plan.bounds.expandTowards(0, 1, 0));
    }

    /** 完成した外壁を横切らずに帰る。残した天井が低くて上がれない現場では従来の通路を使う。 */
    private boolean canReturnOverRoof(ServerLevel server) {
        if (!server.isInWorldBounds(plan.low.above(layer + 2)) || !canRise(server, landing())) return false;
        for (int y = 0; y <= layer + 2; y++) {
            if (!server.isEmptyBlock(plan.shaft.above(y))) return false;
        }
        Set<BlockPos> direct = null;
        for (var id : crew) {
            if (server.getEntity(id) instanceof RuinAndroid worker && onRisingFloor(worker)) {
                if (!pausing && !canceling && layer + 1 == height) return true;
                // 中断時は今の床で出口まで抜けられればそのまま戻る。閉じた内側や張り替え途中だけ1段上へ。
                if (direct == null) direct = connectedFloor(p -> atSite(p) && server.isEmptyBlock(p) && walkable(server, p));
                if (!direct.contains(worker.blockPosition().atY(landing().getY()))) return true;
            }
        }
        return false;
    }

    private void transition(ServerLevel server) {
        boolean advancing = mode != Mode.SALVAGE && !canceling && !pausing && layer + 1 < height && done != plan.total;
        if (advancing) {
            // 途中の段では荷を返さず、足場の切り替えを全員同時に行う。
            if (!clearShaft(server, layer + 1)) return;
            if (!poweredForWork()) {
                status = Status.POWER;
                return;
            }
            if (server.getGameTime() >= retry && riseTogether(server)) pave(server);
            return;
        }
        // 旧セーブの帰還待ちもここから再開。設計上の段番号や部材数は増やさない。
        if (returnRoute == ReturnRoute.PENDING && !demolishing && mode != Mode.SALVAGE) {
            if (!restoring.isEmpty()) return;
            returnRoute = canReturnOverRoof(server) ? ReturnRoute.RAISING : ReturnRoute.DIRECT;
            status = Status.RETURNING;
            setChanged();
        }
        if (raisingForReturn()) {
            if (server.getGameTime() < retry) return;
            status = Status.RETURNING;
            if (riseTogether(server)) pave(server);
            return;
        }
        // 一時停止では次の募集範囲まで戻す。移動の余裕を1マス取り、中止時の孤立した機体は待たない。
        var recallArea = recallArea();
        for (var id : crew) {
            var step = steps.get(id);
            // 完工時は通路に留まらず予約した退避先まで歩く。中止・休止時は孤立した地上でも精算後に離脱できる。
            if (step != null && step.action == Action.RETURN && (step.stand.getY() < worldPosition.getY()
                    || !canceling && !pausing && !step.stand.equals(shaft()))) continue;
            if (server.getEntity(id) instanceof RuinAndroid worker && worker.onGround() && !worker.floating()
                    && worker.getY() < worldPosition.getY() + 0.5 && worker.constructionCargo().isEmpty()
                    && (pausing ? recallArea.contains(worker.position())
                            : !plan.onFloor(worker.blockPosition(), 0) && stableParking(server, worker.blockPosition()))
                    && (worker.blockPosition().equals(parking.get(id)) || !parking.containsValue(worker.blockPosition()))
                    && (!atDoor(worker) || home.size() + 1 == crew.size())) {
                parking.put(id, worker.blockPosition());
                home.add(id);
                steps.remove(id);
            }
        }
        if (!home.containsAll(crew)) {
            // 通路を直せば次の探索で帰還に戻る。まだ場所が足りなければ exitSpot で再度知らせる。
            if (status == Status.BLOCKED && plan.approach.equals(problem)) {
                problem = null;
                status = Status.RETURNING;
            }
            // 手ぶらで地上にいる機体は直接退避。昇降・返却は受取口に近い順に1体ずつ。
            boolean returning = false;
            RuinAndroid next = null;
            var entrance = net.minecraft.world.phys.Vec3.atBottomCenterOf(shaft());
            for (var id : crew) {
                if (home.contains(id) || !(server.getEntity(id) instanceof RuinAndroid worker)) continue;
                var step = steps.get(id);
                boolean above = worker.getY() > entrance.y + 0.5 || worker.floating();
                if (step != null && step.action == Action.RETURN) {
                    returning |= step.stand.equals(shaft()) || above || atDoor(worker);
                } else if (!above && worker.constructionCargo().isEmpty()) {
                    var spot = exitSpot(server, id);
                    if (spot != null) steps.put(id, new Instruction(Action.RETURN, spot, worldPosition));
                    returning |= atDoor(worker);
                } else if (next == null || worker.distanceToSqr(entrance) < next.distanceToSqr(entrance)) {
                    next = worker;
                }
            }
            var busy = new HashSet<BlockPos>();
            for (var id : crew) {
                if (home.contains(id) || !(server.getEntity(id) instanceof RuinAndroid worker)) continue;
                var step = steps.get(id);
                if (step != null && step.action == Action.RETURN) continue;
                if (returning || worker != next) waitAside(server, worker, busy);
                else {
                    var spot = worker.constructionCargo().isEmpty() ? exitSpot(server, id) : shaft();
                    if (spot == null) waitAside(server, worker, busy);
                    else steps.put(id, new Instruction(Action.RETURN, spot, worldPosition));
                    returning = true;
                }
            }
            return;
        }
        if (pausing) {
            // 中断時の退避床は再開時に建材と重なる。全員が戻ったら元の作業床だけ残す。
            if (returnRoute == ReturnRoute.ROOF && !switchScaffolds(server, worldPosition.getY() + layer - 1)) return;
            returnRoute = ReturnRoute.PENDING;
            releaseCrew(server);
            pausing = transitioning = false;
            paused = true;
            status = Status.PAUSED;
            problem = null;
            paving = null;
            setChanged();
            return;
        }
        if (!canceling && server.getGameTime() < retry) return;
        if (!safeToRemove(server, Integer.MIN_VALUE)) return;
        removeOldFloor(server, Integer.MIN_VALUE);
        if (!canceling && mode == Mode.BUILD) {
            // 設置中に誰かが下の段を変更した場合も、完成とは扱わない。
            for (var p : plan.layout.keySet()) {
                if (!plan.manual(p) && !plan.matches(server, p)) {
                    blocked(p, Status.BLOCKED);
                    return;
                }
            }
            // 着工後に外周へ接続された場合も、設計した輪が形成されるまで完成扱いにしない。
            if (!ringFormed(server)) {
                blocked(plan.controller, Status.BLOCKED);
                return;
            }
        }
        finish(server);
    }

    /** 退避場所が足りないときは、同じ窓口へ次々降ろさず、通路が開くまで作業床を残す。 */
    @Nullable
    private BlockPos exitSpot(ServerLevel server, UUID id) {
        var spot = parkingSpot(server, id);
        if (spot != null) return spot;
        if (home.size() + 1 == crew.size() && !parking.containsValue(shaft()) && stableParking(server, shaft())) {
            return shaft();
        }
        problem = plan.approach;
        status = Status.BLOCKED;
        return null;
    }

    /** 基礎と整地用の床を同じ tick に張っても、合わせて設定上限までにする。 */
    boolean scaffoldBudgetSpent() {
        if (--scaffoldsLeft > 0) return false;
        reschedule = true;
        return true;
    }

    /** 受取・解体・施工の前に、最下段と外周の直下を一度だけ走査。再読込時は自分の床を再利用する。 */
    private boolean prepareGround(ServerLevel server) {
        if (ground == null) {
            // 上階でも帰還に使う昇降口と、正面からそこへ歩くための足元。
            if (!LoadedChunks.at(server, plan.approach) || openingApproach() && !LoadedChunks.at(server, plan.stationFront)) {
                status = Status.UNLOADED;
                return false;
            }
            var access = new ArrayList<BlockPos>(3);
            access.add(plan.shaft.below());
            if (server.isEmptyBlock(plan.approach) || openingApproach()) access.add(plan.approach.below());
            if (openingApproach() && server.isEmptyBlock(plan.stationFront)) access.add(plan.stationFront.below());
            ground = layer == 0 ? Iterators.concat(access.iterator(), plan.floor(-1).iterator()) : access.iterator();
        }
        while (ground.hasNext()) {
            var pos = ground.next();
            var state = server.getBlockState(pos);
            if (!state.isAir() && !state.is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get())) continue;
            if (!layScaffold(server, pos.immutable(), false)) {
                ground = null;
                return false;
            }
            if (state.isAir() && scaffoldBudgetSpent()) return false;
        }
        return true;
    }

    /** 仮設床は自分で置いたものだけ再利用する。保護された土地・他の現場の床には触れない。 */
    boolean layScaffold(ServerLevel server, BlockPos pos, boolean clearing) {
        if (!server.isEmptyBlock(pos)) {
            if (!server.getBlockState(pos).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get())) return true;
            if (server.getBlockEntity(pos) instanceof ConstructionScaffoldBlock.Anchor anchor
                    && worldPosition.equals(anchor.station)) {
                if (floor.add(pos)) setChanged();
                return true;
            }
            return blocked(pos, Status.BLOCKED);
        }
        // 整地では足場を置く高さに人や出動待ちの護衛がいることがある。埋めずに通り道を残す。
        if (clearing && (!server.isInWorldBounds(pos) || ConstructionScaffoldBlock.occupied(server, pos.below()))) return true;
        var scaffold = SinguloBlocks.CONSTRUCTION_SCAFFOLD.get();
        // 地上は既存の地面から歩いて進入できるようにする。手すりで受取口を塞がない。
        var state = pos.getY() < plan.low.getY() ? scaffold.connected(server, pos)
                : scaffold.connected(server, pos, plan.low, plan.high, shaft());
        if (!place(server, pos, state, null)) return false;
        if (!(server.getBlockEntity(pos) instanceof ConstructionScaffoldBlock.Anchor anchor)) return blocked(pos, Status.BLOCKED);
        anchor.station = worldPosition;
        anchor.setChanged();
        floor.add(pos);
        setChanged();
        return true;
    }

    boolean switchScaffolds(ServerLevel server, int keepY) {
        if (!safeToRemove(server, keepY)) return false;
        removeOldFloor(server, keepY);
        return true;
    }

    private void pave(ServerLevel server) {
        // 次の段の床を小分けに生成。新しい床が全部できるまでは前の床も有効。
        if (paving == null) paving = plan.floor(layer).iterator();
        while (paving.hasNext()) {
            BlockPos pos = paving.next().immutable();
            boolean empty = server.isEmptyBlock(pos);
            if (!layScaffold(server, pos, false)) {
                paving = null;
                return;
            }
            if (empty && scaffoldBudgetSpent()) return;
        }
        // 一時停止中の退避床は、再開に必要な元の床を外さずに使う。
        if (!(raisingForReturn() && pausing) && !switchScaffolds(server, worldPosition.getY() + layer)) return;
        if (raisingForReturn()) {
            returnRoute = ReturnRoute.ROOF;
            parking.clear();
            status = Status.RETURNING;
        } else {
            layer++;
            transitioning = false;
            status = Status.BUILDING;
            nextSurvey = 0;
        }
        reschedule = true;
        home.clear();
        steps.clear();
        paving = null;
        problem = null;
        setChanged();
    }

    /** 整地中は基礎全体、上の段へ進んだら帰還用の通路だけを残す。 */
    private boolean keepFloor(BlockPos pos, int keepY) {
        return pos.getY() == keepY || keepY != Integer.MIN_VALUE && pos.getY() == worldPosition.getY() - 1
                && (demolishing || !plan.onFloor(pos, -1));
    }

    private boolean safeToRemove(ServerLevel server, int keepY) {
        if (floor.isEmpty()) return true;
        var area = AABB.encapsulatingFullBlocks(plan.low.below(), plan.high.above(3))
                .minmax(AABB.encapsulatingFullBlocks(plan.approach.below(), worldPosition.above()));
        for (LivingEntity e : server.getEntitiesOfClass(LivingEntity.class,
                area, a -> !a.isSpectator() && a.onGround())) {
            var feet = e.getBoundingBox().move(0, -0.05, 0);
            for (var pos : BlockPos.betweenClosed(BlockPos.containing(feet.minX, feet.minY, feet.minZ),
                    BlockPos.containing(feet.maxX, feet.minY, feet.maxZ))) {
                if (!keepFloor(pos, keepY) && floor.contains(pos) && LoadedChunks.at(server, pos)
                        && server.getBlockState(pos).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get())) {
                    return blocked(pos.immutable(), Status.BLOCKED);
                }
            }
        }
        return true;
    }

    private void removeOldFloor(ServerLevel server, int keepY) {
        for (var it = floor.iterator(); it.hasNext();) {
            var pos = it.next();
            if (keepFloor(pos, keepY)) continue;
            if (LoadedChunks.at(server, pos) && server.getBlockEntity(pos) instanceof ConstructionScaffoldBlock.Anchor anchor
                    && worldPosition.equals(anchor.station) && !(dismantling && ConstructionScaffoldBlock.occupied(server, pos))) {
                server.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            it.remove();
        }
        setChanged();
    }

    @Override
    public MachineReport report() {
        var state = switch (status) {
            case BUILDING, RETURNING, CLEARING -> MachineReport.State.RUN;
            case IDLE, FINISHED, READY, PAUSED -> MachineReport.State.IDLE;
            case POWER -> MachineReport.State.NO_POWER;
            default -> MachineReport.State.WARN;
        };
        return MachineReport.simple(state, status.text(), energy.getEnergyStored(), CAPACITY);
    }

    @Override
    public Component getDisplayName() { return getBlockState().getBlock().getName(); }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new ConstructionMenu(id, inv, worldPosition, inventory, modules, SyncedInts.server(ConstructionMenu.DATA, this::value));
    }

    int value(int index) {
        return switch (index) {
            case 0 -> status.ordinal();
            case 1 -> energy.getEnergyStored();
            case 2 -> {
                var entrance = entranceTarget();
                yield demolishing && clearance.size() > 0
                        ? (entrance == null ? clearance.top() : entrance.getY()) - worldPosition.getY() : layer;
            }
            case 3 -> demolishing && clearance.excavating() ? height + 2 : height;
            case 4 -> crew.size();
            case 5 -> done;
            case 6 -> plan == null ? 0 : mode == Mode.SALVAGE ? removalTotal : plan.total;
            case 7 -> running ? 1 : 0;
            case 8 -> supplied ? 1 : 0;
            case 9 -> problem == null ? 0 : 1;
            case 10 -> problem == null ? 0 : problem.getX();
            case 11 -> problem == null ? 0 : problem.getY();
            case 12 -> problem == null ? 0 : problem.getZ();
            case ConstructionMenu.OFFSET -> offset;
            case ConstructionMenu.MODE -> mode.ordinal();
            case ConstructionMenu.ETA -> remainingSeconds();
            case ConstructionMenu.CREW_LIMIT -> crewLimit();
            case ConstructionMenu.RECRUIT_LIMIT -> recruitLimit();
            case ConstructionMenu.CREW_MAX -> ConstructionSettings.maxCrew();
            case ConstructionMenu.RECRUIT_RANGE -> ConstructionSettings.recruitRange();
            case ConstructionMenu.PLACE_FE -> ConstructionSettings.placeFe();
            case ConstructionMenu.REMOVE_FE -> removeFe();
            case ConstructionMenu.FLIGHT_FE -> ConstructionSettings.flightFe();
            case ConstructionMenu.FLIGHT_CAPACITY -> PackBalance.value(ServerConfig.CONSTRUCTION_AIRLIFT)
                    ? ConstructionAirlift.capacity() : 0;
            case ConstructionMenu.MIN_OFFSET -> plan == null ? 0 : plan.minOffset;
            case ConstructionMenu.MAX_OFFSET -> plan == null ? 0 : plan.maxOffset;
            case ConstructionMenu.CLEAR_ENABLED -> clearance.enabled() ? 1 : 0;
            case ConstructionMenu.EXCAVATING -> clearance.excavating() ? 1 : 0;
            case ConstructionMenu.OPENING_APPROACH -> openingApproach() ? 1 : 0;
            case ConstructionMenu.TO_REMOVE -> clearance.size();
            case ConstructionMenu.EXCLUDED -> clearance.excluded();
            case ConstructionMenu.EXAMPLE_X -> clearance.excludedExample() == null ? 0 : clearance.excludedExample().getX();
            case ConstructionMenu.EXAMPLE_Y -> clearance.excludedExample() == null ? 0 : clearance.excludedExample().getY();
            case ConstructionMenu.EXAMPLE_Z -> clearance.excludedExample() == null ? 0 : clearance.excludedExample().getZ();
            case ConstructionMenu.MANUAL_BLOCK -> status == Status.MANUAL && plan != null && problem != null && plan.manual(problem)
                    ? BuiltInRegistries.BLOCK.getId(plan.part(problem).getBlock()) : 0;
            default -> {
                int at = (index - 13) / 2;
                if (at >= missing.size()) yield 0;
                var e = missing.entrySet().stream().skip(at).findFirst().orElseThrow();
                yield (index & 1) == 1 ? BuiltInRegistries.ITEM.getId(RecordedPlacement.stack(e.getKey()).getItem()) : e.getValue();
            }
        };
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("running", running);
        tag.putBoolean("supplied", supplied());
        tag.putBoolean("clearanceEnabled", clearance.enabled());
        tag.putBoolean("excavating", clearance.excavating());
        tag.putBoolean("openingApproach", openingApproach());
        tag.putBoolean("roofReturn", returnRoute == ReturnRoute.ROOF);
        // 解体を選んだプレイヤーが確認する座標だけ。図面や収納のデータを含めない。
        if (!running && mode == Mode.SALVAGE && clearance.enabled()) {
            tag.putLongArray("salvagePreview", clearance.positions().stream().mapToLong(BlockPos::asLong).toArray());
        }
        // クライアントの仮囲いには外周だけ渡す。設計図と収納の中身は同期しない。
        if (running && plan != null) {
            tag.putLong("siteLow", plan.low.asLong());
            tag.putLong("siteHigh", plan.high.asLong());
        }
        tag.putInt("layer", layer);
        tag.putInt("height", height);
        tag.putInt("offset", offset);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    private void saveStorage(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("crewLimit", crewLimit);
        tag.putInt("energy", energy.getEnergyStored());
        tag.put("items", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(inventory, registries));
        tag.put("modules", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(modules, registries));
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (level == null) return;
        var tag = new CompoundTag();
        saveStorage(tag, level.registryAccess());
        tag.putBoolean("stopped", true);

        components.set(DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(getType(), tag));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveStorage(tag, registries);
        if (owner != null) tag.store("owner", net.minecraft.core.UUIDUtil.CODEC, owner);
        tag.putBoolean("running", running);
        tag.putBoolean("stopped", !running);
        if (running) {
            tag.putString("workMode", mode.name());
            tag.putInt("removalTotal", removalTotal);
        }
        tag.putBoolean("paused", paused);
        if (clearanceDisabled) tag.putBoolean("clearanceDisabled", true);
        // 未着工の通常整地も保存し、再読込で新しい障害物を撤去対象に追加しない。
        if (running || mode == Mode.BUILD && !clearance.excavating()) clearance.save(tag);
        if (running && demolishing) tag.putBoolean("demolishing", true);
        tag.putBoolean("pausing", pausing);
        tag.putBoolean("automatic", automatic);
        var choices = new ListTag();
        for (var id : selected) choices.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(id));
        tag.put("selected", choices);
        tag.put("sources", materials.save());
        tag.putBoolean("canceling", canceling);
        tag.putBoolean("transitioning", transitioning);
        if (returnRoute == ReturnRoute.ROOF) tag.putBoolean("roofReturn", true);
        if (raisingForReturn()) tag.putBoolean("raisingForReturn", true);
        tag.putBoolean("finished", status == Status.FINISHED);
        tag.putInt("layer", layer);
        tag.putInt("height", height);
        tag.putInt("offset", offset);
        tag.putLong("origin", worldPosition.asLong());
        tag.putLongArray("floor", floor.stream().mapToLong(BlockPos::asLong).toArray());
        var ids = new ListTag();
        for (var id : crew) ids.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(id));
        tag.put("crew", ids);
        // 受け取り前の現物と運賃の記録は別。飛行中の現物も保存し、次の機体に引き継ぐ。
        flightCargo.save(tag);
        var delivered = new ListTag();
        if (supplied) {
            for (var pos : freight) {
                var entry = new CompoundTag();
                entry.putLong("pos", pos.asLong());
                delivered.add(entry);
            }
        }
        tag.put("delivered", delivered);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        restoreFinishedProgress = false;
        running = tag.getBooleanOr("running", false);
        layer = Math.clamp(tag.getIntOr("layer", 0), 0, 63);
        height = Math.clamp(tag.getIntOr("height", 0), 0, 64);
        offset = tag.getIntOr("offset", 0);
        returnRoute = running && tag.getBooleanOr("roofReturn", false) ? ReturnRoute.ROOF : ReturnRoute.PENDING;
        supplied = tag.getBooleanOr("supplied", false);
        syncedBounds = null;
        if (!tag.contains("items")) {
            previewClearance = tag.getBooleanOr("clearanceEnabled", false);
            salvagePreview = tag.contains("salvagePreview")
                    ? java.util.Arrays.stream(tag.getLongArray("salvagePreview").orElseGet(() -> new long[0])).mapToObj(BlockPos::of)
                            .collect(java.util.stream.Collectors.toUnmodifiableSet()) : null;
            previewExcavation = tag.getBooleanOr("excavating", false);
            previewApproach = tag.getBooleanOr("openingApproach", false);
            if (running && tag.contains("siteLow") && tag.contains("siteHigh")) {
                syncedBounds = AABB.encapsulatingFullBlocks(BlockPos.of(tag.getLongOr("siteLow", 0L)), BlockPos.of(tag.getLongOr("siteHigh", 0L)));
            }
            return;
        }
        owner = tag.read("owner", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? tag.read("owner", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
        var items = tag.getCompoundOrEmpty("items");
        items.putInt("Size", SLOTS);
        io.github.genichimaruo.singulo.compat.NbtCompat.deserialize(inventory, registries, items);
        modules.load(registries, tag);
        // 以前の無印設計図は冷却塔を指した。稼働・一時停止中の現場だけ旧設計を明示して復元する。
        var card = inventory.getStackInSlot(0);
        if (running && card.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) && !card.has(SinguloComponents.CONSTRUCTION_KIND.get())) {
            card.set(SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.COOLING_TOWER.id());
        }
        offset = tag.getIntOr("offset", 0);
        energy.setEnergy(tag.getIntOr("energy", 0));
        boolean moved = !tag.contains("origin") || tag.getLongOr("origin", 0L) != worldPosition.asLong();
        if (moved) running = false;
        clearanceDisabled = moved ? !ConstructionSettings.clearByDefault() : tag.getBooleanOr("clearanceDisabled", false);
        operations = 0;
        measuredFrom = level == null ? 0 : level.getGameTime();
        mode = !running ? Mode.BUILD : switch (tag.getStringOr("workMode", "")) {
            case "REPAIR" -> Mode.REPAIR;
            case "SALVAGE" -> Mode.SALVAGE;
            default -> Mode.BUILD;
        };
        removalTotal = running ? Math.clamp(tag.getIntOr("removalTotal", 0), 0, 65536) : 0;
        paused = running && tag.getBooleanOr("paused", false);
        pausing = running && tag.getBooleanOr("pausing", false);
        status = paused ? Status.PAUSED : tag.getBooleanOr("finished", false) ? Status.FINISHED : Status.IDLE;
        automatic = !tag.contains("automatic") || tag.getBooleanOr("automatic", false);
        crewLimit = tag.contains("crewLimit")
                ? Math.clamp(tag.getIntOr("crewLimit", 0), MIN_CREW, MAX_CREW) : LEGACY_CREW;
        selected.clear();
        for (var id : tag.getListOrEmpty("selected")) {
            if (selected.size() < crewLimit && ((net.minecraft.nbt.IntArrayTag) id).size() == 4) selected.add(io.github.genichimaruo.singulo.compat.NbtCompat.loadUUID(id));
        }
        materials.load(running ? tag : new CompoundTag());
        canceling = running && tag.getBooleanOr("canceling", false);
        transitioning = running && tag.getBooleanOr("transitioning", false);
        if (!running) returnRoute = ReturnRoute.PENDING;
        else if (transitioning && tag.getBooleanOr("raisingForReturn", false)) returnRoute = ReturnRoute.RAISING;
        if (transitioning && layer + 1 == height) status = Status.RETURNING;
        // 作業員の予約をやり直す。空輸で出庫済みの現物は二度取り出さない。
        if (level instanceof ServerLevel server) airlift.cancel(server);
        flightCargo.load(running ? tag : new CompoundTag());
        steps.clear();
        needSupply.clear();
        failures.clear();
        fullOutputs.clear();
        pickup.clear();
        queue.clear();
        parking.clear();
        nextSurvey = 0;
        supplied = false;
        home.clear();
        freight.clear();
        crew.clear();
        clearance.reset();
        clearanceDeck.reset();
        demolishing = false;
        lastActive.clear();
        nextPickup.clear();
        floor.clear();
        ground = null;
        restoring.clear();
        plan = null;
        paving = null;
        refreshStorage = retry = nextRecruit = nextSurvey = 0;
        done = 0;
        restoreFinishedProgress = !running && !moved && status == Status.FINISHED;
        missing.clear();
        problem = null;
        if (!running && !moved && !clearanceDisabled && tag.contains("clearance")
                && !tag.getBooleanOr("salvage", false) && !tag.getBooleanOr("excavating", false)
                && card.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) && !ConstructionBlueprintItem.isBlank(card)) {
            clearance.load(tag, registries, new ConstructionPlan(worldPosition, back(), card, offset));
        }
        if (running) {
            for (var id : tag.getListOrEmpty("crew")) {
                // 保存済みの担当者は運搬中の現物も照合するため、募集上限で切り捨てない。
                if (crew.size() < MAX_CREW && ((net.minecraft.nbt.IntArrayTag) id).size() == 4) crew.add(io.github.genichimaruo.singulo.compat.NbtCompat.loadUUID(id));
            }
            for (long key : tag.getLongArray("floor").orElseGet(() -> new long[0])) {
                var p = BlockPos.of(key);
                if (worldPosition.closerThan(p, 64)) floor.add(p);
            }
            restoring.addAll(crew);
            if (card.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) && !ConstructionBlueprintItem.isBlank(card)) {
                var savedPlan = new ConstructionPlan(worldPosition, back(), inventory.getStackInSlot(0), offset);
                if (layer == 0) {
                    clearance.load(tag, registries, savedPlan);
                    demolishing = clearance.size() > 0 || clearance.enabled() && tag.getBooleanOr("demolishing", false);
                }
                for (var entry : tag.getListOrEmpty("delivered")) {
                    var p = BlockPos.of(((CompoundTag) entry).getLongOr("pos", 0L));
                    var part = savedPlan.layout.get(p);
                    if (layer > 0 && p.getY() == worldPosition.getY() + layer && part != null && !part.isAir()
                            && !savedPlan.manual(p)) freight.add(p);
                    if (freight.size() == ConstructionAirlift.CAPACITY) break;
                }
                supplied = !freight.isEmpty();
            }
        }
    }
}
