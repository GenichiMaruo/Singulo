package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 重力井戸の罠の見た目のためのブロックエンティティ（0.27.0）。罠の働きはブロック（{@link GravityWellTrapBlock}）のままで、
 * ここは最後に働いた時刻だけを持つ（休みの残りを描くため。保存して手元へ送る）。0.26.0 までに置いた罠にはなく、
 * 次に働いたとき（{@link GravityWellTrapBlock#spring}）に作られる。それまでは今までと同じ見た目。
 */
public class GravityWellTrapBlockEntity extends BlockEntity {
    /** 最後に働いた時刻（ゲームの時刻。{@link Long#MIN_VALUE} = まだ）。 */
    private long sprungAt = Long.MIN_VALUE;
    /** クライアント: 働いたことを知った時刻（重力波の輪を出す）と、渦の回った角度・最後に回した時刻。 */
    public long clientWaveAt = Long.MIN_VALUE;
    public float clientSpin;
    public double clientSpunAt = Double.NaN;

    public GravityWellTrapBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.GRAVITY_WELL_TRAP.get(), pos, state);
    }

    public long sprungAt() {
        return sprungAt;
    }

    void markSprung(long time) {
        sprungAt = time;
        setChanged();
    }

    /** 働いた（ブロックの出来事 {@link GravityWellTrapBlock#EVENT_SPRING}）。手元で重力波の輪を出す。 */
    @Override
    public boolean triggerEvent(int id, int param) {
        if (id == GravityWellTrapBlock.EVENT_SPRING) {
            if (level != null && level.isClientSide) {
                clientWaveAt = level.getGameTime();
                sprungAt = level.getGameTime();
            }
            return true;
        }
        return super.triggerEvent(id, param);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (sprungAt != Long.MIN_VALUE) tag.putLong("sprung_at", sprungAt);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        sprungAt = tag.contains("sprung_at") ? tag.getLong("sprung_at") : Long.MIN_VALUE;
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        if (sprungAt != Long.MIN_VALUE) tag.putLong("sprung_at", sprungAt);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(GravityWellTrapBlock.RADIUS + 1);
    }
}
