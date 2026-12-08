package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * 重力リフトの昇降路（0.26.0）。台の向きへ、ふさがれていないところまで（最大 {@value #MAX_LENGTH} ブロック）光の道を伸ばし、
 * 中のプレイヤー・アンドロイド・アイテムを流れの向きへ運ぶ。
 * <ul>
 * <li>電力: 道を出しているあいだ {@value #IDLE_FE} FE/t、運んでいるもの1つにつき {@value #CARRY_FE} FE/t。足りなければ道が消える</li>
 * <li>運んでいるあいだは落下の勢いを消すので、落下ダメージを受けない。出口の手前で遅くなり、そっと降りる</li>
 * <li>プレイヤーはスニークすると道の中で止まる（浮いたまま。サーバーの「飛んでいる」判定も起こさない）</li>
 * <li>プレイヤーの動きは手元（クライアント）で計算されるので、手元のプレイヤーはクライアントで、ほかはサーバーで動かす</li>
 * <li>道の長さは {@value #SCAN_INTERVAL} tick ごとに見直す。読み込まれていないところへは伸ばさない（読み込みもしない）</li>
 * </ul>
 */
public class GravityLiftBlockEntity extends BlockEntity implements MachineReport.Source {
    public static final int CAPACITY = 100_000, MAX_INTAKE = 4_000;
    public static final int IDLE_FE = 20, CARRY_FE = 80;
    public static final int MAX_LENGTH = 32, SCAN_INTERVAL = 10;
    /** いちばん速いときの速さ（ブロック/tick）。 */
    public static final double SPEED = 0.6;
    /** 道の太さ（軸からこの距離まで運ぶ）。 */
    static final double RADIUS = 0.75;

    private int stored;
    private int length;
    private long nextScan;
    private int carried;

    private final IEnergyStorage energy = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int amount, boolean simulate) {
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
            return true;
        }
    };

    public GravityLiftBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.GRAVITY_LIFT.get(), pos, state);
    }

    public IEnergyStorage energy() {
        return energy;
    }

    /** 道の長さ（ブロックの数。0 ならふさがれている）。 */
    public int length() {
        return length;
    }

    /** 直前の tick に運んだものの数（サーバー）。 */
    public int carried() {
        return carried;
    }

    public void rescanSoon() {
        nextScan = 0;
    }

    // ------------------------------------------------------------------ 道の形

    /** 1ブロックぶんの進み（横向きで傾けていれば、前へ1・上へ1）。 */
    public static Vec3i step(BlockState state) {
        Direction facing = state.getValue(GravityLiftBlock.FACING);
        if (state.getValue(GravityLiftBlock.ANGLED) && facing.getAxis().isHorizontal()) {
            return new Vec3i(facing.getStepX(), 1, facing.getStepZ());
        }
        return facing.getNormal();
    }

    /** 道の向きの単位ベクトル。 */
    public static Vec3 axis(BlockState state) {
        Vec3i s = step(state);
        return new Vec3(s.getX(), s.getY(), s.getZ()).normalize();
    }

    /** 道の長さ（軸に沿った距離）。 */
    public static double reach(BlockState state, int length) {
        Vec3i s = step(state);
        return Math.sqrt(s.getX() * s.getX() + s.getY() * s.getY() + s.getZ() * s.getZ()) * length + 0.5;
    }

    /** 台から道を伸ばし、ふさがれる手前までのブロックの数を数える（読み込まれていないところで止まる）。 */
    public static int scan(Level level, BlockPos pos, BlockState state) {
        Vec3i s = step(state);
        boolean upright = state.getValue(GravityLiftBlock.FACING).getAxis().isVertical();
        for (int i = 1; i <= MAX_LENGTH; i++) {
            BlockPos cell = pos.offset(s.getX() * i, s.getY() * i, s.getZ() * i);
            if (!open(level, cell)) return i - 1;
            // 横向き・斜めは、人の頭の高さも空いていなければ通れない
            if (!upright && !open(level, cell.above())) return i - 1;
        }
        return MAX_LENGTH;
    }

    private static boolean open(Level level, BlockPos cell) {
        return level.isLoaded(cell) && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
    }

    /** 運ぶもの: 観戦者・乗り物に乗ったもの・飛んでいる人は運ばない。 */
    static boolean carries(Entity e) {
        if (!e.isAlive() || e.isSpectator() || e.isPassenger() || e.isVehicle()) return false;
        if (e instanceof Player p) return !p.getAbilities().flying;
        return e instanceof ItemEntity || e instanceof RuinAndroid;
    }

    /** 運ぶものの、道に合わせる点（足もとから最大0.5上）。 */
    static Vec3 anchor(Entity e) {
        return e.position().add(0, Math.min(0.5, e.getBbHeight() / 2), 0);
    }

    // ------------------------------------------------------------------ 毎 tick

    public static void tick(Level level, BlockPos pos, BlockState state, GravityLiftBlockEntity be) {
        if (level.isClientSide) {
            if (state.getValue(GravityLiftBlock.LIT) && be.length > 0) be.carry(level, state, true);
            return;
        }
        long now = level.getGameTime();
        if (now >= be.nextScan) {
            be.nextScan = now + SCAN_INTERVAL;
            int found = scan(level, pos, state);
            if (found != be.length) {
                be.length = found;
                be.setChanged();
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
        }
        boolean on = !state.getValue(GravityLiftBlock.POWERED) && be.length > 0 && be.stored >= IDLE_FE;
        be.carried = 0;
        if (on) {
            be.stored -= IDLE_FE;
            be.carried = be.carry(level, state, false);
            be.stored = Math.max(0, be.stored - be.carried * CARRY_FE);
            be.setChanged();
        }
        if (on != state.getValue(GravityLiftBlock.LIT)) {
            level.setBlock(pos, state.setValue(GravityLiftBlock.LIT, on), Block.UPDATE_ALL);
        }
    }

    /** 道の中のものを運ぶ。client なら手元のプレイヤーだけ、サーバーならプレイヤー以外を動かす（落下の勢いはどちらでも消す）。運んだ数を返す。 */
    int carry(Level level, BlockState state, boolean client) {
        Vec3 u = axis(state);
        Vec3 origin = Vec3.atCenterOf(worldPosition);
        double end = reach(state, length);
        Vec3 tip = origin.add(u.scale(end));
        AABB box = new AABB(origin, tip).inflate(RADIUS + 0.6);
        int dir = state.getValue(GravityLiftBlock.REVERSE) ? -1 : 1;
        int n = 0;
        List<Entity> inside = level.getEntitiesOfClass(Entity.class, box, GravityLiftBlockEntity::carries);
        for (Entity e : inside) {
            Vec3 rel = anchor(e).subtract(origin);
            double s = rel.dot(u);
            if (s < 0.3 || s > end) continue;
            Vec3 perp = rel.subtract(u.scale(s));
            if (perp.length() > RADIUS) continue;
            n++;
            e.resetFallDistance();
            if (e instanceof ServerPlayer sp && sp.connection != null) {
                sp.connection.aboveGroundTickCount = 0;      // 道に浮いているのは「飛んでいる」のではない
            }
            boolean mine = e instanceof Player p ? client && p.isLocalPlayer() : !client;
            if (!mine) continue;
            e.setDeltaMovement(velocity(u, perp, s, end, dir, e instanceof Player p && p.isShiftKeyDown()));
            e.hurtMarked = e.hurtMarked || !client && !(e instanceof Player);
        }
        return n;
    }

    /** 道の中の速さ: 流れの向きへ、出口（または台）の手前で遅くなる。軸から外れたぶんは引き戻す。スニーク中は止まる。 */
    public static Vec3 velocity(Vec3 u, Vec3 perp, double s, double end, int dir, boolean hold) {
        double left = dir > 0 ? end - s : s - 1.0;
        double speed = hold ? 0 : Mth.clamp(0.12 + left * 0.2, 0.06, SPEED);
        return u.scale(speed * dir).subtract(perp.scale(0.25));
    }

    // ------------------------------------------------------------------ 状態・保存

    @Override
    public MachineReport report() {
        BlockState state = getBlockState();
        MachineReport.State s = state.getValue(GravityLiftBlock.POWERED) ? MachineReport.State.OFF
                : length == 0 ? MachineReport.State.BROKEN
                : stored < IDLE_FE ? MachineReport.State.NO_POWER
                : carried > 0 ? MachineReport.State.RUN : MachineReport.State.IDLE;
        return MachineReport.simple(s, Component.translatable("gui.singulo.gravity_lift.report", length, carried), stored, CAPACITY);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", stored);
        tag.putInt("length", length);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        stored = Mth.clamp(tag.getInt("energy"), 0, CAPACITY);
        length = Mth.clamp(tag.getInt("length"), 0, MAX_LENGTH);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("length", length);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
