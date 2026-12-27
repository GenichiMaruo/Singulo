package io.github.genichimaruo.singulo.platform.capabilities;

import java.util.function.BiFunction;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Binds the RC2 registry table to Fabric. Invoked once at common initialization. */
public final class RegisterCapabilitiesEvent {
    public RegisterCapabilitiesEvent() {
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((be, level) -> Capabilities.invalidate(level, be.getBlockPos()));
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((be, level) -> Capabilities.invalidate(level, be.getBlockPos()));
    }

    public <B extends BlockEntity, T, C> void registerBlockEntity(BlockCapability<T, C> capability,
                                                               BlockEntityType<B> type, BiFunction<B, C, T> provider) {
        capability.bind(type, provider);
    }

    public <T, C> void registerBlock(BlockCapability<T, C> capability,
                                     BlockApiLookup.BlockApiProvider<T, C> provider, Block... blocks) {
        capability.bind(provider, blocks);
    }

    public <T> void registerItem(ItemCapability<T> capability, BiFunction<ItemStack, Void, T> provider, ItemLike... items) {
        capability.bind(provider, items);
    }
}
