package io.github.genichimaruo.singulo.raid;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * 誘引ビーコンの防衛記録（0.26.0）。ビーコンに保存し、画面の「記録」の窓に出す。
 * <ul>
 *   <li>歴代: 最高到達波と、そのときの段階。防衛戦の回数</li>
 *   <li>今回（いちばん新しい防衛戦）: 波ごとに、守りの設備（砲台・ジャマー塔・対空塔）が1秒に使った電力の最大、部隊が壊した
 *       ブロックの方角（突破）とビーコンを叩いた方角（到達）を8方位で。設備・護衛・プレイヤーごとの撃破数</li>
 *   <li>直近 {@link #RUNS} 回の防衛戦のまとめ（段階・高脅威・到達した波・終わり方・電力の最大・撃破数）</li>
 * </ul>
 * 数は上限を決めて持つ（波は {@link #WAVES}、撃破した側は {@link #KILLERS}）。上限を超えた古い波は捨て、撃破数の少ない側から外す。
 */
public final class RaidLog {
    public static final int WAVES = 40, KILLERS = 16, RUNS = 8, SECTORS = 8;
    /** 終わり方。 */
    public static final int END_LOST = 0, END_RETREAT = 1, END_REMOVED = 2;
    /** 撃破した側の種類。 */
    public static final int K_DEVICE = 0, K_GUARD = 1, K_PLAYER = 2;

    public int bestWave, bestStage, runs;
    /** 今回の防衛戦（していなければ、いちばん新しい防衛戦）。 */
    public int runStage;
    public boolean runThreat, runStellar, running;
    public final List<Wave> waves = new ArrayList<>();
    public final List<Killer> killers = new ArrayList<>();
    public final List<Run> history = new ArrayList<>();
    private long runPeakFe;
    private int runKills;
    /** 今の1秒に使った電力（保存しない）。 */
    private long bucketSecond = Long.MIN_VALUE;
    private long bucketFe;

    public static final class Wave {
        public final int wave;
        public long peakFe;
        public final int[] breaches = new int[SECTORS], reaches = new int[SECTORS];

        Wave(int wave) {
            this.wave = wave;
        }
    }

    /** 撃破した側。key は種類ごとに一意（設備は位置、護衛とプレイヤーは UUID）。 */
    public static final class Killer {
        public final int kind;
        public final String key;
        public Component name;
        public int kills;

        Killer(int kind, String key, Component name) {
            this.kind = kind;
            this.key = key;
            this.name = name;
        }

        CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag kt = new CompoundTag();
            kt.putInt("kind", kind);
            kt.putString("key", key);
            kt.putString("name", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(name, registries));
            kt.putInt("kills", kills);
            return kt;
        }

        static Killer load(CompoundTag kt, HolderLookup.Provider registries) {
            Component name;
            try {
                name = io.github.genichimaruo.singulo.compat.JsonComponents.fromJson(kt.getStringOr("name", ""), registries);
            } catch (RuntimeException ex) {
                name = null;
            }
            Killer k = new Killer(kt.getIntOr("kind", 0), kt.getStringOr("key", ""), name == null ? Component.literal("?") : name);
            k.kills = Math.max(0, kt.getIntOr("kills", 0));
            return k;
        }
    }

    public record Run(int stage, boolean threat, int wave, int end, long peakFe, int kills, boolean stellar) {
        public Run(int stage, boolean threat, int wave, int end, long peakFe, int kills) {
            this(stage, threat, wave, end, peakFe, kills, false);
        }
    }

    // ------------------------------------------------------------------ 記録する

    public void beginRun(int stage, boolean threat) {
        beginRun(stage, threat, false);
    }

    public void beginRun(int stage, boolean threat, boolean stellar) {
        running = true;
        runStage = stage;
        runThreat = threat;
        runStellar = stellar;
        runs++;
        waves.clear();
        killers.clear();
        runPeakFe = 0;
        runKills = 0;
        bucketSecond = Long.MIN_VALUE;
        bucketFe = 0;
    }

    public void beginWave(int wave) {
        if (!running) return;
        waves.add(new Wave(wave));
        while (waves.size() > WAVES) waves.remove(0);
        if (wave > bestWave) {
            bestWave = wave;
            bestStage = runStage;
        }
    }

    @Nullable
    private Wave current() {
        return running && !waves.isEmpty() ? waves.get(waves.size() - 1) : null;
    }

    /** 守りの設備が電力を使った（1秒ごとに足して、波の最大と比べる）。 */
    public void spend(long gameTime, long fe) {
        Wave w = current();
        if (w == null || fe <= 0) return;
        long second = gameTime / 20;
        if (second != bucketSecond) {
            bucketSecond = second;
            bucketFe = 0;
        }
        bucketFe += fe;
        w.peakFe = Math.max(w.peakFe, bucketFe);
        runPeakFe = Math.max(runPeakFe, bucketFe);
    }

    /** 部隊がブロックを壊した（突破）。 */
    public void breach(BlockPos beacon, Vec3 at) {
        Wave w = current();
        if (w != null) w.breaches[sector(beacon, at)]++;
    }

    /** 部隊がビーコンを叩いた（到達）。 */
    public void reach(BlockPos beacon, Vec3 at) {
        Wave w = current();
        if (w != null) w.reaches[sector(beacon, at)]++;
    }

    public void kill(int kind, String key, Component name) {
        if (!running) return;
        if (runKills < Integer.MAX_VALUE) runKills++;
        for (Killer k : killers) {
            if (k.kind == kind && k.key.equals(key)) {
                k.kills++;
                k.name = name;
                return;
            }
        }
        if (killers.size() >= KILLERS) {
            Killer least = killers.stream().min(java.util.Comparator.comparingInt(k -> k.kills)).orElseThrow();
            if (least.kills > 1) return;              // 1体しか倒していない側だけを入れ替える
            killers.remove(least);
        }
        Killer k = new Killer(kind, key, name);
        k.kills = 1;
        killers.add(k);
    }

    public void endRun(int wave, int end) {
        if (!running) return;
        running = false;
        history.add(new Run(runStage, runThreat, wave, end, runPeakFe, runKills, runStellar));
        while (history.size() > RUNS) history.remove(0);
    }

    /**
     * ビーコンから見た方角（0 = 北、時計回りに 45 度ずつ: 北・北東・東・南東・南・南西・西・北西）。真上なら北にする。
     */
    public static int sector(BlockPos beacon, Vec3 at) {
        double dx = at.x - (beacon.getX() + 0.5), dz = at.z - (beacon.getZ() + 0.5);
        if (dx * dx + dz * dz < 1e-6) return 0;
        double deg = Math.toDegrees(Math.atan2(dx, -dz));         // 北が 0、東が 90
        return Math.floorMod((int) Math.round(deg / 45.0), SECTORS);
    }

    /** いちばん多く突破・到達された方角（なければ -1）。 */
    public int hottestSector() {
        int[] sum = new int[SECTORS];
        for (Wave w : waves) for (int i = 0; i < SECTORS; i++) sum[i] += w.breaches[i] + w.reaches[i];
        int best = -1, most = 0;
        for (int i = 0; i < SECTORS; i++) if (sum[i] > most) {
            most = sum[i];
            best = i;
        }
        return best;
    }

    // ------------------------------------------------------------------ 保存

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag t = new CompoundTag();
        t.putInt("best_wave", bestWave);
        t.putInt("best_stage", bestStage);
        t.putInt("runs", runs);
        t.putInt("run_stage", runStage);
        t.putLong("run_peak", runPeakFe);
        t.putInt("run_kills", runKills);
        t.putBoolean("run_threat", runThreat);
        if (runStellar) t.putBoolean("run_stellar", true);
        t.putBoolean("running", running);
        ListTag ws = new ListTag();
        for (Wave w : waves) {
            CompoundTag wt = new CompoundTag();
            wt.putInt("wave", w.wave);
            wt.putLong("peak", w.peakFe);
            wt.putIntArray("breaches", w.breaches);
            wt.putIntArray("reaches", w.reaches);
            ws.add(wt);
        }
        t.put("waves", ws);
        ListTag ks = new ListTag();
        for (Killer k : killers) {
            ks.add(k.save(registries));
        }
        t.put("killers", ks);
        ListTag hs = new ListTag();
        for (Run r : history) {
            CompoundTag rt = new CompoundTag();
            rt.putInt("stage", r.stage);
            rt.putBoolean("threat", r.threat);
            if (r.stellar) rt.putBoolean("stellar", true);
            rt.putInt("wave", r.wave);
            rt.putInt("end", r.end);
            rt.putLong("peak", r.peakFe);
            rt.putInt("kills", r.kills);
            hs.add(rt);
        }
        t.put("history", hs);
        return t;
    }

    public void load(CompoundTag t, HolderLookup.Provider registries) {
        bestWave = Math.max(0, t.getIntOr("best_wave", 0));
        bestStage = t.getIntOr("best_stage", 0);
        runs = Math.max(0, t.getIntOr("runs", 0));
        runStage = t.getIntOr("run_stage", 0);
        runThreat = t.getBooleanOr("run_threat", false);
        runStellar = t.getBooleanOr("run_stellar", false);
        running = t.getBooleanOr("running", false);
        waves.clear();
        for (Tag tag : t.getListOrEmpty("waves")) {
            if (waves.size() >= WAVES) break;
            if (!(tag instanceof CompoundTag wt)) continue;
            Wave w = new Wave(wt.getIntOr("wave", 0));
            w.peakFe = Math.max(0, wt.getLongOr("peak", 0L));
            copy(wt.getIntArray("breaches").orElseGet(() -> new int[0]), w.breaches);
            copy(wt.getIntArray("reaches").orElseGet(() -> new int[0]), w.reaches);
            waves.add(w);
        }
        killers.clear();
        for (Tag tag : t.getListOrEmpty("killers")) {
            if (killers.size() >= KILLERS) break;
            if (tag instanceof CompoundTag kt) killers.add(Killer.load(kt, registries));
        }
        // Older saves only recorded the participants and waves still visible in the log.
        runPeakFe = Math.max(t.getLongOr("run_peak", 0L), waves.stream().mapToLong(w -> w.peakFe).max().orElse(0));
        long retainedKills = killers.stream().mapToLong(k -> k.kills).sum();
        runKills = (int) Math.min(Integer.MAX_VALUE, Math.max(t.getIntOr("run_kills", 0), retainedKills));
        history.clear();
        for (Tag tag : t.getListOrEmpty("history")) {
            if (history.size() >= RUNS) break;
            if (!(tag instanceof CompoundTag rt)) continue;
            history.add(new Run(rt.getIntOr("stage", 0), rt.getBooleanOr("threat", false), rt.getIntOr("wave", 0), rt.getIntOr("end", 0),
                    Math.max(0, rt.getLongOr("peak", 0L)), Math.max(0, rt.getIntOr("kills", 0)), rt.getBooleanOr("stellar", false)));
        }
    }

    private static void copy(int[] from, int[] to) {
        for (int i = 0; i < Math.min(from.length, to.length); i++) to[i] = Math.max(0, from[i]);
    }
}
