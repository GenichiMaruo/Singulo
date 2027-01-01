package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.fabric.mixin.GravityLiftConnectionAccessor;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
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
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Carriage in the isolated profile; client-side motion uses the paid, synchronized shaft. */
public final class FabricGravityLift extends BlockEntity {
    static final int CAPACITY = 100_000, MAX_INTAKE = 4_000;
    static final int IDLE_FE = 20, CARRY_FE = 80;
    public static final int MAX_LENGTH = 32, SCAN_INTERVAL = 10;
    static final double SPEED = 0.6;
    public static final double[] SPEEDS = {0.25, 0.4, SPEED, 0.8, 1.0};
    static final int DEFAULT_SPEED = 2;
    public static final int STYLES = 3;
    static final double RADIUS = 0.75, PLATE = -0.5 + 5 / 16.0;

    final SimpleEnergyStorage energy = new SimpleEnergyStorage(CAPACITY, MAX_INTAKE, 0) {
        @Override protected void onFinalCommit() { setChanged(); }
    };
    public static final int D_ENERGY = 0, D_CAPACITY = 1, D_LENGTH = 2, D_LIMIT = 3, D_CARRIED = 4, D_FLAGS = 5, D_SPEED = 6, D_STYLE = 7, COUNT = 8;
    public static final int F_REVERSE = 1, F_ANGLED = 2, F_SIDEWAYS = 4, F_POWERED = 8, F_LIT = 16;
    long lastPress = Long.MIN_VALUE;
    int length, carried, limit = MAX_LENGTH, speed = DEFAULT_SPEED, style;
    private long nextScan;

    FabricGravityLift(BlockPos pos, BlockState state) { super(FabricGravityLiftBlock.TYPE, pos, state); }
    void rescanSoon() { nextScan = 0; }

    /** 1ブロックぶんの進み（横向きで傾けていれば、前へ1・上へ1）。 */
    public static Vec3i step(BlockState state) {
        Direction facing = state.getValue(FabricGravityLiftBlock.FACING);
        if (state.getValue(FabricGravityLiftBlock.ANGLED) && facing.getAxis().isHorizontal()) {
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
        boolean upright = state.getValue(FabricGravityLiftBlock.FACING).getAxis().isVertical();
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
        Vec3 n = Vec3.atLowerCornerOf(state.getValue(FabricGravityLiftBlock.FACING).getNormal());
        return PLATE / Math.max(0.5, axis(state).dot(n));
    }

    private static boolean open(Level level, BlockPos cell) {
        return level.isLoaded(cell) && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
    }

    /** 運ぶもの: 観戦者・乗り物に乗ったもの・飛んでいる人は運ばない。 */
    static boolean carries(Entity e) {
        if (!e.isAlive() || e.isSpectator() || e.isPassenger() || e.isVehicle()) return false;
        if (e instanceof Player player) return !player.getAbilities().flying;
        return e instanceof ItemEntity || e instanceof RuinAndroid;
    }

    /** 運ぶものの、道に合わせる点（足もとから最大0.5上）。 */
    static Vec3 anchor(Entity e) {
        return e.position().add(0, Math.min(0.5, e.getBbHeight() / 2), 0);
    }

    // ------------------------------------------------------------------ 毎 tick

    public static void tick(Level level, BlockPos pos, BlockState state, FabricGravityLift be) {
        if (level.isClientSide) {
            if (state.getValue(FabricGravityLiftBlock.LIT) && be.length > 0) be.carry(level, state);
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
        boolean on = !state.getValue(FabricGravityLiftBlock.POWERED) && be.length > 0 && be.energy.amount >= IDLE_FE
                && be.carry(level, state);
        if (on != state.getValue(FabricGravityLiftBlock.LIT)) {
            level.setBlock(pos, state.setValue(FabricGravityLiftBlock.LIT, on), Block.UPDATE_ALL);
        }
    }

    /** 全員分の電力があるときだけ道を出す。プレイヤー自身の移動は点灯を受け取ったクライアントが行う。 */
    private boolean carry(Level level, BlockState state) {
        Vec3 u = axis(state);
        Vec3 origin = Vec3.atCenterOf(worldPosition);
        double end = reach(state, length);
        Vec3 tip = origin.add(u.scale(end));
        AABB box = new AABB(origin, tip).inflate(RADIUS + 0.6);
        int dir = state.getValue(FabricGravityLiftBlock.REVERSE) ? -1 : 1;
        double begin = start(state);
        List<Entity> inside = level.getEntitiesOfClass(Entity.class, box, e -> {
            if (!carries(e) || (level.isClientSide && !(e instanceof Player p && p.isLocalPlayer()))) return false;
            Vec3 rel = anchor(e).subtract(origin);
            double s = rel.dot(u);
            return s >= begin + 0.25 && s <= end && rel.subtract(u.scale(s)).lengthSqr() <= RADIUS * RADIUS;
        });
        boolean client = level.isClientSide;
        if (!client) {
            if (inside.size() > (energy.amount - IDLE_FE) / CARRY_FE) return false;
            carried = inside.size();
            energy.amount -= IDLE_FE + (long) carried * CARRY_FE;
            setChanged();
        }
        for (Entity e : inside) {
            Vec3 rel = anchor(e).subtract(origin);
            double s = rel.dot(u);
            Vec3 perp = rel.subtract(u.scale(s));
            e.resetFallDistance();
            if (e instanceof ServerPlayer player && player.connection != null) {
                ((GravityLiftConnectionAccessor) player.connection).singulo$setAboveGroundTickCount(0);
            }
            // As in the original lift, only the local client drives its player's movement.
            if (client != (e instanceof Player)) continue;
            boolean hold = e instanceof Player player && player.isShiftKeyDown();
            Vec3 v = velocity(u, perp, s, end, dir, hold, begin, SPEEDS[speed]);
            if (e instanceof Player player && (player.xxa != 0 || player.zza != 0)) {
                Vec3 own = e.getDeltaMovement();
                v = u.scale(v.dot(u)).add(own.subtract(u.scale(own.dot(u))));
            }
            e.setDeltaMovement(v);
            if (!client) e.hurtMarked = true;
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

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("length", length);
        tag.putInt("speed", speed);
        tag.putInt("style", style);
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", (int) energy.amount);
        tag.putInt("length", length);
        if (limit != MAX_LENGTH) tag.putInt("limit", limit);
        if (speed != DEFAULT_SPEED) tag.putInt("speed", speed);
        if (style != 0) tag.putInt("style", style);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.amount = Mth.clamp(tag.getInt("energy"), 0, CAPACITY);
        length = Mth.clamp(tag.getInt("length"), 0, MAX_LENGTH);
        limit = tag.contains("limit") ? Mth.clamp(tag.getInt("limit"), 1, MAX_LENGTH) : MAX_LENGTH;
        speed = tag.contains("speed") ? Mth.clamp(tag.getInt("speed"), 0, SPEEDS.length - 1) : DEFAULT_SPEED;
        style = Mth.clamp(tag.getInt("style"), 0, STYLES - 1);
        carried = 0;
        rescanSoon();
    }
}
