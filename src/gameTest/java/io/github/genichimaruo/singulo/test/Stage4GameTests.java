package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.item.UsesHelper;
import io.github.genichimaruo.singulo.machine.DegenerateFurnaceBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.ProbeStationBlockEntity;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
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
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void mixedSourcesMakeMixedLv1AndEightMakeLv2(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.COMPRESSOR).get());
        MachineBlockEntity c = helper.getBlockEntity(pos);
        keepPowered(helper, c);
        c.cycleMode();                                       // 圧縮ブロックLv1（質量9）
        c.items().setStackInSlot(0, new ItemStack(Items.COBBLESTONE, 3));
        helper.runAtTickTime(3, () -> c.items().setStackInSlot(0, new ItemStack(Items.ANDESITE, 3)));
        helper.runAtTickTime(6, () -> c.items().setStackInSlot(0, new ItemStack(Items.GRANITE, 3)));
        helper.runAtTickTime(40, () -> {
            ItemStack lv1 = c.items().getStackInSlot(c.type().outputSlot());
            helper.assertTrue(lv1.is(item("compressed_block_1")), "Lv1 ができない");
            helper.assertTrue(Boolean.TRUE.equals(lv1.get(SinguloComponents.MIXED_SOURCE.get())), "3種類から作ったのに混成にならない");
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

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void plainLv1NeedsNine(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.COMPRESSOR).get());
        MachineBlockEntity c = helper.getBlockEntity(pos);
        keepPowered(helper, c);
        c.items().setStackInSlot(0, new ItemStack(item("compressed_block_1"), 8));
        helper.runAtTickTime(60, () -> {
            helper.assertTrue(c.items().getStackInSlot(c.type().outputSlot()).isEmpty(), "混成でない Lv1 8個で Lv2 ができた");
            helper.assertTrue(c.items().getStackInSlot(0).getCount() == 8, "不足している8個を消費した");
            c.items().setStackInSlot(0, new ItemStack(item("compressed_block_1"), 9));
            helper.succeedWhen(() -> {
                ItemStack result = c.items().getStackInSlot(c.type().outputSlot());
                helper.assertTrue(result.is(item("compressed_block_2")) && result.getCount() == 1
                        && c.items().getStackInSlot(0).isEmpty(), "通常のLv1を9個入れてもLv2が1個できない");
            });
        });
    }

    // ------------------------------------------------------------------ 縮退圧縮炉・カシミール空洞

    @GameTest(template = EMPTY, timeoutTicks = 1400)
    public static void compactorMakesDegenerateShell(GameTestHelper helper) {
        BlockPos controllerPos = new BlockPos(3, 2, 1);
        TestBuild.build(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.DEGENERATE_COMPACTOR, controllerPos, Direction.SOUTH, 5);
        MachineBlockEntity m = helper.getBlockEntity(controllerPos);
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
        MachineBlockEntity m = helper.getBlockEntity(controllerPos);

        return m;
    }

    @GameTest(template = EMPTY, timeoutTicks = 3000)
    public static void casimirCavityMakesAxionThenExoticMatter(GameTestHelper helper) {
        MachineBlockEntity m = buildCavity(helper);
        m.items().setStackInSlot(0, new ItemStack(Items.NETHER_STAR));
        m.items().setStackInSlot(1, new ItemStack(Items.ENDER_PEARL, 8));
        m.items().setStackInSlot(2, new ItemStack(item("quantum_computing_module")));
        m.items().setStackInSlot(3, new ItemStack(item("optical_lattice_substrate"), 4));
        m.items().setStackInSlot(4, new ItemStack(item("data_card_culture_data")));
        m.items().setStackInSlot(5, new ItemStack(item("time_crystal_catalyst")));
        var sync = m.syncData();
        int[] seen = {0, 0, 0, 0, 0, 0}; // dilation, acceleration, previous progress, resets, power draw, unticking chunk
        StringBuilder checkpoints = new StringBuilder();
        helper.onEachTick(() -> {
            int progress = sync.getInt(MachineBlockEntity.D_PROGRESS);
            int speed = io.github.genichimaruo.singulo.machine.TimeFields.state(helper.getLevel(), m.getBlockPos());
            if (speed < 0) seen[0]++;
            if (speed > 0) seen[1]++;
            if (progress < seen[2]) seen[3]++;
            seen[2] = progress;
            if (m.energy().getEnergyStored() < m.energy().getMaxEnergyStored()) seen[4]++;
            if (!helper.getLevel().shouldTickBlocksAt(m.getBlockPos())) seen[5]++;
            m.energy().setEnergy(m.energy().getMaxEnergyStored());
            long tick = helper.getTick();
            if (tick == 40 || tick == 200 || tick % 400 == 0 || tick == 2999) {
                String recipe = m.saveWithoutMetadata(helper.getLevel().registryAccess()).getString("recipe");
                checkpoints.append(String.format(java.util.Locale.ROOT,
                        " tick=%d size=%d status=%s recipe=%s progress=%d/%d axion=%d out=%s used=%d;",
                        tick, m.structureSize(), m.status(), recipe, progress, sync.getInt(MachineBlockEntity.D_MAX_PROGRESS),
                        drainable(m.automationFluids(), "axion_condensate"),
                        m.items().getStackInSlot(m.type().outputSlot()), UsesHelper.get(m.items().getStackInSlot(5)).used()));
            }
            // Only log on deadline; successful fixtures finish before this tick.
            if (tick == 2999) {
                Singulo.LOGGER.warn("Casimir timeout trace: worldTick={} pos={} dilation={} acceleration={} resets={} powerDrawTicks={} chunkInactive={} samples={}",
                        helper.getLevel().getGameTime(), m.getBlockPos(), seen[0], seen[1], seen[3], seen[4], seen[5], checkpoints);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(m.structureSize() == 5, "5×5×5 として形成されない");
            ItemStack out = m.items().getStackInSlot(m.type().outputSlot());
            helper.assertTrue(out.is(item("exotic_matter")) && out.getCount() == 8, "エキゾチック物質が8個できない");
            ItemStack catalyst = m.items().getStackInSlot(5);
            helper.assertTrue(UsesHelper.get(catalyst).used() == 2 * 60 * 20,
                    "時間結晶触媒が2分ぶんだけ減っていない: " + UsesHelper.get(catalyst).used());
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void cavityNeedsVacuumBetweenMirrors(GameTestHelper helper) {
        MachineBlockEntity m = buildCavity(helper);
        keepPowered(helper, m);
        helper.setBlock(new BlockPos(3, 3, 3), Blocks.STONE);   // 鏡面の間に物を置くと真空でなくなる
        helper.runAtTickTime(50, () -> {
            helper.assertTrue(m.structureSize() == 0, "鏡面の間がふさがっているのに形成された");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ 時間結晶

    @GameTest(template = EMPTY)
    public static void incubatorPurityHalvesLifeWhenHalfUnderpowered(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.TIME_CRYSTAL_INCUBATOR).get());
        MachineBlockEntity m = helper.getBlockEntity(pos);
        m.items().setStackInSlot(0, new ItemStack(item("time_crystal_seed")));
        m.items().setStackInSlot(1, new ItemStack(Items.ECHO_SHARD, 2));
        m.items().setStackInSlot(2, new ItemStack(item("entangled_element"), 2));
        m.items().setStackInSlot(3, new ItemStack(item("phase_sync_plate")));
        m.items().setStackInSlot(4, new ItemStack(item("bose_condensate_catalyst")));
        // Test the entire configured growth cycle through the real controller, without
        // ticking every other fixture/world entity once for every simulated growth tick. Other incubator
        // tests retain normal scheduled BE ticking and recipe/config integration.
        int growth = io.github.genichimaruo.singulo.generated.ServerConfig.TIME_CRYSTAL_GROWTH_TICKS.get();
        int tick = 0;
        for (; tick < growth + 200 && m.items().getStackInSlot(m.type().outputSlot()).isEmpty(); tick++) {
            m.energy().setEnergy(tick < growth / 2 ? 15_000 : m.energy().getMaxEnergyStored());
            MachineBlockEntity.serverTick(helper.getLevel(), m.getBlockPos(), m.getBlockState(), m);
        }
        ItemStack out = m.items().getStackInSlot(m.type().outputSlot());
        helper.assertTrue(out.is(item("time_crystal_catalyst")), "時間結晶触媒が育たない");
        int life = UsesHelper.get(out).max();
        int full = 45 * 60 * 20;
        helper.assertTrue(Math.abs(life - full / 2) <= full / 20, "純度約50%で寿命が半分にならない: " + life + " / " + full);
        helper.assertTrue(Math.abs(tick - growth) <= 2, "Configured growth duration was not honored: " + tick + " / " + growth);
        helper.succeed();
    }

    /** 触媒でない物の時間加工（銅ブロック → 錆びた銅）は、電力が少しずつしか来なければ進まない（触媒の育成だけが不足でも進む）。 */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void incubatorNeedsFullPowerForPlainItems(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.TIME_CRYSTAL_INCUBATOR).get());
        MachineBlockEntity m = helper.getBlockEntity(pos);
        m.energy().setEnergy(0);
        m.items().setStackInSlot(0, new ItemStack(Items.COPPER_BLOCK));
        helper.onEachTick(() -> m.energy().setEnergy(1));
        helper.runAtTickTime(500, () -> {
            helper.assertTrue(m.items().getStackInSlot(m.type().outputSlot()).isEmpty(), "1 FE/t で錆びた銅ができてしまう");
            helper.assertTrue(m.items().getStackInSlot(0).is(Items.COPPER_BLOCK), "銅ブロックが減る");
            helper.succeed();
        });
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

    @GameTest(template = LARGE, timeoutTicks = 100)
    public static void degenerateFurnaceBurnsLv2With5MFE(GameTestHelper helper) {
        // コントローラは (3,2,1)、炉は南（+Z）へ。手前の面の最上段（高さ y=1+5）の外装板をポートにし、その前に蓄電池を置く
        BlockPos controllerPos = buildFurnace(helper, new BlockPos(3, 2, 1), new BlockPos(3, 6, 1));
        helper.setBlock(new BlockPos(3, 6, 0), SinguloBlocks.SMES_MODULE.get());
        DegenerateFurnaceBlockEntity f = helper.getBlockEntity(controllerPos);
        f.catalystSlot().insertItem(0, new ItemStack(item("time_crystal_catalyst")), false);
        f.fuel().insertItem(0, new ItemStack(item("compressed_block_2"), 2), false);
        helper.runAtTickTime(8, () -> {
            helper.assertTrue(f.structureSize() == 7, "5×5×7 として形成されない");
            helper.assertTrue(f.fuel().getStackInSlot(0).getCount() == 1, "燃料を1個ずつ燃やしていない");
            SmesCellBlockEntity sink = helper.getBlockEntity(new BlockPos(3, 6, 0));
            long total = (long) f.energy().getEnergyStored() + sink.energy().getEnergyStored();
            helper.assertTrue(total >= 5_000_000L * 5 && total <= 5_000_000L * 9, "5 MFE/t で発電していない: " + total);
            helper.assertTrue(sink.energy().getEnergyStored() > 0, "搬入出ポートから電力が押し出されない");
            helper.succeed();
        });
    }

    /** 縮退熱炉: 枠の位置にポートを置くと形成されない。中に入れない（中の空気の部屋は囲まれている）。 */
    @GameTest(template = LARGE, timeoutTicks = 60)
    public static void degenerateFurnaceRejectsPortOnFrame(GameTestHelper helper) {
        BlockPos controllerPos = buildFurnace(helper, new BlockPos(3, 2, 1), new BlockPos(1, 4, 1));
        DegenerateFurnaceBlockEntity f = helper.getBlockEntity(controllerPos);
        helper.runAtTickTime(4, () -> {
            helper.assertTrue(f.structureSize() == 0, "枠にポートを置いても形成されてしまう");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ 送電・蓄電

    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void cableNetworkIsLimitedByThinnestCable(GameTestHelper helper) {
        // SMESモジュール → トポロジカル導線 → 銅導線 → トポロジカル導線 → SMESモジュール。銅導線（2 kFE/t）で頭打ちになる
        BlockPos from = new BlockPos(1, 1, 5);
        BlockPos to = new BlockPos(1, 1, 1);
        helper.setBlock(from, SinguloBlocks.SMES_MODULE.get());
        helper.setBlock(new BlockPos(1, 1, 4), SinguloBlocks.TOPOLOGICAL_WIRE.get());
        helper.setBlock(new BlockPos(1, 1, 3), SinguloBlocks.COPPER_WIRE.get());
        helper.setBlock(new BlockPos(1, 1, 2), SinguloBlocks.TOPOLOGICAL_WIRE.get());
        helper.setBlock(to, SinguloBlocks.SMES_MODULE.get());
        SmesCellBlockEntity source = helper.getBlockEntity(from);
        SmesCellBlockEntity sink = helper.getBlockEntity(to);
        source.energy().setEnergy(1_000_000_000);
        helper.runAtTickTime(21, () -> {
            int got = sink.energy().getEnergyStored();
            helper.assertTrue(got > 0 && got <= 2_000 * 21, "銅導線が混じると 2 kFE/t で頭打ちになるはず: " + got);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void topologicalWireCarries100MFE(GameTestHelper helper) {
        BlockPos from = new BlockPos(1, 1, 4);
        BlockPos to = new BlockPos(1, 1, 1);
        helper.setBlock(from, SinguloBlocks.SMES_MODULE.get());
        helper.setBlock(new BlockPos(1, 1, 3), SinguloBlocks.TOPOLOGICAL_WIRE.get());
        helper.setBlock(new BlockPos(1, 1, 2), SinguloBlocks.TOPOLOGICAL_WIRE.get());
        helper.setBlock(to, SinguloBlocks.SMES_MODULE.get());
        SmesCellBlockEntity source = helper.getBlockEntity(from);
        SmesCellBlockEntity sink = helper.getBlockEntity(to);
        source.energy().setEnergy(1_000_000_000);
        helper.runAtTickTime(5, () -> {
            int got = sink.energy().getEnergyStored();
            helper.assertTrue(got >= 100_000_000 * 3, "トポロジカル導線で 100 MFE/t 届かない: " + got);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ 自動探査機

    @GameTest(template = EMPTY)
    public static void probeStationFetchesFromDiscoveredObservationPost(GameTestHelper helper) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        try {
            RuinDiscovery.record(player, "observation_post", new BlockPos(100, 64, 100));
            RuinDiscovery.record(player, "culture_facility", new BlockPos(200, -40, 200));   // 常に手動
            BlockPos pos = new BlockPos(2, 1, 2);
            helper.setBlock(pos, SinguloBlocks.PROBE_STATION.get());
            ProbeStationBlockEntity station = helper.getBlockEntity(pos);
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
