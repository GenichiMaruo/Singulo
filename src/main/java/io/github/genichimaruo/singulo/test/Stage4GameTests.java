package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.item.UsesHelper;
import io.github.genichimaruo.singulo.machine.DegenerateFurnaceBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.ProbeStationBlockEntity;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.machine.TimeFields;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import io.github.genichimaruo.singulo.ruin.RuinDiscovery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 段階4（時間）の装置の確認。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class Stage4GameTests {
    private static final String EMPTY = "empty";
    private static final String LARGE = "large";

    private Stage4GameTests() {}

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(Singulo.id(id));
    }

    private static void keepPowered(GameTestHelper helper, MachineBlockEntity m) {
        helper.onEachTick(() -> m.energy().setEnergy(m.energy().getMaxEnergyStored()));
    }

    private static int drainable(IFluidHandler handler, String id) {
        return handler.drain(new FluidStack(SinguloFluids.get(id), Integer.MAX_VALUE), IFluidHandler.FluidAction.SIMULATE).getAmount();
    }

    // ------------------------------------------------------------------ 混成ボーナス

    @GameTest(setupTicks = 20, template = EMPTY, timeoutTicks = 200)
    public static void mixedSourcesMakeMixedLv1AndEightMakeLv2(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.COMPRESSOR).get());
        MachineBlockEntity c = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, pos);
        keepPowered(helper, c);
        c.cycleMode();                                       // 圧縮ブロックLv1（質量9）
        c.items().setStackInSlot(0, new ItemStack(Items.COBBLESTONE, 3));
        helper.runAtTickTime(3, () -> c.items().setStackInSlot(0, new ItemStack(Items.ANDESITE, 3)));
        helper.runAtTickTime(6, () -> c.items().setStackInSlot(0, new ItemStack(Items.GRANITE, 3)));
        helper.runAtTickTime(40, () -> {
            ItemStack lv1 = c.items().getStackInSlot(c.type().outputSlot());
            helper.assertTrue(lv1.is(item("compressed_block_1")), "Lv1 ができない");
            helper.assertTrue(Boolean.TRUE.equals(SinguloComponents.get(lv1, SinguloComponents.MIXED_SOURCE.get())), "3種類から作ったのに混成にならない");
            // 通常モードに戻し、混成の Lv1 を8個入れると Lv2 になる
            c.cycleMode();
            c.cycleMode();
            c.cycleMode();
            c.items().setStackInSlot(c.type().outputSlot(), ItemStack.EMPTY);
            c.items().setStackInSlot(0, lv1.copyWithCount(8));
        });
        helper.runAtTickTime(100, () -> {
            helper.assertTrue(c.items().getStackInSlot(c.type().outputSlot()).is(item("compressed_block_2")),
                    "混成の Lv1 8個で Lv2 にならない");
            helper.assertTrue(c.items().getStackInSlot(0).isEmpty(), "混成の Lv1 を8個だけ使うはず");
            helper.succeed();
        });
    }

    @GameTest(setupTicks = 20, template = EMPTY, timeoutTicks = 100)
    public static void plainLv1NeedsNine(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.COMPRESSOR).get());
        MachineBlockEntity c = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, pos);
        keepPowered(helper, c);
        c.items().setStackInSlot(0, new ItemStack(item("compressed_block_1"), 8));
        helper.runAtTickTime(60, () -> {
            helper.assertTrue(c.items().getStackInSlot(c.type().outputSlot()).isEmpty(), "混成でない Lv1 8個で Lv2 ができた");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ 縮退圧縮炉・カシミール空洞

    @GameTest(setupTicks = 20, template = EMPTY, timeoutTicks = 1400)
    public static void compactorMakesDegenerateShell(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        BlockPos controllerPos = new BlockPos(3, 2, 1);
        TestBuild.build(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.DEGENERATE_COMPACTOR, controllerPos, Direction.SOUTH, 5);
        MachineBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, controllerPos);
        keepPowered(helper, m);
        m.items().setStackInSlot(0, new ItemStack(item("compressed_block_3"), 4));
        m.items().setStackInSlot(1, new ItemStack(item("degenerate_precursor"), 4));
        m.items().setStackInSlot(2, new ItemStack(item("compressed_metal_block_2"), 1));
        m.automationFluids().fill(new FluidStack(SinguloFluids.get("liquid_nitrogen"), 1200), IFluidHandler.FluidAction.EXECUTE);
        helper.succeedWhen(() -> {
            helper.assertTrue(m.structureSize() == 5, "5×5×5 として形成されない");
            helper.assertTrue(m.items().getStackInSlot(m.type().outputSlot()).is(item("degenerate_matter_shell")),
                    "縮退物質殻ができない");
            helper.assertTrue(drainable(m.automationFluids(), "liquid_nitrogen") == 0
                    && m.automationFluids().getFluidInTank(0).isEmpty(), "圧縮熱の除去に液体窒素1200 mBを使っていない");
        });
    }

    /** 5×5×5 のC空洞を建てる。コントローラは手前の面の下から2段目の中央 (3,2,1)、空洞の中心は (3,3,3)。 */
    private static MachineBlockEntity buildCavity(GameTestHelper helper) {
        BlockPos controllerPos = new BlockPos(3, 2, 1);
        TestBuild.build(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.CASIMIR_CAVITY, controllerPos, Direction.SOUTH, 5);
        MachineBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, controllerPos);
        keepPowered(helper, m);
        return m;
    }

    @GameTest(setupTicks = 20, template = EMPTY, timeoutTicks = 3000)
    public static void casimirCavityMakesAxionThenExoticMatter(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        MachineBlockEntity m = buildCavity(helper);
        m.items().setStackInSlot(0, new ItemStack(Items.NETHER_STAR));
        m.items().setStackInSlot(1, new ItemStack(Items.ENDER_PEARL, 8));
        m.items().setStackInSlot(2, new ItemStack(item("quantum_computing_module")));
        m.items().setStackInSlot(3, new ItemStack(item("optical_lattice_substrate"), 4));
        m.items().setStackInSlot(4, new ItemStack(item("data_card_culture_data")));
        m.items().setStackInSlot(5, new ItemStack(item("time_crystal_catalyst")));
        helper.succeedWhen(() -> {
            helper.assertTrue(m.structureSize() == 5, "5×5×5 として形成されない");
            ItemStack out = m.items().getStackInSlot(m.type().outputSlot());
            helper.assertTrue(out.is(item("exotic_matter")) && out.getCount() == 8, "エキゾチック物質が8個できない");
            ItemStack catalyst = m.items().getStackInSlot(5);
            helper.assertTrue(UsesHelper.get(catalyst).used() == 2 * 60 * 20,
                    "時間結晶触媒が2分ぶんだけ減っていない: " + UsesHelper.get(catalyst).used());
        });
    }

    @GameTest(setupTicks = 20, template = EMPTY, timeoutTicks = 100)
    public static void cavityNeedsVacuumBetweenMirrors(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        MachineBlockEntity m = buildCavity(helper);
        helper.setBlock(new BlockPos(3, 3, 3), Blocks.STONE);   // 鏡面の間に物を置くと真空でなくなる
        helper.runAtTickTime(50, () -> {
            helper.assertTrue(m.structureSize() == 0, "鏡面の間がふさがっているのに形成された");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ 時間結晶

    private static MachineBlockEntity growingCrystal(GameTestHelper helper, int x) {
        BlockPos pos = new BlockPos(x, 1, 2);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        helper.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.TIME_CRYSTAL_INCUBATOR).get());
        MachineBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, pos);
        m.items().setStackInSlot(0, new ItemStack(item("time_crystal_seed")));
        m.items().setStackInSlot(1, new ItemStack(Items.ECHO_SHARD, 2));
        m.items().setStackInSlot(2, new ItemStack(item("entangled_element"), 2));
        m.items().setStackInSlot(3, new ItemStack(item("phase_sync_plate")));
        m.items().setStackInSlot(4, new ItemStack(item("bose_condensate_catalyst")));
        return m;
    }

    private static void growthTick(GameTestHelper helper, MachineBlockEntity m, int energy) {
        m.energy().setEnergy(energy);
        MachineBlockEntity.serverTick(helper.getLevel(), m.getBlockPos(), m.getBlockState(), m);
    }

    private static void checkGrowthDisplay(GameTestHelper h, MachineBlockEntity m, int paid,
                                           double speed, double work, int lifetime) {
        var server = m.syncData();
        var client = SyncedInts.client(MachineBlockEntity.syncedCount(m.type()));
        for (int i = 0; i < server.getCount(); i++) client.set(i, (short) server.get(i));
        int start = MachineBlockEntity.powerIndex(m.type());
        io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, client.getInt(start + MachineBlockEntity.PAID), paid, "直近の消費電力");
        io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, client.getInt(start + MachineBlockEntity.LIFETIME), lifetime, "完成時の寿命");
        h.assertTrue(Math.abs(Float.intBitsToFloat(client.getInt(start + MachineBlockEntity.SPEED)) - speed) < 1e-6,
                "画面の加工速度が実際の給電と違う");
        double done = client.getInt(MachineBlockEntity.D_PROGRESS)
                + (double) Float.intBitsToFloat(client.getInt(start + MachineBlockEntity.FRACTION));
        h.assertTrue(Math.abs(work - done) < 1e-6, "進捗 " + done + " / " + work);
    }

    @GameTest(setupTicks = 20, template = EMPTY)
    public static void incubatorPreservesFractionAcrossPowerOffAndReload(GameTestHelper h) {
        MachineBlockEntity m = growingCrystal(h, 2);
        growthTick(h, m, 7_500);
        checkGrowthDisplay(h, m, 7_500, 0.25, 0.25, 54_000);
        m.togglePower();
        growthTick(h, m, 30_000);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, m.status(), MachineBlockEntity.Status.OFF, "手動停止");
        io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, m.energy().getEnergyStored(), 30_000, "停止中に電力を使った");
        checkGrowthDisplay(h, m, 0, 0, 0.25, 54_000);
        var registries = h.getLevel().registryAccess();
        m.load(m.saveWithoutMetadata());
        h.assertTrue(!m.enabled(), "再読み込みで電源が入った");
        m.togglePower();
        growthTick(h, m, 0);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, m.status(), MachineBlockEntity.Status.NO_POWER, "無給電で停止しない");
        checkGrowthDisplay(h, m, 0, 0, 0.25, 54_000);
        for (int i = 0; i < 3; i++) growthTick(h, m, 7_500);
        checkGrowthDisplay(h, m, 7_500, 0.25, 1, 54_000);
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = EMPTY)
    public static void incubatorAccelerationChargesEachGrowthStep(GameTestHelper h) {
        MachineBlockEntity m = growingCrystal(h, 2);
        BlockPos owner = m.getBlockPos().west();
        TimeFields.set(h.getLevel(), owner, m.getBlockPos(), 1, true);
        try {
            growthTick(h, m, 7_500);
            checkGrowthDisplay(h, m, 7_500, 0.25, 0.25, 54_000);
            growthTick(h, m, 30_000);
            checkGrowthDisplay(h, m, 30_000, 1, 1.25, 54_000);
            growthTick(h, m, 37_500);
            checkGrowthDisplay(h, m, 37_500, 1.25, 2.5, 54_000);
            growthTick(h, m, 61_000);
            checkGrowthDisplay(h, m, 60_000, 2, 4.5, 54_000);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, m.energy().getEnergyStored(), 1_000, "加速の上限を超えて電力を使った");
        } finally {
            TimeFields.remove(h.getLevel(), owner);
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = EMPTY)
    public static void incubatorOneFeDifferenceChangesDurationNotLifetime(GameTestHelper h) {
        int x = 1;
        for (int power : new int[]{30_000, 24_000, 23_999}) {
            MachineBlockEntity m = growingCrystal(h, x++);
            int duration = switch (power) { case 30_000 -> 9_600; case 24_000 -> 12_000; default -> 12_001; };
            for (int i = 1; i < duration; i++) growthTick(h, m, power);
            int output = m.type().outputSlot();
            h.assertTrue(m.items().getStackInSlot(output).isEmpty(), "育成が早く終わった " + power);
            growthTick(h, m, power);
            ItemStack out = m.items().getStackInSlot(output);
            h.assertTrue(out.is(item("time_crystal_catalyst")), "時間結晶触媒が育たない " + power);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, UsesHelper.remaining(out), 54_000, "電力不足で完成品の寿命が変わった");
            io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, power * duration - m.energy().getEnergyStored(), 288_000_000, "育成1回の消費 " + power);
        }
        h.succeed();
    }

    /** 給電を絞っても途中で止めても、育成1回の電力量は定格で育てたときと同じ。 */
    @GameTest(setupTicks = 20, template = EMPTY)
    public static void incubatorUsesTheSameEnergyAtAnySupply(GameTestHelper h) {
        // {最初の200 tick, 次の200 tick, その後} の給電と、完成までのtick数
        int[][] cases = {{27_000, 27_000, 27_000, 10_667}, {15_000, 15_000, 15_000, 19_200},
                {30_000, 0, 30_000, 9_800}, {23_999, 0, 24_000, 12_201}};
        int x = 1;
        for (int[] c : cases) {
            MachineBlockEntity m = growingCrystal(h, x++);
            int output = m.type().outputSlot();
            long used = 0;
            int ticks = 0;
            while (m.items().getStackInSlot(output).isEmpty() && ticks < c[3] + 10) {
                int power = c[Math.min(ticks / 200, 2)];
                growthTick(h, m, power);
                used += power - m.energy().getEnergyStored();
                ticks++;
            }
            io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, ticks, c[3], "完成までのtick数 " + c[0] + "→" + c[1] + "→" + c[2]);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.assertValueEqual(h, used, 288_000_000L, "育成1回の消費 " + c[0] + "→" + c[1] + "→" + c[2]);
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = EMPTY, timeoutTicks = 600)
    public static void incubatorAlsoSlowsDownPlainItems(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(h);
        BlockPos pos = new BlockPos(2, 1, 2);
        h.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.TIME_CRYSTAL_INCUBATOR).get());
        MachineBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos);
        m.items().setStackInSlot(0, new ItemStack(Items.COPPER_BLOCK));
        growthTick(h, m, 0);
        int rated = m.syncData().getInt(MachineBlockEntity.D_USAGE);
        h.assertTrue(rated > 1, "銅の加工を検出できなかった");
        growthTick(h, m, 1);
        double speed = 1.0 / rated;
        checkGrowthDisplay(h, m, 1, speed, speed, 0);
        h.assertTrue(m.items().getStackInSlot(0).is(Items.COPPER_BLOCK), "完了前に銅ブロックを消費した");
        h.succeed();
    }

    // ------------------------------------------------------------------ 縮退熱炉

    /** 縮退熱炉（5×5×7）を設計図どおりに建て、外装板の1枚を搬入出ポートに替える。コントローラの位置を返す。 */
    private static BlockPos buildFurnace(GameTestHelper helper, BlockPos controllerRel, BlockPos portRel) {
        BlockPos c = helper.absolutePos(controllerRel);
        for (var e : io.github.genichimaruo.singulo.multiblock.Blueprints.layout(
                io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.DEGENERATE_FURNACE, c, Direction.SOUTH, 7).entrySet()) {
            helper.getLevel().setBlockAndUpdate(e.getKey(), e.getValue());
        }
        if (portRel != null) {
            helper.setBlock(portRel, SinguloBlocks.MULTIBLOCK_PORT.get());
        }
        return controllerRel;
    }

    @GameTest(setupTicks = 20, template = LARGE, timeoutTicks = 100)
    public static void degenerateFurnaceBurnsLv2With5MFE(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        // コントローラは (3,2,1)、炉は南（+Z）へ。手前の面の最上段（高さ y=1+5）の外装板をポートにし、その前に蓄電池を置く
        BlockPos controllerPos = buildFurnace(helper, new BlockPos(3, 2, 1), new BlockPos(3, 6, 1));
        helper.setBlock(new BlockPos(3, 6, 0), SinguloBlocks.SMES_MODULE.get());
        DegenerateFurnaceBlockEntity f = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, controllerPos);
        f.catalystSlot().insertItem(0, new ItemStack(item("time_crystal_catalyst")), false);
        f.fuel().insertItem(0, new ItemStack(item("compressed_block_2"), 2), false);
        helper.runAtTickTime(8, () -> {
            helper.assertTrue(f.structureSize() == 7, "5×5×7 として形成されない");
            helper.assertTrue(f.fuel().getStackInSlot(0).getCount() == 1, "燃料を1個ずつ燃やしていない");
            SmesCellBlockEntity sink = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, new BlockPos(3, 6, 0));
            long total = (long) f.energy().getEnergyStored() + sink.energy().getEnergyStored();
            helper.assertTrue(total >= 5_000_000L * 5 && total <= 5_000_000L * 9, "5 MFE/t で発電していない: " + total);
            helper.assertTrue(sink.energy().getEnergyStored() > 0, "搬入出ポートから電力が押し出されない");
            helper.succeed();
        });
    }

    /** 縮退熱炉: 枠の位置にポートを置くと形成されない。中に入れない（中の空気の部屋は囲まれている）。 */
    @GameTest(setupTicks = 20, template = LARGE, timeoutTicks = 60)
    public static void degenerateFurnaceRejectsPortOnFrame(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        BlockPos controllerPos = buildFurnace(helper, new BlockPos(3, 2, 1), new BlockPos(1, 4, 1));
        DegenerateFurnaceBlockEntity f = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, controllerPos);
        helper.runAtTickTime(4, () -> {
            helper.assertTrue(f.structureSize() == 0, "枠にポートを置いても形成されてしまう");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ 送電・蓄電

    @GameTest(setupTicks = 20, template = EMPTY, timeoutTicks = 60)
    public static void cableNetworkIsLimitedByThinnestCable(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        // SMESモジュール → トポロジカル導線 → 銅導線 → トポロジカル導線 → SMESモジュール。銅導線（2 kFE/t）で頭打ちになる
        BlockPos from = new BlockPos(1, 1, 5);
        BlockPos to = new BlockPos(1, 1, 1);
        helper.setBlock(from, SinguloBlocks.SMES_MODULE.get());
        helper.setBlock(new BlockPos(1, 1, 4), SinguloBlocks.TOPOLOGICAL_WIRE.get());
        helper.setBlock(new BlockPos(1, 1, 3), SinguloBlocks.COPPER_WIRE.get());
        helper.setBlock(new BlockPos(1, 1, 2), SinguloBlocks.TOPOLOGICAL_WIRE.get());
        helper.setBlock(to, SinguloBlocks.SMES_MODULE.get());
        SmesCellBlockEntity source = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, from);
        SmesCellBlockEntity sink = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, to);
        source.energy().setEnergy(1_000_000_000);
        helper.runAtTickTime(21, () -> {
            int got = sink.energy().getEnergyStored();
            helper.assertTrue(got > 0 && got <= 2_000 * 21, "銅導線が混じると 2 kFE/t で頭打ちになるはず: " + got);
            helper.succeed();
        });
    }

    @GameTest(setupTicks = 20, template = EMPTY, timeoutTicks = 60)
    public static void topologicalWireCarries100MFE(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper);
        BlockPos from = new BlockPos(1, 1, 4);
        BlockPos to = new BlockPos(1, 1, 1);
        helper.setBlock(from, SinguloBlocks.SMES_MODULE.get());
        helper.setBlock(new BlockPos(1, 1, 3), SinguloBlocks.TOPOLOGICAL_WIRE.get());
        helper.setBlock(new BlockPos(1, 1, 2), SinguloBlocks.TOPOLOGICAL_WIRE.get());
        helper.setBlock(to, SinguloBlocks.SMES_MODULE.get());
        SmesCellBlockEntity source = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, from);
        SmesCellBlockEntity sink = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, to);
        source.energy().setEnergy(1_000_000_000);
        helper.runAtTickTime(5, () -> {
            int got = sink.energy().getEnergyStored();
            helper.assertTrue(got >= 100_000_000 * 3, "トポロジカル導線で 100 MFE/t 届かない: " + got);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ 自動探査機

    @GameTest(setupTicks = 20, template = EMPTY)
    public static void probeStationFetchesFromDiscoveredObservationPost(GameTestHelper helper) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        try {
            RuinDiscovery.record(player, "observation_post", new BlockPos(100, 64, 100));
            RuinDiscovery.record(player, "culture_facility", new BlockPos(200, -40, 200));   // 常に手動
            BlockPos pos = new BlockPos(2, 1, 2);
            helper.setBlock(pos, SinguloBlocks.PROBE_STATION.get());
            ProbeStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, pos);
            helper.assertTrue(station.registerFrom(player) == 1, "地表観測拠点だけが登録されるはず");
            long now = 1000;
            station.completeMission(helper.getLevel(), now);
            int logs = count(station, item("observation_log"));
            int units = count(station, item("degraded_control_unit"));
            helper.assertTrue(logs >= 1 && logs <= 3 && units >= 3 && units <= 5,
                    "持ち帰る量が手動遠征の半分にならない: ログ" + logs + " 制御ユニット" + units);
            station.completeMission(helper.getLevel(), now + 1);
            helper.assertTrue(count(station, item("observation_log")) == logs, "再生前の遺構にもう一度行った");
            station.completeMission(helper.getLevel(), now + 7 * 24_000);
            helper.assertTrue(count(station, item("observation_log")) > logs, "7日たっても行かない");
            helper.succeed();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static int count(ProbeStationBlockEntity station, Item item) {
        int n = 0;
        for (int i = 0; i < station.output().getSlots(); i++) {
            if (station.output().getStackInSlot(i).is(item)) {
                n += station.output().getStackInSlot(i).getCount();
            }
        }
        return n;
    }

    private static final class Blocks {
        static final net.minecraft.world.level.block.Block STONE = net.minecraft.world.level.block.Blocks.STONE;
    }
}
