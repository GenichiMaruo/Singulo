package io.github.genichimaruo.singulo.android.work;

import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.CHEST;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.SUPPLY;
import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.staffedWorkshop;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/**
 * 0.26.0: 誘引ビーコンの建て直しの印を、作業指令台の建て直しの注文でアンドロイドが置き直す（docs/0.26.0/README.md）。
 * 注文は範囲の操作できるアンドロイドを集めるので、ほかのクラスの持ち主のいない護衛を雇わないよう、専用のバッチで動かす。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class RebuildOrderGameTests {
    private static final String BATCH = "android_rebuild";
    private static final BlockPos BEACON = new BlockPos(0, 1, 4), STONE = new BlockPos(2, 1, 6), FURNACE = new BlockPos(4, 1, 6),
            BOX = new BlockPos(6, 1, 4);

    private static LureBeaconBlockEntity beacon(GameTestHelper h) {
        h.setBlock(BEACON, SinguloBlocks.LURE_BEACON.get());
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, BEACON);
    }

    private static Player owner(GameTestHelper h, WorkConsoleBlockEntity c) {
        return h.getLevel().getPlayerByUUID(c.owner());
    }

    private static BlockState furnaceEast() {
        return Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.EAST);
    }

    /** 部隊が持ち去ったときと同じ形の、中身ごとのチェスト（ダイヤ5個）。 */
    private static ItemStack packedChest(GameTestHelper h) {
        ChestBlockEntity chest = new ChestBlockEntity(h.absolutePos(BOX), Blocks.CHEST.defaultBlockState());
        chest.setLevel(h.getLevel());
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5));
        return io.github.genichimaruo.singulo.raid.RaidBreach.packContents(h.getLevel(), chest, new ItemStack(Items.CHEST));
    }

    private static void stock(GameTestHelper h, ItemStack... stacks) {
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, CHEST);
        for (int i = 0; i < stacks.length; i++) chest.setItem(1 + i, stacks[i]);
    }

    private static int stocked(GameTestHelper h, net.minecraft.world.item.Item item) {
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, CHEST);
        int n = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) if (chest.getItem(i).is(item)) n += chest.getItem(i).getCount();
        return n;
    }

    /** 1つの建て直しの作業を、歩かずに最後まで進める（取りに行く・置く）。置いた結果を返す。 */
    private static WorkConsoleBlockEntity.RebuildResult work(GameTestHelper h, WorkConsoleBlockEntity c, RuinAndroid a, WorkJob job) {
        h.assertTrue(job.type() == WorkJob.Type.REBUILD, "Expected a rebuild job, got " + job.type());
        var route = c.planPickup(job, a.blockPosition());
        h.assertTrue(route != null, "No pickup for " + job.fetch());
        for (var p : route) h.assertTrue(c.fetchAt(a, job, p), "Fetch failed at " + p.point());
        var result = c.rebuildAt(a, job);
        c.complete(job);
        return result;
    }

    /** アンドロイドが歩いて、資材口の石とかまど（東向き）、ビーコンの枠の中身ごとのチェストを、元の場所と向きに置き直す。 */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1600)
    public static void rebuildOrderRestoresMarksWithFacingAndContents(GameTestHelper h) {
        var c = staffedWorkshop(h, true).console();
        stock(h, new ItemStack(Items.STONE), new ItemStack(Items.FURNACE));
        LureBeaconBlockEntity b = beacon(h);
        // ビーコンが読み込まれた一覧に入るのは、置いた次の tick
        h.runAfterDelay(2, () -> {
            b.mark(h.absolutePos(STONE), Blocks.STONE.defaultBlockState());
            b.mark(h.absolutePos(FURNACE), furnaceEast());
            b.mark(h.absolutePos(BOX), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST));
            b.deposit(packedChest(h));
            long now = h.getLevel().getGameTime();
            h.assertTrue(c.rebuildAllowed(now), "The first rebuild request was rejected");
            var message = c.orderRebuild(owner(h, c));
            h.assertTrue(!c.rebuildAllowed(now + 19) && c.rebuildAllowed(now + 20), "Incorrect rebuild request cooldown");
            h.assertTrue(c.orders().size() == 1 && c.orders().getFirst().rebuild != null, "No rebuild order: " + message.getString());
            h.assertTrue(c.orders().getFirst().rebuild.count(RebuildPlan.PENDING) == 3, "Three marks expected: " + message.getString());
            h.succeedWhen(() -> {
                h.assertBlockPresent(Blocks.STONE, STONE);
                h.assertBlockState(FURNACE, s -> s == furnaceEast(), state -> net.minecraft.network.chat.Component.literal("Furnace facing lost"));
                h.assertBlockState(BOX, s -> s.is(Blocks.CHEST) && s.getValue(ChestBlock.FACING) == Direction.WEST, state -> net.minecraft.network.chat.Component.literal("Chest facing lost"));
                ChestBlockEntity box = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, BOX);
                h.assertTrue(box.getItem(0).is(Items.DIAMOND) && box.getItem(0).getCount() == 5, "Chest contents lost");
                h.assertTrue(stocked(h, Items.STONE) == 0 && stocked(h, Items.FURNACE) == 0, "Supply not used");
                h.assertTrue(b.rewards().getStackInSlot(0).isEmpty(), "Packed chest not taken from the beacon");
                h.assertTrue(c.orders().isEmpty(), "Order not finished");
                h.assertTrue(b.marks().isEmpty(), "Marks not cleared");
            });
        });
    }

    /** ほかの物がある場所と、土地保護（EntityPlaceEvent の取り消し）のある場所はとばし、物は資材口へ戻る。同じ作業で二度は置かない。 */
    @GameTest(template = "empty", batch = BATCH)
    public static void rebuildSkipsOccupiedAndProtectedSpotsWithoutLosingItems(GameTestHelper h) {
        var c = staffedWorkshop(h, false).console();
        RuinAndroid a = h.getLevel().getEntitiesOfClass(RuinAndroid.class, new net.minecraft.world.phys.AABB(c.getBlockPos()).inflate(8))
                .getFirst();
        var door = new BlockPos(3, 1, 7);
        var bed = new BlockPos(6, 1, 6);
        h.setBlock(door.below(), Blocks.STONE);
        h.setBlock(bed.below(), Blocks.STONE);
        h.setBlock(bed.east().below(), Blocks.STONE);
        stock(h, new ItemStack(Items.STONE, 3), new ItemStack(Items.OAK_DOOR), new ItemStack(Items.RED_BED));
        LureBeaconBlockEntity b = beacon(h);
        // ビーコンが読み込まれた一覧に入るのは、置いた次の tick
        h.runAfterDelay(2, () -> {
            b.mark(h.absolutePos(STONE), Blocks.STONE.defaultBlockState());
            b.mark(h.absolutePos(FURNACE), Blocks.STONE.defaultBlockState());
            b.mark(h.absolutePos(BOX), Blocks.STONE.defaultBlockState());
            b.mark(h.absolutePos(door), Blocks.OAK_DOOR.defaultBlockState());
            b.mark(h.absolutePos(bed), Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.EAST));
            c.orderRebuild(owner(h, c));
            h.assertTrue(c.orders().size() == 1, "No rebuild order");
            h.setBlock(FURNACE, Blocks.DIRT);                     // 注文のあとで、ほかの物が置かれた
            h.setBlock(door.above(), Blocks.BRICKS);
            BlockPos protectedPos = h.absolutePos(BOX);
            BlockPos protectedBedHead = h.absolutePos(bed.east());
            boolean[] checkedBed = {false};
            java.util.function.Consumer<net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent> guard = e -> {
                if (e.getPos().equals(protectedPos)) e.setCanceled(true);
                if (e instanceof net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent multi
                        && multi.getReplacedBlockSnapshots().stream().anyMatch(s -> s.getPos().equals(protectedBedHead))) {
                    checkedBed[0] = true;
                    e.setCanceled(true);
                }
            };
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(guard);
            try {
                int placed = 0, skipped = 0;
                for (int i = 0; i < 5; i++) {
                    WorkJob job = c.requestJob(a);
                    var result = work(h, c, a, job);
                    if (result == WorkConsoleBlockEntity.RebuildResult.PLACED) {
                        placed++;
                        h.assertTrue(c.rebuildAt(a, job) == WorkConsoleBlockEntity.RebuildResult.SKIP, "Same job placed twice");
                    } else {
                        skipped++;
                        // 作業者は、とばした物を資材の受け渡し場所へ戻してから次をもらう
                        h.assertTrue(c.depositAt(a, null, h.absolutePos(SUPPLY)), "Skipped item could not be returned");
                    }
                }
                h.assertTrue(placed == 1 && skipped == 4 && checkedBed[0], "Placed " + placed + ", skipped " + skipped);
            } finally {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(guard);
            }
            h.assertBlockPresent(Blocks.STONE, STONE);
            h.assertBlockPresent(Blocks.DIRT, FURNACE);
            h.assertBlockPresent(Blocks.AIR, BOX);
            h.assertBlockPresent(Blocks.BRICKS, door.above());
            h.assertBlockPresent(Blocks.AIR, door);
            h.assertBlockPresent(Blocks.AIR, bed);
            h.assertBlockPresent(Blocks.AIR, bed.east());
            h.assertTrue(stocked(h, Items.OAK_DOOR) == 1 && stocked(h, Items.RED_BED) == 1, "Skipped paired block items were lost");
            int carried = 0;
            for (int slot : a.carrySlots()) if (a.inventory().getItem(slot).is(Items.STONE)) carried += a.inventory().getItem(slot).getCount();
            h.assertTrue(carried + stocked(h, Items.STONE) == 2, "Skipped items lost or duplicated: carried " + carried);
            h.assertTrue(c.orders().isEmpty(), "Order not finished after skipping");
            h.succeed();
        });
    }

    /**
     * たどり着けない・物がない失敗を {@link RebuildPlan#MAX_TRIES} 回くり返した印はとばし、注文が終わって予約を返す（次の注文を受け付ける）。
     * 失敗のたびに少し待つ。DEFERRED（試さずに返した作業）は数えない。
     */
    @GameTest(template = "empty", batch = BATCH)
    public static void rebuildGivesUpOnAMarkThatKeepsFailing(GameTestHelper h) {
        var c = staffedWorkshop(h, false).console();
        RuinAndroid a = h.getLevel().getEntitiesOfClass(RuinAndroid.class, new net.minecraft.world.phys.AABB(c.getBlockPos()).inflate(8))
                .getFirst();
        stock(h, new ItemStack(Items.STONE));
        LureBeaconBlockEntity b = beacon(h);
        // ビーコンが読み込まれた一覧に入るのは、置いた次の tick
        h.runAfterDelay(2, () -> {
            b.mark(h.absolutePos(STONE), Blocks.STONE.defaultBlockState());
            c.orderRebuild(owner(h, c));
            h.assertTrue(c.orders().size() == 1, "No rebuild order");
            WorkOrder o = c.orders().getFirst();
            RebuildPlan.Entry e = o.rebuild.entries.getFirst();
            WorkJob deferred = c.requestJob(a);
            h.assertTrue(deferred.type() == WorkJob.Type.REBUILD, "No rebuild job");
            c.fail(deferred, WorkConsoleBlockEntity.Failure.DEFERRED);
            h.assertTrue(e.status == RebuildPlan.PENDING && e.tries == 0, "Deferred job counted as a try: tries " + e.tries);
            for (int i = 1; i <= RebuildPlan.MAX_TRIES; i++) {
                o.retryAt = 0;
                WorkJob job = c.requestJob(a);
                h.assertTrue(job.type() == WorkJob.Type.REBUILD, "No rebuild job on try " + i + ": " + job.type());
                c.fail(job, i % 2 == 0 ? WorkConsoleBlockEntity.Failure.MISSING : WorkConsoleBlockEntity.Failure.UNREACHABLE);
                if (i < RebuildPlan.MAX_TRIES) {
                    h.assertTrue(e.status == RebuildPlan.PENDING && e.tries == i, "Try " + i + " not counted: tries " + e.tries);
                    h.assertTrue(c.requestJob(a).type() == WorkJob.Type.WAIT, "Failed mark leased again without waiting");
                }
            }
            h.assertTrue(e.status == RebuildPlan.SKIPPED, "Mark not skipped after " + RebuildPlan.MAX_TRIES + " failures");
            h.assertTrue(c.orders().isEmpty(), "Order not finished after giving up");
            h.assertTrue(stocked(h, Items.STONE) == 1, "Reserved stone lost or duplicated");
            h.assertTrue(!c.orderRebuild(owner(h, c)).getString().equals(
                    net.minecraft.network.chat.Component.translatable("gui.singulo.work_console.rebuild.busy").getString()),
                    "Console still busy after the order gave up");
            h.assertTrue(c.orders().size() == 1, "New rebuild order refused");
            h.succeed();
        });
    }

    /** 置く物がどこにもなければ注文は出ない。読み込み直しても、渡した作業の印は受け持ちのまま続けられる。 */
    @GameTest(template = "empty", batch = BATCH)
    public static void rebuildOrderNeedsItemsAndSurvivesSaveRestore(GameTestHelper h) {
        var c = staffedWorkshop(h, false).console();
        RuinAndroid a = h.getLevel().getEntitiesOfClass(RuinAndroid.class, new net.minecraft.world.phys.AABB(c.getBlockPos()).inflate(8))
                .getFirst();
        LureBeaconBlockEntity b = beacon(h);
        // ビーコンが読み込まれた一覧に入るのは、置いた次の tick
        h.runAfterDelay(2, () -> {
            b.mark(h.absolutePos(STONE), Blocks.STONE.defaultBlockState());
            var none = c.orderRebuild(owner(h, c));
            h.assertTrue(c.orders().isEmpty() && none.getString().equals(
                    net.minecraft.network.chat.Component.translatable("gui.singulo.work_console.rebuild.no_items").getString()), "Order without items: " + none.getString());
            b.deposit(new ItemStack(Items.STONE));
            c.orderRebuild(owner(h, c));
            h.assertTrue(c.orders().size() == 1, "No rebuild order");
            h.assertTrue(c.orderRebuild(owner(h, c)).getString().equals(
                    net.minecraft.network.chat.Component.translatable("gui.singulo.work_console.rebuild.busy").getString()), "Second order accepted");
            WorkJob job = c.requestJob(a);
            h.assertTrue(job.type() == WorkJob.Type.REBUILD, "No rebuild job");
            var reg = h.getLevel().registryAccess();
            var tag = c.saveWithoutMetadata(reg);
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(c, tag, reg);
            var plan = c.orders().getFirst().rebuild;
            h.assertTrue(plan != null && plan.entries.getFirst().status == RebuildPlan.LEASED, "Lease lost on reload");
            h.assertTrue(h.absolutePos(STONE).equals(c.rebuildTarget(job)), "Target lost on reload");
            var route = c.planPickup(job, a.blockPosition());
            h.assertTrue(route != null && route.size() == 1, "Missing reserved beacon pickup");
            b.setStarterForTest(java.util.UUID.randomUUID());
            h.assertFalse(c.fetchAt(a, job, route.getFirst()), "Collected rewards after losing permission");
            h.assertTrue(b.rewards().getStackInSlot(0).is(Items.STONE), "Denied pickup removed a reward");
            b.setStarterForTest(c.owner());
            h.assertTrue(work(h, c, a, job) == WorkConsoleBlockEntity.RebuildResult.PLACED, "Could not continue after reload");
            h.assertBlockPresent(Blocks.STONE, STONE);
            h.assertTrue(stocked(h, Items.STONE) == 0 && c.orders().isEmpty(), "Item duplicated or order left");
            h.succeed();
        });
    }
}
