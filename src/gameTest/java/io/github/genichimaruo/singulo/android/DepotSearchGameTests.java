package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class DepotSearchGameTests {
    private static final BlockPos CENTER = new BlockPos(7, 4, 7);
    private static final BlockPos BOX = CENTER.east();

    private static RuinAndroid worker(GameTestHelper h) {
        var android = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel());
        android.moveTo(h.absolutePos(CENTER).getCenter());
        android.makeGuard(new UUID(35, 910), h.absolutePos(CENTER), RuinAndroid.MODE_GUARD, 20);
        android.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(Items.DIAMOND, 7));
        return android;
    }

    private static BlockPos target(RuinAndroid android) throws ReflectiveOperationException {
        var field = RuinAndroid.class.getDeclaredField("stashTarget");
        field.setAccessible(true);
        return (BlockPos) field.get(android);
    }

    private static void hook(GameTestHelper h, Consumer<PlayerInteractEvent.RightClickBlock> action) {
        Consumer<PlayerInteractEvent.RightClickBlock> listener = event -> {
            if (event.getLevel() == h.getLevel() && event.getPos().equals(h.absolutePos(BOX))) action.accept(event);
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        TestScope.of(h).defer(() -> MinecraftForge.EVENT_BUS.unregister(listener));
    }

    @GameTest(setupTicks = 20, template = "huge")
    public static void stashSkipsInaccessibleStorage(GameTestHelper h) throws ReflectiveOperationException {
        var android = worker(h);
        h.setBlock(BOX, Blocks.BARREL);
        h.setBlock(CENTER.west(2), Blocks.BARREL);
        hook(h, event -> event.setCanceled(true));
        h.assertTrue(android.requestStash() == null && h.absolutePos(CENTER.west(2)).equals(target(android)), "開けない樽を選んだ");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "huge")
    public static void stashDoesNotOpenTheUnlootedHalfOfAChest(GameTestHelper h) throws ReflectiveOperationException {
        var android = worker(h);
        var type = net.minecraft.world.level.block.ChestBlock.TYPE;
        h.setBlock(BOX, Blocks.CHEST.defaultBlockState().setValue(type, net.minecraft.world.level.block.state.properties.ChestType.LEFT));
        h.setBlock(BOX.east(), Blocks.CHEST.defaultBlockState().setValue(type, net.minecraft.world.level.block.state.properties.ChestType.RIGHT));
        net.minecraft.world.level.block.entity.ChestBlockEntity other = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, BOX.east());
        other.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.SPAWN_BONUS_CHEST, 0);
        var probe = RuinAndroid.class.getDeclaredMethod("stashable", BlockPos.class);
        probe.setAccessible(true);
        boolean usable = (boolean) probe.invoke(android, h.absolutePos(BOX));
        h.assertTrue(!usable && other.saveWithoutMetadata().contains("LootTable"), "ラージチェストの反対側の戦利品を開けた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "huge")
    public static void stashKeepsLegacyTieOrder(GameTestHelper h) throws ReflectiveOperationException {
        var android = worker(h);
        for (var box : java.util.List.of(BOX, CENTER.north(), CENTER.above(), CENTER.west())) h.setBlock(box, Blocks.BARREL);
        h.assertTrue(android.requestStash() == null && h.absolutePos(CENTER.north()).equals(target(android)), "同じ距離の預け先の優先順が変わった");
        h.succeed();
    }

    private static void arrive(GameTestHelper h, boolean replace) throws ReflectiveOperationException {
        var android = worker(h);
        h.setBlock(BOX, Blocks.BARREL);
        h.assertTrue(android.requestStash() == null && h.absolutePos(BOX).equals(target(android)), "樽に向かえない");
        if (replace) h.setBlock(BOX, Blocks.HOPPER);
        else hook(h, event -> event.setCanceled(true));
        var constructor = Class.forName(RuinAndroid.class.getName() + "$StashGoal").getDeclaredConstructor(RuinAndroid.class);
        constructor.setAccessible(true);
        ((Goal) constructor.newInstance(android)).tick();
        Container box = (Container) h.getLevel().getBlockEntity(h.absolutePos(BOX));
        h.assertTrue(android.inventory().countItem(Items.DIAMOND) == 7 && box.isEmpty(), "到着時に預けられない場所へ荷物を入れた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "huge")
    public static void stashRechecksPermissionOnArrival(GameTestHelper h) throws ReflectiveOperationException {
        arrive(h, false);
    }

    @GameTest(setupTicks = 20, template = "huge")
    public static void stashDoesNotFillReplacementMachines(GameTestHelper h) throws ReflectiveOperationException {
        arrive(h, true);
    }

    @GameTest(setupTicks = 20, template = "huge")
    public static void storageAccessDoesNotPassToANewBox(GameTestHelper h) {
        var android = worker(h);
        h.setBlock(BOX, Blocks.BARREL);
        hook(h, event -> {
            h.setBlock(BOX, Blocks.AIR);
            h.setBlock(BOX, Blocks.BARREL);
        });
        h.assertFalse(android.program.mayAccessStorage(h.getLevel(), h.absolutePos(BOX)), "開ける権限が交換後の樽へ移った");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "huge")
    public static void stashDoesNotLoadCandidateChunks(GameTestHelper h) throws ReflectiveOperationException {
        var android = worker(h);
        var probe = RuinAndroid.class.getDeclaredMethod("stashable", BlockPos.class);
        probe.setAccessible(true);
        PendingChunks.check(h, 224_000, pos -> {
            try {
                h.assertFalse((boolean) probe.invoke(android, pos), "未確認の箱を選んだ");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
            var source = h.getLevel().getChunkSource();
            h.assertTrue(source.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null, "候補の確認で地形を読み込んだ");
        });
        h.succeed();
    }
}
