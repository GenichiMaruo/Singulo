package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.STATION;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.androids;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.floor;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.station;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.worker;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.DELIVERY;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.delivered;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.workshop;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidLaser;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 護衛・巡回・迎撃と、ステーションや許可証による指示。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidGuardGameTests {
    private static final String EMPTY = "empty";

    private AndroidGuardGameTests() {}

    /** 護衛はプレイヤーの攻撃で傷つかず、ふつうのダメージでは傷つく。体力はコンパレーターに出る。 */

    /** 護衛の技はボス・中立の動物・村人・プレイヤーに当たらず、敵対モブには当たる。遺構の技は仲間以外に当たる。 */

    /** 出した護衛がいなくなっても、光柱は村人を傷つけず、敵対モブだけを傷つける。 */

    /**
     * 許可証にだれかが登録されていれば、護衛は許可証に載っていない人を敵とみなす（狙う・技が当たる・味方ではない・ダメージを受ける）。
     * 持ち主・登録者・クリエイティブの人は対象外。許可証がなければ、だれも敵とみなさない。
     */

    /**
     * 許可証: 持ち主と登録した人だけが操作でき、追従する人を登録した人から選べる。
     * 追従中「ついていくだけ」なら敵を狙わず、「護衛する」なら狙う。
     */

    /** 許可証から外された人は、開いていたアンドロイドの画面でも、名前の変更・解体・持ち物の出し入れができない。持ち主はできる。 */

    /** アンドロイドの画面で「追従のみ／追従・護衛」を切り替えると、ステーションの設定も変わり、上書きで戻らない。 */

    /** 巡回路の欄に作業位置カード（床のブロック）を置く。 */
    private static void routeCard(GameTestHelper helper, AndroidStationBlockEntity s, int index, BlockPos floor) {
        ItemStack card = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(card, helper.getLevel(), helper.absolutePos(floor),
                helper.getLevel().getBlockState(helper.absolutePos(floor)).getBlock());
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_ROUTE + index, card);
    }

    /** 巡回: 巡回路の2つの地点を、順に回る（どちらの上にも立つ）。 */

    /**
     * 経路の決まり: 巡回の地点（東の帯の中）へ向かうとき、帯（対象範囲）に入るので経由地点（帯の南の端）を通り、
     * そのあいだ進入禁止ゾーン（ステーションと帯のあいだの列。南の端だけ空いている）に入らない。
     */

    /** 拠点の暮らし: 昼、手の空いた護衛は、ステーションのそばの階段に座る（座れる物がなければ地面に。ほかに掃く仕草などもする）。
     * 迎撃モードは暮らしをしないので、巡回路のない巡回モード（ステーションのそばで待つ）で確かめる。 */

    /** 拠点の暮らし: しばらく落ちたままの物を拾って、そばのチェストへしまう。 */

    /** 迎撃モード: 手の空いた護衛は暮らし（座るなど）をせず、1体はステーションの上、もう1体はすぐ横で待つ。 */

    /** 範囲カード: 2つの角を記録すると、その範囲になる。 */

    /** 巡回中に敵の群れ（5体）を見つけたら、ステーションがレッドストーン信号を出し、記録に残す。倒した相手も記録に残る。 */

    /** 手が空いていてステーションの近くにいれば、充電が減っているときは自分で戻って満タンにする。 */

    /** 作業中に襲われたら、襲ってきた相手を迎え撃ち、片付けたら作業に戻って注文を終える。 */

    /**
     * 技の光が本体から離れて届く個体は、技の間だけ描画の箱が広がる（本体が画面の外でも、画面に入った技の光が描かれる）。
     * 斬撃の軌跡・鞭と叩きつけの衝撃波・突き・斧の衝撃波の先まで入り、ふだんは広がらない。
     */

    @GameTest(template = EMPTY, timeoutTicks = 240)
    public static void interceptGuardReturnsFromAdjacentPlatform(GameTestHelper helper) {
        floor(helper);
        station(helper, 1);
        Vec3 dock = Vec3.atBottomCenterOf(helper.absolutePos(STATION).above());
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid guard = androids(helper).get(0);
            helper.setBlock(STATION.east(), net.minecraft.world.level.block.Blocks.STONE);
            guard.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(STATION.east().above())));
            guard.setDeltaMovement(Vec3.ZERO);
            guard.getNavigation().stop();
            helper.runAfterDelay(90, () -> {
                helper.assertTrue(guard.position().distanceToSqr(dock) < 0.1 && guard.onGround(),
                        "迎撃待機中の護衛が台の上に戻らない: " + guard.position().subtract(dock));
                guard.discard();
                helper.succeed();
            });
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 1300, batch = "guard_narrow_aisle")
    public static void interceptGuardsPassInNarrowAisle(GameTestHelper helper) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateFixture(helper, 2);
        floor(helper);
        BlockPos other = STATION.east(4);
        station(helper, 1);
        station(helper, other, 1);
        for (int z : new int[]{STATION.getZ() - 1, STATION.getZ() + 1}) {
            for (BlockPos p : BlockPos.betweenClosed(0, 1, z, 7, 4, z)) {
                helper.setBlock(p, net.minecraft.world.level.block.Blocks.STONE);
            }
        }
        BlockPos first = helper.absolutePos(STATION), second = helper.absolutePos(other);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            RuinAndroid b = helper.getLevel().getEntitiesOfClass(RuinAndroid.class, new AABB(second).inflate(3),
                    peer -> second.equals(peer.home())).get(0);
            a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(other.west())));
            b.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(STATION.east())));
            // 低速では正面からの押し返しが歩く速度に勝つ。
            for (RuinAndroid guard : List.of(a, b)) {
                guard.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0.08);
            }
            a.setDeltaMovement(Vec3.ZERO);
            b.setDeltaMovement(Vec3.ZERO);
            if (Boolean.getBoolean("singulo.traceNarrowAisle")) {
                for (int delay : new int[]{1, 5, 10, 15, 20, 30, 40, 80, 160, 300, 450, 600, 900, 1100}) {
                    helper.runAfterDelay(delay, () -> Singulo.LOGGER.info("NARROW {}: homes={} / {}, a={} path={} state={} b={} path={} state={}",
                            delay, first.above(), second.above(), a.position(), a.getNavigation().getTargetPos(), a.state(),
                            b.position(), b.getNavigation().getTargetPos(), b.state()));
                }
            }
            helper.succeedWhen(() -> {
                helper.assertTrue(a.blockPosition().equals(first.above()) && b.blockPosition().equals(second.above()),
                        "狭い通路ですれ違って各自の台に戻れない: " + a.position() + ", " + b.position());
                a.discard();
                b.discard();
            });
        });
    }

    // 隣のテストの後片付けが、よける相手を消すことがあるので、1つずつ走らせる
    @GameTest(template = EMPTY, batch = "guard_detour_1", timeoutTicks = 360)
    public static void returningGuardWalksAroundStationaryAlly(GameTestHelper helper) {
        walksAroundAlly(helper, 2);
    }

    /** 歩き出した所のすぐ先に仲間がいても、引いたばかりの経路のまま仲間の中を通り抜けない。 */
    @GameTest(template = EMPTY, batch = "guard_detour_2", timeoutTicks = 360)
    public static void returningGuardWalksAroundAllyRightInFront(GameTestHelper helper) {
        walksAroundAlly(helper, 1.5);
    }

    /** 止まった仲間から distance ブロック離れた所から歩き出す。 */
    private static void walksAroundAlly(GameTestHelper helper, double distance) {
        floor(helper);
        station(helper, 1);
        Vec3 dock = Vec3.atBottomCenterOf(helper.absolutePos(STATION).above());
        Vec3 middle = Vec3.atBottomCenterOf(helper.absolutePos(STATION.east(2)));
        Vec3 sideways = Vec3.atBottomCenterOf(helper.absolutePos(STATION.east(2).south())).subtract(middle);
        RuinAndroid obstacle = worker(helper, false);
        obstacle.setNoAi(true);
        obstacle.moveTo(middle);
        RuinAndroid[] walker = {null};
        boolean[] detoured = {false};
        helper.onEachTick(() -> {
            if (walker[0] != null && Math.abs(walker[0].position().subtract(middle).dot(sideways)) > 0.5) detoured[0] = true;
        });
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid guard = androids(helper).get(0);
            Vec3 away = Vec3.atBottomCenterOf(helper.absolutePos(STATION.east(3))).subtract(middle);
            guard.moveTo(middle.add(away.scale(distance)));
            walker[0] = guard;
            helper.succeedWhen(() -> {
                helper.assertTrue(detoured[0] && guard.position().distanceToSqr(dock) < 0.1,
                        "止まった仲間の横を回って帰還しない" + " detour=" + detoured[0] + " offset=" + guard.position().subtract(dock));
                helper.assertTrue(obstacle.position().distanceToSqr(middle) < 0.01, "止まった仲間が押し出された");
                guard.discard();
                obstacle.discard();
            });
        });
    }
}
