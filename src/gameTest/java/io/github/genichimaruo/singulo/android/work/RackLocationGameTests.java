package io.github.genichimaruo.singulo.android.work;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RackLocationGameTests {
    private static RecipeRackBlockEntity rack(GameTestHelper h) {
        var level = h.getLevel();
        var p = h.absolutePos(new BlockPos(2, 1, 2));
        var rack = new RecipeRackBlockEntity(p, SinguloBlocks.ANDROID_RECIPE_RACK.get().defaultBlockState());
        var card = new ItemStack(SinguloItems.RECIPE_CARD.get());
        var grid = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        grid.set(0, new ItemStack(Items.OAK_LOG));
        new RecipeData(grid, new ItemStack(Items.OAK_PLANKS, 4)).write(card, level.registryAccess());
        for (int row = 0; row < RecipeRackBlockEntity.ROWS; row++) {
            var location = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
            WorkLocationCardItem.record(location, level, p.east(row), Blocks.CRAFTING_TABLE);
            int start = row * RecipeRackBlockEntity.COLS;
            rack.items().setStackInSlot(start, location);
            for (int col = 1; col <= 8; col++) rack.items().setStackInSlot(start + col, card.copy());
        }
        return rack;
    }

    @GameTest(template = "empty")
    public static void missingLocationNeverTargetsOrigin(GameTestHelper h) {
        var rack = rack(h);
        var card = rack.items().getStackInSlot(0);
        CustomData.update(DataComponents.CUSTOM_DATA, card, t -> t.getCompoundOrEmpty("work_location").remove("pos"));
        var out = new ArrayList<RecipeRackBlockEntity.Entry>();
        rack.entries(h.getLevel(), out);
        h.assertTrue(WorkLocationCardItem.pos(card) == null && !WorkLocationCardItem.sameDimension(card, h.getLevel())
                && out.size() == 40, "座標の欠けた作業位置カードが原点として扱われた");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void rackReadsLocationChangesInPlaceAndOnLoad(GameTestHelper h) {
        var rack = rack(h);
        var level = h.getLevel();
        var out = new ArrayList<RecipeRackBlockEntity.Entry>();
        rack.entries(level, out);
        h.assertTrue(out.size() == 48 && out.getFirst().location().equals(rack.getBlockPos()), "記録した棚の内容が違う");
        var saved = rack.saveWithoutMetadata(level.registryAccess());
        var card = rack.items().getStackInSlot(0);
        var other = rack.getBlockPos().south();
        WorkLocationCardItem.record(card, level, other, Blocks.FURNACE);
        out.clear();
        rack.entries(level, out);
        h.assertTrue(out.get(7).location().equals(other) && out.get(7).block() == Blocks.FURNACE, "作業位置の再記録が反映されない");
        CustomData.update(DataComponents.CUSTOM_DATA, card, t -> t.getCompoundOrEmpty("work_location").putString("dim", "minecraft:the_end"));
        out.clear();
        rack.entries(level, out);
        h.assertTrue(out.size() == 40 && out.getFirst().location().equals(rack.getBlockPos().east()), "次元の変更で隣の行がずれた");
        WorkLocationCardItem.clear(card);
        out.clear();
        rack.entries(level, out);
        h.assertTrue(out.size() == 40, "空のカードに古い作業位置が残った");
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(rack, saved, level.registryAccess());
        out.clear();
        rack.entries(level, out);
        h.assertTrue(out.size() == 48 && out.getFirst().location().equals(rack.getBlockPos())
                && out.getFirst().block() == Blocks.CRAFTING_TABLE, "再読み込み前の作業位置が残った");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fullRackKeepsRowsAndRecipeOrder(GameTestHelper h) {
        var rack = rack(h);
        var level = h.getLevel();
        var out = new ArrayList<RecipeRackBlockEntity.Entry>();
        rack.entries(level, out);
        for (int i = 0; i < 48; i++) {
            h.assertTrue(out.get(i).location().equals(rack.getBlockPos().east(i / 8)), "棚の行順が違う");
        }
        if (Boolean.getBoolean("singulo.testBenchmarks")) {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            for (int round = -3; round < 5; round++) {
                long before = threads.getCurrentThreadAllocatedBytes();
                long start = System.nanoTime();
                for (int i = 0; i < 1024; i++) {
                    out.clear();
                    rack.entries(level, out);
                    if (out.size() != 48) h.fail("計測中に棚の一覧が変化した");
                }
                long nanos = System.nanoTime() - start;
                long bytes = threads.getCurrentThreadAllocatedBytes() - before;
                if (round >= 0) LogUtils.getLogger().info("SINGULO_BENCH full_rack 48 x 1024, {} us, {} bytes", nanos / 1000, bytes);
            }
        }
        h.succeed();
    }
}
