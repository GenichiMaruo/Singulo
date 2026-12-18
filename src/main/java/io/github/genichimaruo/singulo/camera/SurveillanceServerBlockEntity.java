package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** 一括設定に使う送信距離・権限・名簿を保存する。 */
public final class SurveillanceServerBlockEntity extends CameraSettingsBlockEntity {
    public SurveillanceServerBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.SURVEILLANCE_SERVER.get(), pos, state);
    }
}
