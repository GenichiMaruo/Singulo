package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** 投影面を描画するためのブロックエンティティ。給電と空の種類はブロック状態で同期する。 */
public final class ArtificialSkyPanelBlockEntity extends RayleighPanelBlockEntity {
    public ArtificialSkyPanelBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.ARTIFICIAL_SKY_PANEL.get(), pos, state);
    }
}
