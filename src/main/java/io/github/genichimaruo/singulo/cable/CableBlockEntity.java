package io.github.genichimaruo.singulo.cable;

import io.github.genichimaruo.singulo.energy.LongEnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * 導線1本。電力は溜めず、受け取った分をネットワーク経由でその場で配る。
 * 実際に電力が通っているあいだは、通った面（入ってきた面と出ていった面）と量をクライアントへ送る（光り方に使う）。
 * 通電表示はネットワークがまとめて更新する。切断は周期を待たず、クライアント側でも直ちに消す。
 */
public class CableBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements ConduitCover.Holder {
    static final int WINDOW = 10;

    @Nullable
    EnergyNetwork network;

    /** クライアントに見せている通電のようす（in・out は面のビット、dist は入口から数えたケーブルの数）。 */
    private long shownFlow;
    private int shownIn;
    private int shownOut;
    private int shownDist;
    @Nullable private BlockPos predictedCut;
    private long shownGeneration, predictedGeneration;
    public CableBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.CABLE.get(), pos, state);
    }

    /** Rendering state only; all electrical accounting and scheduling belong to the network. */
    void showFlow(EnergyNetwork.@Nullable Flow flow) {
        long amount = flow == null ? 0 : flow.amount;
        int in = flow == null ? 0 : flow.in, out = flow == null ? 0 : flow.out;
        int dist = flow == null ? 0 : flow.dist;
        long generation = flow == null ? shownGeneration : flow.generation;
        if (generation != shownGeneration || in != shownIn || out != shownOut || dist != shownDist || bucket(amount) != bucket(shownFlow)) {
            shownGeneration = generation;
            show(amount,in,out,dist);
        }
    }

    /** 光の強さの段階（量の桁、細かめに）。これが変わったときだけ送り直す。 */
    private static int bucket(long flow) {
        return flow <= 0 ? -1 : (int) (Math.log(flow) / Math.log(2) * 2);
    }

    private void show(long flow, int in, int out, int dist) {
        if (flow == shownFlow && in == shownIn && out == shownOut && dist == shownDist) {
            return;
        }
        shownFlow = flow;
        shownIn = in;
        shownOut = out;
        shownDist = dist;
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ------------------------------------------------------------------ クライアント（描画用）

    /** 通っている量（FE/t、通っていなければ0）。 */
    public long flow() {
        if (predictedCut != null && level != null && level.isClientSide()) {
            // A rejected/predicted break may be rolled back without fresh packets for every other cable.
            if (level.getBlockState(predictedCut).getBlock() instanceof CableBlock) predictedCut = null;
            else return 0;
        }
        return shownFlow;
    }

    /** 面 d から電力が入ってきているか。 */
    public boolean flowsIn(Direction d) {
        return flow() > 0 && (shownIn & (1 << d.get3DDataValue())) != 0;
    }

    /** 面 d へ電力が出ていっているか。 */
    public boolean flowsOut(Direction d) {
        return flow() > 0 && (shownOut & (1 << d.get3DDataValue())) != 0;
    }

    /** 入口から数えたケーブルの数（波の位置合わせ）。 */
    public int distance() {
        return shownDist;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Flow", shownFlow);
        tag.putLong("FlowGeneration", shownGeneration);
        tag.putInt("In", shownIn);
        tag.putInt("Out", shownOut);
        tag.putInt("Dist", shownDist);
        ConduitCover.save(tag, coverState);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        pendingPower = Math.max(0, tag.getLongOr("pending_power", 0L));
        long generation = tag.getLongOr("FlowGeneration", 0L);
        if (tag.getLongOr("Flow", 0L) == 0 || generation != predictedGeneration) predictedCut = null;
        shownGeneration = generation;
        shownFlow = tag.getLongOr("Flow", 0L);
        shownIn = tag.getIntOr("In", 0);
        shownOut = tag.getIntOr("Out", 0);
        shownDist = tag.getIntOr("Dist", 0);
        loadCover(tag, registries);
    }

    // ------------------------------------------------------------------ カバー（{@link ConduitCover}）

    /** カバーにはめ込んだブロック（向きを含む状態。なければ null）。 */
    @Nullable
    private BlockState coverState;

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
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (pendingPower > 0) tag.putLong("pending_power", pendingPower);
        ConduitCover.save(tag, coverState);
    }

    /** 読んだカバーが変わっていれば、クライアントでは見た目を描き直す。 */
    private void loadCover(CompoundTag tag, HolderLookup.Provider registries) {
        BlockState before = coverState;
        coverState = ConduitCover.load(tag, registries);
        if (before != coverState && level != null && level.isClientSide()) {
            ConduitCover.updateLight(level, worldPosition, coverState);
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public net.neoforged.neoforge.model.data.ModelData getModelData() {
        return coverState == null ? net.neoforged.neoforge.model.data.ModelData.EMPTY
                : net.neoforged.neoforge.model.data.ModelData.builder().with(ConduitCover.MODEL_STATE, coverState).build();
    }


    // ------------------------------------------------------------------ ネットワーク

    private static final java.util.Set<CableBlockEntity> RETRY = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private long pendingPower;
    boolean pulling;

    boolean pullPending() { return pulling || pendingPower > 0; }

    void retainPower(long amount) {
        if (amount <= 0) return;
        pendingPower = amount;
        setChanged();
        RETRY.add(this);
    }

    static void retryPower(net.minecraft.server.MinecraftServer server) {
        for (var cable : java.util.List.copyOf(RETRY)) {
            if (cable.level == null || cable.level.getServer() != server || cable.isRemoved()) continue;
            long used;
            try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
                used = cable.network().distribute(cable.worldPosition, null, cable.pendingPower, tx);
                tx.commit();
            }
            if (used > 0) {
                cable.pendingPower -= used;
                cable.setChanged();
            }
            if (cable.pendingPower == 0) RETRY.remove(cable);
        }
    }

    public void invalidateNetwork() {
        if (network != null) {
            network.invalidate();
        }
        EnergyNetwork pending = level == null ? null : EnergyNetwork.handoverOwner(level, worldPosition);
        if (pending != null) pending.cancelHandover();
    }

    /** Client prediction can remove a cable before the server's immediate zero-flow packet arrives. */
    static void clearConnectedDisplay(Level level, BlockPos removed) {
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        queue.add(removed); seen.add(removed);
        for (Direction d : Direction.values()) {
            BlockPos p = removed.relative(d);
            if (seen.add(p)) queue.add(p);
        }
        while (!queue.isEmpty()) {
            BlockPos p = queue.remove();
            if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof CableBlockEntity cable)) continue;
            if (level.isClientSide()) {
                if (cable.shownFlow > 0) {
                    cable.predictedCut = removed;
                    cable.predictedGeneration = cable.shownGeneration;
                }
            } else cable.showFlow(null);
            for (Direction d : Direction.values()) {
                BlockPos next = p.relative(d);
                if (seen.add(next)) queue.add(next);
            }
        }
    }

    void invalidateForNeighbor(BlockPos pos) {
        EnergyNetwork owner = network != null ? network : level == null ? null : EnergyNetwork.handoverOwner(level, worldPosition);
        if (owner == null || !owner.topologyChanged(pos)) return;
        // A cable placed or broken beside this one may cut the flow, so its light goes out at once. A pipe or machine
        // placed beside the cable only adds a possible endpoint: keep the light until the rebuilt network samples again
        // (a machine that was an endpoint and is now gone may have been the source, so that also cuts the light at once)
        if (level != null && level.isLoaded(pos) && !(level.getBlockEntity(pos) instanceof CableBlockEntity)
                && !(level.getBlockState(pos).getBlock() instanceof CableBlock) && owner.isNewDevice(pos)) owner.invalidateKeepingLight();
        else {
            owner.invalidate();
            owner.cancelHandover();
        }
    }

    EnergyNetwork network() {
        if (network == null || !network.isValid()) {
            if (network != null) network.invalidate();
            EnergyNetwork.build(level, worldPosition);
        }
        network.ensureEntry(worldPosition);
        return network;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        // 光るブロックの明るさを書き直す（0.23.0 より前にはめ込んだ物も光るように）
        if (coverState != null) {
            ConduitCover.updateLight(level, worldPosition, coverState);
        }
        if (level != null && !level.isClientSide()) {
            if (pendingPower > 0) RETRY.add(this);
            invalidateNetwork();
            for (Direction direction : Direction.values()) {
                BlockPos next = worldPosition.relative(direction);
                if (level.isLoaded(next) && level.getBlockEntity(next) instanceof CableBlockEntity cable) {
                    cable.invalidateNetwork();
                }
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        RETRY.remove(this);
        invalidateNetwork();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        RETRY.remove(this);
        // Client chunk replacement does not invoke Block.onRemove; BE removal is the local hook.
        // Unloading an unchanged cable chunk must not flood-fill the component once per cable.
        if (level != null && level.isClientSide() && level.isLoaded(worldPosition)
                && level.getBlockState(worldPosition).getBlock() != getBlockState().getBlock()) {
            clearConnectedDisplay(level,worldPosition);
        }
        invalidateNetwork();
        super.setRemoved();
    }

    @Nullable
    public LongEnergyHandler energyFor(@Nullable Direction side) {
        if (level == null || level.isClientSide()) {
            return null;
        }
        return new Port(side);
    }

    /** 導線の口。受け取った電力を、入ってきた口以外の受け手へ流す。 */
    private final class Port implements LongEnergyHandler {
        @Nullable
        private final Direction side;

        Port(@Nullable Direction side) {
            this.side = side;
        }

        @Override
        public long insertLong(long amount, TransactionContext transaction) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy insertion");
            if (level == null || isRemoved() || !level.isLoaded(worldPosition)
                    || level.getBlockEntity(worldPosition) != CableBlockEntity.this) return 0;
            BlockPos source = side == null ? null : worldPosition.relative(side);
            return network().distribute(worldPosition, source, amount, transaction);
        }
        @Override public long extractLong(long amount, TransactionContext transaction) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy extraction");
            return 0;
        }
        @Override public long getAmountAsLong() { return 0; }
        @Override public long getCapacityAsLong() {
            return getBlockState().getBlock() instanceof CableBlock cable ? cable.capacity() : 0;
        }
        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            return (int) receiveLong(amount, simulate);
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return 0;
        }

        @Override
        public int getMaxEnergyStored() {
            return getBlockState().getBlock() instanceof CableBlock cable
                    ? (int)Math.min(Integer.MAX_VALUE,cable.capacity()) : 0;
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return level != null && !isRemoved();
        }
    }
}
