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
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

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
        io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, SUPPLY2);
        port.useItem(io.github.genichimaruo.singulo.test.harness.TestScope.player(helper), link, net.minecraft.world.InteractionHand.MAIN_HAND);
        return port;
    }

    private static int countIn(GameTestHelper helper, BlockPos chestPos, net.minecraft.world.item.Item item) {
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, chestPos);
        int n = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            n += chest.getItem(i).is(item) ? chest.getItem(i).getCount() : 0;
        }
        return n;
    }

    /** 資材口の優先の取り出し: 登録した資材口から先に取る（近くの資材口にも同じ物があっても）。登録は保存しても残る。 */

    /**
     * 取り出しの優先は、寿命の短い順より先: 近くの資材口に使いかけの時間結晶触媒、優先を登録した資材口に新品があれば、
     * 優先した資材口の新品を使う（使いかけは残る）。
     */

    /** 資材口の優先の返却: 余った物は、登録した資材口へ戻す（近くの資材口ではなく）。 */

    /** 素材が足りない注文は、計算で止まる（原木1本では棒16本は作れない）。在庫で足りれば作れる。 */

    /** 「新規」の注文: 在庫にある完成品は使わず、注文した数を新しく作る（在庫を使う注文なら、在庫だけで足りる）。 */

    /** アンドロイドを選ばずに注文すると、作業量に見合う人数だけ招集する（作業台1つの小さな注文に、3体のうち1体だけ）。 */

    /** Automatic recruitment must retain the distant backpack worker needed by a six-stack cake recipe. */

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
        RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(helper, RACK);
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
                && console.orders().get(0).workers.containsAll(ids), "Automatic recruitment dropped a required specialist");
        console.cancel(console.orders().get(0).id, null);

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
                && console.orders().get(0).workers.equals(java.util.Set.of(free.getUUID())), "The only capable courier was not chosen");
        full.discard();
        free.discard();
        helper.succeed();
    }

    /**
     * 登録した注文（在庫を保つ）: 素材置き場の板材（1枚）が4枚を下回っているので、指令台が自分で注文し、原木から作って素材置き場へ入れる
     * （今ある板材を予約するだけで終わらせない）。
     */

    /** 登録した注文（信号で1回）: 信号が入るまでは注文せず、入ったら1回だけ注文して、納品口へ届ける。 */

    /** 満杯の納品箱へ少しずつ届けても、製作の余りを注文数に足さない。 */

    /** 流体の計算結果は、見本の個数ではなくmBで製作数と余りを表示する。 */

    /** 止まっている理由: 電力のないステーションで充電しようとすると、「ステーションの電力が足りない」を出す。電力が戻れば消える。 */

    /**
     * 計画の持ち物の見積もり: 副産物も記録した数ずつ数え、1回ずつ作るあいだ一度も枠を超えない一番多い回数を選ぶ（決まった数の枠を
     * 空けておかない。1回多くすると、途中のどこかであふれる）。
     */

    /** 許可証から外された人の棚・納品口を閉じ、他人の指令台への付け替えも拒否する。 */
}
