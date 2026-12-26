package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.data.SavedUuids;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 警備機ドック。近くにプレイヤー（クリエイティブ・観戦を除く）が来ると、警備ドローンを出撃させる。
 * 出撃したドローンが全滅してから1日（24000 tick）経つと、次の出撃ができる。ドローンはドックから20ブロック以内を守る。
 */
public class GuardDockBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity {
    public static final int DETECT_RANGE = 16;
    public static final int HOME_RADIUS = 20;
    public static final long COOLDOWN = 24_000;
    static final int CHECK_INTERVAL = 20;
    /** 一波を全滅させたとき、ドローン用クリスタルメモリが出る確率（負なら段階ごとの既定: DroneKind.memoryChance）。 */
    private float memoryChance = -1;

    private int tier = 1;
    private final List<UUID> drones = new ArrayList<>();
    private long nextWave;
    /** 今の波でプレイヤーに倒されたドローンと、出撃させた数（全部倒されたときだけメモリが出る）。 */
    private final java.util.Set<UUID> killed = new java.util.HashSet<>();
    private int launched;
    private boolean launching;
    /** 旧セーブにだけ残った機体の記録は、警備範囲を読み込める状態で5分探してから打ち切る。 */
    private static final int LOST_TIMEOUT = 6000;
    private int missing;

    public GuardDockBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.GUARD_DOCK.get(), pos, state);
    }

    public int tier() {
        return tier;
    }

    public void setTier(int tier) {
        this.tier = Mth.clamp(tier, 1, 3);
        setChanged();
    }

    /** ドック1個の出撃数。段階1は2機、段階2〜3は3機。 */
    public int waveSize() {
        return Math.min(3, tier + 1);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GuardDockBlockEntity be) {
        if (level.getGameTime() % CHECK_INTERVAL != 0 || be.launching || level.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }
        be.tick((ServerLevel) level);
    }

    private void tick(ServerLevel level) {
        boolean hadDrones = launched > 0 || !drones.isEmpty();
        boolean found = false;
        for (int i = drones.size() - 1; i >= 0; i--) {
            UUID id = drones.get(i);
            Entity drone = level.getEntity(id);
            // 旧版の撃破直後は同じIDが両方の一覧にある。読み書きでは保持し、点検時に撃破済みの記録を整理する。
            if (drone == null && !killed.contains(id)) continue;
            if (drone != null && drone.isAlive()) {
                found = true;
            } else {
                drones.remove(i);
                setChanged();
            }
        }
        // 未読込の機体を撃破扱いしない。撃破・消滅の通知はドックを再読込した際にも届く。
        if (!drones.isEmpty() && !found && LoadedChunks.around(level, worldPosition, HOME_RADIUS)) {
            missing += CHECK_INTERVAL;
            if (missing >= LOST_TIMEOUT) drones.clear();
        } else {
            missing = 0;
        }
        if (hadDrones && drones.isEmpty()) {
            nextWave = level.getGameTime() + COOLDOWN;
            setChanged();
            cleared(level);
        }
        if (!drones.isEmpty() || level.getGameTime() < nextWave) {
            return;
        }
        Player player = level.getNearestPlayer(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5, DETECT_RANGE, p -> !p.isSpectator() && !((Player) p).isCreative());
        if (player != null) {
            launch(level);
        }
    }

    /** ドローンを出撃させる。 */
    public void launch(ServerLevel level) {
        if (launching || isRemoved()) return;
        launching = true;
        try {
            launchWave(level, waveSize());
        } finally {
            launching = false;
        }
    }

    private void launchWave(ServerLevel level, int size) {
        killed.clear();
        launched = 0;
        missing = 0;
        for (int i = 0; i < size; i++) {
            SecurityDrone drone = SinguloEntities.SECURITY_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            if (drone == null) {
                continue;
            }
            double angle = Math.PI * 2 * i / size;
            drone.snapTo(worldPosition.getX() + 0.5 + Math.cos(angle), worldPosition.getY() + 1.5,
                    worldPosition.getZ() + 0.5 + Math.sin(angle), level.getRandom().nextFloat() * 360, 0);
            drone.setTier(tier);
            AndroidJam.recordOrigin(level, drone, worldPosition);
            drone.markFacilitySpawned();                           // 倒すと部品を少し落とす（ドックの個体だけ）
            drone.setHomeTo(worldPosition, HOME_RADIUS);
            if (!level.addFreshEntity(drone) || !drone.isAlive()) continue;
            if (isRemoved()) {
                drone.discard();
                return;
            }
            drones.add(drone.getUUID());
            launched++;
        }
        setChanged();
    }

    /** 撃破または消滅。出撃記録にある機体だけを一度ずつ数える。 */
    public void forget(UUID id, boolean playerKill) {
        if (drones.remove(id)) {
            if (playerKill) killed.add(id);
            setChanged();
        }
    }

    /** テスト用: メモリが出る確率を決め打ちにする（1 で必ず、0 で出ない）。 */
    public void setMemoryChanceForTest(float chance) {
        memoryChance = chance;
    }

    /** 一波を全滅させたとき: 段階ごとの確率で、ドローン用クリスタルメモリがドックの上に出る（型も段階で選ぶ: DroneKind.rollMemory）。 */
    private void cleared(ServerLevel level) {
        // 一部しか出現しなかった波を少ない撃破数で達成できないようにする。
        boolean all = launched >= waveSize() && killed.size() >= launched;
        killed.clear();
        launched = 0;
        float chance = memoryChance >= 0 ? memoryChance : io.github.genichimaruo.singulo.drone.DroneKind.memoryChance(tier);
        if (!all || level.getRandom().nextFloat() >= chance) {
            return;
        }
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(io.github.genichimaruo.singulo.Singulo.id(
                io.github.genichimaruo.singulo.drone.DroneKind.rollMemory(tier, level.getRandom()).memoryId));
        var top = net.minecraft.world.phys.Vec3.atBottomCenterOf(worldPosition.above());
        var drop = new net.minecraft.world.entity.item.ItemEntity(level, top.x, top.y + 0.2, top.z,
                new net.minecraft.world.item.ItemStack(item), 0, 0.2, 0);
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
        level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.6F);
    }

    public int aliveDrones() {
        return drones.size();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("tier", tier);
        tag.putLong("next_wave", nextWave);
        ListTag list = new ListTag();
        for (UUID id : drones) {
            list.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(id));
        }
        tag.put("drones", list);
        ListTag dead = new ListTag();
        for (UUID id : killed) {
            dead.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(id));
        }
        tag.put("killed", dead);
        tag.putInt("launched", launched);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        tier = tag.contains("tier") ? Mth.clamp(tag.getIntOr("tier", 0), 1, 3) : 1;
        nextWave = tag.getLongOr("next_wave", 0L);
        drones.clear();
        for (Tag t : tag.getListOrEmpty("drones")) {
            UUID id = io.github.genichimaruo.singulo.data.SavedUuids.read(t);
            if (id != null) drones.add(id);
        }
        killed.clear();
        for (Tag t : tag.getListOrEmpty("killed")) {
            UUID id = io.github.genichimaruo.singulo.data.SavedUuids.read(t);
            if (id != null) killed.add(id);
        }
        launched = tag.getIntOr("launched", 0);
        missing = 0;
    }
}
