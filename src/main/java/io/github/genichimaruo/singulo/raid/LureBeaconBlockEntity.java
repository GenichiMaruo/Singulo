package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.data.SavedUuids;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.network.RaidNoticePayload;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.storage.FixedInventory;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 誘引ビーコン（0.25.0）。画面の枠に誘引触媒を入れて起動すると、一定の時間ごとに攻撃の波が来て、遺構の部隊が遠くへ降下ポッドで
 * 群れで降りてくる。部隊はビーコン（守る核）を第一の目標にして押し寄せる。撤収するか、ビーコンの耐久が尽きるまで続く。
 * <ul>
 *   <li>波は時間で来る（前の波の敵が残っていても来る）。波ごとに数が増える。残りの敵は数えない</li>
 *   <li>プレイヤーが死んでも、範囲から離れても続く</li>
 *   <li>降りてくる前に、落ちる場所を光の柱と音で知らせる（遠くからも見える）</li>
 *   <li>波を1つ守り切る（次の波が来る）たびに、段階の報酬表を引いて、ビーコンの報酬の枠へ出す。枠がいっぱいなら、空くまで中で待つ</li>
 *   <li>撤収はいつでもできる。負けても、すぐにまた起動できる</li>
 *   <li>画面の「範囲」で、部隊が降りてこない内側と降りてくる帯をホログラムで見せる（{@link #preview}。クライアントへ送る）</li>
 * </ul>
 * 仕様の決まりは docs/0.25.0/base-defense.md。数値の決まりは {@link RaidWaves}。
 */
public class LureBeaconBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements AbstractMachineBlock.MenuOpener, AbstractMachineBlock.BreakListener, io.github.genichimaruo.singulo.machine.MachineReport.Source {
    public static final int IDLE = 0, ACTIVE = 1;
    /** ビーコンの耐久と、波を守り切るたびに直る量。 */
    public static final int MAX_INTEGRITY = 100, REPAIR_PER_WAVE = 20;
    /** 起動してから1波目まで・波の間隔・降下の予告（tick）。 */
    public static final int FIRST_WAVE_DELAY = 100, WAVE_INTERVAL = 1200, WARN_TICKS = 200;
    /** 戦況の知らせをボスバーの下に出しておく長さ（tick）。 */
    public static final int NOTICE_TICKS = 80;
    /** 人数の数え方と、ボスバーを見せる範囲（ビーコンから）。 */
    public static final double PARTICIPATION = 80;
    /** 降下ポッドが落ちる距離（ビーコンから）。遠くに降りて、群れで押し寄せる。 */
    public static final double DROP_MIN = 90, DROP_MAX = 110;
    /** 落ちる場所の予告（光の柱）を見せる距離。 */
    /** 手元で描く、落ちる場所の予告（0.27.0。光の柱は LureBeaconRenderer が描く）。land はゲームの時刻。 */
    public record Warning(Vec3 at, long land, boolean commander) {}
    private List<Warning> clientWarnings = List.of();
    /** 送った予告の印（変わったら送り直す）。 */
    private long warningsSent;
    /** 同じ方向の降下の間隔（tick。一度にまとめて落ちてこないように）。 */
    static final int DROP_STAGGER = 6;
    /** 体力の倍率を部隊の個体に付ける名前（取り除くときに探せるように）。 */
    static final Identifier HEALTH_MODIFIER = Singulo.id("raid_health");
    static final Identifier BREAKER_SCALE_MODIFIER = Singulo.id("raid_breaker_scale");
    static final Identifier BREAKER_SPEED_MODIFIER = Singulo.id("raid_breaker_speed");
    /** 報酬の枠の数。 */
    public static final int REWARD_SLOTS = 18;
    /** 画面に送る値。 */
    public static final int D_STATE = 0, D_STAGE = 1, D_WAVE = 2, D_INTEGRITY = 3, D_TIME_LEFT = 4, D_NEXT_COUNT = 5,
            D_WAITING = 6, D_PREVIEW = 7, D_ZONE = 8, D_MARKS = 9, D_CHOICES = 10, D_STELLAR_READY = 11, COUNT = 12;
    /** ボタン: 起動・撤収・範囲のホログラムの表示の切り替え。 */
    public static final int BUTTON_START = 0, BUTTON_RETREAT = 1, BUTTON_PREVIEW = 2, BUTTON_ZONE_UP = 3, BUTTON_ZONE_DOWN = 4,
            BUTTON_CLEAR_MARKS = 5;
    /** 指揮官の報酬: 防衛素材 i を選ぶ（BUTTON_CHOOSE + i）。 */
    public static final int BUTTON_CHOOSE = 10;
    /** 壊せる区画の半径（起動前に選ぶ）。 */
    public static final int ZONE_MIN = 16, ZONE_MAX = 48, ZONE_STEP = 8, ZONE_DEFAULT = 32;
    /** 建て直しの印の数の上限（古いものから消す）。 */
    public static final int MARK_LIMIT = 512;
    /** 指揮官を倒したときに選べる防衛素材と、1回に受け取る数。 */
    public static final String[] CHOICE_ITEMS = {"particle_focus_lens", "gravity_well_core", "regenerative_plating", "jamming_signal_core"};
    public static final int CHOICE_COUNT = 4;
    /** 架橋係が置けるホログラムの足場の数（防衛戦1回ぶん）と、置ける距離（ビーコンから、水平）。 */
    public static final int HOLOGRAM_LIMIT = 768;
    public static final double HOLOGRAM_RANGE = DROP_MAX + 24;
    /**
     * 守りの設備の数を数える範囲（ビーコンからの水平の距離）。降下帯の外の縁から砲台の射程まで含める
     * （降下地点のそばに並べて割増を逃れられないように）。
     */
    public static final double DEVICE_RANGE = DROP_MAX + DefenseDeviceBlockEntity.TURRET_RANGE + 4;
    /** 指揮官が降りる、シールドの縁からの距離。 */
    static final double SHIELD_EDGE_DROP = 3;

    /** 建て直しの印（壊された物の元の場所と向き）。 */
    public record Mark(BlockPos pos, BlockState state) {}

    private int state = IDLE;
    private int stage = RaidWaves.MIN_STAGE;
    /** 高脅威の誘引触媒で始めた防衛戦か（部隊が強く、報酬が多い。保存する）。 */
    private boolean threat;
    /** 星界の誘引触媒で始めた防衛戦か（0.26.0。高脅威よりさらに強く、波がもう1方向から来る。報酬は raid/stellar。保存する）。 */
    private boolean stellar;
    private int clientCoreStage;
    private int wave;
    private long session;
    /** 防衛戦が変わっても残る返却先。初めて建材を持ち出すときに割り当てる。 */
    @Nullable private UUID recoveryId;
    private static final String LOOT_SOURCE = "singulo:raid_loot_source";
    private int integrity = MAX_INTEGRITY;
    /** 次の波が来る時刻。 */
    private long nextWaveAt;
    /** 今の波の来る方向。 */
    private List<Float> directions = new ArrayList<>();
    /** 出ている部隊（同時に出る数の上限に数える。いなくなったものは外す）。 */
    private final Set<UUID> raiders = new LinkedHashSet<>();
    private final List<PendingDrop> pending = new ArrayList<>();
    /** 報酬の枠に入りきらず、空くのを待っている報酬（捨てない）。 */
    private final List<ItemStack> waiting = new ArrayList<>();
    /** 誘引触媒の枠。 */
    private final ItemStackHandler catalyst = new ItemStackHandler(1) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level instanceof ServerLevel server && !active()) {
                server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
            }
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stageOf(stack) > 0;
        }
    };
    /** 報酬の枠（取り出すだけ）。 */
    private final ItemStackHandler rewards = new ItemStackHandler(REWARD_SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (!filling) {
                refill(slot);
            }
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return filling;
        }
    };
    private boolean filling;
    /** 降下の範囲のホログラムを見せるか（保存し、クライアントへ送る）。 */
    private boolean preview;
    /** 起動した人（部隊は、この人として壊す。倒して取り返した物がすぐ持ち物に入るのも、この人と仲間）。 */
    @Nullable
    private UUID starter;
    /** 壊せる区画の半径（保存し、クライアントへ送る）。 */
    private int zoneRadius = ZONE_DEFAULT;
    /** 建て直しの印（保存し、クライアントへ送る）。 */
    private final List<Mark> marks = new ArrayList<>();
    private boolean marksDirty;
    /** 指揮官を倒して、まだ選んでいない報酬の数。 */
    private int choices;
    /** この防衛戦で、支援型の設計メモリを渡したか（10波目以降の指揮官で1つ。0.26.0）。 */
    private boolean medicGiven;
    /** 支援型の設計メモリが出る、指揮官を倒した波の下限。 */
    public static final int MEDIC_WAVE = 10;
    /** 防衛記録（保存し、画面を開いている人に送る。0.26.0）。 */
    private final RaidLog log = new RaidLog();
    private boolean logDirty;
    /** 撤収・負けではなく、ビーコンが外されて終わるとき（記録の終わり方）。 */
    private boolean removing;
    /** 架橋係が置いたホログラムの足場（保存する。防衛戦が終わると消す）。 */
    private final Set<BlockPos> holograms = new java.util.LinkedHashSet<>();

    /** この防衛戦で、高所用の降下足場を出したか（保存する）。 */
    private boolean elevated;
    /** 進めずに取り残された部隊を引き上げるまで（tick）。はるか下にいるときと、足場の上で止まったとき。 */
    static final int STRANDED_BELOW = 600, STRANDED_ON_SCAFFOLD = 1200;
    /** 部隊ごとの、いちばんビーコンに近づいた距離と、そのときの時刻（保存しない。読み込み直すと数え直す）。 */
    private final java.util.Map<UUID, Approach> approaches = new java.util.HashMap<>();

    private record Approach(double best, long since) {}

    @Nullable
    private ServerBossEvent bar;
    /** テスト用: 降下ポッドを出さない（数えるだけ）と、波の間隔。保存しない。 */
    private boolean dropsForTest = true;
    private int waveInterval = WAVE_INTERVAL;
    /** テスト用に縮められる降下帯（保存しない）。 */
    private double dropNear = DROP_MIN, dropFar = DROP_MAX;

    /** 降りてくることが決まった敵。 */
    private record PendingDrop(Vec3 at, long land, AndroidKind kind, int role, int originWave, boolean pad, boolean[] podLaunched) {
        boolean commander() {
            return role == RaidWaves.ROLE_COMMANDER;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putDouble("x", at.x);
            t.putDouble("y", at.y);
            t.putDouble("z", at.z);
            t.putLong("land", land);
            t.putString("kind", kind.id);
            t.putBoolean("commander", commander());
            t.putInt("role", role);
            t.putInt("origin_wave", originWave);
            if (pad) t.putBoolean("pad", true);
            return t;
        }

        @Nullable
        static PendingDrop load(CompoundTag t, int currentWave) {
            AndroidKind kind = AndroidKind.byId(t.getStringOr("kind", ""));
            if (kind == null) return null;
            if (!t.getDouble("x").isPresent() || !t.getDouble("y").isPresent() || !t.getDouble("z").isPresent()) return null;
            Vec3 at = new Vec3(t.getDoubleOr("x", 0.0), t.getDoubleOr("y", 0.0), t.getDoubleOr("z", 0.0));
            if (!Double.isFinite(at.x) || !Double.isFinite(at.y) || !Double.isFinite(at.z)
                    || !Level.isInSpawnableBounds(BlockPos.containing(at))) return null;
            int role = t.contains("role") ? t.getIntOr("role", 0) : t.getBooleanOr("commander", false) ? RaidWaves.ROLE_COMMANDER : RaidWaves.ROLE_NORMAL;
            int originWave = t.getLong("origin_wave").isPresent() ? Math.max(1, t.getIntOr("origin_wave", 0)) : Math.max(1, currentWave);
            return new PendingDrop(at, t.getLongOr("land", 0L), kind, role, originWave, t.getBooleanOr("pad", false), new boolean[1]);
        }
    }

    public LureBeaconBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.LURE_BEACON.get(), pos, state);
    }

    // ------------------------------------------------------------------ 読み取り

    public int state() {
        return state;
    }

    public int stage() {
        return stage;
    }

    /** 高脅威の誘引触媒で始めた防衛戦か。 */
    public boolean threat() {
        return threat;
    }

    /** 星界の誘引触媒で始めた防衛戦か。 */
    public boolean stellar() {
        return stellar;
    }

    public int wave() {
        return wave;
    }

    public long session() {
        return session;
    }

    public int integrity() {
        return integrity;
    }

    public int pendingDrops() {
        return pending.size();
    }

    private static int troopSize(int role) {
        return role == RaidWaves.ROLE_CARRIER ? 2 : 1;
    }

    private int committedTroops() {
        int count = raiders.size();
        for (PendingDrop drop : pending) count += troopSize(drop.role);
        return count;
    }

    public Set<UUID> raiders() {
        return java.util.Collections.unmodifiableSet(raiders);
    }

    public List<Float> directions() {
        return java.util.Collections.unmodifiableList(directions);
    }

    public boolean active() {
        return state != IDLE;
    }

    public ItemStackHandler catalyst() {
        return catalyst;
    }

    public ItemStackHandler rewards() {
        return rewards;
    }

    /** 降下の範囲のホログラムを見せるか。 */
    public boolean preview() {
        return preview;
    }

    public int zoneRadius() {
        return zoneRadius;
    }

    /** 建て直しの印（クライアントでも読める）。 */
    public List<Mark> marks() {
        return java.util.Collections.unmodifiableList(marks);
    }

    public int choices() {
        return choices;
    }

    /** テスト用・画面用: 壊せる区画の半径を決める（防衛戦の間は変えない）。 */
    public void setZoneRadius(int r) {
        if (!active()) {
            zoneRadius = Mth.clamp(r, ZONE_MIN, ZONE_MAX);
            setChanged();
        }
    }

    /** その位置が壊せる区画の中か（ビーコンから水平に区画の半径、上下にも同じだけ）。 */
    public boolean inZone(BlockPos p) {
        double dx = p.getX() - worldPosition.getX(), dz = p.getZ() - worldPosition.getZ();
        return dx * dx + dz * dz <= (zoneRadius + 0.5) * (zoneRadius + 0.5) && Math.abs(p.getY() - worldPosition.getY()) <= zoneRadius;
    }

    /** 部隊が壊すときの名義（起動した人。いなければ名前のない代わりの人）。 */
    public net.minecraft.world.entity.player.Player actor(ServerLevel level) {
        UUID id = starter != null ? starter : UUID.nameUUIDFromBytes("singulo:raid".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(id, "[Singulo Raid]"));
    }

    /** 倒して取り返した物を、そのまま持ち物に受け取れる人か（起動した人と、その仲間）。 */
    boolean mayClaim(ServerLevel level, Player player) {
        if (starter == null || player.getUUID().equals(starter)) {
            return true;
        }
        Player owner = level.getPlayerByUUID(starter);
        return owner != null && player.isAlliedTo(owner);
    }

    /** 建て直しの印を付ける（同じ場所の古い印は消す）。部隊が置いたホログラムの足場は建て直す物ではないので、印を付けず、足場の数から外す。 */
    public void mark(BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof RaidHologramBlock) {
            holograms.remove(pos);
            setChanged();
            return;
        }
        marks.removeIf(m -> m.pos.equals(pos));
        if (marks.size() >= MARK_LIMIT) {
            marks.remove(0);
        }
        marks.add(new Mark(pos.immutable(), state));
        marksDirty = true;
        setChanged();
    }

    /** 元のブロックが戻った印を消す。 */
    private void pruneMarks(ServerLevel level) {
        if (marks.removeIf(m -> {
            var current = LoadedChunks.state(level, m.pos);
            return current != null && current.is(m.state.getBlock());
        })) {
            marksDirty = true;
            setChanged();
        }
    }

    public Set<BlockPos> holograms() {
        return java.util.Collections.unmodifiableSet(holograms);
    }

    /**
     * 架橋係が、pos（空気）にホログラムの足場を置く。置けたら true。置けるのは防衛戦の間、ビーコンから {@link #HOLOGRAM_RANGE}
     * ブロック以内、{@link #HOLOGRAM_LIMIT} 個まで。起動した人として置く（土地保護などで起動した人が置けない所には置かない）。
     */
    public boolean placeHologram(ServerLevel level, Raider r, BlockPos pos) {
        long expected = session;
        if (!projectScaffold(level, pos, () -> commands(r, expected))) return false;
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.HOSTILE, 0.8F, 1.6F);
        r.noteRaidProgress();
        return true;
    }

    /** 足場を1つ置いて覚える。valid は、設置のイベントをまたいでも置いてよいか（防衛戦が続いているかなど）。 */
    boolean projectScaffold(ServerLevel level, BlockPos pos, java.util.function.BooleanSupplier valid) {
        if (!valid.getAsBoolean() || holograms.size() >= HOLOGRAM_LIMIT) return false;
        var original = LoadedChunks.state(level, pos);
        if (original == null || !original.isAir()) {
            return false;
        }
        double dx = pos.getX() + 0.5 - (worldPosition.getX() + 0.5), dz = pos.getZ() + 0.5 - (worldPosition.getZ() + 0.5);
        if (dx * dx + dz * dz > HOLOGRAM_RANGE * HOLOGRAM_RANGE) {
            return false;
        }
        BlockState holo = SinguloBlocks.RAID_HOLOGRAM.get().defaultBlockState();
        if (!level.getEntities((Entity) null, new net.minecraft.world.phys.AABB(pos), e -> e.isAlive() && !e.isSpectator() && e.blocksBuilding).isEmpty()) {
            return false;
        }
        var player = actor(level);
        if (!level.mayInteract(player, pos) || !valid.getAsBoolean() || LoadedChunks.state(level, pos) != original) return false;
        var snapshot = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, pos);
        if (!level.setBlock(pos, holo, Block.UPDATE_ALL)) return false;
        // 設置の通知で別のブロックが置かれたり、防衛戦が終わったりする。自分の足場だけを取り消す。
        if (LoadedChunks.state(level, pos) != holo) return false;
        boolean denied = net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                snapshot, level.getBlockState(pos.below()), player)).isCanceled();
        if (LoadedChunks.state(level, pos) != holo) return false;
        if (denied || !valid.getAsBoolean() || holograms.size() >= HOLOGRAM_LIMIT) {
            snapshot.restore(Block.UPDATE_ALL);
            return false;
        }
        holograms.add(pos.immutable());
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.02);
        setChanged();
        return true;
    }

    /** ホログラムの足場をすべて消す（防衛戦が終わったとき）。読み込まれていない所の足場は、読み込まれたときに自分で消える。 */
    private void clearHolograms(ServerLevel level) {
        // 足場を消すと隣接ブロックに通知され、その場で追跡中の足場が変わることがある。
        var placed = List.copyOf(holograms);
        holograms.clear();
        for (BlockPos p : placed) {
            var current = LoadedChunks.state(level, p);
            if (current != null && current.is(SinguloBlocks.RAID_HOLOGRAM.get())) {
                RaidHologramBlock.vanish(level, p);
            }
        }
    }

    /** pos から水平に radius ブロック以内に、防衛戦をしているビーコンがあるか（ホログラムの足場が残ってよいか）。 */
    public static boolean defendingWithin(Level level, BlockPos pos, double radius) {
        Set<LureBeaconBlockEntity> set = DEFENDING.get(level);
        if (set == null) return false;
        for (LureBeaconBlockEntity be : set) {
            double dx = be.worldPosition.getX() - pos.getX(), dz = be.worldPosition.getZ() - pos.getZ();
            if (!be.isRemoved() && be.active() && dx * dx + dz * dz <= radius * radius) {
                return true;
            }
        }
        return false;
    }

    /** 防衛戦をしているビーコン（次元ごと。プログラムの raid_* が近くのものを探す）。 */
    private static final java.util.Map<Level, Set<LureBeaconBlockEntity>> DEFENDING = new java.util.WeakHashMap<>();

    private void track(boolean on) {
        if (level == null || level.isClientSide()) return;
        Set<LureBeaconBlockEntity> set = DEFENDING.computeIfAbsent(level, l -> java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));
        if (on) set.add(this); else set.remove(this);
    }

    /** 水平の距離 radius 以内で防衛戦をしているビーコンのうち、いちばん近いもの（なければ null）。 */
    @Nullable
    public static LureBeaconBlockEntity defendingNear(Level level, BlockPos pos, double radius) {
        Set<LureBeaconBlockEntity> set = DEFENDING.get(level);
        if (set == null) return null;
        LureBeaconBlockEntity best = null;
        double bestD = radius * radius;
        for (LureBeaconBlockEntity be : set) {
            double dx = be.worldPosition.getX() - pos.getX(), dz = be.worldPosition.getZ() - pos.getZ();
            double d = dx * dx + dz * dz;
            if (!be.isRemoved() && be.active() && d <= bestD) {
                best = be;
                bestD = d;
            }
        }
        return best;
    }

    /** pos が参加範囲に入る、防衛戦をしているビーコン（いちばん近いもの。なければ null）。 */
    @Nullable
    public static LureBeaconBlockEntity activeNear(Level level, Vec3 pos) {
        Set<LureBeaconBlockEntity> set = DEFENDING.get(level);
        if (set == null) return null;
        LureBeaconBlockEntity best = null;
        double bestD = PARTICIPATION * PARTICIPATION;
        for (LureBeaconBlockEntity be : set) {
            double d = Vec3.atCenterOf(be.worldPosition).distanceToSqr(pos);
            if (!be.isRemoved() && be.active() && d <= bestD) {
                best = be;
                bestD = d;
            }
        }
        return best;
    }

    /** 次の波までの秒数（防衛戦をしていなければ 0）。 */
    public long secondsToNextWave() {
        return state == IDLE || level == null ? 0 : seconds(Math.max(0, nextWaveAt - level.getGameTime()));
    }

    /** 工場モニター・Jade: 防衛戦の波、ビーコンの耐久、出ている敵、次の波まで。 */
    @Override
    public io.github.genichimaruo.singulo.machine.MachineReport report() {
        if (state == IDLE) {
            return io.github.genichimaruo.singulo.machine.MachineReport.simple(io.github.genichimaruo.singulo.machine.MachineReport.State.IDLE,
                    Component.translatable("gui.singulo.lure_beacon.state.idle"), 0, 0);
        }
        List<Component> details = List.of(
                Component.translatable("gui.singulo.lure_beacon.report.integrity", integrity, MAX_INTEGRITY),
                Component.translatable("gui.singulo.lure_beacon.report.enemies", committedTroops()),
                Component.translatable("gui.singulo.lure_beacon.report.next", secondsToNextWave()));
        var st = integrity <= MAX_INTEGRITY / 4 ? io.github.genichimaruo.singulo.machine.MachineReport.State.WARN
                : io.github.genichimaruo.singulo.machine.MachineReport.State.RUN;
        return new io.github.genichimaruo.singulo.machine.MachineReport(st, wave == 0
                ? Component.translatable("gui.singulo.lure_beacon.state.first", secondsToNextWave())
                : Component.translatable("gui.singulo.lure_beacon.state.wave", wave), details, integrity, MAX_INTEGRITY, 0, 0, 0, 0,
                ItemStack.EMPTY, 0, List.of(), 0);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (state != IDLE) track(true);
        if (level != null && !level.isClientSide()) {
            LOADED.computeIfAbsent(level, l -> java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>())).add(this);
        }
    }

    /** 読み込まれているビーコン（次元ごと。作業指令台の建て直しの注文が、近くのものを探す。0.26.0）。 */
    private static final java.util.Map<Level, Set<LureBeaconBlockEntity>> LOADED = new java.util.WeakHashMap<>();

    public static void clearLoaded() {
        LOADED.clear();
    }

    /** 水平の距離 radius 以内の、読み込まれているビーコン（近い順）。 */
    public static List<LureBeaconBlockEntity> loadedNear(Level level, BlockPos pos, double radius) {
        Set<LureBeaconBlockEntity> set = LOADED.get(level);
        if (set == null) return List.of();
        List<LureBeaconBlockEntity> out = new ArrayList<>();
        for (LureBeaconBlockEntity be : set) {
            double dx = be.worldPosition.getX() - pos.getX(), dz = be.worldPosition.getZ() - pos.getZ();
            if (!be.isRemoved() && dx * dx + dz * dz <= radius * radius && LoadedChunks.blockEntity(level, be.worldPosition) == be) out.add(be);
        }
        out.sort(java.util.Comparator.comparingDouble(be -> be.worldPosition.distSqr(pos)));
        return out;
    }

    /** 建て直しで、報酬の枠の物を使ってよい人か（起動した人と、その仲間。起動前なら誰でも）。 */
    public boolean mayUseRewards(ServerLevel level, Player player) {
        return mayClaim(level, player);
    }

    /** 枠に入りきらずに待っている報酬の数。 */
    public int waitingCount() {
        return waiting.stream().mapToInt(ItemStack::getCount).sum();
    }

    // ------------------------------------------------------------------ 誘引触媒

    private static final String THREAT_PREFIX = "high_threat_";
    /** 星界の誘引触媒（0.26.0。段階5の高脅威で、天文観測所の記録がそろうと使える）。 */
    public static final String STELLAR_CATALYST = "stellar_lure_catalyst";

    /** 誘引触媒の段階（誘引触媒（段階2〜5）と、高脅威の誘引触媒（段階2〜5）。触媒でなければ 0）。 */
    public static int stageOf(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!Singulo.MODID.equals(id.getNamespace())) return 0;
        if (id.getPath().equals(STELLAR_CATALYST)) return RaidWaves.MAX_STAGE;
        String path = id.getPath().startsWith(THREAT_PREFIX) ? id.getPath().substring(THREAT_PREFIX.length()) : id.getPath();
        if (!path.startsWith("lure_catalyst_")) return 0;
        return switch (path) {
            case "lure_catalyst_2" -> 2;
            case "lure_catalyst_3" -> 3;
            case "lure_catalyst_4" -> 4;
            case "lure_catalyst_5" -> 5;
            default -> 0;
        };
    }

    /** 高脅威の誘引触媒か（星界の誘引触媒も高脅威）。 */
    public static boolean threatOf(ItemStack stack) {
        return stageOf(stack) > 0 && (stellarOf(stack) || BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().startsWith(THREAT_PREFIX));
    }

    /** 星界の誘引触媒か。 */
    public static boolean stellarOf(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return Singulo.MODID.equals(id.getNamespace()) && id.getPath().equals(STELLAR_CATALYST);
    }

    /** 起動できないわけ（起動できれば null）: 止まっていない・無効・ピースフル・触媒がない。 */
    @Nullable
    public static String problem(int state, int catalystStage, boolean enabled, boolean peaceful) {
        return problem(state, catalystStage, enabled, peaceful, false);
    }

    /** 起動できないわけ。stellarLocked は、星界の誘引触媒なのに天文観測所の記録がそろっていないとき。 */
    @Nullable
    public static String problem(int state, int catalystStage, boolean enabled, boolean peaceful, boolean stellarLocked) {
        if (state != IDLE) return "active";
        if (!enabled) return "disabled";
        if (peaceful) return "peaceful";
        if (catalystStage == 0) return "no_catalyst";
        if (stellarLocked) return "stellar_records";
        return null;
    }

    static boolean enabled() {
        return !ServerConfig.SPEC.isLoaded() || ServerConfig.RAID_ENABLED.get();
    }

    /**
     * 枠の誘引触媒で起動を試す。始められなければ、理由をプレイヤーに伝えて false。始めたら触媒を1つ使う。
     */
    public boolean tryStart(ServerLevel level, @Nullable Player player) {
        int s = stageOf(catalyst.getStackInSlot(0));
        boolean hard = threatOf(catalyst.getStackInSlot(0));
        boolean star = stellarOf(catalyst.getStackInSlot(0));
        boolean locked = star && !io.github.genichimaruo.singulo.astro.SpaceRecords.get(level.getServer()).stellarReady();
        String why = problem(state, s, enabled(), level.getDifficulty() == Difficulty.PEACEFUL, locked);
        if (why != null) {
            if (player != null && !why.equals("active")) {
                player.sendOverlayMessage(Component.translatable("gui.singulo.lure_beacon.problem." + why));
            }
            return false;
        }
        catalyst.extractItem(0, 1, false);
        starter = player == null ? null : player.getUUID();
        start(level, s, hard, star);
        if (player != null) {
            int n = machinesInZone(level);
            if (n > 0) {
                player.sendSystemMessage(Component.translatable("gui.singulo.lure_beacon.zone_machines", zoneRadius, n)
                        .withStyle(ChatFormatting.GOLD));
            }
        }
        return true;
    }

    /** 壊せる区画にある、中身を持つブロック（機械・容器）の数（読み込まれている所だけ）。 */
    int machinesInZone(ServerLevel level) {
        int n = 0;
        int r = zoneRadius;
        for (int cx = (worldPosition.getX() - r) >> 4; cx <= (worldPosition.getX() + r) >> 4; cx++) {
            for (int cz = (worldPosition.getZ() - r) >> 4; cz <= (worldPosition.getZ() + r) >> 4; cz++) {
                var chunk = LoadedChunks.get(level, cx, cz);
                if (chunk == null) continue;
                for (BlockPos p : chunk.getBlockEntitiesPos()) {
                    if (!p.equals(worldPosition) && inZone(p)) n++;
                }
            }
        }
        return n;
    }

    /** 段階 s の防衛戦を始める（テストからも呼ぶ）。1波目は少しあとに来る。 */
    public void start(ServerLevel level, int s) {
        start(level, s, false);
    }

    /** 段階 s の防衛戦を始める。hard なら高脅威（部隊が強く、報酬が多い）。 */
    public void start(ServerLevel level, int s, boolean hard) {
        start(level, s, hard, false);
    }

    /** 段階 s の防衛戦を始める。star なら星界（高脅威よりさらに強く、波がもう1方向から来て、報酬は raid/stellar）。 */
    public void start(ServerLevel level, int s, boolean hard, boolean star) {
        stage = RaidWaves.clampStage(s);
        stellar = star;
        threat = hard || star;
        wave = 0;
        session = level.getRandom().nextLong();
        integrity = MAX_INTEGRITY;
        raiders.clear();
        pending.clear();
        approaches.clear();
        elevated = false;
        state = ACTIVE;
        track(true);
        medicGiven = false;
        log.beginRun(stage, threat, stellar);
        logChanged();
        nextWaveAt = level.getGameTime() + FIRST_WAVE_DELAY;
        directions = new ArrayList<>();
        level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.2F, 0.6F);
        level.playSound(null, worldPosition, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 4.0F, 1.2F);
        tell(level, Component.translatable(stellar ? "gui.singulo.lure_beacon.start_stellar"
                : threat ? "gui.singulo.lure_beacon.start_threat" : "gui.singulo.lure_beacon.start", stage,
                seconds(FIRST_WAVE_DELAY)), false);
        setLit(level, true);
        setChanged();
    }

    // ------------------------------------------------------------------ 毎tick

    public static void serverTick(Level level, BlockPos pos, BlockState state, LureBeaconBlockEntity be) {
        be.tick((ServerLevel) level);
    }

    // Only active miners retain a wall. The last miner leaving releases the entry.
    static final class WallWork {
        final BlockState state;
        int miners;
        int progress;
        long lastWorked;
        WallWork(BlockState state) { this.state = state; }
    }
    private final java.util.Map<BlockPos, WallWork> walls = new java.util.HashMap<>();

    WallWork beginWall(BlockPos pos, BlockState state) {
        WallWork work = walls.get(pos);
        if (work == null || work.state != state) {
            work = new WallWork(state);
            walls.put(pos.immutable(), work);
        }
        work.lastWorked = getLevel().getGameTime();
        work.miners++;
        return work;
    }

    void leaveWall(BlockPos pos, WallWork work) {
        if (--work.miners == 0) walls.remove(pos, work);
    }

    private void tick(ServerLevel level) {
        long nowTick = level.getGameTime();
        long warnings = pending.size();
        for (PendingDrop d : pending) warnings = warnings * 31 + d.land + Double.hashCode(d.at.x);
        if (warnings != warningsSent) {
            warningsSent = warnings;
            marksDirty = true;                         // 落ちる場所の予告を送り直す（10 tick ごとにまとめて）
        }
        if (!walls.isEmpty() && nowTick % 40 == 0) {
            walls.values().removeIf(work -> nowTick - work.lastWorked > 40);
        }
        long time = level.getGameTime();
        if (!marks.isEmpty() && time % 40 == 0) {
            pruneMarks(level);
        }
        if (marksDirty && time % 10 == 0) {
            marksDirty = false;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
        if (logDirty && time % 20 == 0) {
            logDirty = false;
            for (ServerPlayer viewer : level.players()) {
                if (viewer.containerMenu instanceof LureBeaconMenu m && m.pos().equals(worldPosition)) sendLog(viewer);
            }
        }
        if (state == IDLE) {
            if (bar != null) {
                bar.removeAllPlayers();
                bar = null;
            }
            return;
        }
        long now = level.getGameTime();
        if (now >= nextWaveAt) {
            nextWave(level, now);
        }
        tickDrops(level, now);
        if (!active() || isRemoved()) return;
        if (now % 100 == 0) {
            prune(level);
            recallStranded(level, now);
            if (!active() || isRemoved()) return;
        }
        if (now % 10 == 0) {
            updateBar(level, now);
        }
    }

    /** 次の波: 前の波を守り切ったぶんの報酬を出し、ビーコンを少し直して、新しい波の降下を決める。 */
    private void nextWave(ServerLevel level, long now) {
        int players = participantCount(level);
        if (wave > 0) {
            payWave(level, wave, players);
            integrity = Math.min(MAX_INTEGRITY, integrity + REPAIR_PER_WAVE);
        }
        if (wave < Integer.MAX_VALUE) wave++;
        log.beginWave(wave);
        logChanged();
        nextWaveAt = now + waveInterval;
        directions = RaidWaves.directions(wave, level.getRandom(), stellar);
        int total = RaidWaves.count(stage, wave);
        boolean commanderWave = RaidWaves.commanderWave(wave);
        int budget = Math.min(total, Math.max(0, RaidWaves.concurrent(players) - committedTroops()));
        int room = Math.max(0, budget - (commanderWave ? 1 : 0));
        int incoming = commanderWave ? 1 : 0;
        int regulars = total - (commanderWave ? 1 : 0);
        int arrivals = 0;
        // 地上が低すぎる方向には、ビーコンの高さに足場を出す。設置の通知で防衛戦が終わることがある
        long expected = session;
        BlockPos[] pads = new BlockPos[directions.size()];
        for (int i = 0; i < pads.length && dropsForTest; i++) {
            pads[i] = highPad(level, directions.get(i));
            if (!inSession(expected)) return;
        }
        boolean[] crewed = new boolean[pads.length];
        for (int index = 0; index < regulars && room > 0; index++) {
            int role = RaidWaves.role(stage, wave, index);
            int size = troopSize(role);
            if (size > room) continue;
            int side = index % pads.length;
            if (pads[side] != null && !crewed[side] && (role == RaidWaves.ROLE_BUILDER || foot(role))) {
                role = RaidWaves.ROLE_BUILDER;         // どの足場にも、橋を架ける者を1体は降ろす
                crewed[side] = true;
            }
            scheduleDrop(level, now, index, arrivals++, role, pads[side]);
            incoming += size;
            room -= size;
        }
        Vec3 commanderAt = commanderWave ? scheduleDrop(level, now, total - 1, arrivals, RaidWaves.ROLE_COMMANDER,
                pads[(total - 1) % pads.length]) : null;
        level.playSound(null, worldPosition, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 4.0F, 1.0F);
        List<BlockPos> zones = new ArrayList<>();
        for (int i = 0; i < pads.length; i++) {
            zones.add(pads[i] != null ? pads[i] : dropZone(directions.get(i)));
        }
        notice(level, Component.translatable("gui.singulo.lure_beacon.wave", wave, incoming), RaidNoticePayload.INFO, zones, NOTICE_TICKS + 20);
        if (commanderWave) {
            notice(level, Component.translatable("gui.singulo.lure_beacon.next_commander"), RaidNoticePayload.DANGER,
                    List.of(commanderAt != null ? BlockPos.containing(commanderAt) : dropZone(directions.get((total - 1) % directions.size()))),
                    NOTICE_TICKS + 20);
        }
        setChanged();
    }

    /** 方向 dir（度）の降下帯の真ん中。知らせの矢印が指す所。 */
    private BlockPos dropZone(float dir) {
        Vec3 c = Vec3.atCenterOf(worldPosition);
        double mid = (dropNear + dropFar) / 2;
        return BlockPos.containing(c.x - Mth.sin(dir * Mth.DEG_TO_RAD) * mid, c.y, c.z + Mth.cos(dir * Mth.DEG_TO_RAD) * mid);
    }

    /** 降下を待ちの列に入れる。落ちる場所を返す（降下を止めた検査では null）。 */
    @Nullable
    private Vec3 scheduleDrop(ServerLevel level, long now, int index, int arrival, int role, @Nullable BlockPos pad) {
        if (!dropsForTest) return null;
        boolean commander = role == RaidWaves.ROLE_COMMANDER;
        float dir = directions.get(index % directions.size());
        Vec3 at;
        if (pad != null && role != RaidWaves.ROLE_DRONE) {
            at = RaidLandingPad.spot(level, pad);
        } else {
            at = commander ? commanderLanding(level, dir) : landing(level, dir, 20);
            if (pad != null) at = new Vec3(at.x, pad.getY(), at.z);   // 狩り手: いつもの距離の、ビーコンの高さの空に現れる
        }
        int nth = arrival / directions.size();
        AndroidKind kind = role == RaidWaves.ROLE_BREAKER ? AndroidKind.AXE
                : role == RaidWaves.ROLE_BUILDER ? AndroidKind.BIT : RaidWaves.kind(stage, wave, index, level.getRandom());
        pending.add(new PendingDrop(at, now + WARN_TICKS + (long) nth * DROP_STAGGER, kind, role, wave,
                pad != null && role != RaidWaves.ROLE_DRONE, new boolean[1]));
        if (nth == 0 || commander) {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 6.0F, 0.6F);
        }
        return at;
    }

    /** 足で攻める、特別な持ち場のない役か（足場の架橋係に替えてよい）。 */
    private static boolean foot(int role) {
        return role == RaidWaves.ROLE_NORMAL || role == RaidWaves.ROLE_RUNNER || role == RaidWaves.ROLE_ARMORED;
    }

    /**
     * 方向 dir の降下帯が、部隊の登れないほど低ければ、ビーコンの高さに降下足場を出して、その中心を返す。ふつうの高さなら null。
     * 起伏の端で1か所だけ低い所を引いても足場を出さないよう、3か所のうち2か所で決める。
     */
    @Nullable
    private BlockPos highPad(ServerLevel level, float dir) {
        int low = 0;
        for (int i = 0; i < 3; i++) {
            Vec3 ground = footing(level, Vec3.atCenterOf(worldPosition), dir, 20, dropNear, dropFar);
            if (RaidBridgeGoal.tooLow(worldPosition, ground != null ? ground.y : surface(level, dropZone(dir)))) low++;
        }
        if (low < 2) return null;
        BlockPos pad = RaidLandingPad.project(level, this, dir);
        if (pad != null && !elevated) {
            elevated = true;
            setChanged();
        }
        return pad;
    }

    /** 降り立てる足場のない所（海・奈落）の表面の高さ。まだ動いていないチャンクはわからないので、低いとはみなさない。 */
    private double surface(ServerLevel level, BlockPos p) {
        return level.isPositionEntityTicking(p) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) : worldPosition.getY();
    }

    /** 指揮官の落ちる場所: ビーコンを覆うシールドがあれば、その縁のすぐ外。なければ、ふつうの降下帯。 */
    private Vec3 commanderLanding(ServerLevel level, float dir) {
        var shields = io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity.covering(level, Vec3.atCenterOf(worldPosition), 4);
        if (!shields.isEmpty()) {
            double edge = io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity.radius() + SHIELD_EDGE_DROP;
            return landingAround(level, shields.get(0).domeCenter(), dir, 10, edge, edge + 2);
        }
        return landing(level, dir, 20);
    }

    /** 指揮官の増援: dir の方向に count 体が降りてくる（同時に出る数の上限まで。落ちる場所は光の柱で知らせる）。 */
    public void reinforce(ServerLevel level, float dir, int count) {
        if (state == IDLE) return;
        long now = level.getGameTime();
        int n = Math.min(count, Math.max(0, RaidWaves.concurrent(participantCount(level)) - committedTroops()));
        long expected = session;
        BlockPos pad = n > 0 && dropsForTest ? highPad(level, dir) : null;
        if (!inSession(expected)) return;
        Vec3 first = null;
        for (int i = 0; i < n; i++) {
            Vec3 at = pad != null ? RaidLandingPad.spot(level, pad) : landing(level, dir, 15);
            if (dropsForTest) {
                boolean bridger = pad != null && i == 0;
                pending.add(new PendingDrop(at, now + WARN_TICKS + (long) i * DROP_STAGGER,
                        bridger ? AndroidKind.BIT : RaidWaves.kind(stage, wave, i + 1, level.getRandom()),
                        bridger ? RaidWaves.ROLE_BUILDER : RaidWaves.ROLE_NORMAL, wave, pad != null, new boolean[1]));
            }
            if (i == 0) {
                first = at;
                level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 6.0F, 0.5F);
            }
        }
        if (first != null) {
            notice(level, Component.translatable("gui.singulo.lure_beacon.reinforce", n), RaidNoticePayload.DANGER,
                    List.of(BlockPos.containing(first)), NOTICE_TICKS);
        }
        setChanged();
    }

    /** 守り切った波 n の報酬を、報酬の枠へ出す（近くの人数ぶん引く）。 */
    private void payWave(ServerLevel level, int n, int players) {
        int draws = RaidWaves.rewardRolls(n) * players;
        for (ItemStack s : roll(level, draws)) {
            deposit(s);
        }
        level.playSound(null, worldPosition, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 1.0F, 0.8F);
        tell(level, Component.translatable("gui.singulo.lure_beacon.paid", n, draws), true);
    }

    /** 予告の光、ポッドの発射、着地。 */
    private void tickDrops(ServerLevel level, long now) {
        List<PendingDrop> due = null;
        for (PendingDrop d : pending) {
            if (now >= d.land || (!d.podLaunched[0] && now >= d.land - DropPod.FALL_TICKS)) {
                // 高さの上限にある足場へ降りる部隊は、足もとの座標が範囲の外に出る。チャンクだけを確かめる。
                if (!LoadedChunks.ready(level, Mth.floor(d.at.x) >> 4, Mth.floor(d.at.z) >> 4)) continue;
                if (due == null) due = new ArrayList<>();
                due.add(d);
            }
        }
        if (due == null) return;
        // 出現イベントで増援・撤収・再起動ができる。出現中は待機列のイテレータを保持しない。
        long dropSession = session;
        for (PendingDrop d : due) {
            if (!inSession(dropSession)) return;
            if (!d.podLaunched[0]) {
                d.podLaunched[0] = true;
                if (!drone(d.role)) {
                    var pod = new DropPod(level, d.at);
                    pod.faceToward(Vec3.atCenterOf(worldPosition));
                    if (level.addFreshEntity(pod) && !inSession(dropSession)) pod.discard();
                }
            }
            if (now >= d.land && inSession(dropSession) && pending.remove(d)) {
                land(level, d);
                setChanged();
            }
        }
    }

    private boolean inSession(long expected) {
        return active() && !isRemoved() && session == expected;
    }

    /** 破壊・設置イベントをまたいでも、同じビーコンの同じ防衛戦に所属しているか。 */
    boolean commands(Raider r, long expected) {
        var home = r.raidBeacon();
        return inSession(expected) && !removing && r.raidSession() == expected && r.raidSelf().isAlive()
                && home != null && home.pos().equals(worldPosition) && level != null && home.dimension().equals(level.dimension());
    }

    private static boolean drone(int role) {
        return role == RaidWaves.ROLE_DRONE || role == RaidWaves.ROLE_CARRIER;
    }

    /** ドローンが空から飛んでくる高さ（落ちる場所の地表から）。 */
    static final double DRONE_ARRIVAL = 10;

    /**
     * 着地: 部隊の1体を出す。ドローンは落ちる場所の上空に現れる。運び手は、その波の型のアンドロイドを1体ぶら下げてくる
     * （区画の縁まで運んで降ろす。{@link io.github.genichimaruo.singulo.ruin.SecurityDrone}）。
     */
    private void land(ServerLevel level, PendingDrop d) {
        if (d.pad) {
            long expected = session;
            RaidLandingPad.mend(level, this, d.at);
            if (!inSession(expected)) return;
        }
        Vec3 to = Vec3.atCenterOf(worldPosition).subtract(d.at);
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90;
        if (drone(d.role)) {
            var drone = io.github.genichimaruo.singulo.registry.SinguloEntities.SECURITY_DRONE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
            if (drone == null) return;
            drone.setTier(RaidWaves.droneTier(stage));
            int players = participantCount(level);
            double health = RaidWaves.healthFactor(stage, d.originWave, players) * threatHealth();
            var hp = drone.getAttribute(Attributes.MAX_HEALTH);
            if (hp != null && health != 1) {
                hp.addPermanentModifier(new AttributeModifier(HEALTH_MODIFIER, health - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
            drone.setHealth(drone.getMaxHealth());
            drone.joinRaid(GlobalPos.of(level.dimension(), worldPosition), session,
                    (float) (RaidWaves.attackFactor(stage, d.originWave) * threatAttack()));
            drone.setRaidRole(d.role == RaidWaves.ROLE_CARRIER);
            drone.snapTo(d.at.x, d.at.y + DRONE_ARRIVAL, d.at.z, yaw, 0);
            if (!spawnRaider(level, drone)) return;
            if (d.role == RaidWaves.ROLE_CARRIER) {
                RuinAndroid a = d.kind.type().create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
                if (a == null) return;
                prepare(level, a, RaidWaves.ROLE_NORMAL, d.originWave);
                a.snapTo(d.at.x, d.at.y + DRONE_ARRIVAL - a.getBbHeight(), d.at.z, yaw, 0);
                if (spawnRaider(level, a) && drone.isAlive()) {
                    a.startRiding(drone, true, false);
                }
            }
            return;
        }
        RuinAndroid a = d.kind.type().create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
        if (a == null) {
            return;
        }
        prepare(level, a, d.role, d.originWave);
        a.snapTo(d.at.x, d.at.y, d.at.z, yaw, 0);
        a.setDeltaMovement(Vec3.ZERO);
        spawnRaider(level, a);
    }

    private boolean spawnRaider(ServerLevel level, Raider raider) {
        var mob = raider.raidSelf();
        long dropSession = raider.raidSession();
        if (!level.addFreshEntity(mob) || mob.isRemoved()) return false;
        if (!inSession(dropSession)) {
            mob.discard();
            return false;
        }
        raiders.add(mob.getUUID());
        return true;
    }

    /** 新しく出す個体に、防衛戦の強さと所属を付ける。 */
    /** 高脅威・星界の体力の倍率。 */
    double threatHealth() {
        return (threat ? RaidWaves.THREAT_HEALTH : 1) * (stellar ? RaidWaves.STELLAR_HEALTH : 1);
    }

    /** 高脅威・星界の攻撃の倍率。 */
    double threatAttack() {
        return (threat ? RaidWaves.THREAT_ATTACK : 1) * (stellar ? RaidWaves.STELLAR_ATTACK : 1);
    }

    private void prepare(ServerLevel level, RuinAndroid a, int role, int originWave) {
        boolean commander = role == RaidWaves.ROLE_COMMANDER, breaker = role == RaidWaves.ROLE_BREAKER;
        int players = participantCount(level);
        double health = RaidWaves.healthFactor(stage, originWave, players) * (commander ? RaidWaves.COMMANDER_HEALTH : 1)
                * (breaker ? RaidWaves.BREAKER_HEALTH : 1) * threatHealth();
        if (breaker) {
            // 破砕型: 大きく、大きな歩幅で速い
            var scale = a.getAttribute(Attributes.SCALE);
            if (scale != null) {
                scale.addPermanentModifier(new AttributeModifier(BREAKER_SCALE_MODIFIER, RaidWaves.BREAKER_SCALE, AttributeModifier.Operation.ADD_VALUE));
            }
            var speed = a.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) {
                speed.addPermanentModifier(new AttributeModifier(BREAKER_SPEED_MODIFIER, RaidWaves.BREAKER_SPEED,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
            a.setRaidBreaker(true);
        }
        a.setRaidTactic(role);
        if (role == RaidWaves.ROLE_RUNNER) {
            var speed = a.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) speed.addPermanentModifier(new AttributeModifier(Singulo.id("raid_runner"),
                    Math.min(0.55, 0.20 + originWave * 0.015), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        if (role == RaidWaves.ROLE_ARMORED) {
            var plate = originWave >= 12 ? io.github.genichimaruo.singulo.registry.SinguloItems.ANDROID_ARMOR_PLATE_3 :
                    originWave >= 8 ? io.github.genichimaruo.singulo.registry.SinguloItems.ANDROID_ARMOR_PLATE_2 :
                    io.github.genichimaruo.singulo.registry.SinguloItems.ANDROID_ARMOR_PLATE;
            a.inventory().setItem(RuinAndroid.SLOT_PLATE, new ItemStack(plate.get()));
        }
        if (role == RaidWaves.ROLE_BUILDER || role == RaidWaves.ROLE_CLIMBER) {
            a.setRaidBuilder(true);
        }
        var hp = a.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null && health != 1) {
            hp.addPermanentModifier(new AttributeModifier(HEALTH_MODIFIER, health - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        a.setHealth(a.getMaxHealth());
        float attack = (float) (RaidWaves.attackFactor(stage, originWave) * (commander ? RaidWaves.COMMANDER_ATTACK : 1)
                * (breaker ? RaidWaves.BREAKER_ATTACK : 1) * threatAttack());
        a.joinRaid(GlobalPos.of(level.dimension(), worldPosition), session, attack, commander);   // 指揮官は背中に光の陣が出る
    }

    /**
     * 降下ポッドの落ちる場所: 方向 dir（度）に DROP_MIN〜DROP_MAX ブロック離れた地表。動ける（エンティティが動く範囲の）液体でない
     * 足場を探す。見つからなければ近くへ寄せ、最後はビーコンのそば。
     */
    Vec3 landing(ServerLevel level, float dir, float spread) {
        return landingAround(level, Vec3.atCenterOf(worldPosition), dir, spread, dropNear, dropFar);
    }

    /** center から方向 dir（±spread 度）に min〜max ブロック離れた地表。見つからなければ近くへ寄せ、最後はビーコンのそば。 */
    Vec3 landingAround(ServerLevel level, Vec3 center, float dir, float spread, double near, double far) {
        Vec3 at = footing(level, center, dir, spread, near, far);
        return at != null ? at : Vec3.atBottomCenterOf(worldPosition.above());
    }

    /** {@link #landingAround} の探し方で、降り立てる地表。見つからなければ null。 */
    @Nullable
    private Vec3 footing(ServerLevel level, Vec3 center, float dir, float spread, double near, double far) {
        for (int attempt = 0; attempt < 16; attempt++) {
            double min = attempt < 10 ? near : Math.min(near, 16), max = attempt < 10 ? far : near;
            double dist = min + level.getRandom().nextDouble() * (max - min);
            float a = dir + (level.getRandom().nextFloat() * 2 - 1) * spread;
            double x = center.x - Mth.sin(a * Mth.DEG_TO_RAD) * dist;
            double z = center.z + Mth.cos(a * Mth.DEG_TO_RAD) * dist;
            BlockPos column = BlockPos.containing(x, worldPosition.getY(), z);
            if (!level.isPositionEntityTicking(column)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            BlockPos floor = new BlockPos(column.getX(), y - 1, column.getZ());
            if (y <= level.getMinY() || !level.getFluidState(floor).isEmpty() || !level.getFluidState(floor.above()).isEmpty()
                    || !level.getBlockState(floor).isFaceSturdy(level, floor, net.minecraft.core.Direction.UP)) {
                continue;
            }
            return new Vec3(column.getX() + 0.5, y, column.getZ() + 0.5);
        }
        return null;
    }

    /** 見つからない（倒された・読み込まれていない所へ行った）部隊を、同時に出る数から外す。 */
    private void prune(ServerLevel level) {
        if (raiders.removeIf(id -> !(level.getEntity(id) instanceof Raider r) || !r.raidSelf().isAlive() || r.raidSession() != session)) {
            setChanged();
        }
    }

    /**
     * 進めずに取り残された部隊を引き上げ、同時に出る数の枠を空ける。対象は、ビーコンよりはるかに低い所にいる個体と、高所用の足場の上で
     * 止まった個体。倒したことにはならず、持ち去った物は報酬の枠へ戻る。指揮官だけは、改めて降りてくる。
     */
    private void recallStranded(ServerLevel level, long now) {
        approaches.keySet().retainAll(raiders);
        long expected = session;
        Vec3 center = Vec3.atCenterOf(worldPosition);
        for (UUID id : List.copyOf(raiders)) {
            if (!(level.getEntity(id) instanceof Raider r) || !r.raidSelf().isAlive()) continue;
            var body = r.raidSelf();
            double dist = Math.sqrt(body.distanceToSqr(center));
            int patience = patience(level, body);
            Approach seen = approaches.get(id);
            // 運ばれている・妨害されている・戦っている・目標を削ったばかりのあいだは数えない
            boolean busy = body.isPassenger() || body.getTarget() != null || (r instanceof RuinAndroid a
                    ? a.jammed() || !a.active() || now - a.raidProgressAt() < 200
                    : r instanceof io.github.genichimaruo.singulo.ruin.SecurityDrone d && (d.jammed() || d.carrying()));
            if (seen == null || dist < seen.best - 1 || patience < 0 || busy) {
                approaches.put(id, new Approach(seen == null ? dist : Math.min(seen.best, dist), now));
                continue;
            }
            if (now - seen.since < patience) continue;
            approaches.remove(id);
            AndroidKind commander = r.raidCommander() && r instanceof RuinAndroid a ? a.kind() : null;
            withdraw(level, r);
            if (!inSession(expected)) return;
            if (commander != null) {
                float dir = directions.isEmpty() ? level.getRandom().nextFloat() * 360 : directions.get(level.getRandom().nextInt(directions.size()));
                BlockPos pad = highPad(level, dir);
                if (!inSession(expected)) return;
                pending.add(new PendingDrop(pad != null ? RaidLandingPad.spot(level, pad) : commanderLanding(level, dir), now + WARN_TICKS, commander,
                        RaidWaves.ROLE_COMMANDER, Math.max(1, wave), pad != null, new boolean[1]));
                setChanged();
            }
        }
    }

    /** 取り残されうる所にいる個体を、引き上げるまで待つ長さ。ふつうに攻めている個体は -1。 */
    private int patience(ServerLevel level, Entity a) {
        if (RaidAssaultGoal.near(a, worldPosition)) return -1;
        if (RaidBridgeGoal.tooLow(worldPosition, a.getY())) return STRANDED_BELOW;
        return elevated && RaidLandingPad.under(level, worldPosition, a.position()) ? STRANDED_ON_SCAFFOLD : -1;
    }

    /** 部隊の1体がビーコンを叩いた。 */
    public void strike(ServerLevel level, Raider a) {
        if (state == IDLE || a.raidSession() != session) {
            return;
        }
        a.noteRaidProgress();
        int damage = Math.max(1, Math.round(a.raidAttack() * (a.raidCommander() ? 3 : 1)));
        integrity -= damage;
        log.reach(worldPosition, a.raidSelf().position());
        logChanged();
        level.sendParticles(ParticleTypes.CRIT, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.2);
        level.playSound(null, worldPosition, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.5F, 1.6F);
        if (integrity <= 0) {
            integrity = 0;
            level.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.5F, 0.5F);
            finish(level, false);
            return;
        }
        setChanged();
    }

    /** 近くにいるプレイヤー（部隊の強さと報酬の量に数える。死んでいる人・観戦・創造モードは数えない）。 */
    private int participantCount(ServerLevel level) {
        Vec3 center = Vec3.atCenterOf(worldPosition);
        int count = 0;
        for (ServerPlayer p : level.players()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && p.distanceToSqr(center) <= PARTICIPATION * PARTICIPATION) {
                count++;
            }
        }
        return Math.max(1, count);
    }

    // ------------------------------------------------------------------ 報酬の枠

    /** 報酬を枠へ入れる。入りきらない分は待たせる（捨てない）。 */
    public void deposit(ItemStack stack) {
        ItemStack rest = stack.copy();
        filling = true;
        try {
            for (int i = 0; i < REWARD_SLOTS && !rest.isEmpty(); i++) {
                rest = rewards.insertItem(i, rest, false);
            }
        } finally {
            filling = false;
        }
        if (!rest.isEmpty()) {
            merge(waiting, rest);
        }
        setChanged();
    }

    /** 取り出した枠に入る分だけ待機列から移す。 */
    private void refill(int slot) {
        if (waiting.isEmpty()) return;
        filling = true;
        try {
            for (var it = waiting.listIterator(); it.hasNext(); ) {
                ItemStack queued = it.next();
                ItemStack rest = rewards.insertItem(slot, queued, false);
                if (rest.isEmpty()) it.remove();
                else if (rest != queued) it.set(rest);
                ItemStack stored = rewards.getStackInSlot(slot);
                if (!stored.isEmpty() && stored.getCount() >= stored.getMaxStackSize()) break;
            }
        } finally {
            filling = false;
        }
    }

    // ------------------------------------------------------------------ 画面

    @Override
    public void openMenu(ServerPlayer player) {
        SyncedInts data = SyncedInts.server(COUNT, this::value);
        sendLog(player);                               // 画面が開く前に届き、画面が開いたときに読む
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new LureBeaconMenu(id, inv, worldPosition, catalyst, rewards, data),
                Component.translatable(getBlockState().getBlock().getDescriptionId())), buf -> buf.writeBlockPos(worldPosition));
    }

    // ------------------------------------------------------------------ 防衛記録（0.26.0）

    public RaidLog raidLog() {
        return log;
    }

    private void logChanged() {
        logDirty = true;
        setChanged();
    }

    private void sendLog(ServerPlayer player) {
        if (level != null) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                new io.github.genichimaruo.singulo.network.RaidLogPayload(worldPosition, log.save(level.registryAccess())));
    }

    /** 守りの設備が電力を使った（防衛戦の間だけ数える）。 */
    public void noteSpend(long gameTime, long fe) {
        if (state == IDLE) return;
        log.spend(gameTime, fe);
        logChanged();
    }

    /** 部隊がブロックを壊した（突破した方角を数える）。 */
    void noteBreach(BlockPos at) {
        if (state == IDLE) return;
        log.breach(worldPosition, Vec3.atCenterOf(at));
        logChanged();
    }

    /** 部隊の1体が倒れた: 倒した側を数える（プレイヤー・護衛、どちらでもなければ少し前に撃った守りの設備）。 */
    static RaidLog.@Nullable Killer killCredit(Raider a, DamageSource source) {
        Entity src = source.getEntity();
        if (src == null) src = a.raidSelf().getKillCredit();
        if (src instanceof Player p) return new RaidLog.Killer(RaidLog.K_PLAYER, p.getStringUUID(), p.getName());
        if (src instanceof RuinAndroid g && g.isGuard()) {
            return new RaidLog.Killer(RaidLog.K_GUARD, g.getStringUUID(), g.getDisplayName());
        }
        var hit = DefenseDeviceBlockEntity.recentHit(a.raidSelf(), a.raidSelf().level().getGameTime());
        if (hit == null) return null;
        BlockPos device = hit.device();
        return new RaidLog.Killer(RaidLog.K_DEVICE, Long.toString(device.asLong()), hit.block().getName()
                .copy().append(" (" + device.getX() + ", " + device.getY() + ", " + device.getZ() + ")"));
    }

    /** 画面に送る値。 */
    private int value(int i) {
        if (!(level instanceof ServerLevel server)) return 0;
        long now = server.getGameTime();
        return switch (i) {
            case D_STATE -> state;
            case D_STAGE -> stage;
            case D_WAVE -> wave;
            case D_INTEGRITY -> integrity;
            case D_TIME_LEFT -> state == IDLE ? 0 : (int) seconds(Math.max(0, nextWaveAt - now));
            case D_NEXT_COUNT -> RaidWaves.count(stage, wave < Integer.MAX_VALUE ? wave + 1 : wave);
            case D_WAITING -> waitingCount();
            case D_PREVIEW -> preview ? 1 : 0;
            case D_ZONE -> zoneRadius;
            case D_MARKS -> marks.size();
            case D_CHOICES -> choices;
            case D_STELLAR_READY -> io.github.genichimaruo.singulo.astro.SpaceRecords.get(server.getServer()).stellarReady() ? 1 : 0;
            default -> 0;
        };
    }

    /** 画面のボタン。 */
    public void press(ServerLevel level, ServerPlayer player, int id) {
        switch (id) {
            case BUTTON_START -> tryStart(level, player);
            case BUTTON_RETREAT -> {
                if (state != IDLE) finish(level, true);
            }
            case BUTTON_PREVIEW -> {
                preview = !preview;
                sync(level);
            }
            case BUTTON_ZONE_UP, BUTTON_ZONE_DOWN -> {
                if (!active()) {
                    int r = zoneRadius + (id == BUTTON_ZONE_UP ? ZONE_STEP : -ZONE_STEP);
                    zoneRadius = r > ZONE_MAX ? ZONE_MIN : r < ZONE_MIN ? ZONE_MAX : r;
                    sync(level);
                }
            }
            case BUTTON_CLEAR_MARKS -> {
                marks.clear();
                sync(level);
            }
            default -> {
                int i = id - BUTTON_CHOOSE;
                if (i >= 0 && i < CHOICE_ITEMS.length && choices > 0) {
                    var item = BuiltInRegistries.ITEM.getValue(Singulo.id(CHOICE_ITEMS[i]));
                    if (item != net.minecraft.world.item.Items.AIR) {
                        choices--;
                        deposit(new ItemStack(item, CHOICE_COUNT));
                        level.playSound(null, worldPosition, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 1.0F, 1.2F);
                        setChanged();
                    }
                }
            }
        }
    }

    /** 見た目に関わる値を変えた: 保存し、クライアントへ送る。 */
    private void sync(ServerLevel level) {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    public void onBroken(Level level) {
        if (level instanceof ServerLevel server) {
            if (active()) {
                removing = true;
                finish(server, false);
                removing = false;
            }
            // 枠を空けると待機列から補充される。全量を先に取り分け、ドロップの通知中にも取り出せないようにする。
            var drops = new ArrayList<ItemStack>(REWARD_SLOTS + waiting.size() + 1);
            for (int i = 0; i < REWARD_SLOTS; i++) drops.add(rewards.getStackInSlot(i));
            drops.addAll(waiting);
            drops.add(catalyst.getStackInSlot(0));
            waiting.clear();
            for (int i = 0; i < REWARD_SLOTS; i++) rewards.setStackInSlot(i, ItemStack.EMPTY);
            catalyst.setStackInSlot(0, ItemStack.EMPTY);
            for (var stack : drops) Block.popResource(level, worldPosition, stack);
        }
    }

    // ------------------------------------------------------------------ 終わり

    /**
     * 防衛戦を終える。won は撤収（いつでもできる）、そうでなければ負け（どちらも、すぐにまた起動できる）。報酬は波ごとに出し終えているので、
     * ここでは渡さない。残っている部隊は引き上げる。
     */
    public void finish(ServerLevel level, boolean won) {
        // 引き上げると forget() が raiders から外すので、写しを回す
        List<UUID> leaving = List.copyOf(raiders);
        raiders.clear();
        for (UUID id : leaving) {
            Entity e = level.getEntity(id);
            if (e instanceof Raider r && r.raider()) withdraw(level, r);
        }
        pending.clear();
        approaches.clear();
        walls.clear();
        clearHolograms(level);
        tell(level, Component.translatable(won ? "gui.singulo.lure_beacon.retreat" : "gui.singulo.lure_beacon.lost", Math.max(0, wave - 1)), false);
        state = IDLE;
        track(false);
        log.endRun(wave, removing ? RaidLog.END_REMOVED : won ? RaidLog.END_RETREAT : RaidLog.END_LOST);
        logChanged();
        wave = 0;
        integrity = MAX_INTEGRITY;
        directions = new ArrayList<>();
        if (bar != null) {
            bar.removeAllPlayers();
            bar = null;
        }
        setLit(level, false);
        setChanged();
    }

    /** 段階の報酬表を n 回引く。 */
    private List<ItemStack> roll(ServerLevel level, int n) {
        List<ItemStack> out = new ArrayList<>();
        if (n <= 0) return out;
        // 高脅威は raid/threat_N（遺構の素材を2回引き、守りの素材は段階別の高脅威用の確率で出る。戦術複合材は同じ）
        // 星界は raid/stellar（段階5の高脅威に、星屑と守りの素材を足す）
        ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE,
                Singulo.id(stellar ? "raid/stellar" : (threat ? "raid/threat_" : "raid/stage_") + stage));
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(worldPosition))
                .create(LootContextParamSets.CHEST);
        for (int i = 0; i < n; i++) {
            for (ItemStack s : table.getRandomItems(params)) {
                merge(out, s);
            }
        }
        return out;
    }

    private static void merge(List<ItemStack> into, ItemStack s) {
        for (ItemStack t : into) {
            if (ItemStack.isSameItemSameComponents(t, s) && t.getCount() < t.getMaxStackSize()) {
                int move = Math.min(s.getCount(), t.getMaxStackSize() - t.getCount());
                t.grow(move);
                s.shrink(move);
                if (s.isEmpty()) return;
            }
        }
        if (!s.isEmpty()) into.add(s.copy());
    }

    // ------------------------------------------------------------------ 部隊の個体から

    void rememberSource(Raider raider) {
        if (recoveryId == null) {
            recoveryId = UUID.randomUUID();
            setChanged();
        }
        raider.raidSelf().getPersistentData().store(LOOT_SOURCE, net.minecraft.core.UUIDUtil.CODEC, recoveryId);
    }

    @Nullable
    static UUID lootSource(Raider raider) {
        var data = raider.raidSelf().getPersistentData();
        return data.read(LOOT_SOURCE, net.minecraft.core.UUIDUtil.CODEC).isPresent() ? data.read(LOOT_SOURCE, net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
    }

    /** 記録のない旧データでは防衛戦の番号で照合する。 */
    boolean acceptsReturn(@Nullable UUID source, long raid) {
        return source != null ? source.equals(recoveryId) : session == raid;
    }

    /** 部隊の個体が、まだ今の防衛戦にいるか（ビーコンが読み込まれていなければ、確かめられないので true）。 */
    public static boolean stillRaiding(ServerLevel level, Raider a) {
        GlobalPos at = a.raidBeacon();
        if (at == null) return false;
        if (!level.dimension().equals(at.dimension())) return false;
        if (!LoadedChunks.at(level, at.pos())) return true;
        if (!(level.getBlockEntity(at.pos()) instanceof LureBeaconBlockEntity be) || !be.active() || be.session != a.raidSession()) return false;
        // Rejoin the count if the raider's chunk was unloaded during the last census.
        if (a.raidSelf().isAlive() && be.raiders.add(a.raidSelf().getUUID())) be.setChanged();
        return true;
    }

    /** 部隊の個体を引き上げる（光の粒を残して消える。倒されたことにはならない）。 */
    public static void withdraw(ServerLevel level, Raider r) {
        var a = r.raidSelf();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, a.getX(), a.getY() + 1, a.getZ(), 20, 0.4, 0.8, 0.4, 0.05);
        a.discard();                                   // remove → forget が、持ち去った物をビーコンへ戻す
    }

    /** 部隊の個体のビーコン（読み込まれていなければ null。session なら、今の防衛戦の個体のときだけ）。 */
    @Nullable
    public static LureBeaconBlockEntity beaconOf(ServerLevel level, Raider r, boolean session) {
        GlobalPos at = r.raidBeacon();
        if (at == null || session && !level.dimension().equals(at.dimension())) return null;
        ServerLevel beaconLevel = level.getServer().getLevel(at.dimension());
        if (beaconLevel == null) return null;
        if (LoadedChunks.blockEntity(beaconLevel, at.pos()) instanceof LureBeaconBlockEntity be && (!session || be.state != IDLE && be.session == r.raidSession())) {
            return be;
        }
        return null;
    }

    /**
     * 持ち去った物を取り返す。起動した人（とその仲間）が倒したなら、その人の持ち物へすぐ入れる（入りきらない分はビーコンへ）。
     * ほかの人・護衛・砲台が倒したとき、奈落や溶岩で消えたとき、引き上げたときは、ビーコンの枠へ入れる。ビーコンがなければその場に落とす。
     */
    static void recover(ServerLevel level, Raider r, @Nullable ServerPlayer killer) {
        settle(level, r, killer, null);
    }

    private static void settle(ServerLevel level, Raider r, @Nullable ServerPlayer killer, @Nullable DamageSource death) {
        var loot = r.raidLoot();
        if (loot.isEmpty() && death == null) return;
        var at = r.raidBeacon();
        var home = at == null ? null : level.getServer().getLevel(at.dimension());
        LureBeaconBlockEntity beacon = null;
        if (home != null && home.isInWorldBounds(at.pos())) {
            var chunk = LoadedChunks.get(home, at.pos());
            if (chunk == null) {
                PendingRaidReturns.defer(home, at.pos(), r, killer, death);
                return;
            }
            if (chunk.getBlockEntity(at.pos(), LevelChunk.EntityCreationType.IMMEDIATE) instanceof LureBeaconBlockEntity b
                    && !b.isRemoved()) beacon = b;
        }
        if (!loot.isEmpty()) {
            // ドロップ通知でこの個体が消えると forget が再度呼ばれる。先に持ち物から外す。
            var carried = List.copyOf(loot);
            loot.clear();
            returnItems(level, r.raidSelf().blockPosition(), beacon, r.raidSession(), lootSource(r), killer, carried);
        }
        if (death == null || beacon == null || beacon.isRemoved() || !beacon.active() || beacon.session != r.raidSession()) return;
        beacon.registerKill(home, killCredit(r, death), r.raidCommander());
        if (r.raidCommander() && r.raidSelf() instanceof RuinAndroid android) {
            if (android.raidFx(RuinAndroid.RAID_FX_CALL)) beacon.clearNotice(home, RaidCommanderGoal.callingNotice());
            if (android.raidFx(RuinAndroid.RAID_FX_DRAIN)) beacon.clearNotice(home, RaidCommanderGoal.drainingNotice());
        }
    }

    static void returnItems(ServerLevel level, BlockPos fallback, @Nullable LureBeaconBlockEntity beacon, long raid,
                            @Nullable UUID origin, @Nullable ServerPlayer killer, List<ItemStack> carried) {
        if (carried.isEmpty()) return;
        if (beacon != null && !beacon.acceptsReturn(origin, raid)) beacon = null;
        boolean claim = killer != null && !killer.hasInfiniteMaterials() && beacon != null
                && beacon.session == raid && beacon.mayClaim(level, killer);
        for (var item : carried) {
            ItemStack rest = claim ? item.copy() : item;
            if (claim) killer.getInventory().add(rest);
            if (rest.isEmpty()) continue;
            if (beacon != null) beacon.deposit(rest);
            else Block.popResource(level, fallback, rest);
        }
        if (claim) killer.sendOverlayMessage(Component.translatable("gui.singulo.lure_beacon.recovered"));
    }

    /** 部隊の個体がいなくなった（RuinAndroid.remove から）。 */
    public static void forget(ServerLevel level, Raider a, boolean killed) {
        recover(level, a, null);                       // 倒されたときの分は onDeath で済んでいる
        LureBeaconBlockEntity be = beaconOf(level, a, false);
        if (be == null || be.session != a.raidSession()) return;
        UUID id = a.raidSelf().getUUID();
        if (be.raiders.remove(id)) {
            be.setChanged();
        }
    }

    /** 部隊の個体が倒れた（倒れた瞬間。消えるのは少しあと）: 持ち去った物を取り返し、指揮官なら報酬を選べるようにする。 */
    public static void onDeath(ServerLevel level, Raider a, DamageSource source) {
        ServerPlayer killer = source.getEntity() instanceof ServerPlayer p ? p
                : a.raidSelf().getKillCredit() instanceof ServerPlayer p ? p : null;
        settle(level, a, killer, source);
    }

    void registerKill(ServerLevel level, RaidLog.@Nullable Killer credit, boolean commander) {
        if (credit != null) {
            log.kill(credit.kind, credit.key, credit.name);
            logChanged();
        }
        if (!commander) return;
        choices++;
        tell(level, Component.translatable("gui.singulo.lure_beacon.commander_down").withStyle(ChatFormatting.GOLD), false);
        giveMedicMemory(level);
        setChanged();
    }

    /** 10波目以降で指揮官を倒した: その防衛戦で1つ、支援型の設計メモリを報酬の枠へ入れる（入りきらなければ待つ）。 */
    public void giveMedicMemory(ServerLevel level) {
        if (medicGiven || wave < MEDIC_WAVE) return;
        medicGiven = true;
        deposit(new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id(io.github.genichimaruo.singulo.android.AndroidKind.MEDIC.memoryId()))));
        tell(level, Component.translatable("gui.singulo.lure_beacon.medic_memory").withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }

    // ------------------------------------------------------------------ 見た目・知らせ

    /** ボスバーの色: 1波目が来るまでは青、そのあとは赤（高脅威の防衛戦は紫）。 */
    public static BossEvent.BossBarColor barColor(int wave, boolean threat) {
        return barColor(wave, threat, false);
    }

    /** ボスバーの色（星界の防衛戦は白）。 */
    public static BossEvent.BossBarColor barColor(int wave, boolean threat, boolean stellar) {
        return wave == 0 ? BossEvent.BossBarColor.BLUE : stellar ? BossEvent.BossBarColor.WHITE
                : threat ? BossEvent.BossBarColor.PURPLE : BossEvent.BossBarColor.RED;
    }

    private void updateBar(ServerLevel level, long now) {
        if (bar == null) {
            bar = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
        }
        long left = Math.max(0, nextWaveAt - now);
        bar.setName(wave == 0 ? Component.translatable("gui.singulo.lure_beacon.bar.first", seconds(left))
                : Component.translatable("gui.singulo.lure_beacon.bar.wave", wave, seconds(left), integrity));
        bar.setColor(barColor(wave, threat, stellar));
        bar.setProgress(Mth.clamp(integrity / (float) MAX_INTEGRITY, 0, 1));
        Set<ServerPlayer> show = new java.util.HashSet<>(level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(PARTICIPATION)));
        for (ServerPlayer p : List.copyOf(bar.getPlayers())) {
            if (!show.contains(p)) bar.removePlayer(p);
        }
        for (ServerPlayer p : show) {
            bar.addPlayer(p);
        }
    }

    /** 範囲の人に知らせる（actionBar なら画面の下に、そうでなければチャットに）。始まり・終わり・報酬のように残したい知らせだけに使う。 */
    private void tell(ServerLevel level, Component message, boolean actionBar) {
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(PARTICIPATION))) {
            if (actionBar) p.sendOverlayMessage(message);
            else p.sendSystemMessage(message);
        }
    }

    /**
     * 範囲の人へ、戦況の知らせをボスバーの下に ticks の間だけ出す（チャットには流さない）。targets は矢印で指す場所。
     * tone は {@link RaidNoticePayload#INFO} などの色。
     */
    public void notice(ServerLevel level, Component message, int tone, List<BlockPos> targets, int ticks) {
        RaidNoticePayload payload = new RaidNoticePayload(message, tone, targets, ticks);
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(PARTICIPATION))) {
            PacketDistributor.sendToPlayer(p, payload);
        }
    }

    /** {@link #notice} で出した知らせ（同じ文）を、時間を待たずに消す。 */
    public void clearNotice(ServerLevel level, Component message) {
        notice(level, message, RaidNoticePayload.INFO, List.of(), 0);
    }

    private void setLit(ServerLevel level, boolean lit) {
        AbstractMachineBlock.updateLit(this, lit, 3);
    }

    private static long seconds(long ticks) {
        return (ticks + 19) / 20;
    }

    @Override
    public void setRemoved() {
        track(false);
        if (level != null && !level.isClientSide()) {
            var set = LOADED.get(level);
            if (set != null) set.remove(this);
        }
        if (bar != null) {
            bar.removeAllPlayers();
            bar = null;
        }
        super.setRemoved();
    }

    // ------------------------------------------------------------------ テスト用

    /** テスト用: 波の間隔を縮め、降下ポッドを出さないようにする（波と報酬だけ進む）。 */
    public void setWavesForTest(ServerLevel level, int interval, boolean drops) {
        waveInterval = interval;
        dropsForTest = drops;
        nextWaveAt = Math.min(nextWaveAt, level.getGameTime() + interval);
    }

    /** テスト用: 降下帯を試験場に収まる距離へ縮める。 */
    public void setDropBandForTest(double near, double far) {
        dropNear = near;
        dropFar = far;
    }

    /** テスト用: 今の波を決める（波は来ないまま）。 */
    public void setWaveForTest(int n) {
        wave = Math.max(0, n);
    }

    /** テスト用: 起動した人を決める。 */
    public void setStarterForTest(@Nullable UUID id) {
        starter = id;
    }

    /** テスト用: 個体を今の防衛戦の部隊に加える（波は来ないようにする）。 */
    public void adoptForTest(ServerLevel level, Raider r) {
        if (state == IDLE) {
            start(level, stage);
        }
        if (wave < 1) {
            wave = 1;
            log.beginWave(1);
        }
        nextWaveAt = level.getGameTime() + 1_000_000;
        GlobalPos at = GlobalPos.of(level.dimension(), worldPosition);
        if (r instanceof RuinAndroid a) {
            a.joinRaid(at, session, 1, false);
        } else if (r instanceof io.github.genichimaruo.singulo.ruin.SecurityDrone d) {
            d.joinRaid(at, session, 1);
        }
        raiders.add(r.raidSelf().getUUID());
        setChanged();
    }

    // ------------------------------------------------------------------ 保存

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("state", state);
        tag.putInt("stage", stage);
        tag.putBoolean("threat", threat);
        if (stellar) tag.putBoolean("stellar", true);
        tag.put("raid_log", log.save(registries));
        tag.putInt("wave", wave);
        tag.putLong("session", session);
        if (recoveryId != null) tag.store("recovery_id", net.minecraft.core.UUIDUtil.CODEC, recoveryId);
        tag.putInt("integrity", integrity);
        tag.putLong("next_wave_at", nextWaveAt);
        ListTag dirs = new ListTag();
        for (float d : directions) dirs.add(FloatTag.valueOf(d));
        tag.put("directions", dirs);
        ListTag ids = new ListTag();
        for (UUID id : raiders) ids.add(new net.minecraft.nbt.IntArrayTag(net.minecraft.core.UUIDUtil.uuidToIntArray(id)));
        tag.put("raiders", ids);
        ListTag drops = new ListTag();
        for (PendingDrop d : pending) drops.add(d.save());
        tag.put("pending", drops);
        ListTag items = new ListTag();
        for (ItemStack s : waiting) {
            if (!s.isEmpty()) items.add(io.github.genichimaruo.singulo.compat.NbtCompat.save(s, registries));
        }
        tag.put("waiting", items);
        tag.put("catalyst", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(catalyst, registries));
        tag.put("rewards", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(rewards, registries));
        tag.putBoolean("preview", preview);
        if (starter != null) tag.store("starter", net.minecraft.core.UUIDUtil.CODEC, starter);
        tag.putInt("zone", zoneRadius);
        tag.put("marks", saveMarks());
        tag.putInt("choices", choices);
        tag.putBoolean("medic_given", medicGiven);
        if (elevated) tag.putBoolean("elevated", true);
        tag.putLongArray("holograms", holograms.stream().mapToLong(BlockPos::asLong).toArray());
    }

    private ListTag saveMarks() {
        ListTag list = new ListTag();
        for (Mark m : marks) {
            CompoundTag t = new CompoundTag();
            t.putLong("pos", m.pos.asLong());
            t.put("state", NbtUtils.writeBlockState(m.state));
            list.add(t);
        }
        return list;
    }

    private void loadMarks(CompoundTag tag, HolderLookup.Provider registries) {
        marks.clear();
        var blocks = registries.lookupOrThrow(Registries.BLOCK);
        var saved = tag.getListOrEmpty("marks");
        for (int i = saved.size() - 1; i >= 0 && marks.size() < MARK_LIMIT; i--) {
            CompoundTag c = saved.getCompoundOrEmpty(i);
            var state = c.getCompoundOrEmpty("state");
            if (!c.getLong("pos").isPresent() || Identifier.tryParse(state.getStringOr("Name", "")) == null) continue;
            BlockState st = NbtUtils.readBlockState(blocks, state);
            if (!st.isAir()) marks.add(new Mark(BlockPos.of(c.getLongOr("pos", 0L)), st));
        }
        java.util.Collections.reverse(marks);
    }

    public int clientCoreStage() {
        return clientCoreStage;
    }

    /** 見た目だけを同期する。戦闘中は消費済みの触媒の段階を使う。 */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("preview", preview);
        tag.putInt("core_stage", active() ? stage : stageOf(catalyst.getStackInSlot(0)));
        tag.putInt("zone", zoneRadius);
        tag.put("marks", saveMarks());
        net.minecraft.nbt.ListTag warn = new net.minecraft.nbt.ListTag();
        for (PendingDrop d : pending) {
            CompoundTag w = new CompoundTag();
            w.putDouble("x", d.at.x);
            w.putDouble("y", d.at.y);
            w.putDouble("z", d.at.z);
            w.putLong("land", d.land);
            w.putBoolean("commander", d.commander());
            warn.add(w);
        }
        tag.put("warn", warn);
        return tag;
    }

    /** クライアント: 落ちる場所の予告（光の柱を描く）。 */
    public List<Warning> warnings() {
        return clientWarnings;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        preview = tag.getBooleanOr("preview", false);
        zoneRadius = tag.contains("zone") ? Mth.clamp(tag.getIntOr("zone", 0), ZONE_MIN, ZONE_MAX) : ZONE_DEFAULT;
        loadMarks(tag, registries);
        if (tag.getCompound("raid_log").isPresent()) log.load(tag.getCompoundOrEmpty("raid_log"), registries);
        holograms.clear();
        for (long l : tag.getLongArray("holograms").orElseGet(() -> new long[0])) holograms.add(BlockPos.of(l));
        if (tag.contains("core_stage")) {
            clientCoreStage = tag.getIntOr("core_stage", 0);
            List<Warning> warn = new ArrayList<>();
            for (Tag t : tag.getListOrEmpty("warn")) {
                CompoundTag w = (CompoundTag) t;
                warn.add(new Warning(new Vec3(w.getDoubleOr("x", 0), w.getDoubleOr("y", 0), w.getDoubleOr("z", 0)), w.getLongOr("land", 0L), w.getBooleanOr("commander", false)));
            }
            clientWarnings = List.copyOf(warn);
            return;
        }
        starter = tag.read("starter", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? tag.read("starter", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
        choices = Math.max(0, tag.getIntOr("choices", 0));
        medicGiven = tag.getBooleanOr("medic_given", false);
        state = Mth.clamp(tag.getIntOr("state", 0), IDLE, ACTIVE);
        stage = RaidWaves.clampStage(tag.getIntOr("stage", 0));
        threat = tag.getBooleanOr("threat", false);
        stellar = tag.getBooleanOr("stellar", false);
        wave = Math.max(0, tag.getIntOr("wave", 0));
        session = tag.getLongOr("session", 0L);
        elevated = tag.getBooleanOr("elevated", false);
        approaches.clear();
        recoveryId = tag.read("recovery_id", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        integrity = tag.contains("integrity") ? Mth.clamp(tag.getIntOr("integrity", 0), 0, MAX_INTEGRITY) : MAX_INTEGRITY;
        nextWaveAt = tag.getLongOr("next_wave_at", 0L);
        directions = new ArrayList<>();
        for (Tag t : tag.getListOrEmpty("directions")) directions.add(((FloatTag) t).floatValue());
        raiders.clear();
        for (Tag t : tag.getListOrEmpty("raiders")) {
            UUID id = SavedUuids.read(t);
            if (id != null) raiders.add(id);
        }
        pending.clear();
        for (Tag t : tag.getListOrEmpty("pending")) {
            PendingDrop d = PendingDrop.load((CompoundTag) t, wave);
            if (d != null) pending.add(d);
        }
        waiting.clear();
        for (Tag t : tag.getListOrEmpty("waiting")) {
            ItemStack.CODEC.parse(registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), t).result().ifPresent(waiting::add);
        }
        if (tag.getCompound("catalyst").isPresent()) {
            FixedInventory.load(catalyst, registries, tag.getCompoundOrEmpty("catalyst"));
        }
        if (tag.getCompound("rewards").isPresent()) {
            filling = true;
            try {
                FixedInventory.load(rewards, registries, tag.getCompoundOrEmpty("rewards"));
            } finally {
                filling = false;
            }
        }
    }
}
