package io.github.genichimaruo.singulo.gravity;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.cable.SignalCableBlock;
import io.github.genichimaruo.singulo.camera.CameraControllerBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** 人工空の切り替えとパネル受電器の給電を中継する。ケーブル自身は電力を受け取らない。 */
public final class SkyPanelCableBlock extends SignalCableBlock {
    private static final MapCodec<SkyPanelCableBlock> CODEC = simpleCodec(SkyPanelCableBlock::new);

    public SkyPanelCableBlock(Properties properties) {
        super(properties);
    }

    @Override protected MapCodec<SkyPanelCableBlock> codec() { return CODEC; }

    static boolean carriesPower(BlockState neighbor) {
        return neighbor.getBlock() instanceof SkyPanelCableBlock || neighbor.getBlock() instanceof ArtificialSkyPanelBlock
                || neighbor.getBlock() instanceof GravityReceiverBlock;
    }

    @Override
    protected boolean connects(BlockState neighbor) {
        return carriesPower(neighbor) || neighbor.getBlock() instanceof CameraControllerBlock controller && controller.panoramic();
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this)) PanelTopology.changed(level, pos);
    }

    @Override
    public void beforeEntityRemoval(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!next.is(this)) PanelTopology.changed(level, pos);
        super.beforeEntityRemoval(state, level, pos, next, moved);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        ArtificialSkyPanelBlock.joinSkies(level, pos, placer);
    }
}
