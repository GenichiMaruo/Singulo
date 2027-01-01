package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.ShieldTower;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** A directional controller owns its selected camera position; monitors never save a duplicate link. */
public final class CameraControllerBlockEntity extends CameraBlockEntity {
    private static final int MAX_QUALITY = 2;
    private BlockPos cameraPos;
    private int projectionYaw, projectionPitch, roll, quality;

    record Projection(BlockPos source, int yaw, int pitch, int roll, int quality) {}

    CameraControllerBlockEntity(BlockEntityType<CameraControllerBlockEntity> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override public boolean panoramic() {
        return getBlockState().getBlock() instanceof CameraControllerBlock controller && controller.panoramic();
    }

    public boolean select(ServerPlayer actor, BlockPos targetPos, int yaw, int pitch) {
        return select(actor, targetPos, yaw, pitch, 0, 0);
    }

    boolean canControl(ServerPlayer actor) {
        return editableBy(actor) && canView(actor) && canOperate(actor);
    }

    /** Trusted-server operation only; validate the live block and both endpoints on every apply. */
    boolean select(ServerPlayer actor, BlockPos targetPos, int yaw, int pitch, int roll, int quality) {
        boolean panorama = panoramic();
        int maxYaw = panorama ? 180 : 90;
        if (!canControl(actor)
                || yaw < -maxYaw || yaw > maxYaw || pitch < -90 || pitch > 90
                || roll < -180 || roll > 180 || quality < 0 || quality > MAX_QUALITY
                || !panorama && (roll != 0 || quality != 0)) return false;
        if (targetPos != null) {
            var level = actor.serverLevel();
            if (level.isOutsideBuildHeight(targetPos) || !level.isLoaded(targetPos)
                    || !(level.getBlockEntity(targetPos) instanceof CameraBlockEntity target)
                    || !canControlSource(actor, target) || !CameraNetwork.canOperate(actor, this, target)) return false;
            if (!panorama) target.aim(yaw, pitch);
        }
        if (!panorama || targetPos == null) yaw = pitch = roll = quality = 0;
        if (!Objects.equals(targetPos, cameraPos) || projectionYaw != yaw || projectionPitch != pitch
                || this.roll != roll || this.quality != quality) {
            cameraPos = targetPos == null ? null : targetPos.immutable();
            projectionYaw = yaw;
            projectionPitch = pitch;
            this.roll = roll;
            this.quality = quality;
            sync();
        }
        return true;
    }

    boolean canControlSource(ServerPlayer actor, CameraBlockEntity source) {
        var level = actor.serverLevel();
        var pos = source.getBlockPos();
        return source.getBlockState().getBlock() instanceof CameraBlock
                && source.panoramic() == panoramic() && level.isLoaded(pos)
                && source.canView(actor) && source.canOperate(actor)
                && level.mayInteract(actor, pos) && !ShieldTower.locked(level, pos, actor);
    }

    boolean hasSelection() { return cameraPos != null; }

    CameraBlockEntity visibleSource(ServerPlayer viewer) {
        return panoramic() ? null : selectedSource(viewer);
    }

    Projection projectionFor(ServerPlayer viewer) {
        var camera = panoramic() ? selectedSource(viewer) : null;
        return camera == null ? null : new Projection(camera.getBlockPos(), projectionYaw, projectionPitch, roll, quality);
    }

    CameraControlSession.Selection selectionFor(CameraBlockEntity camera) {
        return panoramic()
                ? new CameraControlSession.Selection(camera.getBlockPos(), projectionYaw, projectionPitch, roll, quality)
                : new CameraControlSession.Selection(camera.getBlockPos(), camera.yaw(), camera.pitch(), 0, 0);
    }

    CameraBlockEntity selectedSource(ServerPlayer viewer) {
        if (viewer == null || cameraPos == null || !canView(viewer)) return null;
        var level = viewer.serverLevel();
        if (level.isOutsideBuildHeight(cameraPos) || !level.isLoaded(cameraPos)
                || !(level.getBlockEntity(cameraPos) instanceof CameraBlockEntity target)
                || target.panoramic() != panoramic() || !CameraNetwork.canView(viewer, this, target)) return null;
        return target;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (cameraPos != null) tag.putLong("Camera", cameraPos.asLong());
        if (panoramic()) {
            tag.putInt("Yaw", projectionYaw);
            tag.putInt("Pitch", projectionPitch);
        }
        tag.putInt("Roll", roll);
        if (quality != 0) tag.putInt("Quality", quality);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        // Do not discard a valid selection solely because chunks load in a different order.
        cameraPos = tag.contains("Camera", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("Camera")) : null;
        boolean projected = cameraPos != null && panoramic();
        projectionYaw = projected ? Mth.clamp(tag.getInt("Yaw"), -180, 180) : 0;
        projectionPitch = projected ? Mth.clamp(tag.getInt("Pitch"), -90, 90) : 0;
        roll = projected ? Mth.clamp(tag.getInt("Roll"), -180, 180) : 0;
        quality = projected ? Mth.clamp(tag.getInt("Quality"), 0, MAX_QUALITY) : 0;
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        // A tracked controller is not permission to learn its linked source coordinate.
        tag.remove("Camera");
        if (panoramic()) {
            tag.remove("Yaw");
            tag.remove("Pitch");
            tag.remove("Roll");
            tag.remove("Quality");
        }
        return tag;
    }
}
