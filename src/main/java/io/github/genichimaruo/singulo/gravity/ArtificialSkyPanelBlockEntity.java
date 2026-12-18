package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** 投影面を描画するためのブロックエンティティ。給電と空の種類はブロック状態で同期する。 */
public final class ArtificialSkyPanelBlockEntity extends RayleighPanelBlockEntity {
    private boolean restored;

    public ArtificialSkyPanelBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.ARTIFICIAL_SKY_PANEL.get(), pos, state);
    }

    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(getBlockPos()).inflate(1);
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        restored = true;
    }

    @Override
    public void onLoad() {
        // アンロード中に配線が切れると、受電器はこのパネルを見つけて消灯できない。
        // 保存していた空と向きは残し、点灯だけは今の配線から給電し直す。
        if (restored && level instanceof ServerLevel server && !isRemoved() && server.getBlockEntity(worldPosition) == this
                && getBlockState().getValue(ArtificialSkyPanelBlock.LIT)) {
            server.setBlock(worldPosition, getBlockState().setValue(ArtificialSkyPanelBlock.LIT, false),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            PanelTopology.changed(server, worldPosition);
        }
        restored = false;
        super.onLoad();
    }
}
