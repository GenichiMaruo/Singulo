package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenCustomHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;

/**
 * 作業指令台の画面に送る様子（NBT にまとめる）。注文できる物（在庫と、作れるか）、進行中の注文、つながり、
 * 使えるアンドロイド、最後の知らせ、計算の結果。
 */
public final class WorkConsoleView {
    /** 送る注文できる物の上限。 */
    static final int MAX_ENTRIES = 600;

    private WorkConsoleView() {}

    public static CompoundTag build(WorkConsoleBlockEntity c, ServerPlayer player, @Nullable CompoundTag plan) {
        return forPlayer(c, player, plan, common(c));
    }

    static CompoundTag common(WorkConsoleBlockEntity c) {
        HolderLookup.Provider reg = c.getLevel().registryAccess();
        CompoundTag t = new CompoundTag();
        // 手順モードで並べた手順
        net.minecraft.nbt.ListTag proc = new net.minecraft.nbt.ListTag();
        for (ProcedureStep s : c.procSteps()) {
            proc.add(s.save(reg));
        }
        t.put("proc", proc);
        // 注文できる物: レシピの完成品（作れる）と、在庫
        List<ItemCount> stock = c.available();
        List<ItemCount> entries = new ArrayList<>();
        var craftable = new java.util.HashSet<WorkPlanner.Key>();
        var availableCounts = new java.util.HashMap<WorkPlanner.Key, Long>();
        for (ItemCount item : stock) availableCounts.put(WorkPlanner.Key.of(item.item), item.count);
        for (RecipeRackBlockEntity.Entry e : c.recipes()) {
            var recipe = e.recipe();
            for (ItemStack out : recipe.processing() ? recipe.outputs() : List.of(recipe.output())) {
                var key = WorkPlanner.Key.of(out);
                if (craftable.add(key)) {
                    long count = WormholeOrders.pattern(out) ? WormholeOrders.inStock(c.getLevel(), stock, out, Long.MAX_VALUE)
                            : availableCounts.getOrDefault(key, 0L);
                    entries.add(new ItemCount(FluidSamples.key(out), count));
                }
            }
        }
        List<ItemCount> rest = new ArrayList<>();
        for (ItemCount s : stock) {
            if (s.count > 0 && !craftable.contains(WorkPlanner.Key.of(s.item))) {
                rest.add(s);
            }
        }
        rest.sort(Comparator.comparing((ItemCount s) -> s.item.getHoverName().getString()));
        entries.addAll(rest);
        ListTag es = new ListTag();
        for (int i = 0; i < Math.min(MAX_ENTRIES, entries.size()); i++) {
            ItemCount e = entries.get(i);
            CompoundTag et = e.save(reg);
            et.putBoolean("craft", i < craftable.size());
            es.add(et);
        }
        List<WorkOrder> orders = c.orders();
        if (!orders.isEmpty() && !es.isEmpty()) {
            var totals = es.size() > 1 ? makingTotals(orders) : null;
            for (int i = 0; i < es.size(); i++) {
                ItemStack item = entries.get(i).item;
                long making = totals == null ? making(c, item) : totals.getLong(item);
                if (making > 0) es.getCompoundOrEmpty(i).putLong("making", making);
            }
        }
        t.put("entries", es);
        // 進行中の注文
        ListTag os = new ListTag();
        for (WorkOrder o : orders) {
            CompoundTag ot = new CompoundTag();
            ot.putInt("id", o.id);
            ot.put("target", io.github.genichimaruo.singulo.compat.NbtCompat.save(o.target, reg));
            ot.putLong("count", o.count);
            ot.putInt("progress", o.progress());
            ot.putInt("status", o.status);
            ot.putInt("workers", o.workers.size());
            // 進み具合の詳しい様子: 工程ごとの回数と、受け持っているアンドロイドの今していること
            ListTag st = new ListTag();
            for (WorkOrder.StepState s : o.steps) {
                CompoundTag x = new CompoundTag();
                x.put("item", io.github.genichimaruo.singulo.compat.NbtCompat.save(s.recipe.output(), reg));
                x.putLong("done", s.done);
                x.putLong("total", s.total);
                x.putLong("doing", s.inProgress);
                x.putLong("parked", s.parked);
                x.putInt("eta", s.eta);
                st.add(x);
            }
            ot.put("steps", st);
            if (o.status == WorkOrder.WAIT_ITEMS) {
                // 足りない素材（画面で、何があといくつ足りないかを見せる）
                ListTag ms = new ListTag();
                for (ItemCount m : o.missing()) {
                    ms.add(m.save(reg));
                }
                ot.put("missing", ms);
            }
            ot.putLong("delivered", o.delivered);
            ot.putBoolean("to_stock", o.toStock);
            ListTag wt = new ListTag();
            for (java.util.UUID id : o.workers) {
                CompoundTag w = new CompoundTag();
                if (c.getLevel() instanceof net.minecraft.server.level.ServerLevel sl && sl.getEntity(id) instanceof RuinAndroid a && a.isAlive()) {
                    w.putString("name", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(a.nickname(), reg));
                    // ほかの注文の作業をしている（装置を待つあいだなど）なら、-2
                    w.putInt("activity", a.workOrder() == o.id ? a.activity() : c.order(a.workOrder()) != null ? -2 : RuinAndroid.ACT_NONE);
                    w.putInt("accent", a.accent());
                    w.putInt("stall", a.stall());
                } else {
                    w.putString("name", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(Component.translatable("gui.singulo.work_console.worker.away"), reg));
                    w.putInt("activity", -1);
                }
                wt.add(w);
            }
            ot.put("worker_list", wt);
            os.add(ot);
        }
        t.put("orders", os);
        // つながり
        ListTag ls = new ListTag();
        for (BlockPos p : c.links()) {
            CompoundTag lt = new CompoundTag();
            lt.putLong("pos", p.asLong());
            boolean ok = c.getLevel().isLoaded(p) && c.getLevel().getBlockEntity(p) instanceof WorkLinkedBlockEntity b
                    && c.getBlockPos().equals(b.console());
            lt.putInt("kind", ok ? ((WorkLinkedBlockEntity) c.getLevel().getBlockEntity(p)).linkKind().ordinal() : -1);
            ls.add(lt);
        }
        t.put("links", ls);
        // 納品先（指令台そのものと、つながっている納品口）
        ListTag ds = new ListTag();
        for (BlockPos p : c.deliveryTargets()) {
            CompoundTag dt = new CompoundTag();
            dt.putLong("pos", p.asLong());
            Component name;
            if (p.equals(c.getBlockPos())) {
                name = Component.translatable("gui.singulo.work_console.delivery.console");
            } else {
                DeliveryPortBlockEntity port = c.deliveryPort(p);
                name = port != null && !port.name().isEmpty() ? Component.literal(port.name())
                        : Component.translatable("gui.singulo.work_console.delivery.port", p.getX(), p.getY(), p.getZ());
            }
            dt.putString("name", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(name, reg));
            ds.add(dt);
        }
        t.put("deliveries", ds);
        // 登録した注文
        ListTag ss = new ListTag();
        List<ItemCount> inStock = c.standing().isEmpty() ? List.of() : c.stock();
        for (StandingOrder s : c.standing()) {
            CompoundTag st = new CompoundTag();
            st.putInt("id", s.id);
            st.put("item", io.github.genichimaruo.singulo.compat.NbtCompat.save(s.target, reg));
            st.putLong("count", s.count);
            st.putInt("trigger", s.trigger);
            st.putInt("state", s.state);
            st.putLong("stock", ItemCount.get(inStock, s.target));
            if (s.reason != null) {
                st.putString("reason", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(s.reason, reg));
            }
            ss.add(st);
        }
        t.put("standing", ss);
        t.putBoolean("powered", c.powered());
        if (c.message() != null) {
            t.putString("message", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(c.message(), reg));
        }
        return t;
    }

    static CompoundTag forPlayer(WorkConsoleBlockEntity c, ServerPlayer player, @Nullable CompoundTag plan, CompoundTag common) {
        HolderLookup.Provider reg = player.level().registryAccess();
        CompoundTag t = new CompoundTag();
        // 共通の部分は作ったあと変えない。見る人ごとに違うのは、いちばん上の項目だけ
        for (String key : common.keySet()) {
            t.put(key, common.get(key));
        }
        // 使えるアンドロイド
        ListTag as = new ListTag();
        for (RuinAndroid a : c.candidates(player)) {
            CompoundTag at = new CompoundTag();
            at.store("id", net.minecraft.core.UUIDUtil.CODEC, a.getUUID());
            at.putString("name", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(a.nickname(), reg));
            at.putBoolean("busy", c.busy(a));
            at.putInt("slots", a.isWorking() ? a.carryCapacity() : a.freeCarry());
            at.putInt("accent", a.accent());
            as.add(at);
        }
        t.put("androids", as);
        if (plan != null) {
            t.put("plan", plan);
        }
        return t;
    }

    /**
     * 進行中の注文で作っている、この物の数: 完成品として注文された数のうちまだ届けていない数と、途中の工程で作る（まだ作り終えていない）数。
     */
    public static long making(WorkConsoleBlockEntity c, ItemStack item) {
        long n = 0;
        for (WorkOrder o : c.orders()) {
            if (ItemStack.isSameItemSameComponents(o.target, item)) {
                n += Math.max(0, o.count - o.delivered);
                continue;
            }
            for (WorkOrder.StepState s : o.steps) {
                if (!s.finished() && ItemStack.isSameItemSameComponents(s.recipe.outputKey(), item)) {
                    n += (s.total - s.done) * s.recipe.outputCount();
                }
            }
        }
        return n;
    }

    private static Object2LongMap<ItemStack> makingTotals(List<WorkOrder> orders) {
        var totals = new Object2LongOpenCustomHashMap<ItemStack>(ItemStackLinkedSet.TYPE_AND_TAG);
        for (WorkOrder order : orders) {
            totals.addTo(order.target, Math.max(0, order.count - order.delivered));
            for (WorkOrder.StepState step : order.steps) {
                if (step.finished()) continue;
                ItemStack output = step.recipe.outputKey();
                // The order's undelivered total already includes its own final product.
                if (!ItemStack.isSameItemSameComponents(order.target, output)) {
                    totals.addTo(output, (step.total - step.done) * step.recipe.outputCount());
                }
            }
        }
        return totals;
    }

    /** 計算の結果（画面に出す）。 */
    public static CompoundTag plan(WorkConsoleBlockEntity c, WorkPlanner.Plan plan, HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        t.put("target", io.github.genichimaruo.singulo.compat.NbtCompat.save(plan.target, reg));
        t.putLong("count", plan.count);
        t.putBoolean("ok", plan.ok());
        t.putBoolean("loop", plan.loop);
        t.putBoolean("limited", plan.limited);
        long crafts = 0;
        var requirements = new java.util.LinkedHashSet<WorkCapacity>();
        for (WorkPlanner.Step s : plan.steps) {
            crafts += s.crafts();
            requirements.add(WorkCapacity.required(s.entry().recipe()));
        }
        if (requirements.isEmpty()) requirements.add(WorkCapacity.delivery(plan.target));
        ListTag required = new ListTag();
        for (WorkCapacity step : requirements) required.add(step.save());
        t.put("requirements", required);
        t.putInt("steps", plan.steps.size());
        t.putLong("crafts", crafts);
        List<ItemCount> stock = c.available();
        ListTag ms = new ListTag();
        for (ItemCount m : plan.materials()) {
            CompoundTag mt = m.save(reg);
            mt.putLong("have", ItemCount.get(stock, m.item) + ItemCount.get(plan.fromWorker, m.item));
            mt.putLong("missing", ItemCount.get(plan.missing, m.item));
            ms.add(mt);
        }
        t.put("materials", ms);
        // 作る物（中間の素材と完成品）: 作る数と、余り（使い切れずに素材置き場へ戻る数）
        List<ItemCount> made = new ArrayList<>();
        List<ItemCount> needed = new ArrayList<>();
        for (WorkPlanner.Step s : plan.steps) {
            ItemStack out = s.entry().recipe().outputKey();
            ItemCount.add(made, out, (long) s.entry().recipe().outputCount() * s.crafts());
            ItemCount.add(needed, out, s.needed());
        }
        ListTag cs = new ListTag();
        for (ItemCount m : made) {
            CompoundTag ct = m.save(reg);
            ct.putLong("surplus", Math.max(0, m.count - ItemCount.get(needed, m.item)));
            cs.add(ct);
        }
        t.put("crafted", cs);
        return t;
    }
}
