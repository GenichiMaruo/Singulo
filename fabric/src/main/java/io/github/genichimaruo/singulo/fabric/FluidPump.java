package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;

import java.util.EnumMap;

/** Powered, directional fluid forwarding. Charges are only accepted against delivery. */
final class FluidPump extends BlockEntity {
    private static final Direction[] FACES = Direction.values();
    private final EnumMap<Direction, BlockApiCache<Storage<FluidVariant>, Direction>> neighbors = new EnumMap<>(Direction.class);
    private final PowerInput energy = new PowerInput();
    private final Accounting accounting = new Accounting();
    private boolean distributing;
    private int closedMask;
    private PumpState stats = new PumpState(Long.MIN_VALUE, -1, 0, 0, 0);

    private record PumpState(long tick, long credit, int nextFace, long moved, long spent) {}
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

    EnergyStorage energy() { return energy; }

    final class PowerInput implements EnergyStorage {
        @Override public long insert(long offered, TransactionContext tx) { return pump(offered, tx); }
        @Override public long extract(long offered, TransactionContext tx) { return 0; }
        @Override public long getAmount() { return 0; }
        @Override public long getCapacity() { return 0; }
        @Override public boolean supportsExtraction() { return false; }
    }

    private @Nullable Storage<FluidVariant> storage(ServerLevel world, Direction face) {
        BlockPos pos = worldPosition.relative(face);
        if (!world.isLoaded(pos)) return null;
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

    private long pump(long offered, TransactionContext tx) {
        if (offered <= 0 || distributing || isRemoved() || !(level instanceof ServerLevel world)
                || !world.isLoaded(worldPosition) || world.getBlockEntity(worldPosition) != this) return 0;
        long tick = world.getGameTime();
        var old = stats;
        PumpTariff price = PumpTariff.fromCredit(old.tick == tick ? old.credit : -1);
        long budget = price.affordable(offered);
        if (budget <= 0) return 0;
        Direction input = intake();
        var sourcePos = worldPosition.relative(input);
        if (!world.isLoaded(sourcePos)) return 0;
        distributing = true;
        try (var transfer = tx.openNested()) {
            var inputTank = storage(world, input);
            BlockState pickup = world.getBlockState(sourcePos);
            var sourceFluid = inputTank == null ? PumpSourceBlock.variant(pickup) : null;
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
            // A zero receipt tells a caller it delivered no energy. It must not secretly move liquid.
            if (paid == 0) return 0;
            accounting.updateSnapshots(transfer);
            stats = new PumpState(tick, price.remainingCredit(moved, paid), nextFace,
                    (old.tick == tick ? old.moved : 0) + moved, (old.tick == tick ? old.spent : 0) + paid);
            transfer.commit();
            return paid;
        } finally {
            distributing = false;
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("closed", closedMask);
        tag.putInt("nextOutlet", stats.nextFace);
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
        stats = tag.contains("deliveryTick") && tag.contains("fabricDropletCredit")
                ? new PumpState(tag.getLong("deliveryTick"), Math.clamp(tag.getLong("fabricDropletCredit"), 0, PumpTariff.RATE_DENOMINATOR - 1),
                        next, Math.max(0L, tag.getLong("fabricMovedDroplets")), Math.max(0L, tag.getLong("spentThisTick")))
                : new PumpState(Long.MIN_VALUE, -1, next, 0, 0);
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
