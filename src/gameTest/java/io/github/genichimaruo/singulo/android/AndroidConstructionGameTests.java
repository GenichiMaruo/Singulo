package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import io.github.genichimaruo.singulo.test.harness.TestNbt;
import io.github.genichimaruo.singulo.compat.NbtCompat;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Instruction;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture;
import io.github.genichimaruo.singulo.test.harness.PendingNoticeCheck;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidConstructionGameTests {
    private static final BlockPos STATION = new BlockPos(3, 1, 3);

    private static RuinAndroid guard(GameTestHelper h, UUID owner) {
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity station = TestBlocks.get(h, STATION);
        station.setOwner(owner);
        RuinAndroid worker = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.makeGuard(owner, h.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
        worker.snapTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 2))));
        h.getLevel().addFreshEntity(worker);
        TestScope.of(h).defer(worker::discard);
        return worker;
    }

    @GameTest(template = "empty")
    public static void constructionAndWorkshopCannotRecruitTheSameGuard(GameTestHelper h) {
        var console = AndroidWorkshopFixture.workshop(h, 2);
        var player = TestScope.player(h);
        var owner = player.getUUID();
        var worker = guard(h, owner);
        var station = h.absolutePos(STATION);
        var selection = List.of(worker.getUUID());
        var delivery = h.absolutePos(AndroidWorkshopFixture.DELIVERY);
        h.assertTrue(console.candidates(player).contains(worker), "割り当て前から作業指令台の候補にいない");
        h.assertFalse(worker.canBuild(new UUID(0, 1)), "別の持ち主の護衛を建設に使えた");
        worker.configure(RuinAndroid.MODE_PROGRAM, 30);
        h.assertFalse(worker.assignConstruction(station), "プログラム用の護衛を建設に使えた");
        worker.configure(RuinAndroid.MODE_GUARD, 30);
        worker.setWorkEnabled(false);
        h.assertFalse(worker.assignConstruction(station), "作業を切った護衛を建設に使えた");
        worker.setWorkEnabled(true);
        h.assertTrue(worker.canBuild(owner) && worker.assignConstruction(station), "空いた護衛に建設を頼めない");
        h.assertTrue(worker.isWorking() && console.busy(worker) && !console.candidates(player).contains(worker),
                "建設中の護衛が作業指令台で空いている");
        h.assertTrue(console.start(player, new ItemStack(Items.STICK), 4, selection, delivery) != null
                && console.orders().isEmpty() && station.equals(worker.constructionStation()), "通常注文が建設の担当を奪った");
        worker.clearConstruction();
        h.assertTrue(console.start(player, new ItemStack(Items.STICK), 4, selection, delivery) == null,
                "建設を終えた護衛に通常注文ができない");
        h.assertFalse(worker.assignConstruction(station), "建設が通常注文の担当を奪った");
        worker.clearConstruction();
        h.assertTrue(worker.isWorking() && console.getBlockPos().equals(worker.workConsole()), "解除の重複で通常注文を消した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void constructionCargoUsesOnlyFreeSlotsAndSurvivesReload(GameTestHelper h) {
        var owner = new UUID(0xB017D, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        var slots = worker.carrySlots();
        var personal = new ItemStack(Items.STONE, 11);
        worker.inventory().setItem(slots[0], personal.copy());
        for (int i = 1; i < slots.length; i++) worker.inventory().setItem(slots[i], new ItemStack(Items.DIRT));
        h.assertFalse(worker.canBuild(owner), "満杯の護衛が建設を請け負った");
        worker.inventory().setItem(slots[1], ItemStack.EMPTY);
        worker.inventory().setItem(slots[2], ItemStack.EMPTY);
        var stone = new ItemStack(Items.STONE, 63);
        var glass = new ItemStack(Items.GLASS, 4);
        var batch = List.of(stone, glass, new ItemStack(Items.STONE, 1));
        h.assertTrue(worker.constructionFreeSlots() == 0 && worker.constructionCapacity(stone) == 0
                && !worker.loadConstruction(batch), "建設の担当外の護衛が建材を受け取った");
        h.assertTrue(worker.assignConstruction(h.absolutePos(STATION)), "建設を割り当てられない");
        h.assertTrue(worker.constructionFreeSlots() == 2 && worker.constructionCapacity(stone) == 128
                && worker.constructionCapacity(ItemStack.EMPTY) == 0, "私物の端数を建材の空きに数えた");
        var excess = List.of(stone, glass, new ItemStack(Items.STONE, 2));
        h.assertTrue(!worker.fitsConstruction(excess) && !worker.loadConstruction(excess)
                && worker.constructionCargo().isEmpty(), "入りきらない建材の一部を受け取った");
        h.assertTrue(worker.fitsConstruction(batch) && worker.loadConstruction(batch), "収まるはずの建材を受け取れない");
        h.assertTrue(worker.constructionFreeSlots() == 0 && worker.constructionCapacity(stone) == 0
                && worker.constructionCapacity(glass) == 60 && !worker.loadConstruction(List.of(glass.copyWithCount(61))),
                "空き枠がないときに端数を超えて受け取った");
        h.assertTrue(stone.getCount() == 63 && glass.getCount() == 4, "渡し元の建材が変わった");
        glass.shrink(1);
        worker.constructionCargo().getFirst().shrink(1);
        TestNbt.load(worker, TestNbt.save(worker));
        h.assertTrue(worker.constructionCargo().size() == 2 && worker.inventory().countItem(Items.STONE) == 75
                && worker.inventory().countItem(Items.GLASS) == 4 && worker.constructionCapacity(stone) == 0
                && worker.constructionCapacity(glass) == 60 && worker.constructionFreeSlots() == 0,
                "再読込で建材の個数か空きが変わった");
        h.assertTrue(worker.takeConstruction(new ItemStack(Items.STONE, 64))
                && worker.constructionFreeSlots() == 1 && worker.constructionCapacity(glass) == 124
                && !worker.takeConstruction(new ItemStack(Items.STONE)) && worker.takeConstruction(new ItemStack(Items.GLASS, 4))
                && worker.constructionCargo().isEmpty(), "取り出した建材に私物が混入した");
        worker.clearConstruction();
        h.assertTrue(ItemStack.matches(personal, worker.inventory().getItem(slots[0]))
                && worker.carrySlots().length == slots.length, "解除後の私物・持ち物の枠が元に戻らない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void constructionCargoSkipsDamagedNotices(GameTestHelper h) {
        var registries = h.getLevel().registryAccess();
        var valid = new CompoundTag();
        valid.store("owner", net.minecraft.core.UUIDUtil.CODEC, new UUID(111, 222));
        valid.put("stack", NbtCompat.save(new ItemStack(Items.COBBLESTONE, 37), registries));
        PendingNoticeCheck.check(h, valid, tag -> PendingConstructionCargo.load(tag, registries)
                .save(new CompoundTag(), registries), "owner", "stack");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fallenBuilderReturnsUnclaimedCargoOnlyOnce(GameTestHelper h) {
        var player = TestScope.player(h);
        var worker = guard(h, player.getUUID());
        var pending = PendingConstructionCargo.get(h.getLevel().getServer());
        var inventory = player.getInventory();
        TestScope.of(h).defer(() -> {
            inventory.clearContent();
            pending.deliver(player);
        });
        for (int slot = 0; slot < net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE; slot++) inventory.setItem(slot, new ItemStack(Items.DIRT, 64));
        inventory.setItem(0, new ItemStack(Items.STONE, 61));
        h.assertTrue(worker.assignConstruction(h.absolutePos(STATION))
                && worker.loadConstruction(List.of(new ItemStack(Items.STONE, 8), new ItemStack(Items.GLASS, 4))),
                "建材を受け取れない");
        h.setBlock(STATION, Blocks.AIR);
        worker.kill(h.getLevel());
        h.assertTrue(worker.constructionStation() == null && worker.inventory().countItem(Items.GLASS) == 0
                && h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds(),
                        e -> e.getItem().is(Items.STONE) || e.getItem().is(Items.GLASS)).isEmpty(), "建材が残ったか地面に落ちた");
        pending.deliver(player);
        h.assertTrue(inventory.countItem(Items.STONE) == 64 && inventory.countItem(Items.GLASS) == 0,
                "持ち主の持ち物に入る分を返せない");
        var registries = h.getLevel().registryAccess();
        var restored = PendingConstructionCargo.load(pending.save(new CompoundTag(), registries), registries);
        inventory.clearContent();
        restored.deliver(player);
        restored.deliver(player);
        h.assertTrue(inventory.countItem(Items.STONE) == 5 && inventory.countItem(Items.GLASS) == 4,
                "再読込で未返却の建材が消えたか二重に返した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void constructionAssignmentSurvivesReloadAndEndsWhenStationIsGone(GameTestHelper h) {
        var owner = new UUID(0xB017D, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        var station = h.absolutePos(STATION);
        var personal = new ItemStack(Items.COPPER_INGOT, 11);
        int slot = worker.carrySlots()[0];
        worker.inventory().setItem(slot, personal.copy());
        h.assertTrue(worker.assignConstruction(station), "建設を割り当てられない");
        var saved = TestNbt.save(worker);
        worker.clearConstruction();
        TestNbt.load(worker, saved);
        h.assertTrue(worker.isWorking() && station.equals(worker.constructionStation()) && worker.workConsole() == null
                && !worker.assignConstruction(station.east()), "再読込で担当が失われるか別の工事に奪われた");
        h.assertTrue(worker.loadConstruction(List.of(new ItemStack(Items.STONE, 5))), "建材を受け取れない");
        h.setBlock(STATION, Blocks.AIR);
        h.succeedWhen(() -> {
            h.assertTrue(worker.constructionStation() == null && !worker.isWorking() && worker.canBuild(owner),
                    "ステーションを外しても建設の担当が残っている");
            h.assertTrue(ItemStack.matches(personal, worker.inventory().getItem(slot)), "持ち主の資材が変わった");
            h.assertTrue(worker.inventory().countItem(Items.STONE) == 5 && worker.constructionCargo().isEmpty(),
                    "返却先を失った建材を持ち物に残せない");
            worker.assignWork(station, 1);
            h.assertFalse(worker.takeFromCarry(new ItemStack(Items.STONE), 1), "別の注文が返却待ちだった建材を使った");
            worker.clearWork();
        });
    }

    /** 立ち位置と作業の順序だけを固定し、移動・浮上・着地は実際の作業 AI で行う。 */
    private static final class MovementStation extends ConstructionStationBlockEntity {
        private final AABB bounds;
        Instruction step;
        int arrivals;

        MovementStation(GameTestHelper h, Instruction step) {
            super(h.absolutePos(STATION), h.getLevel().getBlockState(h.absolutePos(STATION)));
            bounds = h.getBounds();
            this.step = step;
        }

        @Override public AABB workBounds() { return bounds; }
        @Override public Instruction instruction(RuinAndroid worker) { return step; }
        @Override public void arrived(RuinAndroid worker, Instruction reached) {
            if (reached.action() == Action.PLACE) {
                if (!worker.takeConstruction(new ItemStack(Items.STONE))) return;
                worker.level().setBlockAndUpdate(reached.target(), Blocks.STONE.defaultBlockState());
                step = new Instruction(Action.WAIT, reached.stand(), reached.target());
            }
            arrivals++;
        }
    }

    private static MovementStation movementStation(GameTestHelper h, RuinAndroid worker, Instruction step) {
        var dock = new BlockPos(2, 1, 4);
        h.setBlock(dock, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity home = TestBlocks.get(h, dock);
        var registries = h.getLevel().registryAccess();
        var tag = home.saveWithoutMetadata(registries);
        tag.put("android0", NbtCompat.createUUID(worker.getUUID()));
        TestNbt.load(home, tag, registries);
        home.setOwner(worker.owner());
        var station = new MovementStation(h, step);
        h.getLevel().setBlockEntity(station);
        station.setOwner(worker.owner());
        station.energy().generate(ConstructionStationBlockEntity.COST);
        h.assertTrue(worker.assignConstruction(station.getBlockPos()), "建設を割り当てられない");
        return station;
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void builderBacksUpAndSidestepsWithoutTurningAway(GameTestHelper h) {
        var worker = guard(h, new UUID(0xB017D, h.absolutePos(STATION).asLong()));
        for (var p : BlockPos.betweenClosed(1, 0, 1, 3, 0, 3)) h.setBlock(p, Blocks.STONE);
        var first = h.absolutePos(new BlockPos(1, 1, 1));
        var second = first.east(2);
        worker.snapTo(Vec3.atBottomCenterOf(first.south(2)), 0, 0);
        worker.setYBodyRot(0);
        var station = movementStation(h, worker, new Instruction(Action.PLACE, first, first.south()));
        h.assertTrue(worker.loadConstruction(List.of(new ItemStack(Items.STONE, 2))), "建材を受け取れない");
        // 南向きに施工する。終点だけでなく、後退・横移動の最中も胴体の向きを調べる。
        class Motion implements Runnable {
            int backward, sideways;

            @Override public void run() {
                var delta = worker.position().subtract(Vec3.atBottomCenterOf(first));
                if (delta.z > 0.1 && delta.z < 1.9) backward++;
                if (delta.x > 0.1 && delta.x < 1.9) sideways++;
                h.assertTrue(Math.abs(Mth.wrapDegrees(worker.yBodyRot)) < 30,
                        "作業方向から胴体が逸れた " + worker.yBodyRot + " at " + worker.position());
            }
        }
        var motion = new Motion();
        h.onEachTick(motion);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(station.arrivals == 1, "後退して設置できない"))
                .thenExecute(() -> {
                    h.assertTrue(motion.backward >= 2 && worker.position().distanceTo(Vec3.atBottomCenterOf(first)) < 0.03,
                            "後退して最初の立ち位置に到着しなかった");
                    station.step = new Instruction(Action.PLACE, second, second.south());
                }).thenWaitUntil(() -> h.assertTrue(station.arrivals == 2, "横移動して設置できない"))
                .thenExecute(() -> {
                    h.assertTrue(motion.sideways >= 2 && worker.position().distanceTo(Vec3.atBottomCenterOf(second)) < 0.03,
                            "横移動して次の立ち位置に到着しなかった");
                    h.assertTrue(worker.constructionCargo().isEmpty() && h.getLevel().getBlockState(first.south()).is(Blocks.STONE)
                            && h.getLevel().getBlockState(second.south()).is(Blocks.STONE), "2個の建材を設置できなかった");
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void builderHoversForTheNewFloorAcrossPowerLossAndReload(GameTestHelper h) {
        var owner = new UUID(0xB017D, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        var origin = new BlockPos(2, 1, 2);
        var start = h.absolutePos(origin);
        var hover = Vec3.atBottomCenterOf(start.above()).add(0, 0.04, 0);
        h.setBlock(origin.below(), Blocks.STONE);
        worker.snapTo(Vec3.atBottomCenterOf(start).add(0.2, 0, 0));
        var station = movementStation(h, worker, new Instruction(Action.RISE, start.above(), start));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(station.arrivals == 1, "次の段に浮上しない"))
                .thenIdle(4).thenExecute(() -> {
                    h.assertTrue(station.arrivals == 1 && worker.floating() && worker.position().distanceTo(hover) < 0.03,
                            "足場待ちの位置がずれたか到着通知を繰り返した");
                    worker.move(MoverType.PISTON, new Vec3(0.5, 0, 0));
                    worker.move(MoverType.SELF, new Vec3(0, 0, -0.9));
                    h.assertTrue(worker.position().distanceTo(hover) < 0.03, "浮上中に足場の生成位置から押し出された");
                    station.energy().consume(ConstructionStationBlockEntity.COST);
                }).thenWaitUntil(() -> h.assertTrue(worker.onGround() && !worker.floating() && worker.blockPosition().equals(start),
                        "停電で元の段に降りなかった"))
                .thenExecute(() -> station.energy().generate(ConstructionStationBlockEntity.COST))
                .thenWaitUntil(() -> h.assertTrue(station.arrivals == 2 && worker.floating(), "復電しても再上昇しない"))
                .thenExecute(() -> TestNbt.load(worker, TestNbt.save(worker)))
                .thenIdle(5).thenExecute(() -> {
                    h.assertTrue(worker.floating() && worker.position().distanceTo(hover) < 0.03, "再読込で足場待ちを維持できない");
                    h.setBlock(origin, SinguloBlocks.CONSTRUCTION_SCAFFOLD.get());
                    h.setBlock(origin.east(), SinguloBlocks.CONSTRUCTION_SCAFFOLD.get());
                }).thenWaitUntil(() -> h.assertTrue(!worker.floating() && worker.onGround() && worker.blockPosition().equals(start.above()),
                        "新しい足場に着地しない"))
                .thenExecute(() -> station.step = new Instruction(Action.WAIT, start.above().east(), start))
                .thenWaitUntil(() -> h.assertTrue(!worker.floating() && worker.onGround()
                        && worker.blockPosition().equals(start.above().east()), "新しい段で歩き出せない"))
                .thenSucceed();
    }

    /** 昇降中の保存を復元し、戦闘で作業が止まった瞬間に担当も解除される場合。 */
    @GameTest(template = "large")
    public static void interruptedConstructionLiftBrakesUntilFirstLanding(GameTestHelper h) {
        var worker = guard(h, new UUID(0xB017D, h.absolutePos(STATION).asLong()));
        var bottom = STATION.west();
        h.setBlock(bottom.below(), Blocks.STONE);
        var start = Vec3.atBottomCenterOf(h.absolutePos(bottom.above(7)));
        worker.snapTo(start);
        worker.setOnGround(false);
        h.assertTrue(worker.assignConstruction(h.absolutePos(STATION)), "建設を割り当てられない");
        var saved = TestNbt.save(worker);
        saved.putBoolean("construction_lift", true);
        TestNbt.load(worker, saved);
        // A server mock player may be ignored by NeoForge's target event. Use a hostile
        // entity and assert the test actually enters the combat transition before moving.
        var hostile = h.spawn(net.minecraft.world.entity.EntityType.HUSK, bottom.south(2));
        worker.setTarget(hostile);
        h.assertTrue(worker.getTarget() == hostile, "Combat target was not assigned");
        worker.setDeltaMovement(0, -1.5, 0);
        float health = worker.getHealth();
        worker.travel(Vec3.ZERO);
        h.assertTrue(start.y - worker.getY() > 0 && start.y - worker.getY() < 0.4, "戦闘への切り替えで急落下した");
        worker.clearConstruction();
        TestNbt.load(worker, TestNbt.save(worker));
        for (int i = 0; i < 32 && !worker.onGround(); i++) worker.travel(Vec3.ZERO);
        h.assertTrue(worker.onGround() && worker.getHealth() == health, "担当解除・再読込の後、無傷で着地できない");
        worker.travel(Vec3.ZERO);
        worker.snapTo(start);
        worker.setOnGround(false);
        worker.setDeltaMovement(0, -1.5, 0);
        worker.travel(Vec3.ZERO);
        h.assertTrue(start.y - worker.getY() > 1, "工事を離れた後の普通の落下にまで減速が残った");
        h.succeed();
    }
}
