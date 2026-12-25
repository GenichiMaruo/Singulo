package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.energy.LongEnergyStorage;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.multiblock.MultiblockPart;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.compat.Capabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * ペンローズ・リアクターの確認。引力帯が周りのテストに届かないよう、別の組（batch）にして順番に流す。
 */
@GameTestHolder("singulo_reactor")
@PrefixGameTestTemplate(false)
public final class ReactorGameTests {
    private static final String HUGE = "reactor_isolated";
    private static final String BATCH = "reactor";

    // Each reactor has its own batch and 24 blocks of padding on both horizontal axes.
    // A neighbouring fixture must not supply power, change time fields or feed the core.
    private static final BlockPos CENTER = new BlockPos(31, 7, 31);
    private static final BlockPos CONTROLLER = CENTER.below(Structures.CONTROLLER_BELOW_CENTER);
    /** テストで抽出ポートにする炉殻の位置（リングの最初の炉殻）。 */
    private static final BlockPos PORT = Structures.reactorLayout(CENTER).entrySet().stream()
            .filter(e -> e.getValue() == MultiblockPart.Role.REACTOR_SHELL).map(Map.Entry::getKey)
            .min(java.util.Comparator.comparingLong(BlockPos::asLong)).orElseThrow();

    private ReactorGameTests() {}

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(Singulo.id(id));
    }

    /** All running-core fixtures need a stable vacuum, not just horizontal padding. */
    private static void sealFixture(GameTestHelper helper) {
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) {
            helper.setBlock(new BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.BEDROCK);
            helper.setBlock(new BlockPos(x, 14, z), net.minecraft.world.level.block.Blocks.BEDROCK);
        }
        for (int y = 1; y < 14; y++) for (int n = 0; n < 64; n++) {
            helper.setBlock(new BlockPos(0, y, n), net.minecraft.world.level.block.Blocks.BEDROCK);
            helper.setBlock(new BlockPos(63, y, n), net.minecraft.world.level.block.Blocks.BEDROCK);
            helper.setBlock(new BlockPos(n, y, 0), net.minecraft.world.level.block.Blocks.BEDROCK);
            helper.setBlock(new BlockPos(n, y, 63), net.minecraft.world.level.block.Blocks.BEDROCK);
        }
    }

    private static PenroseReactorBlockEntity build(GameTestHelper helper) {
        sealFixture(helper);
        for (Map.Entry<BlockPos, MultiblockPart.Role> e : Structures.reactorLayout(CENTER).entrySet()) {
            Block block = switch (e.getValue()) {
                case GYRO_DRIVE -> SinguloBlocks.GYRO_DRIVE.get();
                case REACTOR_STABILIZER -> SinguloBlocks.REACTOR_STABILIZER.get();
                default -> SinguloBlocks.REACTOR_SHELL.get();
            };
            helper.setBlock(e.getKey(), block);
        }
        helper.setBlock(PORT, SinguloBlocks.EXTRACTION_PORT.get());
        helper.setBlock(CONTROLLER, SinguloBlocks.CORE_CONTROLLER.get());
        PenroseReactorBlockEntity reactor = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, CONTROLLER);
        return reactor;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void accretionEfficiencyFollowsSpin(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        double still = PenroseReactorBlockEntity.efficiency(0);
        double extremal = PenroseReactorBlockEntity.efficiency(1);
        helper.assertTrue(Math.abs(still - 0.0572) < 0.001, "無回転の降着効率は約5.7%: " + still);
        helper.assertTrue(Math.abs(extremal - 0.4226) < 0.001, "最大スピンの降着効率は約42.3%: " + extremal);
        helper.assertTrue(PenroseReactorBlockEntity.efficiency(0.9) > PenroseReactorBlockEntity.efficiency(0.5),
                "スピンが大きいほど効率が上がらない");
        helper.succeed();
    }

    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 100, batch = "reactor_isolated_reactorFormsAndPortsForwardEnergy")
    public static void reactorFormsAndPortsForwardEnergy(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(r.isFormed(), "13×13×13 のリアクターとして形成されない");
            helper.assertTrue(r.state() == PenroseReactorBlockEntity.State.DORMANT, "形成後は停止中のはず");
            IEnergyStorage viaPort = Capabilities.get(helper.getLevel(), Capabilities.EnergyStorage.BLOCK,
                    helper.absolutePos(PORT), null);
            helper.assertTrue(viaPort != null, "抽出ポートからリアクターの電力につながらない");
        });
    }

    private static void step(PenroseReactorBlockEntity reactor) {
        PenroseReactorBlockEntity.serverTick(reactor.getLevel(), reactor.getBlockPos(), reactor.getBlockState(), reactor);
    }

    private static PenroseReactorBlockEntity startIgnition(GameTestHelper h) {
        var reactor = build(h);
        reactor.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_SEED, new ItemStack(item("singularity_seed")));
        step(reactor);
        h.assertTrue(reactor.ignite(), "点火を開始できない");
        return reactor;
    }

    @GameTest(setupTicks = 20, template = HUGE, batch = BATCH)
    public static void ignitionPersistsEveryPaymentAndCountdown(GameTestHelper h) {
        var reactor = startIgnition(h);
        var chunk = h.getLevel().getChunkAt(reactor.getBlockPos());
        try {
            chunk.setUnsaved(false);
            h.assertTrue(reactor.energy().receiveEnergy(250_000_000, true) == 250_000_000 && !chunk.isUnsaved(), "点火の見積もりで保存した");
            h.assertTrue(reactor.energy().receiveEnergy(250_000_000, false) == 250_000_000 && chunk.isUnsaved(), "点火電力の受電で保存を要求しない");
            step(reactor);
            chunk.setUnsaved(false);
            step(reactor);
            h.assertTrue(chunk.isUnsaved(), "点火の残り時間を保存しない");
        } finally {
            chunk.setUnsaved(true);
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = HUGE, batch = BATCH)
    public static void ignitionResumesChargeAndConsumesOneSeed(GameTestHelper h) {
        var reactor = startIgnition(h);
        long cost = LongEnergyStorage.receive(reactor.energy(), Long.MAX_VALUE, true);
        long paid = LongEnergyStorage.receive(reactor.energy(), cost / 2, false);
        h.assertTrue(paid > Integer.MAX_VALUE, "長整数での点火受電に失敗した");
        reactor = TestScope.reload(h, reactor, PenroseReactorBlockEntity.class);
        h.assertTrue(!reactor.energy().canReceive() && reactor.energy().receiveEnergy(1, false) == 0, "再形成の確認前に受電した");
        step(reactor);
        h.assertTrue(reactor.state() == PenroseReactorBlockEntity.State.IGNITING
                && LongEnergyStorage.receive(reactor.energy(), Long.MAX_VALUE, false) == cost - paid,
                "再読込で受電済みの電力が変わった");
        for (int i = 1; i < PenroseReactorBlockEntity.IGNITION_SEQUENCE_TICKS - 1; i++) step(reactor);
        reactor = TestScope.reload(h, reactor, PenroseReactorBlockEntity.class);
        h.assertTrue(reactor.state() == PenroseReactorBlockEntity.State.IGNITING
                && !reactor.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_SEED).isEmpty(), "点火の完了前に種が消えた");
        step(reactor);
        h.assertTrue(reactor.state() == PenroseReactorBlockEntity.State.RUNNING
                && reactor.mass() == PenroseReactorBlockEntity.START_MASS
                && reactor.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_SEED).isEmpty(), "再読込後の最後の1tickで点火が完了しない");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = HUGE, batch = BATCH)
    public static void reloadingNeverExtendsTheIgnitionWindow(GameTestHelper h) {
        var reactor = startIgnition(h);
        reactor.energy().receiveEnergy(1, false);
        int window = io.github.genichimaruo.singulo.generated.ServerConfig.IGNITION_WINDOW_SECONDS.get() * 20;
        for (int i = 1; i < window; i++) step(reactor);
        reactor = TestScope.reload(h, reactor, PenroseReactorBlockEntity.class);
        h.assertTrue(reactor.state() == PenroseReactorBlockEntity.State.IGNITING, "再読込で制限時間より早く中断した");
        step(reactor);
        h.assertTrue(reactor.state() == PenroseReactorBlockEntity.State.DORMANT
                && !reactor.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_SEED).isEmpty(), "再読込で点火時間が延びたか種を失った");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = HUGE, batch = BATCH)
    public static void legacyIgnitionWithoutATimerRemainsDormant(GameTestHelper h) {
        var reactor = startIgnition(h);
        var registries = h.getLevel().registryAccess();
        var old = new net.minecraft.nbt.CompoundTag();
        old.putString("state", "IGNITING");
        old.put("items", reactor.saveWithoutMetadata().getCompound("items"));
        var restored = new PenroseReactorBlockEntity(reactor.getBlockPos(), reactor.getBlockState());
        restored.load(old);
        h.assertTrue(restored.state() == PenroseReactorBlockEntity.State.DORMANT && !restored.energy().canReceive()
                && !restored.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_SEED).isEmpty(), "旧セーブで勝手に点火を再開した");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 420, batch = "reactor_isolated_ignitionNeeds50GFEWithinTenSeconds")
    public static void ignitionNeeds50GFEWithinTenSeconds(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_SEED, new ItemStack(item("singularity_seed")));
        helper.runAtTickTime(3, () -> helper.assertTrue(r.ignite(), "点火を始められない"));
        // ホライズン・バス並みの 300 MFE/t を注ぐ（50 GFE / 10 秒 = 250 MFE/t が必要）
        helper.onEachTick(() -> r.energy().receiveEnergy(300_000_000, false));
        // 電力は数秒で満ちるが、炉心ができるのは点火の演出（16秒）の終わり
        helper.runAtTickTime(3 + PenroseReactorBlockEntity.IGNITION_SEQUENCE_TICKS - 40, () -> helper.assertTrue(
                r.state() == PenroseReactorBlockEntity.State.IGNITING, "点火演出の状態が変わった: state=" + r.state() + ", formed=" + r.isFormed()
                        + ", missing=" + Structures.reactorLayout(CENTER).keySet().stream().filter(pos -> helper.getBlockState(pos).isAir()).limit(16).toList()
                        + ", core=" + java.util.stream.StreamSupport.stream(BlockPos.betweenClosed(CENTER.offset(-1, -1, -1), CENTER.offset(1, 1, 1)).spliterator(), false)
                                .filter(pos -> !helper.getBlockState(pos).isAir()).map(pos -> pos.toShortString() + "=" + helper.getBlockState(pos)).toList()
                        + ", data=" + r.saveWithoutMetadata()));
        helper.succeedWhen(() -> {
            helper.assertTrue(r.state() == PenroseReactorBlockEntity.State.RUNNING, "点火して稼働しない");
            helper.assertTrue(Math.abs(r.mass() - PenroseReactorBlockEntity.START_MASS) < 1, "最初の炉心質量が500でない");
            helper.assertTrue(r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_SEED).isEmpty(), "特異点の種が残っている");
        });
    }

    /** ポートの外側の空いた面（リアクターの部品でない、中心から遠ざかる向き）。 */
    private static net.minecraft.core.Direction outward(BlockPos port) {
        java.util.Set<BlockPos> parts = Structures.reactorLayout(CENTER).keySet();
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            BlockPos n = port.relative(d);
            if (!parts.contains(n) && !parts.contains(n.relative(d)) && n.distSqr(CENTER) > port.distSqr(CENTER)) {
                return d;
            }
        }
        throw new IllegalStateException("ポートの外側に空きがない: " + port);
    }

    /** 組み立てる前に抽出ポートへ敷いたホライズン・バスからも、点火の電力が入ること（形成したら接続し直す）。 */
    @GameTest(template = HUGE, setupTicks = 20, timeoutTicks = 600, batch = "reactor_isolated_ignitionPowerThroughPortCableLaidBeforeForming")
    public static void ignitionPowerThroughPortCableLaidBeforeForming(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        BlockPos port = PORT;
        net.minecraft.core.Direction d = outward(port);
        helper.setBlock(port.relative(d), SinguloBlocks.HORIZON_BUS.get());
        helper.setBlock(port.relative(d, 2), SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_SEED, new ItemStack(item("singularity_seed")));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(r.isFormed(), "炉の形成待ち: " + r.saveWithoutMetadata()))
                .thenExecute(() -> helper.assertTrue(r.ignite(), "点火を始められない"))
                .thenWaitUntil(() -> helper.assertTrue(r.state() == PenroseReactorBlockEntity.State.RUNNING,
                        "ポートにつないだケーブルから点火の電力が入らない: " + r.saveWithoutMetadata()))
                .thenSucceed();
    }

    /** ホライズン・バスは 1 tick に int の上限（約 2.1 GFE）を超えて運ぶ: 50 GFE の点火電力が数 tick で入る。 */
    @GameTest(template = HUGE, setupTicks = 20, timeoutTicks = 160, batch = "reactor_isolated_horizonBusCarriesBeyondIntPerTick")
    public static void horizonBusCarriesBeyondIntPerTick(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        BlockPos port = PORT;
        net.minecraft.core.Direction d = outward(port);
        PenroseReactorBlockEntity r = build(helper);
        helper.setBlock(port.relative(d), SinguloBlocks.HORIZON_BUS.get());
        helper.setBlock(port.relative(d, 2), SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_SEED, new ItemStack(item("singularity_seed")));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(r.isFormed(), "炉の形成待ち"))
                .thenExecute(() -> helper.assertTrue(r.ignite(), "点火を始められない"))
                .thenExecuteAfter(4, () -> {
            helper.assertTrue(r.ignitionCharge() >= 1F, "点火の電力が int の上限で止まっている: " + r.ignitionCharge());
        }).thenSucceed();
    }

    /** 抽出ポートと炉心質量警報器はリングの炉殻のどこに置いてもよく、警報器は質量が上限に達すると赤石信号を出す。 */
    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 100, batch = "reactor_isolated_portsAndAlarmsAnywhereOnRings")
    public static void portsAndAlarmsAnywhereOnRings(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        build(helper);
        java.util.List<BlockPos> shells = Structures.reactorLayout(CENTER).entrySet().stream()
                .filter(e -> e.getValue() == MultiblockPart.Role.REACTOR_SHELL).map(Map.Entry::getKey).filter(p -> !p.equals(PORT)).toList();
        BlockPos port2 = shells.get(20);
        BlockPos alarm = shells.get(40);
        helper.setBlock(port2, SinguloBlocks.EXTRACTION_PORT.get());
        helper.setBlock(alarm, SinguloBlocks.REACTOR_MASS_ALARM.get());
        PenroseReactorBlockEntity reactor = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, CONTROLLER);
        helper.runAtTickTime(3, () -> reactor.forceCore(PenroseReactorBlockEntity.MAX_MASS + 100, 0));
        helper.succeedWhen(() -> {
            Structures.Reactor r = Structures.findReactor(helper.getLevel(), helper.absolutePos(CONTROLLER));
            helper.assertTrue(r != null, "ポートや警報器を置くと形成されない");
            helper.assertTrue(r.ports().size() == 2 && r.ports().contains(helper.absolutePos(port2)), "置いたポートが数えられない: " + r.ports().size());
            helper.assertTrue(r.alarms().contains(helper.absolutePos(alarm)), "警報器が数えられない");
            helper.assertTrue(Capabilities.get(helper.getLevel(), Capabilities.EnergyStorage.BLOCK, helper.absolutePos(port2), null) != null,
                    "置いたポートから電力に届かない");
            helper.assertTrue(helper.getLevel().getSignal(helper.absolutePos(alarm), net.minecraft.core.Direction.UP) >= 7,
                    "上限を超えても警報器が信号を出さない");
        });
    }

    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 400, batch = "reactor_isolated_ignitionFailsWithoutEnoughPowerButKeepsSeed")
    public static void ignitionFailsWithoutEnoughPowerButKeepsSeed(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_SEED, new ItemStack(item("singularity_seed")));
        // 100 MFE/t（トポロジカル導線）では10秒で 20 GFE にしかならない
        helper.onEachTick(() -> r.energy().receiveEnergy(100_000_000, false));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(r.isFormed(), "炉の形成待ち"))
                .thenExecute(() -> helper.assertTrue(r.ignite(), "点火を始められない"))
                .thenExecuteAfter(260, () -> {
            helper.assertTrue(r.state() == PenroseReactorBlockEntity.State.DORMANT, "電力不足の点火が停止しない: " + r.saveWithoutMetadata());
            helper.assertTrue(!r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_SEED).isEmpty(), "失敗で種が失われた");
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 200, batch = "reactor_isolated_eddingtonLimitCapsFuel")
    public static void eddingtonLimitCapsFuel(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL, new ItemStack(item("mass_pellet"), 64));
        // 無回転（η 約5.7%、1個あたり約1.1 GFE）なら、5秒ぶん投入しても蓄電（40 GFE）は満ちない
        helper.runAtTickTime(3, () -> r.forceCore(2000, 0));
        helper.runAtTickTime(103, () -> {
            // 炉心質量2000 なら毎秒2個。5秒で約10個
            int used = 64 - r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL).getCount();
            helper.assertTrue(used >= 8 && used <= 12, "エディントン限界（毎秒2個）で投入されない: " + used);
            helper.assertTrue(r.buffer() > 0, "発電していない");
            helper.assertTrue(r.mass() > 2000, "投入した質量の一部が炉心に加わらない: " + r.mass());
            helper.succeed();
        });
    }

    /** リングの内側に入ったものは中心へ吸い込まれ、どんなに頑丈でも（無敵・耐性・体力・不死のトーテム）必ず死ぬ。 */
    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 200, batch = "reactor_isolated_eventHorizonKillsEvenTheToughest")
    public static void eventHorizonKillsEvenTheToughest(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        helper.runAtTickTime(3, () -> r.forceCore(2000, 0));
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, CENTER.offset(3, -1, 0));
        zombie.setInvulnerable(true);
        zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1024);
        zombie.setHealth(1024);
        zombie.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE,
                100_000, 255));
        zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        helper.succeedWhen(() -> helper.assertTrue(zombie.isDeadOrDying() || zombie.isRemoved(),
                "事象の地平線で死なない: 体力 " + zombie.getHealth() + " 位置 " + zombie.position()));
    }

    /** リングの外にいるものは少し引き寄せられるだけで、吸い込まれたり死んだりはしない。 */
    // 同じ組のほかの炉心（蒸発の爆発など）に巻き込まれないよう、1つだけの組で動かす
    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 200, batch = "reactor_isolated_outsideTheRingsOnlyWeakPull")
    public static void outsideTheRingsOnlyWeakPull(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        helper.runAtTickTime(3, () -> r.forceCore(2000, 0));
        // 日の光で燃えないハスク（テストの時刻によって死なないように）
        net.minecraft.world.entity.monster.Husk zombie = helper.spawn(EntityType.HUSK, CENTER.offset(-7, -6, -7));
        // 自分で歩くと炉心の真下まで来ることがある。引力だけで動かす
        zombie.goalSelector.removeAllGoals(goal -> true);
        zombie.targetSelector.removeAllGoals(goal -> true);
        Vec3 c = Vec3.atCenterOf(helper.absolutePos(CENTER));
        helper.runAtTickTime(80, () -> {
            helper.assertTrue(zombie.isAlive(), "リングの外で死んだ");
            helper.assertTrue(zombie.position().distanceTo(c) > Structures.REACTOR_RADIUS + 0.5,
                    "リングの外から吸い込まれた: " + zombie.position().distanceTo(c));
            zombie.discard();
            helper.succeed();
        });
    }

    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 400, batch = "reactor_isolated_smallCoreEvaporatesAndBursts")
    public static void smallCoreEvaporatesAndBursts(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        helper.runAtTickTime(3, () -> r.forceCore(104, 0));
        helper.succeedWhen(() -> {
            helper.assertTrue(r.state() == PenroseReactorBlockEntity.State.DORMANT && r.mass() == 0,
                    "質量100を割っても蒸発しきらない: " + r.mass());
            helper.assertBlockPresent(SinguloBlocks.REACTOR_SHELL.get(), CENTER.offset(5, 4, 0));
        });
    }

    @GameTest(template = HUGE, setupTicks = 20, timeoutTicks = 6800, batch = "reactor_isolated_smallCoreRadiatesHawkingCondensate")
    public static void smallCoreRadiatesHawkingCondensate(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_HAWKING, new ItemStack(item("hawking_collector")));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(r.isFormed(), "炉の形成待ち"))
                .thenExecute(() -> r.forceCore(300, 0))
                .thenWaitUntil(() -> helper.assertTrue(
                r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_OUT).is(item("hawking_condensate")),
                "ホーキング凝縮体ができない: formed=" + r.isFormed() + " live=" + (helper.getLevel().getBlockEntity(r.getBlockPos()) == r) + " missing=" + Structures.reactorLayout(CENTER).keySet().stream().filter(pos -> helper.getBlockState(pos).isAir()).limit(12).toList() + " data=" + r.saveWithoutMetadata())).thenSucceed();
    }

    /** 点火したばかりの炉心（質量500）でも、そのままホーキング凝縮体ができる（蒸発で縮むのを待たなくてよい）。 */
    @GameTest(template = HUGE, setupTicks = 20, timeoutTicks = 6800, batch = "reactor_isolated_freshlyIgnitedCoreRadiatesHawkingCondensate")
    public static void freshlyIgnitedCoreRadiatesHawkingCondensate(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_HAWKING, new ItemStack(item("hawking_collector")));
        // This is the unfed-core test: ambient mobs/falling-block drops must not
        // raise the fresh 500-mass core above the collector's 500-mass ceiling.
        // Matter absorption is exercised separately by the reactor hazard tests.
        var pullArea = new net.minecraft.world.phys.AABB(helper.absolutePos(CENTER)).inflate(
                Math.max(24, io.github.genichimaruo.singulo.generated.ServerConfig.BLACK_HOLE_PULL_RADIUS.get()));
        Runnable clearAmbient = () -> helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Entity.class, pullArea,
                e -> !(e instanceof net.minecraft.world.entity.player.Player)).forEach(net.minecraft.world.entity.Entity::discard);
        clearAmbient.run();
        helper.onEachTick(clearAmbient);
        var data = r.syncData();
        int eta = PenroseReactorBlockEntity.D_HARVEST_FEED_SECS;
        long[] ignitionTick = {-1};
        // 既定値では質量476以下になるまで3245 tick、その後43 tickで最初の1個。表示と実際の消費を照合する。
        helper.onEachTick(() -> {
            long elapsed = ignitionTick[0] < 0 ? -1 : helper.getTick() - ignitionTick[0];
            if (elapsed == 3287) {
                helper.assertTrue(!r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL).isEmpty(), "予測より早く燃料を消費した");
                helper.assertTrue(data.getInt(eta) == 1, "投入直前の端数を含めた予測が違う");
            } else if (elapsed == 3288) {
                helper.assertTrue(r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL).isEmpty(), "予測時刻に投入されない");
                helper.assertTrue(data.getInt(eta) == 0, "燃料切れで投入予測が残る");
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(r.isFormed(), "炉の形成待ち"))
                .thenExecute(() -> {
                    clearAmbient.run();
                    r.forceCore(PenroseReactorBlockEntity.START_MASS, 0);
                    ignitionTick[0] = helper.getTick();
                    r.toggleHarvestMode();
                    helper.assertTrue(data.getInt(eta) == 0, "燃料なしで投入時刻を表示している");
                    r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL, new ItemStack(item("mass_pellet")));
                    helper.assertTrue(!r.report().details().isEmpty(), "回収運転の投入待ちの理由がない");
                    r.setFeedInterval(1200);
                    helper.assertTrue(data.getInt(eta) == 223, "手動投入間隔が予測に反映されない");
                    r.setFeedInterval(0);
                    helper.assertTrue(data.getInt(eta) == 165, "点火直後の投入予測が違う: " + data.getInt(eta));
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(r.mass() <= PenroseReactorBlockEntity.START_MASS + 1e-6,
                            "無給餌の試験へ外部の質量が混入した: " + r.mass());
                    helper.assertTrue(
                r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_OUT).is(item("hawking_condensate")),
                "ホーキング凝縮体ができない: ignitionTick=" + ignitionTick[0] + " elapsed=" + (helper.getTick() - ignitionTick[0]) + " formed=" + r.isFormed() + " live=" + (helper.getLevel().getBlockEntity(r.getBlockPos()) == r) + " missing=" + Structures.reactorLayout(CENTER).keySet().stream().filter(pos -> helper.getBlockState(pos).isAir()).limit(12).toList() + " data=" + r.saveWithoutMetadata()); }).thenSucceed();
    }

    @GameTest(template = HUGE, setupTicks = 20, timeoutTicks = 2000, batch = "reactor_isolated_ergosphereYieldsExoticMatterAndSpinsDown")
    public static void ergosphereYieldsExoticMatterAndSpinsDown(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_ERGO, new ItemStack(item("ergosphere_ring")));
        // Simulate a natural water source immediately above the fixture ceiling.
        helper.setBlock(CENTER.offset(1, 8, 1), net.minecraft.world.level.block.Blocks.WATER);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(r.isFormed(), "炉の形成待ち"))
                .thenExecute(() -> r.forceCore(1000, 0.95))
                .thenWaitUntil(() -> {
            helper.assertTrue(r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_OUT).is(item("exotic_matter")),
                    "エルゴ抽出でエキゾチック物質ができない: formed=" + r.isFormed() + " core=" + java.util.stream.StreamSupport.stream(BlockPos.betweenClosed(CENTER.offset(-1, -1, -1), CENTER.offset(1, 1, 1)).spliterator(), false).filter(p -> !helper.getBlockState(p).isAir()).map(p -> p + "=" + helper.getBlockState(p)).toList() + " data=" + r.saveWithoutMetadata());
            helper.assertTrue(r.spin() < 0.95, "エルゴ抽出でスピンが減らない");
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 100, batch = "reactor_isolated_tidalZoneAndPull")
    public static void tidalZoneAndPull(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, CENTER.offset(2, 0, 0));
        zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        ItemEntity drop = new ItemEntity(helper.getLevel(), 0, 0, 0, new ItemStack(Items.COBBLESTONE));
        Vec3 far = Vec3.atCenterOf(helper.absolutePos(CENTER.offset(3, -3, 5)));   // リングにもポートにも重ならない位置
        drop.setPos(far);
        drop.setNoGravity(true);
        drop.setDeltaMovement(Vec3.ZERO);   // 生成時のランダムな初速を消す
        helper.getLevel().addFreshEntity(drop);
        helper.runAtTickTime(3, () -> r.forceCore(3000, 0.5));
        helper.runAtTickTime(40, () -> {
            helper.assertTrue(zombie.getHealth() < 20 || zombie.isDeadOrDying(), "潮汐帯でダメージを受けない");
            double before = far.distanceTo(Vec3.atCenterOf(helper.absolutePos(CENTER)));
            double after = drop.position().distanceTo(Vec3.atCenterOf(helper.absolutePos(CENTER)));
            helper.assertTrue(drop.isRemoved() || after < before - 0.5, "引力帯でアイテムが引き寄せられない: " + before + " -> " + after + " v=" + drop.getDeltaMovement());
            helper.succeed();
        });
    }

    /** 回収運転: 質量が上限（480）を超えるならペレットを入れず、H凝縮体のできる質量に保つ。 */
    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 200, batch = "reactor_isolated_harvestModeKeepsMassBelowCeiling")
    public static void harvestModeKeepsMassBelowCeiling(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL, new ItemStack(item("mass_pellet"), 64));
        helper.runAtTickTime(3, () -> {
            r.forceCore(470, 0);
            helper.assertTrue(r.syncData().getInt(PenroseReactorBlockEntity.D_HARVEST_FEED_SECS) == 0, "発電運転で回収待ちを表示している");
            r.toggleHarvestMode();
        });
        helper.runAtTickTime(150, () -> {
            helper.assertTrue(r.harvestMode(), "回収運転になっていない");
            helper.assertTrue(r.mass() <= PenroseReactorBlockEntity.HARVEST_CEILING + 1e-6 && r.mass() > 460,
                    "回収運転で質量が上限の下に保たれない: " + r.mass());
            helper.succeed();
        });
    }

    /** 回収運転: 育ちすぎた炉心は毎秒2ずつ質量を放出して戻る。 */
    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 200, batch = "reactor_isolated_harvestModeShedsOvergrownCore")
    public static void harvestModeShedsOvergrownCore(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        helper.runAtTickTime(3, () -> {
            r.forceCore(1000, 0);
            r.toggleHarvestMode();
        });
        helper.runAtTickTime(103, () -> {
            helper.assertTrue(r.mode() == PenroseReactorBlockEntity.Mode.SHEDDING, "放出中の表示にならない: " + r.mode());
            helper.assertTrue(r.mass() < 991 && r.mass() > 985, "5秒で質量が約10減らない: " + r.mass());
            helper.succeed();
        });
    }

    @GameTest(setupTicks = 20, template = "empty", timeoutTicks = 6200)
    public static void encapsulatorMakesSingularityCore(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.SINGULARITY_ENCAPSULATOR).get());
        MachineBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, pos);
        helper.onEachTick(() -> m.energy().setEnergy(m.energy().getMaxEnergyStored()));
        m.items().setStackInSlot(0, new ItemStack(item("degenerate_matter_shell")));
        m.items().setStackInSlot(1, new ItemStack(item("hawking_condensate"), 4));
        m.items().setStackInSlot(2, new ItemStack(item("exotic_matter"), 2));
        m.items().setStackInSlot(3, new ItemStack(item("time_crystal_catalyst")));
        m.items().setStackInSlot(4, new ItemStack(Items.NETHER_STAR));
        m.items().setStackInSlot(5, new ItemStack(item("anomaly_sample")));
        helper.succeedWhen(() -> helper.assertTrue(
                m.items().getStackInSlot(m.type().outputSlot()).is(item("singularity_core")), "シンギュラリティ・コアができない"));
    }

    // ------------------------------------------------------------------ ダークマター

    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 120, batch = "reactor_isolated_haloCollectorGathersDarkMatterAndCoreAcceptsIt")
    public static void haloCollectorGathersDarkMatterAndCoreAcceptsIt(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        BlockPos collectorPos = CENTER.offset(-6, -6, -6);
        BlockPos tankPos = CENTER.offset(-5, -6, -6);
        helper.setBlock(collectorPos, SinguloBlocks.HALO_COLLECTOR.get());
        helper.setBlock(tankPos, SinguloBlocks.CONTAINMENT_TANK.get());
        io.github.genichimaruo.singulo.darkmatter.HaloCollectorBlockEntity collector = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, collectorPos);
        io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity tank = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, tankPos);
        helper.onEachTick(() -> {
            collector.energy().setEnergy(collector.energy().getMaxEnergyStored());
            tank.energy().setEnergy(tank.energy().getMaxEnergyStored());
        });
        helper.runAtTickTime(2, () -> r.forceCore(2000, 0));
        helper.runAtTickTime(5, () -> {
            var input = Capabilities.get(helper.getLevel(), Capabilities.FluidHandler.BLOCK, helper.absolutePos(CONTROLLER), null);
            helper.assertTrue(input != null, "炉心制御装置にダークマターを入れられない");
            double before = r.mass();
            int taken = input.fill(io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity.darkMatter(1000),
                    net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            helper.assertTrue(taken == 1000 && Math.abs(r.mass() - before - 10) < 1e-6,
                    "ダークマター1000 mB で炉心質量が10増えない: " + taken + " " + (r.mass() - before));
            int water = input.fill(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000),
                    net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            helper.assertTrue(water == 0, "水まで炉心に入る");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(collector.rate() == 20, "炉心質量2000で毎秒20 mB にならない: " + collector.rate());
            helper.assertTrue(tank.amount() >= 30, "隣の重力閉じ込めタンクにダークマターが届かない: " + tank.amount());
        });
    }

    /** ペレットでは炉心質量が上限を超えない（投入間隔を最短にしても、崩壊は起きない）。 */
    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 120, batch = "reactor_isolated_pelletsNeverOverfillCore")
    public static void pelletsNeverOverfillCore(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        // This measures pellet feeding only. Foreign items are deliberately allowed
        // to exceed MAX_MASS (covered by overfilledReactorCollapsesAndCanBeRecaptured).
        // build() seals the common fixture. Remove ambient entities as well for this unfed measurement.
        var room = new net.minecraft.world.phys.AABB(helper.absolutePos(BlockPos.ZERO),
                helper.absolutePos(new BlockPos(64, 15, 64)));
        helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Entity.class, room,
                e -> e instanceof ItemEntity || e instanceof net.minecraft.world.entity.item.FallingBlockEntity)
                .forEach(net.minecraft.world.entity.Entity::discard);
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL, new ItemStack(item("mass_pellet"), 64));
        helper.runAtTickTime(3, () -> {
            r.forceCore(PenroseReactorBlockEntity.MAX_MASS - 1, 0);
            r.setFeedInterval(1);
        });
        helper.runAtTickTime(100, () -> {
            helper.assertTrue(r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL).getCount() < 64, "投入間隔どおりに投入されない");
            helper.assertTrue(r.mass() <= PenroseReactorBlockEntity.MAX_MASS, "ペレットで上限を超えた: " + r.mass() + " nearby=" + helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(helper.absolutePos(CENTER)).inflate(24)).stream().map(e -> e.getType() + "@" + e.position() + (e instanceof ItemEntity drop ? "=" + drop.getItem() : "")).toList());
            helper.assertTrue(!r.collapsing(), "ペレットだけで崩壊した");
            helper.succeed();
        });
    }

    @GameTest(setupTicks = 20, template = HUGE, batch = "reactor_recapture")
    public static void removedReactorCannotRecaptureAnotherControllersCore(GameTestHelper h) throws ReflectiveOperationException {
        var old = build(h);
        h.setBlock(CONTROLLER, net.minecraft.world.level.block.Blocks.AIR);
        var current = build(h);
        h.setBlock(CENTER, SinguloBlocks.ROGUE_BLACK_HOLE.get());
        io.github.genichimaruo.singulo.reactor.RogueBlackHoleBlockEntity hole = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, CENTER);
        hole.setCore(1200, 0.5);
        var check = PenroseReactorBlockEntity.class.getDeclaredMethod("checkStructure", net.minecraft.server.level.ServerLevel.class);
        check.setAccessible(true);
        check.invoke(old, h.getLevel());
        h.assertTrue(h.getLevel().getBlockEntity(h.absolutePos(CENTER)) == hole, "取り外した制御核が炉心を奪った");
        check.invoke(current, h.getLevel());
        h.assertTrue(current.mass() == 1200 && current.spin() == 0.5 && h.getBlockState(CENTER).isAir(), "現在の制御核に炉心が移らない");
        h.succeed();
    }

    /**
     * 物を投げ込んで質量が上限を大きく超えると、炉が崩壊して中心に野良ブラックホールが残り、コントローラも消える。
     * 同じ場所にリアクターを組み直すと、野良ブラックホールを炉心として取り込む。
     */
    @GameTest(setupTicks = 20, template = HUGE, timeoutTicks = 320, batch = "reactor_isolated_overfilledReactorCollapsesAndCanBeRecaptured")
    public static void overfilledReactorCollapsesAndCanBeRecaptured(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        PenroseReactorBlockEntity r = build(helper);
        double start = PenroseReactorBlockEntity.MAX_MASS + PenroseReactorBlockEntity.COLLAPSE_MARGIN - 0.5;
        helper.runAtTickTime(3, () -> r.forceCore(start, 0.3));
        helper.runAtTickTime(5, () -> {
            var c = net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(CENTER));
            var drop = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), c.x, c.y, c.z,
                    new ItemStack(net.minecraft.world.item.Items.IRON_BLOCK, 64));
            drop.setNoGravity(true);
            helper.getLevel().addFreshEntity(drop);
        });
        helper.runAtTickTime(20, () -> helper.assertTrue(r.collapsing(), "上限を超えても崩壊が始まらない: " + r.mass()));
        helper.runAtTickTime(20 + PenroseReactorBlockEntity.COLLAPSE_TICKS, () -> {
            helper.assertBlockPresent(SinguloBlocks.ROGUE_BLACK_HOLE.get(), CENTER);
            helper.assertBlockNotPresent(SinguloBlocks.CORE_CONTROLLER.get(), CONTROLLER);
            helper.assertBlockNotPresent(SinguloBlocks.REACTOR_SHELL.get(), CENTER.offset(6, 0, 0));
            // 組み直す
            build(helper);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getLevel().getBlockEntity(helper.absolutePos(CONTROLLER)) instanceof PenroseReactorBlockEntity re
                    && re.state() == PenroseReactorBlockEntity.State.RUNNING && re.mass() > 4000, "組み直しても取り込まない");
            helper.assertBlockNotPresent(SinguloBlocks.ROGUE_BLACK_HOLE.get(), CENTER);
        });
    }

    /** 炉心が稼働している間、リングの内側に置いたブロックは崩れて吸い込まれる（中身を持つブロックは崩さない）。 */
    @GameTest(template = HUGE, batch = BATCH, timeoutTicks = 520)
    public static void runningCoreDevoursBlocksInsideTheRing(GameTestHelper helper) {
        PenroseReactorBlockEntity r = build(helper);
        r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_SEED, new ItemStack(item("singularity_seed")));
        helper.runAtTickTime(3, () -> helper.assertTrue(r.ignite(), "点火を始められない"));
        helper.onEachTick(() -> r.energy().receiveEnergy(300_000_000, false));
        BlockPos stone = CENTER.offset(3, 0, 0);
        BlockPos chest = CENTER.offset(-3, 0, 0);
        int lit = 3 + PenroseReactorBlockEntity.IGNITION_SEQUENCE_TICKS + 10;
        helper.runAtTickTime(lit, () -> {
            helper.assertTrue(r.state() == PenroseReactorBlockEntity.State.RUNNING, "点火して稼働しない");
            helper.setBlock(stone, net.minecraft.world.level.block.Blocks.STONE);
            helper.setBlock(chest, net.minecraft.world.level.block.Blocks.CHEST);
        });
        helper.runAtTickTime(lit + 60, () -> {
            helper.assertTrue(helper.getBlockState(stone).isAir(), "リングの内側のブロックが吸い込まれない");
            helper.assertTrue(helper.getBlockState(chest).is(net.minecraft.world.level.block.Blocks.CHEST), "中身を持つブロックまで崩した");
            helper.succeed();
        });
    }
}
