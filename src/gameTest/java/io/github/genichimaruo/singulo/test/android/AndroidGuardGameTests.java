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
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 護衛・巡回・迎撃と、ステーションや許可証による指示。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidGuardGameTests {
    private static final String EMPTY = "empty";

    private AndroidGuardGameTests() {}

    /** 護衛はプレイヤーの攻撃で傷つかず、ふつうのダメージでは傷つく。体力はコンパレーターに出る。 */
    @GameTest(template = EMPTY, batch = "android_guard_hp", timeoutTicks = 160)
    public static void guardIgnoresPlayersAndReportsHealth(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            float before = a.getHealth();
            a.hurt(helper.getLevel().damageSources().playerAttack(player), 10);
            helper.assertTrue(a.getHealth() == before, "プレイヤーの攻撃で傷ついた");
            a.invulnerableTime = 0;
            a.hurt(helper.getLevel().damageSources().magic(), 15);
            helper.assertTrue(a.getHealth() < before, "ふつうのダメージで傷つかない: printed=" + a.printed() + " state=" + a.state()
                    + " hp=" + a.getHealth() + "/" + before);
            // 体力を知らせる（毎秒）のを待って、コンパレーターの値を見る
            helper.runAfterDelay(25, () -> {
                // Recovery and the periodic report coincide every 100 entity ticks.
                a.setHealth(a.getMaxHealth() / 2);
                a.tickCount = 100;
                a.tick();
                helper.assertTrue(a.getHealth() > a.getMaxHealth() / 2, "Recovery did not run at the report boundary");
                int signal = s.signal();
                int want = (int) Math.ceil(15 * a.getHealth() / a.getMaxHealth());
                helper.assertTrue(signal == want, "コンパレーターの値が体力と合わない: " + signal + " / " + want);
                a.discard();
                helper.succeed();
            });
        });
    }

    /** 護衛の技はボス・中立の動物・村人・プレイヤーに当たらず、敵対モブには当たる。遺構の技は仲間以外に当たる。 */
    @GameTest(template = EMPTY)
    public static void guardAttacksSpareBossesAndNeutrals(GameTestHelper helper) {
        var level = helper.getLevel();
        BladeAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(level);
        guard.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        BladeAndroid ruin = SinguloEntities.BLADE_ANDROID.get().create(level);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        List<LivingEntity> spared = List.of(SinguloEntities.GRAVITY_REMNANT.get().create(level), EntityType.COW.create(level),
                EntityType.VILLAGER.create(level), player);
        for (LivingEntity e : spared) {
            helper.assertFalse(RuinAndroid.canHit(true, guard, e), "護衛の技が当たる: " + e.getType());
            helper.assertFalse(RuinAndroid.canHit(true, null, e), "出した護衛がいない技が当たる: " + e.getType());
        }
        var zombie = EntityType.ZOMBIE.create(level);
        helper.assertTrue(RuinAndroid.canHit(true, guard, zombie), "護衛の技が敵対モブに当たらない");
        helper.assertTrue(RuinAndroid.canHit(false, ruin, EntityType.VILLAGER.create(level)), "遺構の技が村人に当たらない");
        helper.assertFalse(RuinAndroid.canHit(false, ruin, SinguloEntities.WHIP_ANDROID.get().create(level)), "遺構の技が遺構の仲間に当たる");
        helper.succeed();
    }

    /** 出した護衛がいなくなっても、光柱は村人を傷つけず、敵対モブだけを傷つける。 */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void orphanGuardLaserSparesVillagers(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.setBlock(new BlockPos(3, 1, 3), net.minecraft.world.level.block.Blocks.STONE);
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3)));
        BladeAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(level);
        guard.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        guard.setNoAi(true);
        guard.moveTo(at.add(3, 0, 0));
        level.addFreshEntity(guard);
        var villager = EntityType.VILLAGER.create(level);
        var zombie = EntityType.ZOMBIE.create(level);
        for (var e : List.<net.minecraft.world.entity.Mob>of(villager, zombie)) {
            e.setNoAi(true);
            e.moveTo(at);
            level.addFreshEntity(e);
        }
        AndroidLaser.spawn(level, guard, at);
        AndroidLaser laser = level.getEntitiesOfClass(AndroidLaser.class, new AABB(at, at).inflate(3)).getFirst();
        guard.remove(Entity.RemovalReason.KILLED);
        laser.tickCount = AndroidLaser.WARN;
        laser.tick();
        helper.assertTrue(villager.getHealth() == villager.getMaxHealth(), "出した護衛がいない光柱が村人を傷つけた");
        helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "出した護衛がいない光柱が敵対モブを傷つけない");
        laser.discard();
        villager.discard();
        zombie.discard();
        helper.succeed();
    }

    /**
     * 許可証にだれかが登録されていれば、護衛は許可証に載っていない人を敵とみなす（狙う・技が当たる・味方ではない・ダメージを受ける）。
     * 持ち主・登録者・クリエイティブの人は対象外。許可証がなければ、だれも敵とみなさない。
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void guardsAttackPlayersOffThePermit(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        // makeMockServerPlayerInLevel の人はいつもクリエイティブ扱いなので、サバイバルの人を作る
        var owner = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var friend = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var stranger = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var builder = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        s.setOwner(owner.getUUID());
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            a.setNoAi(true);
            helper.assertFalse(a.intruder(stranger), "許可証がないのに、登録していない人を敵とみなした");
            helper.assertTrue(a.isAlliedTo(stranger), "許可証がないのに、登録していない人が味方でない");
            ItemStack permit = new ItemStack(item("shield_permit"));
            io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, owner);
            io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, friend);
            s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PERMIT, permit);
            s.press(AndroidStationBlockEntity.BUTTON_MODE_FOLLOW);       // 設定を押すと、許可証もアンドロイドへ渡る
            s.press(AndroidStationBlockEntity.BUTTON_MODE_GUARD);
            helper.assertTrue(a.intruder(stranger), "許可証に載っていない人を敵とみなさない");
            helper.assertFalse(a.intruder(owner) || a.intruder(friend), "持ち主か登録した人を敵とみなした");
            helper.assertFalse(a.intruder(builder), "クリエイティブの人を敵とみなした");
            helper.assertTrue(RuinAndroid.canHit(true, a, stranger), "許可証に載っていない人に護衛の技が当たらない");
            helper.assertFalse(RuinAndroid.canHit(true, a, friend), "登録した人に護衛の技が当たる");
            helper.assertFalse(a.isAlliedTo(stranger), "許可証に載っていない人が味方のまま");
            helper.assertTrue(a.isAlliedTo(friend), "登録した人が味方でない");
            stranger.moveTo(a.position().add(2, 0, 0));
            helper.assertTrue(a.guardTargetsForTest(stranger), "ステーションの近くにいる、許可証に載っていない人を狙わない");
            float before = a.getHealth();
            a.invulnerableTime = 0;
            a.hurt(helper.getLevel().damageSources().playerAttack(friend), 2);
            helper.assertTrue(a.getHealth() == before, "登録した人の攻撃でダメージを受けた");
            a.invulnerableTime = 0;
            a.hurt(helper.getLevel().damageSources().playerAttack(stranger), 2);
            helper.assertTrue(a.getHealth() < before, "許可証に載っていない人の攻撃でダメージを受けない");
            helper.succeed();
        });
    }

    /**
     * 許可証: 持ち主と登録した人だけが操作でき、追従する人を登録した人から選べる。
     * 追従中「ついていくだけ」なら敵を狙わず、「護衛する」なら狙う。
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void permitAndFollowSettings(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        var owner = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var friend = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var stranger = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        s.setOwner(owner.getUUID());
        ItemStack permit = new ItemStack(item("shield_permit"));
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, owner);
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, friend);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PERMIT, permit);
        helper.assertTrue(s.mayOperate(owner) && s.mayOperate(friend), "持ち主か登録した人がステーションを使えない");
        helper.assertFalse(s.mayOperate(stranger), "登録していない人がステーションを使える");
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            s.press(AndroidStationBlockEntity.BUTTON_MODE_FOLLOW);
            s.press(AndroidStationBlockEntity.BUTTON_FOLLOW_ONLY);
            helper.assertTrue(a.ownerPlayer() == owner, "はじめは持ち主に追従しない");
            s.press(AndroidStationBlockEntity.BUTTON_LEADER);
            helper.assertTrue(a.ownerPlayer() == friend, "選んだ登録者に追従しない");
            s.press(AndroidStationBlockEntity.BUTTON_LEADER);
            helper.assertTrue(a.ownerPlayer() == owner, "切り替えが持ち主に戻らない");
            helper.assertTrue(a.mayOperate(friend) && !a.mayOperate(stranger), "アンドロイドの画面を開ける人が許可証と合わない");
            // 索敵の AI のタイミングによらないよう、狙いを直接付けて、毎 tick の見直しで外されるかを見る
            a.setNoAi(true);
            owner.moveTo(a.position());
            var zombie = EntityType.ZOMBIE.create(helper.getLevel());
            zombie.setNoAi(true);
            zombie.moveTo(a.position().add(3, 0, 0));
            helper.getLevel().addFreshEntity(zombie);
            a.setTarget(zombie);
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(a.getTarget() == null, "ついていくだけなのに敵を狙う");
                s.press(AndroidStationBlockEntity.BUTTON_ESCORT);
                a.setTarget(zombie);
                helper.runAfterDelay(3, () -> {
                    helper.assertTrue(a.getTarget() == zombie, "護衛するのに敵を狙わない");
                    zombie.discard();
                    a.discard();
                    helper.succeed();
                });
            });
        });
    }

    /** 許可証から外された人は、開いていたアンドロイドの画面でも、名前の変更・解体・持ち物の出し入れができない。持ち主はできる。 */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void removedMemberLosesAndroidScreen(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        var owner = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var friend = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        s.setOwner(owner.getUUID());
        ItemStack permit = new ItemStack(item("shield_permit"));
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, owner);
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, friend);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PERMIT, permit);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            owner.moveTo(a.position());
            friend.moveTo(a.position());
            var friendMenu = new io.github.genichimaruo.singulo.android.AndroidMenu(1, friend.getInventory(), a);
            var ownerMenu = new io.github.genichimaruo.singulo.android.AndroidMenu(2, owner.getInventory(), a);
            helper.assertTrue(friendMenu.stillValid(friend), "登録した人が画面を使えない");
            // 許可証を持ち主だけのものに替えて、アンドロイドへ伝える
            ItemStack ownerOnly = new ItemStack(item("shield_permit"));
            io.github.genichimaruo.singulo.item.ShieldPermitItem.add(ownerOnly, owner);
            s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PERMIT, ownerOnly);
            s.press(AndroidStationBlockEntity.BUTTON_MODE_GUARD);
            helper.assertFalse(friendMenu.stillValid(friend), "外された人の画面が開いたまま使える");
            friendMenu.rename(friend, "Intruder");
            helper.assertFalse(a.hasCustomName(), "外された人が名前を変えられる");
            helper.assertFalse(friendMenu.clickMenuButton(friend, io.github.genichimaruo.singulo.android.AndroidMenu.BUTTON_DISMANTLE),
                    "外された人が解体できる");
            helper.assertTrue(ownerMenu.stillValid(owner), "持ち主の画面が使えなくなった");
            ownerMenu.rename(owner, "Mine");
            helper.assertTrue(a.hasCustomName(), "持ち主が名前を変えられない");
            a.discard();
            helper.succeed();
        });
    }

    /** アンドロイドの画面で「追従のみ／追従・護衛」を切り替えると、ステーションの設定も変わり、上書きで戻らない。 */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void androidScreenSwitchesEscort(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid a = androids(helper).get(0);
            s.press(AndroidStationBlockEntity.BUTTON_MODE_FOLLOW);
            a.chooseEscort(false);
            helper.assertFalse(s.escort(), "アンドロイドの画面の切り替えがステーションに伝わらない");
            helper.runAfterDelay(45, () -> {
                helper.assertFalse(a.escort(), "ステーションの設定で切り替えが戻った");
                a.chooseEscort(true);
                helper.assertTrue(s.escort() && a.escort(), "護衛に戻せない");
                a.discard();
                helper.succeed();
            });
        });
    }

    /** 巡回路の欄に作業位置カード（床のブロック）を置く。 */
    private static void routeCard(GameTestHelper helper, AndroidStationBlockEntity s, int index, BlockPos floor) {
        ItemStack card = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(card, helper.getLevel(), helper.absolutePos(floor),
                helper.getLevel().getBlockState(helper.absolutePos(floor)).getBlock());
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_ROUTE + index, card);
    }

    /** 巡回: 巡回路の2つの地点を、順に回る（どちらの上にも立つ）。 */
    @GameTest(template = EMPTY, batch = "android_patrol", timeoutTicks = 1200)
    public static void patrolWalksRoute(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        BlockPos[] points = {new BlockPos(1, 0, 6), new BlockPos(6, 0, 6)};
        for (int i = 0; i < points.length; i++) {
            routeCard(helper, s, i, points[i]);
        }
        s.press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        for (int i = 0; i < 3; i++) {
            s.press(AndroidStationBlockEntity.BUTTON_DWELL);     // 立ち止まる時間: 5秒 → 10 → 20 → 0秒
        }
        boolean[] visited = new boolean[points.length];
        helper.onEachTick(() -> {
            for (RuinAndroid a : androids(helper)) {
                for (int i = 0; i < points.length; i++) {
                    Vec3 stand = Vec3.atBottomCenterOf(helper.absolutePos(points[i].above()));
                    visited[i] |= a.printed() && a.position().subtract(stand).horizontalDistance() < 1.7;
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(androids(helper).stream().allMatch(a -> a.mode() == RuinAndroid.MODE_PATROL), "動き方が巡回にならない");
            helper.assertTrue(visited[0] && visited[1], "巡回路の地点を回らない: " + visited[0] + ", " + visited[1]);
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /**
     * 経路の決まり: 巡回の地点（東の帯の中）へ向かうとき、帯（対象範囲）に入るので経由地点（帯の南の端）を通り、
     * そのあいだ進入禁止ゾーン（ステーションと帯のあいだの列。南の端だけ空いている）に入らない。
     */
    @GameTest(template = EMPTY, batch = "android_patrol", timeoutTicks = 1200)
    public static void patrolFollowsRouteRules(GameTestHelper helper) {
        AndroidStationBlockEntity s = station(helper, 1);
        var level = helper.getLevel();
        // 経由地点のカードは床の高さに置く（Forge の GameTest は型を NeoForge より1段低く置くので、床の上の空気だと立つ高さが2段ずれる）
        BlockPos point = new BlockPos(6, 0, 1), via = new BlockPos(6, -1, 7);
        routeCard(helper, s, 0, point);
        // 1行目: 経由地点・対象範囲（x 5〜7 の帯）・進入禁止ゾーン（x 4 の列、z 0〜6）
        ItemStack viaCard = new ItemStack(item("work_location_card"));
        io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.record(viaCard, level, helper.absolutePos(via),
                level.getBlockState(helper.absolutePos(via)).getBlock());
        ItemStack scope = new ItemStack(item("area_card"));
        io.github.genichimaruo.singulo.android.work.AreaCardItem.record(scope, level, helper.absolutePos(new BlockPos(5, 0, 0)),
                helper.absolutePos(new BlockPos(7, 0, 7)));
        ItemStack zone = new ItemStack(item("area_card"));
        io.github.genichimaruo.singulo.android.work.AreaCardItem.record(zone, level, helper.absolutePos(new BlockPos(4, 0, 0)),
                helper.absolutePos(new BlockPos(4, 0, 6)));
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_RULES, viaCard);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_RULES + 1, scope);
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_RULES + 2, zone);
        s.press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        boolean[] passedVia = {false}, reached = {false}, trespassed = {false};
        helper.onEachTick(() -> {
            for (RuinAndroid a : androids(helper)) {
                if (!a.printed()) {
                    continue;
                }
                Vec3 rel = a.position().subtract(Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO)));
                passedVia[0] |= rel.subtract(6.5, 1, 7.5).horizontalDistance() < 1.6;
                reached[0] |= passedVia[0] && rel.subtract(6.5, 1, 1.5).horizontalDistance() < 1.6;
                trespassed[0] |= !passedVia[0] && rel.x >= 4 && rel.x < 5 && rel.z >= 0 && rel.z < 7;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertFalse(trespassed[0], "経由地点へ向かうあいだに、進入禁止ゾーンに入った");
            helper.assertTrue(passedVia[0], "対象範囲に入るのに、経由地点を通らない");
            helper.assertTrue(reached[0], "経由地点を通ったあと、巡回の地点へ行かない: " + androids(helper).stream()
                    .map(a -> a.position().subtract(Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO))).toString()).toList());
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /** 拠点の暮らし: 昼、手の空いた護衛は、ステーションのそばの階段に座る（座れる物がなければ地面に。ほかに掃く仕草などもする）。
     * 迎撃モードは暮らしをしないので、巡回路のない巡回モード（ステーションのそばで待つ）で確かめる。 */
    @GameTest(template = EMPTY, batch = "android_life", timeoutTicks = 2400)
    public static void idleGuardSitsOnStairs(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        floor(helper);
        station(helper, 1).press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        BlockPos stair = new BlockPos(5, 1, 2);
        helper.setBlock(stair, net.minecraft.world.level.block.Blocks.OAK_STAIRS);
        // 作業台（名前に "bench" が入る）は椅子ではない。階段より近くに置く
        BlockPos bench = new BlockPos(3, 1, 3);
        helper.setBlock(bench, io.github.genichimaruo.singulo.registry.SinguloBlocks.ANDROID_WORKBENCH.get());
        boolean[] sat = {false}, onBench = {false};
        helper.onEachTick(() -> {
            for (RuinAndroid a : androids(helper)) {
                if (a.printed() && a.tickCount % 60 == 0 && a.state() == RuinAndroid.STATE_IDLE) {
                    a.lifeNow("SIT");                      // 過ごし方は多いので、座るところだけを確かめる
                }
                sat[0] |= a.state() == RuinAndroid.STATE_SIT
                        && a.position().subtract(Vec3.atBottomCenterOf(helper.absolutePos(stair))).horizontalDistance() < 0.45;
                onBench[0] |= a.state() == RuinAndroid.STATE_SIT
                        && a.position().subtract(Vec3.atBottomCenterOf(helper.absolutePos(bench))).horizontalDistance() < 0.6;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(!onBench[0], "作業台に座った（作業台の中に埋まる）");
            helper.assertTrue(sat[0], "手の空いた護衛が、そばの階段に座らない");
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /** 拠点の暮らし: しばらく落ちたままの物を拾って、そばのチェストへしまう。 */
    @GameTest(template = EMPTY, batch = "android_life_tidy", timeoutTicks = 1200)
    public static void idleGuardTidiesIntoChest(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        floor(helper);
        station(helper, 1).press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        BlockPos chest = new BlockPos(6, 1, 6);
        helper.setBlock(chest, net.minecraft.world.level.block.Blocks.CHEST);
        net.minecraft.world.entity.item.ItemEntity drop = helper.spawnItem(Items.APPLE, 2.5F, 1, 6.5F);
        drop.setPickUpDelay(0);
        helper.onEachTick(() -> {
            // 落ちた物が「しばらく落ちたまま」（10秒）になってから急かす（先に別の暮らしを始めて、時間切れにならないように）
            if (drop.isAlive() && drop.getAge() < 20 * 11) {
                return;
            }
            for (RuinAndroid a : androids(helper)) {
                if (a.printed() && a.tickCount % 40 == 0 && a.state() == RuinAndroid.STATE_IDLE) {
                    a.lifeNow();
                }
            }
        });
        helper.succeedWhen(() -> {
            var be = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getBlockEntity(chest);
            String why = " (落ちた物: " + (drop.isAlive() ? "残っている age=" + drop.getAge() + " at=" + drop.position() : "消えた")
                    + androids(helper).stream().map(a -> " / " + a.state() + " hand=" + a.getMainHandItem() + " pos=" + a.blockPosition()
                    + " exact=" + a.position() + " home=" + a.home() + " life=" + a.lifeState() + " guard=" + a.isGuard() + " active=" + a.active()
                    + " target=" + a.getTarget()).reduce("", String::concat) + ")";
            helper.assertTrue(!be.isEmpty() && be.getItem(0).is(Items.APPLE), "落ちていた物を、そばのチェストへしまわない" + why);
            androids(helper).forEach(RuinAndroid::discard);
        });
    }

    /** 迎撃モード: 手の空いた護衛は暮らし（座るなど）をせず、1体はステーションの上、もう1体はすぐ横で待つ。 */
    @GameTest(template = EMPTY, batch = "android_guard_dock", timeoutTicks = 1200)
    public static void interceptGuardsWaitOnStation(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        floor(helper);
        // ステーションが2体印刷する（ステーションが受け持たない護衛は、はぐれになって持ち場を持たない）
        AndroidStationBlockEntity station = station(helper, 2);
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PRODUCTION, new ItemStack(item("android_production_upgrade")));
        helper.setBlock(new BlockPos(5, 1, 2), net.minecraft.world.level.block.Blocks.OAK_STAIRS);
        java.util.function.Supplier<List<RuinAndroid>> guardsNow = () -> androids(helper).stream().filter(RuinAndroid::isAlive).toList();
        Vec3 dock = Vec3.atBottomCenterOf(helper.absolutePos(STATION).above());
        boolean[] lived = {false}, placed = {false};
        String[] where = {""};
        helper.onEachTick(() -> {
            for (RuinAndroid a : guardsNow.get()) {
                if (a.tickCount % 40 == 0) {
                    a.lifeNow();
                }
                lived[0] |= RuinAndroid.lifeState(a.state());
            }
            long on = guardsNow.get().stream().filter(a -> a.position().subtract(dock).horizontalDistance() < 0.6
                    && Math.abs(a.getY() - dock.y) < 0.5).count();
            long beside = guardsNow.get().stream().filter(a -> a.position().subtract(dock).horizontalDistance() < 1.6
                    && Math.abs(a.getY() - (dock.y - 1)) < 0.5).count();
            where[0] = "上=" + on + " 横=" + beside + guardsNow.get().stream().map(a -> " / " + a.position() + " s=" + a.state())
                    .reduce("", String::concat);
            placed[0] |= guardsNow.get().size() == 2 && on == 1 && beside == 1;
        });
        helper.succeedWhen(() -> {
            helper.assertFalse(lived[0], "迎撃モードなのに、暮らし（座る・手入れなど）を始めた");
            helper.assertTrue(placed[0], "1体が上、1体がすぐ横で待たない: " + where[0]);
            guardsNow.get().forEach(RuinAndroid::discard);
        });
    }

    /** 範囲カード: 2つの角を記録すると、その範囲になる。 */
    @GameTest(template = EMPTY)
    public static void areaCardRecordsTwoCorners(GameTestHelper helper) {
        ItemStack card = new ItemStack(item("area_card"));
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.AreaCardItem.box(card) == null, "未記録なのに範囲がある");
        io.github.genichimaruo.singulo.android.work.AreaCardItem.recordFirst(card, helper.getLevel(), new BlockPos(3, 1, 9));
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.AreaCardItem.box(card) == null, "1つ目の角だけで範囲になった");
        io.github.genichimaruo.singulo.android.work.AreaCardItem.recordSecond(card, new BlockPos(1, 4, 5));
        var box = io.github.genichimaruo.singulo.android.work.AreaCardItem.box(card);
        helper.assertTrue(box != null && box.getXSpan() == 3 && box.getYSpan() == 4 && box.getZSpan() == 5, "範囲の大きさが違う: " + box);
        helper.assertTrue(card.getMaxStackSize() == 1, "記録したカードが重なる");
        helper.succeed();
    }

    /** 巡回中に敵の群れ（5体）を見つけたら、ステーションがレッドストーン信号を出し、記録に残す。倒した相手も記録に残る。 */
    @GameTest(template = EMPTY, batch = "android_patrol", timeoutTicks = 1200)
    public static void patrolRaisesAlarm(GameTestHelper helper) {
        floor(helper); // Keep the real combat path walkable on either loader.
        AndroidStationBlockEntity s = station(helper, 1);
        routeCard(helper, s, 0, new BlockPos(2, 0, 5));
        s.press(AndroidStationBlockEntity.BUTTON_MODE_PATROL);
        boolean[] alarmed = {false};
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 40, () -> {
            for (int i = 0; i < 5; i++) {
                // Sunlight must not kill the victim before the guard can earn a kill log.
                var zombie = EntityType.HUSK.create(helper.getLevel());
                zombie.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + i, 1, 6))));
                zombie.setNoAi(true);
                zombie.setPersistenceRequired();
                helper.getLevel().addFreshEntity(zombie);
            }
        });
        boolean[] powered = {false};
        helper.onEachTick(() -> {
            alarmed[0] |= s.alarming();
            BlockPos at = helper.absolutePos(STATION);
            powered[0] |= helper.getLevel().getBlockState(at).getSignal(helper.getLevel(), at, net.minecraft.core.Direction.EAST) == 15;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(alarmed[0], "敵の群れを見つけても、警報を出さない");
            helper.assertTrue(powered[0], "警報なのに、ステーションがレッドストーン信号を出さない");
            RuinAndroid a = androids(helper).get(0);
            var log = a.patrolLog();
            helper.assertTrue(log.stream().anyMatch(e -> e.kind() == io.github.genichimaruo.singulo.android.AndroidPatrol.KIND_ALARM),
                    "警報が記録に残らない");
            helper.assertTrue(log.stream().anyMatch(e -> e.kind() == io.github.genichimaruo.singulo.android.AndroidPatrol.KIND_KILL),
                    "倒した相手が記録に残らない: state=" + a.state() + " pos=" + a.position()
                            + " target=" + a.getTarget() + " day=" + helper.getLevel().getDayTime());
            a.discard();
        });
    }

    /** 手が空いていてステーションの近くにいれば、充電が減っているときは自分で戻って満タンにする。 */
    @GameTest(template = EMPTY, timeoutTicks = 1600)
    public static void idleGuardTopsUpCharge(GameTestHelper helper) {
        floor(helper);
        station(helper, 1);
        boolean[] drained = {false}, displaced = {false}, docked = {false};
        helper.onEachTick(() -> {
            List<RuinAndroid> list = androids(helper);
            if (list.isEmpty() || !list.get(0).printed() || drained[0] || list.get(0).state() != RuinAndroid.STATE_IDLE) {
                if (!list.isEmpty() && drained[0]) {
                    RuinAndroid a = list.get(0);
                    if (a.state() == RuinAndroid.STATE_CHARGING) {
                        helper.assertTrue(a.blockPosition().equals(helper.absolutePos(STATION).above()), "台に上がる前に充電を始めた");
                        if (!displaced[0]) {
                            // 充電中に台から押し出された場合も、登り直してから充電を再開する。
                            displaced[0] = true;
                            a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(STATION.east())));
                            a.setDeltaMovement(Vec3.ZERO);
                        } else {
                            docked[0] = true;
                        }
                    }
                }
                return;
            }
            RuinAndroid a = list.get(0);
            drained[0] = true;
            CompoundTag saved = a.saveWithoutId(new CompoundTag());
            saved.putInt("charge", a.maxCharge() / 2);                     // 半分（充電切れではない）
            a.load(saved);
            a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 6))));
        });
        helper.succeedWhen(() -> {
            List<RuinAndroid> list = androids(helper);
            helper.assertTrue(drained[0] && docked[0], "充電が減っても、ステーションへ充電しに戻らない");
            RuinAndroid a = list.get(0);
            helper.assertTrue(a.charge() == a.maxCharge(), "満タンにならない: " + a.charge());
            list.forEach(RuinAndroid::discard);
        });
    }

    /** 作業中に襲われたら、襲ってきた相手を迎え撃ち、片付けたら作業に戻って注文を終える。 */
    @GameTest(template = EMPTY, batch = "android_defense", timeoutTicks = 2400)
    public static void workingAndroidFightsBack(GameTestHelper helper) {
        var console = workshop(helper, 2);
        BladeAndroid a = worker(helper, false);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        console.start(player, new ItemStack(net.minecraft.world.item.Items.STICK), 8, List.of(a.getUUID()), helper.absolutePos(DELIVERY));
        net.minecraft.world.entity.monster.Zombie[] attacker = {null};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(a.tickCount >= 5 && a.active(), "個体のAIが動き始めるのを待つ"))
                .thenExecute(() -> {
                    var zombie = EntityType.ZOMBIE.create(helper.getLevel());
                    zombie.moveTo(a.position().add(1.5, 0, 0));
                    zombie.setNoAi(true);
                    zombie.setPersistenceRequired();       // プレイヤーから遠いと消える（遠くで動くほかのテストのプレイヤーが一番近いとき）
                    zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);
                    zombie.setHealth(200);
                    helper.getLevel().addFreshEntity(zombie);
                    attacker[0] = zombie;
                    a.invulnerableTime = 0;
                    helper.assertTrue(a.hurt(helper.getLevel().damageSources().mobAttack(zombie), 1), "応戦確認用の攻撃が入らなかった");
                    Singulo.LOGGER.info("Android defense fixture: entityTick={}, hurtTick={}, lastAttackerMatches={}, active={}, working={}",
                            a.tickCount, a.getLastHurtByMobTimestamp(), a.getLastHurtByMob() == zombie, a.active(), a.isWorking());
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(a.getTarget() == attacker[0], "作業中に襲ってきた相手を狙わない: tick=" + a.tickCount
                            + " active=" + a.active() + " lastAttacker=" + (a.getLastHurtByMob() == attacker[0]));
                    helper.assertTrue(a.isWorking(), "戦っている間に作業を取り上げられた");
                })
                .thenExecute(() -> attacker[0].discard())
                .thenWaitUntil(() -> helper.assertTrue(delivered(helper, net.minecraft.world.item.Items.STICK) == 8,
                        "片付けたあと作業に戻らない"))
                .thenExecute(a::discard)
                .thenSucceed();
    }

    /**
     * 技の光が本体から離れて届く個体は、技の間だけ描画の箱が広がる（本体が画面の外でも、画面に入った技の光が描かれる）。
     * 斬撃の軌跡・鞭と叩きつけの衝撃波・突き・斧の衝撃波の先まで入り、ふだんは広がらない。
     */
    @GameTest(template = EMPTY)
    public static void attackEffectsWidenTheRenderBox(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        java.lang.reflect.Method setState = io.github.genichimaruo.singulo.android.RuinAndroid.class.getDeclaredMethod("setState", int.class);
        setState.setAccessible(true);
        record Move(net.minecraft.world.entity.EntityType<? extends io.github.genichimaruo.singulo.android.RuinAndroid> type, int state, double reach) {}
        for (Move m : List.of(
                new Move(SinguloEntities.BLADE_ANDROID.get(), BladeAndroid.STATE_SLASH, 4),
                new Move(SinguloEntities.WHIP_ANDROID.get(), io.github.genichimaruo.singulo.android.WhipAndroid.STATE_SLAM, io.github.genichimaruo.singulo.android.WhipAndroid.WAVE_RANGE),
                new Move(SinguloEntities.SABER_ANDROID.get(), io.github.genichimaruo.singulo.android.SaberAndroid.STATE_THRUST, io.github.genichimaruo.singulo.android.SaberAndroid.THRUST_REACH),
                new Move(SinguloEntities.AXE_ANDROID.get(), io.github.genichimaruo.singulo.android.AxeAndroid.STATE_SLAM, io.github.genichimaruo.singulo.android.AxeAndroid.SHOCKWAVE_LENGTH))) {
            var a = m.type().create(level);
            a.moveTo(100.5, 64, 100.5, 0, 0);
            var far = new net.minecraft.world.phys.Vec3(100.5 + m.reach(), 65, 100.5);
            helper.assertFalse(a.getBoundingBoxForCulling().contains(far), m.type().getDescriptionId() + ": ふだんから描画の箱が広い");
            setState.invoke(a, m.state());
            helper.assertTrue(a.getBoundingBoxForCulling().contains(far), m.type().getDescriptionId() + ": 技の先まで描画の箱が届かない");
            a.discard();
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 240)
    public static void interceptGuardReturnsFromAdjacentPlatform(GameTestHelper helper) {
        floor(helper);
        station(helper, 1);
        Vec3 dock = Vec3.atBottomCenterOf(helper.absolutePos(STATION).above());
        helper.runAtTickTime(RuinAndroid.PRINT_TICKS + 30, () -> {
            RuinAndroid guard = androids(helper).getFirst();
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

    @GameTest(template = EMPTY, timeoutTicks = 1300)
    public static void interceptGuardsPassInNarrowAisle(GameTestHelper helper) {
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
            RuinAndroid a = androids(helper).getFirst();
            RuinAndroid b = helper.getLevel().getEntitiesOfClass(RuinAndroid.class, new AABB(second).inflate(3),
                    peer -> second.equals(peer.home())).getFirst();
            a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(other.west())));
            b.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(STATION.east())));
            // 低速では正面からの押し返しが歩く速度に勝つ。
            for (RuinAndroid guard : List.of(a, b)) {
                guard.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0.08);
            }
            a.setDeltaMovement(Vec3.ZERO);
            b.setDeltaMovement(Vec3.ZERO);
            helper.succeedWhen(() -> {
                helper.assertTrue(a.blockPosition().equals(first.above()) && b.blockPosition().equals(second.above()),
                        "狭い通路ですれ違って各自の台に戻れない: " + a.position() + ", " + b.position());
                a.discard();
                b.discard();
            });
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 360)
    public static void returningGuardWalksAroundStationaryAlly(GameTestHelper helper) {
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
            RuinAndroid guard = androids(helper).getFirst();
            guard.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(STATION.east(4))));
            walker[0] = guard;
            helper.succeedWhen(() -> {
                helper.assertTrue(detoured[0] && guard.position().distanceToSqr(dock) < 0.1,
                        "止まった仲間の横を回って帰還しない");
                helper.assertTrue(obstacle.position().distanceToSqr(middle) < 0.01, "止まった仲間が押し出された");
                guard.discard();
                obstacle.discard();
            });
        });
    }
}
