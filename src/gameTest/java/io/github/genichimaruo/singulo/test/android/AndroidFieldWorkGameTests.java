package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.worker;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.CHEST;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.DELIVERY;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.RACK;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.delivered;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.procedureCard;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.workshop;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 手順カードによる採掘、栽培、伐採、動物の世話と釣り。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidFieldWorkGameTests {
    private static final String EMPTY = "empty";

    private AndroidFieldWorkGameTests() {}

    /** 手順カードの採掘: 採掘アップグレードを積んだアンドロイドが、範囲の石を掘って丸石を集め、納品口へ届ける。積んでいなければ注文できない。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidMinesWithProcedure(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        BlockPos from = new BlockPos(0, 1, 5), to = new BlockPos(1, 1, 5);
        helper.setBlock(from, net.minecraft.world.level.block.Blocks.STONE);
        helper.setBlock(to, net.minecraft.world.level.block.Blocks.STONE);
        var step = new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.MINE,
                helper.absolutePos(from), helper.absolutePos(to), ItemStack.EMPTY);
        ItemStack card = new ItemStack(item("procedure_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.procedure(List.of(step.recordedIn(level)), new ItemStack(net.minecraft.world.item.Items.COBBLESTONE))
                .write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS * 2 + 1, card);   // 場所のカードがない行
        BladeAndroid plain = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        ItemStack cobble = new ItemStack(net.minecraft.world.item.Items.COBBLESTONE);
        helper.assertTrue(console.start(player, cobble, 2, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null,
                "採掘アップグレードなしで採掘の注文ができた");
        plain.discard();
        BladeAndroid a = worker(helper, true);
        var error = console.start(player, cobble, 2, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.COBBLESTONE) == 2, "丸石が2つ届かない");
            helper.assertTrue(level.getBlockState(helper.absolutePos(from)).isAir() && level.getBlockState(helper.absolutePos(to)).isAir(),
                    "範囲の石が掘られていない");
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            a.discard();
        });
    }

    private static ItemStack mineCobble(GameTestHelper helper, BlockPos from, BlockPos to) {
        helper.setBlock(from, net.minecraft.world.level.block.Blocks.STONE);
        helper.setBlock(to, net.minecraft.world.level.block.Blocks.STONE);
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.MINE, helper.absolutePos(from), helper.absolutePos(to), ItemStack.EMPTY)),
                new ItemStack(Items.COBBLESTONE));
        return new ItemStack(Items.COBBLESTONE);
    }

    /** 四方と天井をふさいだ、歩いて出られない洞窟へ入れる。 */
    private static void intoCave(GameTestHelper helper, RuinAndroid a) {
        for (BlockPos p : BlockPos.betweenClosed(5, 1, 5, 7, 3, 7)) {
            boolean inside = p.getX() == 6 && p.getZ() == 6 && p.getY() < 3;
            helper.setBlock(p, inside ? net.minecraft.world.level.block.Blocks.AIR : net.minecraft.world.level.block.Blocks.OBSIDIAN);
        }
        a.getNavigation().stop();
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 6))));
    }

    /** 採掘の途中で洞窟から出られなくなっても、作業場へ戻って注文をやり遂げる。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void minerLostInACaveReturnsAndFinishesTheOrder(GameTestHelper helper) {
        var console = workshop(helper, 0);
        BlockPos from = new BlockPos(0, 1, 5), to = new BlockPos(1, 1, 5);
        ItemStack cobble = mineCobble(helper, from, to);
        BladeAndroid a = worker(helper, true);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), cobble, 2, List.of(a.getUUID()),
                helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(helper.getBlockState(from).isAir() != helper.getBlockState(to).isAir(), "1つ目を掘らない"))
                .thenExecute(() -> intoCave(helper, a))
                .thenWaitUntil(() -> helper.assertTrue(delivered(helper, Items.COBBLESTONE) == 2 && console.orders().isEmpty(),
                        "洞窟から戻らない: " + helper.relativeVec(a.position()) + " 届いた数 " + delivered(helper, Items.COBBLESTONE)))
                .thenExecute(a::discard).thenSucceed();
    }

    /** 収穫: 育ちきった小麦を取って植え直し、小麦を納品口へ届ける。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidHarvestsAndReplants(GameTestHelper helper) {
        var console = workshop(helper, 0);
        for (int x = 0; x < 2; x++) {
            helper.setBlock(new BlockPos(x, 1, 5), net.minecraft.world.level.block.Blocks.FARMLAND);
            helper.setBlock(new BlockPos(x, 2, 5), ((net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT)
                    .getStateForAge(7));
        }
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.HARVEST, helper.absolutePos(new BlockPos(0, 2, 5)),
                helper.absolutePos(new BlockPos(1, 2, 5)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.WHEAT, 2));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.WHEAT), 2, List.of(a.getUUID()),
                helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.WHEAT) == 2, "小麦が2つ届かない");
            helper.assertTrue(helper.getBlockState(new BlockPos(0, 2, 5)).is(net.minecraft.world.level.block.Blocks.WHEAT)
                    && helper.getBlockState(new BlockPos(1, 2, 5)).is(net.minecraft.world.level.block.Blocks.WHEAT), "植え直していない");
            a.discard();
        });
    }

    /** 収穫: 芽生えたアメジストの上の、育ちきった塊だけを取る（芽生えたアメジストは壊さない）。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidHarvestsAmethyst(GameTestHelper helper) {
        var console = workshop(helper, 0);
        helper.setBlock(new BlockPos(1, 1, 6), net.minecraft.world.level.block.Blocks.BUDDING_AMETHYST);
        helper.setBlock(new BlockPos(1, 2, 6), net.minecraft.world.level.block.Blocks.AMETHYST_CLUSTER);
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.HARVEST, helper.absolutePos(new BlockPos(0, 1, 5)),
                helper.absolutePos(new BlockPos(2, 3, 7)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD, 4));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD), 4,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.AMETHYST_SHARD) == 4, "アメジストの欠片が4つ届かない");
            helper.assertTrue(helper.getBlockState(new BlockPos(1, 1, 6)).is(net.minecraft.world.level.block.Blocks.BUDDING_AMETHYST),
                    "芽生えたアメジストを壊した");
            a.discard();
        });
    }

    /** 伐採: 伐採アップグレードを積んだアンドロイドが、木を丸ごと切って原木を届ける。積んでいなければ注文できない。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidFellsTree(GameTestHelper helper) {
        var console = workshop(helper, 0);
        helper.setBlock(new BlockPos(1, 0, 6), net.minecraft.world.level.block.Blocks.DIRT);
        for (int y = 1; y <= 3; y++) {
            helper.setBlock(new BlockPos(1, y, 6), net.minecraft.world.level.block.Blocks.OAK_LOG);
        }
        helper.setBlock(new BlockPos(1, 4, 6), net.minecraft.world.level.block.Blocks.OAK_LEAVES);
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.FELL, helper.absolutePos(new BlockPos(0, 1, 5)),
                helper.absolutePos(new BlockPos(2, 1, 7)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.OAK_LOG, 3));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        BladeAndroid plain = worker(helper, false);
        helper.assertTrue(console.start(player, new ItemStack(net.minecraft.world.item.Items.OAK_LOG), 3, List.of(plain.getUUID()),
                helper.absolutePos(DELIVERY)) != null, "伐採アップグレードなしで伐採の注文ができた");
        plain.discard();
        BladeAndroid a = worker(helper, false);
        a.inventory().setItem(RuinAndroid.SLOT_FELLING, new ItemStack(item("android_felling_upgrade")));
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.OAK_LOG), 3, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.OAK_LOG) == 3, "原木が3つ届かない");
            helper.assertFalse(helper.getBlockState(new BlockPos(1, 3, 6)).is(net.minecraft.world.level.block.Blocks.OAK_LOG), "木の上が残った");
            a.discard();
        });
    }

    /** 毛刈り: 範囲の羊の毛を刈り、落ちた羊毛を拾って届ける。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidShearsSheep(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var sheep = EntityType.SHEEP.create(helper.getLevel());
        sheep.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 6))));
        sheep.setNoAi(true);
        helper.getLevel().addFreshEntity(sheep);
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.SHEAR, helper.absolutePos(new BlockPos(0, 1, 5)),
                helper.absolutePos(new BlockPos(2, 1, 7)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.WHITE_WOOL));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.WHITE_WOOL), 1,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.WHITE_WOOL) >= 1, "羊毛が届かない");
            helper.assertTrue(sheep.isSheared(), "毛を刈っていない");
            sheep.discard();
            a.discard();
        });
    }

    /**
     * 畑づくり（0.20.0）: 農業アップグレードを道具の枠（どちらでもよい）に積んだアンドロイドが、土を耕して種をまき、骨粉で育て、
     * 収穫して小麦を届ける。アップグレードがないと注文できない。
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void androidTillsSowsAndFertilizes(GameTestHelper helper) {
        var console = workshop(helper, 0);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 2));
        chest.setItem(2, new ItemStack(net.minecraft.world.item.Items.BONE_MEAL, 32));
        for (int x = 0; x < 2; x++) {
            helper.setBlock(new BlockPos(x, 1, 5), net.minecraft.world.level.block.Blocks.DIRT);
        }
        BlockPos from = helper.absolutePos(new BlockPos(0, 2, 5)), to = helper.absolutePos(new BlockPos(1, 2, 5));
        procedureCard(helper, List.of(
                new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.PLANT, from, to, new ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 2)),
                new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.PLANT, from, to, new ItemStack(net.minecraft.world.item.Items.BONE_MEAL, 16)),
                new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.HARVEST, from, to, ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.WHEAT, 2));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        BladeAndroid plain = worker(helper, false);
        helper.assertTrue(console.start(player, new ItemStack(net.minecraft.world.item.Items.WHEAT), 2, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null,
                "農業アップグレードなしで畑づくりの注文ができた");
        plain.discard();
        BladeAndroid a = worker(helper, false);
        a.inventory().setItem(RuinAndroid.SLOT_MINING, new ItemStack(item("android_farming_upgrade")));     // 1つ目の道具の枠
        helper.assertTrue(a.canFarm() && !a.canMine(), "道具の枠の農業アップグレードが効かない");
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.WHEAT), 2, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.WHEAT) == 2, "小麦が2つ届かない");
            for (int x = 0; x < 2; x++) {
                helper.assertTrue(helper.getBlockState(new BlockPos(x, 1, 5)).is(net.minecraft.world.level.block.Blocks.FARMLAND), "土を耕していない");
                helper.assertTrue(helper.getBlockState(new BlockPos(x, 2, 5)).is(net.minecraft.world.level.block.Blocks.WHEAT), "植え直していない");
            }
            a.discard();
        });
    }

    /** 釣り（0.20.0）: 釣りアップグレードを積んだアンドロイドが、範囲の水で鱈が釣れるまで釣って届ける。アップグレードがないと注文できない。 */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void androidFishesUntilCaught(GameTestHelper helper) {
        var console = workshop(helper, 0);
        for (int x = 0; x < 3; x++) {
            for (int z = 5; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.WATER);
            }
        }
        procedureCard(helper, List.of(new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.FISH, helper.absolutePos(new BlockPos(0, 0, 5)),
                helper.absolutePos(new BlockPos(2, 0, 7)), ItemStack.EMPTY)), new ItemStack(net.minecraft.world.item.Items.COD));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        BladeAndroid plain = worker(helper, false);
        helper.assertTrue(console.start(player, new ItemStack(net.minecraft.world.item.Items.COD), 1, List.of(plain.getUUID()), helper.absolutePos(DELIVERY)) != null,
                "釣りアップグレードなしで釣りの注文ができた");
        plain.discard();
        BladeAndroid a = worker(helper, false);
        a.inventory().setItem(RuinAndroid.SLOT_FELLING, new ItemStack(item("android_fishing_upgrade")));    // 2つ目の道具の枠
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.COD), 1, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.COD) >= 1, "鱈が届かない");
            a.discard();
        });
    }

    /**
     * 採掘で一緒に出る物（前もって分からない）で持ち物がいっぱいになっても、足元に落とさない: 掘る前に収まるかを確かめ、
     * 収まらなければ置きに戻ってから続ける。
     */
    @GameTest(template = EMPTY, timeoutTicks = 3600)
    public static void miningNeverDropsWhenFull(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        // 上の段は花崗岩（目当てではない物が出る）、下の段は石（丸石が出る）
        for (int x = 0; x <= 1; x++) {
            helper.setBlock(new BlockPos(x, 2, 5), net.minecraft.world.level.block.Blocks.GRANITE);
            helper.setBlock(new BlockPos(x, 1, 5), net.minecraft.world.level.block.Blocks.STONE);
        }
        var step = new io.github.genichimaruo.singulo.android.work.ProcedureStep(io.github.genichimaruo.singulo.android.work.ProcedureStep.MINE,
                helper.absolutePos(new BlockPos(0, 1, 5)), helper.absolutePos(new BlockPos(1, 2, 5)), ItemStack.EMPTY);
        ItemStack card = new ItemStack(item("procedure_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.procedure(List.of(step.recordedIn(level)), new ItemStack(net.minecraft.world.item.Items.COBBLESTONE))
                .write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS * 2 + 1, card);
        BladeAndroid a = worker(helper, true);
        // 持ち物5つのうち4つは私物でふさがっている（作業に使えるのは1つ）
        for (int i = 0; i < 4; i++) {
            a.inventory().setItem(RuinAndroid.CARRY_START + i, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
        }
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.COBBLESTONE), 2,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        boolean[] dropped = {false};
        helper.onEachTick(() -> dropped[0] |= !level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                helper.getBounds()).isEmpty());
        helper.succeedWhen(() -> {
            helper.assertFalse(dropped[0], "持ち物からあふれた物が足元に落ちた");
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.COBBLESTONE) == 2, "丸石が2つ届かない");
            a.discard();
        });
    }

    /** Loot functions may return one stack whose count exceeds its item stack limit. */
    @GameTest(template = EMPTY)
    public static void miningCapacitySplitsOversizedLoot(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        for (int i = 0; i < 4; i++) a.inventory().setItem(RuinAndroid.CARRY_START + i, new ItemStack(Items.DIRT, 64));
        helper.assertTrue(a.fitsInCarry(List.of(new ItemStack(Items.COBBLESTONE, 64))), "One stack should fit");
        helper.assertFalse(a.fitsInCarry(List.of(new ItemStack(Items.COBBLESTONE, 128))), "Oversized loot was counted as one slot");
        a.inventory().setItem(RuinAndroid.CARRY_START + 3, ItemStack.EMPTY);
        helper.assertTrue(a.fitsInCarry(List.of(new ItemStack(Items.COBBLESTONE, 128))), "Two stacks should fit in two slots");
        a.discard();
        helper.succeed();
    }
}
