package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.api.android.AndroidEscrows;
import io.github.genichimaruo.singulo.api.android.AndroidOrders;
import io.github.genichimaruo.singulo.api.android.AndroidWorkEndpoints;
import io.github.genichimaruo.singulo.api.android.AndroidWorkshops;
import io.github.genichimaruo.singulo.api.machine.MachineReports;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class WorkshopBoundaryGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    private static void pending(GameTestHelper h, int offset, String name, Consumer<BlockPos> probe)
            throws ReflectiveOperationException {
        PendingChunks.check(h, offset, p -> {
            probe.accept(p);
            h.assertTrue(h.getLevel().getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, name + " でチャンクを読み込んだ");
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void workshopQueriesDoNotLoadTheConsole(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var owner = UUID.randomUUID();
        pending(h, 124_000, "注文履歴", p -> h.assertTrue(AndroidOrders.snapshot(level, p, owner).state()
                == AndroidOrders.SnapshotState.UNAVAILABLE, "未読込の作業指令台を使えた"));
        pending(h, 126_000, "接続先の確認", p -> h.assertTrue(AndroidWorkshops.resolve(level, p, owner).isEmpty(), "接続先を取得できた"));
        pending(h, 128_000, "外部接続", p -> h.assertTrue(AndroidWorkEndpoints.link(level, p, owner, p.east())
                == AndroidWorkEndpoints.Result.UNAVAILABLE, "未読込の作業指令台へ接続できた"));
        var sample = new ItemStack(Items.IRON_INGOT);
        pending(h, 130_000, "材料の預け入れ", p -> {
            var result = AndroidEscrows.submit(level, p, owner, UUID.randomUUID(), sample, 1, List.of(sample), null);
            h.assertTrue(!result.acceptedNow() && result.receipt().state() == AndroidOrders.State.UNAVAILABLE
                    && sample.getCount() == 1, "未読込の作業指令台が材料を受け付けた");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void machineQueriesWaitForTheChunk(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        pending(h, 132_000, "装置の報告", p -> h.assertTrue(MachineReports.read(level, p).isEmpty(), "未読込の装置の報告が届いた"));
        pending(h, 134_000, "装置の位置", p -> h.assertTrue(MachineWatch.controller(level, p) == null, "未読込の装置に接続できた"));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void unloadedConsoleKeepsItsRackAndPermissions(GameTestHelper h) throws ReflectiveOperationException {
        var player = TestScope.player(h);
        h.setBlock(AT, SinguloBlocks.ANDROID_RECIPE_RACK.get());
        RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        pending(h, 136_000, "棚の権限確認", p -> {
            rack.setConsole(p);
            h.assertTrue(!rack.mayOperate(player) && p.equals(rack.console()) && rack.consoleEntity() == null,
                    "読み込み途中の作業指令台を壊れたとみなして棚を解放した");
            rack.setConsole(null);
        });
        pending(h, 138_000, "作業位置カード", p -> {
            var card = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
            WorkLocationCardItem.record(card, h.getLevel(), p, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
            rack.useItem(player, card, InteractionHand.MAIN_HAND);
            h.assertTrue(rack.console() == null, "遠くの作業指令台につながった");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void suppliesWaitForReadableStorage(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var owner = UUID.randomUUID();
        h.setBlock(AT, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        pending(h, 140_000, "レシピ検索", p -> {
            console.addLink(p);
            h.assertTrue(console.recipes().isEmpty() && console.hasWorkshopLink(p), "未読込の棚でレシピかリンクが変わった");
            console.removeLink(p);
        });
        pending(h, 142_000, "受け渡し優先度", p -> h.assertTrue(console.priority(p, new ItemStack(Items.IRON_INGOT), true) == 0, "既定値が違う"));
        pending(h, 144_000, "隣の収納", p -> h.assertTrue(SupplyPortBlockEntity.adjacentStore(level, p, Direction.EAST, owner) == null,
                "未読込の資材口から取り出せた"));
        pending(h, 146_000, "隣のタンク", p -> LiquidStores.at(level, p, new HashSet<>()));
        pending(h, 148_000, "組立台", p -> h.assertTrue(AndroidAssembly.table(level, p) == null, "組立台が見えた"));
        pending(h, 150_000, "機械の液体", p -> LiquidStores.machine(level, p, Direction.WEST));
        var player = TestScope.player(h);
        pending(h, 152_000, "倉庫の権限", p -> h.assertTrue(!StorageAccess.allowed(level, p, player), "未読込の収納を開けた"));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void brokenConsoleStillFreesTheRackWhenTheChunkIsReady(GameTestHelper h) {
        var player = TestScope.player(h);
        h.setBlock(AT, SinguloBlocks.ANDROID_RECIPE_RACK.get());
        RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        var pos = h.absolutePos(AT.east()).mutable();
        rack.setConsole(pos);
        pos.move(Direction.UP);
        h.assertTrue(h.absolutePos(AT.east()).equals(rack.console()), "記録後に接続先が動いた");
        h.assertTrue(rack.mayOperate(player) && rack.console() == null, "撤去した指令台が棚をロックし続けた");
        h.succeed();
    }
}
