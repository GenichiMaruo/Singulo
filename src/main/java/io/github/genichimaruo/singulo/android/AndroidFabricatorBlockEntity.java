package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.data.SavedUuids;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.ruin.AndroidJam;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 遺構の印刷台。1つの型（光刃型など。置かれたときに決まる）のアンドロイド専用。
 * 近くにプレイヤー（クリエイティブ・観戦を除く）が来ると、2〜3体を1体ずつ台の上に印刷する。
 * アンドロイドは充電が切れるとこの台へ戻って充電する。全部倒すと、半分の確率でその型の設計メモリが出て、1日（24000 tick）休む。
 */
public class AndroidFabricatorBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity {
    public static final int DETECT_RANGE = 16;
    public static final long COOLDOWN = 24_000;
    /** 1体の印刷が終わってから、次の印刷を始めるまで（台の上が空いていれば、すぐ）。 */
    static final int NEXT_PRINT_DELAY = 40;
    /** 残りのアンドロイドが全員見つからない（読み込まれていない所・別の次元にいる）まま、これだけ経ったら出撃を打ち切る（設計メモリは出ない）。 */
    static final int LOST_TIMEOUT = 6000;
    /** 打ち切ったあと、次に出撃できるまで。 */
    static final int LOST_COOLDOWN = 1200;
    /** 全部倒したときに、設計メモリが出る確率（出なくても1日休む）。 */
    public static final float MEMORY_CHANCE = 0.5F;

    @Nullable
    private AndroidKind kind;
    private final List<UUID> androids = new ArrayList<>();
    private boolean waveActive;
    private int waveSize;
    private int printed;
    private boolean printing;
    private long lastPrint;
    private long nextWave;
    /** 設計メモリが出る確率（テストで決め打ちにする。保存しない）。 */
    private float memoryChance = MEMORY_CHANCE;
    /** 倒されずにいなくなったアンドロイドがいる（このときは全滅しても設計メモリを出さない）。 */
    private boolean lost;
    /** 残りが全員見つからなくなってからの時間（tick）。 */
    private int missing;

    public AndroidFabricatorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.ANDROID_FABRICATOR.get(), pos, state);
    }

    @Nullable
    public AndroidKind kind() {
        return kind;
    }

    public void setKind(@Nullable AndroidKind kind) {
        this.kind = kind;
        setChanged();
    }

    /** 今の出撃で出ているアンドロイド（生きているもの。読み込まれていない所にいるものも含む）の数。 */
    public int alive() {
        return androids.size();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, AndroidFabricatorBlockEntity be) {
        if (level.getGameTime() % 5 != 0 || be.printing || level.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }
        be.tick((ServerLevel) level);
    }

    private void tick(ServerLevel level) {
        if (kind == null) {
            AndroidKind[] all = AndroidKind.ruinKinds();
            setKind(all[level.getRandom().nextInt(all.length)]);
        }
        // 見つからない（読み込まれていない）だけのものは、倒されたとは限らないので残す。消えたものは forget で外れる
        boolean found = false;
        for (int i = androids.size() - 1; i >= 0; i--) {
            var entity = level.getEntity(androids.get(i));
            if (entity instanceof RuinAndroid a && !a.isAlive()) {
                androids.remove(i);
                setChanged();
            } else if (entity != null) {
                found = true;
            }
        }
        if (!androids.isEmpty() && !found) {
            missing += 5;
            if (missing >= LOST_TIMEOUT) {
                androids.clear();
                lost = true;
                setChanged();
            }
        } else {
            missing = 0;
        }
        long now = level.getGameTime();
        if (waveActive) {
            if (printed < waveSize) {
                long elapsed = now - lastPrint;
                if (elapsed >= RuinAndroid.PRINT_TICKS && (elapsed >= RuinAndroid.PRINT_TICKS + NEXT_PRINT_DELAY || topClear(level))) {
                    print(level);
                }
            } else if (androids.isEmpty()) {
                waveActive = false;
                if (lost) {
                    // 倒されずにいなくなったものがいる: 設計メモリは出さず、少しして出撃し直せる
                    nextWave = now + LOST_COOLDOWN;
                    level.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.0F, 1.2F);
                } else {
                    nextWave = now + COOLDOWN;
                    cleared(level);
                }
                lost = false;
                setChanged();
            }
            return;
        }
        if (now < nextWave) {
            return;
        }
        Player player = level.getNearestPlayer(worldPosition.getX() + 0.5, worldPosition.getY() + 1, worldPosition.getZ() + 0.5,
                DETECT_RANGE, p -> !p.isSpectator() && !((Player) p).isCreative());
        if (player != null) {
            waveActive = true;
            waveSize = 2 + level.getRandom().nextInt(2);
            printed = 0;
            lost = false;
            missing = 0;
            lastPrint = now - RuinAndroid.PRINT_TICKS - NEXT_PRINT_DELAY;
            level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.0F, 1.5F);
            setChanged();
        }
    }

    /**
     * 出撃したアンドロイドがいなくなった（RuinAndroid.remove から）。killed は倒されたとき。
     * 倒されずに消えた（平和な難易度など）ものがいれば、全滅しても設計メモリを出さない。
     */
    public void forget(UUID id, boolean killed) {
        if (androids.remove(id)) {
            if (!killed) {
                lost = true;
            }
            setChanged();
        }
    }

    /** 台の上に、まだ立っているアンドロイドがいないか。 */
    private boolean topClear(ServerLevel level) {
        Vec3 top = Vec3.atBottomCenterOf(worldPosition.above());
        return level.getEntitiesOfClass(RuinAndroid.class, new net.minecraft.world.phys.AABB(top, top).inflate(0.6, 1, 0.6)).isEmpty();
    }

    /** 1体を印刷し始める。 */
    private void print(ServerLevel level) {
        if (kind == null) {
            return;
        }
        RuinAndroid a = kind.type().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (a == null) {
            return;
        }
        Vec3 top = Vec3.atBottomCenterOf(worldPosition.above());
        a.snapTo(top.x, top.y, top.z, level.getRandom().nextFloat() * 360, 0);
        a.setHome(worldPosition);
        AndroidJam.recordOrigin(level, a, worldPosition);
        a.markFacilitySpawned();                                   // 倒すと部品を少し落とす（印刷台の個体だけ）
        a.startPrinting();
        printing = true;
        try {
            if (!level.addFreshEntity(a) || !a.isAlive()) return;
        } finally {
            printing = false;
        }
        if (isRemoved()) {
            a.discard();
            return;
        }
        androids.add(a.getUUID());
        printed++;
        lastPrint = level.getGameTime();
        setChanged();
    }

    /** テスト用: 設計メモリが出る確率を決め打ちにする（1 で必ず、0 で出ない）。 */
    public void setMemoryChanceForTest(float chance) {
        memoryChance = chance;
    }

    /** 全部倒されたとき: MEMORY_CHANCE の確率で、この型の設計メモリ（小型クリスタルメモリ）が台の上に出る。 */
    private void cleared(ServerLevel level) {
        level.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.0F, 1.2F);
        if (kind == null || level.getRandom().nextFloat() >= memoryChance) {
            return;
        }
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(io.github.genichimaruo.singulo.Singulo.id(kind.memoryId()));
        Vec3 top = Vec3.atBottomCenterOf(worldPosition.above());
        net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(level, top.x, top.y + 0.2, top.z,
                new net.minecraft.world.item.ItemStack(item), 0, 0.2, 0);
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.4F);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (kind != null) {
            tag.putString("kind", kind.id);
        }
        ListTag list = new ListTag();
        for (UUID id : androids) {
            list.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(id));
        }
        tag.put("androids", list);
        tag.putBoolean("wave", waveActive);
        tag.putInt("wave_size", waveSize);
        tag.putInt("printed", printed);
        tag.putLong("last_print", lastPrint);
        tag.putLong("next_wave", nextWave);
        tag.putBoolean("lost", lost);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        kind = tag.contains("kind") ? AndroidKind.byId(tag.getStringOr("kind", "")) : null;
        androids.clear();
        for (Tag t : tag.getListOrEmpty("androids")) {
            UUID id = io.github.genichimaruo.singulo.data.SavedUuids.read(t);
            if (id != null) androids.add(id);
        }
        waveActive = tag.getBooleanOr("wave", false);
        waveSize = tag.getIntOr("wave_size", 0);
        printed = tag.getIntOr("printed", 0);
        lastPrint = tag.getLongOr("last_print", 0L);
        nextWave = tag.getLongOr("next_wave", 0L);
        lost = tag.getBooleanOr("lost", false);
    }
}
