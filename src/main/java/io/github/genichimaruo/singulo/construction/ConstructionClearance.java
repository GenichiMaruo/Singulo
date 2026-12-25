package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** 整地を選んだ時点で存在した障害物だけが対象。再開時に新たな撤去対象を追加しない。 */
final class ConstructionClearance {
    private final NavigableMap<BlockPos, BlockState> pending = new TreeMap<>(
            Comparator.<BlockPos>comparingInt(BlockPos::getY).reversed().thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
    private final Set<BlockPos> positions = Collections.unmodifiableSet(pending.keySet());
    private final ArrayDeque<BlockPos> shaft = new ArrayDeque<>();
    // 部品ごとの元の制御装置と、装置ごとの残数。既存の保存キー "tower" は加速器にも使う。
    private final Map<BlockPos, BlockPos> towers = new HashMap<>();
    private final Map<BlockPos, Integer> towerCounts = new LinkedHashMap<>();
    @Nullable private BlockPos excludedExample;
    private boolean enabled, excavating, salvage;
    private int excluded;

    boolean enabled() { return enabled; }
    boolean excavating() { return excavating; }
    int top() { return pending.isEmpty() ? Integer.MIN_VALUE : pending.firstKey().getY(); }
    int excluded() { return excluded; }
    @Nullable BlockPos excludedExample() { return excludedExample; }
    int size() { return pending.size(); }
    Set<BlockPos> positions() { return positions; }
    BlockState expected(BlockPos pos) { return pending.get(pos); }
    void remove(BlockPos pos) {
        pending.remove(pos);
        forgetTower(pos);
    }

    private void rememberTower(BlockPos pos, BlockPos controller) {
        var tower = controller.immutable();
        if (towers.putIfAbsent(pos.immutable(), tower) == null) towerCounts.merge(tower, 1, Integer::sum);
    }

    private void forgetTower(BlockPos pos) {
        var tower = towers.remove(pos);
        if (tower != null) towerCounts.computeIfPresent(tower, (key, count) -> count == 1 ? null : count - 1);
    }

    @Nullable
    BlockPos blockedTower(ServerLevel level) {
        for (var tower : towerCounts.keySet()) {
            if (!ConstructionRemoval.towerSafe(level, tower)) return tower;
        }
        return null;
    }

    boolean towerSafe(ServerLevel level, BlockPos target) {
        var tower = towers.get(target);
        return tower == null || ConstructionRemoval.towerSafe(level, tower);
    }

    void reset() {
        enabled = false;
        excavating = false;
        salvage = false;
        pending.clear();
        shaft.clear();
        towers.clear();
        towerCounts.clear();
        excludedExample = null;
        excluded = 0;
    }

    void select(ServerLevel level, ConstructionPlan plan, boolean excavate) {
        reset();
        enabled = true;
        excavating = excavate;
        collect(level, plan, excavate ? plan.excavationVolume() : plan.volume());
        if (excavate) {
            collect(level, plan, plan.shaftVolume());
            if (plan.needsApproach(level)) collect(level, plan, BlockPos.betweenClosed(plan.approach, plan.approach.above()));
            queueShaft(plan);
        }
    }

    /** 解体は整地と逆に、選択時に設計図と一致していた回収可能な部材に限定する。 */
    void selectSalvage(ServerLevel level, ConstructionPlan plan) {
        reset();
        enabled = salvage = true;
        plan.layout.forEach((p, wanted) -> {
            if (wanted.isAir() || level.isEmptyBlock(p)) return;
            var state = level.getBlockState(p);
            if (!plan.manual(p) && plan.matches(level, p)
                    && ConstructionRemoval.eligible(level, p, state, this::rememberTower)) pending.put(p, state);
            else if (excluded++ == 0) excludedExample = p;
        });
    }

    private void collect(ServerLevel level, ConstructionPlan plan, Iterable<BlockPos> volume) {
        for (var p : volume) {
            var state = level.getBlockState(p);
            if (state.isAir() || plan.part(p) != null && (plan.matches(level, p) || plan.partial(level, p))) continue;
            if (!plan.manual(p) && ConstructionRemoval.eligible(level, p, state, this::rememberTower)) pending.put(p.immutable(), state);
            else {
                if (excluded++ == 0) excludedExample = p.immutable();
            }
        }
    }

    /** 手前から頭・足の順で入口を開け、その後は直下から1マスずつ上へ。再読込時も承認済みの分だけ。 */
    private void queueShaft(ConstructionPlan plan) {
        for (var p : List.of(plan.approach.above(), plan.approach, plan.shaft.above(), plan.shaft)) {
            if (pending.containsKey(p)) shaft.addLast(p);
        }
        for (var p : BlockPos.betweenClosed(plan.shaft.above(2), plan.shaft.atY(plan.high.getY() + 2))) {
            if (pending.containsKey(p)) shaft.addLast(p.immutable());
        }
    }

    @Nullable
    BlockPos entrance() {
        while (!shaft.isEmpty() && !pending.containsKey(shaft.peek())) shaft.remove();
        return shaft.peek();
    }

    /** 柵の接続など隣の撤去で変わる形だけ追従する。別の建材や向きに変わっていれば触れない。 */
    private boolean unchanged(ServerLevel level, ConstructionPlan plan, BlockPos pos, BlockState saved, BlockState now) {
        // リングが1か所でも切れると全周の SEGMENT が変わる。管と磁石の入れ替えは許可しない。
        if (ConstructionRemoval.track(saved) && now.is(saved.getBlock())) {
            return !plan.manual(pos) && salvage == (plan.part(pos) != null && plan.matches(level, pos));
        }
        if (salvage) return plan.part(pos) != null && !plan.manual(pos) && plan.matches(level, pos)
                && (saved == now || RecordedStructure.ordinaryMaterial(saved) && RecordedStructure.matches(saved, now));
        return !plan.manual(pos) && (saved == now || RecordedStructure.ordinaryMaterial(saved)
                && RecordedStructure.matches(saved, now) && (plan.part(pos) == null || !plan.matches(level, pos)));
    }

    /** 周囲を塞がれたマスは作業員が予約できない。定期確認でも撤去対象を減らすだけにする。 */
    boolean discardChanged(ServerLevel level, ConstructionPlan plan) {
        return pending.entrySet().removeIf(entry -> {
            var pos = entry.getKey();
            var now = LoadedChunks.state(level, pos);
            if (now == null || unchanged(level, plan, pos, entry.getValue(), now)) return false;
            forgetTower(pos);
            return true;
        });
    }

    boolean refresh(ServerLevel level, ConstructionPlan plan, BlockPos pos) {
        var saved = pending.get(pos);
        // 未読み込みのマスは同期読み込みせず、予約だけを見送る。撤去対象からは外さない。
        if (saved == null) return false;
        var now = LoadedChunks.state(level, pos);
        if (now == null) return false;
        if (unchanged(level, plan, pos, saved, now)) {
            if (saved != now) pending.put(pos, now);
            return true;
        }
        remove(pos);
        return false;
    }

    void save(CompoundTag tag) {
        if (!enabled) return;
        tag.putBoolean("excavating", excavating);
        tag.putBoolean("salvage", salvage);
        tag.putInt("clearanceExcluded", excluded);
        if (excludedExample != null) tag.putLong("clearanceExample", excludedExample.asLong());
        var list = new ListTag();
        pending.forEach((pos, state) -> {
            var entry = new CompoundTag();
            entry.putLong("pos", pos.asLong());
            entry.put("state", NbtUtils.writeBlockState(state));
            var tower = towers.get(pos);
            if (tower != null) entry.putLong("tower", tower.asLong());
            list.add(entry);
        });
        tag.put("clearance", list);
    }

    void load(CompoundTag tag, HolderLookup.Provider registries, ConstructionPlan plan) {
        reset();
        if (!tag.contains("clearance")) return;
        enabled = true;
        excavating = tag.getBooleanOr("excavating", false);
        salvage = tag.getBooleanOr("salvage", false);
        var min = excavating ? plan.low : plan.low.offset(1, 0, 1);
        var max = excavating ? plan.high.above(2) : plan.high.offset(-1, 0, -1);
        var blocks = registries.lookupOrThrow(Registries.BLOCK);
        for (var item : tag.getListOrEmpty("clearance")) {
            var entry = (CompoundTag) item;
            var p = BlockPos.of(entry.getLongOr("pos", 0L));
            if (p.getY() < min.getY() || p.getY() > max.getY()) continue;
            boolean access = excavating && (p.atY(plan.shaft.getY()).equals(plan.shaft)
                    || p.equals(plan.approach) || p.equals(plan.approach.above()));
            if (!access && (p.getX() < min.getX() || p.getX() > max.getX() || p.getZ() < min.getZ() || p.getZ() > max.getZ())) continue;
            var original = entry.getCompoundOrEmpty("state");
            var state = NbtUtils.readBlockState(blocks, original);
            if (state.isAir() || !NbtUtils.writeBlockState(state).equals(original)) continue;
            pending.put(p, state);
            if (entry.contains("tower")) rememberTower(p, BlockPos.of(entry.getLongOr("tower", 0L)));
            // 旧セーブでも撤去対象に本体が残っていれば、仮設床で未形成になった塔を再確認する。
            else if (state.is(Blueprints.controllerBlock(Blueprints.Kind.COOLING_TOWER))
                    || state.is(Blueprints.controllerBlock(Blueprints.Kind.PARTICLE_ACCELERATOR))) rememberTower(p, p);
        }
        excluded = Math.clamp(tag.getIntOr("clearanceExcluded", 0), 0, 65536);
        if (excluded > 0 && tag.contains("clearanceExample")) {
            excludedExample = BlockPos.of(tag.getLongOr("clearanceExample", 0L));
        }
        if (excavating) queueShaft(plan);
    }
}
