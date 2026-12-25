package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity;
import io.github.genichimaruo.singulo.item.ExoticCharge;
import io.github.genichimaruo.singulo.item.GravityGauntletItem;
import io.github.genichimaruo.singulo.item.GravitonManipulatorItem;
import io.github.genichimaruo.singulo.machine.WorldlineAnchorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.wormhole.UnstableMouthItem;
import io.github.genichimaruo.singulo.wormhole.WormholeData;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.github.genichimaruo.singulo.wormhole.WormholeGeneratorBlockEntity;
import io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity;
import io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity;
import io.github.genichimaruo.singulo.wormhole.WormholeStabilizerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

/** 段階5の残り（ワームホール・ダークマター・マニピュレーターの円錐範囲）の確認。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class Stage5WormholeGameTests {
    private static final String EMPTY = "empty";

    private Stage5WormholeGameTests() {}

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(Singulo.id(id));
    }

    // ------------------------------------------------------------------ 生成・固定化

    /** ワームホール生成器（5×5×5 の球）を建てる。コントローラは (3,2,1)（下から2段目の手前の中央）、球は南（+Z）へ。 */
    private static final BlockPos GENERATOR = new BlockPos(3, 2, 1);

    @GameTest(template = EMPTY, timeoutTicks = 260)
    public static void wormholeGeneratorMakesPairWithOneGigawattForTenSeconds(GameTestHelper helper) {
        TestBuild.build(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.WORMHOLE_GENERATOR, GENERATOR,
                net.minecraft.core.Direction.SOUTH, 5);
        WormholeGeneratorBlockEntity gen = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,GENERATOR);
        helper.onEachTick(() -> gen.energy().receiveEnergy(Integer.MAX_VALUE, false));
        helper.runAtTickTime(100, () -> helper.assertTrue(gen.output().getStackInSlot(0).isEmpty(), "10秒たつ前にできた"));
        helper.succeedWhen(() -> {
            ItemStack a = gen.output().getStackInSlot(0);
            ItemStack b = gen.output().getStackInSlot(1);
            helper.assertTrue(a.getItem() instanceof UnstableMouthItem && b.getItem() instanceof UnstableMouthItem, "口ができない");
            WormholeData da = a.get(SinguloComponents.WORMHOLE.get());
            WormholeData db = b.get(SinguloComponents.WORMHOLE.get());
            helper.assertTrue(da != null && db != null && da.pair() == db.pair(), "2つの口が対になっていない");
            helper.assertTrue(gen.core().equals(helper.absolutePos(new BlockPos(3, 3, 3))), "球の中心がずれている");
        });
    }

    private static void step(WormholeGeneratorBlockEntity generator) {
        WormholeGeneratorBlockEntity.serverTick(generator.getLevel(), generator.getBlockPos(), generator.getBlockState(), generator);
    }

    private static WormholeGeneratorBlockEntity formedGenerator(GameTestHelper h) {
        TestBuild.build(h, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.WORMHOLE_GENERATOR, GENERATOR,
                net.minecraft.core.Direction.SOUTH, 5);
        WormholeGeneratorBlockEntity gen = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, GENERATOR);
        step(gen);
        h.assertTrue(gen.formed(), "ワームホール生成器が形成されない");
        return gen;
    }

    @GameTest(template = EMPTY)
    public static void generatorSavesIntakeAndCompletedTicks(GameTestHelper h) {
        var gen = formedGenerator(h);
        int cost = WormholeGeneratorBlockEntity.requiredPerTick();
        var chunk = h.getLevel().getChunkAt(gen.getBlockPos());
        try {
            chunk.tryMarkSaved();
            h.assertTrue(gen.energy().receiveEnergy(cost, true) == cost && !chunk.isUnsaved(), "受電見積もりで保存を要求した");
            h.assertTrue(gen.energy().receiveEnergy(cost, false) == cost && chunk.isUnsaved(), "受電直後に保存を要求しない");
            step(gen);
            gen.energy().receiveEnergy(cost, false);
            chunk.tryMarkSaved();
            step(gen);
            h.assertTrue(gen.progress() == 2 && chunk.isUnsaved(), "生成の進捗と使用済みの電力が保存されない");
            chunk.tryMarkSaved();
            step(gen);
            h.assertTrue(gen.progress() == 0 && chunk.isUnsaved(), "電力不足で止まったことが保存されない");
            chunk.tryMarkSaved();
            step(gen);
            h.assertFalse(chunk.isUnsaved(), "待機中にも保存を要求した");
        } finally {
            chunk.markUnsaved();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void generatorResumesExactlyOnePaidPair(GameTestHelper h) {
        var gen = formedGenerator(h);
        int cost = WormholeGeneratorBlockEntity.requiredPerTick();
        for (int i = 1; i < WormholeGeneratorBlockEntity.GENERATE_TICKS; i++) {
            h.assertTrue(gen.energy().receiveEnergy(cost, false) == cost, "受電に失敗した");
            step(gen);
        }
        gen.energy().receiveEnergy(cost, false);
        gen = TestScope.reload(h, gen, WormholeGeneratorBlockEntity.class);
        h.assertTrue(gen.progress() == WormholeGeneratorBlockEntity.GENERATE_TICKS - 1
                && gen.energy().getEnergyStored() == cost && gen.output().getStackInSlot(0).isEmpty(), "最後の1tickの受電と進捗を失った");
        step(gen);
        for (int i = 0; i < 2; i++) {
            h.assertTrue(gen.automationItems().extractItem(i, 1, false).getItem() instanceof UnstableMouthItem, "1対生成できない");
        }
        gen = TestScope.reload(h, gen, WormholeGeneratorBlockEntity.class);
        step(gen);
        h.assertTrue(gen.progress() == 0 && gen.energy().getEnergyStored() == 0
                && gen.output().getStackInSlot(0).isEmpty() && gen.output().getStackInSlot(1).isEmpty(), "生成済みの電力を二重に使った");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void reformingGeneratorWaitsForItsFirstPayment(GameTestHelper h) {
        var gen = formedGenerator(h);
        int cost = WormholeGeneratorBlockEntity.requiredPerTick();
        gen.energy().receiveEnergy(cost, false);
        step(gen);
        gen = TestScope.reload(h, gen, WormholeGeneratorBlockEntity.class);
        h.assertFalse(gen.energy().canReceive(), "形を確認する前から受電できる");
        step(gen);
        h.assertTrue(gen.progress() == 1, "受電できない再形成のtickで進捗を失った");
        gen.energy().receiveEnergy(cost, false);
        step(gen);
        h.assertTrue(gen.progress() == 2, "再形成後の受電で続きから動かない");
        gen.energy().receiveEnergy(cost - 1, false);
        gen = TestScope.reload(h, gen, WormholeGeneratorBlockEntity.class);
        h.assertTrue(gen.energy().getEnergyStored() == cost - 1, "不足した電力が変わった");
        step(gen);
        h.assertTrue(gen.progress() == 0 && gen.energy().getEnergyStored() == 0, "既に受電した不十分なtickを有効にした");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void generatorWaitsForItsShellBeforeSpending(GameTestHelper h) throws ReflectiveOperationException {
        var gen = formedGenerator(h);
        int cost = WormholeGeneratorBlockEntity.requiredPerTick();
        gen.energy().receiveEnergy(cost, false);
        step(gen);
        gen.energy().receiveEnergy(cost, false);
        var level = h.getLevel();
        var saved = gen.saveCustomOnly(level.registryAccess());
        io.github.genichimaruo.singulo.test.harness.PendingChunks.check(h, 236_000, pos -> {
            var loading = new WormholeGeneratorBlockEntity(pos, gen.getBlockState());
            io.github.genichimaruo.singulo.test.harness.TestNbt.loadCustom(loading, saved, level.registryAccess());
            loading.setLevel(level);
            step(loading);
            h.assertTrue(!loading.formed() && !loading.energy().canReceive() && loading.progress() == 1
                    && loading.energy().getEnergyStored() == cost, "未読込の外殻を解体扱いにした");
        });
        // 外殻の読み込みが終わっていて、実際に壊れている場合は中断する。
        h.setBlock(new BlockPos(3, 5, 3), net.minecraft.world.level.block.Blocks.AIR);
        var broken = TestScope.reload(h, gen, WormholeGeneratorBlockEntity.class);
        step(broken);
        h.assertTrue(!broken.formed() && broken.progress() == 0 && broken.energy().getEnergyStored() == 0, "解体した生成を続けた");
        h.succeed();
    }

    /** 外殻の代わりにマルチブロック搬入出ポートを置いても形成でき、ポートから電力を入れ、できた口を取り出せる。 */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void wormholeGeneratorIoPortAnywhere(GameTestHelper helper) {
        TestBuild.build(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.WORMHOLE_GENERATOR, GENERATOR,
                net.minecraft.core.Direction.SOUTH, 5);
        BlockPos portPos = (TestBuild.port(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.WORMHOLE_GENERATOR,
                GENERATOR, net.minecraft.core.Direction.SOUTH, 5, 3, 4, 3));                // 天井の角寄り
        WormholeGeneratorBlockEntity gen = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,GENERATOR);
        helper.succeedWhen(() -> {
            helper.assertTrue(gen.formed(), "ポートを置くと形成されない");
            var energy = io.github.genichimaruo.singulo.test.harness.TestEnergy.find(helper.getLevel(), portPos, null);
            helper.assertTrue(energy != null && energy.receiveEnergy(1000, true) > 0, "ポートから電力が入らない");
            var items = io.github.genichimaruo.singulo.compat.ItemResourceView.find(helper.getLevel(), portPos, null);
            helper.assertTrue(items != null, "ポートから口を取り出せない");
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void stabilizerSealsMouthsAndRejectsExpiredOnes(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, SinguloBlocks.WORMHOLE_STABILIZER.get());
        WormholeStabilizerBlockEntity st = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,pos);
        helper.onEachTick(() -> st.energy().setEnergy(st.energy().getMaxEnergyStored()));
        ItemStack[] pair = UnstableMouthItem.createPair(helper.getLevel());
        long pairId = pair[0].get(SinguloComponents.WORMHOLE.get()).pair();
        ItemStack old = pair[0].copy();
        old.set(SinguloComponents.WORMHOLE.get(), new WormholeData(1, helper.getLevel().getGameTime() - UnstableMouthItem.LIFETIME - 1));
        helper.assertTrue(UnstableMouthItem.expired(old, helper.getLevel()), "60秒過ぎた口が消えない");
        helper.assertTrue(st.automationItems().insertItem(0, old, false).getCount() == 1, "時間切れの口を受け付けた");
        st.automationItems().insertItem(0, pair[0], false);
        st.automationItems().insertItem(1, pair[1], false);
        st.automationItems().insertItem(2, new ItemStack(item("exotic_matter"), 4), false);
        st.automationItems().insertItem(WormholeStabilizerBlockEntity.SLOT_CASING, new ItemStack(item("wormhole_mouth_casing"), 2), false);
        helper.runAtTickTime(6, () -> {
            var removed = st.items().extractItem(0, 1, false);
            helper.assertTrue(st.items().getStackInSlot(WormholeStabilizerBlockEntity.SLOT_FUEL).getCount() == 2
                    && st.items().getStackInSlot(WormholeStabilizerBlockEntity.SLOT_CASING).getCount() == 1,
                    "片方の口を外した際に、その口に使う素材だけが返らなかった");
            st.automationItems().insertItem(0, removed, false);
        });
        helper.succeedWhen(() -> {
            for (int i = 0; i < 2; i++) {
                ItemStack s = st.items().getStackInSlot(i);
                helper.assertTrue(WormholeStabilizerBlockEntity.isSealed(s), "固定化されない");
                helper.assertTrue(s.get(SinguloComponents.WORMHOLE.get()).pair() == pairId, "対が変わった");
            }
            helper.assertTrue(st.items().getStackInSlot(2).isEmpty(), "エキゾチック物質を2個ずつ使っていない");
            helper.assertTrue(st.items().getStackInSlot(WormholeStabilizerBlockEntity.SLOT_CASING).isEmpty(), "筐体を1個ずつ使っていない");
        });
    }

    // ------------------------------------------------------------------ 口とポート

    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void wormholePortsLinkEnergyItemsAndFluids(GameTestHelper helper) {
        long pair = helper.getLevel().getRandom().nextLong();
        BlockPos mouthA = new BlockPos(1, 1, 1);
        BlockPos mouthB = new BlockPos(6, 1, 6);
        BlockPos portA = new BlockPos(2, 1, 1);
        BlockPos portB = new BlockPos(5, 1, 6);
        for (BlockPos m : new BlockPos[]{mouthA, mouthB}) {
            helper.setBlock(m, SinguloBlocks.WORMHOLE_MOUTH.get());
            WormholeMouthBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,m);
            be.setData(new WormholeData(pair, 0));
            be.fuel().insertItem(0, new ItemStack(item("exotic_matter"), 4), false);
        }
        helper.setBlock(portA, SinguloBlocks.WORMHOLE_PORT.get());
        helper.setBlock(portB, SinguloBlocks.WORMHOLE_PORT.get());
        // 向こう側（B のポートの隣）の入れ物
        helper.setBlock(portB.west(), Blocks.CHEST);
        helper.setBlock(portB.above(), SinguloBlocks.CONTAINMENT_TANK.get());
        helper.setBlock(portB.north(), SinguloBlocks.WORLDLINE_ANCHOR_SMALL.get());
        helper.runAtTickTime(5, () -> {
            BlockPos a = helper.absolutePos(portA);
            IItemHandler items = io.github.genichimaruo.singulo.compat.ItemResourceView.find(helper.getLevel(), a, null);
            IEnergyStorage energy = io.github.genichimaruo.singulo.test.harness.TestEnergy.find(helper.getLevel(), a, null);
            IFluidHandler fluids = io.github.genichimaruo.singulo.compat.FluidResourceView.find(helper.getLevel(), a, null);
            helper.assertTrue(items != null && energy != null && fluids != null, "ポートが能力を持たない");
            // 向こうのチェスト（27）と、アンカーの触媒スロット・失活触媒の出口（2）が並んで見える
            helper.assertTrue(items.getSlots() == 29, "向こうの入れ物のスロットが見えない: " + items.getSlots());
            ItemStack rest = new ItemStack(Items.IRON_INGOT, 16);
            for (int i = 0; i < items.getSlots() && !rest.isEmpty(); i++) {
                rest = items.insertItem(i, rest, false);
            }
            helper.assertTrue(rest.getCount() == 8, "喉3×3 の帯域（8個/tick）で止まらない: 残り " + rest.getCount());
            ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,portB.west());
            helper.assertTrue(chest.getItem(0).getCount() == 8, "向こうのチェストに届かない");
            // 向こう側で電力を受けられるのはタンクとアンカー
            int sent = energy.receiveEnergy(1000, false);
            WorldlineAnchorBlockEntity anchor = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,portB.north());
            ContainmentTankBlockEntity tank = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,portB.above());
            int arrived = anchor.energy().getEnergyStored() + tank.energy().getEnergyStored();
            helper.assertTrue(sent == 1000 && arrived == 1000, "電力が向こうへ届かない: " + sent + " / " + arrived);
            int filled = fluids.fill(ContainmentTankBlockEntity.darkMatter(500), IFluidHandler.FluidAction.EXECUTE);
            helper.assertTrue(filled == 500 && tank.amount() == 500, "液体が向こうへ届かない: " + filled);
            WormholeMouthBlockEntity ma = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,mouthA);
            helper.assertTrue(ma.partner() != null, "対の口が見つからない");
            helper.succeed();
        });
    }

    /** ポート番号がちがうとつながらず、そろえるとつながる。 */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void wormholePortsLinkOnlyMatchingChannels(GameTestHelper helper) {
        long pair = helper.getLevel().getRandom().nextLong();
        BlockPos mouthA = new BlockPos(1, 1, 1);
        BlockPos mouthB = new BlockPos(6, 1, 6);
        BlockPos portA = new BlockPos(2, 1, 1);
        BlockPos portB = new BlockPos(5, 1, 6);
        for (BlockPos m : new BlockPos[]{mouthA, mouthB}) {
            helper.setBlock(m, SinguloBlocks.WORMHOLE_MOUTH.get());
            WormholeMouthBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,m);
            be.setData(new WormholeData(pair, 0));
            be.fuel().insertItem(0, new ItemStack(item("exotic_matter"), 4), false);
        }
        helper.setBlock(portA, SinguloBlocks.WORMHOLE_PORT.get());
        helper.setBlock(portB, SinguloBlocks.WORMHOLE_PORT.get());
        helper.setBlock(portB.west(), Blocks.CHEST);
        io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity a = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,portA);
        io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity b = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,portB);
        a.setChannel(42);
        b.setChannel(7);
        helper.runAtTickTime(5, () -> {
            IItemHandler items = io.github.genichimaruo.singulo.compat.ItemResourceView.find(helper.getLevel(), helper.absolutePos(portA), null);
            helper.assertTrue(items != null && items.getSlots() == 0, "番号がちがうのにつながった");
            b.setChannel(42);
            helper.runAfterDelay(2, () -> {
                IItemHandler linked = io.github.genichimaruo.singulo.compat.ItemResourceView.find(helper.getLevel(), helper.absolutePos(portA), null);
                helper.assertTrue(linked != null && linked.getSlots() == 27, "同じ番号でつながらない");
                helper.assertTrue(a.channel() == 42 && b.channel() == 42, "番号が保たれない");
                b.setChannel(128);
                helper.assertTrue(b.channel() == 0, "127を超えた番号が0に戻らない");
                helper.succeed();
            });
        });
    }

    /** 3×3 の喉で働けるポートは口に近い順に8個まで。9個目は止まり、光らない。 */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void wormholeMouthRunsOnlyNearestPorts(GameTestHelper helper) {
        long pair = helper.getLevel().getRandom().nextLong();
        BlockPos mouthA = new BlockPos(1, 1, 1);
        BlockPos mouthB = new BlockPos(1, 3, 6);
        for (BlockPos m : new BlockPos[]{mouthA, mouthB}) {
            helper.setBlock(m, SinguloBlocks.WORMHOLE_MOUTH.get());
            WormholeMouthBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,m);
            be.setData(new WormholeData(pair, 0, true));
            be.fuel().insertItem(0, new ItemStack(item("exotic_matter"), 4), false);
        }
        // The closest two ports tie on distance; the ninth lies beyond the active-port limit.
        java.util.List<BlockPos> ports = new java.util.ArrayList<>();
        for (int x = 2; x <= 5; x++) {
            ports.add(new BlockPos(x, 1, 1));
            ports.add(x == 2 ? mouthA.above() : new BlockPos(x, 1, 2));
        }
        BlockPos far = new BlockPos(6, 1, 1);
        ports.add(far);
        for (BlockPos p : ports) {
            helper.setBlock(p, SinguloBlocks.WORMHOLE_PORT.get());
        }
        helper.runAtTickTime(25, () -> {
            WormholeMouthBlockEntity a = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,mouthA);
            helper.assertTrue(a.portLimit() == 8 && a.rankedPorts().size() == 9, "ポートの数え方が違う: " + a.rankedPorts().size());
            for (BlockPos p : ports) {
                WormholePortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,p);
                helper.assertTrue(a.rankOf(port) == a.rankedPorts().indexOf(port) + 1, "Rank disagrees with the distance-sorted list");
                boolean lit = helper.getBlockState(p).getValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.LIT);
                if (p.equals(far)) {
                    helper.assertFalse(port.active() || lit, "上限を超えたポートが働いている");
                } else {
                    helper.assertTrue(port.active() && lit, "近いポートが働かない（光らない）: " + p);
                }
            }
            BlockPos tiePos = ports.get(0);
            WormholePortBlockEntity original = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, tiePos), tied = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, ports.get(1));
            int expected = original.getBlockPos().asLong() < tied.getBlockPos().asLong() ? 1 : 2;
            helper.assertTrue(a.rankOf(original) == expected && a.rankOf(tied) == 3 - expected, "Equal-distance ports lost their position tie-break");
            WormholeMouthBlockEntity detached = new WormholeMouthBlockEntity(a.getBlockPos(), a.getBlockState());
            helper.assertTrue(detached.rankOf(original) == 0, "A mouth outside a level assigned a rank");
            helper.setBlock(tiePos, Blocks.AIR);
            helper.setBlock(tiePos, SinguloBlocks.WORMHOLE_PORT.get());
            WormholePortBlockEntity replacement = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, tiePos);
            helper.assertTrue(a.rankOf(original) == expected && a.rankOf(replacement) == 0, "Rank changed within the cached tick");
            helper.runAfterDelay(1, () -> {
                helper.assertTrue(a.rankOf(original) == 0 && a.rankOf(replacement) == expected && a.portActive(replacement),
                        "The next tick did not assign the original rank to the replacement");
                helper.succeed();
            });
        });
    }

    /** 燃料が切れても口は消えずに閉じて休み、エキゾチック物質を入れるとまた開く。 */
    @GameTest(template = EMPTY, timeoutTicks = 800)
    public static void wormholeMouthClosesInsteadOfVanishing(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, SinguloBlocks.WORMHOLE_MOUTH.get());
        WormholeMouthBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,pos);
        m.setData(new WormholeData(helper.getLevel().getRandom().nextLong(), 0, true));
        helper.runAtTickTime(WormholeMouthBlockEntity.SHRINK_TICKS + 20, () -> {
            helper.assertBlockPresent(SinguloBlocks.WORMHOLE_MOUTH.get(), pos);
            helper.assertTrue(m.size() == 0, "燃料が切れても閉じない: " + m.size());
            m.fuel().insertItem(0, new ItemStack(item("exotic_matter"), 1), false);
            helper.runAfterDelay(WormholeMouthBlockEntity.GROW_TICKS + 10, () -> {
                helper.assertTrue(m.size() == 1, "エキゾチック物質を入れても開かない: " + m.size());
                helper.succeed();
            });
        });
    }

    /** 初めて置いた口は、燃料なしでも5分開いている。置き直した口は閉じた状態から。 */
    @GameTest(template = EMPTY)
    public static void wormholeMouthFirstPlacementGrace(GameTestHelper helper) {
        ItemStack fresh = new ItemStack(SinguloBlocks.WORMHOLE_MOUTH.get());
        fresh.set(SinguloComponents.WORMHOLE.get(), new WormholeData(5, 0));
        BlockPos first = new BlockPos(2, 1, 2);
        helper.setBlock(first, SinguloBlocks.WORMHOLE_MOUTH.get());
        WormholeMouthBlockEntity a = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,first);
        a.applyComponentsFromItemStack(fresh);
        helper.assertTrue(a.grace() == WormholeMouthBlockEntity.GRACE_TICKS && a.size() == 1, "初めて置いた口に猶予がない");
        helper.assertTrue(a.data() != null && a.data().placed(), "置いた印がつかない");
        ItemStack again = new ItemStack(SinguloBlocks.WORMHOLE_MOUTH.get());
        again.set(SinguloComponents.WORMHOLE.get(), a.data());
        BlockPos second = new BlockPos(5, 1, 5);
        helper.setBlock(second, SinguloBlocks.WORMHOLE_MOUTH.get());
        WormholeMouthBlockEntity b = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,second);
        b.applyComponentsFromItemStack(again);
        helper.assertTrue(b.grace() == 0 && b.size() == 0, "置き直した口にまで猶予がつく");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void wormholeMouthUpkeepScalesWithThroatArea(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, SinguloBlocks.WORMHOLE_MOUTH.get());
        WormholeMouthBlockEntity m = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,pos);
        helper.assertTrue(WormholeMouthBlockEntity.area(1) == 9 && WormholeMouthBlockEntity.area(3) == 49, "喉の面積が違う");
        helper.assertTrue(Math.abs(m.upkeepPerTick() - 1.0) < 1e-9, "3×3 の維持費が基準と違う");
        helper.succeed();
    }

    // ------------------------------------------------------------------ 重力閉じ込めタンク

    @GameTest(template = EMPTY, timeoutTicks = 80)
    public static void containmentTankLeaksWithoutPowerAndKeepsContentsAsItem(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, SinguloBlocks.CONTAINMENT_TANK.get());
        ContainmentTankBlockEntity tank = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,pos);
        helper.assertTrue(tank.tank().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE) == 0,
                "ダークマター以外も入る");
        tank.tank().fill(ContainmentTankBlockEntity.darkMatter(5000), IFluidHandler.FluidAction.EXECUTE);
        helper.runAtTickTime(45, () -> {
            helper.assertTrue(tank.amount() < 5000 && tank.amount() >= 4800, "電力なしで漏れない: " + tank.amount());
            int before = tank.amount();
            tank.energy().setEnergy(tank.energy().getMaxEnergyStored());
            helper.runAfterDelay(25, () -> {
                helper.assertTrue(tank.amount() == before, "電力があるのに漏れる");
                DataComponentMap components = tank.collectComponents();
                helper.assertTrue(components.getOrDefault(SinguloComponents.DARK_MATTER.get(), 0) == before,
                        "壊したときに中身がアイテムへ移らない");
                ItemStack stack = new ItemStack(SinguloBlocks.CONTAINMENT_TANK.get());
                stack.set(SinguloComponents.DARK_MATTER.get(), before);
                BlockPos other = new BlockPos(5, 1, 5);
                helper.setBlock(other, SinguloBlocks.CONTAINMENT_TANK.get());
                ContainmentTankBlockEntity placed = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,other);
                placed.applyComponentsFromItemStack(stack);
                helper.assertTrue(placed.amount() == before, "置き直すと中身が戻らない");
                helper.succeed();
            });
        });
    }

    // ------------------------------------------------------------------ マニピュレーター

    @GameTest(template = EMPTY)
    public static void manipulatorConeAndDarkMatterFuel(GameTestHelper helper) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        try {
            player.getAbilities().instabuild = false;
            BlockPos at = helper.absolutePos(new BlockPos(1, 1, 4));
            player.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, -90, 0);   // +X を向く
            Zombie front1 = helper.spawn(EntityType.ZOMBIE, new BlockPos(4, 1, 4));
            Zombie front2 = helper.spawn(EntityType.ZOMBIE, new BlockPos(6, 1, 5));
            Zombie behind = helper.spawn(EntityType.ZOMBIE, new BlockPos(0, 1, 1));
            for (Zombie z : new Zombie[]{front1, front2, behind}) {
                z.setNoAi(true);
            }
            GravitonManipulatorItem manipulator = SinguloItems.GRAVITON_MANIPULATOR.get();
            var targets = manipulator.coneTargets(helper.getLevel(), player, GravityGauntletItem.Mode.CRUSH);
            helper.assertTrue(targets.size() == 2 && targets.contains(front1) && targets.contains(front2),
                    "前方の円錐の対象が違う: " + targets.size());
            ItemStack stack = new ItemStack(manipulator);
            manipulator.toggleCone(player, stack);
            helper.assertTrue(GravityGauntletItem.cone(stack), "円錐に切り替わらない");
            manipulator.toggleCone(player, stack);
            helper.assertTrue(!GravityGauntletItem.cone(stack), "1体に戻らない");

            // エキゾチック物質がなくても、タンクのダークマターで動く
            ItemStack tankItem = new ItemStack(SinguloBlocks.CONTAINMENT_TANK.get());
            tankItem.set(SinguloComponents.DARK_MATTER.get(), 500);
            player.getInventory().setItem(3, tankItem);
            helper.assertTrue(ExoticCharge.draw(player, stack, GravitonManipulatorItem.CHARGE_PER_MATTER, true),
                    "ダークマターを燃料にできない");
            helper.assertTrue(player.getInventory().getItem(3).getOrDefault(SinguloComponents.DARK_MATTER.get(), 0) == 250,
                    "ダークマターを250 mB 使っていない");
            for (Zombie z : new Zombie[]{front1, front2, behind}) {
                z.discard();
            }
            helper.succeed();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "forge", timeoutTicks = 30)
    public static void wormholePortRankCrossesChunksAndTracksReloads(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(8, 3, 9));
        BlockPos center = new BlockPos((base.getX() + 15) & ~15, base.getY(), base.getZ());
        level.setBlockAndUpdate(center, SinguloBlocks.WORMHOLE_MOUTH.get().defaultBlockState());
        var mouth = (WormholeMouthBlockEntity) level.getBlockEntity(center);
        mouth.setData(new WormholeData(level.getRandom().nextLong(), 0, true));
        for (BlockPos pos : new BlockPos[]{center.west(), center.east(8), center.east(9)}) {
            level.setBlockAndUpdate(pos, SinguloBlocks.WORMHOLE_PORT.get().defaultBlockState());
        }
        helper.runAtTickTime(3, () -> {
            var across = (WormholePortBlockEntity) level.getBlockEntity(center.west());
            var boundary = (WormholePortBlockEntity) level.getBlockEntity(center.east(8));
            var outside = (WormholePortBlockEntity) level.getBlockEntity(center.east(9));
            helper.assertTrue(mouth.rankOf(across) > 0 && mouth.rankOf(boundary) > mouth.rankOf(across)
                    && mouth.rankOf(outside) == 0, "Wrong chunk or radius boundary in port ranking");
            across.onChunkUnloaded();
            helper.runAfterDelay(1, () -> {
                helper.assertTrue(mouth.rankOf(across) == 0, "Unloaded port retained its rank");
                across.onLoad();
                helper.runAfterDelay(1, () -> {
                    helper.assertTrue(mouth.rankOf(across) > 0, "Reloaded port did not regain its rank");
                    helper.succeed();
                });
            });
        });
    }

}
