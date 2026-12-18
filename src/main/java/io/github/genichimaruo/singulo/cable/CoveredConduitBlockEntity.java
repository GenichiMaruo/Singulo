package io.github.genichimaruo.singulo.cable;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/** カバーの保存・同期・発光。信号線はカバーだけを持ち、電線とパイプは流量の同期を追加する。 */
public class CoveredConduitBlockEntity extends BlockEntity implements ConduitCover.Holder {
    @Nullable private BlockState coverState;

    public CoveredConduitBlockEntity(BlockPos pos, BlockState state) {
        this(SinguloBlockEntities.SIGNAL_CABLE.get(), pos, state);
    }

    protected CoveredConduitBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    @Nullable
    public BlockState coverState() {
        return coverState;
    }

    @Override
    public void setCoverState(@Nullable BlockState state) {
        coverState = state;
        setChanged();
        ConduitCover.updateLight(level, worldPosition, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        ConduitCover.save(tag, coverState);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        ConduitCover.save(tag, coverState);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet) {
        // 信号線では空のタグが「中身を外した」通知になる。既定処理は空のタグを無視する。
        handleUpdateTag(packet.getTag() == null ? new CompoundTag() : packet.getTag());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        BlockState before = coverState;
        coverState = ConduitCover.load(tag);
        if (before != coverState && level != null && level.isClientSide) {
            ConduitCover.updateLight(level, worldPosition, coverState);
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (coverState != null) ConduitCover.updateLight(level, worldPosition, coverState);
    }

    @Override
    public ModelData getModelData() {
        return coverState == null ? ModelData.EMPTY : ModelData.builder().with(ConduitCover.MODEL_STATE, coverState).build();
    }
}
