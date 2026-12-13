package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.machine.SimpleMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;

/** Packs retained output and progress as vanilla BlockEntityTag on 1.20.1. */
public final class StrangeMatterCollectorBlock extends SimpleMachineBlock<StrangeMatterCollectorBlockEntity> {
    public StrangeMatterCollectorBlock(Properties properties) {
        super(properties, SinguloBlockEntities.STRANGE_MATTER_COLLECTOR,
                StrangeMatterCollectorBlockEntity::new, StrangeMatterCollectorBlockEntity::serverTick);
    }

    @Override
    public java.util.List<net.minecraft.world.item.ItemStack> getDrops(
            net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        var drops = super.getDrops(state, params);
        if (params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY)
                instanceof StrangeMatterCollectorBlockEntity be) {
            var tag = be.packedData();
            if (tag != null) for (var stack : drops) if (stack.is(asItem())) {
                net.minecraft.world.item.BlockItem.setBlockEntityData(stack, be.getType(), tag.copy());
            }
        }
        return drops;
    }
}
