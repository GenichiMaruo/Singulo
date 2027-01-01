package io.github.genichimaruo.singulo.android;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Original ruin print platform; no block or block-entity ID is registered by this class. */
public class AndroidFabricatorBlock extends BaseEntityBlock {
    public static final MapCodec<AndroidFabricatorBlock> CODEC = simpleCodec(AndroidFabricatorBlock::new);

    public AndroidFabricatorBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    protected BlockEntityType<? extends AndroidFabricatorBlockEntity> fabricatorType() {
        return null; // Filled with the official registry when all three real variants and their memories ship.
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        var type = fabricatorType();
        return type == null ? null : type.create(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        var ownType = fabricatorType();
        return level.isClientSide || ownType == null ? null
                : createTickerHelper(type, ownType, AndroidFabricatorBlockEntity::serverTick);
    }
}
