package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.androids;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.floor;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.station;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.worker;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.CHEST;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.CONSOLE;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.DELIVERY;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.RACK;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.SUPPLY;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.TABLE;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.delivered;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.procedureCard;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.recipeCard;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.workshop;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.work.ProcedureStep;
import io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkCapacity;
import io.github.genichimaruo.singulo.android.work.WorkConsoleView;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 作業計画、資材口の優先順位、作業者の割り当てと自動発注。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidWorkOrderGameTests {
    private static final String EMPTY = "empty";

    private AndroidWorkOrderGameTests() {}

    /** 2つ目の資材口（隣にチェスト）。指令台から遠い隅に置き、指令台につなぐ。 */
    private static final BlockPos SUPPLY2 = new BlockPos(6, 1, 5), CHEST2 = new BlockPos(6, 1, 6);

    private static io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity secondPort(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.setBlock(SUPPLY2, SinguloBlocks.ANDROID_SUPPLY_PORT.get());
        helper.setBlock(CHEST2, net.minecraft.world.level.block.Blocks.CHEST);
        ItemStack link = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(link, level, helper.absolutePos(CONSOLE),
                SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity port = helper.getBlockEntity(SUPPLY2);
        port.useItem(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), link, net.minecraft.world.InteractionHand.MAIN_HAND);
        return port;
    }

    private static int countIn(GameTestHelper helper, BlockPos chestPos, net.minecraft.world.item.Item item) {
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(chestPos);
        int n = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            n += chest.getItem(i).is(item) ? chest.getItem(i).getCount() : 0;
        }
        return n;
    }

    /** 資材口の優先の取り出し: 登録した資材口から先に取る（近くの資材口にも同じ物があっても）。登録は保存しても残る。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void supplyPortTakePriority(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var port = secondPort(helper);
        var planks = net.minecraft.world.item.Items.OAK_PLANKS;
        port.entries().setItem(0, new ItemStack(planks));
        port.cycleMode(0);                                                  // 両方 → 取り出し
        helper.assertTrue(port.priority(new ItemStack(planks), true) == 9 && port.priority(new ItemStack(planks), false) == 0,
                "取り出しだけの登録の優先度が合わない");
        var tag = port.saveWithoutMetadata(helper.getLevel().registryAccess());
        port.entries().setItem(0, ItemStack.EMPTY);
        port.loadWithComponents(tag, helper.getLevel().registryAccess());
        helper.assertTrue(port.priority(new ItemStack(planks), true) == 9, "優先の登録が保存されない");
        net.minecraft.world.level.block.entity.ChestBlockEntity near = helper.getBlockEntity(CHEST);
        near.setItem(1, new ItemStack(planks, 4));
        net.minecraft.world.level.block.entity.ChestBlockEntity far = helper.getBlockEntity(CHEST2);
        far.setItem(0, new ItemStack(planks, 4));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(net.minecraft.world.item.Items.STICK), 4,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 4, "棒が4本届かない");
            helper.assertTrue(countIn(helper, CHEST2, planks) == 2 && countIn(helper, CHEST, planks) == 4,
                    "優先の資材口から板材を取らない（近く " + countIn(helper, CHEST, planks) + "、優先 " + countIn(helper, CHEST2, planks) + "）");
            a.discard();
        });
    }

    /**
     * 取り出しの優先は、寿命の短い順より先: 近くの資材口に使いかけの時間結晶触媒、優先を登録した資材口に新品があれば、
     * 優先した資材口の新品を使う（使いかけは残る）。
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void supplyPortPriorityBeatsShortLife(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var port = secondPort(helper);
        var level = helper.getLevel();
        var catalyst = item("time_crystal_catalyst");
        port.entries().setItem(0, new ItemStack(catalyst));
        BlockPos at = new BlockPos(0, 1, 3);
        helper.setBlock(at, SinguloBlocks.MACHINES.get(io.github.genichimaruo.singulo.machine.MachineType.PRECISION_ASSEMBLER).get());
        io.github.genichimaruo.singulo.machine.MachineBlockEntity m = helper.getBlockEntity(at);
        helper.onEachTick(() -> m.energy().setEnergy(m.energy().getMaxEnergyStored()));
        int max = io.github.genichimaruo.singulo.item.UsesHelper.get(new ItemStack(catalyst)).max();
        ItemStack worn = new ItemStack(catalyst);
        worn.set(io.github.genichimaruo.singulo.registry.SinguloComponents.USES.get(),
                new io.github.genichimaruo.singulo.item.UsesData(max - 40_000, max, 0));
        net.minecraft.world.level.block.entity.ChestBlockEntity near = helper.getBlockEntity(CHEST);
        near.setItem(1, worn);
        near.setItem(2, new ItemStack(item("optical_lattice_substrate")));
        near.setItem(3, new ItemStack(item("steel_plate"), 2));
        net.minecraft.world.level.block.entity.ChestBlockEntity far = helper.getBlockEntity(CHEST2);
        far.setItem(0, new ItemStack(catalyst));
        ItemStack loc = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(loc, level, helper.absolutePos(at),
                level.getBlockState(helper.absolutePos(at)).getBlock());
        java.util.List<ItemStack> in = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        in.set(0, new ItemStack(item("optical_lattice_substrate")));
        in.set(1, new ItemStack(item("steel_plate"), 2));
        in.set(2, new ItemStack(catalyst));
        ItemStack card = new ItemStack(item("recipe_card"));
        io.github.genichimaruo.singulo.android.work.RecipeData.processing(in, new ItemStack(item("time_crystal_module")), List.of(),
                ItemStack.EMPTY).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS, loc);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS + 1, card);
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(item("time_crystal_module")), 1,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, item("time_crystal_module")) == 1, "モジュールが届かない");
            helper.assertTrue(countIn(helper, CHEST2, catalyst) == 0, "優先した資材口の新品を使わない");
            boolean wornLeft = false;
            for (int i = 0; i < near.getContainerSize(); i++) {
                wornLeft |= near.getItem(i).is(catalyst) && io.github.genichimaruo.singulo.item.UsesHelper.remaining(near.getItem(i)) == 40_000;
            }
            helper.assertTrue(wornLeft, "優先していない資材口の使いかけを使った");
            a.discard();
        });
    }

    /** 資材口の優先の返却: 余った物は、登録した資材口へ戻す（近くの資材口ではなく）。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void supplyPortReturnPriority(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var port = secondPort(helper);
        var stick = net.minecraft.world.item.Items.STICK;
        port.entries().setItem(0, new ItemStack(stick));
        port.cycleMode(0);
        port.cycleMode(0);                                                  // 両方 → 取り出し → 返却
        net.minecraft.world.level.block.entity.ChestBlockEntity near = helper.getBlockEntity(CHEST);
        near.setItem(1, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 2));
        BladeAndroid a = worker(helper, false);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(stick), 2,
                List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            helper.assertTrue(delivered(helper, stick) == 2, "棒が2本届かない");
            helper.assertTrue(countIn(helper, CHEST2, stick) == 2 && countIn(helper, CHEST, stick) == 0,
                    "余った棒を優先の資材口へ戻さない（近く " + countIn(helper, CHEST, stick) + "、優先 " + countIn(helper, CHEST2, stick) + "）");
            a.discard();
        });
    }

    /** 素材が足りない注文は、計算で止まる（原木1本では棒16本は作れない）。在庫で足りれば作れる。 */
    @GameTest(template = EMPTY)
    public static void workPlanNeedsMaterials(GameTestHelper helper) {
        var console = workshop(helper, 1);
        ItemStack stick = new ItemStack(net.minecraft.world.item.Items.STICK);
        var short_ = console.plan(stick, 16);
        helper.assertFalse(short_.ok(), "素材が足りないのに作れることになった");
        var ok = console.plan(stick, 8);
        helper.assertTrue(ok.ok() && ok.steps.size() == 2, "原木1本から棒8本の工程が2つにならない: " + ok.steps.size());
        helper.succeed();
    }

    /** 「新規」の注文: 在庫にある完成品は使わず、注文した数を新しく作る（在庫を使う注文なら、在庫だけで足りる）。 */
    @GameTest(template = EMPTY)
    public static void workOrderFreshIgnoresFinishedStock(GameTestHelper helper) {
        var console = workshop(helper, 1);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.STICK, 4));
        ItemStack stick = new ItemStack(net.minecraft.world.item.Items.STICK);
        var fromStock = console.plan(stick, 4);
        helper.assertTrue(fromStock.ok() && fromStock.steps.isEmpty(), "在庫の棒4本で足りるのに、作る工程がある: " + fromStock.steps.size());
        var fresh = console.plan(stick, 4, true);
        helper.assertTrue(fresh.ok() && fresh.steps.size() == 2, "新規なのに、在庫の棒を使った（工程の数: " + fresh.steps.size() + "）");
        helper.succeed();
    }

    /** アンドロイドを選ばずに注文すると、作業量に見合う人数だけ招集する（作業台1つの小さな注文に、3体のうち1体だけ）。 */
    @GameTest(template = EMPTY)
    public static void workConsoleRecruitsOnlyNeeded(GameTestHelper helper) {
        var console = workshop(helper, 2);
        List<BladeAndroid> crew = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
            a.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
            a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + i, 1, 2))));
            helper.getLevel().addFreshEntity(a);
            crew.add(a);
        }
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        // Other concurrently running fixtures may also have unowned guards in range.
        var candidates = console.candidates(player);
        helper.assertTrue(candidates.containsAll(crew), "用意した3体が選べる候補にならない");
        var error = console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 8, List.of(), helper.absolutePos(DELIVERY));
        helper.assertTrue(error == null, "注文できない: " + (error == null ? "" : error.getString()));
        var order = console.orders().get(0);
        long working = order.workers.stream().map(id -> helper.getLevel().getEntity(id))
                .filter(e -> e instanceof RuinAndroid a && a.isWorking()).count();
        helper.assertTrue(order.workers.size() == 1 && working == 1, "必要以上に招集した: 受け持ち " + order.workers.size() + " / 作業中 " + working);
        // 画面で「自動」（だれも選ばない）にすると、選べる候補をみな送ってくる。そのときも必要な数だけ
        console.cancel(order.id, null);
        var error2 = console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 8,
                crew.stream().map(RuinAndroid::getUUID).toList(), true, helper.absolutePos(DELIVERY));
        helper.assertTrue(error2 == null, "自動で注文できない: " + (error2 == null ? "" : error2.getString()));
        var auto = console.orders().get(console.orders().size() - 1);
        helper.assertTrue(auto.workers.size() == 1, "自動の注文で、候補を全員招集した: " + auto.workers.size());
        crew.forEach(RuinAndroid::discard);
        helper.succeed();
    }

    /** Automatic recruitment must retain the distant backpack worker needed by a six-stack cake recipe. */
    @GameTest(template = EMPTY)
    public static void workConsoleAutoKeepsCapableWorker(GameTestHelper helper) {
        var console = workshop(helper, 0);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        for (int i = 0; i < 3; i++) chest.setItem(i, new ItemStack(Items.MILK_BUCKET));
        chest.setItem(3, new ItemStack(Items.SUGAR, 2));
        chest.setItem(4, new ItemStack(Items.EGG));
        chest.setItem(5, new ItemStack(Items.WHEAT, 3));
        var grid = List.of(new ItemStack(Items.MILK_BUCKET), new ItemStack(Items.MILK_BUCKET), new ItemStack(Items.MILK_BUCKET),
                new ItemStack(Items.SUGAR), new ItemStack(Items.EGG), new ItemStack(Items.SUGAR),
                new ItemStack(Items.WHEAT), new ItemStack(Items.WHEAT), new ItemStack(Items.WHEAT));
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        rack.items().setStackInSlot(3, recipeCard(helper, grid, new ItemStack(Items.CAKE)));
        BladeAndroid small = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        BladeAndroid capable = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        for (BladeAndroid a : List.of(small, capable)) {
            a.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
            a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(a == small ? new BlockPos(1, 1, 0) : new BlockPos(6, 1, 6))));
            helper.getLevel().addFreshEntity(a);
        }
        capable.inventory().setItem(RuinAndroid.SLOT_BACKPACK, new ItemStack(item("android_backpack_upgrade")));
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        for (boolean gui : List.of(false, true)) {
            var ids = gui ? List.of(small.getUUID(), capable.getUUID()) : List.<java.util.UUID>of();
            var error = console.start(player, new ItemStack(Items.CAKE), 1, ids, gui, helper.absolutePos(DELIVERY));
            helper.assertTrue(error == null, "Cake order rejected before recruitment: " + error);
            var order = console.orders().get(console.orders().size() - 1);
            if (gui) {
                // Explicit GUI candidates isolate the closest-small / distant-capable regression.
                helper.assertTrue(order.workers.contains(capable.getUUID()), "Automatic recruitment discarded the only capable worker");
            } else {
                // Empty IDs deliberately discover all nearby guards, including other fixtures.
                helper.assertTrue(order.workers.stream().allMatch(id ->
                                helper.getLevel().getEntity(id) instanceof RuinAndroid a && a.carryCapacity() >= 6),
                        "Automatic recruitment selected a worker unable to carry the six cake input stacks");
            }
            helper.assertTrue(order.workers.size() == 1, "Cake requires only its capable worker, not extra idle workers");
            console.cancel(order.id, null);
        }
        small.discard();
        capable.discard();
        helper.succeed();
    }

    /** The console preview and recruitment agree about which procedures can be shared. */
    @GameTest(template = EMPTY)
    public static void workCrewCoversSeparateStepsButCannotSplitOneStep(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var reg = helper.getLevel().registryAccess();
        var miner = worker(helper, true);
        var feller = worker(helper, false);
        feller.inventory().setItem(RuinAndroid.SLOT_FELLING, new ItemStack(item("android_felling_upgrade")));
        var ids = List.of(miner.getUUID(), feller.getUUID());
        var cobble = new ItemStack(Items.COBBLESTONE);
        var target = new ItemStack(Items.OAK_LOG);
        var pos = helper.absolutePos(TABLE);
        var mine = new ProcedureStep(ProcedureStep.MINE, pos, pos, ItemStack.EMPTY);
        var fell = new ProcedureStep(ProcedureStep.FELL, pos, pos, ItemStack.EMPTY);
        var insert = new ProcedureStep(ProcedureStep.INSERT, pos, null, cobble);
        RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        int cardSlot = RecipeRackBlockEntity.COLS * 3 + 1;
        procedureCard(helper, List.of(mine), cobble);
        rack.items().setStackInSlot(cardSlot + 1, rack.items().extractItem(cardSlot, 1, false));
        procedureCard(helper, List.of(insert, fell), target);

        var plan = WorkConsoleView.plan(console, console.preview(player, target, 1, true), reg);
        var view = WorkConsoleView.build(console, player, plan);
        var workers = view.getList("androids", net.minecraft.nbt.Tag.TAG_COMPOUND).stream().map(t -> (CompoundTag) t)
                .filter(t -> ids.contains(t.getUUID("id"))).map(WorkCapacity::load).toList();
        var steps = plan.getList("requirements", net.minecraft.nbt.Tag.TAG_COMPOUND).stream()
                .map(t -> WorkCapacity.load((CompoundTag) t)).toList();
        helper.assertTrue(workers.size() == 2 && steps.size() == 2 && WorkCapacity.coversSteps(workers, steps)
                && workers.stream().noneMatch(w -> WorkCapacity.coversSteps(List.of(w), steps)), "Preview lost the division of work");
        helper.assertTrue(console.start(player, target, 1, ids, true, pos, true) == null
                && console.orders().getFirst().workers.containsAll(ids), "Automatic recruitment dropped a required specialist");
        console.cancel(console.orders().getFirst().id, null);

        procedureCard(helper, List.of(mine, fell), target);
        var combined = WorkConsoleView.plan(console, console.preview(player, target, 1, true), reg)
                .getList("requirements", net.minecraft.nbt.Tag.TAG_COMPOUND);
        helper.assertTrue(combined.size() == 1 && !WorkCapacity.coversSteps(workers, List.of(WorkCapacity.load(combined.getCompound(0))))
                && console.start(player, target, 1, ids, false, pos, true) != null, "Two workers split a single procedure");
        feller.inventory().setItem(RuinAndroid.SLOT_MINING, new ItemStack(item("android_mining_upgrade")));
        helper.assertTrue(console.start(player, target, 1, List.of(feller.getUUID()), false, pos, true) == null,
                "One worker with both upgrades could not take the combined procedure");
        miner.discard();
        feller.discard();
        helper.succeed();
    }

    /** A delivery from stock still needs a courier who can carry the item. */
    @GameTest(template = EMPTY)
    public static void stockOnlyDeliveryRecruitsWorkerWithAnEmptySlot(GameTestHelper helper) {
        var console = workshop(helper, 1);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var full = worker(helper, false);
        var free = worker(helper, false);
        full.moveTo(Vec3.atCenterOf(console.getBlockPos()));
        for (int slot : full.carrySlots()) full.inventory().setItem(slot, new ItemStack(Items.DIRT, 64));
        var target = new ItemStack(Items.OAK_LOG);
        var port = helper.absolutePos(DELIVERY);
        var view = WorkConsoleView.plan(console, console.preview(player, target, 1, false), helper.getLevel().registryAccess());
        helper.assertTrue(full.freeCarry() == 0 && view.getInt("steps") == 0
                && view.getList("requirements", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getInt("slots") == 1,
                "A stock-only physical delivery must require one item slot");
        helper.assertTrue(console.start(player, target, 1, List.of(full.getUUID()), false, port) != null,
                "An android with no free slots took a stock delivery");
        helper.assertTrue(console.start(player, target, 1, List.of(full.getUUID(), free.getUUID()), true, port) == null
                && console.orders().getFirst().workers.equals(java.util.Set.of(free.getUUID())), "The only capable courier was not chosen");
        full.discard();
        free.discard();
        helper.succeed();
    }

    /**
     * 登録した注文（在庫を保つ）: 素材置き場の板材（1枚）が4枚を下回っているので、指令台が自分で注文し、原木から作って素材置き場へ入れる
     * （今ある板材を予約するだけで終わらせない）。
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void standingOrderKeepsStock(GameTestHelper helper) {
        var console = workshop(helper, 2);
        net.minecraft.world.level.block.entity.ChestBlockEntity seed = helper.getBlockEntity(CHEST);
        seed.setItem(5, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS));
        BladeAndroid a = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var error = console.register(player, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS), 4,
                io.github.genichimaruo.singulo.android.work.StandingOrder.KEEP, null, List.of(a.getUUID()));   // 並んで動くほかのテストのアンドロイドを巻き込まない
        helper.assertTrue(error == null, "登録できない: " + (error == null ? "" : error.getString()));
        helper.succeedWhen(() -> {
            net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
            int planks = 0;
            for (int i = 0; i < chest.getContainerSize(); i++) {
                if (chest.getItem(i).is(net.minecraft.world.item.Items.OAK_PLANKS)) {
                    planks += chest.getItem(i).getCount();
                }
            }
            helper.assertTrue(planks >= 4, "板材が素材置き場に4枚そろわない: " + planks);
            helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
            helper.assertFalse(a.isWorking(), "注文が終わっても作業中のまま");
            a.discard();
        });
    }

    /** 登録した注文（信号で1回）: 信号が入るまでは注文せず、入ったら1回だけ注文して、納品口へ届ける。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void standingOrderOnPulse(GameTestHelper helper) {
        var console = workshop(helper, 2);
        BladeAndroid a = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        console.register(player, new ItemStack(net.minecraft.world.item.Items.STICK), 4,
                io.github.genichimaruo.singulo.android.work.StandingOrder.PULSE, helper.absolutePos(DELIVERY), List.of(a.getUUID()));   // 並んで動くほかのテストのアンドロイドを巻き込まない
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(console.orders().isEmpty(), "信号がないのに注文した");
            console.onSignal(true);
            console.onSignal(false);
            helper.succeedWhen(() -> {
                helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 4, "棒が4本届かない");
                helper.assertTrue(console.orders().isEmpty(), "注文が終わらない");
                a.discard();
            });
        });
    }

    /** 満杯の納品箱へ少しずつ届けても、製作の余りを注文数に足さない。 */
    @GameTest(template = EMPTY)
    public static void partialDeliveryKeepsSurplus(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var planks = net.minecraft.world.item.Items.OAK_PLANKS;
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        chest.setItem(0, new ItemStack(planks, 3));
        BladeAndroid a = worker(helper, false);
        a.setNoAi(true);
        var error = console.start(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), new ItemStack(planks), 3, List.of(a.getUUID()), null);
        helper.assertTrue(error == null, "在庫の納品を注文できない");
        var job = console.requestJob(a);
        var pickups = console.planPickup(job, a.blockPosition());
        helper.assertTrue(pickups != null, "受け取りを計画できない");
        for (var pickup : pickups) {
            helper.assertTrue(console.fetchAt(a, job, pickup), "予約した板材を取れない");
        }
        a.addToCarry(new ItemStack(planks)); // 同じ種類の製作の余り
        for (int i = 0; i < console.outbox().getContainerSize(); i++) {
            console.outbox().setItem(i, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        }
        console.outbox().setItem(0, new ItemStack(planks, 63));
        helper.assertFalse(console.deliver(a, job), "1個だけで納品完了になった");
        CompoundTag controller = console.saveWithFullMetadata(helper.getLevel().registryAccess());
        console.loadWithComponents(controller, helper.getLevel().registryAccess());
        helper.assertTrue(console.orders().getFirst().deliverInProgress == 2, "再読込で未納品数を失った");
        console.outbox().setItem(0, new ItemStack(planks, 63));
        helper.assertFalse(console.deliver(a, job), "2個だけで納品完了になった");
        console.outbox().setItem(0, ItemStack.EMPTY);
        helper.assertTrue(console.deliver(a, job), "残り1個の納品が終わらない");
        helper.assertTrue(console.outbox().getItem(0).getCount() == 1, "最後に残数を超えて納品した");
        helper.assertTrue(console.orders().getFirst().delivered == 3, "納品数が注文と違う");
        int surplus = 0;
        for (int slot : a.carrySlots()) {
            if (a.inventory().getItem(slot).is(planks)) {
                surplus += a.inventory().getItem(slot).getCount();
            }
        }
        helper.assertTrue(surplus == 1, "製作の余りが持ち物に残らない");
        console.complete(job);
        helper.assertTrue(console.orders().isEmpty(), "納品後に注文が終わらない");
        a.discard();
        helper.succeed();
    }

    /** 流体の計算結果は、見本の個数ではなくmBで製作数と余りを表示する。 */
    @GameTest(template = EMPTY)
    public static void fluidPlanUsesMillibuckets(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        ItemStack water = io.github.genichimaruo.singulo.android.work.FluidSamples.of(
                new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000));
        ItemStack card = new ItemStack(item("recipe_card"));
        var step = new io.github.genichimaruo.singulo.android.work.ProcedureStep(
                io.github.genichimaruo.singulo.android.work.ProcedureStep.EXTRACT, helper.absolutePos(TABLE), null, water);
        io.github.genichimaruo.singulo.android.work.RecipeData.procedure(List.of(step.recordedIn(level)), water).write(card, level.registryAccess());
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        rack.items().setStackInSlot(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity.COLS * 3 + 1, card);
        var plan = console.plan(io.github.genichimaruo.singulo.android.work.FluidSamples.key(water), 1500);
        helper.assertTrue(plan.ok(), "流体の計画を作れない");
        var view = io.github.genichimaruo.singulo.android.work.WorkConsoleView.plan(console, plan, level.registryAccess());
        var made = view.getList("crafted", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        helper.assertTrue(made.getLong("count") == 2000 && made.getLong("surplus") == 500, "mBで表示していない");
        helper.succeed();
    }

    /** 止まっている理由: 電力のないステーションで充電しようとすると、「ステーションの電力が足りない」を出す。電力が戻れば消える。 */
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void stallShowsStationOutOfPower(GameTestHelper helper) {
        floor(helper);
        AndroidStationBlockEntity s = station(helper, 1);
        boolean[] drained = {false}, seen = {false};
        helper.onEachTick(() -> {
            List<RuinAndroid> list = androids(helper);
            if (list.isEmpty() || !list.get(0).printed()) {
                return;
            }
            RuinAndroid a = list.get(0);
            if (!drained[0]) {
                // 印刷できたら、ステーションの電力とアンドロイドの充電を空にする
                drained[0] = true;
                s.energy().setEnergy(0);
                CompoundTag saved = a.saveWithoutId(new CompoundTag());
                saved.putInt("charge", 0);
                a.load(saved);
            } else if (!seen[0] && a.stall() == RuinAndroid.STALL_NO_POWER) {
                seen[0] = true;
                s.energy().setEnergy(AndroidStationBlockEntity.CAPACITY);     // 電力を戻す
            }
        });
        helper.succeedWhen(() -> {
            List<RuinAndroid> list = androids(helper);
            helper.assertTrue(seen[0], "電力のないステーションで、止まっている理由が出ない: "
                    + list.stream().map(a -> "state=" + a.state() + " stall=" + a.stall() + " charge=" + a.charge()).toList());
            RuinAndroid a = list.get(0);
            helper.assertTrue(a.charge() > 0 && a.stall() == RuinAndroid.STALL_NONE, "電力が戻っても理由が消えない: " + a.stall()
                    + " charge=" + a.charge() + " state=" + a.state());
            list.forEach(RuinAndroid::discard);
        });
    }

    /**
     * 計画の持ち物の見積もり: 副産物も記録した数ずつ数え、1回ずつ作るあいだ一度も枠を超えない一番多い回数を選ぶ（決まった数の枠を
     * 空けておかない。1回多くすると、途中のどこかであふれる）。
     */
    @GameTest(template = EMPTY)
    public static void planCountsByproductsExactly(GameTestHelper helper) throws Exception {
        java.util.List<ItemStack> grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(net.minecraft.world.item.Items.RAW_IRON));
        var recipe = new io.github.genichimaruo.singulo.android.work.RecipeData(
                io.github.genichimaruo.singulo.android.work.RecipeData.MODE_PROCESSING, grid,
                new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), List.of(new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 3)));
        var max = io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity.class.getDeclaredMethod("maxCrafts",
                io.github.genichimaruo.singulo.android.work.RecipeData.class, int.class, long.class);
        max.setAccessible(true);
        int slots = 5;
        long k = (long) max.invoke(null, recipe, slots, 10_000L);
        java.util.function.LongUnaryOperator peak = n -> {
            long worst = 0;
            for (long d = 0; d <= n; d++) {
                worst = Math.max(worst, (n - d + 63) / 64 + (d + 63) / 64 + (3 * d + 63) / 64);   // 原鉄の残り・インゴット・丸石
            }
            return worst;
        };
        helper.assertTrue(k > 0 && peak.applyAsLong(k) <= slots, "選んだ回数で途中にあふれる: " + k + " 回で " + peak.applyAsLong(k));
        helper.assertTrue(peak.applyAsLong(k + 1) > slots, "枠を使い切っていない（あと1回作れる）: " + k);
        helper.succeed();
    }

    /** 許可証から外された人の棚・納品口を閉じ、他人の指令台への付け替えも拒否する。 */
    @GameTest(template = EMPTY)
    public static void workLinksEnforcePermissionChanges(GameTestHelper helper) {
        var console = workshop(helper, 0);
        var level = helper.getLevel();
        var owner = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var friend = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var stranger = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        friend.moveTo(Vec3.atCenterOf(helper.absolutePos(SUPPLY)));
        console.setOwner(owner.getUUID());
        ItemStack permit = new ItemStack(item("shield_permit"));
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, owner);
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, friend);
        console.permit().setStackInSlot(0, permit);
        io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity rack = helper.getBlockEntity(RACK);
        io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity port = helper.getBlockEntity(DELIVERY);
        var rackMenu = new io.github.genichimaruo.singulo.android.work.RecipeRackMenu(1, friend.getInventory(), helper.absolutePos(RACK), rack.items());
        var portMenu = new io.github.genichimaruo.singulo.android.work.DeliveryPortMenu(2, friend.getInventory(), helper.absolutePos(DELIVERY),
                new net.minecraft.world.SimpleContainer(io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity.SLOTS));
        helper.assertTrue(rackMenu.stillValid(friend) && portMenu.stillValid(friend), "登録者が棚・納品口を使えない");
        BlockPos other = new BlockPos(5, 1, 5);
        helper.setBlock(other, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity otherConsole = helper.getBlockEntity(other);
        otherConsole.setOwner(stranger.getUUID());
        ItemStack link = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(link, level, helper.absolutePos(other),
                SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        rack.useItem(stranger, link, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(helper.absolutePos(CONSOLE).equals(rack.console()), "他人の棚を自分の指令台につなぎ替えた");
        ItemStack ownerOnly = new ItemStack(item("shield_permit"));
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(ownerOnly, owner);
        console.permit().setStackInSlot(0, ownerOnly);
        helper.assertFalse(rackMenu.stillValid(friend), "権限を外された後も棚が使える");
        helper.assertFalse(portMenu.stillValid(friend), "権限を外された後も納品口が使える");
        portMenu.rename(friend, "not allowed");
        helper.assertTrue(port.name().isEmpty(), "権限を外された後も納品口の名前を変えられる");
        CompoundTag linkedSave = rack.saveWithFullMetadata(level.registryAccess());
        helper.setBlock(CONSOLE, net.minecraft.world.level.block.Blocks.AIR);
        rack.loadWithComponents(linkedSave, level.registryAccess()); // 棚が未読込の間に指令台が壊された場合
        helper.assertTrue(rack.mayOperate(stranger) && rack.console() == null, "壊れた指令台へのリンクで締め出された");
        helper.succeed();
    }
}
