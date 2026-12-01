package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 円筒の力場（{@link ArenaShield.Cylinder}）で、挑戦者を中に閉じ込め、外の人を入れない。張った番人が毎 tick {@link #hold} を呼ぶ。
 * <ul>
 *   <li>張ったときに中にいた人（と、あとで中で目を覚ました人）が「中の人」。壁を越えようとすると押し戻す（越えていたら中へ戻す）。</li>
 *   <li>中の人が倒れたり、部屋から遠く離れたら（コマンドの移動など）、中の人から外す。外の人は壁に近づくと押し返す。</li>
 *   <li>中の人は保存する（読み込み直しても、中にいた人は中のまま）。</li>
 *   <li>床の欠けた所（空気・水・草など）は、最後の記録者と同じホログラムの床（{@link ArenaHologramBlock}）で埋める。
 *       掘って力場の下から抜け出せないように、張っている間はすぐ埋め直し、床より下へ降りた中の人は床の上へ戻す。
 *       解いたら、もとあったものに戻す（埋めた所と、もとのものは保存する）。</li>
 * </ul>
 */
public final class ArenaHold {
    /** 中で目を覚ました人を中の人に加える深さ（壁から）。 */
    private static final double ADOPT_DEPTH = 1.5;
    /** 壁の手前で押し戻し始める幅。 */
    private static final double MARGIN = 0.8;
    /** 床の欠けを埋め直す間（tick）。 */
    private static final int FLOOR_EVERY = 2;

    /** 張った番人（UUID は読み込みで変わるので、使うたびに読む）。 */
    private final net.minecraft.world.entity.Entity owner;
    private final Set<UUID> insiders = new HashSet<>();
    private Vec3 base = Vec3.ZERO;
    private double radius, height;
    private boolean up;
    /** 壁に触れたときの光（張った番人が描画に送る）と、その向き（度）。 */
    private int bumpTicks;
    private float bumpYaw;
    /** 床の欠けた所に置いたホログラムの床と、そこにもとあったもの（解いたときに戻す）。 */
    private final java.util.Map<BlockPos, BlockState> hologram = new java.util.LinkedHashMap<>();

    public ArenaHold(net.minecraft.world.entity.Entity owner) {
        this.owner = owner;
    }

    public boolean up() {
        return up;
    }

    public Vec3 base() {
        return base;
    }

    public double radius() {
        return radius;
    }

    public double height() {
        return height;
    }

    public int bumpTicks() {
        return bumpTicks;
    }

    public float bumpYaw() {
        return bumpYaw;
    }

    /** 力場を張り、いま中にいる挑戦者を中の人にする。 */
    public void raise(ServerLevel level, Vec3 base, double radius, double height) {
        this.base = base;
        this.radius = radius;
        this.height = height;
        up = true;
        ArenaShield.raiseCylinder(owner.getUUID(), level, base, radius, height);
        insiders.clear();
        for (Player p : players(level, 0)) {
            if (within(p, radius)) {
                insiders.add(p.getUUID());
            }
        }
        fillFloor(level);
    }

    /** 力場を解き、ホログラムの床をもとに戻す。 */
    public void lower() {
        up = false;
        insiders.clear();
        bumpTicks = 0;
        ArenaShield.lower(owner.getUUID());
        if (owner.level() instanceof ServerLevel level) {
            clearFloor(level);
        }
    }

    /** 中の人のうち、生きて部屋の中にいる人。 */
    public List<Player> insiders(ServerLevel level) {
        return players(level, 1).stream().filter(p -> insiders.contains(p.getUUID()) && within(p, radius + 1)).toList();
    }

    /** 毎 tick: 押し戻し・押し返し。読み込み直したあとは力場を張り直す。 */
    public void hold(ServerLevel level) {
        if (bumpTicks > 0) {
            bumpTicks--;
        }
        if (!up) {
            return;
        }
        if (!ArenaShield.active(owner.getUUID())) {
            ArenaShield.raiseCylinder(owner.getUUID(), level, base, radius, height);
        }
        if (owner.tickCount % FLOOR_EVERY == 0) {
            fillFloor(level);
        }
        insiders.removeIf(id -> !(level.getEntity(id) instanceof Player p) || !p.isAlive() || ArenaShield.exempt(p)
                || horizontal(p.position()) > radius + 4 || p.getY() < base.y - 4 || p.getY() > base.y + height + 4);
        for (Player p : players(level, 4)) {
            if (insiders.contains(p.getUUID()) && p.getY() < base.y - 0.3 && horizontal(p.position()) < radius) {
                liftToFloor(level, p);                   // 床を掘って下へ降りた: 床の上へ戻す
            }
            Vec3 off = p.position().subtract(base).multiply(1, 0, 1);
            double d = off.length();
            if (d < 1e-3) {
                continue;
            }
            Vec3 n = off.scale(1 / d);
            boolean in = insiders.contains(p.getUUID());
            if (!in && d < radius - ADOPT_DEPTH && inHeight(p)) {
                insiders.add(p.getUUID());               // 中で目を覚ました（読み込み直し・中で創造から戻った）
                in = true;
            }
            if (in && d > radius - MARGIN) {
                if (d > radius) {
                    Vec3 back = base.add(n.scale(radius - 1.0));
                    p.teleportTo(back.x, p.getY(), back.z);
                }
                Vec3 v = p.getDeltaMovement();
                p.setDeltaMovement(v.subtract(n.scale(Math.max(0, v.dot(n)) + 0.3)));
                p.hurtMarked = true;
                bump(n);
            } else if (!in && d < radius + MARGIN && inHeight(p)) {
                if (d < radius) {
                    Vec3 out = base.add(n.scale(radius + 1.0));
                    p.teleportTo(out.x, p.getY(), out.z);
                }
                Vec3 v = p.getDeltaMovement();
                p.setDeltaMovement(v.add(n.scale(Math.max(0, -v.dot(n)) + 0.3)));
                p.hurtMarked = true;
                bump(n);
            }
        }
    }

    // ------------------------------------------------------------------ 床

    /** 床の高さのブロック（力場の底のすぐ下）。 */
    private int floorLayer() {
        return BlockPos.containing(base.x, base.y - 0.5, base.z).getY();
    }

    /** 力場の中の床の欠けた所（空気・水・草など置き換えられるもの）を、ホログラムの床で埋める。 */
    private void fillFloor(ServerLevel level) {
        BlockState holo = SinguloBlocks.ARENA_HOLOGRAM.get().defaultBlockState();
        int y = floorLayer(), r = (int) Math.ceil(radius);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean placed = false;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                pos.set(Mth.floor(base.x) + dx, y, Mth.floor(base.z) + dz);
                if (Vec3.atCenterOf(pos).subtract(base).horizontalDistance() > radius || !level.isLoaded(pos)) {
                    continue;
                }
                BlockState state = level.getBlockState(pos);
                if (!state.is(holo.getBlock()) && (state.isAir() || state.canBeReplaced())) {
                    hologram.putIfAbsent(pos.immutable(), state);
                    level.setBlock(pos, holo, Block.UPDATE_ALL);
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5,
                            3, 0.3, 0.02, 0.3, 0.05);
                    placed = true;
                }
            }
        }
        if (placed) {
            level.playSound(null, BlockPos.containing(base), SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.0F, 0.6F);
        }
    }

    /**
     * ホログラムの床を消し、もとあったもの（水・草など）に戻す。いまもホログラムの所だけ戻す。読み込まれていないチャンクの所も
     * 読み込んで戻す（飛ばすと、覚えを捨てたあとにホログラムが残り続ける）。
     */
    private void clearFloor(ServerLevel level) {
        Block holo = SinguloBlocks.ARENA_HOLOGRAM.get();
        for (var e : hologram.entrySet()) {
            BlockPos pos = e.getKey();
            if (level.getBlockState(pos).is(holo)) {
                level.setBlock(pos, e.getValue(), Block.UPDATE_ALL);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 2, 0.3, 0.2, 0.3, 0.05);
            }
        }
        hologram.clear();
    }

    /** 床より下へ降りた中の人を、真上の床の上へ戻す（そこが埋まっていれば、部屋の中心の床へ）。 */
    private void liftToFloor(ServerLevel level, Player p) {
        double top = floorLayer() + 1;
        Vec3 at = new Vec3(p.getX(), top, p.getZ());
        if (!level.noCollision(p, p.getBoundingBox().move(at.subtract(p.position())))) {
            at = new Vec3(base.x, top, base.z);
        }
        p.teleportTo(at.x, at.y, at.z);
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.1, at.z, 12, 0.4, 0.05, 0.4, 0.1);
    }

    private void bump(Vec3 n) {
        bumpTicks = 10;
        bumpYaw = (float) Math.toDegrees(Math.atan2(n.z, n.x)) - 90;        // NineTails.direction と同じ向きの測り方
    }

    private List<Player> players(ServerLevel level, double margin) {
        AABB box = new AABB(base.x - radius - margin, base.y - 4, base.z - radius - margin,
                base.x + radius + margin, base.y + height + 4, base.z + radius + margin);
        return level.getEntitiesOfClass(Player.class, box, p -> p.isAlive() && !ArenaShield.exempt(p));
    }

    private boolean within(Player p, double r) {
        return horizontal(p.position()) < r && inHeight(p);
    }

    private boolean inHeight(Player p) {
        return p.getY() >= base.y - 1 && p.getY() < base.y + height;
    }

    private double horizontal(Vec3 p) {
        return p.subtract(base).horizontalDistance();
    }

    // ------------------------------------------------------------------ 保存

    public void save(CompoundTag tag) {
        if (!hologram.isEmpty()) {
            ListTag floor = new ListTag();
            hologram.forEach((pos, was) -> {
                CompoundTag e = new CompoundTag();
                e.putLong("pos", pos.asLong());
                e.put("was", NbtUtils.writeBlockState(was));
                floor.add(e);
            });
            tag.put("arena_floor", floor);
        }
        if (!up) {
            return;
        }
        CompoundTag t = new CompoundTag();
        t.putDouble("x", base.x);
        t.putDouble("y", base.y);
        t.putDouble("z", base.z);
        t.putDouble("radius", radius);
        t.putDouble("height", height);
        ListTag ids = new ListTag();
        for (UUID id : insiders) {
            ids.add(NbtUtils.createUUID(id));
        }
        t.put("insiders", ids);
        tag.put("arena", t);
    }

    public void load(CompoundTag tag) {
        insiders.clear();
        hologram.clear();
        var blocks = owner.level().holderLookup(Registries.BLOCK);
        for (Tag t : tag.getList("arena_floor", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            hologram.put(BlockPos.of(e.getLong("pos")), NbtUtils.readBlockState(blocks, e.getCompound("was")));
        }
        up = tag.contains("arena", Tag.TAG_COMPOUND);
        if (!up) {
            return;
        }
        CompoundTag t = tag.getCompound("arena");
        base = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
        radius = t.getDouble("radius");
        height = t.getDouble("height");
        for (Tag id : t.getList("insiders", Tag.TAG_INT_ARRAY)) {
            insiders.add(NbtUtils.loadUUID(id));
        }
    }
}
