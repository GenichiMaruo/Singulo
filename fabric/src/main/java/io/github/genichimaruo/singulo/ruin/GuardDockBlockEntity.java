package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.drone.DroneKind;
import io.github.genichimaruo.singulo.fabric.DockMaterials;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.fabric.FacilityEntities;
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
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 警備機ドック。近くにプレイヤー（クリエイティブ・観戦を除く）が来ると、警備ドローンを出撃させる。
 * 出撃したドローンが全滅してから1日（24000 tick）経つと、次の出撃ができる。ドローンはドックから20ブロック以内を守る。
 */
public class GuardDockBlockEntity extends BlockEntity {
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

    public GuardDockBlockEntity(BlockPos pos, BlockState state) {
        super(DockMaterials.TYPE, pos, state);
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
        if (level.getGameTime() % CHECK_INTERVAL != 0 || level.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }
        be.tick((ServerLevel) level);
    }

    void tick(ServerLevel level) {
        GuardDockOutcomes.get(level).take(worldPosition).forEach(this::recordEnd);
        // A missing entity may be in an unloaded chunk or still loading. Not a
        // death: keep the UUID until a terminal notification or known death.
        for (UUID id : List.copyOf(drones)) {
            Entity e = level.getEntity(id);
            if (e != null && !e.isAlive()) recordEnd(id, false);
        }
        if (launched > 0 && drones.isEmpty()) {
            nextWave = level.getGameTime() + COOLDOWN;
            setChanged();
            cleared(level);
        }
        if (!drones.isEmpty() || level.getGameTime() < nextWave || level.getDifficulty() == Difficulty.PEACEFUL) {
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
        if (!drones.isEmpty() || launched > 0 || level.getGameTime() < nextWave
                || level.getDifficulty() == Difficulty.PEACEFUL) return;
        killed.clear();
        launched = 0;
        for (int i = 0; i < waveSize(); i++) {
            SecurityDrone drone = FacilityEntities.SECURITY_DRONE.create(level);
            if (drone == null) {
                continue;
            }
            double angle = Math.PI * 2 * i / waveSize();
            drone.moveTo(worldPosition.getX() + 0.5 + Math.cos(angle), worldPosition.getY() + 1.5,
                    worldPosition.getZ() + 0.5 + Math.sin(angle), level.random.nextFloat() * 360, 0);
            drone.setTier(tier);
            drone.markFacilitySpawned();                           // 倒すと部品を少し落とす（ドックの個体だけ）
            drone.restrictTo(worldPosition, HOME_RADIUS);
            if (level.addFreshEntity(drone)) {
                drones.add(drone.getUUID());
                launched++;
            }
        }
        setChanged();
    }

    /** Consume one confirmed terminal event. Old wave or duplicate UUIDs never count. */
    void recordEnd(UUID id, boolean playerKill) {
        if (!drones.remove(id)) return;
        if (playerKill) killed.add(id);
        setChanged();
    }

    /** テスト用: メモリが出る確率を決め打ちにする（1 で必ず、0 で出ない）。 */
    public void setMemoryChanceForTest(float chance) {
        memoryChance = chance;
    }

    /** 一波を全滅させたとき: 段階ごとの確率で、ドローン用クリスタルメモリがドックの上に出る（型も段階で選ぶ: DroneKind.rollMemory）。 */
    private void cleared(ServerLevel level) {
        boolean all = launched > 0 && killed.size() >= launched;
        killed.clear();
        launched = 0;
        float chance = memoryChance >= 0 ? memoryChance : DroneKind.memoryChance(tier);
        if (!all || level.random.nextFloat() >= chance) {
            return;
        }
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SinguloFabric.id(
                DroneKind.rollMemory(tier, level.random).memoryId));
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
            list.add(NbtUtils.createUUID(id));
        }
        tag.put("drones", list);
        ListTag dead = new ListTag();
        for (UUID id : killed) {
            dead.add(NbtUtils.createUUID(id));
        }
        tag.put("killed", dead);
        tag.putInt("launched", launched);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        tier = tag.contains("tier") ? Mth.clamp(tag.getInt("tier"), 1, 3) : 1;
        nextWave = tag.getLong("next_wave");
        drones.clear();
        for (Tag t : tag.getList("drones", Tag.TAG_INT_ARRAY)) {
            UUID id = t instanceof IntArrayTag ints && ints.size() == 4 ? NbtUtils.loadUUID(ints) : null;
            if (id != null) drones.add(id);
        }
        killed.clear();
        for (Tag t : tag.getList("killed", Tag.TAG_INT_ARRAY)) {
            UUID id = t instanceof IntArrayTag ints && ints.size() == 4 ? NbtUtils.loadUUID(ints) : null;
            if (id != null) killed.add(id);
        }
        launched = tag.getInt("launched");
    }
}
