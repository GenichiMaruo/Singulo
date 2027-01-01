package io.github.genichimaruo.singulo.fabric;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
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
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class FluidCanisterGameTests implements FabricGameTest {
    private static final long MB = FluidCanister.CAPACITY / 1000;
    private static final BlockPos CENTER = new BlockPos(2, 2, 2), RESTART = new BlockPos(48, -57, 56);
    private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);
    private static final FluidVariant H2 = FluidVariant.of(SinguloFabric.HYDROGEN);
    private static final FluidVariant O2 = FluidVariant.of(SinguloFabric.OXYGEN);

    @GameTest(template = EMPTY_STRUCTURE)
    public void canisterCarriesBothGasesWithoutPipes(GameTestHelper h) {
        var level = h.getLevel();
        var p = h.absolutePos(CENTER);
        var q = p.east(2);
        h.setBlock(CENTER, SinguloFabric.ELECTROLYZER);
        h.setBlock(CENTER.east(2), SinguloFabric.FUEL_CELL);
        var source = (ProcessingMachine) level.getBlockEntity(p);
        var cell = (HydrogenFuelCell) level.getBlockEntity(q);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        h.assertTrue(level.getRecipeManager().byKey(SinguloFabric.id("crafting/fluid_canister")).isPresent()
                && SinguloFabric.FLUID_CANISTER.getDefaultMaxStackSize() == 16, "Original crafting recipe/stack size missing");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(source.fluidPort().insert(WATER, 200 * MB, tx) == 200 * MB
                    && source.energy().insert(1_600, tx) == 1_600, "Cannot power the test batch");
            tx.commit();
        }
        for (int i = 0; i < 20; i++) ProcessingMachine.tick(level, p, level.getBlockState(p), source);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SinguloFabric.FLUID_CANISTER, 2));
        for (int i = 1; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        h.assertTrue(source.saveWithoutMetadata(level.registryAccess()).getLong("hydrogen_droplets") == 200 * MB,
                "Electrolyzer did not retain hydrogen before the click");
        var blocked = click(player, level, p);
        h.assertTrue(blocked == InteractionResult.PASS && player.getMainHandItem().getCount() == 2,
                "No room must leave the hand unchanged: " + blocked + " / " + player.getMainHandItem());
        h.assertTrue(source.saveWithoutMetadata(level.registryAccess()).getLong("hydrogen_droplets") == 200 * MB,
                "An inventory rejection must leave the tank unchanged");
        player.getInventory().setItem(5, ItemStack.EMPTY);
        h.assertTrue(click(player, level, p).consumesAction() && player.getMainHandItem().getCount() == 1
                && FluidCanister.contents(player.getMainHandItem()).amount() == 0, "Stack must fill only one canister");
        var filled = player.getInventory().getItem(5);
        h.assertTrue(FluidCanister.contents(filled).equals(new FluidCanister.Contents(H2, 200 * MB)),
                "Expected filled canister in the available slot");
        h.assertTrue(click(player, level, p).consumesAction()
                && FluidCanister.contents(player.getMainHandItem()).equals(new FluidCanister.Contents(O2, 100 * MB)),
                "Second click must collect oxygen, not mix gas variants");
        h.assertTrue(click(player, level, q).consumesAction()
                && FluidCanister.contents(player.getMainHandItem()).amount() == 0, "Oxygen was not delivered");
        player.getInventory().setItem(5, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.MAIN_HAND, filled);
        h.assertTrue(click(player, level, q).consumesAction()
                && FluidCanister.contents(player.getMainHandItem()).amount() == 0, "Hydrogen was not delivered");
        for (int i = 0; i < 4; i++) HydrogenFuelCell.tick(level, q, level.getBlockState(q), cell);
        h.assertTrue(cell.energy().getAmount() == 960, "Canister transfer must preserve the same 60% recovery as piping");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void canisterRetainsExactContentsOnDiskAndOverNetwork(GameTestHelper h) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var p = phase.equals("standard") ? h.absolutePos(CENTER) : RESTART;
        var q = p.east();
        level.getChunkAt(p);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var data = new FluidCanister.Contents(WATER, FluidCanister.CAPACITY - 1);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(p, Blocks.CHEST.defaultBlockState());
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SinguloFabric.FLUID_CANISTER));
            var port = ContainerItemContext.ofPlayerHand(player, InteractionHand.MAIN_HAND).find(FluidStorage.ITEM);
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(WATER, data.amount(), tx) == data.amount(), "Item transfer port missing");
            }
            h.assertTrue(FluidCanister.contents(player.getMainHandItem()).amount() == 0, "Aborted item insert mutated the hand");
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(WATER, data.amount(), tx) == data.amount(), "Water canister would not fill");
                tx.commit();
            }
            ((ChestBlockEntity) level.getBlockEntity(p)).setItem(0, player.getMainHandItem().copy());
        } else {
            var saved = ((ChestBlockEntity) level.getBlockEntity(p)).getItem(0);
            h.assertTrue(FluidCanister.contents(saved).equals(data), "Real reload lost the one-droplet difference");
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                ItemStack.STREAM_CODEC.encode(buf, saved);
                h.assertTrue(FluidCanister.contents(ItemStack.STREAM_CODEC.decode(buf)).equals(data),
                        "Network sync lost canister components");
            } finally { buf.release(); }
            var cellPos = q.above();
            level.setBlockAndUpdate(q, SinguloFabric.PELTIER_COOLER.defaultBlockState());
            level.setBlockAndUpdate(cellPos, SinguloFabric.FUEL_CELL.defaultBlockState());
            player.setItemInHand(InteractionHand.MAIN_HAND, saved.copy());
            h.assertTrue(click(player, level, cellPos) == InteractionResult.PASS
                    && FluidCanister.contents(player.getMainHandItem()).equals(data), "Fuel cell accepted incompatible water");
            h.assertTrue(click(player, level, q).consumesAction()
                    && ((ProcessingMachine) level.getBlockEntity(q)).waterInput().getAmount() == data.amount()
                    && FluidCanister.contents(player.getMainHandItem()).amount() == 0, "Peltier received the wrong water amount");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void coolantCartridgesMoveOnlyWholeDoses(GameTestHelper h) {
        var level = h.getLevel();
        var sourcePos = h.absolutePos(CENTER);
        var sinkPos = sourcePos.east(2);
        h.setBlock(CENTER, SinguloFabric.COOLING_TOWER_CONTROLLER);
        h.setBlock(CENTER.east(2), BuiltInRegistries.BLOCK.get(SinguloFabric.id("laser_cooler")));
        var source = (ProcessingMachine) level.getBlockEntity(sourcePos);
        var sink = (ProcessingMachine) level.getBlockEntity(sinkPos);
        var saved = source.saveWithoutMetadata(level.registryAccess());
        saved.putLong("nitrogen_droplets", 100 * MB);
        saved.putLong("liquid_helium_droplets", 250 * MB);
        source.loadWithComponents(saved, level.registryAccess());
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var empty = BuiltInRegistries.ITEM.get(SinguloFabric.id("empty_coolant_cartridge"));
        var fullNitrogen = BuiltInRegistries.ITEM.get(SinguloFabric.id("coolant_cartridge"));
        var fullHelium = BuiltInRegistries.ITEM.get(SinguloFabric.id("helium_cartridge"));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(empty, 2));
        var port = ContainerItemContext.ofPlayerHand(player, InteractionHand.MAIN_HAND).find(FluidStorage.ITEM);
        h.assertTrue(port != null, "Empty cartridge has no item fluid storage");
        var liquid = FluidVariant.of(LaserCooler.LIQUID_HELIUM);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(FluidVariant.of(LaserCooler.HELIUM), 250 * MB, tx) == 0
                    && port.insert(liquid, 250 * MB - 1, tx) == 0, "Cartridge accepted gas or a partial liquid dose");
            tx.commit();
        }
        for (int i = 1; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        h.assertTrue(click(player, level, sourcePos) == InteractionResult.PASS
                && player.getMainHandItem().getCount() == 2
                && source.nitrogenAmount() == 100 * MB && source.heliumAmount() == 250 * MB,
                "No inventory space must conserve both tanks and both cartridges");
        player.getInventory().setItem(5, ItemStack.EMPTY);
        h.assertTrue(click(player, level, sourcePos).consumesAction()
                && player.getInventory().getItem(5).is(fullNitrogen) && source.nitrogenAmount() == 0
                && player.getMainHandItem().is(empty) && player.getMainHandItem().getCount() == 1,
                "First click did not transfer exactly one original nitrogen dose");
        h.assertTrue(click(player, level, sourcePos).consumesAction()
                && player.getMainHandItem().is(fullHelium) && source.heliumAmount() == 0,
                "Second click did not transfer exactly one original liquid helium dose");
        var target = sink.saveWithoutMetadata(level.registryAccess());
        target.putLong("liquid_helium_droplets", 8 * FluidCanister.CAPACITY - 250 * MB + 1);
        sink.loadWithComponents(target, level.registryAccess());
        h.assertTrue(click(player, level, sinkPos) == InteractionResult.PASS
                && player.getMainHandItem().is(fullHelium)
                && sink.heliumAmount() == 8 * FluidCanister.CAPACITY - 250 * MB + 1,
                "A sink one droplet short consumed fluid or the filled cartridge");
        target.putLong("liquid_helium_droplets", 0);
        sink.loadWithComponents(target, level.registryAccess());
        h.assertTrue(click(player, level, sinkPos).consumesAction()
                && player.getMainHandItem().is(empty) && sink.heliumAmount() == 250 * MB,
                "Full helium dose did not reach the actual Laser Cooler tank");
        h.succeed();
    }

    private static InteractionResult click(Player player, Level level, BlockPos pos) {
        return UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }
}
