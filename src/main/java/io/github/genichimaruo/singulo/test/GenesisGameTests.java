package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity;
import io.github.genichimaruo.singulo.genesis.MassSynthesis;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.TimeFields;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 創世炉: 形・原初の種・投入の止め方・質量生成の電力。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class GenesisGameTests {
    private static final String LARGE = "large";
    private static final BlockPos CORE = new BlockPos(4, 1, 4);

    private GenesisGameTests() {}

    /** 核と、まわりの枠8・柱12を置く（missingPylon が true なら柱を1本欠く）。 */
    private static GenesisCoreBlockEntity build(GameTestHelper helper, boolean missingPylon) {
        helper.setBlock(CORE, SinguloBlocks.GENESIS_CORE.get());
        for (BlockPos p : GenesisCoreBlockEntity.FRAMES) {
            helper.setBlock(CORE.offset(p), SinguloBlocks.SIMPLE.get("genesis_frame").get());
        }
        for (int i = missingPylon ? 1 : 0; i < GenesisCoreBlockEntity.PYLONS.length; i++) {
            helper.setBlock(CORE.offset(GenesisCoreBlockEntity.PYLONS[i]), SinguloBlocks.SIMPLE.get("genesis_pylon").get());
        }
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,CORE);
    }

    @GameTest(template = LARGE)
    public static void kindlingOnlyConsumesTheOutstandingSeedCost(GameTestHelper h) {
        var core = build(h, false);
        var level = h.getLevel();
        var registries = level.registryAccess();
        var tag = core.saveCustomOnly(registries);
        tag.putInt("stage", GenesisCoreBlockEntity.KINDLING);
        tag.putDouble("charge", GenesisCoreBlockEntity.seedEnergy() - 1);
        tag.putLong("buffer", 100);
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, tag, registries);
        GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
        var saved = core.saveCustomOnly(registries);
        h.assertTrue(core.stage() == GenesisCoreBlockEntity.STABILIZING && saved.getLongOr("buffer", 0L) == 99,
                "種火に残り1 FEしか必要ないのに蓄えを使い切った");
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, saved, registries);
        GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
        h.assertTrue(core.stabilizationPaid() == 99 && core.energy().getEnergyStored() == 0,
                "種火の余りを再読込後の安定化に使えない");
        h.succeed();
    }

    @GameTest(template = LARGE, batch = "genesis_exact_charge")
    public static void kindlingKeepsOneFeStepsPastDoublePrecision(GameTestHelper h) {
        var core = build(h, false);
        var level = h.getLevel();
        var registries = level.registryAccess();
        var setting = io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_SEED_ENERGY;
        long previous = setting.get(), base = 1L << 53;
        try {
            setting.set(base + 3);
            var tag = core.saveCustomOnly(registries);
            tag.putInt("stage", GenesisCoreBlockEntity.KINDLING);
            tag.putDouble("charge", base);
            for (int step = 1; step <= 3; step++) {
                tag.putLong("buffer", 1);
                io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, tag, registries);
                GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
                tag = core.saveCustomOnly(registries);
                h.assertTrue(core.stage() == (step < 3 ? GenesisCoreBlockEntity.KINDLING : GenesisCoreBlockEntity.STABILIZING)
                        && tag.getLongOr("buffer", 0L) == 0, "大きな種火の進捗から1 FEが消えた " + step);
            }
        } finally {
            setting.set(previous);
        }
        h.succeed();
    }

    @GameTest(template = LARGE)
    public static void synthesisPaysOnlyForTheNextItemAndKeepsTheRest(GameTestHelper h) {
        var core = build(h, false);
        var level = h.getLevel();
        var registries = level.registryAccess();
        var sample = new ItemStack(Items.DIRT);
        double cost = MassSynthesis.cost(MassSynthesis.INSTANCE.entry(sample));
        var tag = core.saveCustomOnly(registries);
        tag.putInt("stage", GenesisCoreBlockEntity.COMPLETE);
        tag.put("template", io.github.genichimaruo.singulo.compat.NbtCompat.save(sample, registries));
        tag.putDouble("synth", cost - 1);
        tag.putLong("buffer", 100);
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, tag, registries);
        GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
        h.assertTrue(core.output().is(Items.DIRT) && core.output().getCount() == 1, "必要な電力に達しても1個できない");
        core.clearTemplate();
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, core.saveCustomOnly(registries), registries);
        h.assertTrue(core.energy().getEnergyStored() == 99, "生成し終わった直後に見本を外すと余剰電力が消えた");

        // 既存のセーブには何個分もの前払いが残り得る。毎 tick の生成数は従来どおり1個まで。
        tag.putBoolean("formed", true);
        tag.putDouble("synth", cost * 2 + 0.5);
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, tag, registries);
        for (int i = 1; i <= 2; i++) {
            GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
            var saved = core.saveCustomOnly(registries);
            h.assertTrue(core.formed() && core.output().getCount() == i, "前払いから生成した個数が違う " + i);
            h.assertTrue(saved.getLongOr("buffer", 0L) == 100 && saved.getDoubleOr("synth", 0.0D) == cost * (2 - i) + 0.5,
                    "前払い済みの質量生成で追加の電力を消費した");
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, saved, registries);
        }
        h.succeed();
    }

    @GameTest(template = LARGE, batch = "genesis_partial_synthesis")
    public static void fractionalSynthesisCarriesTheRoundingCredit(GameTestHelper h) {
        var core = build(h, false);
        var level = h.getLevel();
        var registries = level.registryAccess();
        var setting = io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_BASE_COST;
        long previous = setting.get();
        try {
            setting.set(101L);
            var sample = new ItemStack(Items.DIRT);
            h.assertTrue(MassSynthesis.cost(MassSynthesis.INSTANCE.entry(sample)) == 50.5, "試験の見本が変わった");
            var tag = core.saveCustomOnly(registries);
            tag.putInt("stage", GenesisCoreBlockEntity.COMPLETE);
            tag.put("template", io.github.genichimaruo.singulo.compat.NbtCompat.save(sample, registries));
            tag.putLong("buffer", 120);
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, tag, registries);
            for (int i = 1; i <= 2; i++) {
                GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
                var saved = core.saveCustomOnly(registries);
                h.assertTrue(core.output().getCount() == i && saved.getLongOr("buffer", 0L) == (i == 1 ? 69 : 19)
                        && saved.getDoubleOr("synth", 0.0D) == (i == 1 ? 0.5 : 0), "端数を繰り越して2個を101 FEで生成できない");
                io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, saved, registries);
            }
        } finally {
            setting.set(previous);
        }
        h.succeed();
    }

    @GameTest(template = LARGE)
    public static void genesisInputAndProgressAreSavedBeforeTheNextSync(GameTestHelper h) {
        var core = build(h, false);
        var level = h.getLevel();
        var registries = level.registryAccess();
        var tag = core.saveCustomOnly(registries);
        tag.putInt("stage", GenesisCoreBlockEntity.KINDLING);
        tag.putBoolean("formed", true);
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, tag, registries);
        var chunk = level.getChunkAt(core.getBlockPos());
        try {
            chunk.tryMarkSaved();
            h.assertTrue(core.energy().receiveLong(50, true) == 50 && !chunk.isUnsaved(), "受電の見積もりが保存を要求した");
            h.assertTrue(core.energy().receiveLong(50, false) == 50 && chunk.isUnsaved(), "受電直後のチャンクを保存しない");
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, core.saveCustomOnly(registries), registries);
            chunk.tryMarkSaved();
            GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
            h.assertTrue(chunk.isUnsaved() && core.saveCustomOnly(registries).getDoubleOr("charge", 0.0D) == 50,
                    "同期前に進めた種火を保存しない");
        } finally {
            chunk.markUnsaved();
        }
        h.succeed();
    }

    @GameTest(template = LARGE)
    public static void genesisExtractionIsSavedBeforeTheNextSync(GameTestHelper h) {
        var core = build(h, false);
        var level = h.getLevel();
        var registries = level.registryAccess();
        core.outputContainer().setItem(0, new ItemStack(Items.DIAMOND, 3));
        var chunk = level.getChunkAt(core.getBlockPos());
        try {
            chunk.tryMarkSaved();
            h.assertTrue(core.items().extractItem(0, 2, true).getCount() == 2 && !chunk.isUnsaved(), "搬出の見積もりが保存を要求した");
            h.assertTrue(core.items().extractItem(0, 2, false).getCount() == 2 && chunk.isUnsaved(), "搬出直後のチャンクを保存しない");
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, core.saveCustomOnly(registries), registries);
            h.assertTrue(core.output().getCount() == 1, "搬出済みの成果物が再読込後に増えた");
        } finally {
            chunk.markUnsaved();
        }
        h.succeed();
    }

    @GameTest(template = LARGE)
    public static void idleGenesisDoesNotDirtyAStableChunk(GameTestHelper h) {
        var core = build(h, false);
        var level = h.getLevel();
        var chunk = level.getChunkAt(core.getBlockPos());
        GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
        try {
            chunk.tryMarkSaved();
            for (int i = 0; i < 30; i++) GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
            h.assertFalse(chunk.isUnsaved(), "待機中の炉が同期のたびにチャンクを保存した");
        } finally {
            chunk.markUnsaved();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void removedGenesisCoreCannotStillSupplyDrops(GameTestHelper h) {
        var p = new BlockPos(2, 1, 2);
        h.setBlock(p, SinguloBlocks.GENESIS_CORE.get());
        GenesisCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, p);
        var level = h.getLevel();
        var tag = core.saveCustomOnly(level.registryAccess());
        tag.putInt("stage", GenesisCoreBlockEntity.COMPLETE);
        tag.putBoolean("formed", true);
        tag.putBoolean("feeding", true);
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, tag, level.registryAccess());
        core.outputContainer().setItem(0, new ItemStack(Items.DIAMOND, 3));
        var output = core.items();
        var energy = core.energy();
        h.assertTrue(output.extractItem(0, 1, true).getCount() == 1 && energy.receiveLong(1, true) == 1, "検査前の核が動作しない");
        h.setBlock(p, Blocks.AIR);
        h.assertTrue(core.isRemoved() && output.extractItem(0, 1, false).isEmpty() && output.getStackInSlot(0).isEmpty(),
                "撤去後の核からドロップ済みの成果物を再度取り出せる");
        h.assertTrue(!energy.canReceive() && energy.receiveLong(1, false) == 0, "撤去後の核がまだ受電した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void genesisFramesSkipPendingChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        io.github.genichimaruo.singulo.test.harness.PendingChunks.check(h, 88_000, p -> {
            h.assertFalse(GenesisCoreBlockEntity.checkShape(level, p), "生成中に創世炉が形成された");
            h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "創世炉の判定で生成中のチャンクを読み込んだ");
        });
        h.succeed();
    }

    /** 形ができると揺籃になり、原初の種で種火が始まる。種火は 1 tick に genesisMaxInput までしか受け取らない。 */
    @GameTest(template = LARGE, timeoutTicks = 120)
    public static void formsAndKindlesWithSeed(GameTestHelper helper) {
        GenesisCoreBlockEntity core = build(helper, false);
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(core.formed() && core.stage() == GenesisCoreBlockEntity.CRADLE, "形ができて揺籃になる");
            if (core.stage() == GenesisCoreBlockEntity.CRADLE) {
                ItemStack seed = new ItemStack(GenesisCoreBlockEntity.primordialSeed());
                helper.assertTrue(core.useItem(player, seed), "原初の種を使える");
                helper.assertTrue(core.stage() == GenesisCoreBlockEntity.KINDLING, "種火が始まる");
                long max = GenesisCoreBlockEntity.maxInput();
                helper.assertTrue(core.energy().receiveEnergy(Integer.MAX_VALUE, true) == Math.min(max, Integer.MAX_VALUE),
                        "通常のFEポートでも受電上限まで投入できる");
                long first = core.energy().receiveLong(max * 3, false);
                long second = core.energy().receiveLong(max, false);
                helper.assertTrue(first == max && second == 0, "1 tick に受け取るのは上限まで: " + first + ", " + second);
            }
        });
    }

    /** 柱が1本でも欠けていると形ができず、原初の種も受け付けない。 */
    @GameTest(template = LARGE, timeoutTicks = 100)
    public static void missingPylonStaysUnformed(GameTestHelper helper) {
        GenesisCoreBlockEntity core = build(helper, true);
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        helper.runAfterDelay(60, () -> {
            helper.assertFalse(core.formed(), "柱が欠けていると形ができない");
            helper.assertFalse(core.useItem(player, new ItemStack(GenesisCoreBlockEntity.primordialSeed())), "種を受け付けない");
            helper.assertTrue(core.stage() == GenesisCoreBlockEntity.UNFORMED, "未形成のまま");
            helper.succeed();
        });
    }

    /** 定格を1 FE下回っても安定化は続く。実受電・実消費・蓄えの区別を画面と装置報告で確認。 */
    @GameTest(template = LARGE, timeoutTicks = 100)
    public static void stabilizationReportsActualPower(GameTestHelper helper) {
        GenesisCoreBlockEntity core = build(helper, false);
        long need = GenesisCoreBlockEntity.upkeep();
        long[] supply = {need - 1};
        var registries = helper.getLevel().registryAccess();
        helper.runAtTickTime(40, () -> {
            var tag = core.saveCustomOnly(registries);
            tag.putInt("stage", GenesisCoreBlockEntity.STABILIZING);
            tag.putDouble("intake", GenesisCoreBlockEntity.maxInput());
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, tag, registries);
        });
        helper.onEachTick(() -> core.energy().receiveLong(supply[0], false));
        helper.runAtTickTime(45, () -> {
            helper.assertTrue(core.stabilizationInput() == need - 1 && core.upkeepShortfall()
                            && core.report().state() == MachineReport.State.RUN && core.progressFraction() > 0
                            && core.report().consume() == need - 1 && core.report().details().contains(core.stabilizationRate()),
                    "種火の平均に影響されず、定格を1 FE下回ったときの低速運転を表示する");
            var tag = core.getUpdateTag(registries);
            helper.assertTrue(tag.getLongOr("stabilizationInput", 0L) == need - 1 && tag.getLongOr("stabilizationPaid", 0L) == need - 1
                            && Math.abs(tag.getDoubleOr("stabilizationSpeed", 0.0D) - Math.pow((need - 1.0) / need, 1.5)) < 1e-12,
                    "受電量と消費量、安定化速度を画面に同期する");
            supply[0] = need * 2;
        });
        helper.runAtTickTime(51, () -> {
            helper.assertTrue(core.stabilizationInput() == need * 2 && core.stabilizationIssue() == null
                            && core.stabilizationPaid() == need && core.stabilizationSpeed() == 1,
                    "消費量を超える受電も表示し、定格速度で進む");
            supply[0] = 0;
        });
        helper.runAtTickTime(54, () -> {
            helper.assertTrue(core.stabilizationInput() == 0 && !core.upkeepShortfall() && core.stabilizationIssue() != null
                            && core.report().state() == MachineReport.State.RUN && core.stabilizationSpeed() == 1
                            && core.stabilizationPaid() == need, "蓄えで進めている間は電力不足と区別する");
            helper.succeed();
        });
    }

    /** 実際に同じ炉を1 tickずつ動かし、消費量、進み、不安定度、停止状態を比較する。 */
    @GameTest(template = LARGE)
    public static void stabilizationUsesContinuousPowerCurve(GameTestHelper helper) {
        GenesisCoreBlockEntity core = build(helper, false);
        var level = helper.getLevel();
        var registries = level.registryAccess();
        long need = GenesisCoreBlockEntity.upkeep();
        var start = core.saveCustomOnly(registries);
        start.putInt("stage", GenesisCoreBlockEntity.STABILIZING);
        start.putBoolean("formed", true);
        start.putBoolean("feeding", true);
        for (long paid : new long[]{0, 1, need * 2 / 3, need - 1, need}) {
            start.putLong("buffer", paid);
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, start, registries);
            GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
            double ratio = paid / (double) need;
            double speed = Math.pow(ratio, 1.5);
            var after = core.saveCustomOnly(registries);
            helper.assertTrue(core.stabilizationPaid() == paid && after.getLongOr("buffer", 0L) == 0,
                    "蓄えから使った電力が合わない " + paid);
            helper.assertTrue(Math.abs(after.getDoubleOr("progress", 0.0D) - speed) <= speed * 1e-12
                            && Math.abs(core.stabilizationSpeed() - speed) <= speed * 1e-12
                            && Math.abs(core.stabilizationEfficiency() - Math.sqrt(ratio)) < 1e-12,
                    "安定化の速度・効率が電力曲線と違う " + paid);
            helper.assertTrue(Math.abs(core.instability() - 0.008 * (1 + (1 - ratio) * speed)) < 1e-8,
                    "不安定度の増加が違う " + paid);
            helper.assertTrue(core.report().state() == (paid == 0 ? MachineReport.State.NO_POWER : MachineReport.State.RUN),
                    "完全停電だけが電力停止になる " + paid);
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, after, registries);
            helper.assertTrue(core.saveCustomOnly(registries).getDoubleOr("progress", 0.0D) == after.getDoubleOr("progress", 0.0D)
                            && core.stabilizationInput() == -1 && core.stabilizationPaid() == -1,
                    "再読込後は端数の進捗のみ保持して電力計測をやり直す");
        }
        // 安定化の最後は、定格でも部分給電でも残り時間分だけ消費する。
        var finish = start.copy();
        for (long available : new long[]{need, need * 2 / 3}) {
            double remaining = available == need ? Math.scalb(1.0, -26) : 0.25;
            finish.putDouble("progress", GenesisCoreBlockEntity.STABILIZE_TICKS - remaining);
            finish.putLong("buffer", available);
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, finish, registries);
            GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
            long expected = (long) Math.ceil(available * remaining / Math.pow(available / (double) need, 1.5));
            helper.assertTrue(core.stage() == GenesisCoreBlockEntity.BIRTH && core.stabilizationPaid() == expected
                            && core.saveCustomOnly(registries).getLongOr("buffer", 0L) == available - expected,
                    "安定化の完了時は必要分だけ切り上げて使う " + available);
        }
        // 加速は進行だけを1.5倍にし、供給率・電力効率そのものは変えない。
        var lens = core.getBlockPos().above(5);
        TimeFields.set(level, core.getBlockPos(), lens, 1, true);
        try {
            start.putLong("buffer", need);
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, start, registries);
            GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
            helper.assertTrue(core.stabilizationSpeed() == 1.5 && core.stabilizationEfficiency() == 1
                            && core.saveCustomOnly(registries).getDoubleOr("progress", 0.0D) == 1.5,
                    "加速下での安定化速度と電力効率を区別する");
            finish.putDouble("progress", GenesisCoreBlockEntity.STABILIZE_TICKS - 0.75);
            finish.putLong("buffer", need);
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, finish, registries);
            GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
            helper.assertTrue(core.stage() == GenesisCoreBlockEntity.BIRTH && core.stabilizationPaid() == (need + 1) / 2
                            && core.saveCustomOnly(registries).getLongOr("buffer", 0L) == need / 2,
                    "加速下で残り0.75なら半tick分だけ使う");
        } finally {
            TimeFields.remove(level, core.getBlockPos());
        }

        // 既存ワールドで維持費を0にしていた場合も、0/0にせず無給電で定格運転する。
        var upkeep = io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_UPKEEP;
        try {
            upkeep.set(0L);
            start.putLong("buffer", 0);
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, start, registries);
            GenesisCoreBlockEntity.serverTick(level, core.getBlockPos(), core.getBlockState(), core);
            helper.assertTrue(core.stabilizationSpeed() == 1 && !core.upkeepShortfall()
                            && core.saveCustomOnly(registries).getDoubleOr("progress", 0.0D) == 1,
                    "維持費0なら電力不要で進む");
        } finally {
            upkeep.set(need);
        }
        helper.succeed();
    }

    /** 赤石で安定化を止めると受電と進捗は止まる。炉内の蓄えだけは維持に使い、解除後は続きから進む。 */
    @GameTest(template = LARGE, timeoutTicks = 140)
    public static void redstoneStopsTheFeed(GameTestHelper helper) {
        GenesisCoreBlockEntity core = build(helper, false);
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(core.useItem(player, new ItemStack(GenesisCoreBlockEntity.primordialSeed())), "種火が始まる");
            long upkeep = GenesisCoreBlockEntity.upkeep();
            var registries = helper.getLevel().registryAccess();
            var midway = core.saveCustomOnly(registries);
            midway.putInt("stage", GenesisCoreBlockEntity.STABILIZING);
            midway.putDouble("progress", GenesisCoreBlockEntity.STABILIZE_TICKS / 2.0);
            midway.putLong("buffer", upkeep * 2);
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core, midway, registries);
            helper.setBlock(CORE.below(), Blocks.REDSTONE_BLOCK);
            helper.runAfterDelay(3, () -> {
                helper.assertFalse(core.feeding(), "赤石信号で投入が止まる");
                helper.assertTrue(!core.upkeepShortfall() && core.stabilizationSpeed() == 0
                                && core.report().state() == MachineReport.State.IDLE,
                        "赤石停止を電力不足と誤認しない");
                helper.assertTrue(core.energy().receiveLong(1_000_000, false) == 0, "止めている間は受け取らない");
                helper.assertTrue(core.energy().getEnergyStored() == 0 && core.progressFraction() == 0.5F,
                        "停止中は蓄えを使いきり、安定化の進捗は保つ");
                helper.setBlock(CORE.below(), Blocks.AIR);
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(core.feeding(), "信号を切ると再開する");
                    helper.assertTrue(core.energy().receiveLong(upkeep, false) == upkeep, "維持電力を受け取る");
                    helper.runAfterDelay(2, () -> {
                        helper.assertTrue(core.progressFraction() > 0.5F, "停止前の進捗から安定化が進む");
                        helper.succeed();
                    });
                });
            });
        });
    }

    /** 画面のスイッチで投入を止め／再開でき、出来上がりスロットからシフトクリックでインベントリへ受け取れる（入れることはできない）。 */
    @GameTest(template = LARGE, timeoutTicks = 140)
    public static void screenTogglesFeedAndHandsOutput(GameTestHelper helper) {
        GenesisCoreBlockEntity core = build(helper, false);
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(core.useItem(player, new ItemStack(GenesisCoreBlockEntity.primordialSeed())), "種火が始まる");
            player.setPos(core.getBlockPos().getCenter());
            var menu = new io.github.genichimaruo.singulo.genesis.GenesisCoreMenu(0, player.getInventory(), helper.absolutePos(CORE),
                    core.outputContainer(), core.templateContainer());
            menu.clickMenuButton(player, io.github.genichimaruo.singulo.genesis.GenesisCoreMenu.BUTTON_FEED);
            helper.assertTrue(core.manualStop() && !core.feeding(), "スイッチで投入が止まる");
            helper.assertTrue(core.energy().receiveLong(1_000_000, false) == 0, "止めている間は受け取らない");
            menu.clickMenuButton(player, io.github.genichimaruo.singulo.genesis.GenesisCoreMenu.BUTTON_FEED);
            helper.assertTrue(!core.manualStop() && core.feeding(), "もう一度押すと再開する");
            helper.assertFalse(menu.getSlot(0).mayPlace(new ItemStack(Items.DIAMOND)), "出来上がりスロットには入れられない");
            core.outputContainer().setItem(0, new ItemStack(Items.DIAMOND, 5));
            menu.quickMoveStack(player, 0);
            helper.assertTrue(core.output().isEmpty(), "出来上がりが空になる");
            helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 5, "インベントリに5個入る");
            helper.succeed();
        });
    }

    /**
     * 宇宙を生んだ炉は、壊して別の場所に置き直しても記憶（段階・銀河・作る物）が残る。
     * 画面の「作る物」の枠に物を持ってクリックすると作る物が決まり（持っている物は減らない）、素手でクリックすると外れる。
     */
    @GameTest(template = LARGE, timeoutTicks = 100)
    public static void completedCoreRemembersAndPicksFromScreen(GameTestHelper helper) {
        GenesisCoreBlockEntity core = build(helper, false);
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var registries = helper.getLevel().registryAccess();
        net.minecraft.nbt.CompoundTag done = new net.minecraft.nbt.CompoundTag();
        done.putInt("stage", GenesisCoreBlockEntity.COMPLETE);
        done.putLong("galaxy", 12345L);
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core,done, registries);
        // 画面の枠で作る物を決める
        var menu = new io.github.genichimaruo.singulo.genesis.GenesisCoreMenu(0, player.getInventory(), helper.absolutePos(CORE),
                core.outputContainer(), core.templateContainer());
        ItemStack held = new ItemStack(Items.DIAMOND, 3);
        menu.setCarried(held);
        menu.clicked(io.github.genichimaruo.singulo.genesis.GenesisCoreMenu.TEMPLATE_SLOT, 0,
                net.minecraft.world.inventory.ContainerInput.PICKUP, player);
        helper.assertTrue(core.template().is(Items.DIAMOND), "枠に置いた物が作る物になる");
        helper.assertTrue(menu.getCarried().getCount() == 3, "持っている物は減らない");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(io.github.genichimaruo.singulo.genesis.GenesisCoreMenu.TEMPLATE_SLOT, 0,
                net.minecraft.world.inventory.ContainerInput.PICKUP, player);
        helper.assertTrue(core.template().isEmpty(), "素手でクリックすると外れる");
        menu.setCarried(new ItemStack(Items.BEDROCK));
        menu.clicked(io.github.genichimaruo.singulo.genesis.GenesisCoreMenu.TEMPLATE_SLOT, 0,
                net.minecraft.world.inventory.ContainerInput.PICKUP, player);
        helper.assertTrue(core.template().isEmpty(), "表にない物は置けない");
        core.chooseTemplate(player, new ItemStack(Items.EMERALD));
        // 壊すと記憶を宿した核が落ち、別の場所に置くと完成のまま
        ItemStack drop = core.memoryItem(new ItemStack(SinguloBlocks.GENESIS_CORE.get()));
        helper.assertTrue(GenesisCoreBlockEntity.remembersUniverse(drop), "落とした核が記憶を宿す");
        helper.setBlock(CORE, Blocks.AIR);
        BlockPos other = new BlockPos(1, 1, 1);
        helper.setBlock(other, SinguloBlocks.GENESIS_CORE.get());
        net.minecraft.world.item.BlockItem.updateCustomBlockEntityTag(helper.getLevel(), player, helper.absolutePos(other), drop);
        GenesisCoreBlockEntity moved = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,other);
        helper.assertTrue(moved.stage() == GenesisCoreBlockEntity.COMPLETE, "置き直しても完成のまま: " + moved.stage());
        helper.assertTrue(moved.galaxySeed() == 12345L, "銀河の記憶が残る");
        helper.assertTrue(moved.template().is(Items.EMERALD), "作る物も残る");
        helper.succeed();
    }

    /** 前の版の設定ファイルは、創世炉の電力を変えていなければ今の既定値になり、1つでも変えてあれば4つとも残る。 */
    @GameTest(template = LARGE)
    public static void oldPowerSettingsMoveToNewDefaults(GameTestHelper helper) {
        var version = io.github.genichimaruo.singulo.generated.ServerConfig.SETTINGS_VERSION;
        var values = java.util.List.of(io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_SEED_ENERGY,
                io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_MAX_INPUT,
                io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_UPKEEP,
                io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_BASE_COST);
        long[] old = {1_500_000_000_000L, 1_000_000_000L, 100_000_000L, 1_000_000_000L};
        int versionBefore = version.get();
        var before = values.stream().map(v -> v.get()).toList();
        try {
            for (int changed = -1; changed < 4; changed++) {
                version.set(4);
                for (int i = 0; i < 4; i++) values.get(i).set(i == changed ? old[i] / 2 : old[i]);
                helper.assertTrue(io.github.genichimaruo.singulo.data.ConfigMigration.apply(), "前の版の設定を直す");
                for (int i = 0; i < 4; i++) {
                    long want = changed < 0 ? values.get(i).getDefault() : i == changed ? old[i] / 2 : old[i];
                    helper.assertTrue(values.get(i).get() == want, "変えた項目 " + changed + " のとき、" + i + " 番目が " + values.get(i).get());
                }
            }
            // 直したあとで前の値に戻した人の設定は、もう触らない
            for (int i = 0; i < 4; i++) values.get(i).set(old[i]);
            helper.assertFalse(io.github.genichimaruo.singulo.data.ConfigMigration.apply(), "今の版の設定は直さない");
            helper.assertTrue(values.get(0).get() == old[0], "戻した値が残る");
        } finally {
            version.set(versionBefore);
            for (int i = 0; i < 4; i++) values.get(i).set(before.get(i));
        }
        helper.succeed();
    }

    /** 受電の上限をとても大きく設定しても（設定で許される範囲）、蓄えの大きさがあふれずに受電できる。 */
    @GameTest(template = LARGE)
    public static void hugeInputSettingStillAccepts(GameTestHelper helper) {
        long old = io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_MAX_INPUT.get();
        try {
            io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_MAX_INPUT.set(1L << 61);
            helper.setBlock(CORE, SinguloBlocks.GENESIS_CORE.get());
            GenesisCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,CORE);
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            tag.putInt("stage", GenesisCoreBlockEntity.KINDLING);
            tag.putBoolean("formed", true);
            tag.putBoolean("feeding", true);
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core,tag, helper.getLevel().registryAccess());
            helper.assertTrue(core.energy().receiveLong(1, false) == 1, "大きな受電の設定で受電できない");
        } finally {
            io.github.genichimaruo.singulo.generated.ServerConfig.GENESIS_MAX_INPUT.set(old);
        }
        helper.succeed();
    }

    /** 作る物は素の形で登録される（見本のエンチャント・名前は写さない）。 */
    @GameTest(template = LARGE)
    public static void templateIsThePlainItem(GameTestHelper helper) {
        helper.setBlock(CORE, SinguloBlocks.GENESIS_CORE.get());
        GenesisCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,CORE);
        net.minecraft.nbt.CompoundTag done = new net.minecraft.nbt.CompoundTag();
        done.putInt("stage", GenesisCoreBlockEntity.COMPLETE);
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core,done, helper.getLevel().registryAccess());
        ItemStack fancy = new ItemStack(Items.DIAMOND);
        fancy.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("宝"));
        helper.assertTrue(core.chooseTemplate(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), fancy), "ダイヤモンドを登録できない");
        helper.assertTrue(core.template().is(Items.DIAMOND) && !core.template().has(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                "見本の名前まで写している");
        helper.succeed();
    }

    /**
     * 以前の版で保存された見本（エンチャント・名前・損傷つき）も、読み込むと素の形になり、作られる物に写らない。
     * 出来上がっていた物はそのまま残る。
     */
    @GameTest(template = LARGE)
    public static void legacyTemplateLoadsAsPlainItem(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        helper.setBlock(CORE, SinguloBlocks.GENESIS_CORE.get());
        GenesisCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,CORE);
        ItemStack sample = new ItemStack(Items.TRIDENT);
        sample.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("古い見本"));
        sample.enchant(registries.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LOYALTY), 3);
        sample.set(net.minecraft.core.component.DataComponents.DAMAGE, 17);
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putInt("stage", GenesisCoreBlockEntity.COMPLETE);
        tag.putBoolean("formed", true);
        tag.putBoolean("feeding", true);
        tag.put("template", io.github.genichimaruo.singulo.compat.NbtCompat.save(sample,registries));
        tag.putDouble("synth", MassSynthesis.cost(MassSynthesis.INSTANCE.entry(sample)));
        io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(core,tag, registries);
        helper.assertTrue(core.template().is(Items.TRIDENT) && ItemStack.isSameItemSameComponents(core.template(), new ItemStack(Items.TRIDENT)),
                "読み込んだ見本が素の形にならない");
        try {
            var m = GenesisCoreBlockEntity.class.getDeclaredMethod("tickSynthesis", net.minecraft.server.level.ServerLevel.class);
            m.setAccessible(true);
            m.invoke(core, helper.getLevel());
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
        ItemStack made = core.output();
        helper.assertTrue(made.is(Items.TRIDENT) && ItemStack.isSameItemSameComponents(made, new ItemStack(Items.TRIDENT)),
                "見本のエンチャント・名前・損傷が作った物に写った: " + made.getComponentsPatch());
        // 宇宙の記憶を宿した核から置き直しても、見本は素の形
        ItemStack drop = core.memoryItem(new ItemStack(SinguloBlocks.GENESIS_CORE.get()));
        helper.assertTrue(GenesisCoreBlockEntity.remembersUniverse(drop), "記憶を宿した核にならない");
        helper.succeed();
    }

    /** 質量生成の電力は希少度ごとに10倍。表にない物は作れず、ネザースターは伝説（希少度4）。 */
    @GameTest(template = LARGE)
    public static void synthesisCostScalesByRarity(GameTestHelper helper) {
        MassSynthesis.Entry stone = MassSynthesis.INSTANCE.entry(new ItemStack(Items.STONE));
        MassSynthesis.Entry diamond = MassSynthesis.INSTANCE.entry(new ItemStack(Items.DIAMOND));
        MassSynthesis.Entry star = MassSynthesis.INSTANCE.entry(new ItemStack(Items.NETHER_STAR));
        helper.assertTrue(stone != null && stone.tier() == 0, "石は希少度0");
        helper.assertTrue(diamond != null && diamond.tier() == 2, "ダイヤモンドは希少度2");
        helper.assertTrue(star != null && star.tier() == MassSynthesis.MAX_TIER, "ネザースターは希少度4");
        helper.assertTrue(MassSynthesis.INSTANCE.entry(new ItemStack(Items.BEDROCK)) == null, "表にない物は作れない");
        // 広げた表: 木材・作物・鉱石・深層の物も作れる。Singulo の鋼（c:ingots に入る）は作れない
        for (var item : new net.minecraft.world.item.Item[] {Items.OAK_PLANKS, Items.WHEAT, Items.EMERALD_ORE, Items.REDSTONE_BLOCK,
                Items.ECHO_SHARD, Items.BEACON}) {
            helper.assertTrue(MassSynthesis.INSTANCE.entry(new ItemStack(item)) != null, item + " が作れない");
        }
        var steel = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(Singulo.id("steel_ingot"));
        helper.assertTrue(MassSynthesis.INSTANCE.entry(new ItemStack(steel)) == null, "Singulo の鋼は作れない");
        double base = MassSynthesis.baseCost();
        helper.assertTrue(Math.abs(MassSynthesis.cost(stone) - stone.mass() * base) < 1, "希少度0は質量×基本の電力");
        helper.assertTrue(Math.abs(MassSynthesis.cost(diamond) - diamond.mass() * base * 100) < 1, "希少度2は100倍");
        helper.assertTrue(MassSynthesis.cost(star) >= star.mass() * base * 10_000 - 1, "希少度4は1万倍");
        // 質量1あたり 1 GFE 以上: Pリアクターが質量から取り出せる電力（質量1あたり最大約 0.5 GFE）より重い
        helper.assertTrue(base >= 1_000_000_000L, "生成した物を炉に戻しても電力は増えない");
        helper.succeed();
    }

    /**
     * 生成した物を加工してから炉に入れても、電力は増えない（原木→板材のように加工で質量値が増える道も含める）。
     * 各アイテムを「生成した物から作る」いちばん安い電力を、登録されたすべてのレシピ（作業台・かまど類・石切台・
     * Singulo の装置）でたどって求め、質量値1あたりの電力が、Pリアクターが質量値1から取り出せる最大の電力
     * （スピン1.0の効率で、ペレット1個の電力÷ペレットの質量）を上回ることを確かめる。燃料・装置の電力は数えない（厳しめ）。
     */
    @GameTest(template = LARGE)
    public static void synthesizedItemsNeverFeedAProfit(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var itemRegistry = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        java.util.Map<net.minecraft.world.item.Item, Double> cost = new java.util.HashMap<>();
        java.util.Map<net.minecraft.world.item.Item, String> via = new java.util.HashMap<>();
        for (var item : itemRegistry) {
            MassSynthesis.Entry e = MassSynthesis.INSTANCE.entry(new ItemStack(item));
            if (e != null) {
                cost.put(item, MassSynthesis.cost(e));
                via.put(item, "生成");
            }
        }
        // レシピを 材料（Ingredient と個数）→ 成果物 の形にそろえる
        record Step(java.util.List<net.minecraft.world.item.crafting.Ingredient> inputs, java.util.List<Integer> counts, ItemStack result,
                    String id) {}
        java.util.List<Step> steps = new java.util.ArrayList<>();
        for (var holder : level.getServer().getRecipeManager().getRecipes()) {
            var recipe = holder.value();
            ItemStack result = io.github.genichimaruo.singulo.test.harness.TestRecipe.result(recipe,level);
            if (result.isEmpty()) {
                continue;
            }
            java.util.List<net.minecraft.world.item.crafting.Ingredient> inputs = new java.util.ArrayList<>();
            java.util.List<Integer> counts = new java.util.ArrayList<>();
            if (recipe instanceof io.github.genichimaruo.singulo.recipe.MachineRecipe machine) {
                if (machine.isMassRecipe()) {
                    continue;                                   // 質量そのものを材料にするレシピ（ペレット・圧縮）は、下の比べ方で扱う
                }
                for (var in : machine.ingredients()) {
                    inputs.add(in.ingredient());
                    counts.add(in.count());
                }
            } else {
                for (var in : recipe.placementInfo().ingredients()) {
                    if (!in.isEmpty()) {
                        inputs.add(in);
                        counts.add(1);
                    }
                }
            }
            if (!inputs.isEmpty()) {
                steps.add(new Step(inputs, counts, result, holder.id().identifier().toString()));
            }
        }
        // いちばん安い作り方を、変わらなくなるまでたどる（加工を何段重ねても）
        for (int pass = 0; pass < 12; pass++) {
            boolean changed = false;
            for (Step s : steps) {
                double total = 0;
                for (int i = 0; i < s.inputs().size() && total < Double.MAX_VALUE; i++) {
                    double best = Double.MAX_VALUE;
                    for (ItemStack option : s.inputs().get(i).items().map(holder -> new ItemStack(holder)).toList()) {
                        best = Math.min(best, cost.getOrDefault(option.getItem(), Double.MAX_VALUE));
                    }
                    total = best == Double.MAX_VALUE ? Double.MAX_VALUE : total + best * s.counts().get(i);
                }
                if (total == Double.MAX_VALUE) {
                    continue;
                }
                double each = total / s.result().getCount();
                var out = s.result().getItem();
                if (each < cost.getOrDefault(out, Double.MAX_VALUE) * 0.999999) {
                    cost.put(out, each);
                    via.put(out, s.id());
                    changed = true;
                }
            }
            if (!changed) {
                break;
            }
        }
        // Pリアクターが実際に蓄える1個分と同じ倍率・丸めで比較する。
        double perPellet = Math.round(io.github.genichimaruo.singulo.generated.ServerConfig.PENROSE_ENERGY_PER_PELLET.get()
                * io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity.efficiency(1.0)
                * io.github.genichimaruo.singulo.generated.ServerConfig.GENERATOR_OUTPUT_MULTIPLIER.get());
        double yieldPerMass = perPellet / io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity.PELLET_MASS;
        StringBuilder bad = new StringBuilder();
        for (var entry : cost.entrySet()) {
            double mass = io.github.genichimaruo.singulo.data.MassValues.INSTANCE.massOf(new ItemStack(entry.getKey()));
            if (mass > 0 && entry.getValue() <= mass * yieldPerMass) {
                bad.append(String.format("%n  %s: 生成から %.3f GFE（%s）で質量値 %.3f → 炉で最大 %.3f GFE", itemRegistry.getKey(entry.getKey()),
                        entry.getValue() / 1e9, via.get(entry.getKey()), mass, mass * yieldPerMass / 1e9));
            }
        }
        helper.assertTrue(bad.isEmpty(), "生成した物を加工して炉に入れると電力が増える:" + bad);
        helper.succeed();
    }
}
