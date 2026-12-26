package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;

/** Test supplies raw stacks and FE; workshop parts must come from the running recipe manager. */
public final class FieldOrderParts {
    private static ItemStack part(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(name)));
    }

    public static ItemStack assemble(GameTestHelper h, boolean upgrade) {
        var pos = h.absolutePos(new BlockPos(10, 1, 10));
        var level = h.getLevel();
        var state = SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        String id = upgrade ? "android_mining_upgrade" : "android_work_console";
        var recipe = (ProcessingMachineRecipe) level.getRecipeManager().byKey(
                SinguloFabric.id("precision_assembler/" + id)).orElseThrow().value();
        int duration = upgrade ? 160 : 200;
        h.assertTrue(recipe.time() == duration && recipe.energy() == 100 && recipe.stage() == 2, "Assembly contract");
        var cells = String.join("", recipe.shape());
        for (int i = 0; i < 21; i++) {
            machine.inventory().setItem(i, switch (cells.charAt(ProcessingStation.assemblySquare(i))) {
                case 'A' -> upgrade ? new ItemStack(Items.DIAMOND_PICKAXE) : part("basic_frame");
                case 'B' -> part(upgrade ? "steel_plate" : "basic_circuit");
                case 'C' -> part(upgrade ? "superconducting_coil" : "ceramic_substrate");
                case 'D' -> part(upgrade ? "basic_circuit" : "superconducting_coil");
                case 'E' -> new ItemStack(Items.GLASS);
                case ' ' -> ItemStack.EMPTY;
                default -> throw new AssertionError("Unexpected board");
            });
        }
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(duration * 100L, tx) == duration * 100L, "Assembly budget");
            tx.commit();
        }
        for (int i = 1; i < duration; i++) ProcessingMachine.tick(level, pos, state, machine);
        h.assertTrue(machine.inventory().getItem(machine.outputSlot()).isEmpty() && machine.energy().getAmount() == 100,
                "Premature output");
        ProcessingMachine.tick(level, pos, state, machine);
        var result = machine.inventory().removeItem(machine.outputSlot(), 1);
        h.assertTrue(ItemStack.matches(result, part(id)) && machine.energy().getAmount() == 0
                && machine.inventory().getItem(machine.outputSlot()).isEmpty(), "Wrong assembly cost or result");
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        return result;
    }

    public static ItemStack craft(GameTestHelper h, String id) {
        String[] rows = switch (id) {
            case "android_delivery_port" -> new String[]{"PRP","PHP"," B "};
            case "android_recipe_rack" -> new String[]{"PGP","B B","PGP"};
            case "procedure_card" -> new String[]{"R ","KB","R "};
            case "work_location_card" -> new String[]{"R","K","B"};
            default -> throw new AssertionError(id);
        };
        List<ItemStack> stacks = String.join("", rows).chars().mapToObj(c -> switch (c) {
            case 'P' -> part("steel_plate");
            case 'R' -> new ItemStack(Items.REDSTONE);
            case 'H' -> new ItemStack(Items.HOPPER);
            case 'G' -> new ItemStack(Items.GLASS);
            case 'B' -> part("basic_circuit");
            case 'K' -> part("ceramic_substrate");
            default -> ItemStack.EMPTY;
        }).toList();
        var input = CraftingInput.of(rows[0].length(), rows.length, stacks);
        var recipe = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, h.getLevel()).orElseThrow();
        var result = recipe.value().assemble(input, h.getLevel().registryAccess());
        h.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/" + id)) && result.is(part(id).getItem())
                && result.getCount() == (id.endsWith("_card") ? 4 : 1), "Wrong recipe " + id);
        return result;
    }
}
