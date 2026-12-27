package io.github.genichimaruo.singulo.platform.capabilities;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Native Fabric lookups for Singulo's custom faces and the standard transfer APIs. */
public class BlockCapability<T, C> {
    private final BlockApiLookup<T, C> lookup;

    private BlockCapability(ResourceLocation id, Class<T> type, Class<C> context) {
        lookup = BlockApiLookup.get(id, type, context);
    }

    public static <T> BlockCapability<T, Void> createVoid(ResourceLocation id, Class<T> type) {
        return new BlockCapability<>(id, type, Void.class);
    }

    public static <T> BlockCapability<T, Direction> createSided(ResourceLocation id, Class<T> type) {
        return new BlockCapability<>(id, type, Direction.class);
    }

    public final BlockApiLookup<T, C> lookup() { return lookup; }

    T find(Level level, BlockPos pos, BlockState state, BlockEntity be, C side) {
        return lookup.find(level, pos, state, be, side);
    }

    <B extends BlockEntity> void bind(BlockEntityType<B> type, BiFunction<B, C, T> provider) {
        lookup.registerForBlockEntity(provider, type);
    }

    void bind(BlockApiLookup.BlockApiProvider<T, C> provider, Block... blocks) {
        lookup.registerForBlocks(provider, blocks);
    }

    @FunctionalInterface
    interface Adapter<A, T> {
        T wrap(A storage, BlockState state, BlockEntity entity);
    }

    /** Machine to machine uses the original port, retaining route identity and specialized interfaces. */
    static final class Mapped<T, A> extends BlockCapability<T, Direction> {
        private final BlockApiLookup<A, Direction> fabric;
        private final Function<Supplier<T>, A> export;
        private final Adapter<A, T> adapt;

        Mapped(String name, Class<T> type, BlockApiLookup<A, Direction> fabric,
               Function<Supplier<T>, A> export, Adapter<A, T> adapt) {
            super(ResourceLocation.fromNamespaceAndPath("singulo", name), type, Direction.class);
            this.fabric = fabric;
            this.export = export;
            this.adapt = adapt;
        }

        @Override T find(Level level, BlockPos pos, BlockState state, BlockEntity be, Direction side) {
            T internal = super.find(level, pos, state, be, side);
            // A closed Singulo face must stay closed, even if the block implements Container.
            if (internal != null || lookup().getProvider(state.getBlock()) != null) return internal;
            A provided = fabric.find(level, pos, state, be, side);
            return provided == null ? null : adapt.wrap(provided, state, be);
        }

        private static boolean connected(BlockEntity be) {
            // A native storage may be retained across a ticket change before the unload event arrives.
            var level = be.getLevel();
            return !be.isRemoved() && level != null && LoadedChunks.at(level, be.getBlockPos());
        }

        @Override <B extends BlockEntity> void bind(BlockEntityType<B> type, BiFunction<B, Direction, T> provider) {
            super.bind(type, provider);
            fabric.registerForBlockEntity((be, side) -> {
                if (!connected(be) || provider.apply(be, side) == null) return null;
                return export.apply(() -> connected(be) ? provider.apply(be, side) : null);
            }, type);
        }

        @Override void bind(BlockApiLookup.BlockApiProvider<T, Direction> provider, Block... blocks) {
            super.bind(provider, blocks);
            fabric.registerForBlocks((level, pos, state, be, side) -> {
                BlockPos at = pos.immutable();
                if (provider.find(level, at, state, be, side) == null) return null;
                return export.apply(() -> LoadedChunks.state(level, at) != state ? null
                        : provider.find(level, at, state, be, side));
            }, blocks);
        }
    }
}
