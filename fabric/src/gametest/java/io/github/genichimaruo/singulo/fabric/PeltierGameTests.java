package io.github.genichimaruo.singulo.fabric;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class PeltierGameTests implements FabricGameTest {
    private static final BlockPos COOLER = new BlockPos(3, 2, 3);
    private static final BlockPos RESTART = new BlockPos(32, -57, 58);
    private static final long BUCKET = FluidConstants.BUCKET;
    private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);

    @GameTest(template = EMPTY_STRUCTURE)
    public void peltierKeepsOriginalRecipeAndRejectsOtherFluids(GameTestHelper helper) {
        var level = helper.getLevel();
        var glass = new ItemStack(Items.GLASS);
        var copper = new ItemStack(Items.COPPER_INGOT);
        var thermocouple = modItem("thermocouple_module");
        var input = CraftingInput.of(3, 3, List.of(glass, new ItemStack(Items.BUCKET), glass,
                thermocouple, modItem("basic_frame"), thermocouple, copper, modItem("basic_circuit"), copper));
        var result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        helper.assertTrue(result.id().equals(SinguloFabric.id("crafting/peltier_cooler"))
                && result.value().assemble(input, level.registryAccess()).is(SinguloFabric.PELTIER_COOLER.asItem()),
                "Peltier crafting must accept the original glass and copper tags");
        var id = SinguloFabric.id("peltier_cooler/ice_from_peltier");
        var recipe = (ProcessingMachineRecipe) level.getRecipeManager().byKey(id).orElseThrow().value();
        helper.assertTrue(recipe.time() == 200 && recipe.energy() == 60 && recipe.fluidIngredients().size() == 1 && recipe.fluidIngredients().getFirst().droplets() == BUCKET,
                "Peltier requirements changed in the port");
        helper.assertTrue(!recipe.matches(new ProcessingMachineRecipe.Input(List.of(), BUCKET - 1), level)
                && recipe.matches(new ProcessingMachineRecipe.Input(List.of(), BUCKET), level),
                "The recipe must require exactly one bucket in Fabric units");
        var codec = SinguloFabric.MACHINE_SERIALIZER.codec().codec();
        var ops = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        for (String invalid : List.of("[]", "[{\"fluid\":\"minecraft:lava\",\"amount\":1000}]",
                "[{\"fluid\":\"minecraft:water\",\"amount\":8001}]",
                "[{\"fluid\":\"minecraft:water\",\"amount\":1000,\"consume\":false}]")) {
            var json = JsonParser.parseString("""
                    {"type":"singulo:machine","station":"peltier_cooler","time":200,"energy":60,
                     "ingredients":[],"result":{"id":"minecraft:ice"},"fluid_ingredients":%s}
                    """.formatted(invalid));
            helper.assertTrue(codec.parse(ops, json).error().isPresent(), "Unsupported fluid recipe decoded: " + invalid);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void peltierTankRollsBackRejectsLavaAndAcceptsBuckets(GameTestHelper helper) {
        var machine = place(helper);
        var level = helper.getLevel();
        var pos = helper.absolutePos(COOLER);
        var tank = FluidStorage.SIDED.find(level, pos, Direction.UP);
        helper.assertTrue(tank != null && !tank.supportsExtraction(), "Peltier tank should be sided and input-only");
        helper.setBlock(COOLER.east(), SinguloFabric.KILN);
        var kilnTank = FluidStorage.SIDED.find(level, pos.east(), Direction.UP);
        helper.assertTrue(kilnTank != null && !kilnTank.supportsExtraction(), "Kiln must expose an input-only oxygen tank");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(kilnTank.insert(WATER, BUCKET, tx) == 0
                    && kilnTank.insert(FluidVariant.of(SinguloFabric.OXYGEN), BUCKET, tx) == BUCKET,
                    "Kiln tank must accept only oxygen, not water");
        }
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(tank.insert(FluidVariant.of(Fluids.LAVA), BUCKET, tx) == 0, "Cooler must not accept lava");
            helper.assertTrue(tank.insert(WATER, 9 * BUCKET, tx) == 8 * BUCKET, "Cooler must cap at eight buckets");
            try (Transaction nested = tx.openNested()) {
                helper.assertTrue(tank.extract(WATER, BUCKET, nested) == 0
                        && tank.iterator().next().extract(WATER, BUCKET, nested) == 0, "An input-only view allowed extraction");
                nested.commit();
            }
        }
        helper.assertTrue(machine.waterInput().getAmount() == 0, "An aborted fill leaked stored fluid");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var block = (ProcessingMachineBlock) level.getBlockState(pos).getBlock();
        block.useItemOn(player.getMainHandItem(), level.getBlockState(pos), level, pos, player, InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(player.getMainHandItem().is(Items.BUCKET) && machine.waterInput().getAmount() == BUCKET,
                "A real bucket must leave an empty bucket and put exactly one bucket in the tank");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(tank.insert(WATER, 7 * BUCKET, tx) == 7 * BUCKET, "Failed to fill the remaining seven buckets");
            tx.commit();
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        block.useItemOn(player.getMainHandItem(), level.getBlockState(pos), level, pos, player, InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(player.getMainHandItem().is(Items.WATER_BUCKET) && machine.waterInput().getAmount() == 8 * BUCKET,
                "A full tank must not consume a held bucket");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 320)
    public void cablePoweredPeltierFreezesOneBucket(GameTestHelper helper) {
        var machine = place(helper);
        var pos = helper.absolutePos(COOLER);
        power(machine, 60);
        step(helper, pos, machine, 1);
        helper.assertTrue(machine.energy().getAmount() == 60 && machine.inventory().isEmpty() && machine.progress() == 0,
                "Without water the cooler must not spend power");
        fill(machine, BUCKET + 1);
        machine.inventory().setItem(0, new ItemStack(Items.STONE));
        step(helper, pos, machine, 1);
        helper.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL
                && machine.energy().getAmount() == 60 && machine.waterInput().getAmount() == BUCKET + 1,
                "A wrong item blocking the output must not consume water or energy");
        machine.inventory().removeItemNoUpdate(0);
        machine.inventory().setChanged();

        var gen = COOLER.west(3);
        helper.setBlock(gen, SinguloFabric.GENERATOR);
        helper.setBlock(gen.north(), Blocks.MAGMA_BLOCK);
        helper.setBlock(gen.south(), Blocks.BLUE_ICE);
        helper.setBlock(COOLER.west(), SinguloFabric.COPPER_WIRE);
        helper.setBlock(COOLER.west(2), SinguloFabric.COPPER_WIRE);
        helper.succeedWhen(() -> {
            var output = machine.inventory().getItem(0);
            helper.assertTrue(output.is(Items.ICE) && output.getCount() == 1
                    && machine.waterInput().getAmount() == 1 && machine.progress() == 0,
                    "The thermoelectric generator must power an exact one-bucket ice cycle through cables");
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void peltierMenuAndRestartPreserveExactWater(GameTestHelper helper) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = helper.getLevel();
        var pos = phase.equals("standard") ? helper.absolutePos(COOLER) : RESTART;
        level.getChunkAt(pos);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, SinguloFabric.PELTIER_COOLER.defaultBlockState()
                    .setValue(ProcessingMachineBlock.FACING, Direction.WEST));
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            fill(machine, BUCKET + 1);
            machine.inventory().setItem(0, new ItemStack(Items.ICE, 3));
            power(machine, 600);
            step(helper, pos, machine, 10);
            helper.assertTrue(machine.progress() == 10 && machine.energy().getAmount() == 0
                    && machine.waterInput().getAmount() == BUCKET + 1, "Water spent before processing finished");

            var player = helper.makeMockPlayer(GameType.SURVIVAL);
            var server = (ProcessingMachineMenu) machine.createMenu(2, player.getInventory(), player);
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                ProcessingMachineMenu.Opening.STREAM_CODEC.encode(buffer, machine.getScreenOpeningData(null));
                var client = ProcessingMachineMenu.client(2, player.getInventory(), ProcessingMachineMenu.Opening.STREAM_CODEC.decode(buffer));
                helper.assertTrue(server.hasWaterTank() && client.hasWaterTank() && server.slots.size() == 38
                        && client.slots.size() == 38 && client.outputSlot() == 0
                        && !client.getSlot(0).mayPlace(new ItemStack(Items.STONE))
                        && server.value(ProcessingMachineMenu.WATER_MB) == 1_000 && client.waterCapacityMb() == 8_000,
                        "Peltier menu must synchronize water and have only one machine item slot");
            } finally {
                buffer.release();
            }
        } else {
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            helper.assertTrue(machine != null && machine.progress() == 10 && machine.energy().getAmount() == 0
                    && machine.waterInput().getAmount() == BUCKET + 1 && machine.inventory().getItem(0).getCount() == 3
                    && level.getBlockState(pos).getValue(ProcessingMachineBlock.FACING) == Direction.WEST,
                    "Reopening did not preserve water, progress, orientation and output");
            helper.runAfterDelay(1, () -> resume(helper, pos, machine, 190));
            return;
        }
        helper.succeed();
    }

    private static void resume(GameTestHelper helper, BlockPos pos, ProcessingMachine machine, int ticksLeft) {
        int batch = Math.min(ticksLeft, 30);
        power(machine, batch * 60);
        step(helper, pos, machine, batch);
        if (batch == ticksLeft) {
            helper.assertTrue(machine.waterInput().getAmount() == 1 && machine.inventory().getItem(0).is(Items.ICE)
                    && machine.inventory().getItem(0).getCount() == 4 && machine.energy().getAmount() == 0
                    && machine.progress() == 0, "Resumed ice took more than the remaining 11,400 FE or one bucket");
            helper.succeed();
        } else {
            helper.runAfterDelay(1, () -> resume(helper, pos, machine, ticksLeft - batch));
        }
    }

    private static ItemStack modItem(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(name)));
    }

    private static ProcessingMachine place(GameTestHelper helper) {
        helper.setBlock(COOLER, SinguloFabric.PELTIER_COOLER);
        return (ProcessingMachine) helper.getLevel().getBlockEntity(helper.absolutePos(COOLER));
    }

    private static void power(ProcessingMachine machine, long n) {
        try (Transaction tx = Transaction.openOuter()) {
            if (machine.energy().insert(n, tx) != n) throw new IllegalStateException("Cannot supply exact power");
            tx.commit();
        }
    }

    private static void fill(ProcessingMachine machine, long n) {
        try (Transaction tx = Transaction.openOuter()) {
            if (machine.waterInput().insert(WATER, n, tx) != n) throw new IllegalStateException("Cannot supply exact water");
            tx.commit();
        }
    }

    private static void step(GameTestHelper helper, BlockPos pos, ProcessingMachine machine, int n) {
        var level = helper.getLevel();
        for (int i = 0; i < n; i++) ProcessingMachine.tick(level, pos, level.getBlockState(pos), machine);
    }
}
