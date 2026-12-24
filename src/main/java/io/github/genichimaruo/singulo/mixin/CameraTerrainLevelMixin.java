package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.CameraFeeds;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 監視カメラの地形を、変化したセクションだけ組み直す。描画modが LevelRenderer を置き換えても届くように、ワールド側で受ける。 */
@Mixin(ClientLevel.class)
public abstract class CameraTerrainLevelMixin {
    @Inject(method = "sendBlockUpdated", at = @At("HEAD"))
    private void singulo$blockUpdated(BlockPos pos, BlockState from, BlockState to, int flags, CallbackInfo ci) {
        CameraFeeds.blockChanged((ClientLevel) (Object) this, pos);
    }

    @Inject(method = "setBlocksDirty", at = @At("HEAD"))
    private void singulo$blockDirty(BlockPos pos, BlockState from, BlockState to, CallbackInfo ci) {
        CameraFeeds.blockChanged((ClientLevel) (Object) this, pos);
    }

    @Inject(method = "setSectionDirtyWithNeighbors", at = @At("HEAD"))
    private void singulo$sectionDirty(int sx, int sy, int sz, CallbackInfo ci) {
        for (int x = sx - 1; x <= sx + 1; x++) {
            for (int y = sy - 1; y <= sy + 1; y++) {
                for (int z = sz - 1; z <= sz + 1; z++) CameraFeeds.sectionChanged((ClientLevel) (Object) this, x, y, z);
            }
        }
    }

    /** 26.1.2 はチャンクの光が届いたとき、セクションの範囲で知らせる。 */
    @Inject(method = "setSectionRangeDirty", at = @At("HEAD"))
    private void singulo$rangeDirty(int x0, int y0, int z0, int x1, int y1, int z1, CallbackInfo ci) {
        CameraFeeds.sectionsChanged((ClientLevel) (Object) this, x0, y0, z0, x1, y1, z1);
    }
}
