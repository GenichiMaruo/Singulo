package io.github.genichimaruo.singulo.android.work;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 建て直しの注文（0.26.0）。誘引ビーコンの建て直しの印を、作業指令台が1つずつ作業にして、アンドロイドが元の場所と向きに置き直す。
 * <ul>
 *   <li>印ごとに、置く物（{@link Entry#item}）を注文したときに予約する。ビーコンの報酬の枠にある、取り返した物（中身ごとの物）を先に、
 *       なければ資材の受け渡し場所の同じブロックを使う</li>
 *   <li>1つの印が1つの作業（{@link WorkJob.Type#REBUILD}。{@link WorkJob#amount()} が印の番号）。置けたら済み、置けない（ほかの物が
 *       ある・権限がない・支えがない）ならとばす。とばした物は、アンドロイドが資材の受け渡し場所へ戻す</li>
 * </ul>
 */
public final class RebuildPlan {
    public static final int PENDING = 0, LEASED = 1, DONE = 2, SKIPPED = 3;
    /** 何度か置けなかった印はとばす（ほかの物が上に立ち続けるなど）。 */
    public static final int MAX_TRIES = 4;

    public final BlockPos beacon;
    public final List<Entry> entries = new ArrayList<>();

    public static final class Entry {
        public final BlockPos pos;
        public final BlockState state;
        /** 置く物（予約した物そのもの。中身ごとの物なら、その中身も）。空なら、物がなくてとばした印。 */
        public final ItemStack item;
        public int status;
        public int tries;

        public Entry(BlockPos pos, BlockState state, ItemStack item, int status) {
            this.pos = pos.immutable();
            this.state = state;
            this.item = item;
            this.status = status;
        }
    }

    public RebuildPlan(BlockPos beacon) {
        this.beacon = beacon.immutable();
    }

    public boolean finished() {
        return entries.stream().allMatch(e -> e.status == DONE || e.status == SKIPPED);
    }

    public long count(int status) {
        return entries.stream().filter(e -> e.status == status).count();
    }

    @Nullable
    public Entry entry(long index) {
        return index >= 0 && index < entries.size() ? entries.get((int) index) : null;
    }

    /** 次に置く印（from から近い順）。なければ -1。 */
    public int next(BlockPos from) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (e.status != PENDING) continue;
            double d = e.pos.distSqr(from);
            if (d < bestD) {
                best = i;
                bestD = d;
            }
        }
        return best;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag t = new CompoundTag();
        t.put("beacon", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(beacon));
        ListTag list = new ListTag();
        for (Entry e : entries) {
            CompoundTag et = new CompoundTag();
            et.putLong("pos", e.pos.asLong());
            et.put("state", NbtUtils.writeBlockState(e.state));
            if (!e.item.isEmpty()) et.put("item", io.github.genichimaruo.singulo.compat.NbtCompat.save(e.item, registries));
            // 渡した作業は保存しない（読み込み直すと作業の貸し出しも消える）: 待ちに戻す
            et.putInt("status", e.status == LEASED ? PENDING : e.status);
            et.putInt("tries", e.tries);
            list.add(et);
        }
        t.put("entries", list);
        return t;
    }

    @Nullable
    public static RebuildPlan load(CompoundTag t, HolderLookup.Provider registries) {
        var beacon = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(t, "beacon");
        if (beacon.isEmpty()) return null;
        RebuildPlan plan = new RebuildPlan(beacon.get());
        var blocks = registries.lookupOrThrow(Registries.BLOCK);
        for (Tag tag : t.getListOrEmpty("entries")) {
            if (!(tag instanceof CompoundTag et)) continue;
            BlockState state = NbtUtils.readBlockState(blocks, et.getCompoundOrEmpty("state"));
            if (state.isAir()) continue;
            ItemStack item = io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(registries, et.getCompoundOrEmpty("item"));
            int status = Math.max(PENDING, Math.min(SKIPPED, et.getIntOr("status", 0)));
            if (status == LEASED) status = PENDING;
            Entry e = new Entry(BlockPos.of(et.getLongOr("pos", 0L)), state, item, item.isEmpty() ? SKIPPED : status);
            e.tries = et.getIntOr("tries", 0);
            plan.entries.add(e);
        }
        return plan;
    }
}
