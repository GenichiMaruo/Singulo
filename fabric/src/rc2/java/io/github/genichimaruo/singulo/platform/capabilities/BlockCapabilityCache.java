package io.github.genichimaruo.singulo.platform.capabilities;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Cache stable faces until invalidation. Resolve replaceable Fabric ports once per operation. */
public final class BlockCapabilityCache<T, C> implements ICapabilityInvalidationListener {
    private final BlockCapability<T, C> capability;
    private final ServerLevel level;
    private final BlockPos pos;
    private final C context;
    private final BooleanSupplier valid;
    private final Runnable changed;
    private T value;
    private boolean resolved;
    private boolean reusable;
    private long operation;
    private boolean resolving;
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
    public boolean reusable() { return resolved && reusable; }
    public boolean current(T expected) {
        return resolved && value == expected && !resolving && !notifying && valid.getAsBoolean() && LoadedChunks.at(level, pos);
    }

    public T getCapability() {
        return getCapability(operation + 1);
    }

    /** Keep one identity between quoting and charging a device, even for native
     * providers that return a new wrapper on every lookup. */
    public T getCapability(long operation) {
        if (resolving || notifying || !valid.getAsBoolean()) return null;
        if (resolved && (reusable || this.operation == operation)) return LoadedChunks.at(level, pos) ? value : null;
        return resolve(operation, true);
    }

    /** A payment callback can switch a native connector to another network without
     * replacing its block. Use the live face, keeping the quoted identity for this route. */
    public T forTransfer(T quoted) {
        if (!current(quoted)) return null;
        return reusable ? quoted : resolve(operation, false);
    }

    private T resolve(long operation, boolean remember) {
        resolving = true;
        try {
            long before = revision;
            var target = LoadedChunks.target(level, pos);
            if (target == null) return null;
            T found = capability.find(level, pos, target.state(), target.entity(), context);
            if (before != revision || !target.connected() || !valid.getAsBoolean()) return null;
            if (remember) {
                value = found;
                reusable = capability.reusable(target.state(), found);
                this.operation = operation;
                resolved = true;
            }
            return found;
        } finally {
            resolving = false;
        }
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
