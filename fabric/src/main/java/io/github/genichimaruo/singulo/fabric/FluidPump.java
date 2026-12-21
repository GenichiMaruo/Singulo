package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;

import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;

/** Powered, directional fluid forwarding. Charges are only accepted against delivery. */
final class FluidPump extends BlockEntity implements ExtendedScreenHandlerFactory<BlockPos> {
    private static final Direction[] FACES = Direction.values();
    private final EnumMap<Direction, BlockApiCache<Storage<FluidVariant>, Direction>> neighbors = new EnumMap<>(Direction.class);
    private final EnumMap<Direction, Outlet> outlets = new EnumMap<>(Direction.class);
    private final PowerInput energy = new PowerInput();
    private final Accounting accounting = new Accounting();
    private boolean distributing;
    private int closedMask;
    private PumpState stats = new PumpState(Long.MIN_VALUE, -1, 0, 0, 0, 0, 0);

    private record PumpState(long tick, long credit, long prepaid, int nextFace, long moved, long spent, int legacyFe) {}
    private final class Accounting extends SnapshotParticipant<PumpState> {
        @Override protected PumpState createSnapshot() { return stats; }
        @Override protected void readSnapshot(PumpState snapshot) { stats = snapshot; }
        @Override protected void onFinalCommit() { setChanged(); }
    }

    FluidPump(BlockPos pos, BlockState state) { super(SinguloFabric.FLUID_PUMP_ENTITY, pos, state); }

    Direction intake() { return getBlockState().getValue(FluidPumpBlock.INTAKE); }

    boolean open(Direction face) { return face != intake() && (closedMask & 1 << face.get3DDataValue()) == 0; }

    boolean setOpen(Direction face, boolean open) {
        if (!(level instanceof ServerLevel world) || isRemoved() || face == intake()) return false;
        int bit = 1 << face.get3DDataValue();
        int next = open ? closedMask & ~bit : closedMask | bit;
        if (next == closedMask) return true;
        closedMask = next;
        setChanged();
        world.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        world.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        return true;
    }

    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }
    @Override public BlockPos getScreenOpeningData(ServerPlayer player) { return worldPosition; }

    @Override public FluidPumpMenu createMenu(int id, Inventory inventory, Player player) {
        return new FluidPumpMenu(id, inventory, worldPosition, this, SyncedInts.server(FluidPumpMenu.COUNT, this::menuData));
    }

    private int menuData(int index) {
        long age = stats.tick == Long.MIN_VALUE || level == null ? Long.MAX_VALUE : level.getGameTime() - stats.tick;
        boolean recent = age >= 0 && age <= 1;
        long flow = recent ? stats.moved / (FluidConstants.BUCKET / 1000) : 0;
        long power = recent ? stats.spent : 0;
        return switch (index) {
            case FluidPumpMenu.INTAKE -> intake().get3DDataValue();
            case FluidPumpMenu.CLOSED -> closedMask;
            case FluidPumpMenu.ACTIVE -> age >= 0 && age < 20 ? 1 : 0;
            case FluidPumpMenu.FLOW -> (int) flow;
            case FluidPumpMenu.FLOW + 1 -> (int) (flow >>> 32);
            case FluidPumpMenu.POWER -> (int) power;
            case FluidPumpMenu.POWER + 1 -> (int) (power >>> 32);
            default -> 0;
        };
    }

    EnergyStorage energy() { return energy; }

    final class PowerInput implements EnergyStorage {
        @Override public long insert(long offered, TransactionContext tx) { return offered <= 0 ? 0 : pump(offered, false, tx); }
        @Override public long extract(long offered, TransactionContext tx) { return 0; }
        @Override public long getAmount() { return 0; }
        @Override public long getCapacity() { return 0; }
        @Override public boolean supportsExtraction() { return false; }
    }

    static void serverTick(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, FluidPump pump) {
        if (!(level instanceof ServerLevel world)) return;
        var old = pump.stats;
        if (old.legacyFe == 0 && (old.prepaid == 0 || PumpBalance.current(world.getServer())
                .quote(-1, old.prepaid).affordable(0) == 0)) return;
        try (var tx = Transaction.openOuter()) {
            pump.pump(0, true, tx);
            tx.commit();
        }
    }

    private @Nullable Storage<FluidVariant> storage(ServerLevel world, Direction face) {
        BlockPos pos = worldPosition.relative(face);
        if (!world.isLoaded(pos) || world.getBlockEntity(pos) instanceof FluidPump) return null;
        return neighbors.computeIfAbsent(face, side -> BlockApiCache.create(FluidStorage.SIDED, world, pos))
                .find(face.getOpposite());
    }

    private @Nullable Storage<FluidVariant> receiver(ServerLevel world, Direction face, BlockPos source) {
        BlockPos target = worldPosition.relative(face);
        if (!world.isLoaded(target)) return null;
        var entity = world.getBlockEntity(target);
        if (entity instanceof FluidPipe pipe) return pipe.inlet(face.getOpposite(), source);
        if (entity instanceof FluidPump) return null; // pumps are sinks of power, not each other's liquid buffers
        var result = storage(world, face);
        return result != null && result.supportsInsertion() ? result : null;
    }

    @Nullable Storage<FluidVariant> outlet(@Nullable Direction face) {
        return face != null && open(face) ? outlets.computeIfAbsent(face, Outlet::new) : null;
    }

    private @Nullable ServerLevel available(Direction face) {
        if (distributing || isRemoved() || !open(face) || !(level instanceof ServerLevel world)
                || !world.isLoaded(worldPosition) || world.getBlockEntity(worldPosition) != this
                || !world.isLoaded(worldPosition.relative(intake()))) return null;
        return world;
    }

    /** Route both extraction APIs through the same paid transaction. Views never expose the source tank itself. */
    private final class Outlet implements Storage<FluidVariant> {
        private final Direction face;

        private Outlet(Direction face) { this.face = face; }

        @Override public boolean supportsInsertion() { return false; }
        @Override public long insert(FluidVariant resource, long max, TransactionContext tx) { return 0; }
        @Override public boolean supportsExtraction() { return available(face) != null; }

        @Override public long extract(FluidVariant resource, long max, TransactionContext tx) {
            if (max < 0 || resource.isBlank()) throw new IllegalArgumentException("Invalid pump fluid request");
            return pull(face, resource, max, tx);
        }

        @Override public Iterator<StorageView<FluidVariant>> iterator() {
            ServerLevel world = available(face);
            if (world == null) return List.<StorageView<FluidVariant>>of().iterator();
            distributing = true;
            try {
                var tank = storage(world, intake());
                var views = new LinkedHashMap<FluidVariant, long[]>();
                if (tank != null && tank.supportsExtraction()) {
                    for (var view : tank) {
                        if (view.isResourceBlank() || view.getAmount() <= 0) continue;
                        var values = views.computeIfAbsent(view.getResource(), ignored -> new long[2]);
                        values[0] = cappedSum(values[0], view.getAmount());
                        values[1] = cappedSum(values[1], view.getCapacity());
                    }
                } else if (tank == null) {
                    var pos = worldPosition.relative(intake());
                    var fluid = PumpSourceBlock.variant(world, pos, world.getBlockState(pos));
                    if (fluid != null) views.put(fluid, new long[]{FluidConstants.BUCKET, FluidConstants.BUCKET});
                }
                return views.entrySet().stream().<StorageView<FluidVariant>>map(entry -> new StorageView<>() {
                    @Override public boolean isResourceBlank() { return false; }
                    @Override public FluidVariant getResource() { return entry.getKey(); }
                    @Override public long getAmount() { return entry.getValue()[0]; }
                    @Override public long getCapacity() { return entry.getValue()[1]; }
                    @Override public long extract(FluidVariant resource, long max, TransactionContext tx) {
                        return getResource().equals(resource) ? Outlet.this.extract(resource, max, tx) : 0;
                    }
                }).toList().iterator();
            } finally {
                distributing = false;
            }
        }
    }

    private static long cappedSum(long a, long b) {
        return a + Math.clamp(b, 0L, PumpTariff.MAX_OFFER - a);
    }

    private long pull(Direction face, FluidVariant fluid, long max, TransactionContext tx) {
        ServerLevel world = available(face);
        if (max == 0 || world == null) return 0;
        long tick = world.getGameTime();
        var old = stats;
        var price = PumpBalance.current(world.getServer()).quote(old.tick == tick ? old.credit : -1, old.prepaid);
        var source = worldPosition.relative(intake());
        distributing = true;
        try (var transfer = tx.openNested()) {
            var tank = storage(world, intake());
            var block = world.getBlockState(source);
            boolean drainBlock = tank == null;
            if (drainBlock && (max < FluidConstants.BUCKET || !fluid.equals(PumpSourceBlock.variant(world, source, block)))
                    || !drainBlock && !tank.supportsExtraction()) return 0;
            long limit = drainBlock ? FluidConstants.BUCKET : Math.min(max, PumpTariff.MAX_OFFER);
            long wanted = Math.max(0, price.charge(limit) - old.legacyFe);
            EnergyStorage supplier = null;
            long offered = 0;
            for (Direction side : FACES) {
                if (offered >= wanted) break;
                var neighbor = worldPosition.relative(side);
                if (!world.isLoaded(neighbor)) continue;
                var storage = EnergyStorage.SIDED.find(world, neighbor, side.getOpposite());
                if (storage == null || !storage.supportsExtraction()) continue;
                try (var quote = transfer.openNested()) {
                    long amount = storage.extract(wanted, quote);
                    if (amount > offered && amount <= wanted) {
                        offered = amount;
                        supplier = storage;
                    }
                }
            }
            long affordable = price.affordable(offered + old.legacyFe);
            long moved;
            if (drainBlock) {
                if (affordable < limit || !PumpSourceBlock.reserve(world, source, block, transfer)) return 0;
                moved = limit;
            } else {
                long request = Math.min(limit, affordable);
                if (request == 0) return 0;
                moved = tank.extract(fluid, request, transfer);
                if (moved <= 0 || moved > request) return 0;
            }
            long paid = price.charge(moved);
            // A supplier can disagree with its quote (e.g. it shares state with the source).
            // Abort the whole transfer instead of charging partial FE or delivering unpaid fluid.
            long external = Math.max(0, paid - old.legacyFe);
            if (external > 0 && (supplier == null || supplier.extract(external, transfer) != external)) return 0;
            account(transfer, tick, old, price, old.nextFace, moved, paid);
            transfer.commit();
            return moved;
        } finally {
            distributing = false;
        }
    }

    private void account(TransactionContext tx, long tick, PumpState old, PumpTariff price,
                         int nextFace, long moved, long paid) {
        accounting.updateSnapshots(tx);
        long credit = price.remainingCredit(moved, paid);
        stats = new PumpState(tick, price.fixed() ? -1 : credit, price.fixed() ? credit : 0, nextFace,
                (old.tick == tick ? old.moved : 0) + moved, (old.tick == tick ? old.spent : 0) + paid,
                old.legacyFe - (int) Math.min(old.legacyFe, paid));
    }

    private long pump(long offered, boolean internal, TransactionContext tx) {
        if (distributing || isRemoved() || !(level instanceof ServerLevel world)
                || !world.isLoaded(worldPosition) || world.getBlockEntity(worldPosition) != this) return 0;
        long tick = world.getGameTime();
        var old = stats;
        PumpTariff price = PumpBalance.current(world.getServer()).quote(old.tick == tick ? old.credit : -1, old.prepaid);
        long budget = price.affordable(Math.min(offered, price.charge(PumpTariff.MAX_OFFER)) + old.legacyFe);
        if (budget <= 0) return 0;
        Direction input = intake();
        var sourcePos = worldPosition.relative(input);
        if (!world.isLoaded(sourcePos)) return 0;
        distributing = true;
        try (var transfer = tx.openNested()) {
            var inputTank = storage(world, input);
            BlockState pickup = world.getBlockState(sourcePos);
            var sourceFluid = inputTank == null ? PumpSourceBlock.variant(world, sourcePos, pickup) : null;
            if (inputTank == null && sourceFluid == null || inputTank != null && !inputTank.supportsExtraction()) return 0;
            long limit = sourceFluid != null ? FluidConstants.BUCKET : budget;
            if (sourceFluid != null && (budget < limit || !PumpSourceBlock.reserve(world, sourcePos, pickup, transfer))) return 0;
            int nextFace = old.nextFace;
            long moved = 0;
            for (int i = 0; i < FACES.length && moved < limit; i++) {
                int index = (old.nextFace + i) % FACES.length;
                Direction face = FACES[index];
                if (!open(face)) continue;
                Storage<FluidVariant> sink = receiver(world, face, sourcePos);
                if (sink == null || sink == inputTank) continue;
                long remaining = limit - moved;
                long accepted = inputTank != null
                        ? StorageUtil.move(inputTank, sink, fluid -> true, remaining, transfer)
                        : sink.insert(sourceFluid, remaining, transfer);
                if (accepted < 0 || accepted > remaining) throw new IllegalStateException("Invalid pump delivery");
                if (accepted > 0) {
                    moved += accepted;
                    nextFace = (index + 1) % FACES.length;
                }
            }
            if (moved == 0 || sourceFluid != null && moved != limit) return 0;
            long paid = price.charge(moved);
            long external = Math.max(0, paid - old.legacyFe);
            // An energy insertion returning zero must not secretly move liquid. Only the
            // server tick can push against already-paid credit without a caller receipt.
            if (!internal && external == 0) return 0;
            account(transfer, tick, old, price, nextFace, moved, paid);
            transfer.commit();
            return external;
        } finally {
            distributing = false;
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("closed", closedMask);
        tag.putInt("nextOutlet", stats.nextFace);
        if (stats.legacyFe > 0) tag.putInt("energy", stats.legacyFe);
        if (stats.prepaid > 0) tag.putLong("fabricPrepaidDropletCredit", stats.prepaid);
        if (level != null && stats.tick == level.getGameTime()) {
            tag.putLong("deliveryTick", stats.tick);
            tag.putLong("fabricDropletCredit", stats.credit);
            tag.putLong("fabricMovedDroplets", stats.moved);
            tag.putLong("spentThisTick", stats.spent);
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        closedMask = tag.getInt("closed") & ((1 << FACES.length) - 1);
        int next = Math.floorMod(tag.getInt("nextOutlet"), FACES.length);
        int legacyFe = Math.max(0, tag.getInt("energy"));
        long storedCredit = tag.contains("fabricPrepaidDropletCredit")
                ? tag.getLong("fabricPrepaidDropletCredit")
                : (long) tag.getInt("prepaidMilliFe") * PumpTariff.DROPLETS_PER_MB;
        long prepaid = Math.clamp(storedCredit, 0, PumpTariff.FIXED_DENOMINATOR - 1);
        stats = tag.contains("deliveryTick") && tag.contains("fabricDropletCredit")
                ? new PumpState(tag.getLong("deliveryTick"), Math.clamp(tag.getLong("fabricDropletCredit"), -1, PumpTariff.FLOW_DENOMINATOR - 1 + (long) Integer.MAX_VALUE * PumpTariff.DROPLETS_PER_MB), prepaid,
                        next, Math.max(0L, tag.getLong("fabricMovedDroplets")), Math.max(0L, tag.getLong("spentThisTick")), legacyFe)
                : new PumpState(Long.MIN_VALUE, -1, prepaid, next, 0, 0, legacyFe);
    }

    @Override protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (closedMask == 0) return;
        var data = new CompoundTag();
        data.putInt("closed", closedMask);
        BlockEntity.addEntityType(data, getType());
        components.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(data));
    }
}
