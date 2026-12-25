package io.github.genichimaruo.singulo.fabric;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.function.Function;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import team.reborn.energy.api.EnergyStorage;

/** Disposable controller binding of RC1's multiblock_port. No local inventory or saved link. */
final class AcceleratorPort extends BlockEntity {
    interface Host extends Endpoint, ExtendedScreenHandlerFactory<BlockPos> {}

    interface Endpoint {
        boolean acceptsPort(BlockPos pos);
        EnergyStorage powerPort();
        Storage<ItemVariant> itemPort();
        default Storage<FluidVariant> fluidPort() { return null; }
        boolean hasPortOutput();
    }

    static Block block;
    private static BlockEntityType<AcceleratorPort> type;
    private BlockPos controller;

    static void register() {
        block = Accelerator.registerBlock("multiblock_port", new PortBlock());
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("multiblock_port"),
                FabricBlockEntityTypeBuilder.create(AcceleratorPort::new, block).build());
        EnergyStorage.SIDED.registerForBlockEntity((be, face) -> be.energy, type);
        ItemStorage.SIDED.registerForBlockEntity((be, face) -> be.items, type);
        FluidStorage.SIDED.registerForBlockEntity((be, face) -> be.fluid, type);
    }

    private static final class PortBlock extends Block implements EntityBlock {
        @Override protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos,
                                                               Player player, BlockHitResult hit) {
            return AcceleratorMenu.open(world, pos, player);
        }
        PortBlock() {
            super(Properties.of().mapColor(MapColor.SNOW).strength(3.0F, 6.0F)
                    .requiresCorrectToolForDrops().sound(SoundType.METAL));
        }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new AcceleratorPort(p, s); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return !l.isClientSide && type.equals(t) ? (world, p, state, be) -> ((AcceleratorPort) be).tick() : null;
        }
        @Override protected void onPlace(BlockState s, Level world, BlockPos pos, BlockState old, boolean moving) {
            super.onPlace(s, world, pos, old, moving);
            if (world.isClientSide || old.is(this)) return;
            for (var dir : Direction.Plane.HORIZONTAL) {
                var p = pos.relative(dir);
                if (world.hasChunkAt(p) && world.getBlockEntity(p) instanceof Accelerator a) a.invalidateRing();
            }
        }
    }

    private AcceleratorPort(BlockPos pos, BlockState state) { super(type, pos, state); }

    void unlink(BlockPos previous) {
        if (previous.equals(controller)) link(null);
    }

    void link(BlockPos pos) {
        if (java.util.Objects.equals(pos, controller)) return;
        controller = pos == null ? null : pos.immutable();
        int x = worldPosition.getX(), z = worldPosition.getZ();
        if (level.hasChunksAt(x - 1, z - 1, x + 1, z + 1)) level.updateNeighborsAt(worldPosition, block);
    }

    Endpoint owner() {
        if (isRemoved() || controller == null || level == null || !level.hasChunkAt(controller)
                || !level.hasChunkAt(worldPosition) || level.getBlockEntity(worldPosition) != this) return null;
        return level.getBlockEntity(controller) instanceof Endpoint a && a.acceptsPort(worldPosition) ? a : null;
    }

    // Cached lookups remain valid across formation changes. Never hand out a raw controller view.
    private final Storage<ItemVariant> items = new Relay<>(Endpoint::itemPort, ItemVariant.blank());
    private final Storage<FluidVariant> fluid = new Relay<>(Endpoint::fluidPort, FluidVariant.blank());
    private final EnergyStorage energy = new EnergyStorage() {
        @Override public boolean supportsInsertion() { return owner() != null; }
        @Override public boolean supportsExtraction() { return false; }
        @Override public long insert(long max, TransactionContext tx) {
            var a = owner();
            return a == null ? 0 : a.powerPort().insert(max, tx);
        }
        @Override public long extract(long max, TransactionContext tx) { return 0; }
        @Override public long getAmount() { var a = owner(); return a == null ? 0 : a.powerPort().getAmount(); }
        @Override public long getCapacity() { var a = owner(); return a == null ? 0 : a.powerPort().getCapacity(); }
    };

    private final class Relay<T> implements Storage<T> {
        private final Function<Endpoint, Storage<T>> storage;
        private final T blank;
        Relay(Function<Endpoint, Storage<T>> storage, T blank) { this.storage = storage; this.blank = blank; }

        private Storage<T> delegate() {
            var a = owner();
            return a == null ? null : storage.apply(a);
        }

        @Override public boolean supportsInsertion() {
            var source = delegate();
            return source != null && source.supportsInsertion();
        }
        @Override public boolean supportsExtraction() {
            var source = delegate();
            return source != null && source.supportsExtraction();
        }
        @Override public long insert(T v, long max, TransactionContext tx) {
            var source = delegate();
            return source == null ? 0 : source.insert(v, max, tx);
        }
        @Override public long extract(T v, long max, TransactionContext tx) {
            var source = delegate();
            return source == null ? 0 : source.extract(v, max, tx);
        }
        @Override public Iterator<StorageView<T>> iterator() {
            var a = owner();
            var source = a == null ? null : storage.apply(a);
            if (source == null) return Collections.emptyIterator();
            var views = new ArrayList<StorageView<T>>();
            for (var view : source) views.add(new StorageView<>() {
                @Override public boolean isResourceBlank() { return owner() != a || view.isResourceBlank(); }
                @Override public T getResource() { return owner() == a ? view.getResource() : blank; }
                @Override public long getAmount() { return owner() == a ? view.getAmount() : 0; }
                @Override public long getCapacity() { return owner() == a ? view.getCapacity() : 0; }
                @Override public long extract(T v, long max, TransactionContext tx) {
                    return owner() == a ? view.extract(v, max, tx) : 0;
                }
            });
            return views.iterator();
        }
    }

    void tick() {
        if ((level.getGameTime() + worldPosition.asLong()) % 8 != 0) return;
        var a = owner();
        if (a == null || !a.hasPortOutput()) return;
        // The controller's sided stock allows extraction only from its product slots.
        for (var dir : Direction.values()) {
            var target = worldPosition.relative(dir);
            if (target.equals(controller) || !level.hasChunkAt(target)) continue;
            var state = level.getBlockState(target);
            if (state.is(Accelerator.tube) || state.is(Accelerator.magnet)) continue;
            if (level.getBlockEntity(target) instanceof AcceleratorPort other) {
                var dest = other.owner();
                if (dest == null || dest == a) continue;
            }
            var sink = ItemStorage.SIDED.find(level, target, dir.getOpposite());
            if (sink != null) StorageUtil.move(items, sink, v -> true, 128, null);
        }
    }
}
