package io.github.genichimaruo.singulo.platform.capabilities;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Cache both hits and misses until a block, block entity, or side setting changes. */
public final class BlockCapabilityCache<T, C> implements ICapabilityInvalidationListener {
    private final BlockCapability<T, C> capability;
    private final ServerLevel level;
    private final BlockPos pos;
    private final C context;
    private final BooleanSupplier valid;
    private final Runnable changed;
    private T value;
    private boolean resolved;
    private boolean notifying;
    private long revision;

    private BlockCapabilityCache(BlockCapability<T, C> capability, ServerLevel level, BlockPos pos, C context,
                                 BooleanSupplier valid, Runnable changed) {
        this.capability = capability;
        this.level = level;
        this.pos = pos.immutable();
        this.context = context;
        this.valid = valid;
        this.changed = changed;
        Capabilities.registerListener(level, this.pos, this);
    }

    public static <T, C> BlockCapabilityCache<T, C> create(BlockCapability<T, C> capability, ServerLevel level,
                                                         BlockPos pos, C context, BooleanSupplier valid, Runnable changed) {
        return new BlockCapabilityCache<>(capability, level, pos, context, valid, changed);
    }

    public static <T, C> BlockCapabilityCache<T, C> create(BlockCapability<T, C> capability, ServerLevel level,
                                                         BlockPos pos, C context) {
        return create(capability, level, pos, context, () -> true, () -> {});
    }

    public ServerLevel level() { return level; }
    public BlockPos pos() { return pos; }
    public boolean isResolved() { return resolved; }

    public T getCapability() {
        if (notifying || !valid.getAsBoolean() || !LoadedChunks.at(level, pos)) return null;
        if (!resolved) {
            long before = revision;
            T found = Capabilities.get(level, capability, pos, context);
            if (before != revision || !valid.getAsBoolean()) return null;
            value = found;
            resolved = true;
        }
        return value;
    }

    @Override public boolean onInvalidate() {
        revision++;
        boolean previous = resolved;
        value = null;
        resolved = false;
        if (!valid.getAsBoolean()) return false;
        if (previous) {
            notifying = true;
            try {
                changed.run();
            } finally {
                notifying = false;
            }
        }
        return true;
    }
}
