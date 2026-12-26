package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** クライアントの描画要求に依存せず、稼働中のチャンクで動きを検知する。 */
public final class MotionCameraBlockEntity extends CameraBlockEntity {
    private static final int RADIUS = 20;
    private static final int INTERVAL = 4;
    public static final int HOLD_TICKS = 10;
    private static final double HALF_HEIGHT = Math.tan(Math.toRadians(30));
    private static final double HALF_WIDTH = HALF_HEIGHT * 16 / 9;
    private Int2ObjectOpenHashMap<Vec3> previous = new Int2ObjectOpenHashMap<>();
    private long until;

    public MotionCameraBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public boolean active() { return until > 0; }

    void tick(Level level) {
        long now = level.getGameTime();
        boolean before = active();
        if ((now + worldPosition.hashCode()) % INTERVAL == 0 && movement(level)) {
            until = now + HOLD_TICKS;
            if (before) setChanged(); // 信号が出たままでも、延長した停止時刻は保存する。
        } else if (until <= now || until > now + HOLD_TICKS) {
            until = 0;
        }
        if (before != active()) {
            sync();
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }
    }

    private boolean movement(Level level) {
        var entities = level.getEntitiesOfClass(LivingEntity.class, new AABB(worldPosition).inflate(RADIUS),
                e -> (e instanceof Player || e instanceof Mob) && e.isAlive() && !e.isSpectator() && !e.isInvisible());
        if (entities.isEmpty()) {
            previous.clear();
            return false;
        }
        boolean detected = false;
        var positions = new Int2ObjectOpenHashMap<Vec3>(entities.size());
        Quaternionf rotation = null;
        Vec3 eye = null;
        for (LivingEntity entity : entities) {
            Vec3 at = entity.position();
            positions.put(entity.getId(), at);
            Vec3 old = previous.get(entity.getId());
            if (detected || old == null || old.distanceToSqr(at) < 0.0001) continue;
            // 前回から動いた候補がいる場合だけレンズの向きと位置を求める。
            if (rotation == null) {
                var mount = CameraOptics.mount(facing());
                rotation = new Quaternionf(mount).mul(CameraOptics.turn(yaw(), pitch(), 0));
                Vector3f lens = mount.transform(new Vector3f(0, 0, -1F / 16))
                        .add(rotation.transform(new Vector3f(0, 0, -6F / 16)));
                eye = worldPosition.getCenter().add(lens.x, lens.y, lens.z);
                rotation.conjugate();
            }
            Vec3 target = entity.getBoundingBox().getCenter();
            Vec3 delta = target.subtract(eye);
            if (delta.lengthSqr() > RADIUS * RADIUS) continue;
            var local = rotation.transform(delta.toVector3f());
            if (local.z >= 0 || Math.abs(local.x) > -local.z * HALF_WIDTH || Math.abs(local.y) > -local.z * HALF_HEIGHT) continue;
            detected = visible(level, eye, target);
        }
        previous = positions;
        return detected;
    }

    // レンズ自身は判定から外す。途中に未読み込みの区画があっても読み込まない。
    private boolean visible(Level level, Vec3 eye, Vec3 target) {
        return BlockGetter.traverseBlocks(eye, target, level, (world, pos) -> {
            if (pos.equals(worldPosition)) return null;
            var chunk = LoadedChunks.get(world, pos);
            if (chunk == null) return false;
            var shape = chunk.getBlockState(pos).getVisualShape(world, pos, CollisionContext.empty());
            return shape.clip(eye, target, pos) == null ? null : Boolean.FALSE;
        }, world -> true);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (active()) tag.putLong("MotionUntil", until);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        until = tag.getLongOr("MotionUntil", 0L);
    }
}
