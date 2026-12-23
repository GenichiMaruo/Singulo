package io.github.genichimaruo.singulo.camera;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.fabric.SignalCableBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A video cable has no energy or fluid transport capability. */
public final class VideoCableBlock extends SignalCableBlock {
    private static final MapCodec<VideoCableBlock> CODEC = simpleCodec(VideoCableBlock::new);

    public VideoCableBlock(Properties properties) {
        super(properties);
    }

    @Override protected MapCodec<VideoCableBlock> codec() { return CODEC; }

    @Override
    protected boolean connects(BlockState neighbor) {
        return neighbor.getBlock() instanceof VideoCableBlock || CameraNetwork.terminal(neighbor);
    }
}
