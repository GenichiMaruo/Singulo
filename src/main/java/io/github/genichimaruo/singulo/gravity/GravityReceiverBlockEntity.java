package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.energy.LongEnergyStorage;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * パネル受電器。受けた電力を、接しているパネルから面でつながったパネルすべてへ配る。配る相手は
 * 重力パネル（低重力・高重力・無重力）、設計図から作ったレイリー散乱パネル、人工空パネル（面で接していれば種類をまたいで伝う）。
 * 低重力・高重力は1枚あたり毎tick {@link #perPanel()}、レイリー散乱パネルと人工空パネルは {@link #RAYLEIGH_COST}、
 * 無重力ブロックは集まりの無重力の高さで決まる（{@link ZeroGravity#costPerBlock}。コントロールボックスで変える）。
 * <p>
 * 受電器は電力をためない: 集まり全体の1 tick 分のうち、まだ届いていない分だけを受け取り、次に配るときに使い切る（余りは捨てる）。
 * 電力が届き続けている間だけパネルが働き、止まればすぐ止まる（コントロールボックスを壊して安くなっても、ためた分で働き続けない）。
 * 同じパネルの集まりに受電器が何台つながっていてもよい（受電器どうしの電力は合わせて使う）。衝撃発電パネルは発電した電力をためておき、
 * パネルごとに、パネルを伝った最短経路でいちばん近い衝撃発電パネルが払う。どこからも払えないパネルは止まる。
 * <p>
 * 集まりの形と各パネルの最寄りの受電器は、まとめ役が {@link #scanInterval} tick ごとに調べ直す。
 * 接続やチャンクの状態が変われば、関係する受電器が次の tick に再判定する。どの受電器も自分の受け持ちを払えるふつうの tick は、受電器の数だけの計算で済み、
 * パネルには触らない。電力が足りなくなったときや形が変わったときだけパネルを1枚ずつ見直し、状態が変わるパネルだけを書き換える。
 */
public class GravityReceiverBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity {
    /** 毎tick必要な電力の既定値（設定 gravityPanelPower）。 */
    public static final int DEFAULT_PER_PANEL = 40;
    /** レイリー散乱パネル・人工空パネル1枚の電力（FE/t）。 */
    public static final int RAYLEIGH_COST = 20;
    /** 形を調べ直す間隔の最短（tick）。集まりが大きいほど延ばす（{@link #scanInterval}）。 */
    public static final int SCAN_INTERVAL = 20;
    /** 1つの集まりで数えるパネルの上限（どれだけ大きくても、ここまで）。 */
    public static final int MAX_PANELS = 1 << 20;
    /** 距離を比べる受電器の上限（それより多いときは、位置の小さい順にこの数まで）。 */
    public static final int MAX_RECEIVERS = 64;
    /** パネルの状態を変えるときの印（隣の見た目の更新はいらない）。 */
    private static final int SET_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Direction[] DIRECTIONS = Direction.values();

    public static int perPanel() {
        return io.github.genichimaruo.singulo.generated.ServerConfig.SPEC.isLoaded()
                ? io.github.genichimaruo.singulo.generated.ServerConfig.GRAVITY_PANEL_POWER.get() : DEFAULT_PER_PANEL;
    }

    /** 形の調べ直しの間隔: 2,048 枚ごとに 1 tick 延ばす（最長 10 秒）。 */
    public static int scanInterval(int panels) {
        return Math.min(200, SCAN_INTERVAL + panels / 2048);
    }

    // ---- まとめ役だけが使う
    /** 近い順のパネルの位置。 */
    private long[] order = new long[0];
    /** パネルごとの、いちばん近い受電器（receivers の番号）。 */
    private int[] nearest = new int[0];
    /** パネルごとの、毎tickの電力。 */
    private long[] cost = new long[0];
    /** 受電器ごとの、いちばん近いパネルの電力の合計（ふつうの tick に払う分）。 */
    private long[] share = new long[0];
    /** Stable panel counts per owner; the normal tick never traverses the panels. */
    private int[] shareCount = new int[0];
    /** パネルごとの、いま働かせているか。 */
    private BitSet on = new BitSet();
    /** 前の tick に、すべてのパネルを働かせられたか（ふつうの tick の近道を使えるか）。 */
    private boolean allOn;
    private boolean hasFreePanels;
    /** 集まりの無重力の高さ（コントロールボックスがなければ {@link ZeroGravity#DEFAULT_HEIGHT}）。 */
    private int zeroHeight = ZeroGravity.DEFAULT_HEIGHT;

    // ---- どの受電器も持つ
    /** 同じ集まりの受電器（自分を含む、位置の小さい順）。 */
    private List<BlockPos> receivers = List.of();
    private boolean leader = true;
    /** 集まりのパネルの数。 */
    private int groupPanels;
    /** 集まり全体の毎tickの電力。 */
    private long groupDemand;
    /** 集まり全体で働いているパネルの数（まとめ役が書く）。 */
    private int active;
    /** この受電器が電力を払っているパネルの数（まとめ役が書く）。 */
    private int supplying;
    private long supplyingDemand;
    protected long stored;
    private long nextScan;
    private LongSet watchedChunks = LongSet.of();
    private boolean completeDiscovery;

    private final io.github.genichimaruo.singulo.energy.LongEnergyHandler energy = new ReceiverEnergy();
    private final class ReceiverEnergy extends net.neoforged.neoforge.transfer.transaction.SnapshotJournal<Long>
            implements io.github.genichimaruo.singulo.energy.LongEnergyHandler {
        protected Long createSnapshot() { return stored; }
        protected void revertToSnapshot(Long previous) { stored = previous; }
        protected void onRootCommit(Long previous) { if (stored != previous) setChanged(); }
        public long insertLong(long amount, net.neoforged.neoforge.transfer.transaction.TransactionContext tx) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy insertion");
            if (!canReceive()) return 0;
            long room = buffered() ? capacity() - stored : groupDemand - groupInbox();
            long take = Math.max(0, Math.min(amount, room));
            if (take > 0) { updateSnapshots(tx); stored += take; }
            return take;
        }
        public long extractLong(long amount, net.neoforged.neoforge.transfer.transaction.TransactionContext tx) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy extraction");
            return 0;
        }
        public long getAmountAsLong() { return stored; }
        public long getCapacityAsLong() { return capacity(); }
        public boolean canExtract() { return false; }
        public boolean canReceive() { return !isRemoved(); }
    };

    public GravityReceiverBlockEntity(BlockPos pos, BlockState state) {
        this(SinguloBlockEntities.GRAVITY_RECEIVER.get(), pos, state);
    }

    protected GravityReceiverBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public io.github.genichimaruo.singulo.energy.LongEnergyHandler energy() {
        return energy;
    }

    /** 電力をためておくか（受電器はためない。衝撃発電パネルは発電した分をためる）。 */
    protected boolean buffered() {
        return false;
    }

    /** 受け取れる量の上限: 受電器は集まり全体の1 tick 分（パネルがなくても1枚分）。 */
    protected long capacity() {
        return Math.max(perPanel(), groupDemand);
    }

    /** 同じ集まりのためない受電器に、いま届いている電力の合計（次に配るときに使う分）。 */
    private long groupInbox() {
        if (level == null || receivers.isEmpty()) {
            return stored;
        }
        long sum = 0;
        for (BlockPos r : receivers) {
            if (LoadedChunks.blockEntity(level, r) instanceof GravityReceiverBlockEntity other && !other.buffered()) {
                sum = ZeroGravity.saturatedAdd(sum, other.stored);
            }
        }
        return receivers.contains(worldPosition) ? sum : ZeroGravity.saturatedAdd(sum, stored);
    }

    /** たまっている電力。 */
    public long stored() {
        return stored;
    }

    /** つながっているパネルの数（集まり全体）。 */
    public int panels() {
        return groupPanels;
    }

    /** 集まり全体が毎tick使う電力。 */
    public long demand() {
        return groupDemand;
    }

    /** 直前の tick に働いたパネルの数（集まり全体）。 */
    public int activePanels() {
        return active;
    }

    /** 直前の tick に、この受電器が電力を払ったパネルの数。 */
    public int supplyingPanels() {
        return supplying;
    }

    public long supplyingDemand() {
        return supplyingDemand;
    }

    public boolean leader() {
        return leader;
    }

    /** 次の tick に形を調べ直す（パネルやコントロールボックスが変わったとき）。 */
    public void requestScan() {
        nextScan = 0;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GravityReceiverBlockEntity be) {
        if (level.getGameTime() >= be.nextScan) {
            if (!be.scan(level)) return;
            be.nextScan = level.getGameTime() + scanInterval(be.groupPanels);
        }
        if (be.leader) {
            be.distribute(level);
        }
        be.afterDistribute(level);
        boolean lit = be.supplying > 0;
        AbstractMachineBlock.updateLit(be, lit, Block.UPDATE_CLIENTS);
    }

    /** 配ったあと（衝撃発電パネルは、余った電力をケーブルへ送る）。 */
    protected void afterDistribute(Level level) {}

    /** 配る相手か（重力パネル、人工空パネルと、作ったレイリー散乱パネル。研究所の天井のものは研究所の電力で点く）。 */
    static boolean isPanel(BlockState s) {
        return s.getBlock() instanceof GravityPanelBlock || isSkyPanel(s);
    }

    /** ケーブルをたどれるのは人工空・ケーブル・受電器からだけ。受電器の発見は別に行う。 */
    static boolean canTraverse(BlockState from, BlockState next) {
        if (next.getBlock() instanceof SkyPanelCableBlock) return SkyPanelCableBlock.carriesPower(from);
        if (from.getBlock() instanceof SkyPanelCableBlock) return next.getBlock() instanceof ArtificialSkyPanelBlock;
        return isPanel(next);
    }

    private static boolean isSkyPanel(BlockState s) {
        return s.getBlock() instanceof ArtificialSkyPanelBlock || s.getBlock() instanceof RayleighPanelBlock r && !r.lab();
    }

    /**
     * パネルの集まりを調べ直す。すべての受電器から同時に広げる幅優先探索1回で、集まり・つながっている受電器・
     * パネルごとのいちばん近い受電器・近い順の並びがわかる。無重力の高さは、無重力ブロックに付いたコントロールボックスの高さ（いちばん高いもの）。
     */
    boolean scan(Level level) {
        if (!LoadedChunks.at(level, worldPosition)) return false;
        // 1回目: 自分から広げて、集まりにつながっている受電器を見つける
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        List<BlockPos> found = new ArrayList<>();
        LongOpenHashSet foundReceivers = new LongOpenHashSet();
        foundReceivers.add(worldPosition.asLong());
        found.add(worldPosition);
        LongOpenHashSet chunks = new LongOpenHashSet();
        chunks.add(ChunkPos.pack(worldPosition));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        int panelCount = 0;
        enqueue(level, worldPosition, getBlockState(), seen, queue, n);
        while (!queue.isEmpty()) {
            p.set(queue.dequeueLong());
            chunks.add(ChunkPos.pack(p));
            BlockState state = level.getBlockState(p);
            if (isPanel(state)) panelCount++;
            for (Direction d : DIRECTIONS) {
                n.setWithOffset(p, d);
                if (!foundReceivers.contains(n.asLong()) && LoadedChunks.blockEntity(level, n) instanceof GravityReceiverBlockEntity receiver) {
                    foundReceivers.add(n.asLong());
                    found.add(receiver.getBlockPos());
                    // 2回目は受電器の全方向へ給電する。別の面に延びた枝の受電器も同じ集まりに入れる。
                    if (found.size() <= MAX_RECEIVERS && seen.size() < MAX_PANELS) {
                        enqueue(level, receiver.getBlockPos(), receiver.getBlockState(), seen, queue, n);
                    }
                }
            }
            if (seen.size() < MAX_PANELS) {
                enqueue(level, p, state, seen, queue, n);
            }
        }
        found.sort((a, b) -> Long.compare(a.asLong(), b.asLong()));
        completeDiscovery = seen.size() < MAX_PANELS && found.size() <= MAX_RECEIVERS;
        if (found.size() > MAX_RECEIVERS) {
            List<BlockPos> cut = new ArrayList<>(found.subList(0, MAX_RECEIVERS));
            if (!cut.contains(worldPosition)) {
                cut.set(MAX_RECEIVERS - 1, worldPosition);       // 自分は必ず入れる（まとめ役かどうかの判断のため）
                cut.sort((a, b) -> Long.compare(a.asLong(), b.asLong()));
            }
            found = cut;
        }
        receivers = List.copyOf(found);
        boolean wasLeader = leader;
        leader = found.get(0).equals(worldPosition);
        if (!leader) {
            groupPanels = panelCount;
            // まとめ役が配る。自分が働かせていたパネルの面倒はまとめ役が見る
            if (wasLeader && !on.isEmpty()) stopDetached(level, order, on, seen);
            watch(level, chunks);
            order = new long[0];
            nearest = new int[0];
            cost = new long[0];
            share = new long[0];
            shareCount = new int[0];
            on = new BitSet();
            allOn = false;
            return true;
        }
        // 2回目: すべての受電器から同時に広げる（先に届いた受電器が、そのパネルのいちばん近い受電器）
        seen.clear();
        LongArrayFIFOQueue wave = new LongArrayFIFOQueue();
        LongArrayList sorted = new LongArrayList();
        it.unimi.dsi.fastutil.ints.IntArrayList owner = new it.unimi.dsi.fastutil.ints.IntArrayList();
        it.unimi.dsi.fastutil.ints.IntArrayList waveOwner = new it.unimi.dsi.fastutil.ints.IntArrayList();
        for (int r = 0; r < found.size(); r++) {
            int before = wave.size();
            BlockPos receiver = found.get(r);
            enqueue(level, receiver, level.getBlockState(receiver), seen, wave, n);
            for (int k = before; k < wave.size(); k++) {
                waveOwner.add(r);
            }
        }
        int head = 0;
        int height = 0;
        boolean anyZero = false;
        while (!wave.isEmpty() && head < MAX_PANELS) {
            long packed = wave.dequeueLong();
            int r = waveOwner.getInt(head++);
            p.set(packed);
            chunks.add(ChunkPos.pack(p));
            BlockState s = level.getBlockState(p);
            // ケーブルも距離とチャンク監視に含める。消費電力・表示枚数・点灯処理はパネルだけ。
            if (isPanel(s)) {
                sorted.add(packed);
                owner.add(r);
            }
            if (s.getBlock() instanceof GravityPanelBlock g && g.kind() == GravityPanelBlock.Kind.ZERO) {
                anyZero = true;
                for (Direction d : DIRECTIONS) {
                    n.setWithOffset(p, d);
                    if (LoadedChunks.blockEntity(level, n) instanceof ZeroGravityControllerBlockEntity c) {
                        height = Math.max(height, c.height());
                    }
                }
            }
            int before = wave.size();
            enqueue(level, p, s, seen, wave, n);
            for (int k = before; k < wave.size(); k++) {
                waveOwner.add(r);
            }
        }
        int count = sorted.size();
        if (wasLeader && !on.isEmpty()) {
            // A capped wave can have queued panels outside the accepted order.
            if (!wave.isEmpty()) {
                seen.clear();
                for (long panel : sorted) seen.add(panel);
            }
            stopDetached(level, order, on, seen);
        }
        // 切り離した面の消灯による隣接更新で、残るはずの面も撤去され得る。
        // その場合は古い順序と点灯記録を保ち、電力を引く前に次の tick の再探索へ回す。
        BitSet moved = new BitSet(count);
        for (int i = 0; i < count; i++) {
            p.set(sorted.getLong(i));
            BlockState actual = LoadedChunks.state(level, p);
            if (actual == null || !isPanel(actual)) {
                completeDiscovery = false;
                requestScan();
                return false;
            }
            moved.set(i, actual.getBlock() instanceof GravityPanelBlock
                    ? actual.getValue(GravityPanelBlock.POWERED) : actual.getValue(RayleighPanelBlock.LIT));
        }
        int newHeight = height > 0 ? height : ZeroGravity.DEFAULT_HEIGHT;
        boolean heightChanged = newHeight != zeroHeight;
        zeroHeight = newHeight;
        order = sorted.toLongArray();
        nearest = owner.toIntArray();
        cost = new long[count];
        share = new long[found.size()];
        shareCount = new int[found.size()];
        long zeroCost = ZeroGravity.costPerBlock(zeroHeight);
        int normalCost = perPanel();
        hasFreePanels = false;
        long demand = 0;
        for (int i = 0; i < count; i++) {
            p.set(order[i]);
            BlockState s = level.getBlockState(p);
            long c = s.getBlock() instanceof GravityPanelBlock g ? (g.kind() == GravityPanelBlock.Kind.ZERO ? zeroCost : normalCost)
                    : RAYLEIGH_COST;
            cost[i] = c;
            if (c == 0) hasFreePanels = true;
            share[nearest[i]] = ZeroGravity.saturatedAdd(share[nearest[i]], c);
            shareCount[nearest[i]]++;
            demand = ZeroGravity.saturatedAdd(demand, c);
        }
        groupDemand = demand;
        groupPanels = count;
        on = moved;
        allOn = false;                                            // 形が変わったので、次の tick はパネルを見直す
        if (heightChanged || anyZero) {
            // 働いている無重力ブロックの高さを、無重力の場所の一覧に入れ直す
            for (int i = on.nextSetBit(0); i >= 0; i = on.nextSetBit(i + 1)) {
                p.set(order[i]);
                if (level.getBlockState(p).getBlock() instanceof GravityPanelBlock g && g.kind() == GravityPanelBlock.Kind.ZERO) {
                    ZeroGravity.put(level, p, zeroHeight);
                }
            }
        }
        watch(level, chunks);
        if (completeDiscovery && count < MAX_PANELS) {
            // One tick of grace lets the elected receiver finish its next periodic scan
            // regardless of ticker order. An explicit topology change always wins.
            long deadline = level.getGameTime() + scanInterval(count) + 1;
            for (BlockPos pos : receivers) {
                if (LoadedChunks.blockEntity(level, pos) instanceof GravityReceiverBlockEntity other
                        && !other.leader && other.nextScan > 0 && other.completeDiscovery && receivers.equals(other.receivers)) {
                    other.receivers = receivers;
                    other.nextScan = deadline;
                }
            }
        }
        return true;
    }

    private void watch(Level level, LongSet chunks) {
        PanelTopology.watch(level, this, watchedChunks, chunks);
        watchedChunks = chunks;
    }

    private static void stopDetached(Level level, long[] oldOrder, BitSet oldOn, LongSet retained) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LongOpenHashSet changedChunks = new LongOpenHashSet();
        for (int i = oldOn.nextSetBit(0); i >= 0; i = oldOn.nextSetBit(i + 1)) {
            if (retained.contains(oldOrder[i])) continue;
            pos.set(oldOrder[i]);
            if (setPowered(level, pos, false, 0) && changedChunks.add(ChunkPos.pack(pos))) {
                // A receiver in a newly split component might already have ticked.
                PanelTopology.changed(level, pos);
            }
        }
    }

    private static void enqueue(Level level, BlockPos from, BlockState state, LongOpenHashSet seen,
                                LongArrayFIFOQueue queue, BlockPos.MutableBlockPos n) {
        for (Direction d : DIRECTIONS) {
            n.setWithOffset(from, d);
            long key = n.asLong();
            if (seen.contains(key)) continue;
            BlockState next = LoadedChunks.state(level, n);
            if (next != null && canTraverse(state, next)) {
                seen.add(key);
                queue.enqueue(key);
            }
        }
        ArtificialSkyPanelBlock.enqueueCorners(level, from, state, seen, queue);
    }

    /**
     * パネルごとに、いちばん近い受電器から払える分だけ払って働かせる。近い受電器だけで払えなければ、ためない受電器どうしは
     * 届いた電力を合わせて払う（近い順に使い、いちばん多く払った受電器が払ったことにする）。衝撃発電パネルは自分のためた分だけで払う。
     * 配り終えたら、ためない受電器の電力は0にする（余りは捨てる）。
     */
    private void distribute(Level level) {
        int rc = receivers.size();
        GravityReceiverBlockEntity[] group = new GravityReceiverBlockEntity[rc];
        long[] budget = new long[rc];
        boolean[] pooled = new boolean[rc];
        long pool = 0;
        boolean anyEnergy = false;
        for (int r = 0; r < rc; r++) {
            BlockPos pos = receivers.get(r);
            if (LoadedChunks.blockEntity(level, pos) instanceof GravityReceiverBlockEntity other && !other.isRemoved()) {
                group[r] = other;
                budget[r] = other.stored;
                if (budget[r] > 0) anyEnergy = true;
                if (!other.buffered()) {
                    pooled[r] = true;
                    pool = ZeroGravity.saturatedAdd(pool, other.stored);
                }
            } else {
                budget[r] = -1; // An unloaded receiver cannot even power a zero-cost panel.
            }
        }
        int count = order.length;
        int[] supplied = new int[rc];
        long[] paid = new long[rc];
        // ふつうの tick: どの受電器も自分の受け持ちを払えるなら、パネルには触らない
        boolean easy = allOn && share.length == rc;
        for (int r = 0; easy && r < rc; r++) {
            easy = shareCount[r] == 0 || group[r] != null && budget[r] >= share[r];
        }
        if (!anyEnergy && !hasFreePanels) {
            if (!on.isEmpty()) {
                BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
                for (int i = on.nextSetBit(0); i >= 0; i = on.nextSetBit(i + 1)) {
                    setPowered(level, pos.set(order[i]), false, zeroHeight);
                }
                on.clear();
            }
            allOn = count == 0;
        } else if (easy) {
            for (int r = 0; r < rc; r++) {
                budget[r] -= share[r];
                supplied[r] = shareCount[r];
                paid[r] = share[r];
            }
        } else {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            PanelPowerBudget funds = new PanelPowerBudget(budget, pooled, pool);
            int lit = 0;
            for (int i = 0; i < count; i++) {
                long c = cost[i];
                int payer = funds.pay(nearest[i], c);
                boolean want = payer >= 0;
                if (want) {
                    supplied[payer]++;
                    paid[payer] = ZeroGravity.saturatedAdd(paid[payer], c);
                    lit++;
                }
                if (want != on.get(i)) {
                    p.set(order[i]);
                    if (setPowered(level, p, want, zeroHeight)) {
                        on.set(i, want);
                    } else {
                        on.clear(i);
                    }
                }
            }
            allOn = lit == count && on.cardinality() == count;
        }
        int now = easy ? count : on.cardinality();
        for (int r = 0; r < rc; r++) {
            GravityReceiverBlockEntity other = group[r];
            if (other == null) {
                continue;
            }
            long left = pooled[r] ? 0 : budget[r];                 // ためない受電器は、使い残しを捨てる
            if (other.stored != left) {
                other.stored = left;
                other.setChanged();
            }
            other.supplying = supplied[r];
            other.supplyingDemand = paid[r];
            other.active = now;
            other.groupPanels = count;
            other.groupDemand = groupDemand;
        }
    }

    /** パネルを働かせる・止める。そこにパネルがあれば true。無重力ブロックは、無重力の場所の一覧も書き換える。 */
    private static boolean setPowered(Level level, BlockPos p, boolean on, int zeroHeight) {
        BlockState s = LoadedChunks.state(level, p);
        if (s == null) return false;
        if (s.getBlock() instanceof GravityPanelBlock g) {
            if (s.getValue(GravityPanelBlock.POWERED) != on) {
                level.setBlock(p, s.setValue(GravityPanelBlock.POWERED, on), SET_FLAGS);
            }
            if (g.kind() == GravityPanelBlock.Kind.ZERO) {
                if (on) {
                    ZeroGravity.put(level, p, zeroHeight);
                } else {
                    ZeroGravity.remove(level, p);
                }
            }
            return true;
        }
        if (isSkyPanel(s)) {
            if (s.getValue(RayleighPanelBlock.LIT) != on) {
                level.setBlock(p, s.setValue(RayleighPanelBlock.LIT, on), Block.UPDATE_ALL);
            }
            return true;
        }
        return false;
    }

    /** 壊されたら、働かせていたパネルを止める（ほかの受電器があれば、次の調べ直しでまとめ役が引き継ぐ）。 */
    public void onBroken(Level level) {
        if (!level.isClientSide()) {
            PanelTopology.changed(level, worldPosition);
            watch(level, LongSet.of());
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = on.nextSetBit(0); i >= 0; i = on.nextSetBit(i + 1)) {
            if (i < order.length) {
                setPowered(level, p.set(order[i]), false, 0);
            }
        }
        on.clear();
        allOn = false;
        // 同じ集まりのほかの受電器は、すぐに調べ直して引き継ぐ
        for (BlockPos r : receivers) {
            if (!r.equals(worldPosition) && LoadedChunks.blockEntity(level, r) instanceof GravityReceiverBlockEntity other) {
                other.requestScan();
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        if (level != null && !level.isClientSide()) onBroken(level);
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (level != null && !watchedChunks.isEmpty()) onBroken(level);
        super.setRemoved();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) PanelTopology.changed(level, worldPosition);
        requestScan();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (buffered()) {
            tag.putLong("energy", stored);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        stored = buffered() ? Math.max(0, tag.getLongOr("energy", 0L)) : 0;      // 受電器はためないので、前の分は持ち越さない
    }
}
