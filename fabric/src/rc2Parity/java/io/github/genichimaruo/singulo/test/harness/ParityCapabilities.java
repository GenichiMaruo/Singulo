package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.platform.capabilities.BlockCapability;
import java.util.function.BiFunction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Upstream suites reuse vanilla chest/sign types for different test subclasses.
 * A Fabric fallback runs alongside the vanilla provider and the other test classes. */
public final class ParityCapabilities {
    public <B extends BlockEntity, T, C> void registerBlockEntity(BlockCapability<T, C> capability,
            BlockEntityType<B> type, BiFunction<B, C, T> provider) {
        capability.lookup().registerFallback((level, pos, state, entity, side) -> {
            if (entity == null || entity.getType() != type) return null;
            @SuppressWarnings("unchecked") B fixture = (B) entity;
            return provider.apply(fixture, side);
        });
    }
}
