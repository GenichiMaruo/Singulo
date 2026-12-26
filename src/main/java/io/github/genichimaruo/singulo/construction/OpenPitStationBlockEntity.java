package io.github.genichimaruo.singulo.construction;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * アンドロイドに露天掘りを頼む装置。ベンチ（4段）ごとに水を抜いてから 5×5 の区画をアンドロイドに割り当て、上の段から掘らせる。
 * ふつうは {@link PitScaffold} の足場と昇降路を使い、1段ずつ歩いて掘る。反重力モジュールがあれば、足場を組まずに浮いて
 * ベンチごと掘る。鉱石抽出モジュールがあれば、地形を残して {@link PitOres} の鉱石だけを抜き取る。掘った物はステーションに直接入る。
 */
public class OpenPitStationBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements MenuProvider, MachineReport.Source, ScaffoldOwner {
    public static final int CAPACITY = 1_000_000, SLOTS = 18;
    private static final int RECEIVE = 64_000;
    private static final int UNSURVEYED = Integer.MIN_VALUE;
    /** 1 tick に調べるマスの上限。最大の80×80でも、1ベンチの準備は2秒以内に終わる。 */
    private static final int SURVEY_COLUMNS = 512, PREPARE_CELLS = 1024, SCAN_CELLS = 2048, TILES_PER_CALL = 8;
    /** 作業を終えたあと、アンドロイドが外へ出るまでチャンクを残す時間。 */
    private static final int EVACUATION = 2400;
    /** 足場からたどり着けなかった区画を、この回数で諦めて残す。 */
    private static final int TILE_TRIES = 2;
    private static final int RECALL_RANGE = 128;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    public static final TicketController TICKETS = new TicketController(Singulo.id("open_pit_station"),
            (level, helper) -> helper.getBlockTickets().forEach((pos, tickets) -> {
                if (!restoreTickets(level, pos, tickets.normal())) helper.removeAllTickets(pos);
            }));

    /** 再起動時に現在の設定を優先する。最初の tick より前に中止・撤去しても、保存された範囲をすべて放せるようにする。 */
    static boolean restoreTickets(ServerLevel level, BlockPos pos, LongSet ticking) {
        if (!loadsChunks() || !(level.getBlockEntity(pos) instanceof OpenPitStationBlockEntity be) || !be.active()) return false;
        be.held = ticking;   // NeoForge が検証用にコピーした集合
        return true;
    }

    public enum Status { IDLE, LOADING, SURVEY, WAITING, PREPARING, SCAFFOLDING, MINING, FULL, POWER, BLOCKED, TOO_HIGH, TOO_LOW, PAUSED, FINISHED;
        public Component text() {
            return Component.translatable("gui.singulo.open_pit.status." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    public enum Result { MINED, WAIT, SKIPPED }

    /** アンドロイドへの指示。stand は立つ場所、反重力では浮く場所（足のマス）。 */
    public record Target(BlockPos stand, BlockPos block) {}

    // 最大の鉱石抽出費（速度強化4個で2倍）と無線給電用の余裕。設定変更後も同じ受電口を使う。
    private final SinguloEnergyStorage energy = new SinguloEnergyStorage(this, CAPACITY, RECEIVE, 0) {
        @Override public int getMaxEnergyStored() {
            return Math.max(CAPACITY, mineFe() * StationModules.ORE_FE * 2 + RECEIVE);
        }

        @Override public int receiveEnergy(int amount, boolean simulate) {
            resizeCapacity(getMaxEnergyStored());
            return super.receiveEnergy(amount, simulate);
        }
    };
    /** 空き待ちの見積もり。まだ壊していないので、現物として保存しない。 */
    private record WaitingForSpace(BlockPos pos, BlockState state, Map<BlockPos, BlockState> falling, List<ItemStack> drops) {}
    @Nullable private WaitingForSpace waitingForSpace;
    /** 要らない物を選ぶモジュールを積むと、空き待ちが解けることがある。 */
    private final StationModules modules = new StationModules(true, () -> {
        waitingForSpace = null;
        setChanged();
    });
    private final io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler inventory = new io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    /** 自動化からは取り出しだけ。 */
    private final IItemHandler output = new net.neoforged.neoforge.items.wrapper.RangedWrapper(inventory, 0, SLOTS) {
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return stack; }
    };
    /** 隣の収納への搬出を待つ回収品。全部しまうまで次を掘らない。 */
    private final List<ItemStack> pending = new ArrayList<>();

    @Nullable private UUID owner;
    private OpenPitPlan.Settings settings = OpenPitPlan.Settings.DEFAULT;
    private int crewLimit = ConstructionSettings.defaultCrew();
    private boolean running, paused, outline = true;
    private Status status = Status.IDLE;
    @Nullable private BlockPos problem;
    @Nullable private OpenPitPlan plan;

    private int top = UNSURVEYED, surveyed, surveyTop, lift, prepared;
    /** 足元より上にある地形や木の、おおよその量。進み具合だけに使う。 */
    private int hill;
    private final BitSet done = new BitSet();
    /** 今のベンチで残す物（収納・岩盤・保護された場所）。ベンチが変わると空にする。 */
    private final LongOpenHashSet skipped = new LongOpenHashSet();
    private long mined, discarded;
    private final PelletPress press = new PelletPress();
    private int excluded;
    /** excluded に数えた場所（{@link OpenPitPlan#index}）。読み込み直しやモジュールの入れ替えで調べ直しても、二度数えない。 */
    private final BitSet left = new BitSet();

    /** 今の掘り方。モジュールを入れ替えたら、次の tick に測量からやり直す。 */
    private boolean flight, ores;
    private final PitScaffold deck = new PitScaffold(this);
    /** 足場で掘る段と、その段の下調べ。 */
    private int layer, scanned;
    private boolean staged;
    private final BitSet busy = new BitSet();
    private final Map<Integer, Integer> failures = new HashMap<>();
    private final PitOres veins = new PitOres();
    private boolean prospected;
    /** 画面に出す昇降路（下端の位置と高さ）。クライアントでも使う。 */
    @Nullable private BlockPos shaft;
    private int shaftHeight;

    private final Set<UUID> crew = new LinkedHashSet<>();
    private final Map<UUID, Integer> claims = new HashMap<>();
    private final Map<UUID, Long> lastSeen = new HashMap<>(), rest = new HashMap<>();
    /** 確保しているチャンク。退避中に形を変えても、確保したときと同じ物を放す。 */
    private LongSet held = LongSets.EMPTY_SET;
    private long evacuateUntil;
    /** 飛んで掘っていたアンドロイドが外へ出るまで、床を張らずに待てる残りの tick。 */
    private int grounding;
    private long lastVisual = -1;

    public OpenPitStationBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.OPEN_PIT_STATION.get(), pos, state);
    }

    public void setOwner(UUID id) { owner = id; setChanged(); }
    public ItemStackHandler inventory() { return inventory; }
    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferOutput() {
        return new io.github.genichimaruo.singulo.compat.ItemTransferView(inventory, (slot, resource) -> false, (slot, resource) -> true);
    }
    public IItemHandler output() { return output; }
    public StationModules modules() { return modules; }
    public SinguloEnergyStorage energy() { return energy; }
    /** 作業中（一時停止を除く）。チャンクを読み込んでおく間と同じ。 */
    public boolean active() { return running && !paused; }
    public boolean running() { return running; }
    public Status status() { return status; }
    public boolean outline() { return outline; }
    public int lift() { return lift; }
    /** 反重力で浮いて掘っているか。着工前はモジュールで決まる。 */
    public boolean flight() { return flight; }
    public boolean oresOnly() { return ores; }
    /** 足場で掘っているときの作業階。 */
    public PitScaffold.@Nullable Site site() { return deck.site(); }
    int scaffolds() { return deck.size(); }
    int layer() { return layer; }
    long discarded() { return discarded; }
    PelletPress press() { return press; }
    /** 今掘っている範囲の上端。飛ぶアンドロイドはこの上を通る。 */
    public int ceiling() { return ores ? Math.max(plan().datum, top) : plan().high(lift); }
    /** 作業中の段に引く枠の高さ。 */
    public int frameTop() { return flight ? plan().high(lift) : layer; }
    @Nullable public BlockPos shaft() { return shaft; }
    public int shaftHeight() { return shaftHeight; }
    @Override public boolean ownsFloor(BlockPos pos) { return deck.owns(pos); }
    void blocked(BlockPos at) { fail(Status.BLOCKED, at); }
    public long mined() { return mined; }
    public OpenPitPlan.Settings settings() { return settings; }
    public int crewLimit() { return Math.clamp(crewLimit, 1, ConstructionSettings.maxCrew()); }
    public Set<UUID> crew() { return Set.copyOf(crew); }
    /** 読み込み中のチャンクを確保しているか。 */
    boolean holding() { return !held.isEmpty(); }

    static int maxSide() { return Math.clamp(PackBalance.value(ServerConfig.OPEN_PIT_MAX_SIDE), OpenPitPlan.MIN_SIDE, OpenPitPlan.SIDE_LIMIT); }
    private static int mineFe() { return Math.clamp(PackBalance.value(ServerConfig.OPEN_PIT_MINE_FE), 0, 100_000); }
    private static int mineTicks() { return Math.clamp(PackBalance.value(ServerConfig.OPEN_PIT_MINE_TICKS), 1, 200); }
    private static boolean loadsChunks() { return PackBalance.value(ServerConfig.OPEN_PIT_LOAD_CHUNKS); }

    /** 1ブロックを掘る基本の時間。速度は {@link StationModules#speedPercent} で決まる。 */
    public int blockTicks() { return mineTicks() * (extracting() ? StationModules.ORE_TICKS : 1); }
    int blockFe() { return modules.miningFe(mineFe() * (extracting() ? StationModules.ORE_FE : 1)); }
    private boolean extracting() { return running ? ores : modules.oresOnly(); }

    public OpenPitPlan plan() {
        if (plan == null) {
            var back = getBlockState().getValue(OpenPitStationBlock.FACING).getOpposite();
            plan = new OpenPitPlan(worldPosition, back, settings, level == null ? -64 : level.getMinY());
        }
        return plan;
    }

    boolean allowed(Player p) {
        return p.isAlive() && !p.isSpectator() && p.getUUID().equals(owner) && p.level() instanceof ServerLevel server
                && server.mayInteract(p, worldPosition) && !ShieldTowerBlockEntity.locked(server, worldPosition, p);
    }

    /** 画面から操作できる所にいるか。 */
    boolean reachable(Player p) {
        return !isRemoved() && p.level() == level && level.getBlockEntity(worldPosition) == this
                && p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(worldPosition)) <= 64 && allowed(p);
    }

    // ------------------------------------------------------------------ 操作

    private int maxDepth() {
        return level == null ? 1 : Math.max(1, worldPosition.getY() - 1 - level.getMinY());
    }

    /** 形は着工前だけ変えられる。掘りかけの穴と食い違う範囲を後から足さない。 */
    boolean configure(OpenPitPlan.Settings next) {
        if (running) return false;
        var clamped = next.clamp(maxSide(), maxDepth());
        if (clamped.equals(settings)) return false;
        settings = clamped;
        plan = null;
        if (status == Status.FINISHED || status == Status.BLOCKED || status == Status.TOO_HIGH || status == Status.TOO_LOW) status = Status.IDLE;
        problem = null;
        sync();
        return true;
    }

    void toggleOutline() {
        outline = !outline;
        sync();
    }

    boolean changeCrewLimit(int delta) {
        int next = crewLimit() + delta;
        if (next < 1 || next > ConstructionSettings.maxCrew()) return false;
        crewLimit = next;
        setChanged();
        return true;
    }

    public boolean start() {
        if (!(level instanceof ServerLevel) || running || owner == null) return false;
        settings = settings.clamp(maxSide(), maxDepth());
        plan = null;
        if (plan().datum < plan().bottom) {
            fail(Status.TOO_LOW, worldPosition.below());
            return false;
        }
        running = true;
        paused = false;
        mined = discarded = 0;
        press.restart();
        adoptModules();
        status = Status.LOADING;
        problem = null;
        sync();
        return true;
    }

    /** モジュールに合わせて掘り方を決め、測量からやり直す。掘り終えた段は、中を見てすぐ通り過ぎる。 */
    private void adoptModules() {
        flight = modules.antigravity();
        ores = modules.oresOnly();
        grounding = EVACUATION;
        deck.retire();
        top = UNSURVEYED;
        surveyed = 0;
        surveyTop = plan().datum;
        hill = 0;
        veins.reset();
        prospected = false;
        excluded = 0;
        left.clear();
        beginLift(0);
    }

    public boolean pause() {
        if (!running || paused) return false;
        paused = true;
        status = Status.PAUSED;
        evacuate();
        return true;
    }

    public boolean resume() {
        if (!running || !paused) return false;
        paused = false;
        prepared = 0;
        restage();
        status = Status.WAITING;
        sync();
        return true;
    }

    public boolean cancel() {
        if (!running) return false;
        stop(Status.IDLE);
        return true;
    }

    private void stop(Status end) {
        running = paused = false;
        rest.clear();
        status = end;
        problem = null;
        evacuate();
    }

    /** アンドロイドが穴の底で取り残されないよう、外へ出るまでチャンクを残す。 */
    private void evacuate() {
        claims.clear();
        evacuateUntil = level == null ? 0 : level.getGameTime() + EVACUATION;
        sync();
    }

    /** 本体の撤去。中身はドロップした本体に残る。 */
    void dismantle(ServerLevel server) {
        deck.dismantle(server);
        running = paused = false;
        claims.clear();
        crew.clear();
        hold(server, false);
    }

    private void sync() {
        setChanged();
        if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ------------------------------------------------------------------ 進行

    void tick(ServerLevel server) {
        long time = server.getGameTime();
        if (time % 5 == 0) flush(server);
        if (!active()) {
            if (held.isEmpty() && crew.isEmpty() && deck.isEmpty()) return;
            prune(server);
            if (crew.isEmpty() || time >= evacuateUntil) {
                crew.clear();
                boolean hadSite = deck.site() != null;
                deck.retire();
                if (hadSite) sync();
                deck.sweep(server, Set.of());
                if (deck.isEmpty() || time >= evacuateUntil) {
                    // 近くに誰もいなければ、チャンクを手放した後は送り出せない。
                    flush(server);
                    hold(server, false);
                }
            }
            return;
        }
        hold(server, true);
        if (!ready(server)) {
            status = Status.LOADING;
            return;
        }
        prune(server);
        if (flight != modules.antigravity() || ores != modules.oresOnly()) {
            // 抜き取りは飛んでも歩いても同じ手順なので、続きから進める。
            if (ores && modules.oresOnly()) flight = modules.antigravity();
            else adoptModules();
            sync();
        }
        deck.sweep(server, crew);
        if (top == UNSURVEYED && !survey(server)) return;
        if (ores && !prospected) {
            status = Status.SURVEY;
            if (!veins.scan(server, plan())) return;
            prospected = true;
            veins.markEmpty(done, plan().tiles(0));
        }
        if (time % 20 == 0) recruit(server);
        if (time % StationModules.CHARGE_INTERVAL == 0) modules.charge(workers(server), energy, blockFe());
        if (energy.getEnergyStored() < blockFe()) {
            status = Status.POWER;
        } else if (!ores && !prepare(server)) {
            if (status != Status.POWER) status = Status.PREPARING;
        } else if (!ores && !flight && !stage(server)) {
            return;   // 待つ理由は stage が status に入れている
        } else if (done.cardinality() >= plan().tiles(lift)) {
            if (ores) stop(Status.FINISHED);
            else if (!flight && layer > plan().low(lift)) {
                layer--;
                restage();
                status = Status.SCAFFOLDING;
            } else nextLift();
        } else if (waitingForSpace != null || !pending.isEmpty()) {
            status = Status.FULL;
        } else {
            status = crew.isEmpty() ? Status.WAITING : Status.MINING;
        }
        long visual = lift;
        if (visual != lastVisual) {
            lastVisual = visual;
            sync();
        }
    }

    /** 作業範囲のチャンクを、エンティティも動く状態で読み込んでおく。 */
    private void hold(ServerLevel server, boolean keep) {
        LongSet want = keep && loadsChunks() ? plan().chunks() : LongSets.EMPTY_SET;
        if (want == held) return;
        for (long key : want) TICKETS.forceChunk(server, worldPosition, ChunkPos.getX(key), ChunkPos.getZ(key), true, false);
        for (long key : held) {
            if (!want.contains(key)) TICKETS.forceChunk(server, worldPosition, ChunkPos.getX(key), ChunkPos.getZ(key), false, false);
        }
        held = want;
    }

    private boolean ready(ServerLevel server) {
        for (long key : plan().chunks()) {
            if (!LoadedChunks.ready(server, ChunkPos.getX(key), ChunkPos.getZ(key))) return false;
        }
        return true;
    }

    /** 掘り始める高さを、外周の中でいちばん高い地形に合わせる。 */
    private boolean survey(ServerLevel server) {
        status = Status.SURVEY;
        var plan = plan();
        int width = plan.rim.width(), end = Math.min(plan.rim.cells(), surveyed + SURVEY_COLUMNS);
        int limit = plan.datum + OpenPitPlan.RISE;
        for (; surveyed < end; surveyed++) {
            int x = plan.rim.x0() + surveyed % width, z = plan.rim.z0() + surveyed / width;
            int surface = server.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            // 空中の建物や天井のある世界では、ステーションから32段までの範囲だけを見る。
            var pos = new BlockPos.MutableBlockPos(x, Math.min(surface, limit), z);
            if (surface > limit) {
                for (int y = 1; y <= 3; y++) {
                    if (passable(server, pos.setY(limit + y))) continue;
                    fail(Status.TOO_HIGH, pos.immutable());
                    return false;
                }
                pos.setY(limit);
            }
            while (pos.getY() > plan.datum && vacant(pos, server.getBlockState(pos))) pos.move(Direction.DOWN);
            surveyTop = Math.max(surveyTop, pos.getY());
            hill += Math.max(0, pos.getY() - plan.datum);
        }
        if (surveyed < plan.rim.cells()) return false;
        // アンドロイドは入口の真上を通って出入りする。
        for (int y = plan.gate.getY(); y <= surveyTop + 3; y++) {
            if (passable(server, plan.gate.atY(y))) continue;
            fail(Status.BLOCKED, plan.gate.atY(y));
            return false;
        }
        top = surveyTop;
        beginLift(ores ? 0 : plan.firstLift(top));
        return true;
    }

    private void fail(Status reason, BlockPos at) {
        stop(reason);
        problem = at;
    }

    private void beginLift(int next) {
        lift = next;
        prepared = 0;
        done.clear();
        skipped.clear();
        layer = plan().high(next);
        restage();
    }

    /** 今の段を調べ直し、床を張り直す。 */
    private void restage() {
        waitingForSpace = null;
        deck.abort();
        scanned = 0;
        staged = false;
        busy.clear();
        if (!ores) done.clear();
        failures.clear();
        claims.clear();
        setChanged();
    }

    /** 掘る物のある区画を調べ、そこへ歩いて行ける床を張る。掘る物がない段は、張らずに通り過ぎる。 */
    private boolean stage(ServerLevel server) {
        if (staged) return true;
        status = Status.SCAFFOLDING;
        var plan = plan();
        var area = plan.area(lift);
        int low = plan.low(lift), high = plan.high(lift);
        if (low > high) {
            done.set(0, plan.tiles(lift));
            return staged = true;
        }
        layer = Math.clamp(layer, low, high);
        var pos = new BlockPos.MutableBlockPos();
        for (int budget = SCAN_CELLS; scanned < area.cells(); scanned++) {
            if (--budget < 0) return false;
            pos.set(area.x0() + scanned % area.width(), layer, area.z0() + scanned / area.width());
            int tile = plan.tileAt(lift, pos.getX(), pos.getZ());
            var state = server.getBlockState(pos);
            if (busy.get(tile) || vacant(pos, state) || skipped.contains(pos.asLong())) continue;
            // 掘れない物しか残っていない区画には、床を張らない。
            if (liquid(state) || minable(server, pos, state)) busy.set(tile);
            else skip(pos);
        }
        done.clear();
        done.set(0, plan.tiles(lift));
        done.andNot(busy);
        if (!busy.isEmpty()) {
            // 先に床を張ると、飛んで掘っていたアンドロイドを下に閉じ込める。
            if (grounding > 0 && workers(server).stream().anyMatch(a -> a.floating() && !a.ridingPitLift())) {
                grounding--;
                return false;
            }
            grounding = 0;
            if (!deck.prepare(server, plan, lift, layer, done, workers(server))) return false;
            sync();
        }
        return staged = true;
    }

    /** 何もないか、自分で張った足場か。 */
    private boolean vacant(BlockPos pos, BlockState state) {
        return state.isAir() || state.is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get()) && deck.owns(pos);
    }

    /** 足場を張るマスを空ける。草や松明は回収する。 */
    PitScaffold.Cell clearCell(ServerLevel server, BlockPos pos, BlockState state) {
        if (state.isAir()) return permitted(server, pos) ? PitScaffold.Cell.CLEAR : PitScaffold.Cell.KEEP;
        if (liquid(state)) {
            if (!canDrain(server, pos, state)) return PitScaffold.Cell.KEEP;
            if (energy.getEnergyStored() < mineFe() / 10) {
                status = Status.POWER;
                return PitScaffold.Cell.WAIT;
            }
            energy.consume(mineFe() / 10);
            return PitScaffold.Cell.CLEAR;
        }
        if (!minable(server, pos, state)) return PitScaffold.Cell.KEEP;
        return switch (harvest(server, pos, state, null, false)) {
            case MINED -> PitScaffold.Cell.CLEAR;
            case WAIT -> PitScaffold.Cell.WAIT;
            case SKIPPED -> PitScaffold.Cell.KEEP;
        };
    }

    private void nextLift() {
        if (lift >= plan().lastLift()) {
            stop(Status.FINISHED);
            return;
        }
        beginLift(lift + 1);
        status = Status.PREPARING;   // 液体を止め終えるまで、アンドロイドに次の段を掘らせない
    }

    static boolean passable(ServerLevel server, BlockPos pos) {
        return LoadedChunks.at(server, pos) && server.getBlockState(pos).getCollisionShape(server, pos).isEmpty();
    }

    /**
     * ベンチを掘る前に、範囲内の水と溶岩を抜き、外周1マスの液体を丸石で止める。隣の水源が更新されると抜いた場所へ流れ込むので、
     * 隣を更新せずに置き換え、ベンチ全体が済んでから掘り始める。
     */
    private boolean prepare(ServerLevel server) {
        var plan = plan();
        var area = plan.area(lift);
        var ring = area.inflate(1);
        int high = plan.high(lift), low = plan.low(lift);
        if (low > high) return true;
        int layers = high - low + 1, total = ring.cells() * layers;
        var pos = new BlockPos.MutableBlockPos();
        for (int budget = PREPARE_CELLS; prepared < total && budget > 0; prepared++, budget--) {
            int cell = prepared % ring.cells();
            pos.set(ring.x0() + cell % ring.width(), high - prepared / ring.cells(), ring.z0() + cell / ring.width());
            var state = server.getBlockState(pos);
            if (state.getFluidState().isEmpty()) continue;
            boolean inside = area.contains(pos.getX(), pos.getZ());
            // 内側の水没した建材は掘るときに回収する。外周では水草や収納を置き換えず、建材だけ水を抜く。
            if (!liquid(state) && (inside || !state.hasProperty(BlockStateProperties.WATERLOGGED)
                    || !minable(server, pos, state))) continue;
            int cost = inside ? mineFe() / 10 : mineFe();
            if (energy.getEnergyStored() < cost) {
                status = Status.POWER;
                return false;
            }
            if (!canDrain(server, pos, state)) {
                if (!active() || isRemoved()) return false;
                if (inside && server.getBlockState(pos) == state) skip(pos);
                continue;
            }
            if (inside) drain(server, pos);
            else if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
                server.setBlock(pos, state.setValue(BlockStateProperties.WATERLOGGED, false), QUIET);
            } else {
                server.setBlock(pos, (pos.getY() < 0 ? Blocks.COBBLED_DEEPSLATE : Blocks.COBBLESTONE).defaultBlockState(), QUIET);
            }
            energy.consume(cost);
        }
        return prepared >= total;
    }

    private static boolean liquid(BlockState state) {
        return state.getBlock() instanceof LiquidBlock || state.is(Blocks.BUBBLE_COLUMN);
    }

    /** 水抜きや足場への置き換えでも保護を確認し、イベント中に差し替えられたブロックには触れない。 */
    private boolean canDrain(ServerLevel server, BlockPos pos, BlockState state) {
        return active() && !isRemoved() && !skipped.contains(pos.asLong()) && server.getWorldBorder().isWithinBounds(pos)
                && !state.hasBlockEntity() && breakable(server, pos.immutable(), state)
                && active() && !isRemoved() && server.getBlockState(pos) == state;
    }

    private void drain(ServerLevel server, BlockPos pos) {
        server.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
        taken(pos);
    }

    private FakePlayer actor(ServerLevel server, BlockPos pos) {
        var actor = FakePlayerFactory.get(server, new GameProfile(owner, "[Singulo]"));
        actor.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        return actor;
    }

    private boolean permitted(ServerLevel server, BlockPos pos) {
        return ConstructionRemoval.allowed(server, actor(server, pos), pos);
    }

    // ------------------------------------------------------------------ アンドロイド

    public List<RuinAndroid> candidates() {
        if (!(level instanceof ServerLevel server) || owner == null) return List.of();
        boolean charged = modules.wireless();
        Predicate<RuinAndroid> free = a -> !crew.contains(a.getUUID()) && a.canMine(owner) && (charged || a.chargeFraction() >= 0.5F)
                && server.getGameTime() >= rest.getOrDefault(a.getUUID(), 0L);
        var found = new ArrayList<>(server.getEntitiesOfClass(RuinAndroid.class,
                new AABB(worldPosition).inflate(ConstructionSettings.recruitRange()), free));
        // 充電や修理に戻った担当は、募集範囲の外のステーションからでも呼び直す。
        for (var id : rest.keySet()) {
            if (server.getEntity(id) instanceof RuinAndroid a && !found.contains(a) && free.test(a)
                    && a.blockPosition().closerThan(worldPosition, RECALL_RANGE)) found.add(a);
        }
        return found;
    }

    private void recruit(ServerLevel server) {
        if (crew.size() >= Math.min(crewLimit(), plan().tiles(lift))) return;
        for (var a : candidates()) {
            if (crew.size() >= Math.min(crewLimit(), plan().tiles(lift))) break;
            if (a.assignMining(worldPosition, plan().gate)) {
                crew.add(a.getUUID());
                rest.remove(a.getUUID());
                setChanged();
            }
        }
    }

    List<RuinAndroid> workers(ServerLevel server) {
        var result = new ArrayList<RuinAndroid>();
        for (var id : crew) if (server.getEntity(id) instanceof RuinAndroid a && a.isAlive()) result.add(a);
        return result;
    }

    private void prune(ServerLevel server) {
        long time = server.getGameTime();
        for (var id : List.copyOf(crew)) {
            if (server.getEntity(id) instanceof RuinAndroid a && a.isAlive() && worldPosition.equals(a.miningStation())) {
                lastSeen.put(id, time);
            } else if (server.getEntity(id) != null || time - lastSeen.computeIfAbsent(id, k -> time) > 100) {
                // 読み込み直した直後は、アンドロイドのチャンクがまだ届いていないことがある。
                dismiss(id, 0);
            }
        }
        while (active() && crew.size() > crewLimit()) dismiss(List.copyOf(crew).getLast(), 0);
    }

    /** 担当から外す。rest の間は同じアンドロイドを呼び直さない。 */
    public void dismiss(UUID id, int wait) {
        crew.remove(id);
        claims.remove(id);
        lastSeen.remove(id);
        if (wait > 0 && level != null) rest.put(id, level.getGameTime() + wait);
        else rest.remove(id);
        setChanged();
    }

    /** 作業を続けてよいアンドロイドか。false なら、アンドロイドは自分で外へ出て担当を終える。 */
    public boolean employs(RuinAndroid worker) {
        return active() && crew.contains(worker.getUUID());
    }

    // ------------------------------------------------------------------ 採掘

    /** 次に掘るブロック。準備中や、電力・空き待ちの間は null。 */
    @Nullable
    public Target target(RuinAndroid worker) {
        if (!(level instanceof ServerLevel server) || !employs(worker) || status != Status.MINING || waitingForSpace != null || !pending.isEmpty()) return null;
        var id = worker.getUUID();
        for (int i = 0; i < TILES_PER_CALL; i++) {
            Integer tile = claims.get(id);
            if (tile == null) {
                tile = choose(worker);
                if (tile == null) return null;
                claims.put(id, tile);
            }
            var found = ores ? vein(server, tile) : flight ? search(server, tile) : footing(server, tile);
            if (found != null) return found;
            done.set(tile);
            claims.remove(id);
            setChanged();
        }
        return null;
    }

    /** ほかのアンドロイドと隣り合わない区画のうち、いちばん近い所。なければ隣でもよい。 */
    @Nullable
    private Integer choose(RuinAndroid worker) {
        var plan = plan();
        int count = plan.tiles(lift), columns = Math.ceilDiv(plan.area(lift).width(), OpenPitPlan.TILE);
        Integer best = null;
        double bestScore = Double.MAX_VALUE;
        for (int i = done.nextClearBit(0); i < count; i = done.nextClearBit(i + 1)) {
            boolean crowded = false, taken = false;
            for (int other : claims.values()) {
                taken |= other == i;
                crowded |= Math.abs(other % columns - i % columns) <= 1 && Math.abs(other / columns - i / columns) <= 1;
            }
            if (taken) continue;
            var area = plan.tile(lift, i);
            double score = worker.distanceToSqr((area.x0() + area.x1() + 1) / 2.0, worker.getY(), (area.z0() + area.z1() + 1) / 2.0)
                    + (crowded ? 100_000 : 0);
            if (score < bestScore) {
                best = i;
                bestScore = score;
            }
        }
        return best;
    }

    /** 区画を上の段から、草や柵などの細かい物を先に、残りは折り返しながら探す。 */
    @Nullable
    private Target search(ServerLevel server, int tile) {
        var plan = plan();
        var area = plan.tile(lift, tile);
        var pos = new BlockPos.MutableBlockPos();
        for (int y = plan.high(lift); y >= plan.low(lift); y--) {
            BlockPos solid = null, small = null;
            for (int i = 0; i < area.cells() && small == null; i++) {
                int row = i / area.width(), column = i % area.width();
                pos.set(area.x0() + (row % 2 == 0 ? column : area.width() - 1 - column), y, area.z0() + row);
                var state = server.getBlockState(pos);
                if (vacant(pos, state) || skipped.contains(pos.asLong())) continue;
                if (liquid(state)) {
                    if (canDrain(server, pos, state)) drain(server, pos);
                    else skip(pos);
                } else if (!minable(server, pos, state)) skip(pos);
                else if (!state.isCollisionShapeFullBlock(server, pos)) small = pos.immutable();
                else if (solid == null) solid = pos.immutable();
            }
            var found = small != null ? small : solid;
            if (found == null) continue;
            var stand = stand(server, area, found);
            if (stand != null) return new Target(stand, found);
            // 収納などの真下で、浮く場所がどこにもない段は残す。
            for (int x = area.x0(); x <= area.x1(); x++) {
                for (int z = area.z0(); z <= area.z1(); z++) {
                    if (!server.isEmptyBlock(pos.set(x, y, z))) skip(pos);
                }
            }
        }
        return null;
    }

    /** 足場の上から掘る区画。真ん中に立って手の届く所を先に掘り、足元は最後にして1段降りる。 */
    @Nullable
    private Target footing(ServerLevel server, int tile) {
        var area = plan().tile(lift, tile);
        BlockPos stand = null;
        for (int reach = 0; stand == null && reach <= 2; reach++) stand = standing(server, area, reach);
        BlockPos solid = null, small = null, under = null;
        var pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < area.cells() && small == null; i++) {
            int row = i / area.width(), column = i % area.width();
            pos.set(area.x0() + (row % 2 == 0 ? column : area.width() - 1 - column), layer, area.z0() + row);
            var state = server.getBlockState(pos);
            if (vacant(pos, state) || skipped.contains(pos.asLong())) continue;
            if (liquid(state)) {
                if (canDrain(server, pos, state)) drain(server, pos);
                else skip(pos);
            } else if (stand == null || !minable(server, pos, state)) skip(pos);
            else if (stand.getY() > layer && pos.getX() == stand.getX() && pos.getZ() == stand.getZ()) under = pos.immutable();
            else if (!state.isCollisionShapeFullBlock(server, pos)) small = pos.immutable();
            else if (solid == null) solid = pos.immutable();
        }
        var found = small != null ? small : solid != null ? solid : under;
        return found == null ? null : new Target(stand, found);
    }

    /** 区画（reach だけ外側も含む）の中で、真ん中にいちばん近い立てるマス。掘る段の床か、まだ掘っていないブロックの上。 */
    @Nullable
    private BlockPos standing(ServerLevel server, OpenPitPlan.Area tile, int reach) {
        var area = plan().area(lift);
        int cx = (tile.x0() + tile.x1()) / 2, cz = (tile.z0() + tile.z1()) / 2;
        BlockPos best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int x = Math.max(area.x0(), tile.x0() - reach); x <= Math.min(area.x1(), tile.x1() + reach); x++) {
            for (int z = Math.max(area.z0(), tile.z0() - reach); z <= Math.min(area.z1(), tile.z1() + reach); z++) {
                int distance = Math.abs(x - cx) + Math.abs(z - cz);
                if (distance >= bestDistance) continue;
                var feet = new BlockPos(x, layer, z);
                // 掘る段に残る前の足場は、すぐ外れて1段下の床に降りる。
                if (!passable(server, feet) && !deck.owns(feet)) feet = feet.above();
                if (!passable(server, feet) && !deck.owns(feet) || !passable(server, feet.above())) continue;
                var floor = server.getBlockState(feet.below()).getCollisionShape(server, feet.below());
                if (floor.isEmpty() || floor.max(Direction.Axis.Y) > 1) continue;
                best = feet;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** 区画の地下にある鉱石。地表の真ん中から、浅い順に抜き取る。 */
    @Nullable
    private Target vein(ServerLevel server, int tile) {
        var list = veins.tile(tile);
        while (!list.isEmpty()) {
            var pos = BlockPos.of(list.getLong(list.size() - 1));
            var state = server.getBlockState(pos);
            if (PitOres.ore(state) && !skipped.contains(pos.asLong())) {
                if (minable(server, pos, state)) {
                    var area = plan().tile(0, tile);
                    int x = (area.x0() + area.x1()) / 2, z = (area.z0() + area.z1()) / 2;
                    return new Target(new BlockPos(x, server.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z), pos);
                }
                skip(pos);
            }
            list.removeLong(list.size() - 1);
        }
        return null;
    }

    /** アンドロイドがたどり着けなかったブロックは残して、次へ進む。足場では別の道から一度やり直し、それでもだめなら区画ごと残す。 */
    public void unreachable(RuinAndroid worker, BlockPos pos) {
        if (!employs(worker)) return;
        if (flight || ores) {
            skip(pos);
            return;
        }
        Integer tile = claims.remove(worker.getUUID());
        if (tile == null || failures.merge(tile, 1, Integer::sum) < TILE_TRIES || !(level instanceof ServerLevel server)) return;
        var area = plan().tile(lift, tile);
        for (var p : BlockPos.betweenClosed(area.x0(), layer, area.z0(), area.x1(), layer, area.z1())) {
            if (!vacant(p, server.getBlockState(p))) skip(p);
        }
    }

    private void skip(BlockPos pos) {
        int cell = skipped.add(pos.asLong()) ? plan().index(pos) : -1;
        if (cell < 0 || left.get(cell)) return;
        left.set(cell);
        excluded++;
    }

    /** 看板などは、残す物として数えた後で支えと一緒に回収することがある。 */
    private void taken(BlockPos pos) {
        int cell = plan().index(pos);
        if (cell < 0 || !left.get(cell)) return;
        left.clear(cell);
        excluded--;
    }

    /** 区画の真ん中から近い順に、ベンチの上まで縦に空いている列を選ぶ。 */
    @Nullable
    private BlockPos stand(ServerLevel server, OpenPitPlan.Area area, BlockPos target) {
        int ceiling = plan().high(lift) + 3;
        int cx = (area.x0() + area.x1()) / 2, cz = (area.z0() + area.z1()) / 2;
        BlockPos best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int x = area.x0(); x <= area.x1(); x++) {
            for (int z = area.z0(); z <= area.z1(); z++) {
                int distance = Math.abs(x - cx) + Math.abs(z - cz);
                if (distance >= bestDistance) continue;
                boolean open = true;
                for (int y = target.getY() + 1; y <= ceiling && open; y++) open = passable(server, new BlockPos(x, y, z));
                if (!open) continue;
                best = new BlockPos(x, target.getY() + 1, z);
                bestDistance = distance;
            }
        }
        return best;
    }

    /** 伸びたピストンの頭を壊すと本体が地面に落ちるので、頭だけは掘らない。本体を掘るときに一緒に外れる。 */
    private static boolean minable(ServerLevel server, BlockPos pos, BlockState state) {
        return !state.hasBlockEntity() && server.getBlockEntity(pos) == null && !(state.getBlock() instanceof PistonHeadBlock) && loose(server, pos, state);
    }

    private static boolean loose(ServerLevel server, BlockPos pos, BlockState state) {
        return server.getWorldBorder().isWithinBounds(pos) && state.getDestroySpeed(server, pos) >= 0 && !Blueprints.isPartBlock(state.getBlock())
                && server.getEntitiesOfClass(BlockAttachedEntity.class, new AABB(pos).inflate(0.125)).isEmpty();
    }

    /** 看板や旗は、中身を持たないので支えと一緒に回収できる。 */
    private static boolean collectable(ServerLevel server, BlockPos pos, BlockState state) {
        return loose(server, pos, state) && (!(server.getBlockEntity(pos) instanceof BlockEntity be) || !holds(server, be));
    }

    private static boolean holds(ServerLevel server, BlockEntity be) {
        if (be instanceof Clearable) return true;
        for (int i = -1; i < 6; i++) {
            var side = i < 0 ? null : Direction.from3DDataValue(i);
            if (server.getCapability(Capabilities.Item.BLOCK, be.getBlockPos(), be.getBlockState(), be, side) != null
                    || server.getCapability(Capabilities.Fluid.BLOCK, be.getBlockPos(), be.getBlockState(), be, side) != null
                    || server.getCapability(Capabilities.Energy.BLOCK, be.getBlockPos(), be.getBlockState(), be, side) != null) return true;
        }
        return false;
    }

    /** 保護された場所を掘らないよう、ほかの Mod にも確かめる。 */
    private boolean breakable(ServerLevel server, BlockPos pos, BlockState state) {
        var actor = actor(server, pos);
        return ConstructionRemoval.allowed(server, actor, pos)
                && !NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.block.BreakBlockEvent(server, pos, state, actor)).isCanceled();
    }

    /** 掘る直前に、権限・電力・空きをまとめて確かめる。全部入ると分かってから壊す。 */
    public Result mine(RuinAndroid worker, BlockPos pos, boolean effects) {
        if (!(level instanceof ServerLevel server) || !employs(worker) || status != Status.MINING) return Result.WAIT;
        Integer tile = claims.get(worker.getUUID());
        var state = server.getBlockState(pos);
        if (tile == null || vacant(pos, state) || skipped.contains(pos.asLong())) return Result.SKIPPED;
        if (ores ? plan().tileAt(0, pos.getX(), pos.getZ()) != tile || !PitOres.ore(state)
                : !plan().tile(lift, tile).contains(pos.getX(), pos.getZ())
                || (flight ? pos.getY() > plan().high(lift) || pos.getY() < plan().low(lift) : pos.getY() != layer)) return Result.SKIPPED;
        return harvest(server, pos, state, worker, effects);
    }

    /** worker が null なら、足場の邪魔になる草などをステーションが片付ける。 */
    private Result harvest(ServerLevel server, BlockPos pos, BlockState state, @Nullable RuinAndroid worker, boolean effects) {
        // 同じ tick に別の担当や足場作りが、搬出待ちの品の行き先を二度使わないようにする。
        if (!pending.isEmpty() || waitingForSpace != null) {
            status = Status.FULL;
            return Result.WAIT;
        }
        int cost = blockFe();
        if (energy.getEnergyStored() < cost) {
            status = Status.POWER;
            return Result.WAIT;
        }
        boolean extract = ores && worker != null;   // 跡を石で埋めるので、支えは残る
        Map<BlockPos, BlockState> falling = !minable(server, pos, state) ? null : extract ? Map.of()
                : LostSupport.of(server, pos, (at, other) -> vacant(at, other) || liquid(other));
        // 一緒に外れる物が1つでも回収できなければ、地面に落とさないよう、支えごと残す。
        if (falling == null || !falling.entrySet().stream().allMatch(e -> collectable(server, e.getKey(), e.getValue()))
                || !breakable(server, pos, state) || !falling.entrySet().stream().allMatch(e -> breakable(server, e.getKey(), e.getValue()))) {
            skip(pos);
            return Result.SKIPPED;
        }
        if (!unchanged(server, pos, state, worker, falling)) return Result.WAIT;
        // Ticket registration loads this class before Minecraft binds item components.
        var tool = worker == null ? new ItemStack(Items.NETHERITE_PICKAXE) : worker.pitTool();
        var drops = Block.getDrops(state, server, pos, null, worker, tool);
        // 支えを失う松明・看板なども含めて、実際に入れる物を一度だけ抽選する。
        Map<BlockPos, List<ItemStack>> attached = falling.isEmpty() ? Map.of() : new HashMap<>();
        var all = falling.isEmpty() ? drops : new ArrayList<>(drops);
        falling.forEach((at, other) -> {
            var items = Block.getDrops(other, server, at, server.getBlockEntity(at), null, tool);
            attached.put(at, items);
            all.addAll(items);
        });
        boolean room = fits(server, all);
        if (!unchanged(server, pos, state, worker, falling)) return Result.WAIT;
        if (!room) {
            waitingForSpace = new WaitingForSpace(pos.immutable(), state, falling, all);
            status = Status.FULL;
            return Result.WAIT;
        }
        if (!energy.consume(cost)) return Result.WAIT;
        if (extract) {
            // 地中の跡は元の石で埋める。掘った手応えは、アンドロイドの足元に出す。
            server.setBlock(pos, PitOres.host(server, pos, state), QUIET);
            taken(pos);
            drops.forEach(this::store);
            if (effects) {
                server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), worker.getX(), worker.getY() + 0.1, worker.getZ(), 14, 0.35, 0.05, 0.35, 0.1);
                server.playSound(null, worker.blockPosition(), state.getSoundType(server, pos, worker).getBreakSound(), SoundSource.BLOCKS, 0.7F, 0.9F);
            }
            mined++;
            setChanged();
            return Result.MINED;
        }
        if (effects) server.levelEvent(2001, pos, Block.getId(state));
        drain(server, pos);
        drops.forEach(this::store);
        falling.forEach((at, other) -> {
            if (server.getBlockState(at) == other) {
                drain(server, at);
                attached.get(at).forEach(this::store);
            }
        });
        // 付属物を先に回収したので、残る隣のブロックはつながり方が変わるだけ。
        settle(server, pos, state);
        falling.forEach((at, other) -> settle(server, at, other));
        mined++;
        setChanged();
        return Result.MINED;
    }

    /** 破壊イベントや、隣の収納の権限照会の中で中止・撤去・差し替えが起こり得る。 */
    private boolean unchanged(ServerLevel server, BlockPos pos, BlockState state, @Nullable RuinAndroid worker, Map<BlockPos, BlockState> falling) {
        return !isRemoved() && active() && (worker == null || employs(worker)) && server.getBlockState(pos) == state
                && falling.entrySet().stream().allMatch(e -> server.getBlockState(e.getKey()) == e.getValue());
    }

    private static void settle(ServerLevel server, BlockPos pos, BlockState removed) {
        Blocks.AIR.defaultBlockState().updateNeighbourShapes(server, pos, Block.UPDATE_CLIENTS);
        removed.updateIndirectNeighbourShapes(server, pos, Block.UPDATE_CLIENTS);
        server.updateNeighborsAt(pos, removed.getBlock());
    }

    private boolean fits(ServerLevel server, List<ItemStack> drops) {
        int empty = 0;
        for (int slot = 0; slot < SLOTS; slot++) if (inventory.getStackInSlot(slot).isEmpty()) empty++;
        var merged = new ArrayList<ItemStack>();
        var wanted = new ArrayList<ItemStack>();
        var unwanted = new ArrayList<ItemStack>();
        for (var drop : drops) if (!drop.isEmpty()) (modules.discards(drop) ? unwanted : wanted).add(drop);
        int pellets = modules.converts() ? press.forecast(level, unwanted) : 0;
        if (pellets > 0) wanted.add(new ItemStack(PelletPress.pellet(), pellets));
        for (var drop : wanted) {
            var same = merged.stream().filter(s -> ItemStack.isSameItemSameComponents(s, drop)).findFirst().orElse(null);
            if (same == null) merged.add(drop.copy());
            else same.grow(drop.getCount());
        }
        var overflow = new ArrayList<ItemStack>();
        int slots = 0;
        for (var stack : merged) {
            int left = stack.getCount();
            for (int slot = 0; slot < SLOTS && left > 0; slot++) {
                var held = inventory.getStackInSlot(slot);
                if (ItemStack.isSameItemSameComponents(held, stack)) left -= Math.max(0, held.getMaxStackSize() - held.getCount());
            }
            if (left <= 0) continue;
            slots += Math.ceilDiv(left, stack.getMaxStackSize());
            overflow.add(stack.copyWithCount(left));
        }
        // 内部だけで足りれば権限照会は不要。足りないときは、隣の収納に入らない種類に空き枠を使う。
        return slots <= empty || new ConstructionStorage(server, worldPosition, owner)
                .fitsOverflow(overflow, empty, () -> !isRemoved() && active());
    }

    private void store(ItemStack stack) {
        if (!modules.discards(stack)) keep(stack);
        // 質量のない物は、廃棄フィルターと同じく捨てる。できたペレットは、選び方によらず残す。
        else if (!modules.converts() || !press.press(level, stack, this::keep)) discarded += stack.getCount();
    }

    /** もう回収した物を出力枠へ戻す。後からフィルターを変えても、これは捨てない。 */
    private void keep(ItemStack stack) {
        var rest = ItemHandlerHelper.insertItemStacked(inventory, stack.copy(), false);
        if (!rest.isEmpty()) pending.add(rest);
    }

    /** 隣の収納へまとめて送る。1ブロックごとに権限を照会しない。 */
    private void flush(ServerLevel server) {
        if (owner == null) return;
        var storage = new ConstructionStorage(server, worldPosition, owner);
        // 先に保留分を渡す。内部が別の品で埋まっていても、隣にだけ入る物を送り出せる。
        for (int i = pending.size() - 1; i >= 0; i--) {
            if (!forward(storage, pending.remove(i))) return;
        }
        for (int slot = 0; slot < SLOTS; slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            // 入庫の途中で本体が撤去されても増えないよう、先に枠から出してから渡す。
            if (!forward(storage, inventory.extractItem(slot, stack.getCount(), false))) return;
        }
        // 待っている間にプレイヤーが松明などを外したときも、残った物だけで調べ直す。
        if (active() && waitingForSpace != null && LoadedChunks.at(server, waitingForSpace.pos())
                && (!unchanged(server, waitingForSpace.pos(), waitingForSpace.state(), null, waitingForSpace.falling()) || fits(server, waitingForSpace.drops()))) {
            waitingForSpace = null;
        }
    }

    private boolean forward(ConstructionStorage storage, ItemStack taken) {
        var rest = storage.deposit(taken, false, () -> !isRemoved());
        if (isRemoved()) {
            io.github.genichimaruo.singulo.android.PendingConstructionCargo.get(storage.level().getServer()).keep(owner, rest);
            return false;
        }
        if (rest.getCount() != taken.getCount()) setChanged();
        if (!rest.isEmpty()) keep(rest);
        return true;
    }

    // ------------------------------------------------------------------ 画面と保存

    /** 進み具合（0〜1000）。足元より上は、範囲いっぱいの体積ではなく測量した量で数える。 */
    int progress() {
        if (status == Status.FINISHED) return 1000;
        if (!running || top == UNSURVEYED) return 0;
        if (ores) return prospected ? (int) Math.clamp(mined * 1000 / Math.max(1, mined + veins.left()), 0, 999) : 0;
        var plan = plan();
        long below = plan.volumeFrom(0), total = hill + below;
        double bench = (double) done.cardinality() / Math.max(1, plan.tiles(lift)), removed;
        // 足場では1段ずつ済む。下調べの間は、今の段をまだ数えない。
        if (!flight) bench = (plan.high(lift) - layer + (staged ? bench : 0)) / (plan.high(lift) - plan.low(lift) + 1);
        if (lift < 0) {
            int first = plan.firstLift(top);
            removed = hill * (lift - first + bench) / Math.max(1, -first);
        } else {
            long current = (long) plan.area(lift).cells() * (plan.high(lift) - plan.low(lift) + 1);
            removed = total - plan.volumeFrom(lift) + current * bench;
        }
        return (int) Math.clamp(removed * 1000 / Math.max(1, total), 0, 999);
    }

    int value(int index) {
        return switch (index) {
            case OpenPitMenu.STATUS -> status.ordinal();
            case OpenPitMenu.ENERGY -> energy.getEnergyStored();
            case OpenPitMenu.CAPACITY -> energy.getMaxEnergyStored();
            case OpenPitMenu.RUNNING -> running ? 1 : 0;
            case OpenPitMenu.WIDTH_SETTING -> settings.width();
            case OpenPitMenu.LENGTH_SETTING -> settings.length();
            case OpenPitMenu.DEPTH_SETTING -> settings.depth();
            case OpenPitMenu.STEP_SETTING -> settings.step();
            case OpenPitMenu.OFFSET_SETTING -> settings.offset();
            case OpenPitMenu.MAX_SIDE -> maxSide();
            case OpenPitMenu.MAX_DEPTH -> maxDepth();
            case OpenPitMenu.CREW -> crew.size();
            case OpenPitMenu.CREW_LIMIT -> crewLimit();
            case OpenPitMenu.CREW_MAX -> ConstructionSettings.maxCrew();
            case OpenPitMenu.RECRUIT_RANGE -> ConstructionSettings.recruitRange();
            case OpenPitMenu.PROGRESS -> progress();
            case OpenPitMenu.MINED -> (int) Math.min(Integer.MAX_VALUE, mined);
            case OpenPitMenu.EXCLUDED -> excluded;
            case OpenPitMenu.LIFT -> running && top != UNSURVEYED ? Math.max(0, lift) : -1;
            case OpenPitMenu.BLOCK_FE -> blockFe();
            case OpenPitMenu.BLOCK_TICKS -> Math.max(10, Math.round(blockTicks() * 1000F / modules.speedPercent()));
            case OpenPitMenu.CHUNKS -> loadsChunks() ? plan().chunks().size() : 0;
            case OpenPitMenu.PROBLEM -> problem == null ? 0 : 1;
            case OpenPitMenu.PROBLEM_X -> problem == null ? 0 : problem.getX();
            case OpenPitMenu.PROBLEM_Y -> problem == null ? 0 : problem.getY();
            case OpenPitMenu.PROBLEM_Z -> problem == null ? 0 : problem.getZ();
            case OpenPitMenu.OUTLINE -> outline ? 1 : 0;
            case OpenPitMenu.FLIGHT -> (running ? flight : modules.antigravity()) ? 1 : 0;
            case OpenPitMenu.ORES -> extracting() ? 1 : 0;
            case OpenPitMenu.DISCARDED -> (int) Math.min(Integer.MAX_VALUE, discarded);
            case OpenPitMenu.CONVERTED -> (int) Math.min(Integer.MAX_VALUE, press.converted());
            case OpenPitMenu.PELLETS -> (int) Math.min(Integer.MAX_VALUE, press.pellets());
            default -> 0;
        };
    }

    @Override
    public MachineReport report() {
        var state = switch (status) {
            case LOADING, SURVEY, PREPARING, SCAFFOLDING, MINING -> MachineReport.State.RUN;
            case IDLE, PAUSED, FINISHED -> MachineReport.State.IDLE;
            case POWER -> MachineReport.State.NO_POWER;
            default -> MachineReport.State.WARN;
        };
        return MachineReport.simple(state, status.text(), energy.getEnergyStored(), energy.getMaxEnergyStored());
    }

    @Override
    public Component getDisplayName() { return getBlockState().getBlock().getName(); }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new OpenPitMenu(id, inv, worldPosition, inventory, modules, SyncedInts.server(OpenPitMenu.DATA, this::value));
    }

    private void saveSettings(CompoundTag tag) {
        tag.putInt("width", settings.width());
        tag.putInt("length", settings.length());
        tag.putInt("depth", settings.depth());
        tag.putInt("step", settings.step());
        tag.putInt("offset", settings.offset());
        tag.putBoolean("outline", outline);
    }

    private void loadSettings(CompoundTag tag) {
        if (tag.contains("width")) {
            settings = new OpenPitPlan.Settings(tag.getIntOr("width", 0), tag.getIntOr("length", 0), tag.getIntOr("depth", 0), tag.getIntOr("step", 0),
                    tag.getIntOr("offset", 0)).clamp(OpenPitPlan.SIDE_LIMIT, 4096);
            outline = tag.getBooleanOr("outline", false);
        }
        plan = null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        saveSettings(tag);
        tag.putBoolean("running", running);
        tag.putBoolean("finished", status == Status.FINISHED);
        tag.putInt("lift", lift);
        tag.putInt("layer", layer);
        tag.putBoolean("flight", flight);
        tag.putBoolean("ores", ores);
        var site = deck.site();
        if (site != null && site.lift() != null) {
            int ground = site.lift().column().getY(), low = Math.min(ground, site.layer());
            tag.putLong("shaft", site.lift().column().atY(low).asLong());
            tag.putInt("shaft_height", Math.max(ground, site.layer()) - low + 2);
        }
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    private void saveStorage(CompoundTag tag, HolderLookup.Provider registries) {
        saveSettings(tag);
        tag.putInt("crewLimit", crewLimit);
        tag.putInt("energy", energy.getEnergyStored());
        tag.put("items", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(inventory, registries));
        tag.put("modules", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(modules, registries));
        var overflow = new ListTag();
        for (var stack : pending) if (!stack.isEmpty()) overflow.add(io.github.genichimaruo.singulo.compat.NbtCompat.save(stack, registries));
        tag.put("pending", overflow);
        press.saveMass(tag);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (level == null) return;
        var tag = new CompoundTag();
        saveStorage(tag, level.registryAccess());
        components.set(DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(getType(), tag));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveStorage(tag, registries);
        if (owner != null) tag.store("owner", net.minecraft.core.UUIDUtil.CODEC, owner);
        tag.putLong("origin", worldPosition.asLong());
        tag.putBoolean("running", running);
        tag.putBoolean("paused", paused);
        tag.putBoolean("finished", status == Status.FINISHED);
        if (top != UNSURVEYED) {
            tag.putInt("top", top);
            tag.putInt("hill", hill);
        }
        tag.putInt("lift", lift);
        tag.putInt("layer", layer);
        tag.putBoolean("flight", flight);
        tag.putBoolean("ores", ores);
        tag.putLongArray("scaffolds", deck.save());
        tag.putLongArray("done", done.toLongArray());
        tag.putLong("mined", mined);
        tag.putLong("discarded", discarded);
        press.saveCounts(tag);
        tag.putInt("excluded", excluded);
        if (running) tag.putLongArray("left", left.toLongArray());
        var ids = new ListTag();
        for (var id : crew) ids.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(id));
        tag.put("crew", ids);
        var away = new ListTag();
        for (var id : rest.keySet()) away.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(id));
        tag.put("resting", away);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        loadSettings(tag);
        running = tag.getBooleanOr("running", false);
        lift = tag.getIntOr("lift", 0);
        layer = tag.getIntOr("layer", 0);
        flight = tag.getBooleanOr("flight", false);
        ores = tag.getBooleanOr("ores", false);
        if (!tag.contains("items")) {   // クライアントへは形と進み具合だけが届く
            status = tag.getBooleanOr("finished", false) ? Status.FINISHED : Status.IDLE;
            shaft = tag.contains("shaft") ? BlockPos.of(tag.getLongOr("shaft", 0L)) : null;
            shaftHeight = tag.getIntOr("shaft_height", 0);
            return;
        }
        owner = tag.read("owner", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        var items = tag.getCompoundOrEmpty("items").copy();
        items.putInt("Size", SLOTS);
        io.github.genichimaruo.singulo.compat.NbtCompat.deserialize(inventory, registries, items);
        modules.load(registries, tag);
        waitingForSpace = null;
        pending.clear();
        for (var entry : tag.getListOrEmpty("pending")) io.github.genichimaruo.singulo.compat.NbtCompat.parse(registries, entry).ifPresent(pending::add);
        energy.restoreEnergy(tag.getIntOr("energy", 0));
        crewLimit = tag.contains("crewLimit") ? tag.getIntOr("crewLimit", 0) : ConstructionSettings.defaultCrew();
        // 掘りかけの情報は、同じ場所で読み込んだときだけ引き継ぐ。
        running &= owner != null && tag.contains("origin") && tag.getLongOr("origin", 0L) == worldPosition.asLong();
        paused = running && tag.getBooleanOr("paused", false);
        top = running && tag.contains("top") ? tag.getIntOr("top", 0) : UNSURVEYED;
        hill = top == UNSURVEYED ? 0 : Math.max(0, tag.getIntOr("hill", 0));
        surveyed = prepared = 0;
        grounding = EVACUATION;
        surveyTop = worldPosition.getY() - 1;
        if (!running) lift = 0;
        // 床は同じ場所で読み込んだときだけ自分の物。張る途中だった段は、調べ直して続ける。
        boolean here = tag.contains("origin") && tag.getLongOr("origin", 0L) == worldPosition.asLong();
        deck.load(here ? tag.getLongArray("scaffolds").orElseGet(() -> new long[0]) : new long[0]);
        scanned = 0;
        staged = prospected = false;
        busy.clear();
        failures.clear();
        veins.reset();
        done.clear();
        if (running) done.or(BitSet.valueOf(tag.getLongArray("done").orElseGet(() -> new long[0])));
        mined = tag.getLongOr("mined", 0L);
        discarded = tag.getLongOr("discarded", 0L);
        press.load(tag);
        excluded = tag.getIntOr("excluded", 0);
        left.clear();
        if (running) left.or(BitSet.valueOf(tag.getLongArray("left").orElseGet(() -> new long[0])));
        status = paused ? Status.PAUSED : tag.getBooleanOr("finished", false) && !running ? Status.FINISHED
                : running ? Status.LOADING : Status.IDLE;
        problem = null;
        skipped.clear();
        claims.clear();
        lastSeen.clear();
        rest.clear();
        crew.clear();
        if (active()) {
            for (var id : tag.getListOrEmpty("crew")) crew.add(io.github.genichimaruo.singulo.compat.NbtCompat.loadUUID(id));
            for (var id : tag.getListOrEmpty("resting")) rest.put(io.github.genichimaruo.singulo.compat.NbtCompat.loadUUID(id), 0L);
        }
        // ワールド側に残ったチケットは、読み込み後の restoreTickets で受け取る。
        held = LongSets.EMPTY_SET;
    }
}
