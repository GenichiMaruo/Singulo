package io.github.genichimaruo.singulo.ruin.lab;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * レイリー散乱パネルのブロックエンティティ（描画は RayleighPanelRenderer、日差しは {@link RayleighSky}）。
 * 設計図から作ったものはパネル受電器から電力を受けて点く（GravityReceiverBlockEntity。1枚 20 FE/t、つながったパネル全体へ配る）。
 * 研究所の天井のものは研究所の中央動力炉で点く。
 */
public class RayleighPanelBlockEntity extends BlockEntity {
    /** クライアントのパネルが1枚でも変わると進む。隣とのつながりを毎フレーム調べ直さないための版番号。 */
    private static int revision;
    private int shape, shapeRevision = -1;

    /** 隣とのつながりを描画側の形式で覚える。パネルが増減・変化するまで計算し直さない。 */
    public final int shape(ToIntFunction<RayleighPanelBlockEntity> compute) {
        if (shapeRevision != revision) {
            shape = compute.applyAsInt(this);
            shapeRevision = revision;
        }
        return shape;
    }

    private void shapeChanged() {
        if (level != null && level.isClientSide) revision++;
    }

    public RayleighPanelBlockEntity(BlockPos pos, BlockState state) {
        this(SinguloBlockEntities.RAYLEIGH_PANEL.get(), pos, state);
    }

    protected RayleighPanelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void setBlockState(BlockState state) {
        boolean changed = getBlockState() != state;
        super.setBlockState(state);
        if (changed) shapeChanged();
        if (changed && level != null) RayleighSky.update(level, worldPosition, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        shapeChanged();
        if (level != null) {
            RayleighSky.update(level, worldPosition, getBlockState());
            // Reconcile saved block light with the current emission of both kinds of panel.
            level.getLightEngine().checkBlock(worldPosition);
        }
    }

    @Override
    public void onChunkUnloaded() {
        shapeChanged();
        if (level != null) RayleighSky.unregister(level, worldPosition);
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        shapeChanged();
        if (level != null) RayleighSky.unregister(level, worldPosition);
        super.setRemoved();
    }


    /** Keep the sky surface visible when its block reaches the edge of the camera frustum. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(1);
    }
}
