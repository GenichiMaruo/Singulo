package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;

/** 同じ全天球カメラを複数の部屋で使えるよう、投影角と画質は制御盤ごとに保存する。 */
public final class CameraControllerBlockEntity extends CameraSettingsBlockEntity {
    public static final int RANGE = 64;
    public static final int MAX_QUALITY = 2;
    @Nullable private BlockPos cameraPos;
    private int roll;
    private int quality;

    public CameraControllerBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.CAMERA_CONTROLLER.get(), pos, state);
    }

    public boolean panoramic() { return getBlockState().getBlock() instanceof CameraControllerBlock block && block.panoramic(); }
    @Nullable public BlockPos cameraPos() { return preview == null ? cameraPos : preview.camera(); }
    public int roll() { return preview == null ? roll : preview.roll(); }
    /** 人工空パネルの画質。0 は標準、1 は高画質、2 は最高画質。 */
    public int quality() { return quality; }

    void configure(@Nullable BlockPos camera, int yaw, int pitch, int roll) {
        configure(camera, yaw, pitch, roll, 0);
    }

    void configure(@Nullable BlockPos camera, int yaw, int pitch, int roll, int quality) {
        quality = Mth.clamp(quality, 0, MAX_QUALITY);
        if (camera == null || !panoramic()) yaw = pitch = roll = quality = 0;
        if (Objects.equals(cameraPos, camera) && this.yaw == yaw && this.pitch == pitch
                && this.roll == roll && this.quality == quality) return;
        cameraPos = camera == null ? null : camera.immutable();
        this.yaw = yaw;
        this.pitch = pitch;
        this.roll = roll;
        this.quality = quality;
        sync();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (cameraPos != null) tag.putLong("Camera", cameraPos.asLong());
        tag.putInt("Roll", roll);
        if (quality != 0) tag.putInt("Quality", quality);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        cameraPos = tag.getLong("Camera").isPresent() ? BlockPos.of(tag.getLongOr("Camera", 0L)) : null;
        // 中継器や配線はチャンク読み込み順に依存するため、圏外でも接続先を保持する。
        roll = Mth.clamp(tag.getIntOr("Roll", 0), -180, 180);
        quality = cameraPos != null && panoramic() ? Mth.clamp(tag.getIntOr("Quality", 0), 0, MAX_QUALITY) : 0;
    }
}
