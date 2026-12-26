package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.energy.IEnergyStorage;

/**
 * アンドロイド待機ドック（0.26.0）。紐づけた護衛アンドロイドが、戦っていない・仕事のないときに戻ってきて、
 * 台の上で前を向いて立ち、ドックの電力で充電しながら待つ（動きはアンドロイドの側の {@code StandbyGoal}）。
 * ドックは紐づけた1体の UUID と電力を持ち、上に立っているか（見た目の光）を1秒ごとに確かめて手元へ伝える。
 */
public class StandbyDockBlockEntity extends BlockEntity implements MachineReport.Source {
    public static final int CAPACITY = 200_000, MAX_INTAKE = 4_000;
    /** 紐づけるときに探す範囲（持ち主の護衛のうち、いちばん近い1体）。 */
    public static final int LINK_RANGE = 16;
    /** 台の上の、アンドロイドが立つ高さ（ブロックの下から）。 */
    public static final double TOP = 6 / 16.0;

    @Nullable
    private UUID linked;
    private int stored;
    private boolean occupied;

    private final IEnergyStorage energy = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            if (!canReceive()) return 0;
            int take = Math.max(0, Math.min(Math.min(amount, MAX_INTAKE), CAPACITY - stored));
            if (!simulate && take > 0) {
                stored += take;
                setChanged();
            }
            return take;
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return stored;
        }

        @Override
        public int getMaxEnergyStored() {
            return CAPACITY;
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return !isRemoved();
        }
    };

    public StandbyDockBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.STANDBY_DOCK.get(), pos, state);
    }

    public IEnergyStorage energy() {
        return energy;
    }

    @Nullable
    public UUID linked() {
        return linked;
    }

    /** 紐づけたアンドロイドが上に立っているか（手元へも伝わる）。 */
    public boolean occupied() {
        return occupied;
    }

    /** アンドロイドが立つ点。 */
    public Vec3 stand() {
        return Vec3.atBottomCenterOf(worldPosition).add(0, TOP, 0);
    }

    public void link(@Nullable UUID id) {
        linked = id;
        if (id == null) setOccupied(false);
        setChanged();
    }

    /** 充電のための電力を fe だけ使う。足りなければ使わず false。 */
    public boolean drawCharge(int fe) {
        if (stored < fe) return false;
        stored -= fe;
        setChanged();
        return true;
    }

    void setOccupied(boolean now) {
        if (occupied == now) return;
        occupied = now;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, StandbyDockBlockEntity be) {
        if (!(level instanceof ServerLevel server) || (server.getGameTime() + pos.hashCode()) % 20 != 0) return;
        boolean on = false;
        if (be.linked != null) {
            Vec3 c = be.stand();
            for (RuinAndroid a : server.getEntitiesOfClass(RuinAndroid.class, new AABB(c, c).inflate(0.6, 0.4, 0.6),
                    a -> a.isAlive() && be.linked.equals(a.getUUID()))) {
                on = a.standbyDock() != null && a.standbyDock().equals(pos);
            }
        }
        be.setOccupied(on);
    }

    @Override
    public MachineReport report() {
        MachineReport.State s = linked == null ? MachineReport.State.OFF : occupied ? MachineReport.State.RUN : MachineReport.State.IDLE;
        return MachineReport.simple(s, Component.translatable(linked == null ? "gui.singulo.standby_dock.report.free"
                : occupied ? "gui.singulo.standby_dock.report.docked" : "gui.singulo.standby_dock.report.away"), stored, CAPACITY);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("energy", stored);
        if (linked != null) tag.putUUID("linked", linked);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        stored = Mth.clamp(tag.getInt("energy"), 0, CAPACITY);
        linked = tag.hasUUID("linked") ? tag.getUUID("linked") : null;
        occupied = tag.getBoolean("occupied");
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("occupied", occupied);
        if (linked != null) tag.putUUID("linked", linked);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).expandTowards(0, 2, 0);
    }
}
