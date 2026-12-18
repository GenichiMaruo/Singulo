package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock.Sky;
import io.github.genichimaruo.singulo.item.ExoticCharge;
import io.github.genichimaruo.singulo.item.GravityGauntletItem;
import io.github.genichimaruo.singulo.item.GravitonManipulatorItem;
import io.github.genichimaruo.singulo.item.MetricDriveItem;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.machine.AdvancedWorldlineAnchorBlockEntity;
import io.github.genichimaruo.singulo.machine.CatalystDeviceBlockEntity;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.machine.TimeFields;
import io.github.genichimaruo.singulo.machine.TiplerCylinderBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 段階5の特異点技術の確認。シールドとティプラーは範囲が広く周りのテストに効いてしまうので、それぞれ別の組（batch）にする。
 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class Stage5RomanceGameTests {
    private static final String EMPTY = "empty";
    private static final String TALL = "tall";
    private static final String HUGE = "huge";

    private Stage5RomanceGameTests() {}

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(Singulo.id(id));
    }

    private static void keepPowered(GameTestHelper helper, CatalystDeviceBlockEntity be) {
        helper.onEachTick(() -> be.energy().setEnergy(be.energy().getMaxEnergyStored()));
    }

    // ------------------------------------------------------------------ 時間の場

    @GameTest(template = EMPTY)
    public static void timeFieldsDilateAccelerateAndCancel(GameTestHelper helper) {
        Level level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
        BlockPos reactor = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos tipler = helper.absolutePos(new BlockPos(7, 1, 7));
        try {
            TimeFields.set(level, reactor, reactor, 10, false);
            helper.assertTrue(TimeFields.speed(level, at) == TimeFields.DILATION_SPEED
                    && TimeFields.wear(level, at) == TimeFields.DILATION_WEAR, "時間膨張ゾーンで処理×0.8・劣化×0.5 にならない");
            helper.assertTrue(TimeFields.speed(level, reactor) == 1.0, "場を張る装置自身にも効いている");
            TimeFields.set(level, tipler, tipler, 10, true);
            helper.assertTrue(TimeFields.speed(level, at) == 1.0 && TimeFields.wear(level, at) == 1.0,
                    "膨張と加速が重なっても打ち消し合わない");
            TimeFields.remove(level, reactor);
            helper.assertTrue(TimeFields.speed(level, at) == 2.0 && TimeFields.wear(level, at) == 2.0,
                    "ティプラーの範囲で処理×2・劣化×2 にならない");
            TimeFields.remove(level, tipler);
            helper.assertTrue(TimeFields.speed(level, at) == 1.0, "場を外しても元に戻らない");
        } finally {
            TimeFields.remove(level, reactor);
            TimeFields.remove(level, tipler);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ ティプラー・シリンダー

    /** Tシリンダー（5×5×9）を建てる。コントローラは (7,2,2)、格納筒は南（+Z）へ。円柱の中心は (7,5,4)。 */
    private static final BlockPos TIPLER = new BlockPos(7, 2, 2);

    @GameTest(template = HUGE, batch = "tipler", timeoutTicks = 160)
    public static void tiplerCylinderDoublesFurnaceSpeed(GameTestHelper helper) {
        TestBuild.build(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.TIPLER_CYLINDER, TIPLER,
                net.minecraft.core.Direction.SOUTH, 9);
        TiplerCylinderBlockEntity tipler = helper.getBlockEntity(TIPLER);
        keepPowered(helper, tipler);
        tipler.catalystSlot().insertItem(0, new ItemStack(item("time_crystal_catalyst")), false);
        tipler.fuel().insertItem(0, new ItemStack(item("exotic_matter"), 2), false);

        // 普通なら200 tick かかる精錬が、×2 なら100 tick ほどで終わる
        BlockPos furnacePos = new BlockPos(7, 1, 0);
        helper.setBlock(furnacePos, Blocks.FURNACE);
        FurnaceBlockEntity furnace = helper.getBlockEntity(furnacePos);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON));
        furnace.setItem(1, new ItemStack(Items.COAL));

        // 範囲内の装置には恩恵の模様が出る
        BlockPos machinePos = new BlockPos(11, 1, 1);
        helper.setBlock(machinePos, SinguloBlocks.MACHINES.get(io.github.genichimaruo.singulo.machine.MachineType.COMPRESSOR).get());
        helper.runAtTickTime(30, () -> helper.assertTrue(helper.getBlockState(machinePos)
                .getValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.BOOSTED), "ティプラーの範囲の装置に恩恵の模様が出ない"));
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(tipler.status() == CatalystDeviceBlockEntity.Status.RUNNING, "動かない: " + tipler.status());
            helper.assertTrue(tipler.fuel().getStackInSlot(0).getCount() == 1, "エキゾチック物質を使っていない");
            helper.assertTrue(tipler.fieldCenter().equals(helper.absolutePos(new BlockPos(7, 5, 4))), "円柱の中心が格納筒の中心でない");
            helper.assertTrue(TimeFields.speed(helper.getLevel(), helper.absolutePos(furnacePos)) == 2.0, "範囲内が加速していない");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(furnace.getItem(2).is(Items.IRON_INGOT), "まだ焼けていない");
            helper.assertTrue(helper.getTick() <= 150, "加速されていない（" + helper.getTick() + " tick）");
        });
    }

    @GameTest(template = HUGE, batch = "tipler")
    public static void tiplerCylinderNeedsFullShape(GameTestHelper helper) {
        TestBuild.build(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.TIPLER_CYLINDER, TIPLER,
                net.minecraft.core.Direction.SOUTH, 9);
        // 観察窓を1枚外す（中に入れてしまう）
        helper.getLevel().setBlockAndUpdate(TestBuild.at(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.TIPLER_CYLINDER,
                TIPLER, net.minecraft.core.Direction.SOUTH, 9, 2, 4, 0), Blocks.AIR.defaultBlockState());
        TiplerCylinderBlockEntity tipler = helper.getBlockEntity(TIPLER);
        keepPowered(helper, tipler);
        tipler.catalystSlot().insertItem(0, new ItemStack(item("time_crystal_catalyst")), false);
        tipler.fuel().insertItem(0, new ItemStack(item("exotic_matter")), false);
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(tipler.status() == CatalystDeviceBlockEntity.Status.NOT_FORMED, "未完成なのに動く");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ イベントホライズン・シールド

    /** シールド発生塔（5×5、高さ9）を建てる。コントローラは (7,2,2)、塔の軸は (7,2,4)。 */
    private static final BlockPos SHIELD = new BlockPos(7, 2, 2);

    private static ShieldTowerBlockEntity buildShield(GameTestHelper helper, String catalyst) {
        TestBuild.build(helper, io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.SHIELD_TOWER, SHIELD,
                net.minecraft.core.Direction.SOUTH, 9);
        BlockPos core = SHIELD;
        ShieldTowerBlockEntity shield = helper.getBlockEntity(core);
        // 残った塔は、電力が切れるまで半径32ブロックを守り、次のテストの区画のブロックを壊せなくする
        io.github.genichimaruo.singulo.test.harness.TestScope.of(helper).ownBlockEntity(helper, shield);
        keepPowered(helper, shield);
        shield.catalystSlot().insertItem(0, new ItemStack(item(catalyst)), false);
        return shield;
    }

    /**
     * 許可証: 登録された人がいると、守りの中で登録されていない人は止められ、登録した人は止められない。
     * 放射冠はだれでも壊せる扱いで、壊れるとシールドが止まる。
     */
    @GameTest(template = HUGE, batch = "shield_permit", timeoutTicks = 80)
    public static void shieldPermitLocksOutsiders(GameTestHelper helper) {
        ShieldTowerBlockEntity shield = buildShield(helper, "time_crystal_catalyst");
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        ItemStack permit = new ItemStack(io.github.genichimaruo.singulo.registry.SinguloItems.SHIELD_PERMIT.get());
        shield.permit().setStackInSlot(0, permit);
        BlockPos inside = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos crown = helper.absolutePos(new BlockPos(7, 9, 4));   // コントローラ (7,2,2) から上へ7・奥へ2
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(shield.protectionLevel() == 4, "守りが始まらない: " + shield.status());
            helper.assertTrue(!ShieldTowerBlockEntity.locked(helper.getLevel(), inside, player), "だれも登録されていないのに止められた");
            // ほかの人だけを登録する
            ItemStack card = shield.permit().getStackInSlot(0);
            net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, card, tag -> {
                net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
                net.minecraft.nbt.CompoundTag other = new net.minecraft.nbt.CompoundTag();
                other.putUUID("id", java.util.UUID.randomUUID());
                other.putString("name", "someone");
                list.add(other);
                tag.put("permit_members", list);
            });
            helper.assertTrue(ShieldTowerBlockEntity.locked(helper.getLevel(), inside, player), "登録されていない人が止められない");
            BlockPos edge = shield.axis().east(ShieldTowerBlockEntity.radius());
            BoundingBox touchesShield = BoundingBox.fromCorners(edge.offset(0, -9, -4), edge.offset(1, 3, 4));
            BoundingBox outsideShield = BoundingBox.fromCorners(edge.east(), edge.offset(2, 3, 4));
            helper.assertTrue(ShieldTowerBlockEntity.lockedInBox(helper.getLevel(), touchesShield, player),
                    "Placement box touching the shield was not protected");
            helper.assertTrue(!ShieldTowerBlockEntity.lockedInBox(helper.getLevel(), outsideShield, player),
                    "Placement box outside the shield was blocked");
            io.github.genichimaruo.singulo.item.ShieldPermitItem.add(card, player);
            helper.assertTrue(!ShieldTowerBlockEntity.locked(helper.getLevel(), inside, player), "登録した人が止められた");
            helper.assertTrue(!ShieldTowerBlockEntity.lockedInBox(helper.getLevel(), touchesShield, player),
                    "Placement box was blocked for a permit member");
            helper.assertTrue(ShieldTowerBlockEntity.isActiveCrown(helper.getLevel(), crown), "放射冠の位置がわからない");
            helper.getLevel().destroyBlock(crown, false);
            ShieldTowerBlockEntity.onCrownBroken(helper.getLevel(), crown);
        });
        helper.runAtTickTime(10, () -> {
            helper.assertTrue(shield.protectionLevel() == 0, "放射冠を壊してもシールドが止まらない");
            player.discard();
            helper.succeed();
        });
    }

    @GameTest(template = HUGE, batch = "shield_cover_frame")
    public static void shieldDeniesFrameInsertionWithoutPlacingNextToIt(GameTestHelper helper) {
        var shield = buildShield(helper, "time_crystal_catalyst");
        var player = TestScope.loggedInPlayer(helper, "shield_cover");
        var card = new ItemStack(SinguloItems.SHIELD_PERMIT.get());
        ShieldPermitItem.add(card, helper.makeMockPlayer(GameType.SURVIVAL));
        shield.permit().setStackInSlot(0, card);
        helper.runAtTickTime(5, () -> {
            int before = ServerConfig.SHIELD_RADIUS.get();
            try {
                ServerConfig.SHIELD_RADIUS.set(4);
                var level = helper.getLevel();
                BlockPos frame = shield.axis().east(4), outside = frame.east();
                level.setBlockAndUpdate(frame, SinguloBlocks.COVER_FRAME.get().defaultBlockState());
                player.setGameMode(GameType.SURVIVAL);
                player.moveTo(outside.east().getBottomCenter());
                var cable = SinguloBlocks.VIDEO_CABLE.get();
                var held = new ItemStack(cable, 3);
                player.setItemInHand(InteractionHand.MAIN_HAND, held);
                var hit = new BlockHitResult(frame.getCenter().relative(Direction.EAST, 0.5), Direction.EAST, frame, false);
                helper.assertTrue(ShieldTowerBlockEntity.locked(level, frame, player)
                        && !ShieldTowerBlockEntity.locked(level, outside, player), "枠がシールドの境界にない");

                // ブロックの操作後に続くアイテムの設置処理も含めて確かめる。
                player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit);
                helper.assertTrue(level.getBlockState(frame).is(SinguloBlocks.COVER_FRAME.get())
                        && level.isEmptyBlock(outside) && held.getCount() == 3, "取り付けを拒否した枠かその隣にケーブルを置いた");
                player.setShiftKeyDown(true);
                player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit);
                helper.assertTrue(level.getBlockState(outside).is(cable) && held.getCount() == 2, "スニークで枠の外に置けない");

                player.setShiftKeyDown(false);
                ShieldPermitItem.add(card, player);
                player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit);
                helper.assertTrue(level.getBlockState(frame).is(cable) && ConduitCover.of(level.getBlockState(frame)) == ConduitCover.State.FRAME
                        && held.getCount() == 1, "登録した人が枠にケーブルを取り付けられない");
            } finally {
                ServerConfig.SHIELD_RADIUS.set(before);
            }
            helper.succeed();
        });
    }

    @GameTest(template = HUGE, batch = "shield_sky_panels")
    public static void shieldStopsOutsideSkyChangesOverCable(GameTestHelper helper) {
        var shield = buildShield(helper, "time_crystal_catalyst");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var card = new ItemStack(SinguloItems.SHIELD_PERMIT.get());
        ShieldPermitItem.add(card, TestScope.player(helper));
        shield.permit().setStackInSlot(0, card);
        helper.runAtTickTime(5, () -> {
            int before = ServerConfig.SHIELD_RADIUS.get();
            try {
                ServerConfig.SHIELD_RADIUS.set(4);
                var level = helper.getLevel();
                BlockPos inside = shield.axis().east(4), outside = inside.east(2);
                var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState();
                level.setBlockAndUpdate(inside, panel);
                level.setBlockAndUpdate(inside.east(), SinguloBlocks.SKY_PANEL_CABLE.get().defaultBlockState());
                level.setBlockAndUpdate(outside, panel);
                helper.assertTrue(ShieldTowerBlockEntity.locked(level, inside, player), "許可証の保護が効いていない");
                var hit = new BlockHitResult(outside.getCenter(), Direction.DOWN, outside, false);
                level.getBlockState(outside).useWithoutItem(level, player, hit);
                helper.assertValueEqual(level.getBlockState(outside).getValue(ArtificialSkyPanelBlock.SKY), Sky.SUNSET, "外の空が変わらない");
                helper.assertValueEqual(level.getBlockState(inside).getValue(ArtificialSkyPanelBlock.SKY), Sky.DAWN, "範囲外から空を操作できた");
                ShieldPermitItem.add(card, player);
                level.getBlockState(outside).useWithoutItem(level, player, hit);
                helper.assertValueEqual(level.getBlockState(inside).getValue(ArtificialSkyPanelBlock.SKY), Sky.NIGHT, "登録した人の操作が届かない");
            } finally {
                ServerConfig.SHIELD_RADIUS.set(before);
            }
            helper.succeed();
        });
    }

    @GameTest(template = HUGE, batch = "shield", timeoutTicks = 40)
    public static void shieldTowerStopsExplosionsAndGriefing(GameTestHelper helper) {
        ShieldTowerBlockEntity shield = buildShield(helper, "time_crystal_catalyst");
        BlockPos dirt = new BlockPos(2, 1, 2);
        helper.setBlock(dirt, Blocks.DIRT);
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(shield.protectionLevel() == 4, "時間結晶触媒で守りが始まらない: " + shield.status());
            BlockPos at = helper.absolutePos(dirt.above());
            helper.getLevel().explode(null, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 3.0F,
                    Level.ExplosionInteraction.TNT);
            Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(3, 1, 4));
            helper.assertTrue(!EventHooks.canEntityGrief(helper.getLevel(), zombie), "範囲内のモブがブロックを荒らせる");
            // このテストの塔だけを見る（ほかのテストの塔が近くにあっても巻き込まない）
            helper.assertTrue(!shield.covers(zombie.position(), 5),
                    "時間結晶触媒なのに湧き止めまで効いている");
            zombie.discard();
        });
        helper.runAtTickTime(10, () -> {
            helper.assertBlockPresent(Blocks.DIRT, dirt);
            helper.succeed();
        });
    }

    @GameTest(template = HUGE, batch = "shield_core", timeoutTicks = 60)
    public static void shieldTowerWithCoreRepelsHostiles(GameTestHelper helper) {
        ShieldTowerBlockEntity shield = buildShield(helper, "singularity_core");
        BlockPos zombiePos = new BlockPos(10, 1, 4);
        Zombie[] zombie = new Zombie[1];
        helper.runAtTickTime(3, () -> {
            helper.assertTrue(shield.protectionLevel() == 5, "コアで完全版にならない: " + shield.status());
            zombie[0] = helper.spawn(EntityType.ZOMBIE, zombiePos);
        });
        helper.runAtTickTime(20, () -> {
            double d = zombie[0].position().distanceTo(Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 1, 4))));
            helper.assertTrue(d > 5, "敵対モブが押し返されない（距離 " + d + "）");
            zombie[0].discard();
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ ワールドライン・アンカー（上位）

    @GameTest(template = EMPTY)
    public static void advancedAnchorScalesAndEmbedsCore(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.WORLDLINE_ANCHOR_ADVANCED.get());
        AdvancedWorldlineAnchorBlockEntity anchor = helper.getBlockEntity(pos);
        anchor.energy().setEnergy(anchor.energy().getMaxEnergyStored());
        anchor.catalystSlot().insertItem(0, new ItemStack(item("time_crystal_catalyst")), false);
        helper.runAtTickTime(2, () -> {
            helper.assertTrue(anchor.loadedRadius() == 3, "時間結晶触媒で半径3にならない: " + anchor.loadedRadius());
            anchor.embed(helper.getLevel());
            anchor.energy().setEnergy(0);
        });
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(anchor.embedded() && anchor.loadedRadius() == AdvancedWorldlineAnchorBlockEntity.EMBEDDED_RADIUS,
                    "コアを埋め込んでも最大半径にならない: " + anchor.loadedRadius());
            helper.assertTrue(anchor.status() == CatalystDeviceBlockEntity.Status.RUNNING, "電力なしで止まった: " + anchor.status());
            helper.assertTrue(anchor.catalyst().isEmpty(), "埋め込み後も触媒が残っている");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ グラビトン・マニピュレーター

    @GameTest(template = EMPTY)
    public static void gravitonManipulatorTargetsAndCrush(GameTestHelper helper) {
        GravitonManipulatorItem manipulator = SinguloItems.GRAVITON_MANIPULATOR.get();
        var golem = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(1, 1, 1));
        helper.assertTrue(manipulator.affects(golem, GravityGauntletItem.Mode.LEVITATE), "HP100のゴーレムを持ち上げられない");
        helper.assertTrue(!GravityGauntletItem.canAffect(golem), "段階3のガントレットでゴーレムを操れてしまう");
        var enderman = helper.spawn(EntityType.ENDERMAN, new BlockPos(6, 1, 6));
        helper.assertTrue(!manipulator.affects(enderman, GravityGauntletItem.Mode.CRUSH), "重力耐性に圧壊が効く");
        var warden = helper.spawn(SinguloEntities.HORIZON_WARDEN.get(), new BlockPos(4, 1, 4));
        helper.assertTrue(!manipulator.affects(warden, GravityGauntletItem.Mode.LEVITATE), "ボスを持ち上げられてしまう");
        helper.assertTrue(!manipulator.affects(warden, GravityGauntletItem.Mode.CRUSH), "遺構のボスに圧壊が効く");
        for (var type : java.util.List.of(SinguloEntities.ECHO_SENTINEL.get(), SinguloEntities.GRAVITY_REMNANT.get())) {
            var boss = type.create(helper.getLevel());
            helper.assertTrue(boss != null && !manipulator.affects(boss, GravityGauntletItem.Mode.CRUSH), "遺構のボスに圧壊が効く: " + type);
        }
        // ほかのmodや本来のボスには、ダメージだけ（上限つき）入る
        var wither = helper.spawn(EntityType.WITHER, new BlockPos(5, 1, 2));
        helper.assertTrue(manipulator.affects(wither, GravityGauntletItem.Mode.CRUSH), "ほかのボスに圧壊のダメージが入らない");
        helper.assertTrue(GravitonManipulatorItem.crushDamage(wither) == GravitonManipulatorItem.BOSS_CRUSH_CAP,
                "ボスへの圧壊ダメージに上限がない: " + GravitonManipulatorItem.crushDamage(wither));
        wither.discard();
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        helper.assertTrue(GravitonManipulatorItem.crushDamage(zombie) == 6.0F, "圧壊が「4＋最大HPの10%」でない");
        warden.discard();
        golem.discard();
        enderman.discard();
        zombie.discard();
        helper.assertTrue(GravityGauntletItem.energy(new ItemStack(manipulator)).getMaxEnergyStored() == GravitonManipulatorItem.CAPACITY,
                "マニピュレーターの電力容量が違う");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void gravitonManipulatorRepelsMobsAndProjectiles(GameTestHelper helper) {
        BlockPos center = new BlockPos(4, 1, 4);
        ArmorStand owner = helper.spawn(EntityType.ARMOR_STAND, center);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, center.east(2));
        zombie.setNoAi(true);
        Arrow arrow = helper.spawn(EntityType.ARROW, center.west(3).above());
        arrow.setDeltaMovement(1.5, 0, 0);                  // 中心に向かって飛んでくる
        Vec3 c = owner.position().add(0, owner.getBbHeight() / 2, 0);
        GravitonManipulatorItem.repelAround(helper.getLevel(), owner, c);
        helper.assertTrue(zombie.getDeltaMovement().x > 0.3, "モブが外へ押し出されない: " + zombie.getDeltaMovement());
        helper.assertTrue(arrow.getDeltaMovement().x < 0, "飛び道具がそれない: " + arrow.getDeltaMovement());
        zombie.discard();
        arrow.discard();
        owner.discard();
        helper.succeed();
    }

    // ------------------------------------------------------------------ メトリック・ドライブ

    @GameTest(template = EMPTY)
    public static void metricDriveChangesGravityAndUsesExoticMatter(GameTestHelper helper) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        try {
            player.getAbilities().instabuild = false;
            ItemStack drive = new ItemStack(SinguloItems.METRIC_DRIVE.get());
            drive.set(SinguloComponents.GRAVITY_MODE.get(), MetricDriveItem.Mode.LOW_GRAVITY.ordinal());
            player.getInventory().setItem(0, drive);
            player.getInventory().setItem(1, new ItemStack(item("exotic_matter"), 2));
            double normal = player.getAttributeValue(Attributes.GRAVITY);
            MetricDriveItem.tick(player);
            ItemStack held = player.getInventory().getItem(0);
            helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.GRAVITY) - normal * 0.25) < 1e-9,
                    "低重力で重力が ×0.25 にならない: " + player.getAttributeValue(Attributes.GRAVITY));
            helper.assertTrue(player.getInventory().getItem(1).getCount() == 1, "エキゾチック物質を使っていない");
            helper.assertTrue(ExoticCharge.get(held) == MetricDriveItem.CHARGE_PER_MATTER - 1, "残量が減らない");

            held.set(SinguloComponents.GRAVITY_MODE.get(), MetricDriveItem.Mode.ZERO_G.ordinal());
            MetricDriveItem.tick(player);
            helper.assertTrue(player.getAttributeValue(NeoForgeMod.CREATIVE_FLIGHT) > 0, "無重力で飛べない");
            helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.GRAVITY) - normal) < 1e-9, "低重力が残っている");

            held.set(SinguloComponents.GRAVITY_MODE.get(), MetricDriveItem.Mode.HIGH_GRAVITY.ordinal());
            MetricDriveItem.tick(player);
            helper.assertTrue(player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) >= 1, "高重力でノックバック無効にならない");
            helper.assertTrue(player.getAttributeValue(NeoForgeMod.CREATIVE_FLIGHT) == 0, "飛行が残っている");

            held.set(SinguloComponents.GRAVITY_MODE.get(), MetricDriveItem.Mode.OFF.ordinal());
            MetricDriveItem.tick(player);
            helper.assertTrue(player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == 0
                    && Math.abs(player.getAttributeValue(Attributes.GRAVITY) - normal) < 1e-9, "停止しても効果が残る");

            // 残量もエキゾチック物質もなければ効かない
            held.set(SinguloComponents.GRAVITY_MODE.get(), MetricDriveItem.Mode.LOW_GRAVITY.ordinal());
            held.set(SinguloComponents.EXOTIC_CHARGE.get(), 0);
            player.getInventory().setItem(1, ItemStack.EMPTY);
            MetricDriveItem.tick(player);
            helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.GRAVITY) - normal) < 1e-9,
                    "エキゾチック物質がないのに効く");
            helper.succeed();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }
}
