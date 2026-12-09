package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.data.SavedUuids;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * 1つの注文。工程（レシピと回数）と、最後に納品口へ届ける数、進み具合、割り当てたアンドロイド、予約した在庫を持つ。
 */
public final class WorkOrder {
    /** 状態（画面の表示）。 */
    public static final int RUNNING = 0, WAIT_ITEMS = 1, WAIT_CAPACITY = 2, WAIT_SPACE = 3;

    public final int id;
    public final ItemStack target;
    public final long count;
    @Nullable
    public final UUID orderer;
    public final List<StepState> steps = new ArrayList<>();
    public long delivered;
    public long deliverInProgress;
    /**
     * この注文が使ってよい物（予約）: 受け渡し場所ごとの物と数。注文したときにそこにあった物と、この注文が作って戻した物だけ。
     * あとから増えた物（ほかの人が入れた物・ほかの注文の物）は使わない。
     */
    public final List<Holding> held = new ArrayList<>();
    /** 割り当てたアンドロイド（印刷し直されたアンドロイドも、続きを受け持つと加わる）。 */
    public final Set<UUID> workers = new HashSet<>();
    public int status = RUNNING;
    /** 素材が足りず待っているとき、次に試す時刻。 */
    public long retryAt;
    /** あとから足した回数の素材で、まだ予約できていない物（在庫がそろうのを待つ）。 */
    public final List<ItemCount> pendingReserve = new ArrayList<>();
    /** 取りに行ったら足りなかった物と、足りなかった数（画面で「足りない素材」として見せる。取れたら消す。保存しない）。 */
    public final List<ItemCount> shortage = new ArrayList<>();

    /** 素材を待っている注文で、足りない物（まだ予約できていない物と、取りに行ったら足りなかった物）。 */
    public List<ItemCount> missing() {
        List<ItemCount> out = new ArrayList<>();
        for (ItemCount c : pendingReserve) {
            ItemCount.add(out, c.item, c.count);
        }
        for (ItemCount c : shortage) {
            ItemCount.add(out, c.item, c.count);
        }
        return out;
    }
    /** 納品先（作業指令台か、納品口）。 */
    @Nullable
    public BlockPos destination;
    /** Pins a placed addon endpoint; missing/replaced destinations must not fall back. */
    @Nullable public UUID deliveryEndpointId;
    /** New input reservation source only, not exclusive inventory/return isolation. */
    @Nullable public BlockPos materialSource;
    @Nullable public UUID materialEndpointId;
    @Nullable public UUID escrowRequest;
    /** 建て直しの注文（0.26.0）。工程も納品もなく、印を1つずつ置き直す。 */
    @Nullable public RebuildPlan rebuild;
    /** できた物を、納品先ではなく素材置き場へ入れる（登録した注文の「在庫を保つ」）。 */
    public boolean toStock;
    /** 画面から今すぐ出した注文: できたとき・止まったときに、注文した人へ知らせる（登録した注文の繰り返しでは知らせない）。 */
    public boolean notify;
    /** 素材を待ち始めた時刻（待っていなければ -1）と、待っていると知らせたか（保存しない）。 */
    public long waitingSince = -1;
    public boolean stallNotified;

    public WorkOrder(int id, ItemStack target, long count, @Nullable UUID orderer) {
        this.id = id;
        this.target = FluidSamples.key(target);
        this.count = count;
        this.orderer = orderer;
    }

    /** 受け渡し場所 point に予約した物。 */
    public static final class Holding {
        public final BlockPos point;
        @Nullable public final BlockPos store;
        public final ItemStack item;
        public long count;

        Holding(BlockPos point, @Nullable BlockPos store, ItemStack item, long count) {
            this.point = point.immutable();
            this.store = store == null ? null : store.immutable();
            this.item = item.copyWithCount(1);
            this.count = count;
        }
    }

    /** 予約を足す。 */
    public void hold(BlockPos point, ItemStack item, long count) {
        hold(point, null, item, count);
    }

    void hold(BlockPos point, @Nullable BlockPos store, ItemStack item, long count) {
        if (count <= 0 || item.isEmpty()) {
            return;
        }
        for (Holding h : held) {
            if (h.point.equals(point) && java.util.Objects.equals(h.store, store) && ItemStack.isSameItemSameComponents(h.item, item)) {
                h.count += count;
                return;
            }
        }
        held.add(new Holding(point, store, item, count));
    }

    /** 予約を使う（取り出した分）。 */
    public void release(BlockPos point, ItemStack item, long count) {
        consume(point, null, true, item, count);
    }

    long consume(BlockPos point, @Nullable BlockPos store, boolean anyStore, ItemStack item, long count) {
        long left = count;
        for (Holding h : held) {
            if (left == 0) break;
            if (h.point.equals(point) && (anyStore || java.util.Objects.equals(store, h.store))
                    && ItemStack.isSameItemSameComponents(h.item, item)) {
                long used = Math.min(h.count, left);
                h.count -= used;
                left -= used;
            }
        }
        held.removeIf(h -> h.count <= 0);
        return count - left;
    }

    /** 受け渡し場所 point に予約した、この物の数（point が null なら全部の場所の合計）。 */
    public long held(@Nullable BlockPos point, ItemStack item) {
        long n = 0;
        for (Holding h : held) {
            if ((point == null || h.point.equals(point)) && WormholeOrders.matches(item, h.item)) {
                n += h.count;
            }
        }
        return n;
    }

    /** 1つの工程の進み具合。 */
    public static final class StepState {
        public final RecipeData recipe;
        public final BlockPos location;
        public final Block block;
        /** 作る回数（確率で出る物が足りなかったときは、あとから増える）。 */
        public long total;
        public long done;
        public long inProgress;
        /**
         * 装置に素材を入れ終えて、加工を待っている回数（アンドロイドはほかの作業へ行った）と、まだ取り出していない主な物の数。
         * できたら、指令台が取り出しの作業を出す。
         */
        public long parked, parkedOut;
        ItemStack awaitingTool = ItemStack.EMPTY;
        /** 取り出しに行ってよい（できた・素材を使い切った・出口がいっぱい・燃料切れ・長く変化がない）。毎秒調べる。保存しない。 */
        public boolean collectReady;
        /** 加工の残り時間の見込み（tick。分からなければ -1）と、装置の様子が最後に変わった時刻・その様子。保存しない。 */
        public int eta = -1;
        long watchChanged;
        long watchSig = Long.MIN_VALUE;
        /** この工程の素材を作る、前の工程の番号。 */
        public final List<Integer> after = new ArrayList<>();

        StepState(RecipeData recipe, BlockPos location, Block block, long total) {
            this.recipe = recipe;
            this.location = location;
            this.block = block;
            this.total = total;
        }

        public long remaining() {
            return total - done - inProgress - parked;
        }

        public boolean finished() {
            return done >= total;
        }

        void releaseCrafts(long leased) {
            inProgress = Math.max(0, inProgress - leased);
        }

        /** 受け持ちを全部解き、実際に作った回数だけを実績にする。 */
        void finishCrafts(long leased, long completed) {
            releaseCrafts(leased);
            done += Math.max(0, Math.min(leased, completed));
        }

        /** 機械に投入済みの回数と、まだ取り出す必要がある個数を別々に記録する。 */
        void parkCrafts(long leased, long inserted, long outputsLeft) {
            releaseCrafts(leased);
            parked += inserted < 0 ? leased : Math.min(inserted, leased);
            parkedOut += Math.max(0, outputsLeft);
        }

        void collectCrafts(long crafts, long outputs) {
            long completed = Math.min(crafts, parked);
            parked -= completed;
            done += completed;
            parkedOut = parked > 0 ? Math.max(0, parkedOut - outputs) : 0;
        }
    }

    /** 計算した工程から注文を作る。 */
    public static WorkOrder create(int id, WorkPlanner.Plan plan, @Nullable UUID orderer) {
        WorkOrder o = new WorkOrder(id, plan.target, plan.count, orderer);
        for (WorkPlanner.Step s : plan.steps) {
            o.steps.add(new StepState(s.entry().recipe(), s.entry().location(),
                    s.entry().block() == null ? Blocks.AIR : s.entry().block(), s.crafts()));
        }
        o.link();
        return o;
    }

    private record Producers(ItemStack output, List<Integer> steps) {}

    /** 工程の前後関係（素材を作る工程が終わってから、その素材を使う工程を始める）。 */
    private void link() {
        var producers = new java.util.HashMap<WorkPlanner.Key, Producers>();
        for (int i = 0; i < steps.size(); i++) {
            StepState s = steps.get(i);
            s.after.clear();
            var dependencies = new java.util.BitSet();
            for (ItemCount in : s.recipe.inputs()) {
                if (in.alt == null) {
                    var matches = producers.get(WorkPlanner.Key.of(in.item));
                    if (matches != null) matches.steps().forEach(dependencies::set);
                } else {
                    for (var previous : producers.values()) {
                        if (in.matches(previous.output())) previous.steps().forEach(dependencies::set);
                    }
                }
            }
            dependencies.stream().forEach(s.after::add);
            var outputs = s.recipe.guaranteedExtras() ? s.recipe.outputs() : List.of(s.recipe.output());
            for (ItemStack product : outputs) {
                ItemStack output = FluidSamples.key(product);
                var key = WorkPlanner.Key.of(output);
                producers.computeIfAbsent(key, ignored -> new Producers(output, new ArrayList<>())).steps().add(i);
            }
        }
    }

    private int frontierSize = -1;
    private boolean denseDependencies;
    private boolean[] frontierFinished;
    private List<Integer> frontier;

    /**
     * 依存の多い注文では、取りかかれる工程の一覧を覚えておく（小さな注文や単純な注文は、毎回そのまま調べる）。
     * 工程が終わったかどうかは、この tick のうちに終わったものも含めて、毎回確かめる。
     */
    @Nullable
    public List<Integer> readySteps() {
        if (frontierSize != steps.size()) {
            frontierSize = steps.size();
            long edges = 0;
            for (StepState step : steps) {
                edges += step.after.size();
            }
            denseDependencies = steps.size() >= 32 && edges >= (long) steps.size() * 4;
            frontier = null;
        }
        if (!denseDependencies) {
            return null;
        }
        boolean changed = frontier == null;
        for (int i = 0; !changed && i < steps.size(); i++) {
            changed = frontierFinished[i] != steps.get(i).finished();
        }
        if (changed) {
            frontierFinished = new boolean[steps.size()];
            for (int i = 0; i < steps.size(); i++) {
                frontierFinished[i] = steps.get(i).finished();
            }
            var ready = new ArrayList<Integer>();
            for (int i = 0; i < steps.size(); i++) {
                if (!frontierFinished[i] && ready(steps.get(i))) {
                    ready.add(i);
                }
            }
            frontier = List.copyOf(ready);
        }
        return frontier;
    }

    public boolean ready(StepState s) {
        for (int j : s.after) {
            if (!steps.get(j).finished()) {
                return false;
            }
        }
        return true;
    }

    public boolean stepsFinished() {
        for (StepState s : steps) {
            if (!s.finished()) {
                return false;
            }
        }
        return true;
    }

    public boolean finished() {
        if (rebuild != null) return rebuild.finished();
        return stepsFinished() && delivered >= count;
    }

    /** 素材置き場に予約している物の数（ほかの注文の計算から引く）。 */
    public long outstanding(ItemStack item) {
        return held(null, item);
    }

    /** 進み具合（0〜1000）: 工程の回数と、届けた数で数える。 */
    public int progress() {
        long all = count, done = Math.min(delivered, count);
        for (StepState s : steps) {
            all += s.total;
            done += Math.min(s.done, s.total);
        }
        return all <= 0 ? 1000 : (int) (1000 * done / all);
    }

    // ------------------------------------------------------------------ 保存

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.put("target", io.github.genichimaruo.singulo.compat.NbtCompat.save(target, registries));
        t.putLong("count", count);
        if (orderer != null) {
            t.store("orderer", net.minecraft.core.UUIDUtil.CODEC, orderer);
        }
        ListTag list = new ListTag();
        for (StepState s : steps) {
            CompoundTag st = new CompoundTag();
            st.put("recipe", s.recipe.save(registries));
            st.put("location", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(s.location));
            st.putString("block", BuiltInRegistries.BLOCK.getKey(s.block).toString());
            st.putLong("total", s.total);
            st.putLong("done", s.done);
            if (!s.awaitingTool.isEmpty()) st.put("awaiting_tool", io.github.genichimaruo.singulo.compat.NbtCompat.save(s.awaitingTool, registries));
            if (s.parked > 0) {
                st.putLong("parked", s.parked);
                st.putLong("parked_out", s.parkedOut);
            }
            list.add(st);
        }
        t.put("steps", list);
        t.putLong("delivered", delivered);
        if (destination != null) {
            t.put("destination", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(destination));
        }
        if (deliveryEndpointId != null) t.store("delivery_endpoint_id", net.minecraft.core.UUIDUtil.CODEC, deliveryEndpointId);
        if (escrowRequest != null) t.store("escrow_request", net.minecraft.core.UUIDUtil.CODEC, escrowRequest);
        if (rebuild != null) t.put("rebuild", rebuild.save(registries));
        if (materialSource != null) {
            t.put("material_source", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(materialSource));
            if (materialEndpointId != null) t.store("material_endpoint_id", net.minecraft.core.UUIDUtil.CODEC, materialEndpointId);
        }
        t.putBoolean("to_stock", toStock);
        t.putBoolean("notify", notify);
        ListTag pr = new ListTag();
        for (ItemCount c : pendingReserve) {
            pr.add(c.save(registries));
        }
        t.put("pending_reserve", pr);
        ListTag hs = new ListTag();
        for (Holding h : held) {
            CompoundTag ht = new CompoundTag();
            ht.put("point", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(h.point));
            if (h.store != null) ht.put("store", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(h.store));
            ht.put("item", io.github.genichimaruo.singulo.compat.NbtCompat.save(h.item, registries));
            ht.putLong("count", h.count);
            hs.add(ht);
        }
        t.put("held", hs);
        ListTag ws = new ListTag();
        for (UUID w : workers) {
            ws.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(w));
        }
        t.put("workers", ws);
        return t;
    }

    @Nullable
    public static WorkOrder load(CompoundTag t, HolderLookup.Provider registries) {
        if (t.contains("escrow_request") && !t.read("escrow_request", net.minecraft.core.UUIDUtil.CODEC).isPresent()) return null;
        if ((t.contains("material_source") || t.contains("material_endpoint_id"))
                && (!t.read("material_endpoint_id", net.minecraft.core.UUIDUtil.CODEC).isPresent() || io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(t, "material_source").isEmpty())) return null;
        if (t.contains("delivery_endpoint_id") && (!t.read("delivery_endpoint_id", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                || io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(t, "destination").isEmpty())) return null;
        ItemStack target = io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(registries, t.getCompoundOrEmpty("target"));
        if (target.isEmpty()) {
            return null;
        }
        WorkOrder o = new WorkOrder(t.getIntOr("id", 0), target, t.getLongOr("count", 0L), t.read("orderer", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? t.read("orderer", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null);
        for (Tag tag : t.getListOrEmpty("steps")) {
            CompoundTag st = (CompoundTag) tag;
            RecipeData r = RecipeData.load(st.getCompoundOrEmpty("recipe"), registries);
            if (r == null) {
                return null;
            }
            Identifier bid = Identifier.tryParse(st.getStringOr("block", ""));
            StepState s = new StepState(r, io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(st, "location").orElse(BlockPos.ZERO),
                    bid == null ? Blocks.AIR : BuiltInRegistries.BLOCK.getValue(bid), st.getLongOr("total", 0L));
            s.done = st.getLongOr("done", 0L);
            s.awaitingTool = io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(registries, st.getCompoundOrEmpty("awaiting_tool"));
            s.parked = Math.max(0, st.getLongOr("parked", 0L));
            s.parkedOut = Math.max(0, st.getLongOr("parked_out", 0L));
            o.steps.add(s);
        }
        o.delivered = t.getLongOr("delivered", 0L);
        o.destination = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(t, "destination").orElse(null);
        o.deliveryEndpointId = t.read("delivery_endpoint_id", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? t.read("delivery_endpoint_id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
        o.escrowRequest = t.read("escrow_request", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? t.read("escrow_request", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
        if (t.getCompound("rebuild").isPresent()) {
            o.rebuild = RebuildPlan.load(t.getCompoundOrEmpty("rebuild"), registries);
            if (o.rebuild == null) return null;
        }
        o.materialSource = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(t, "material_source").orElse(null);
        // Invalid identity remains restricted/unavailable, never silently becomes shared.
        o.materialEndpointId = t.read("material_endpoint_id", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? t.read("material_endpoint_id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
        o.toStock = t.getBooleanOr("to_stock", false);
        o.notify = t.getBooleanOr("notify", false);
        for (Tag p : t.getListOrEmpty("pending_reserve")) {
            ItemCount c = ItemCount.load((CompoundTag) p, registries);
            if (c != null) {
                o.pendingReserve.add(c);
            }
        }
        for (Tag tag : t.getListOrEmpty("held")) {
            CompoundTag ht = (CompoundTag) tag;
            ItemStack item = io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(registries, ht.getCompoundOrEmpty("item"));
            io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(ht, "point").ifPresent(p -> o.hold(p, io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(ht, "store").orElse(null), item, ht.getLongOr("count", 0L)));
        }
        for (Tag w : t.getListOrEmpty("workers")) {
            UUID worker = io.github.genichimaruo.singulo.data.SavedUuids.read(w);
            if (worker != null) o.workers.add(worker);
        }
        o.link();
        return o;
    }

    static ListTag saveCounts(List<ItemCount> list, HolderLookup.Provider registries) {
        ListTag out = new ListTag();
        for (ItemCount c : list) {
            out.add(c.save(registries));
        }
        return out;
    }

    static void loadCounts(ListTag tags, List<ItemCount> out, HolderLookup.Provider registries) {
        for (Tag t : tags) {
            ItemCount c = ItemCount.load((CompoundTag) t, registries);
            if (c != null && !c.item.isEmpty()) {
                out.add(c);
            }
        }
    }
}
