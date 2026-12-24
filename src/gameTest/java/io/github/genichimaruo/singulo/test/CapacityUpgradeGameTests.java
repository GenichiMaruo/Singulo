package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.energy.PowerCurve;
import io.github.genichimaruo.singulo.machine.*;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class CapacityUpgradeGameTests {
    private static MachineBlockEntity machine(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), SinguloBlocks.MACHINES.get(MachineType.PRECISION_ASSEMBLER).get());
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h,new BlockPos(1, 1, 1));
    }

    @GameTest(template = "empty", batch = "capacity_upgrade")
    public static void capacityTiersNeverChargeIdleBaseBeyondOriginalBuffer(GameTestHelper h) {
        var machine = machine(h);
        h.assertTrue(machine.energy().getMaxEnergyStored() == 100_000, "Base assembler buffer not restored");
        h.assertTrue(machine.energy().receiveEnergy(40_000_000, false) == 100_000,
                "Idle base assembler drained power into an enlarged buffer");
        for (int tier = 1; tier <= 3; tier++) {
            machine.items().setStackInSlot(machine.type().capacitySlot(), CapacityUpgrades.item(tier));
            machine.energy().setEnergy(0);
            int expected = CapacityUpgrades.capacity(tier);
            h.assertTrue(machine.energy().getMaxEnergyStored() == expected, "Wrong capacity for tier " + tier);
            int accepted = machine.energy().receiveEnergy(Integer.MAX_VALUE, true);
            h.assertTrue(accepted == Math.min(expected, 4_000_000) && machine.energy().getEnergyStored() == 0,
                    "Upgrade changed input throughput or simulation charged buffer");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "capacity_upgrade")
    public static void capacityRemovalAndDowngradePreserveSurplusWithoutNegativeReception(GameTestHelper h) {
        var machine = machine(h);
        int slot = machine.type().capacitySlot();
        machine.items().setStackInSlot(slot, CapacityUpgrades.item(3));
        machine.energy().setEnergy(20_000_000);
        machine.items().setStackInSlot(slot, CapacityUpgrades.item(1));
        h.assertTrue(machine.energy().getEnergyStored() == 20_000_000
                && machine.energy().receiveEnergy(Integer.MAX_VALUE, false) == 0, "Downgrade lost energy or accepted surplus");
        machine.items().setStackInSlot(slot, ItemStack.EMPTY);
        var tag = machine.saveWithoutMetadata(h.getLevel().registryAccess());
        var restored = new MachineBlockEntity(machine.getBlockPos(), machine.getBlockState());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(restored,tag, h.getLevel().registryAccess());
        h.assertTrue(restored.energy().getEnergyStored() == 20_000_000 && restored.energy().getMaxEnergyStored() == 100_000
                && restored.energy().receiveEnergy(Integer.MAX_VALUE, true) == 0, "Reload lost surplus or bypassed capacity");
        h.assertTrue(restored.energy().consume(19_950_000) && restored.energy().receiveEnergy(100_000, false) == 50_000
                && restored.energy().getEnergyStored() == 100_000, "Reception did not resume at base capacity");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "capacity_upgrade")
    public static void capacitySlotShiftClickCoexistsWithOverclockAndPreservesLegacyIndices(GameTestHelper h) {
        var machine = machine(h);
        var player = TestScope.player(h);
        var menu = new MachineMenu(1, player.getInventory(), machine);
        int inventory = menu.playerSlotStart();
        var overclock = new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("overclock_chip")));
        machine.items().setStackInSlot(machine.type().upgradeSlot(), overclock.copy());
        menu.getSlot(inventory).set(CapacityUpgrades.item(2).copyWithCount(3));
        menu.quickMoveStack(player, inventory);
        h.assertTrue(CapacityUpgrades.tier(machine.items().getStackInSlot(machine.type().capacitySlot())) == 2
                && machine.items().getStackInSlot(machine.type().capacitySlot()).getCount() == 1
                && menu.getSlot(inventory).getItem().getCount() == 2 && machine.hasOverclock(), "Shift-click moved wrong slot or multiple upgrades");
        var tag = machine.saveWithoutMetadata(h.getLevel().registryAccess());
        var restored = new MachineBlockEntity(machine.getBlockPos(), machine.getBlockState());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(restored,tag, h.getLevel().registryAccess());
        h.assertTrue(restored.hasOverclock() && restored.energy().getMaxEnergyStored() == 4_000_000
                && CapacityUpgrades.tier(restored.items().getStackInSlot(restored.type().capacitySlot())) == 2,
                "Reload changed separate upgrade slots");
        // Six bulk inputs, output, catalyst and speed upgrade in a save from before capacity upgrades.
        var old = new net.neoforged.neoforge.items.ItemStackHandler(9);
        old.setStackInSlot(8, overclock.copy());
        old.setStackInSlot(7, new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("muon_catalyst"))));
        old.setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 7));
        tag.put("items", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(old,h.getLevel().registryAccess()));
        tag.putIntArray("slot_layout", new int[]{6, 1});
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(restored,tag, h.getLevel().registryAccess());
        restored.recoverLegacyAssemblyInputs(player);
        h.assertTrue(restored.hasOverclock() && player.getInventory().countItem(Items.IRON_INGOT) == 7
                && restored.items().getStackInSlot(machine.type().outputSlot()).isEmpty()
                && restored.items().getStackInSlot(restored.type().catalystSlot()).getCount() == 1
                && restored.items().getStackInSlot(restored.type().capacitySlot()).isEmpty(), "Old inventory migration shifted or duplicated slots");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "capacity_upgrade")
    public static void capacityUpgradeRecipesRequireExactlyThePreviousTier(GameTestHelper h) {
        for (int tier = 2; tier <= 3; tier++) {
            int wantedTier = tier;
            var holder = RecipeSelection.selectable(h.getLevel(), MachineType.PRECISION_ASSEMBLER).stream()
                    .filter(r -> r.value().result().is(CapacityUpgrades.item(wantedTier).getItem())).findFirst().orElseThrow();
            int previous = tier - 1;
            h.assertTrue(holder.value().ingredients().stream().anyMatch(i -> i.count() == 1
                    && i.ingredient().test(CapacityUpgrades.item(previous))), "Upgrade skips or omits previous tier");
            h.assertTrue(holder.value().energy() <= MachineType.PRECISION_ASSEMBLER.energyCapacity(),
                    "Capacity upgrade cannot be crafted before it is installed");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "capacity_upgrade")
    public static void capacityInsufficientStopsMk3WithoutConsumingMaterialsOrEnergy(GameTestHelper h) {
        var machine = machine(h);
        int index = RecipeSelection.indexOf(h.getLevel(), machine.type(), Singulo.id("precision_assembler/neutrino_scanner_module_3"));
        var recipe = RecipeSelection.byIndex(h.getLevel(), machine.type(), index).value();
        for (int i = 0; i < machine.assemblyGrid().getSlots(); i++) {
            var input = recipe.assemblyInput(i);
            if (input != null) machine.assemblyGrid().setStackInSlot(i, input.ingredient().items().findFirst().map(ItemStack::new).orElseThrow().copyWithCount(1));
        }
        machine.energy().receiveEnergy(Integer.MAX_VALUE, false);
        MachineBlockEntity.serverTick(h.getLevel(), machine.getBlockPos(), machine.getBlockState(), machine);
        h.assertTrue(machine.status() == MachineBlockEntity.Status.NO_POWER && machine.energy().getEnergyStored() == 100_000
                && machine.items().getStackInSlot(machine.type().outputSlot()).isEmpty(), "Undersized buffer bypassed recipe energy demand: status="+machine.status()+", energy="+machine.energy().getEnergyStored()+", capacity="+machine.energy().getMaxEnergyStored()+", selected="+machine.selectedRecipe()+", recipeEnergy="+recipe.energy()+", speed="+TimeFields.speed(h.getLevel(),machine.getBlockPos()));
        for (int i = 0; i < machine.assemblyGrid().getSlots(); i++) {
            var input = recipe.assemblyInput(i);
            ItemStack placed = machine.assemblyGrid().getStackInSlot(i);
            h.assertTrue(input == null ? placed.isEmpty() : placed.getCount() == 1 && input.ingredient().test(placed),
                    "Insufficient capacity consumed or displaced a material at " + i);
        }
        h.succeed();
    }

    private static void prepareSeed(MachineBlockEntity machine, MachineRecipe recipe) {
        var type = machine.type();
        for (int i = 0; i < recipe.ingredients().size(); i++) {
            var in = recipe.ingredients().get(i);
            machine.items().setStackInSlot(type.recipeSlot(i), in.ingredient().items().findFirst().map(ItemStack::new).orElseThrow().copyWithCount(in.count()));
        }
        machine.items().setStackInSlot(type.outputSlot(), ItemStack.EMPTY);
    }

    private static void pay(GameTestHelper h, MachineBlockEntity machine, int amount) {
        machine.energy().setEnergy(amount);
        MachineBlockEntity.serverTick(h.getLevel(), machine.getBlockPos(), machine.getBlockState(), machine);
        h.assertTrue(machine.energy().getEnergyStored() == 0, "Expected the entire payment to be used");
    }

    /** 1回分の電力をちょうど払えば、どう分けて払っても（途中で読み込み直しても）完成し、1 FE でも足りなければ完成しない。 */
    @GameTest(template = "empty", batch = "capacity_upgrade")
    public static void exactRecipeEnergyFinishesHoweverItIsSplit(GameTestHelper h) {
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.SINGULARITY_ENCAPSULATOR).get());
        MachineBlockEntity machine = h.getBlockEntity(pos, MachineBlockEntity.class);
        var type = machine.type();
        var recipe = RecipeSelection.byIndex(h.getLevel(), type,
                RecipeSelection.indexOf(h.getLevel(), type, Singulo.id("singularity_encapsulator/singularity_seed"))).value();
        long total = (long) recipe.energy() * recipe.time();
        var registries = h.getLevel().registryAccess();
        for (int share : new int[]{recipe.energy() - 1, recipe.energy() * 7 / 9}) {
            prepareSeed(machine, recipe);
            long left = total - 1;
            for (int tick = 0; left > 0; tick++) {
                int amount = (int) Math.min(left, share);
                pay(h, machine, amount);
                left -= amount;
                if (tick % 1000 == 999) io.github.genichimaruo.singulo.test.harness.TestNbt.load(machine, machine.saveWithoutMetadata(registries), registries);
            }
            h.assertTrue(machine.items().getStackInSlot(type.outputSlot()).isEmpty(), "Finished 1 FE early when paying " + share);
            pay(h, machine, 1);
            h.assertTrue(ItemStack.matches(machine.items().getStackInSlot(type.outputSlot()), recipe.result()),
                    "Paid the whole recipe but did not finish when paying " + share);
        }

        // 最後の1 tickのうち800 FEを支払って停電。チップ装着中に保存しても、外した後は残りの999,200 FEで完成する。
        prepareSeed(machine, recipe);
        for (int tick = 1; tick < recipe.time(); tick++) pay(h, machine, recipe.energy());
        pay(h, machine, 800);
        machine.items().setStackInSlot(type.upgradeSlot(), new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("overclock_chip"))));
        pay(h, machine, 0);
        h.assertTrue(machine.syncData().getInt(MachineBlockEntity.D_MAX_PROGRESS) == recipe.time() / 3,
                "The unpowered chip did not change the recipe duration");
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(machine, machine.saveWithoutMetadata(registries), registries);
        machine.items().setStackInSlot(type.upgradeSlot(), ItemStack.EMPTY);
        pay(h, machine, recipe.energy() - 800);
        h.assertTrue(ItemStack.matches(machine.items().getStackInSlot(type.outputSlot()), recipe.result()),
                "Changing speed without power lost paid energy across reload");

        // 1 tick に何回分も払ったときも、供給率の表示は 100% まで
        h.assertTrue(PowerCurve.supply(recipe.energy() * 8, recipe.energy()) == 1 && PowerCurve.supply(recipe.energy() / 2, recipe.energy()) == 0.5,
                "Supply rate is not a share of the rated power");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "capacity_upgrade")
    public static void capacityUpgradeDoesNotReduceLargeMachinesOrAcceptWrongItems(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), SinguloBlocks.MACHINES.get(MachineType.SINGULARITY_ENCAPSULATOR).get());
        MachineBlockEntity machine = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h,new BlockPos(1, 1, 1));
        machine.items().setStackInSlot(machine.type().capacitySlot(), CapacityUpgrades.item(1));
        h.assertTrue(machine.energy().getMaxEnergyStored() == machine.type().energyCapacity(), "Low-tier upgrade shrank a larger base buffer");
        h.assertTrue(!machine.items().insertItem(machine.type().capacitySlot(), new ItemStack(Items.DIRT), true).isEmpty()
                && machine.items().getSlotLimit(machine.type().capacitySlot()) == 1,
                "Dedicated slot accepted ordinary items or multiple modules");
        h.succeed();
    }
}
