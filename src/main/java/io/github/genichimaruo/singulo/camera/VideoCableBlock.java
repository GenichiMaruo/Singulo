package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.cable.SignalCableBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** 映像専用の配線。人工空パネル接続ケーブルや送電ケーブルとは接続しない。 */
public final class VideoCableBlock extends SignalCableBlock {

    public VideoCableBlock(Properties properties) {
        super(properties);
    }


    static boolean terminal(BlockState state) {
        return state.getBlock() instanceof CameraBlock || state.getBlock() instanceof CameraControllerBlock
                || state.getBlock() instanceof CameraRepeaterBlock || state.is(SinguloBlocks.SURVEILLANCE_SERVER.get())
                || state.is(SinguloBlocks.SPLIT_MONITOR.get());
    }

    @Override
    protected boolean connects(BlockState state) {
        return state.getBlock() instanceof VideoCableBlock || terminal(state);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this)) CameraNetwork.changed(level);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!next.is(this)) CameraNetwork.changed(level);
        super.onRemove(state, level, pos, next, moved);
    }
}
