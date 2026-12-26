package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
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
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.energy.IEnergyStorage;

/**
 * 重力リフトの昇降路（0.26.0）。台の向きへ、ふさがれていないところまで（最大 {@value #MAX_LENGTH} ブロック）光の道を伸ばし、
 * 中のプレイヤー・アンドロイド・アイテムを流れの向きへ運ぶ。
 * <ul>
 * <li>電力: 道を出しているあいだ {@value #IDLE_FE} FE/t、運んでいるもの1つにつき {@value #CARRY_FE} FE/t。足りなければ道が消える</li>
 * <li>運んでいるあいだは落下の勢いを消すので、落下ダメージを受けない。出口の手前で遅くなり、そっと降りる</li>
 * <li>プレイヤーはスニークすると道の中で止まる（浮いたまま。サーバーの「飛んでいる」判定も起こさない）。歩くと横へ出られる
 * （歩いているあいだは軸へ引き戻さない）。出口では止まって浮くので、そのまま隣の床へ歩いて降りられる</li>
 * <li>道の高さ（長さ）は画面で 1〜{@value #MAX_LENGTH} ブロックに決められる。ふさがれていれば、その手前まで</li>
 * <li>運ぶ速さは画面で {@link #SPEEDS} の5段階から選ぶ（初めは3段目。出口の手前で遅くなるのはどの速さでも同じ）。
 * 手元のプレイヤーも同じ速さで動かすので、速さは手元へも送る</li>
 * <li>道の光の見た目は画面で {@value #STYLES} 種類（光の筒・環の列・六角の導管）から選ぶ（初めは光の筒。運び方は変わらない）。
 * 描き手が読むので、手元へも送る</li>
 * <li>プレイヤーの動きは手元（クライアント）で計算されるので、手元のプレイヤーはクライアントで、ほかはサーバーで動かす</li>
 * <li>道の長さは {@value #SCAN_INTERVAL} tick ごとに見直す。読み込まれていないところへは伸ばさない（読み込みもしない）</li>
 * </ul>
 */
public class GravityLiftBlockEntity extends BlockEntity implements MachineReport.Source, MenuProvider {
    public static final int CAPACITY = 100_000, MAX_INTAKE = 4_000;
    public static final int IDLE_FE = 20, CARRY_FE = 80;
    public static final int MAX_LENGTH = 32, SCAN_INTERVAL = 10;
    /** 初めの段（3段目）のいちばん速いときの速さ（ブロック/tick）。 */
    public static final double SPEED = 0.6;
    /** 画面で選べる、いちばん速いときの速さ（ブロック/tick）。 */
    public static final double[] SPEEDS = {0.25, 0.4, SPEED, 0.8, 1.0};
    public static final int DEFAULT_SPEED = 2;
    /** 道の光の見た目の種類（0 = 光の筒、1 = 環の列、2 = 六角の導管）。 */
    public static final int STYLES = 3;
    /** 道の太さ（軸からこの距離まで運ぶ）。 */
    static final double RADIUS = 0.75;
    /** 台の面（ブロックの中心から、道の向きへ）。光と運ぶ範囲はここから始まる。 */
    public static final double PLATE = -0.5 + 5 / 16.0;
    /** 画面と手元に送る値。 */
    public static final int D_ENERGY = 0, D_CAPACITY = 1, D_LENGTH = 2, D_LIMIT = 3, D_CARRIED = 4, D_FLAGS = 5, D_SPEED = 6, D_STYLE = 7, COUNT = 8;
    /** D_FLAGS のビット: 流れが台へ向かう・斜め・横向き（斜めにできる）・レッドストーンで止まっている・光っている。 */
    public static final int F_REVERSE = 1, F_ANGLED = 2, F_SIDEWAYS = 4, F_POWERED = 8, F_LIT = 16;

    private int stored;
    private int length;
    private long nextScan;
    private int carried;
    private int limit = MAX_LENGTH;
    private int speed = DEFAULT_SPEED;
    private int style;
    private long lastPress = Long.MIN_VALUE / 2;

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

    /** 道の高さの上限（ブロック）。 */
    public int limit() {
        return limit;
    }

    public void setLimit(int blocks) {
        int next = Mth.clamp(blocks, 1, MAX_LENGTH);
        if (next == limit) return;
        limit = next;
        setChanged();
        rescanSoon();
    }

    /** 速さの段（0〜4）。 */
    public int speed() {
        return speed;
    }

    /** いちばん速いときの速さ（ブロック/tick）。 */
    public double topSpeed() {
        return SPEEDS[speed];
    }

    public void setSpeed(int step) {
        int next = Mth.clamp(step, 0, SPEEDS.length - 1);
        if (next == speed) return;
        speed = next;
        setChanged();
        if (level != null && !level.isClientSide) {
            this.level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** 道の光の見た目（0〜{@value #STYLES} − 1）。 */
    public int style() {
        return style;
    }

    public void setStyle(int next) {
        int clamped = Math.floorMod(next, STYLES);
        if (clamped == style) return;
        style = clamped;
        setChanged();
        if (level != null && !level.isClientSide) {
            this.level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** 画面のボタンは 1 tick に1回だけ受け付ける（ブロックの書き換えを連打させない）。 */
    boolean pressReady(long now) {
        return now != lastPress;
    }

    /** 変えたボタンの tick を覚える（断ったボタンは数えない）。 */
    void pressed(long now) {
        lastPress = now;
    }

    public io.github.genichimaruo.singulo.machine.SyncedInts syncData() {
        return io.github.genichimaruo.singulo.machine.SyncedInts.server(COUNT, i -> {
            BlockState state = getBlockState();
            return switch (i) {
                case D_ENERGY -> stored;
                case D_CAPACITY -> CAPACITY;
                case D_LENGTH -> length;
                case D_LIMIT -> limit;
                case D_CARRIED -> carried;
                case D_SPEED -> speed;
                case D_STYLE -> style;
                case D_FLAGS -> !state.hasProperty(GravityLiftBlock.FACING) ? 0
                        : (state.getValue(GravityLiftBlock.REVERSE) ? F_REVERSE : 0)
                        | (state.getValue(GravityLiftBlock.ANGLED) ? F_ANGLED : 0)
                        | (state.getValue(GravityLiftBlock.FACING).getAxis().isHorizontal() ? F_SIDEWAYS : 0)
                        | (state.getValue(GravityLiftBlock.POWERED) ? F_POWERED : 0)
                        | (state.getValue(GravityLiftBlock.LIT) ? F_LIT : 0);
                default -> 0;
            };
        });
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new GravityLiftMenu(containerId, inventory, worldPosition, syncData());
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
        return scan(level, pos, state, MAX_LENGTH);
    }

    /** 上限 limit ブロックまで数える。 */
    public static int scan(Level level, BlockPos pos, BlockState state, int limit) {
        Vec3i s = step(state);
        boolean upright = state.getValue(GravityLiftBlock.FACING).getAxis().isVertical();
        int max = Mth.clamp(limit, 1, MAX_LENGTH);
        for (int i = 1; i <= max; i++) {
            BlockPos cell = pos.offset(s.getX() * i, s.getY() * i, s.getZ() * i);
            if (!open(level, cell)) return i - 1;
            // 横向き・斜めは、人の頭の高さも空いていなければ通れない
            if (!upright && !open(level, cell.above())) return i - 1;
        }
        return max;
    }

    /** 道の始まり（台の面）の、軸に沿った位置。斜めの道は、台の面に斜めに当たるところから。 */
    public static double start(BlockState state) {
        Vec3 n = Vec3.atLowerCornerOf(state.getValue(GravityLiftBlock.FACING).getNormal());
        return PLATE / Math.max(0.5, axis(state).dot(n));
    }

    private static boolean open(Level level, BlockPos cell) {
        BlockState state = LoadedChunks.state(level, cell);
        return state != null && state.getCollisionShape(level, cell).isEmpty();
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
            if (state.getValue(GravityLiftBlock.LIT) && be.length > 0) be.carry(level, state);
            return;
        }
        long now = level.getGameTime();
        if (now >= be.nextScan) {
            be.nextScan = now + SCAN_INTERVAL;
            int found = scan(level, pos, state, be.limit);
            if (found != be.length) {
                be.length = found;
                be.setChanged();
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
        }
        be.carried = 0;
        boolean on = !state.getValue(GravityLiftBlock.POWERED) && be.length > 0 && be.stored >= IDLE_FE
                && be.carry(level, state);
        AbstractMachineBlock.updateLit(be, on, Block.UPDATE_ALL);
    }

    /** 全員分の電力があるときだけ道を出す。プレイヤー自身の移動は点灯を受け取ったクライアントが行う。 */
    private boolean carry(Level level, BlockState state) {
        Vec3 u = axis(state);
        Vec3 origin = Vec3.atCenterOf(worldPosition);
        double end = reach(state, length);
        Vec3 tip = origin.add(u.scale(end));
        AABB box = new AABB(origin, tip).inflate(RADIUS + 0.6);
        int dir = state.getValue(GravityLiftBlock.REVERSE) ? -1 : 1;
        double begin = start(state);
        List<Entity> inside = level.getEntitiesOfClass(Entity.class, box, e -> {
            if (!carries(e)) return false;
            Vec3 rel = anchor(e).subtract(origin);
            double s = rel.dot(u);
            return s >= begin + 0.25 && s <= end && rel.subtract(u.scale(s)).lengthSqr() <= RADIUS * RADIUS;
        });
        boolean client = level.isClientSide;
        if (!client) {
            if (inside.size() > (stored - IDLE_FE) / CARRY_FE) return false;
            carried = inside.size();
            stored -= IDLE_FE + carried * CARRY_FE;
            setChanged();
        }
        for (Entity e : inside) {
            Vec3 rel = anchor(e).subtract(origin);
            double s = rel.dot(u);
            Vec3 perp = rel.subtract(u.scale(s));
            e.resetFallDistance();
            if (e instanceof ServerPlayer sp && sp.connection != null) {
                sp.connection.aboveGroundTickCount = 0;      // 道に浮いているのは「飛んでいる」のではない
            }
            boolean mine = e instanceof Player p ? client && p.isLocalPlayer() : !client;
            if (!mine) continue;
            Vec3 v = velocity(u, perp, s, end, dir, e instanceof Player p && p.isShiftKeyDown(), begin, topSpeed());
            if (e instanceof Player p && (p.xxa != 0 || p.zza != 0)) {
                // 歩いているあいだは軸へ引き戻さず、自分の横の動きを残す（どの高さでも横へ出られる）
                Vec3 own = e.getDeltaMovement();
                v = u.scale(v.dot(u)).add(own.subtract(u.scale(own.dot(u))));
            }
            e.setDeltaMovement(v);
            e.hurtMarked = e.hurtMarked || !client && !(e instanceof Player);
        }
        return true;
    }

    /**
     * 道の中の速さ: 流れの向きへ、出口（または台）の手前で遅くなり、着くと止まって浮く（そのまま隣の床へ歩いて降りられる）。
     * 軸から外れたぶんは引き戻す。スニーク中は止まる。begin は台の面（{@link #start}）、top はいちばん速いときの速さ。
     */
    public static Vec3 velocity(Vec3 u, Vec3 perp, double s, double end, int dir, boolean hold, double begin, double top) {
        double left = Math.max(0, dir > 0 ? end - s : s - (begin + 0.5));
        double speed = hold ? 0 : Math.min(top, left * 0.22 + 0.02 * Math.min(1, left));
        return u.scale(speed * dir).subtract(perp.scale(0.25));
    }

    public static Vec3 velocity(Vec3 u, Vec3 perp, double s, double end, int dir, boolean hold, double begin) {
        return velocity(u, perp, s, end, dir, hold, begin, SPEED);
    }

    public static Vec3 velocity(Vec3 u, Vec3 perp, double s, double end, int dir, boolean hold) {
        return velocity(u, perp, s, end, dir, hold, PLATE);
    }

    // ------------------------------------------------------------------ 状態・保存

    @Override
    public MachineReport report() {
        BlockState state = getBlockState();
        MachineReport.State s = state.getValue(GravityLiftBlock.POWERED) ? MachineReport.State.OFF
                : length == 0 ? MachineReport.State.BROKEN
                : !state.getValue(GravityLiftBlock.LIT) ? MachineReport.State.NO_POWER
                : carried > 0 ? MachineReport.State.RUN : MachineReport.State.IDLE;
        return MachineReport.simple(s, Component.translatable("gui.singulo.gravity_lift.report", length, carried), stored, CAPACITY);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("energy", stored);
        tag.putInt("length", length);
        if (limit != MAX_LENGTH) tag.putInt("limit", limit);
        if (speed != DEFAULT_SPEED) tag.putInt("speed", speed);
        if (style != 0) tag.putInt("style", style);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        stored = Mth.clamp(tag.getInt("energy"), 0, CAPACITY);
        length = Mth.clamp(tag.getInt("length"), 0, MAX_LENGTH);
        if (tag.contains("limit")) limit = Mth.clamp(tag.getInt("limit"), 1, MAX_LENGTH);
        speed = tag.contains("speed") ? Mth.clamp(tag.getInt("speed"), 0, SPEEDS.length - 1) : DEFAULT_SPEED;
        style = Mth.clamp(tag.getInt("style"), 0, STYLES - 1);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("length", length);
        tag.putInt("speed", speed);
        tag.putInt("style", style);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(net.minecraft.world.phys.Vec3.atCenterOf(worldPosition), net.minecraft.world.phys.Vec3.atCenterOf(worldPosition).add(axis(getBlockState()).scale(reach(getBlockState(), length())))).inflate(1);
    }
}
