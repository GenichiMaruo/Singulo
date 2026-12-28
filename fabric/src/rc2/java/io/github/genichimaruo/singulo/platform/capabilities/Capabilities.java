package io.github.genichimaruo.singulo.platform.capabilities;

import io.github.genichimaruo.singulo.platform.energy.IEnergyStorage;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandlerItem;
import io.github.genichimaruo.singulo.platform.items.IItemHandler;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class Capabilities {
    private Capabilities() {}

    public static final class EnergyStorage {
        public static final BlockCapability<IEnergyStorage, Direction> BLOCK = new BlockCapability.Mapped<>(
                "energy", IEnergyStorage.class, team.reborn.energy.api.EnergyStorage.SIDED,
                EnergyBridge::new, EnergyBridge.External::new);
        public static final ItemCapability<IEnergyStorage> ITEM = new ItemCapability<>("item_energy", IEnergyStorage.class,
                team.reborn.energy.api.EnergyStorage.ITEM, EnergyBridge::foreignItem, EnergyBridge.ItemPort::new);
    }

    public static final class FluidHandler {
        public static final BlockCapability<IFluidHandler, Direction> BLOCK = new BlockCapability.Mapped<>(
                "fluid", IFluidHandler.class, FluidStorage.SIDED, FluidBridge::new, FluidBridge::external);
        public static final ItemCapability<IFluidHandlerItem> ITEM = new ItemCapability<>("item_fluid", IFluidHandlerItem.class,
                FluidStorage.ITEM, FluidBridge::foreignItem, FluidBridge.ItemPort::new);
    }

    public static final class ItemHandler {
        public static final BlockCapability<IItemHandler, Direction> BLOCK = new BlockCapability.Mapped<>(
                "items", IItemHandler.class, ItemStorage.SIDED, ItemBridge::new, ItemBridge::external);
    }

    public static <T> T get(ItemStack stack, ItemCapability<T> capability) { return capability.find(stack); }

    static boolean connected(LoadedChunks.Target target) {
        return target.entity() == null ? target.connected() : connected(target.entity());
    }

    /** Do not revive removed entities or load chunks just to validate a retained port. */
    static boolean connected(BlockEntity entity) {
        var level = entity.getLevel();
        if (level == null || entity.isRemoved()) return false;
        var pos = entity.getBlockPos();
        var chunk = LoadedChunks.get(level, pos);
        return chunk != null && chunk.getBlockEntities().get(pos) == entity;
    }

    public static <T> T get(Level level, BlockCapability<T, Void> capability, BlockPos pos) {
        return get(level, capability, pos, null);
    }

    public static <T, C> T get(Level level, BlockCapability<T, C> capability, BlockPos pos, C side) {
        var target = LoadedChunks.target(level, pos);
        if (target == null) return null;
        T port = capability.find(level, pos, target.state(), target.entity(), side);
        return target.connected() ? port : null;
    }

    public static <T, C> T get(Level level, BlockCapability<T, C> capability, BlockPos pos,
                               BlockState state, BlockEntity be, C side) {
        if (be != null && be.isRemoved() || !LoadedChunks.at(level, pos)) return null;
        return capability.find(level, pos, state, be, side);
    }

    public static <T> T get(Level level, BlockCapability<T, Void> capability, BlockPos pos, BlockState state, BlockEntity be) {
        return get(level, capability, pos, state, be, null);
    }

    // Server-thread only. A cache never keeps a level or its owner alive via an invalidation listener.
    // Neighbor notifications are frequent. An unwatched block needs only a primitive key lookup.
    private static final Map<ServerLevel, Long2ObjectOpenHashMap<ArrayList<WeakReference<ICapabilityInvalidationListener>>>> WATCHERS =
            new WeakHashMap<>();

    public static void registerListener(ServerLevel level, BlockPos pos, ICapabilityInvalidationListener listener) {
        var entries = WATCHERS.computeIfAbsent(level, ignored -> new Long2ObjectOpenHashMap<>());
        long key = pos.asLong();
        var listeners = entries.get(key);
        if (listeners == null) {
            listeners = new ArrayList<>();
            entries.put(key, listeners);
        } else listeners.removeIf(ref -> ref.get() == null);
        listeners.add(new WeakReference<>(listener));
    }

    public static void invalidate(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        var entries = WATCHERS.get(server);
        if (entries == null) return;
        // Detach this batch. A nested update must not re-enter the same callbacks or
        // discard replacement listeners installed by a callback.
        long key = pos.asLong();
        var listeners = entries.remove(key);
        if (listeners == null) return;
        listeners.removeIf(ref -> {
            var listener = ref.get();
            return listener == null || !listener.onInvalidate();
        });
        if (!listeners.isEmpty()) {
            var added = entries.putIfAbsent(key, listeners);
            if (added != null) added.addAll(listeners);
        }
    }
}
