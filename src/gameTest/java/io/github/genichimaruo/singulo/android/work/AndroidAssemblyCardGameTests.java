package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidAssemblyCardGameTests {
    private static final BlockPos CONSOLE = new BlockPos(1, 1, 1), RACK = new BlockPos(3, 1, 1), TABLE = new BlockPos(1, 1, 3),
            ASSEMBLER = new BlockPos(3, 1, 3);

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id(id)));
    }

    private static MachineRecipe recipe(GameTestHelper h, String result) {
        return MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.PRECISION_ASSEMBLER).stream().map(r -> r.value())
                .filter(r -> r.result().is(item(result).getItem())).findFirst().orElseThrow();
    }

    private static WorkConsoleBlockEntity console(GameTestHelper h) {
        h.setBlock(CONSOLE, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity c = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, CONSOLE);
        c.encoder().setItem(WorkConsoleBlockEntity.CARD, item("recipe_card"));
        return c;
    }

    private static ItemStack location(GameTestHelper h, BlockPos at, Block block) {
        var card = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
        WorkLocationCardItem.record(card, h.getLevel(), h.absolutePos(at), block);
        return card;
    }

    private static ItemStack oldCard(GameTestHelper h, ItemStack output, ItemStack... parts) {
        var grid = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        for (int i = 0; i < parts.length; i++) grid.set(i, parts[i]);
        var card = item("recipe_card");
        new RecipeData(grid, output).write(card, h.getLevel().registryAccess());
        return card;
    }

    private static RecipeRackBlockEntity rack(GameTestHelper h, WorkConsoleBlockEntity console, net.minecraft.server.level.ServerPlayer player) {
        h.setBlock(RACK, SinguloBlocks.ANDROID_RECIPE_RACK.get());
        h.setBlock(TABLE, Blocks.CRAFTING_TABLE);
        RecipeRackBlockEntity rack = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, RACK);
        rack.useItem(player, location(h, CONSOLE, console.getBlockState().getBlock()), InteractionHand.MAIN_HAND);
        rack.items().setStackInSlot(0, location(h, TABLE, Blocks.CRAFTING_TABLE));
        return rack;
    }

    private static Player player(GameTestHelper h) {
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(h.absolutePos(CONSOLE).getCenter());
        return player;
    }

    @GameTest(template = "empty")
    public static void boardPatternRecordsAnAssemblerCard(GameTestHelper h) {
        var console = console(h);
        var player = player(h);
        var menu = (WorkConsoleMenu) console.createMenu(1, player.getInventory(), player);
        for (int id : new int[] {WorkConsoleBlockEntity.MODE_ASSEMBLY, WorkConsoleBlockEntity.MODE_PROCESSING,
                WorkConsoleBlockEntity.MODE_PROCEDURE, WorkConsoleBlockEntity.MODE_CRAFTING, WorkConsoleBlockEntity.MODE_ASSEMBLY}) {
            menu.clickMenuButton(player, WorkConsoleMenu.BUTTON_MODE);
            h.assertTrue(menu.mode() == id, "Mode button went to " + menu.mode() + " instead of " + id);
        }
        // 触媒を使うレシピを、手で1マスずつ置く
        var recipe = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.PRECISION_ASSEMBLER).stream().map(r -> r.value())
                .filter(r -> r.hasAssemblyShape() && r.ingredients().stream().anyMatch(r::assemblyCatalyst)).findFirst().orElseThrow();
        var cells = AssemblyCards.board(recipe, List.of());
        for (int i = 0; i < cells.size(); i++) {
            if (cells.get(i).isEmpty()) continue;
            h.assertTrue(console.encoder().getItem(WorkConsoleBlockEntity.RESULT).isEmpty(), "Showed a product for an unfinished board");
            var held = cells.get(i).copyWithCount(cells.get(i).getMaxStackSize());
            menu.setCarried(held.copy());
            menu.clicked(WorkConsoleMenu.SLOT_BOARD + i, 0, ContainerInput.PICKUP, player);
            h.assertTrue(ItemStack.matches(held, menu.getCarried()) && console.board().getItem(i).getCount() == 1,
                    "Placing a pattern used up the held item");
        }
        h.assertTrue(ItemStack.matches(console.encoder().getItem(WorkConsoleBlockEntity.RESULT), recipe.result()), "The board did not find its recipe");
        menu.setCarried(new ItemStack(Items.DIRT));
        menu.clicked(WorkConsoleMenu.SLOT_RESULT, 0, ContainerInput.PICKUP, player);
        h.assertTrue(ItemStack.matches(console.encoder().getItem(WorkConsoleBlockEntity.RESULT), recipe.result()), "Replaced the computed product");
        menu.setCarried(ItemStack.EMPTY);
        for (int slot : new int[] {WorkConsoleMenu.SLOT_BOARD, WorkConsoleMenu.SLOT_BOARD_CATALYST}) {
            menu.quickMoveStack(player, slot);
        }
        h.assertTrue(player.getInventory().isEmpty(), "A pattern became a real item");
        h.assertTrue(menu.clickMenuButton(player, WorkConsoleMenu.BUTTON_ENCODE), "Record button was refused");
        var card = RecipeData.read(console.encoder().getItem(WorkConsoleBlockEntity.CARD), h.getLevel().registryAccess());
        h.assertTrue(card != null && card.processing() && card.tools().size() == 1 && AndroidAssembly.find(h.getLevel(), card) != null,
                "The board did not record an assembler card");

        var saved = console.saveWithoutMetadata(h.getLevel().registryAccess());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(console, saved, h.getLevel().registryAccess());
        for (int i = 0; i < cells.size(); i++) {
            h.assertTrue(ItemStack.matches(cells.get(i), console.board().getItem(i)), "The board changed after a reload");
        }
        menu.clickMenuButton(player, WorkConsoleMenu.BUTTON_CLEAR);
        h.assertTrue(console.board().isEmpty() && console.encoder().getItem(WorkConsoleBlockEntity.RESULT).isEmpty()
                && console.mode() == WorkConsoleBlockEntity.MODE_ASSEMBLY, "Clear left part of the board");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void savedProcessingPatternMovesToTheBoard(GameTestHelper h) {
        var console = console(h);
        var player = player(h);
        var registries = h.getLevel().registryAccess();
        var recipe = recipe(h, "smes_module");
        console.setMachineProcess(recipe, List.of());
        h.assertTrue(console.encode(), "Cannot record the module");
        var card = RecipeData.read(console.encoder().getItem(WorkConsoleBlockEntity.CARD), registries);
        // 盤のない版は、同じ材料を加工モードの9欄に持っていた
        console.setProcess(card.grid(), List.of(card.output()));
        var old = console.saveWithoutMetadata(registries);
        old.remove("assembly_board");
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(console, old, registries);
        h.assertTrue(!console.saveWithoutMetadata(registries).contains("assembly_board"), "An unopened old console forgot to move its pattern");
        console.createMenu(1, player.getInventory(), player);
        h.assertTrue(console.mode() == WorkConsoleBlockEntity.MODE_ASSEMBLY
                && ItemStack.matches(console.encoder().getItem(WorkConsoleBlockEntity.RESULT), card.output()), "The old pattern stayed in processing mode");
        // かまどの見本は加工モードのまま
        console.setProcess(List.of(new ItemStack(Items.RAW_IRON)), List.of(new ItemStack(Items.IRON_INGOT)));
        old = console.saveWithoutMetadata(registries);
        old.remove("assembly_board");
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(console, old, registries);
        console.createMenu(2, player.getInventory(), player);
        h.assertTrue(console.mode() == WorkConsoleBlockEntity.MODE_PROCESSING && console.encoder().getItem(0).is(Items.RAW_IRON),
                "A furnace pattern left processing mode");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void oldWorkbenchCardsFollowTheirRecipesToTheAssembler(GameTestHelper h) {
        var level = h.getLevel();
        var registries = level.registryAccess();
        var console = console(h);
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        console.setOwner(player.getUUID());
        var rack = rack(h, console, player);
        var planks = oldCard(h, new ItemStack(Items.OAK_PLANKS, 4), new ItemStack(Items.OAK_LOG));
        var foreign = oldCard(h, new ItemStack(Items.DIAMOND), new ItemStack(Items.DIRT));
        rack.items().setStackInSlot(1, oldCard(h, item("smes_module"), new ItemStack(Items.IRON_INGOT)));
        rack.items().setStackInSlot(2, planks.copy());
        rack.items().setStackInSlot(3, foreign.copy());
        // 0.30.0 の動体検知カメラ: 下の段がスカルクセンサーだった
        var redstone = new ItemStack(Items.REDSTONE);
        rack.items().setStackInSlot(4, oldCard(h, item("motion_camera"), ItemStack.EMPTY, item("security_camera"), ItemStack.EMPTY,
                redstone, item("basic_circuit"), redstone, ItemStack.EMPTY, new ItemStack(Items.SCULK_SENSOR)));

        var entries = console.recipes();
        var module = entries.get(0);
        h.assertTrue(entries.size() == 4 && module.recipe().processing() && AndroidAssembly.find(level, module.recipe()) != null,
                "The module card still expects a crafting table");
        var written = RecipeData.read(rack.items().getStackInSlot(1), registries);
        h.assertTrue(written != null && written.processing() && AndroidAssembly.find(level, written) != null, "The card itself was not updated");
        h.assertTrue(ItemStack.matches(planks, rack.items().getStackInSlot(2)) && ItemStack.matches(foreign, rack.items().getStackInSlot(3)),
                "Changed a card that is still valid or belongs to another mod");
        var camera = entries.get(3).recipe();
        h.assertTrue(!camera.processing() && camera.grid().get(7).is(Items.OBSERVER) && camera.grid().get(1).is(item("security_camera").getItem())
                && entries.get(3).location().equals(h.absolutePos(TABLE)), "The camera card kept its old material: " + camera.grid());

        // 精密組立台を記録した行ができたら、そこで作る
        h.assertTrue(module.location().equals(h.absolutePos(TABLE)), "Moved to an assembler nobody recorded");
        h.setBlock(CONSOLE.east(), Blocks.CHEST);
        net.minecraft.world.level.block.entity.ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, CONSOLE.east());
        int stock = 0;
        for (var in : module.recipe().inputs()) chest.setItem(stock++, in.item.copyWithCount((int) in.count));
        for (var tool : module.recipe().tools()) chest.setItem(stock++, module.recipe().grid().get(tool.slot()).copy());
        var worker = io.github.genichimaruo.singulo.registry.SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        worker.makeGuard(player.getUUID(), h.absolutePos(TABLE), io.github.genichimaruo.singulo.android.RuinAndroid.MODE_GUARD, 30);
        worker.inventory().setItem(io.github.genichimaruo.singulo.android.RuinAndroid.SLOT_BACKPACK, item("android_backpack_upgrade"));
        worker.setNoAi(true);
        worker.snapTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 2))));
        level.addFreshEntity(worker);
        var refused = console.start(player, item("smes_module"), 1, List.of(worker.getUUID()), null);
        h.assertTrue(refused != null && refused.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents why
                && why.getKey().equals("gui.singulo.work_console.error.not_assembler"), "Wrong reason without an assembler: " + refused);
        h.setBlock(ASSEMBLER, SinguloBlocks.MACHINES.get(MachineType.PRECISION_ASSEMBLER).get());
        rack.items().setStackInSlot(RecipeRackBlockEntity.COLS, location(h, ASSEMBLER, SinguloBlocks.MACHINES.get(MachineType.PRECISION_ASSEMBLER).get()));
        h.assertTrue(console.recipes().get(0).location().equals(h.absolutePos(ASSEMBLER))
                && console.recipes().get(1).location().equals(h.absolutePos(TABLE)), "The recorded assembler was not used");
        var error = console.start(player, item("smes_module"), 1, List.of(worker.getUUID()), null);
        h.assertTrue(error == null && console.orders().size() == 1, "The updated card could not be ordered: " + error);
        worker.discard();
        h.succeed();
    }

    /** 0.30.1 の素焼き前セラミック（火打石2個）: 記録した材料をそのまま使い、減った分の欄だけを空ける。 */
    @GameTest(template = "empty")
    public static void shapelessCardsDropTheMaterialNoLongerNeeded(GameTestHelper h) {
        var level = h.getLevel();
        var registries = level.registryAccess();
        var console = console(h);
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        console.setOwner(player.getUUID());
        var rack = rack(h, console, player);
        ItemStack flint = new ItemStack(Items.FLINT), clay = new ItemStack(Items.CLAY_BALL), bone = new ItemStack(Items.BONE_MEAL),
                sand = new ItemStack(Items.RED_SAND), product = item("unfired_ceramic").copyWithCount(2);
        var grid = List.of(flint, clay, sand, ItemStack.EMPTY, flint, bone, ItemStack.EMPTY, clay, ItemStack.EMPTY);
        var alts = new ArrayList<>(Collections.nCopies(9, ""));
        alts.set(2, "{\"tag\":\"c:sands\"}");
        alts.set(4, "{\"item\":\"minecraft:flint\"}");
        var old = item("recipe_card");
        RecipeData.crafting(grid, product, alts).write(old, registries);
        var wrongCount = oldCard(h, product.copyWithCount(3), flint, clay, sand, ItemStack.EMPTY, flint, bone, ItemStack.EMPTY, clay);
        var otherParts = oldCard(h, product, new ItemStack(Items.DIRT), clay, clay);
        // 同じ品目・個数でも、完成品に独自の名前が付くカードは書き換えない。
        var named = product.copy();
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Legacy"));
        var custom = item("recipe_card");
        RecipeData.crafting(grid, named, alts).write(custom, registries);
        rack.items().setStackInSlot(1, old);
        rack.items().setStackInSlot(2, wrongCount.copy());
        rack.items().setStackInSlot(3, otherParts.copy());
        rack.items().setStackInSlot(4, custom.copy());

        console.recipes();
        var now = RecipeData.read(rack.items().getStackInSlot(1), registries);
        var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, now.gridList());
        var made = level.recipeAccess().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, level)
                .map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
        h.assertTrue(ItemStack.matches(made, product) && ItemStack.matches(now.output(), product), "The ceramic card still needs two flints: " + now.grid());
        h.assertTrue(now.grid().get(0).is(Items.FLINT) && now.grid().get(4).isEmpty() && now.grid().get(2).is(Items.RED_SAND)
                && now.alts().get(2).equals(alts.get(2)) && now.alts().get(4).isEmpty(), "Moved or replaced a material: " + now.grid() + now.alts());
        h.assertTrue(ItemStack.matches(wrongCount, rack.items().getStackInSlot(2)) && ItemStack.matches(otherParts, rack.items().getStackInSlot(3)),
                "Changed a card that never belonged to this recipe");
        h.assertTrue(ItemStack.matches(custom, rack.items().getStackInSlot(4)), "Replaced a named output with an ordinary one");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void everyAssemblerProductUpdatesAnOldCard(GameTestHelper h) {
        var level = h.getLevel();
        int checked = 0;
        for (var holder : MachineBlockEntity.stationRecipes(level, MachineType.PRECISION_ASSEMBLER)) {
            var recipe = holder.value();
            if (!recipe.fitsAssemblyBoard() || recipe.result().isEmpty() || !holder.id().identifier().getNamespace().equals(Singulo.MODID)) continue;
            var old = RecipeData.read(oldCard(h, recipe.result().copy(), new ItemStack(Items.DIRT)), level.registryAccess());
            var now = AssemblyCards.refresh(level, old);
            h.assertTrue(now != old && ItemStack.isSameItem(now.output(), old.output()), "Left an old card for " + holder.id());
            h.assertTrue(now.processing() && AndroidAssembly.find(level, now) != null, "Unusable updated card for " + holder.id());
            h.assertTrue(AssemblyCards.refresh(level, now) == now, "Updated a current card again: " + holder.id());
            checked++;
        }
        h.assertTrue(checked > 100, "Only checked " + checked + " assembler recipes");
        h.succeed();
    }
}
