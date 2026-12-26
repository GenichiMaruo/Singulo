package io.github.genichimaruo.singulo.raid;

import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RaidUpdateGameTests {
    private static final BlockPos SITE = new BlockPos(4, 2, 3);

    private record Attack(LureBeaconBlockEntity beacon, RuinAndroid raider) {}

    private static Attack start(GameTestHelper h) {
        var home = new BlockPos(2, 2, 3);
        h.setBlock(home, SinguloBlocks.LURE_BEACON.get());
        var beacon = (LureBeaconBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, home);
        var raider = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        raider.snapTo(h.absolutePos(home.north()).getCenter());
        beacon.adoptForTest(h.getLevel(), raider);
        return new Attack(beacon, raider);
    }

    private static void replace(GameTestHelper h) {
        h.setBlock(SITE, Blocks.STONE);
        h.setBlock(SITE, Blocks.CHEST);
        ((ChestBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, SITE)).setItem(0, new ItemStack(Items.DIAMOND, 7));
    }

    private static boolean intact(GameTestHelper h) {
        return h.getLevel().getBlockEntity(h.absolutePos(SITE)) instanceof ChestBlockEntity chest
                && chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 7;
    }

    @GameTest(template = "empty")
    public static void breachCannotTakeAReplacementChestOfTheSameType(GameTestHelper h) {
        var a = start(h);
        h.setBlock(SITE, Blocks.CHEST);
        var pos = h.absolutePos(SITE);
        Consumer<BreakBlockEvent> listener = e -> {
            if (e.getPos().equals(pos)) replace(h);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            boolean taken = RaidBreach.breakAndCarry(h.getLevel(), a.raider, a.beacon, pos);
            h.assertTrue(!taken && intact(h) && a.raider.raidLoot().isEmpty() && a.beacon.marks().isEmpty(), "破壊許可の照会中に交換した収納を持ち去った");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            a.beacon.finish(h.getLevel(), false);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void breachStopsWhenPermissionCheckEndsTheRaid(GameTestHelper h) {
        var a = start(h);
        h.setBlock(SITE, Blocks.GLASS);
        var pos = h.absolutePos(SITE);
        Consumer<BreakBlockEvent> listener = e -> {
            if (e.getPos().equals(pos)) a.beacon.finish(h.getLevel(), false);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            boolean taken = RaidBreach.breakAndCarry(h.getLevel(), a.raider, a.beacon, pos);
            h.assertTrue(!a.beacon.active() && !taken && h.getBlockState(SITE).is(Blocks.GLASS) && a.raider.raidLoot().isEmpty(), "防衛戦の終了後に建材を持ち去った");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void canceledHologramLeavesReplacementInventoryAlone(GameTestHelper h) {
        place(h, true, false);
    }

    @GameTest(template = "empty")
    public static void hologramRejectsReplacementBeforeRecordingBridge(GameTestHelper h) {
        place(h, false, false);
    }

    @GameTest(template = "empty")
    public static void hologramDoesNotOutliveRaidEndedDuringPlacement(GameTestHelper h) {
        place(h, false, true);
    }

    private static void place(GameTestHelper h, boolean cancel, boolean finish) {
        var a = start(h);
        var pos = h.absolutePos(SITE);
        Consumer<BlockEvent.EntityPlaceEvent> listener = e -> {
            if (!e.getPos().equals(pos)) return;
            if (finish) a.beacon.finish(h.getLevel(), false);
            else replace(h);
            if (cancel) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            boolean placed = a.beacon.placeHologram(h.getLevel(), a.raider, pos);
            h.assertTrue(!placed && a.beacon.holograms().isEmpty() && (finish ? !a.beacon.active() && h.getBlockState(SITE).isAir() : intact(h)),
                    "交換後の収納を消したか、無効な足場を記録した");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            if (a.beacon.active()) a.beacon.finish(h.getLevel(), false);
        }
        h.succeed();
    }
}
