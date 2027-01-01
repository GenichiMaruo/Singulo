package io.github.genichimaruo.singulo;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.android.work.ItemCount;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.cable.CableBlock;
import io.github.genichimaruo.singulo.cable.CableBlockEntity;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity;
import io.github.genichimaruo.singulo.drone.DronePortBlockEntity;
import io.github.genichimaruo.singulo.drone.DronePortMenu;
import io.github.genichimaruo.singulo.drone.FluidCapsuleItem;
import io.github.genichimaruo.singulo.energy.ItemCharging;
import io.github.genichimaruo.singulo.food.FoodPaste;
import io.github.genichimaruo.singulo.food.FoodPrinterBlockEntity;
import io.github.genichimaruo.singulo.food.FoodPrinterMenu;
import io.github.genichimaruo.singulo.item.FluidCanisterItem;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.CoolantCartridges;
import io.github.genichimaruo.singulo.machine.CryogenicTurbineBlockEntity;
import io.github.genichimaruo.singulo.machine.DegenerateFurnaceBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.NotifyingItemSlot;
import io.github.genichimaruo.singulo.machine.SideConfig;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.pipe.FluidOutlet;
import io.github.genichimaruo.singulo.pipe.FluidPumpBlockEntity;
import io.github.genichimaruo.singulo.platform.capabilities.BlockCapabilityCache;
import io.github.genichimaruo.singulo.platform.capabilities.Capabilities;
import io.github.genichimaruo.singulo.platform.capabilities.ForeignStorageChecks;
import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.platform.fluids.FluidUtil;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.platform.fluids.capability.templates.FluidTank;
import io.github.genichimaruo.singulo.platform.items.ItemHandlerHelper;
import io.github.genichimaruo.singulo.platform.items.ItemStackHandler;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.FilteringStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetDataPacket;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Exercises public Fabric lookups against the ordinary machines and vanilla inventories. */
public final class TransferGameTests implements FabricGameTest {
    private static final BlockPos ORIGIN = new BlockPos(2, 1, 2);
    private static final long MB = FluidConstants.BUCKET / 1000;

    @GameTest(template = EMPTY_STRUCTURE)
    public void quickMovesNotifyMachineOwnersOfLiveStackEdits(GameTestHelper h) {
        var pos = h.absolutePos(ORIGIN);
        h.getLevel().setBlockAndUpdate(pos, SinguloBlocks.FOOD_PRINTER.get().defaultBlockState());
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getCenter());
        var inventory = player.getInventory();
        var items = new ItemStackHandler(FoodPrinterBlockEntity.SLOTS) {
            int changes;
            @Override protected void onContentsChanged(int slot) { changes++; }
        };
        int ingredient = FoodPrinterBlockEntity.INGREDIENT + FoodPaste.CARB;
        var menu = new FoodPrinterMenu(1, inventory, pos, items, new SimpleContainerData(FoodPrinterBlockEntity.DATA));
        menu.setItem(ingredient, 1, new ItemStack(Items.WHEAT, 50));
        var slot = menu.getSlot(ingredient);
        slot.getItem();
        slot.mayPickup(player);
        slot.setChanged();
        menu.broadcastChanges();
        h.assertTrue(items.changes == 1, "Sync, view or simulated pickup duplicated a notification");

        // Only four items fit. Neither the source nor the destination is replaced.
        for (int i = 0; i < 36; i++) inventory.setItem(i, new ItemStack(Items.STONE, 64));
        inventory.setItem(9, new ItemStack(Items.WHEAT, 60));
        menu.clicked(ingredient, 0, ClickType.QUICK_MOVE, player);
        h.assertTrue(items.changes == 2 && slot.getItem().getCount() == 46 && inventory.getItem(9).getCount() == 64,
                "Partial extraction did not dirty the machine exactly once");
        menu.clicked(FoodPrinterBlockEntity.SLOTS, 0, ClickType.QUICK_MOVE, player);
        h.assertTrue(items.changes == 3 && slot.getItem().getCount() == 64 && inventory.getItem(9).getCount() == 46,
                "Merging into a machine did not dirty it exactly once");

        var notifying = new NotifyingItemSlot(items, ingredient, 0, 0);
        notifying.getItem().shrink(1);
        notifying.setChanged();
        h.assertTrue(items.changes == 4, "A machine's own notifying slot reported a merge twice");
        var detached = slot.getItem();
        items.setStackInSlot(ingredient, new ItemStack(Items.BREAD));
        detached.shrink(1);
        slot.setChanged();
        h.assertTrue(items.changes == 5 && slot.getItem().is(Items.BREAD), "A detached stack replaced new machine contents");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void droneTargetsKeepTheirIndicesAcrossVanillaMenuPackets(GameTestHelper h) {
        checkTargets(h, h.absolutePos(ORIGIN), 4, new int[]{3, 0});
        checkTargets(h, h.absolutePos(ORIGIN.east(2)), 65_537, new int[]{32_767, 32_768, 65_535, 65_536, 0});
        h.succeed();
    }

    private static void checkTargets(GameTestHelper h, BlockPos pos, int count, int[] indices) {
        var level = h.getLevel();
        level.setBlockAndUpdate(pos, SinguloBlocks.DRONE_PORT.get().defaultBlockState());
        var port = (DronePortBlockEntity) level.getBlockEntity(pos);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getCenter());
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            var targets = new ArrayList<BlockPos>(count);
            buf.writeBlockPos(pos);
            buf.writeBoolean(false);
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                var target = new BlockPos(i, 64, 0);
                targets.add(target);
                buf.writeBlockPos(target);
                buf.writeUtf("");
                buf.writeUtf("");
                buf.writeVarInt(i);
            }
            var server = new DronePortMenu(1, player.getInventory(), pos, new ItemStackHandler(DronePortBlockEntity.SLOTS),
                    SyncedInts.server(DronePortBlockEntity.COUNT, i -> 0), targets, Collections.nCopies(count, ""), false);
            var client = DronePortMenu.client(1, player.getInventory(), buf);
            server.addSlotListener(new ContainerListener() {
                @Override public void slotChanged(AbstractContainerMenu menu, int slot, ItemStack stack) {}
                @Override public void dataChanged(AbstractContainerMenu menu, int slot, int value) {
                    buf.clear();
                    var codec = ClientboundContainerSetDataPacket.STREAM_CODEC;
                    codec.encode(buf, new ClientboundContainerSetDataPacket(menu.containerId, slot, value));
                    var packet = codec.decode(buf);
                    client.setData(packet.getId(), packet.getValue());
                }
            });
            h.assertTrue(client.selected() == -1 && client.autoTarget() == -1, "Missing drone target became a real port");
            for (int index : indices) {
                buf.clear();
                var codec = ServerboundContainerButtonClickPacket.STREAM_CODEC;
                codec.encode(buf, new ServerboundContainerButtonClickPacket(client.containerId,
                        DronePortBlockEntity.BUTTON_SELECT + index));
                var click = codec.decode(buf);
                h.assertTrue(server.clickMenuButton(player, click.buttonId())
                        && server.clickMenuButton(player, DronePortBlockEntity.BUTTON_AUTO_REGISTER),
                        "Could not select and register drone destination " + index);
                server.broadcastChanges();
                h.assertTrue(targets.get(index).equals(port.destination()) && client.selected() == index
                        && client.autoTarget() == index, "Truncated drone destination " + index);
                port.select(null);
                server.broadcastChanges();
                h.assertTrue(client.selected() == -1 && client.autoTarget() == index,
                        "Clearing a destination also cleared the automatic route " + index);
            }
            client.setData(2 * DronePortBlockEntity.COUNT + 2, DronePortMenu.PHASE_FLYING);
            h.assertTrue(client.ship(0).phase() == DronePortMenu.PHASE_FLYING, "Shipment data slots moved");
        } finally {
            buf.release();
        }
    }

    /** Installed after Singulo's callback. A card must still respect another mod's claim. */
    private static final class CardClaim {
        private static FakePlayer blocked;

        static {
            UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                    player == blocked ? InteractionResult.FAIL : InteractionResult.PASS);
        }
    }

    private static InteractionResult clickMachine(FakePlayer actor, BlockPos pos, boolean sneak) {
        actor.setShiftKeyDown(sneak);
        var hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
        return actor.gameMode.useItemOn(actor, actor.level(), actor.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void settingsCardUsesPlayerInteractionAndRefreshesPipeConnections(GameTestHelper h) {
        var level = h.getLevel();
        var from = h.absolutePos(ORIGIN);
        var to = from.east(2);
        var pipe = to.above();
        var down = CableBlock.CONNECTIONS.get(Direction.DOWN);
        var kiln = SinguloBlocks.MACHINES.get(MachineType.KILN).get().defaultBlockState();
        level.setBlockAndUpdate(from, kiln);
        level.setBlockAndUpdate(pipe, SinguloBlocks.FLUID_PIPE.get().defaultBlockState());
        level.setBlockAndUpdate(to, kiln);
        var source = (MachineBlockEntity) level.getBlockEntity(from);
        var target = (MachineBlockEntity) level.getBlockEntity(to);
        var actor = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "CardOperator"));
        var card = new ItemStack(SinguloItems.SETTINGS_CARD.get());
        actor.setItemInHand(InteractionHand.MAIN_HAND, card);
        source.setSide(0, SideConfig.Face.TOP, SideConfig.NONE, false);
        source.setSide(1, SideConfig.Face.TOP, SideConfig.NONE, false);
        h.assertTrue(level.getBlockState(pipe).getValue(down) && FluidStorage.SIDED.find(level, to, Direction.UP) != null,
                "The pipe did not initially connect to the open tank");
        h.assertTrue(clickMachine(actor, from, true).consumesAction() && card.has(DataComponents.CUSTOM_DATA),
                "Sneaking did not copy the source settings");
        CardClaim.blocked = actor;
        try {
            h.assertTrue(clickMachine(actor, to, false) == InteractionResult.FAIL
                    && target.tankSides(0).canInsert(SideConfig.Face.TOP) && level.getBlockState(pipe).getValue(down),
                    "The card bypassed a later use-block protection callback");
        } finally {
            CardClaim.blocked = null;
        }
        h.assertTrue(clickMachine(actor, to, false).consumesAction()
                && target.itemSides().packed() == source.itemSides().packed()
                && target.tankSides(0).packed() == source.tankSides(0).packed()
                && ItemStorage.SIDED.find(level, to, Direction.UP) == null
                && FluidStorage.SIDED.find(level, to, Direction.UP) == null
                && !level.getBlockState(pipe).getValue(down),
                "Ordinary right-click opened a menu or left the closed face connected");
        var other = from.south();
        level.setBlockAndUpdate(other, SinguloBlocks.MACHINES.get(MachineType.ELECTROLYZER).get().defaultBlockState());
        var different = (MachineBlockEntity) level.getBlockEntity(other);
        var tanks = different.tankSidesPacked();
        h.assertTrue(clickMachine(actor, other, false).consumesAction()
                && different.itemSides().packed() == source.itemSides().packed()
                && java.util.Arrays.equals(tanks, different.tankSidesPacked()),
                "Cross-machine paste overwrote an incompatible tank layout");
        source.setSide(0, SideConfig.Face.TOP, SideConfig.INPUT, false);
        source.setSide(1, SideConfig.Face.TOP, SideConfig.INPUT, false);
        h.assertTrue(clickMachine(actor, from, true).consumesAction() && clickMachine(actor, to, false).consumesAction()
                && ItemStorage.SIDED.find(level, to, Direction.UP) != null
                && FluidStorage.SIDED.find(level, to, Direction.UP) != null && level.getBlockState(pipe).getValue(down),
                "Pasting the open faces did not reconnect the pipe");
        var smes = from.north();
        level.setBlockAndUpdate(smes, SinguloBlocks.SMES_CELL.get().defaultBlockState());
        h.assertTrue(clickMachine(actor, smes, false).consumesAction(), "A card suppressed an unrelated machine's menu");
        actor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        actor.setItemInHand(InteractionHand.OFF_HAND, card);
        h.assertTrue(clickMachine(actor, different.getBlockPos(), false).consumesAction()
                && different.itemSides().mode(SideConfig.Face.TOP) == SideConfig.NONE,
                "An offhand card intercepted an ordinary main-hand interaction");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void fullExtractionMovesTheInstalledItemAndIsolatesSimulations(GameTestHelper h) {
        var slot = new ItemStackHandler();
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        slot.setStackInSlot(0, card);
        var preview = slot.extractItem(0, 1, true);
        preview.set(DataComponents.CUSTOM_NAME, Component.literal("preview"));
        h.assertTrue(slot.getStackInSlot(0) == card && !card.has(DataComponents.CUSTOM_NAME),
                "A simulation changed the installed blueprint");
        h.assertTrue(slot.extractItem(0, 1, false) == card && slot.getStackInSlot(0).isEmpty(),
                "The scanner did not return the same blueprint");
        slot.setStackInSlot(0, new ItemStack(Items.STONE, 4));
        try (var tx = Transaction.openOuter()) {
            var partial = TransferScope.with(tx, () -> slot.extractItem(0, 1, false));
            var rest = TransferScope.with(tx, () -> slot.extractItem(0, 3, false));
            h.assertTrue(partial.getCount() == 1 && rest.getCount() == 3 && slot.getStackInSlot(0).isEmpty(),
                    "Wrong partial or full extraction");
            rest.shrink(1);
        }
        h.assertTrue(ItemStack.matches(slot.getStackInSlot(0), new ItemStack(Items.STONE, 4)),
                "Cancelled removal restored a mutated stack");
        h.succeed();
    }

    /** Foreign battery with separate registry IDs and an independent transaction participant. */
    private static final class ExchangeBattery extends SimpleEnergyStorage implements AutoCloseable {
        private static final long COST = 173;
        private static ExchangeBattery active;
        private final ItemVariant empty;
        private final ItemVariant full;
        private int returns = 1;

        static {
            EnergyStorage.ITEM.registerFallback((stack, context) -> {
                var cell = active;
                if (cell == null || !cell.empty.matches(stack)) return null;
                return new SimpleEnergyStorage(COST, COST, 0) {
                    @Override public long insert(long offered, TransactionContext tx) {
                        if (offered < COST || cell.insert(COST, tx) != COST) return 0;
                        if (cell.returns == 1) return context.exchange(cell.full, 1, tx) == 1 ? COST : 0;
                        if (context.extract(cell.empty, 1, tx) != 1) return 0;
                        if (cell.returns == 0) return COST;
                        return context.insert(cell.full, cell.returns, tx) == cell.returns ? COST : 0;
                    }
                };
            });
        }

        ExchangeBattery() {
            super(COST, COST, 0);
            var input = new ItemStack(Items.STICK);
            input.set(DataComponents.CUSTOM_NAME, Component.literal("Replaceable test cell"));
            empty = ItemVariant.of(input);
            full = ItemVariant.of(input.transmuteCopy(Items.BLAZE_ROD));
            active = this;
        }

        @Override public void close() { active = null; }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chargingRetainsExactlyOneReplacementBeforeSpendingPower(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, SinguloBlocks.SMES_CELL.get().defaultBlockState());
        var smes = (SmesCellBlockEntity) level.getBlockEntity(pos);
        var slots = smes.chargeSlots();
        int in = SmesCellBlockEntity.CHARGE_IN, out = SmesCellBlockEntity.CHARGE_OUT;
        smes.energy().setEnergy(500);
        try (var battery = new ExchangeBattery()) {
            h.assertTrue(smes.chargeAutomation().insertItem(in, battery.empty.toStack(), false).isEmpty(),
                    "SMES rejected the external battery");
            for (int count : new int[] {0, 2}) {
                battery.returns = count;
                SmesCellBlockEntity.serverTick(level, pos, smes.getBlockState(), smes);
                h.assertTrue(smes.energy().getEnergyStored() == 500 && battery.getAmount() == 0
                        && ItemStack.matches(slots.getStackInSlot(in), battery.empty.toStack())
                        && slots.getStackInSlot(out).isEmpty(), "Accepted a battery with " + count + " return items");
            }
            battery.returns = 1;
            var rejecting = new ItemStackHandler(2) {
                @Override public void setStackInSlot(int index, ItemStack stack) {
                    if (!battery.full.matches(stack)) super.setStackInSlot(index, stack);
                }
            };
            rejecting.setStackInSlot(in, battery.empty.toStack());
            h.assertTrue(ItemCharging.tick(rejecting, in, out, 500) == 0 && battery.getAmount() == 0
                    && ItemStack.matches(rejecting.getStackInSlot(in), battery.empty.toStack()),
                    "An unretainable replacement still consumed power");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(ItemCharging.tick(slots, in, out, 500) == ExchangeBattery.COST
                        && battery.getAmount() == ExchangeBattery.COST
                        && ItemStack.matches(slots.getStackInSlot(in), battery.full.toStack()),
                        "The new battery identity was lost during charging");
            }
            h.assertTrue(battery.getAmount() == 0 && ItemStack.matches(slots.getStackInSlot(in), battery.empty.toStack()),
                    "Cancelling a charge retained the new item or its energy");
            slots.setStackInSlot(out, new ItemStack(Items.STONE));
            SmesCellBlockEntity.serverTick(level, pos, smes.getBlockState(), smes);
            SmesCellBlockEntity.serverTick(level, pos, smes.getBlockState(), smes);
            h.assertTrue(smes.energy().getEnergyStored() == 500 - ExchangeBattery.COST
                    && battery.getAmount() == ExchangeBattery.COST && slots.getStackInSlot(out).is(Items.STONE)
                    && ItemStack.matches(slots.getStackInSlot(in), battery.full.toStack()),
                    "The blocked output lost the exchanged cell or charged it twice");
            slots.setStackInSlot(out, ItemStack.EMPTY);
            try (var tx = Transaction.openOuter()) {
                ItemCharging.tick(slots, in, out, 0);
                h.assertTrue(slots.getStackInSlot(in).isEmpty() && battery.full.matches(slots.getStackInSlot(out)),
                        "The charged item could not move with no remaining FE");
            }
            h.assertTrue(slots.getStackInSlot(out).isEmpty() && battery.full.matches(slots.getStackInSlot(in)),
                    "Aborting output movement lost the fully charged cell");
            SmesCellBlockEntity.serverTick(level, pos, smes.getBlockState(), smes);
            h.assertTrue(slots.getStackInSlot(in).isEmpty()
                    && ItemStack.matches(smes.chargeAutomation().extractItem(out, 1, false), battery.full.toStack())
                    && slots.getStackInSlot(out).isEmpty(), "Automation could not extract exactly one exchanged cell");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void incubatorUsesTheDedicatedBlockEntityAndItsPorts(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        var state = SinguloBlocks.MACHINES.get(MachineType.TIME_CRYSTAL_INCUBATOR).get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var be = level.getBlockEntity(pos);
        h.assertTrue(be != null && be.getType() == SinguloBlockEntities.TIME_CRYSTAL_INCUBATOR.get()
                && !SinguloBlockEntities.MACHINE.get().isValid(state), "Conflicting incubator registrations");
        h.assertTrue(EnergyStorage.SIDED.find(level, pos, Direction.UP) != null
                && ItemStorage.SIDED.find(level, pos, null) != null,
                "Dedicated incubator machine ports were not registered");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smesBudgetsFollowNestedTransactions(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, SinguloBlocks.SMES_CELL.get().defaultBlockState()
                .setValue(AbstractMachineBlock.FACING, Direction.EAST));
        var input = EnergyStorage.SIDED.find(level, pos, Direction.UP);
        var output = EnergyStorage.SIDED.find(level, pos, Direction.EAST);
        int rate = SmesCellBlockEntity.RATE;
        h.assertTrue(input != null && output != null && !output.supportsInsertion() && !input.supportsExtraction(),
                "SMES did not expose distinct input/output faces");
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(input.insert(rate / 2, outer) == rate / 2, "First half rejected");
            try (var child = outer.openNested()) {
                h.assertTrue(input.insert(rate, child) == rate / 2, "SMES exceeded the shared input limit");
                child.commit();
            }
            h.assertTrue(output.extract(rate, outer) == rate, "Output did not see child commit");
        }
        h.assertTrue(input.getAmount() == 0, "SMES balance survived abort");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(input.insert(rate * 2L, tx) == rate, "Rolled back input used this tick's budget");
            h.assertTrue(output.extract(9, tx) == 9, "Rolled back output used this tick's budget");
            tx.commit();
        }
        h.assertTrue(input.getAmount() == rate - 9, "Committed SMES balance is wrong");
        level.removeBlock(pos, false);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(output.extract(9, tx) == 0, "Cached port still active after removal");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void furnaceFuelPreservesStackLimitComponentsAndOldControllerId(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        var state = SinguloBlocks.DEGENERATE_FURNACE_CONTROLLER.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var fuel = new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("compressed_block_2")));
        var items = ItemStorage.SIDED.find(level, pos, Direction.UP);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(items.insert(ItemVariant.of(fuel), 99, tx) == 64, "Ordinary fuel exceeded its stack limit");
        }
        fuel.set(DataComponents.MAX_STACK_SIZE, 99);
        fuel.set(DataComponents.CUSTOM_NAME, Component.literal("Dense fuel"));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(items.insert(ItemVariant.of(fuel), 100, tx) == 99, "Fuel was clipped to the default stack limit");
            tx.commit();
        }
        var saved = level.getBlockEntity(pos).saveWithFullMetadata(level.registryAccess());
        saved.putString("id", "singulo:degenerate_furnace");
        var legacy = BlockEntity.loadStatic(pos, state, saved, level.registryAccess());
        h.assertTrue(legacy instanceof DegenerateFurnaceBlockEntity loaded
                && ItemStack.matches(loaded.fuel().getStackInSlot(0), fuel.copyWithCount(99)),
                "Loading the previous furnace ID changed the fuel or its components");
        var canonical = legacy.saveWithFullMetadata(level.registryAccess());
        h.assertTrue("singulo:degenerate_furnace_controller".equals(canonical.getString("id"))
                && canonical.getCompound("fuel").equals(saved.getCompound("fuel")), "Fuel changed on canonical re-save");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void vaultResetsItemIdentityOnAbort(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, SinguloBlocks.HORIZON_VAULT.get().defaultBlockState());
        var vault = (HorizonVaultBlockEntity) level.getBlockEntity(pos);
        var storage = ItemStorage.SIDED.find(level, pos, Direction.WEST);
        var iron = ItemVariant.of(Items.IRON_INGOT);
        var gold = ItemVariant.of(Items.GOLD_INGOT);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(storage.insert(iron, 47, tx) == 47 && storage.insert(gold, 1, tx) == 0, "Vault mixed item types");
            h.assertTrue(storage.extract(iron, 5, tx) == 5, "Vault failed extraction");
        }
        h.assertTrue(vault.count() == 0, "Vault count survived abort");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(storage.insert(gold, 37, tx) == 37, "Aborted item type remained locked");
            tx.commit();
        }
        h.assertTrue(vault.count() == 37, "Committed vault count is wrong");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(storage.insert(gold, Integer.MAX_VALUE, tx) == Integer.MAX_VALUE, "Large vault deposit failed");
            var view = storage.nonEmptyViews().iterator().next();
            h.assertTrue(view.getAmount() == 37L + Integer.MAX_VALUE && view.getCapacity() == HorizonVaultBlockEntity.CAPACITY,
                    "Native vault view truncated a 64-bit count");
        }
        h.assertTrue(vault.count() == 37, "Large deposit survived abort");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tankConvertsOnlyWholeMillibucketsAndPersists(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, SinguloBlocks.CONTAINMENT_TANK.get().defaultBlockState());
        var tank = (ContainmentTankBlockEntity) level.getBlockEntity(pos);
        var port = FluidStorage.SIDED.find(level, pos, Direction.NORTH);
        var dark = FluidVariant.of(SinguloFluids.get("dark_matter"));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(FluidVariant.of(Fluids.WATER), MB, tx) == 0, "Containment accepted water");
            h.assertTrue(port.insert(dark, 2 * MB - 1, tx) == MB, "Fractional mB was rounded upward");
            h.assertTrue(port.extract(dark, MB - 1, tx) == 0, "Tank lost sub-mB droplets");
        }
        h.assertTrue(tank.amount() == 0, "Aborted fluid stayed in a tank");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(dark, 42 * MB, tx) == 42 * MB, "Tank refused dark matter");
            h.assertTrue(port.extract(dark, 5 * MB, tx) == 5 * MB, "Tank could not drain");
            tx.commit();
        }
        var tag = tank.tank().writeToNBT(level.registryAccess(), new CompoundTag());
        var restored = new FluidTank(1000);
        restored.readFromNBT(level.registryAccess(), tag);
        h.assertTrue(tag.getCompound("Fluid").getInt("amount") == 37 && restored.getFluidAmount() == 37
                && restored.getFluid().variant().equals(dark), "RC2 tank NBT changed");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void cancelledPartialDeliveryDoesNotLeaveCableCredit(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos.south(), SinguloBlocks.SMES_CELL.get().defaultBlockState()
                .setValue(AbstractMachineBlock.FACING, Direction.NORTH));
        var source = (SmesCellBlockEntity) level.getBlockEntity(pos.south());
        source.energy().setEnergy(200);
        level.setBlockAndUpdate(pos.east(), Blocks.BARREL.defaultBlockState());
        var device = level.getBlockEntity(pos.east());
        // Paying the quoted 200 FE switches the same connector to a new receiver.
        // Its lower per-call limit leaves 140 FE for the cable to retry.
        var quoted = new SimpleEnergyStorage(4096, 4096, 0);
        var receiver = new SimpleEnergyStorage(4096, 60, 0);
        ForeignStorageChecks.SwitchableBattery.select(device,
                () -> source.energy().getEnergyStored() == 0 ? receiver : quoted);
        try {
            var wire = SinguloBlocks.SUPERCONDUCTING_CABLE.get().defaultBlockState();
            level.setBlockAndUpdate(pos, wire);
            level.setBlockAndUpdate(pos.west(), wire);
            var cable = (CableBlockEntity) level.getBlockEntity(pos);
            var input = EnergyStorage.SIDED.find(level, pos.west(), Direction.WEST);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(input.insert(8, tx) == 8 && source.energy().getEnergyStored() == 0 && quoted.getAmount() == 0
                        && receiver.getAmount() == 68 && cable.saveWithoutMetadata(level.registryAccess()).getLong("pending_power") == 140,
                        "The route did not exercise a partial delivery from the nearest source");
            }
            h.assertTrue(source.energy().getEnergyStored() == 200 && receiver.getAmount() == 0
                    && !cable.saveWithoutMetadata(level.registryAccess()).contains("pending_power"),
                    "The source was refunded but the cable retained the same charge");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(input.insert(8, tx) == 8, "A cancelled delivery blocked the next offer");
                tx.commit();
            }
            h.assertTrue(source.energy().getEnergyStored() == 0 && receiver.getAmount() == 68 && quoted.getAmount() == 0
                    && cable.saveWithoutMetadata(level.registryAccess()).getLong("pending_power") == 140,
                    "Commit did not retain exactly the undelivered power");
        } finally {
            ForeignStorageChecks.SwitchableBattery.detach(device);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void attachedCableRestoresLightAndRetriesSavedCharge(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos.east(), SinguloBlocks.SMES_CELL.get().defaultBlockState()
                .setValue(AbstractMachineBlock.FACING, Direction.EAST));
        var receiver = (SmesCellBlockEntity) level.getBlockEntity(pos.east());
        var wire = SinguloBlocks.SUPERCONDUCTING_CABLE.get().defaultBlockState()
                .setValue(ConduitCover.PROPERTY, ConduitCover.State.BLOCK);
        level.setBlockAndUpdate(pos, wire);
        var cable = (CableBlockEntity) level.getBlockEntity(pos);
        var saved = cable.saveWithoutMetadata(level.registryAccess());
        saved.putLong("pending_power", 107);
        ConduitCover.save(saved, Blocks.GLOWSTONE.defaultBlockState());
        cable.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(level.getLightEmission(pos) == 15, "A restored glowstone cover never started emitting light");
        ConduitCover.save(saved, Blocks.STONE.defaultBlockState());
        cable.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(level.getLightEmission(pos) == 0, "Updating a cover left its previous light behind");
        h.succeedWhen(() -> h.assertTrue(receiver.energy().getEnergyStored() == 107
                && !cable.saveWithoutMetadata(level.registryAccess()).contains("pending_power"),
                "A restored cable did not retry its saved credit exactly once"));
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void routedTransfersReturnTheirBudgetsOnAbort(GameTestHelper h) {
        var level = h.getLevel();
        var cable = h.absolutePos(ORIGIN);
        var pipe = cable.south(2);
        level.setBlockAndUpdate(cable.east(), SinguloBlocks.SMES_CELL.get().defaultBlockState()
                .setValue(AbstractMachineBlock.FACING, Direction.EAST));
        level.setBlockAndUpdate(cable, SinguloBlocks.SUPERCONDUCTING_CABLE.get().defaultBlockState());
        level.setBlockAndUpdate(pipe.east(), SinguloBlocks.CONTAINMENT_TANK.get().defaultBlockState());
        level.setBlockAndUpdate(pipe, SinguloBlocks.FLUID_PIPE.get().defaultBlockState());
        var cell = (SmesCellBlockEntity) level.getBlockEntity(cable.east());
        var tank = (ContainmentTankBlockEntity) level.getBlockEntity(pipe.east());
        var energy = EnergyStorage.SIDED.find(level, cable, Direction.WEST);
        var fluid = FluidStorage.SIDED.find(level, pipe, Direction.WEST);
        var dark = FluidVariant.of(SinguloFluids.get("dark_matter"));
        long fe, droplets;
        try (var tx = Transaction.openOuter()) {
            fe = energy.insert(SmesCellBlockEntity.RATE, tx);
            droplets = fluid.insert(dark, ContainmentTankBlockEntity.CAPACITY * MB, tx);
            h.assertTrue(fe > 0 && droplets > 0 && cell.energy().getEnergyStored() > 0
                    && tank.amount() * MB == droplets, "Routed transfer did not reach the target");
        }
        h.assertTrue(cell.energy().getEnergyStored() == 0 && tank.amount() == 0, "Network abort leaked into a machine");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(energy.insert(SmesCellBlockEntity.RATE, tx) == fe, "Cable quota survived abort");
            h.assertTrue(fluid.insert(dark, ContainmentTankBlockEntity.CAPACITY * MB, tx) == droplets,
                    "Pipe quota survived abort");
            tx.commit();
        }
        h.assertTrue(cell.energy().getEnergyStored() > 0 && tank.amount() * MB == droplets,
                "Network commit disappeared");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void containersPreserveComponentsAndIndividualDroplets(GameTestHelper h) {
        var items = new SimpleContainer(new ItemStack(SinguloItems.ANDROID_CHARGER.get()),
                new ItemStack(SinguloItems.FLUID_CANISTER.get()));
        var slots = InventoryStorage.of(items, null);
        var charger = ContainerItemContext.ofSingleSlot(slots.getSlot(0)).find(EnergyStorage.ITEM);
        var canister = ContainerItemContext.ofSingleSlot(slots.getSlot(1)).find(FluidStorage.ITEM);
        var gas = FluidVariant.of(SinguloFluids.get("hydrogen"));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(charger.insert(231, tx) == 231 && canister.insert(gas, MB + 1, tx) == MB + 1,
                    "Item port did not accept transfer");
        }
        h.assertTrue(charger.getAmount() == 0 && !canister.nonEmptyViews().iterator().hasNext(),
                "Aborted container exchange changed a component");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(charger.insert(231, tx) == 231 && canister.insert(gas, MB + 1, tx) == MB + 1,
                    "Item transfer failed after rollback");
            tx.commit();
        }
        var energy = Capabilities.get(items.getItem(0), Capabilities.EnergyStorage.ITEM);
        var fluid = Capabilities.get(items.getItem(1), Capabilities.FluidHandler.ITEM);
        h.assertTrue(energy.getEnergyStored() == 231 && fluid.getFluidInTank(0).getAmount() == 1,
                "Machine and Fabric item ports disagree");
        h.assertTrue(canister.nonEmptyViews().iterator().next().getAmount() == MB + 1,
                "Machine inspection discarded fractional droplets");
        var registries = h.getLevel().registryAccess();
        var saved = (CompoundTag) items.getItem(1).save(registries);
        h.assertTrue(saved.getCompound("components").getCompound("singulo:canister_fluid").getInt("droplets") == MB + 1,
                "Legacy canister NBT lost its exact droplet count");
        var restored = ItemStack.parseOptional(registries, saved);
        h.assertTrue(ItemStack.matches(items.getItem(1), restored), "Canister changed on reload");
        // RC2 saved an optional FluidStack (mB) in the component. Re-saving converts only its units.
        var legacy = saved.copy();
        var labelled = new FluidStack(FluidVariant.of(gas.getFluid(), DataComponentPatch.builder()
                .set(DataComponents.CUSTOM_NAME, Component.literal("Hydrogen batch")).build()), 437);
        var content = labelled.save(registries);
        h.assertTrue(content.getString("id").equals("singulo:hydrogen") && content.getInt("amount") == 437
                && content.getCompound("components").contains("minecraft:custom_name"), "RC2 fluid NBT shape changed");
        legacy.getCompound("components").put("singulo:canister_fluid", content);
        var converted = ItemStack.parseOptional(registries, legacy);
        h.assertTrue(FluidStack.matches(FluidCanisterItem.fluid(converted), labelled), "RC2 canister lost labelled fluid");
        var resaved = (CompoundTag) converted.save(registries);
        h.assertTrue(resaved.getCompound("components").getCompound("singulo:canister_fluid").getInt("droplets") == 437 * MB
                && ItemStack.matches(converted, ItemStack.parseOptional(registries, resaved)),
                "RC2 canister did not round-trip in droplets");
        int capacity = fluid.getTankCapacity(0);
        var source = new FluidTank(capacity);
        source.setFluid(new FluidStack(gas, capacity));
        var preview = FluidUtil.tryFillContainer(restored, source, capacity, null, false);
        h.assertTrue(preview.isSuccess() && source.getFluidAmount() == capacity,
                "Previewing a partial fill changed the tank");
        var result = FluidUtil.tryFillContainer(restored, source, capacity, null, true);
        h.assertTrue(result.isSuccess() && ItemStack.matches(preview.getResult(), result.getResult())
                && source.getFluidAmount() == 2 && ItemStack.matches(items.getItem(1), restored),
                "Filling a canister holding one extra droplet failed to transfer all whole mB");
        var filled = (CompoundTag) result.getResult().save(registries);
        h.assertTrue(filled.getCompound("components").getCompound("singulo:canister_fluid").getInt("droplets")
                == (capacity - 1) * MB + 1, "Filling rounded away a droplet");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(canister.extract(gas, MB, tx) == MB, "Could not leave one droplet in the canister");
            tx.commit();
        }
        var partial = items.getItem(1);
        h.assertTrue(partial.isBarVisible() && FluidCanisterItem.fluid(partial).isEmpty()
                && FluidCanisterItem.displayFluid(partial).variant().equals(gas)
                && canister.nonEmptyViews().iterator().next().getAmount() == 1,
                "Sub-mB canister must display its fluid without creating a machine unit");
        h.succeed();
    }

    private static ItemStack oversized(ChestBlockEntity chest, String label, int count) {
        var stack = new ItemStack(Items.COPPER_INGOT);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(label));
        chest.setItem(0, stack);
        chest.getItem(0).setCount(count);
        return chest.getItem(0).copy();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void oversizedChestRollsBackAfterReplacingTheEntireStack(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(pos);
        var original = oversized(chest, "Original", 150);
        var port = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
        var nativeSlot = InventoryStorage.of(chest, null).getSlot(0);
        var replacement = ItemVariant.of(Items.GOLD_INGOT);
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(ItemStack.matches(original, port.extractItem(0, 150, false)) && nativeSlot.isResourceBlank(),
                    "Could not clear the oversized chest");
            h.assertTrue(nativeSlot.insert(replacement, 17, outer) == 17 && chest.getItem(0).is(Items.GOLD_INGOT),
                    "The native slot did not receive the replacement");
        }
        h.assertTrue(ItemStack.matches(chest.getItem(0), original), "Abort restored a detached stack or clamped its count");
        try (var outer = Transaction.openOuter()) {
            try (var child = outer.openNested()) {
                h.assertTrue(port.extractItem(0, 128, false).getCount() == 128
                        && port.extractItem(0, 22, false).getCount() == 22
                        && port.insertItem(0, replacement.toStack(4), false).isEmpty(),
                        "Could not replace the normal-sized remainder");
                child.commit();
            }
            h.assertTrue(ItemStack.matches(chest.getItem(0), replacement.toStack(4)), "Nested replacement not visible");
        }
        h.assertTrue(ItemStack.matches(chest.getItem(0), original), "Committed child snapshots clamped the original stack");
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(port.extractItem(0, 150, false).getCount() == 150
                    && nativeSlot.insert(replacement, 17, outer) == 17, "Could not repeat the exchange");
            outer.commit();
        }
        h.assertTrue(ItemStack.matches(chest.getItem(0), replacement.toStack(17)), "Commit revived the original stack");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void doubleChestProtectsBothOversizedStacksAndRejectsStalePairs(GameTestHelper h) {
        var level = h.getLevel();
        for (var block : new Block[] {Blocks.CHEST, Blocks.TRAPPED_CHEST}) {
            var a = h.absolutePos(block == Blocks.CHEST ? ORIGIN.north() : ORIGIN.south());
            var state = block.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT);
            var b = a.relative(ChestBlock.getConnectedDirection(state));
            level.setBlock(a, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            level.setBlock(b, state.setValue(ChestBlock.TYPE, ChestType.RIGHT), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            var left = (ChestBlockEntity) level.getBlockEntity(a);
            var right = (ChestBlockEntity) level.getBlockEntity(b);
            var originalLeft = oversized(left, "Left", 150);
            var originalRight = oversized(right, "Right", 193);
            var fromLeft = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, a, Direction.WEST);
            var fromRight = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, b, Direction.EAST);
            h.assertTrue(fromLeft.getSlots() == 54 && fromRight.getSlots() == 54, "Missing combined chest inventory");
            int l = ItemStack.matches(originalLeft, fromRight.getStackInSlot(0)) ? 0 : 27;
            int r = 27 - l;
            h.assertTrue(ItemStack.matches(fromRight.extractItem(l, 128, true), originalLeft.copyWithCount(128))
                    && ItemStack.matches(fromLeft.extractItem(r, 193, true), originalRight)
                    && ItemStack.matches(left.getItem(0), originalLeft) && ItemStack.matches(right.getItem(0), originalRight),
                    "Simulation used the wrong half or modified the double chest");
            try (var outer = Transaction.openOuter()) {
                h.assertTrue(fromLeft.extractItem(r, 193, false).getCount() == 193
                        && fromRight.insertItem(r, new ItemStack(Items.DIAMOND), false).isEmpty()
                        && right.getItem(0).is(Items.DIAMOND), "Replacement missed the other chest half");
                try (var child = outer.openNested()) {
                    h.assertTrue(fromRight.extractItem(l, 128, false).getCount() == 128 && left.getItem(0).getCount() == 22,
                            "Oversized partial extraction lost the left remainder");
                }
                h.assertTrue(ItemStack.matches(left.getItem(0), originalLeft) && right.getItem(0).is(Items.DIAMOND),
                        "Aborting one half changed the other half");
            }
            h.assertTrue(ItemStack.matches(left.getItem(0), originalLeft) && ItemStack.matches(right.getItem(0), originalRight),
                    "Double chest rollback failed to restore both labelled stacks");
            h.assertTrue(fromLeft.extractItem(r, 128, false).getCount() == 128
                    && ItemStack.matches(right.getItem(0), originalRight.copyWithCount(65))
                    && ItemStack.matches(left.getItem(0), originalLeft), "Commit credited the wrong half or clipped a remainder");
            left.setItem(1, new ItemStack(Items.IRON_INGOT, 11));
            right.setItem(1, new ItemStack(Items.DIAMOND, 13));
            level.removeBlockEntity(b);
            h.assertTrue(fromLeft.extractItem(l, 1, false).isEmpty() && fromLeft.extractItem(r, 1, false).isEmpty()
                    && ItemStack.matches(left.getItem(0), originalLeft) && right.getItem(0).getCount() == 65,
                    "Stale double chest storage could still extract after a half was detached");
            for (var stale : java.util.List.of(fromLeft, fromRight)) {
                h.assertTrue(stale.extractItem(l + 1, 1, false).isEmpty() && stale.extractItem(r + 1, 1, false).isEmpty()
                        && stale.insertItem(r + 2, new ItemStack(Items.GOLD_INGOT, 7), false).getCount() == 7
                        && left.getItem(1).getCount() == 11 && right.getItem(1).getCount() == 13 && right.getItem(2).isEmpty(),
                        "Normal-sized items bypassed the stale double chest guard");
            }
            var fresh = (ChestBlockEntity) right.getType().create(b, level.getBlockState(b));
            level.setBlockEntity(fresh);
            fresh.setItem(1, new ItemStack(Items.EMERALD, 9));
            var renewed = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, a, Direction.WEST);
            h.assertTrue(renewed != null && renewed.extractItem(r + 1, 2, false).is(Items.EMERALD)
                    && fromLeft.extractItem(r + 1, 1, false).isEmpty() && right.getItem(1).getCount() == 13
                    && fresh.getItem(1).getCount() == 7, "Replacing one half revived an old double chest handler");
            // The deliberately oversized stacks exceed vanilla's save codec limit.
            left.clearContent();
            right.clearContent();
            fresh.clearContent();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void externalStoragesDeclineNestedWorkDuringClose(GameTestHelper h) {
        ForeignStorageChecks.verifyClosing(h);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void machinesUseVanillaStorageWithoutMutatingSimulations(GameTestHelper h) {
        ForeignStorageChecks.verify(h);
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
        var barrel = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
        var stack = new ItemStack(Items.COPPER_INGOT, 19);
        h.assertTrue(barrel.insertItem(0, stack, true).isEmpty() && barrel.getStackInSlot(0).isEmpty(),
                "Simulated item insertion changed a barrel");
        h.assertTrue(barrel.insertItem(0, stack, false).isEmpty() && barrel.extractItem(0, 9, false).getCount() == 9
                && barrel.getStackInSlot(0).getCount() == 10, "Barrel exchange did not conserve items");
        var inventory = (net.minecraft.world.Container) level.getBlockEntity(pos);
        inventory.getItem(0).setCount(150);
        h.assertTrue(barrel.extractItem(0, 128, true).getCount() == 128 && inventory.getItem(0).getCount() == 150,
                "Simulation clipped an oversized vanilla stack");
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(barrel.extractItem(0, 128, false).getCount() == 128 && inventory.getItem(0).getCount() == 22,
                    "Bulk extraction lost the remainder");
        }
        h.assertTrue(inventory.getItem(0).getCount() == 150, "Rollback clipped an oversized vanilla stack");
        h.assertTrue(barrel.extractItem(0, 128, false).getCount() == 128 && inventory.getItem(0).getCount() == 22,
                "Bulk extraction lost items on commit");
        var bucket = Capabilities.get(new ItemStack(Items.WATER_BUCKET), Capabilities.FluidHandler.ITEM);
        var water = new FluidStack(Fluids.WATER, 1000);
        h.assertTrue(bucket.drain(water, FluidAction.SIMULATE).getAmount() == 1000
                && bucket.getContainer().is(Items.WATER_BUCKET), "Simulation emptied a bucket");
        h.assertTrue(bucket.drain(water, FluidAction.EXECUTE).getAmount() == 1000 && bucket.getContainer().is(Items.BUCKET),
                "Vanilla water bucket exchange failed");

        var at = pos.east();
        level.setBlockAndUpdate(at, Blocks.CAULDRON.defaultBlockState());
        var cache = BlockCapabilityCache.create(Capabilities.FluidHandler.BLOCK, level, at, Direction.WEST);
        var cauldron = cache.getCapability();
        var lava = new FluidStack(Fluids.LAVA, 2000);
        h.assertTrue(cauldron != null && cauldron.fill(lava, FluidAction.SIMULATE) == 1000
                && cache.getCapability() == cauldron && level.getBlockState(at).is(Blocks.CAULDRON),
                "Cauldron quote invalidated its own port");
        h.assertTrue(cauldron.fill(lava, FluidAction.EXECUTE) == 1000 && level.getBlockState(at).is(Blocks.LAVA_CAULDRON)
                && cache.getCapability().fill(lava, FluidAction.EXECUTE) == 0, "Cauldron should only consume one bucket");
        level.setBlockAndUpdate(at, Blocks.CAULDRON.defaultBlockState());
        var waterPort = cache.getCapability();
        h.assertTrue(waterPort.fill(water.copyWithAmount(999), FluidAction.SIMULATE) == 0
                && waterPort.fill(water, FluidAction.EXECUTE) == 1000 && level.getBlockState(at).is(Blocks.WATER_CAULDRON),
                "Water cauldron rounded a fractional mB");
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, new ItemStack(SinguloItems.FLUID_CANISTER.get()));
        var hit = new BlockHitResult(at.getCenter(), Direction.UP, at, false);
        var use = FluidUtil.useExternalTank(player.getItemInHand(hand), new UseOnContext(player, hand, hit));
        h.assertTrue(use.consumesAction() && level.getBlockState(at).is(Blocks.CAULDRON)
                && FluidStack.matches(FluidCanisterItem.fluid(player.getItemInHand(hand)), water),
                "Canister did not collect a full external tank");
        var named = FluidVariant.of(Fluids.WATER, DataComponentPatch.builder()
                .set(DataComponents.CUSTOM_NAME, Component.literal("Labelled water")).build());
        var canister = FluidCanisterItem.filled(player.getItemInHand(hand), new FluidStack(named, 1000));
        player.setItemInHand(hand, canister.copy());
        var refused = FluidUtil.useExternalTank(player.getItemInHand(hand), new UseOnContext(player, hand, hit));
        h.assertTrue(!refused.consumesAction() && level.getBlockState(at).is(Blocks.CAULDRON)
                && ItemStack.matches(player.getItemInHand(hand), canister), "The cauldron erased fluid components");
        level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        h.assertTrue(waterPort.getTanks() == 0 && waterPort.getFluidInTank(0).isEmpty()
                && waterPort.fill(water, FluidAction.EXECUTE) == 0 && waterPort.drain(1000, FluidAction.EXECUTE).isEmpty()
                && level.getBlockState(at).is(Blocks.STONE), "A replaced cauldron still exposed its old storage");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void allFluidPairsSurviveCanisterReloadAtDropletBoundaries(GameTestHelper h) {
        var temperatures = Map.of("hydrogen", 300, "liquid_nitrogen", 77, "helium", 300, "liquid_helium", 4,
                "axion_condensate", 2, "dark_matter", 300, "oxygen", 300);
        var gases = Set.of("hydrogen", "helium", "dark_matter", "oxygen");
        var registries = h.getLevel().registryAccess();
        h.assertTrue(SinguloFluids.ALL.keySet().equals(temperatures.keySet()), "Unexpected set of Singulo fluids");
        for (var id : temperatures.keySet()) {
            var entry = SinguloFluids.ALL.get(id);
            var source = entry.source().get();
            var flowing = entry.flowing().get();
            h.assertTrue(BuiltInRegistries.FLUID.get(Singulo.id(id)) == source
                    && BuiltInRegistries.FLUID.get(Singulo.id("flowing_" + id)) == flowing
                    && source.getFlowing() == flowing && flowing.getSource() == source
                    && source.defaultFluidState().isSource() && !flowing.defaultFluidState().isSource(),
                    "Broken source and flowing pair for " + id);
            var variant = FluidVariant.of(flowing);
            h.assertTrue(variant.equals(FluidVariant.of(source)) && FluidVariantAttributes.getTemperature(variant) == temperatures.get(id)
                    && FluidVariantAttributes.isLighterThanAir(variant) == gases.contains(id)
                    && FluidVariantAttributes.getViscosity(variant, h.getLevel()) == (gases.contains(id) ? 200 : 1000),
                    "Flowing fluid did not resolve to the correct Fabric attributes for " + id);
            for (long amount : new long[]{1, MB - 1, MB}) {
                var items = new SimpleContainer(new ItemStack(SinguloItems.FLUID_CANISTER.get()));
                var port = ContainerItemContext.ofSingleSlot(InventoryStorage.of(items, null).getSlot(0)).find(FluidStorage.ITEM);
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(port.insert(variant, amount, tx) == amount, "Canister refused " + amount + " droplets of " + id);
                    tx.commit();
                }
                var saved = (CompoundTag) items.getItem(0).save(registries);
                var restored = ItemStack.parseOptional(registries, saved);
                var slot = InventoryStorage.of(new SimpleContainer(restored), null).getSlot(0);
                var view = ContainerItemContext.ofSingleSlot(slot).find(FluidStorage.ITEM).nonEmptyViews().iterator().next();
                h.assertTrue(view.getAmount() == amount && variant.equals(view.getResource())
                        && FluidCanisterItem.fluid(restored).getAmount() == amount / MB
                        && FluidCanisterItem.displayFluid(restored).variant().equals(variant),
                        "Reload changed " + amount + " droplets of " + id);
                var tank = new FluidTank(1);
                var empty = FluidUtil.tryEmptyContainer(restored, tank, 1, null, true);
                h.assertTrue(empty.isSuccess() == (amount == MB) && tank.getFluidAmount() == amount / MB
                        && view.getAmount() == amount, "Whole-mB transfer rounded or mutated the original " + id + " canister");
            }
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void electrolyzerViewsDrainOnlyTheirOwnOutput(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, SinguloBlocks.MACHINES.get(MachineType.ELECTROLYZER).get().defaultBlockState());
        var machine = (MachineBlockEntity) level.getBlockEntity(pos);
        // Equal variants and distinct counts make a generic drain(resource) visibly wrong on slots 0 and 2.
        var tag = machine.saveWithoutMetadata(level.registryAccess());
        var tanks = tag.getList("tanks", Tag.TAG_COMPOUND);
        h.assertTrue(tanks.size() == 3, "Electrolyzer needs one input and two output tanks");
        int[] initial = {11, 17, 23};
        for (int i = 0; i < initial.length; i++) {
            tanks.getCompound(i).put("Fluid", new FluidStack(Fluids.WATER, initial[i]).save(level.registryAccess()));
        }
        machine.loadWithComponents(tag, level.registryAccess());
        var water = FluidVariant.of(Fluids.WATER);
        for (var face : new Direction[]{null, Direction.NORTH}) {
            var port = FluidStorage.SIDED.find(level, pos, face);
            h.assertTrue(port != null, "Missing electrolyzer fluid port");
            var views = port.iterator();
            var input = views.next();
            var first = views.next();
            var second = views.next();
            try (var outer = Transaction.openOuter()) {
                h.assertTrue(input.extract(water, MB, outer) == 0, "An input tank extracted a matching product");
                try (var nested = outer.openNested()) {
                    h.assertTrue(second.extract(water, 6 * MB - 1, nested) == 5 * MB,
                            "Second output failed whole-mB extraction");
                    nested.commit();
                }
                h.assertTrue(input.getAmount() == 11 * MB && first.getAmount() == 17 * MB && second.getAmount() == 18 * MB,
                        "A view drained a different tank on face " + face);
                if (face != null) outer.commit();
            }
            h.assertTrue(second.getAmount() == (face == null ? 23 : 18) * MB,
                    "Nested extraction ignored the outer transaction");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void vaultProxyKeepsLongCountsAndToolIdentity(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, SinguloBlocks.HORIZON_VAULT.get().defaultBlockState());
        var vault = (HorizonVaultBlockEntity) level.getBlockEntity(pos);
        var tool = new ItemStack(Items.DIAMOND_PICKAXE);
        tool.set(DataComponents.CUSTOM_NAME, Component.literal("Vault tool"));
        for (int i = 0; i < 2; i++) {
            h.assertTrue(ItemHandlerHelper.insertItemStacked(vault.items(), tool.copy(), false).isEmpty(),
                    "A matching unstackable tool could not top up the vault");
        }
        var different = new ItemStack(Items.DIAMOND_PICKAXE);
        h.assertTrue(!ItemHandlerHelper.insertItemStacked(vault.items(), different, false).isEmpty() && vault.count() == 2,
                "Vault ignored the tool's components");
        var tag = vault.saveWithoutMetadata(level.registryAccess());
        tag.putLong("count", Long.MAX_VALUE - 2);
        vault.loadWithComponents(tag, level.registryAccess());
        ForeignStorageChecks.verifyVaultProxy(h, vault, ItemVariant.of(tool));
        var saved = vault.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(saved.getLong("count") == Long.MAX_VALUE && ItemStack.matches(vault.type(), tool),
                "Vault overflowed or changed identity when saved at its limit");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void turbineRequiresRoomForTheDoseAndMatchingEmptyCartridge(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, SinguloBlocks.CRYOGENIC_TURBINE.get().defaultBlockState());
        var turbine = (CryogenicTurbineBlockEntity) level.getBlockEntity(pos);
        turbine.energy().setEnergy(turbine.energy().getMaxEnergyStored());
        Runnable tick = () -> CryogenicTurbineBlockEntity.serverTick(level, pos, turbine.getBlockState(), turbine);
        var tank = turbine.tank();
        var slots = turbine.items();
        var items = ItemStorage.SIDED.find(level, pos, Direction.UP);
        var fluids = FluidStorage.SIDED.find(level, pos, Direction.WEST);
        var nitrogen = SinguloFluids.get("liquid_nitrogen");
        int dose = CoolantCartridges.AMOUNT;
        var tagged = new FluidStack(FluidVariant.of(nitrogen, DataComponentPatch.builder()
                .set(DataComponents.CUSTOM_NAME, Component.literal("Other coolant")).build()), 47);
        var first = new ItemStack(CoolantCartridges.filled());
        first.set(DataComponents.CUSTOM_NAME, Component.literal("Batch A"));
        first.set(DataComponents.MAX_STACK_SIZE, 99);
        var next = first.copy();
        next.set(DataComponents.CUSTOM_NAME, Component.literal("Batch B"));
        var firstEmpty = first.transmuteCopy(CoolantCartridges.empty());
        var nextEmpty = next.transmuteCopy(CoolantCartridges.empty());
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(fluids.insert(tagged.variant(), 47 * MB, tx) == 47 * MB
                    && items.insert(ItemVariant.of(first), 1, tx) == 1, "Cannot setup turbine through automation");
            tx.commit();
        }
        tick.run();
        h.assertTrue(FluidStack.matches(tank.getFluidInTank(0), tagged) && ItemStack.matches(first, slots.getStackInSlot(0))
                        && slots.getStackInSlot(1).isEmpty(), "Incompatible coolant consumed the cartridge");
        h.assertTrue(FluidStack.matches(tank.drain(tagged, FluidAction.EXECUTE), tagged), "Cannot clear the tagged coolant");
        tick.run();
        h.assertTrue(FluidStack.matches(tank.getFluidInTank(0), new FluidStack(nitrogen, dose))
                        && slots.getStackInSlot(0).isEmpty() && ItemStack.matches(firstEmpty, slots.getStackInSlot(1)),
                "Turbine lost the dose or the empty cartridge's components");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(items.insert(ItemVariant.of(next), 2, tx) == 2, "Cannot insert the second batch");
            tx.commit();
        }
        tick.run();
        h.assertTrue(tank.getFluidInTank(0).getAmount() == dose && ItemStack.matches(firstEmpty, slots.getStackInSlot(1))
                        && ItemStack.matches(next.copyWithCount(2), slots.getStackInSlot(0)),
                "A different label on the return stack lost a cartridge");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(items.extract(ItemVariant.of(firstEmpty), 1, tx) == 1, "Cannot remove the first return");
            tx.commit();
        }
        slots.setStackInSlot(1, nextEmpty.copyWithCount(98));
        try (var tx = Transaction.openOuter()) {
            tick.run();
            h.assertTrue(tank.getFluidInTank(0).getAmount() == 2 * dose && ItemStack.matches(next, slots.getStackInSlot(0))
                            && ItemStack.matches(nextEmpty.copyWithCount(99), slots.getStackInSlot(1)),
                    "A matching cartridge did not stack to its component limit");
        }
        h.assertTrue(tank.getFluidInTank(0).getAmount() == dose && ItemStack.matches(next.copyWithCount(2), slots.getStackInSlot(0))
                        && ItemStack.matches(nextEmpty.copyWithCount(98), slots.getStackInSlot(1)),
                "Aborting the exchange did not restore both slots and the tank");
        tick.run();
        tick.run();
        h.assertTrue(tank.getFluidInTank(0).getAmount() == 2 * dose && ItemStack.matches(next, slots.getStackInSlot(0))
                        && ItemStack.matches(nextEmpty.copyWithCount(99), slots.getStackInSlot(1)),
                "A full outlet did not stop the next cartridge");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void cartridgesKeepLabelsAndRejectModifiedFluids(GameTestHelper h) {
        var label = Component.literal("Coolant batch");
        var patch = DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME, label).build();
        for (var id : new String[]{"liquid_nitrogen", "liquid_helium"}) {
            boolean nitrogen = id.equals("liquid_nitrogen");
            long dose = MB * (nitrogen ? CoolantCartridges.AMOUNT : CoolantCartridges.HELIUM_AMOUNT);
            var original = new ItemStack(CoolantCartridges.empty());
            original.set(DataComponents.CUSTOM_NAME, label);
            var inventory = new SimpleContainer(original.copy());
            var port = ContainerItemContext.ofSingleSlot(InventoryStorage.of(inventory, null).getSlot(0)).find(FluidStorage.ITEM);
            var fluid = SinguloFluids.get(id);
            var pure = FluidVariant.of(fluid);
            var modified = FluidVariant.of(fluid, patch);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(modified, dose, tx) == 0 && port.insert(pure, dose - 1, tx) == 0,
                        "Cartridge destroyed a fluid component or accepted part of a dose");
                h.assertTrue(port.insert(pure, dose, tx) == dose && port.extract(modified, dose, tx) == 0
                        && port.extract(pure, dose - 1, tx) == 0, "Cartridge permitted a mismatched drain");
                tx.commit();
            }
            var filled = inventory.getItem(0);
            h.assertTrue(filled.is(nitrogen ? CoolantCartridges.filled() : CoolantCartridges.helium())
                    && label.equals(filled.get(DataComponents.CUSTOM_NAME)), "Filling discarded the cartridge label");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.extract(pure, dose, tx) == dose, "Cartridge would not release its full dose");
                tx.commit();
            }
            h.assertTrue(ItemStack.matches(inventory.getItem(0), original), "Emptying changed the labelled cartridge");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void containerOverflowAndCreativeHandsRespectOwnership(GameTestHelper h) {
        var hand = InteractionHand.MAIN_HAND;
        var tank = new FluidTank(1000);
        var water = new FluidStack(Fluids.WATER, 1000);
        tank.setFluid(water.copy());
        var survival = h.makeMockPlayer(GameType.SURVIVAL);
        var inventory = survival.getInventory().items;
        for (int i = 0; i < inventory.size(); i++) inventory.set(i, new ItemStack(Items.STONE, 64));
        survival.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STONE, 64));
        var two = new ItemStack(SinguloItems.FLUID_CANISTER.get(), 2);
        survival.setItemInHand(hand, two.copy());
        h.assertTrue(!FluidUtil.interactWithFluidHandler(survival, hand, tank)
                && FluidStack.matches(water, tank.getFluid()) && ItemStack.matches(two, survival.getItemInHand(hand)),
                "A full inventory consumed water or spilled the changed canister");
        var creative = h.makeMockPlayer(GameType.CREATIVE);
        creative.getAbilities().instabuild = true;
        creative.setItemInHand(hand, two.copy());
        h.assertTrue(FluidUtil.interactWithFluidHandler(creative, hand, tank) && tank.isEmpty()
                && ItemStack.matches(two, creative.getItemInHand(hand)),
                "Creative filling changed the held canisters or left the tank untouched");
        var filled = FluidCanisterItem.filled(two, water);
        creative.setItemInHand(hand, filled.copy());
        h.assertTrue(FluidUtil.interactWithFluidHandler(creative, hand, tank)
                && FluidStack.matches(water, tank.getFluid()) && ItemStack.matches(filled, creative.getItemInHand(hand))
                && creative.getInventory().items.stream().filter(stack -> !stack.isEmpty()).count() == 1,
                "Creative emptying consumed or duplicated the container");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void creativeSinkCanDiscardOnlyTheFinalDroplet(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, SinguloBlocks.CREATIVE_FLUID_TRASH.get().defaultBlockState());
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var hand = InteractionHand.MAIN_HAND;
        var inventory = new SimpleContainer(new ItemStack(SinguloItems.FLUID_CANISTER.get()));
        var slot = InventoryStorage.of(inventory, null).getSlot(0);
        var storage = ContainerItemContext.ofSingleSlot(slot).find(FluidStorage.ITEM);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(storage.insert(FluidVariant.of(Fluids.WATER), 1, tx) == 1, "Failed to prepare a single droplet");
            tx.commit();
        }
        var partial = inventory.getItem(0);
        player.setItemInHand(hand, partial.copy());
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(FluidUtil.interactWithFluidHandler(player, hand, level, pos, Direction.UP)
                    && FluidCanisterItem.displayFluid(player.getItemInHand(hand)).isEmpty(),
                    "The dedicated sink could not remove a final droplet");
        }
        h.assertTrue(ItemStack.matches(partial, player.getItemInHand(hand)), "Aborted disposal consumed a droplet");
        h.assertTrue(FluidUtil.interactWithFluidHandler(player, hand, level, pos, Direction.UP)
                && ItemStack.matches(player.getItemInHand(hand), new ItemStack(SinguloItems.FLUID_CANISTER.get())),
                "Disposal left an unusable component on the empty canister");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void manualRuinInventoriesStayClosedToUnsidedLookups(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        var blocks = new net.minecraft.world.level.block.Block[]{
                SinguloBlocks.RUIN_CACHE.get(), SinguloBlocks.SEALED_CONTAINERS.getFirst().get()};
        for (var block : blocks) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            h.assertTrue(level.getBlockEntity(pos) instanceof net.minecraft.world.WorldlyContainer,
                    "Ruin inventory was not placed");
            for (var side : new Direction[]{null, Direction.DOWN}) {
                var storage = ItemStorage.SIDED.find(level, pos, side);
                var handler = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, pos, side);
                h.assertTrue(storage != null && !storage.iterator().hasNext() && handler != null && handler.getSlots() == 0,
                        "An automation lookup exposed a manual ruin inventory on side " + side);
            }
            pos = pos.east();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void addingAPipeInletDoesNotKeepAbortedReservations(GameTestHelper h) {
        var level = h.getLevel();
        var start = h.absolutePos(ORIGIN);
        var pipe = SinguloBlocks.FLUID_PIPE.get();
        for (int i = 0; i < 3; i++) level.setBlockAndUpdate(start.east(i), pipe.defaultBlockState());
        level.setBlockAndUpdate(start.east(3), SinguloBlocks.CREATIVE_FLUID_TRASH.get().defaultBlockState());
        var first = FluidStorage.SIDED.find(level, start, Direction.NORTH);
        var middle = FluidStorage.SIDED.find(level, start.east(), Direction.NORTH);
        var water = FluidVariant.of(Fluids.WATER);
        long capacity = pipe.capacity() * 5 * MB;
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(first.insert(water, MB, tx) == MB, "The pipe could not reserve its first committed mB");
            tx.commit();
        }
        try (var outer = Transaction.openOuter()) {
            try (var child = outer.openNested()) {
                h.assertTrue(first.insert(water, capacity, child) == capacity - MB,
                        "The original pipe run exceeded or lost its five-tick budget");
                child.commit();
            }
            // The first query on a run interior promotes it to an inlet and rebuilds the pipe network.
            h.assertTrue(middle.insert(water, MB, outer) == 0, "A new inlet bypassed an exhausted outlet");
        }
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(first.insert(water, capacity, tx) == capacity - MB,
                    "The rebuilt pipe retained a cancelled transfer or forgot a committed transfer");
            tx.commit();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void splittingAndRebuildingCableRestoresOnlyCommittedUsage(GameTestHelper h) {
        var level = h.getLevel();
        var start = h.absolutePos(ORIGIN);
        var fast = SinguloBlocks.SUPERCONDUCTING_CABLE.get();
        var slow = SinguloBlocks.COPPER_WIRE.get();
        level.setBlockAndUpdate(start, fast.defaultBlockState());
        level.setBlockAndUpdate(start.east(), slow.defaultBlockState());
        level.setBlockAndUpdate(start.east(2), fast.defaultBlockState());
        level.setBlockAndUpdate(start.east(3), SinguloBlocks.SMES_CELL.get().defaultBlockState()
                .setValue(AbstractMachineBlock.FACING, Direction.EAST));
        var cell = (SmesCellBlockEntity) level.getBlockEntity(start.east(3));
        var first = EnergyStorage.SIDED.find(level, start, Direction.NORTH);
        var middle = EnergyStorage.SIDED.find(level, start.east(), Direction.NORTH);
        long limit = slow.capacity();
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(first.insert(limit / 2, tx) > 0, "Could not establish committed copper usage");
            tx.commit();
        }
        int committed = cell.energy().getEnergyStored();
        long remaining;
        try (var tx = Transaction.openOuter()) {
            remaining = first.insert(limit, tx);
            h.assertTrue(remaining > 0 && remaining < limit, "Copper was not the limiting cable");
        }
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(first.insert(limit / 8, outer) > 0 && middle.insert(limit / 8, outer) > 0,
                    "Could not split the occupied run by opening the middle inlet");
        }
        h.assertTrue(cell.energy().getEnergyStored() == committed, "A cancelled split transfer charged the SMES");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(first.insert(limit, tx) == remaining,
                    "Splitting the run dropped the copper wire's previously committed usage");
            ((CableBlockEntity) level.getBlockEntity(start)).invalidateNetwork();
            h.assertTrue(middle.insert(limit, tx) == 0, "Rebuilding the cable let it double-spend the same budget");
        }
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(cell.energy().getEnergyStored() == committed && first.insert(limit, tx) == remaining,
                    "Rebuilding a cable retained an aborted charge or erased its previous usage");
            tx.commit();
        }
        h.succeed();
    }

    /** A mod's network connector can change its target without updating the block or its neighbors. */
    private static final class Connector {
        private static final Map<BlockEntity, Connector> PORTS = new IdentityHashMap<>();
        static {
            ItemStorage.SIDED.registerFallback((w, p, s, be, face) -> {
                var port = PORTS.get(be);
                return port == null ? null : port.exposedItems;
            });
            FluidStorage.SIDED.registerFallback((w, p, s, be, face) -> {
                var port = PORTS.get(be);
                if (port == null) return null;
                port.lookups++;
                var callback = port.onLookup;
                port.onLookup = null;
                if (callback != null) callback.run();
                return port.exposed.get();
            });
        }
        final SimpleEnergyStorage battery = new SimpleEnergyStorage(1024, 1024, 0);
        final SingleFluidStorage fluid = SingleFluidStorage.withFixedCapacity(5000 * MB, () -> {});
        Supplier<Storage<FluidVariant>> exposed = () -> fluid;
        Runnable onLookup;
        int lookups;
        final InventoryStorage items;
        Storage<ItemVariant> exposedItems;
        Connector(int seed) {
            items = InventoryStorage.of(new SimpleContainer(new ItemStack(Items.IRON_INGOT, seed)), null);
            exposedItems = items;
            try (var tx = Transaction.openOuter()) {
                fluid.insert(FluidVariant.of(Fluids.WATER), seed * MB, tx);
                tx.commit();
            }
        }
        void attach(BlockEntity be) {
            PORTS.put(be, this);
            ForeignStorageChecks.SwitchableBattery.attach(be, battery);
        }
        static void detach(BlockEntity be) {
            PORTS.remove(be);
            ForeignStorageChecks.SwitchableBattery.detach(be);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void capsuleAndNativeTankShareCommitAndRollback(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, Blocks.BEEHIVE.defaultBlockState());
        var be = level.getBlockEntity(pos);
        var connector = new Connector(0);
        var actor = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "CapsuleCarrier"));
        var hand = InteractionHand.OFF_HAND;
        var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
        var full = FluidCapsuleItem.pack(new ItemStack(SinguloItems.FLUID_CAPSULE.get()), new FluidStack(Fluids.WATER, 1_000));
        var capsule = full.copy();
        actor.setItemInHand(hand, capsule);
        var click = new UseOnContext(actor, hand, hit);
        var observed = new AtomicReference<>(ItemStack.EMPTY);
        var tank = SingleFluidStorage.withFixedCapacity(1_000 * MB, () -> observed.set(actor.getItemInHand(hand).copy()));
        connector.exposed = () -> tank;
        connector.attach(be);
        try {
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(capsule.getItem().useOn(click).consumesAction() && tank.getAmount() == 1_000 * MB
                                && FluidCapsuleItem.fluid(capsule).isEmpty() && observed.get().isEmpty(),
                        "A tentative pour committed early or changed only one side");
            }
            h.assertTrue(tank.getAmount() == 0 && ItemStack.matches(full, actor.getItemInHand(hand)) && observed.get().isEmpty(),
                    "Cancelling a pour did not restore the full capsule and its stack limit");

            // The connector changes network as the old tank simulates the offer.
            var partial = SingleFluidStorage.withFixedCapacity(325 * MB, () -> observed.set(actor.getItemInHand(hand).copy()));
            connector.exposed = () -> new FilteringStorage<>(tank) {
                @Override protected boolean canInsert(FluidVariant resource) {
                    connector.exposed = () -> partial;
                    return true;
                }
            };
            h.assertTrue(capsule.getItem().useOn(click).consumesAction() && tank.getAmount() == 0 && partial.getAmount() == 325 * MB,
                    "The capsule poured into the previous network");
            h.assertTrue(FluidCapsuleItem.fluid(capsule).getAmount() == 675 && ItemStack.matches(observed.get(), capsule),
                    "A final commit listener could copy the capsule before its fluid was debited");
        } finally {
            Connector.detach(be);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void fluidViewsExpireOnlyAfterTheLastFractionalProbe(GameTestHelper h) {
        ForeignStorageChecks.verifyFluidViewLifetime(h);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void unslottedNetworkUsesOneStockPassAndOneOffer(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, Blocks.BEEHIVE.defaultBlockState());
        level.setBlockAndUpdate(pos.north(), SinguloBlocks.ANDROID_WORK_CONSOLE.get().defaultBlockState());
        var be = level.getBlockEntity(pos);
        var connector = new Connector(1);
        connector.exposed = () -> null;
        connector.attach(be);
        try {
            ForeignStorageChecks.verifyUnslotted(h, pos, storage -> connector.exposedItems = storage);
        } finally {
            Connector.detach(be);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void switchingNetworksRefreshesItemFluidAndEnergyFaces(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos, Blocks.BEEHIVE.defaultBlockState());
        var be = level.getBlockEntity(pos);
        var first = new Connector(11);
        var next = new Connector(23);
        first.attach(be);
        try {
            level.setBlockAndUpdate(pos.north(), SinguloBlocks.ANDROID_WORK_CONSOLE.get().defaultBlockState());
            level.setBlockAndUpdate(pos.south(), SinguloBlocks.FLUID_PUMP.get().defaultBlockState());
            level.setBlockAndUpdate(pos.west(), SinguloBlocks.SUPERCONDUCTING_CABLE.get().defaultBlockState());
            var console = (WorkConsoleBlockEntity) level.getBlockEntity(pos.north());
            var pump = (FluidPumpBlockEntity) level.getBlockEntity(pos.south());
            first.onLookup = () -> {
                int before = first.lookups;
                h.assertTrue(pump.energy().receiveEnergy(1000, true) == 0 && first.lookups == before,
                        "Intake lookup recursively inspected the same pump");
            };
            pump.energy().receiveEnergy(1000, true);
            h.assertTrue(first.onLookup == null, "Pump did not query its native intake");
            var ingot = new ItemStack(Items.IRON_INGOT);
            var outlet = FluidStorage.SIDED.find(level, pos.south(), Direction.UP);
            var cable = EnergyStorage.SIDED.find(level, pos.west(), Direction.NORTH);
            h.assertTrue(ItemCount.get(console.stock(), ingot) == 11 && outlet.iterator().next().getAmount() == 11 * MB,
                    "Initial item or fluid provider missing");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(cable.insert(37, tx) == 37, "Initial battery was not charged");
                tx.commit();
            }
            next.attach(be);
            h.assertTrue(ItemCount.get(console.stock(), ingot) == 23 && outlet.iterator().next().getAmount() == 23 * MB,
                    "A cached item or fluid face still exposed the previous network");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(cable.insert(49, tx) == 49, "The second network rejected a valid offer");
                tx.commit();
            }
            h.assertTrue(first.battery.getAmount() == 37 && next.battery.getAmount() == 49,
                    "The cable kept charging a disconnected network");
            var items = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
            var fluid = Capabilities.get(level, Capabilities.FluidHandler.BLOCK, pos, Direction.SOUTH);
            var power = Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, pos, Direction.WEST);
            next.exposed = () -> new FilteringStorage<>(next.fluid) {
                @Override protected boolean canExtract(FluidVariant resource) {
                    if (!be.isRemoved()) level.removeBlockEntity(pos);
                    return true;
                }
            };
            var player = h.makeMockPlayer(GameType.SURVIVAL);
            var hand = InteractionHand.MAIN_HAND;
            var empty = new ItemStack(SinguloItems.FLUID_CANISTER.get());
            player.setItemInHand(hand, empty.copy());
            var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
            var use = FluidUtil.useExternalTank(player.getItemInHand(hand), new UseOnContext(player, hand, hit));
            h.assertTrue(be.isRemoved() && !use.consumesAction() && ItemStack.matches(empty, player.getItemInHand(hand))
                    && next.fluid.getAmount() == 23 * MB, "Manual transfer committed against a disconnected tank");
            h.assertTrue(items.extractItem(0, 1, false).isEmpty() && fluid.drain(1, FluidAction.EXECUTE).isEmpty()
                    && power.receiveEnergy(1, false) == 0 && next.battery.getAmount() == 49
                    && next.fluid.getAmount() == 23 * MB && next.items.getSlot(0).getAmount() == 23,
                    "A removed connector still transferred resources");
        } finally {
            Connector.detach(be);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pumpingUsesTheNetworkSelectedAfterDrawingFluid(GameTestHelper h) {
        checkPumpConnector(h, h.absolutePos(ORIGIN), false);
        checkPumpConnector(h, h.absolutePos(ORIGIN.east(3)), true);
        h.succeed();
    }

    /** Simulate a neighbor removing the source in its final-commit callback. */
    private static ItemStack removeAndCollect(GameTestHelper h, BlockPos pos) {
        var level = h.getLevel();
        var state = level.getBlockState(pos);
        var drop = Block.getDrops(state, level, pos, level.getBlockEntity(pos)).stream()
                .filter(item -> item.is(state.getBlock().asItem())).findFirst().orElseThrow();
        h.assertTrue(level.removeBlock(pos, false), "Could not remove the source in the callback");
        return drop;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void closingCallbacksLeaveFluidAndPowerForTheNextTransfer(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos.north(), SinguloBlocks.CONTAINMENT_TANK.get().defaultBlockState());
        level.setBlockAndUpdate(pos.south(), SinguloBlocks.CONTAINMENT_TANK.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), SinguloBlocks.SMES_CELL.get().defaultBlockState()
                .setValue(AbstractMachineBlock.FACING, Direction.WEST));
        level.setBlockAndUpdate(pos, SinguloBlocks.FLUID_PUMP.get().defaultBlockState());
        var source = (ContainmentTankBlockEntity) level.getBlockEntity(pos.north());
        var sink = (ContainmentTankBlockEntity) level.getBlockEntity(pos.south());
        var battery = (SmesCellBlockEntity) level.getBlockEntity(pos.east());
        var pump = (FluidPumpBlockEntity) level.getBlockEntity(pos);
        var outlet = (FluidOutlet.Tank) source.tank();
        outlet.fill(ContainmentTankBlockEntity.darkMatter(11), FluidAction.EXECUTE);
        battery.energy().setEnergy(1_000_000);

        // Use native machines for both endpoints. A guard on an external adapter
        // alone would still allow these immediate transfers during a close callback.
        var phases = new ArrayList<Transaction.Lifecycle>();
        Runnable retry = () -> {
            phases.add(Transaction.getLifecycle());
            h.assertTrue(TransferScope.closing() && TransferScope.deferExternalCommits() == null,
                    "Started a transaction during " + Transaction.getLifecycle());
            h.assertTrue(pump.energy().receiveEnergy(1_000_000, false) == 0
                            && pump.outlet(Direction.UP).drain(1, FluidAction.EXECUTE).isEmpty(),
                    "The pump transferred during " + Transaction.getLifecycle());
            outlet.pushTo(sink.tank());
            h.assertTrue(source.amount() == 11 && sink.amount() == 0 && battery.energy().getEnergyStored() == 1_000_000,
                    "A close callback changed a tank or charged the battery");
        };
        var trigger = SingleFluidStorage.withFixedCapacity(MB, retry);
        try (var tx = Transaction.openOuter()) {
            trigger.insert(FluidVariant.of(Fluids.WATER), MB, tx);
            tx.addCloseCallback((closed, result) -> retry.run());
            tx.commit();
        }
        h.assertTrue(phases.equals(java.util.List.of(Transaction.Lifecycle.CLOSING, Transaction.Lifecycle.OUTER_CLOSING))
                        && !TransferScope.closing(), "Did not leave both callback phases cleanly");

        var pulled = pump.outlet(Direction.UP).drain(1, FluidAction.EXECUTE);
        h.assertTrue(pulled.getAmount() == 1 && battery.energy().getEnergyStored() < 1_000_000,
                "The next powered withdrawal was blocked");
        pump.energy().receiveEnergy(1_000_000, false);
        h.assertTrue(source.amount() == 0 && sink.amount() == 10, "The next pump delivery was blocked");
        outlet.fill(pulled, FluidAction.EXECUTE);
        outlet.pushTo(sink.tank());
        h.assertTrue(source.amount() == 0 && sink.amount() == 11, "The tank could not eject after a close callback");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void finalTankCommitSeesOnlyUndeliveredFluid(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos.south(), Blocks.BEEHIVE.defaultBlockState());
        var output = level.getBlockEntity(pos.south());
        var drop = new AtomicReference<ItemStack>();
        var sink = SingleFluidStorage.withFixedCapacity(5 * MB, () -> drop.set(removeAndCollect(h, pos)));
        var connector = new Connector(1);
        connector.exposed = () -> sink;
        connector.attach(output);
        try {
            level.setBlockAndUpdate(pos, SinguloBlocks.CONTAINMENT_TANK.get().defaultBlockState());
            var tank = (ContainmentTankBlockEntity) level.getBlockEntity(pos);
            h.assertTrue(tank.tank().fill(ContainmentTankBlockEntity.darkMatter(11), FluidAction.EXECUTE) == 11,
                    "Dark matter fixture did not fit");
            MultiblockPortBlockEntity.pushFluids(level, pos.south(), Direction.NORTH, tank.tank());
            h.assertTrue(sink.getAmount() == 5 * MB && drop.get() != null
                            && drop.get().getOrDefault(SinguloComponents.DARK_MATTER.get(), 0) == 6,
                    "The dropped tank still contained the delivered dark matter");
        } finally {
            Connector.detach(output);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void finalPumpCommitSeesOnlyUndeliveredFluid(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos.north(), Blocks.BEEHIVE.defaultBlockState());
        level.setBlockAndUpdate(pos.south(), Blocks.BEEHIVE.defaultBlockState());
        var intake = level.getBlockEntity(pos.north());
        var output = level.getBlockEntity(pos.south());
        var source = new Connector(11);
        var destination = new Connector(1);
        var drop = new AtomicReference<ItemStack>();
        var sink = SingleFluidStorage.withFixedCapacity(5 * MB, () -> drop.set(removeAndCollect(h, pos)));
        // The initial quote accepts 11 mB. The connector changes to a smaller tank after drawing.
        destination.exposed = () -> source.fluid.getAmount() == 0 ? sink : destination.fluid;
        source.attach(intake);
        destination.attach(output);
        try {
            level.setBlockAndUpdate(pos, SinguloBlocks.FLUID_PUMP.get().defaultBlockState());
            var pump = (FluidPumpBlockEntity) level.getBlockEntity(pos);
            h.assertTrue(pump.energy().receiveEnergy(1_000_000, false) > 0 && source.fluid.getAmount() == 0
                            && sink.getAmount() == 5 * MB && drop.get() != null,
                    "The pump did not make a partial delivery");
            var data = drop.get().get(DataComponents.BLOCK_ENTITY_DATA);
            h.assertTrue(data != null && data.copyTag().getCompound("pending").getInt("amount") == 6,
                    "The dropped pump still contained the delivered water");
        } finally {
            Connector.detach(intake);
            Connector.detach(output);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void finalPowerCommitCannotDuplicateAWithdrawal(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(ORIGIN);
        level.setBlockAndUpdate(pos.north(), Blocks.BEEHIVE.defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.BARREL.defaultBlockState());
        var intake = level.getBlockEntity(pos.north());
        var port = level.getBlockEntity(pos.east());
        var source = new Connector(11);
        var drop = new AtomicReference<ItemStack>();
        var battery = new SimpleEnergyStorage(1000, 1000, 1000) {
            @Override protected void onFinalCommit() {
                if (getAmount() < 1000) drop.set(removeAndCollect(h, pos));
            }
        };
        try (var tx = Transaction.openOuter()) {
            battery.insert(1000, tx);
            tx.commit();
        }
        source.attach(intake);
        ForeignStorageChecks.SwitchableBattery.attach(port, battery);
        try {
            level.setBlockAndUpdate(pos, SinguloBlocks.FLUID_PUMP.get().defaultBlockState());
            var pump = (FluidPumpBlockEntity) level.getBlockEntity(pos);
            var water = pump.outlet(Direction.UP).drain(11, FluidAction.EXECUTE);
            h.assertTrue(water.getAmount() == 11 && source.fluid.getAmount() == 0 && drop.get() != null,
                    "The pump did not bill the external power source");
            var data = drop.get().get(DataComponents.BLOCK_ENTITY_DATA);
            h.assertTrue(data == null || !data.copyTag().contains("pending"),
                    "The dropped pump still contained the withdrawn water");
        } finally {
            ForeignStorageChecks.SwitchableBattery.detach(port);
            Connector.detach(intake);
        }
        h.succeed();
    }

    private static void checkPumpConnector(GameTestHelper h, BlockPos pos, boolean pipe) {
        var level = h.getLevel();
        var end = pos.south(pipe ? 2 : 1);
        level.setBlockAndUpdate(pos.north(), Blocks.BEEHIVE.defaultBlockState());
        level.setBlockAndUpdate(end, Blocks.BEEHIVE.defaultBlockState());
        var intake = level.getBlockEntity(pos.north());
        var output = level.getBlockEntity(end);
        var source = new Connector(11);
        var old = new Connector(1);
        var live = new Connector(2);
        old.exposed = () -> source.fluid.getAmount() == 0 ? live.fluid : old.fluid;
        source.attach(intake);
        old.attach(output);
        try {
            level.setBlockAndUpdate(pos, SinguloBlocks.FLUID_PUMP.get().defaultBlockState());
            if (pipe) level.setBlockAndUpdate(pos.south(), SinguloBlocks.FLUID_PIPE.get().defaultBlockState());
            else checkPumpPayment(h, pos, source);
            var power = EnergyStorage.SIDED.find(level, pos, Direction.WEST);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(power.insert(1_000_000, tx) > 0 && source.fluid.getAmount() == 0
                        && old.fluid.getAmount() == MB && live.fluid.getAmount() == 13 * MB,
                        "The pump sent water to a disconnected network, pipe=" + pipe);
            }
            h.assertTrue(source.fluid.getAmount() == 11 * MB && old.fluid.getAmount() == MB && live.fluid.getAmount() == 2 * MB,
                    "Aborting the pump did not restore both ends, pipe=" + pipe);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(power.insert(1_000_000, tx) > 0, "The pump lost its budget on abort, pipe=" + pipe);
                tx.commit();
            }
            h.assertTrue(source.fluid.getAmount() == 0 && old.fluid.getAmount() == MB && live.fluid.getAmount() == 13 * MB,
                    "Committing the pump changed the wrong network, pipe=" + pipe);
        } finally {
            Connector.detach(intake);
            Connector.detach(output);
        }
    }

    private static void checkPumpPayment(GameTestHelper h, BlockPos pos, Connector source) {
        var level = h.getLevel();
        level.setBlockAndUpdate(pos.east(), Blocks.BARREL.defaultBlockState());
        var port = level.getBlockEntity(pos.east());
        var old = new SimpleEnergyStorage(1000, 1000, 1000);
        var live = new SimpleEnergyStorage(1000, 1000, 1000);
        try (var tx = Transaction.openOuter()) {
            old.insert(1000, tx);
            live.insert(1000, tx);
            tx.commit();
        }
        ForeignStorageChecks.SwitchableBattery.select(port, () -> source.fluid.getAmount() == 0 ? live : old);
        try {
            var outlet = FluidStorage.SIDED.find(level, pos, Direction.UP);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(outlet.extract(FluidVariant.of(Fluids.WATER), 11 * MB, tx) == 11 * MB
                        && source.fluid.getAmount() == 0 && old.getAmount() == 1000 && live.getAmount() < 1000,
                        "The pump billed a disconnected power source after drawing water");
            }
            h.assertTrue(source.fluid.getAmount() == 11 * MB && live.getAmount() == 1000,
                    "Aborting a withdrawal failed to restore the water and payment");
        } finally {
            ForeignStorageChecks.SwitchableBattery.detach(port);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void neighborUpdatesRefreshChangedFacesWithoutReplacingBlocks(GameTestHelper h) {
        var level = h.getLevel();
        var cablePos = h.absolutePos(ORIGIN);
        var pos = cablePos.east();
        level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
        var barrel = level.getBlockEntity(pos);
        var original = new SimpleEnergyStorage(1024, 1024, 0);
        var replacement = new SimpleEnergyStorage(1024, 1024, 0);
        ForeignStorageChecks.SwitchableBattery.attach(barrel, original);
        try {
            level.setBlockAndUpdate(cablePos, SinguloBlocks.SUPERCONDUCTING_CABLE.get().defaultBlockState());
            var cable = EnergyStorage.SIDED.find(level, cablePos, Direction.NORTH);
            int[] notifications = {0};
            var cache = BlockCapabilityCache.create(Capabilities.EnergyStorage.BLOCK, level, pos, Direction.WEST,
                    () -> true, () -> {
                        notifications[0]++;
                        Capabilities.invalidate(level, pos);
                    });
            h.assertTrue(cache.getCapability() != null && EnergyStorage.SIDED.find(level, pos, Direction.EAST) == null,
                    "The external battery exposed the wrong face");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(cable.insert(37, tx) == 37, "The external battery did not receive the initial offer");
                tx.commit();
            }
            ForeignStorageChecks.SwitchableBattery.detach(barrel);
            level.updateNeighborsAt(pos, Blocks.BARREL);
            h.assertTrue(cache.getCapability() == null && notifications[0] == 1, "Closing the face did not invalidate exactly once");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(cable.insert(49, tx) == 0, "A cached cable still delivered through a closed face");
                tx.commit();
            }
            ForeignStorageChecks.SwitchableBattery.attach(barrel, replacement);
            level.updateNeighborsAtExceptFromFacing(pos, Blocks.BARREL, Direction.EAST);
            h.assertTrue(cache.getCapability() != null && notifications[0] == 2, "An absent face was cached after reopening");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(cable.insert(49, tx) == 49, "The cable did not find the replacement battery");
                tx.commit();
            }
            h.assertTrue(level.getBlockEntity(pos) == barrel && original.getAmount() == 37 && replacement.getAmount() == 49,
                    "Changing a single face duplicated a charge or wrote to the old target");
        } finally {
            ForeignStorageChecks.SwitchableBattery.detach(barrel);
        }
        h.succeed();
    }
}
