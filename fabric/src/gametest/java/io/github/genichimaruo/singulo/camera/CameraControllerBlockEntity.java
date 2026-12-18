package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.ShieldTower;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/** A directional controller owns its selected camera position; monitors never save a duplicate link. */
public final class CameraControllerBlockEntity extends CameraBlockEntity {
    private BlockPos cameraPos;

    public CameraControllerBlockEntity(BlockPos pos, BlockState state) {
        super(CameraTransportGameTestRegistration.CAMERA_CONTROLLER_ENTITY, pos, state);
    }

    /** The only mutating remote-route operation in this slice. No direct player packets. */
    public boolean select(ServerPlayer actor, BlockPos targetPos, int yaw, int pitch) {
        if (!editableBy(actor) || !canView(actor) || !canOperate(actor)
                || yaw < -90 || yaw > 90 || pitch < -90 || pitch > 90) return false;
        if (targetPos != null) {
            var level = actor.serverLevel();
            if (!level.isLoaded(targetPos) || !level.mayInteract(actor, targetPos)
                    || ShieldTower.locked(level, targetPos, actor)
                    || !(level.getBlockEntity(targetPos) instanceof CameraBlockEntity target)
                    || target.panoramic() || !CameraNetwork.canOperate(actor, this, target)) return false;
            target.aim(yaw, pitch);
        }
        if (!Objects.equals(targetPos, cameraPos)) {
            cameraPos = targetPos == null ? null : targetPos.immutable();
            sync();
        }
        return true;
    }

    boolean hasSelection() { return cameraPos != null; }

    CameraBlockEntity visibleSource(ServerPlayer viewer) {
        if (viewer == null || cameraPos == null || !canView(viewer)) return null;
        var level = viewer.serverLevel();
        if (!level.isLoaded(cameraPos) || !(level.getBlockEntity(cameraPos) instanceof CameraBlockEntity target)
                || !CameraNetwork.canView(viewer, this, target)) return null;
        return target;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (cameraPos != null) tag.putLong("Camera", cameraPos.asLong());
        tag.putInt("Roll", 0);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        // Do not discard a valid selection solely because chunks load in a different order.
        cameraPos = tag.contains("Camera", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("Camera")) : null;
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        // A tracked controller is not permission to learn its linked source coordinate.
        tag.remove("Camera");
        return tag;
    }
}
