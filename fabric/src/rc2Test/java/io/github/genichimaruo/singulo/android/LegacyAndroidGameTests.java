package io.github.genichimaruo.singulo.android;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity;
import io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkLinkedBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkLocationCardItem;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import io.github.genichimaruo.singulo.platform.EntityData;
import io.github.genichimaruo.singulo.platform.capabilities.Capabilities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

/** Exercise the old five-slot station and the experiment's separate in-flight cargo envelope. */
public final class LegacyAndroidGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void oldStationAndWorkerReturnPhysicalCargoExactlyOnce(GameTestHelper h) {
        var level = h.getLevel();
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "CargoOwner"),
                ClientInformation.createDefault());
        var relative = new BlockPos(1, 1, 1);
        h.setBlock(relative, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = h.getBlockEntity(relative);
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level);
        var controller = new CompoundTag();
        controller.putUUID("owner", player.getUUID());
        controller.putUUID("android0", worker.getUUID());
        controller.putInt("delay0", 27);
        controller.putInt("energy", 103_400);
        var items = new CompoundTag();
        items.putInt("Size", 5);
        var entries = new ListTag();
        entries.add(slot("android_memory_blade", 0, 1));
        entries.add(slot("android_kit", 1, 3));
        items.put("Items", entries);
        controller.put("items", items);
        station.loadWithComponents(controller, level.registryAccess());
        h.assertTrue(player.getUUID().equals(station.owner()) && station.manages(worker.getUUID())
                && station.energy().getEnergyStored() == 103_400
                && station.items().getStackInSlot(0).is(BuiltInRegistries.ITEM.get(Singulo.id("android_memory_blade")))
                && station.items().getStackInSlot(1).getCount() == 3
                && station.saveWithoutMetadata(level.registryAccess()).getInt("delay0") == 27, "Old station lost state");

        var tag = new CompoundTag();
        tag.putUUID("owner", player.getUUID());
        tag.putBoolean("guard", true);
        tag.putInt("charge", 235);
        tag.put("home", NbtUtils.writeBlockPos(station.getBlockPos()));
        tag.putString("home_dimension", level.dimension().location().toString());
        tag.putInt("singulo_jammer_origin_stage", 3);
        tag.put("construction_station", NbtUtils.writeBlockPos(station.getBlockPos().east()));
        tag.putString("construction_dimension", level.dimension().location().toString());
        tag.putUUID("fabric_construction_station_id", UUID.randomUUID());
        var cargo = new CompoundTag();
        cargo.putUUID("owner", player.getUUID());
        cargo.putInt("slot", 1);
        cargo.put("item", new ItemStack(Items.BRICKS, 13).save(level.registryAccess()));
        tag.put("fabric_construction_custody", cargo);
        worker.readAdditionalSaveData(tag);
        var pending = PendingConstructionCargo.get(level.getServer());
        pending.deliver(player);
        var unspawned = worker.saveWithoutId(new CompoundTag());
        h.assertTrue(player.getInventory().countItem(Items.BRICKS) == 0
                && cargo.equals(unspawned.getCompound("fabric_construction_custody")),
                "A read-only preview must retain the stack and issue no refund");

        worker.moveTo(Vec3.atBottomCenterOf(station.getBlockPos().above()), 0, 0);
        try {
            h.assertTrue(level.addFreshEntity(worker), "Could not register the restored worker");
            h.assertTrue(player.getUUID().equals(worker.owner()) && station.getBlockPos().equals(worker.home())
                    && worker.charge() == 235 && worker.constructionStation() == null
                    && worker.getAttachedOrCreate(EntityData.PERSISTENT).getInt("singulo_jammer_origin_stage") == 3,
                    "Worker lost its station, owner, charge or jammer resistance, or resumed a retired assignment");
            pending.deliver(player);
            h.assertTrue(player.getInventory().countItem(Items.BRICKS) == 13, "Withdrawn cargo was not returned");
            var saved = worker.saveWithoutId(new CompoundTag());
            h.assertTrue(!saved.contains("fabric_construction_custody"), "Refunded cargo still attached");
            worker.load(saved);
            worker.restoreLegacyFabricData(level);
            pending.deliver(player);
            h.assertTrue(player.getInventory().countItem(Items.BRICKS) == 13
                    && worker.inventory().countItem(Items.BRICKS) == 0, "Reload duplicated withdrawn cargo");
        } finally {
            worker.discard();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void migrateExperimentalWorkshopLinksOnlyAfterBothIdentitiesMatch(GameTestHelper h) {
        var level = h.getLevel();
        var regs = level.registryAccess();
        var at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(at.west(), SinguloBlocks.ANDROID_RECIPE_RACK.get());
        h.setBlock(at.east(), SinguloBlocks.ANDROID_DELIVERY_PORT.get());
        WorkConsoleBlockEntity console = h.getBlockEntity(at);
        RecipeRackBlockEntity rack = h.getBlockEntity(at.west());
        DeliveryPortBlockEntity port = h.getBlockEntity(at.east());
        UUID owner = UUID.randomUUID(), stationId = UUID.randomUUID();
        UUID rackId = UUID.randomUUID(), portId = UUID.randomUUID();
        var controller = workshop(owner, stationId, "rack", rack.getBlockPos(), rackId);
        controller.getCompound("links").putLong("port", port.getBlockPos().asLong());
        controller.getCompound("links").putUUID("port_id", portId);
        var order = new CompoundTag();
        order.putInt("id", 7);
        order.putLong("count", 9);
        order.putUUID("worker", UUID.randomUUID());
        order.putUUID("orderer", owner);
        order.put("mine", new CompoundTag());
        var orders = new ListTag();
        orders.add(order);
        controller.put("orders", orders);
        console.loadWithComponents(controller, regs);
        console.loadWithComponents(console.saveWithoutMetadata(regs), regs);

        var shelves = workshop(owner, rackId, "console", console.getBlockPos(), stationId);
        shelves.put("items", inventory("procedure_card", 53, 1));
        rack.loadWithComponents(shelves, regs);
        var output = workshop(owner, UUID.randomUUID(), "console", console.getBlockPos(), stationId);
        output.put("items", inventory("cobblestone", 26, 11));
        port.loadWithComponents(output, regs);
        h.assertTrue(console.orders().isEmpty() && console.linked(RecipeRackBlockEntity.class).contains(rack)
                && console.linked(DeliveryPortBlockEntity.class).isEmpty(), "Replayed a mining order or trusted a replacement");
        output.putUUID("escrow_console_identity", portId);
        port.loadWithComponents(output, regs);
        h.assertTrue(console.linked(DeliveryPortBlockEntity.class).contains(port), "Old delivery port lost its link");
        port.loadWithComponents(port.saveWithoutMetadata(regs), regs);
        rack.loadWithComponents(rack.saveWithoutMetadata(regs), regs);
        h.assertTrue(console.getBlockPos().equals(port.console()) && console.getBlockPos().equals(rack.console())
                && port.handler().getStackInSlot(26).getCount() == 11
                && rack.items().getStackInSlot(53).is(BuiltInRegistries.ITEM.get(Singulo.id("procedure_card"))),
                "Port, rack or reverse link changed after migration");

        var miner = SinguloEntities.BLADE_ANDROID.get().create(level);
        var worker = new CompoundTag();
        worker.putUUID("owner", owner);
        worker.putBoolean("guard", true);
        worker.put("items", inventory("cobblestone", 5, 9));
        worker.put("work_console", NbtUtils.writeBlockPos(console.getBlockPos()));
        worker.putInt("work_order", 7);
        var lease = new CompoundTag();
        lease.putUUID("work_console_identity", stationId);
        lease.putString("dimension", level.dimension().location().toString());
        lease.putInt("cargo_slot", 5);
        worker.put("work_state", lease);
        miner.readAdditionalSaveData(worker);
        h.assertTrue(miner.workConsole() == null && miner.inventory().countItem(Items.COBBLESTONE) == 9,
                "Dropped the mined cargo or resumed a retired lease");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void oldStandaloneWorkshopKeepsItsOwnerWhileNativeDevicesStayPublic(GameTestHelper h) {
        var regs = h.getLevel().registryAccess();
        var at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(at.west(), SinguloBlocks.ANDROID_RECIPE_RACK.get());
        h.setBlock(at.east(), SinguloBlocks.ANDROID_DELIVERY_PORT.get());
        WorkConsoleBlockEntity console = h.getBlockEntity(at);
        RecipeRackBlockEntity rack = h.getBlockEntity(at.west());
        DeliveryPortBlockEntity port = h.getBlockEntity(at.east());
        var owner = new WorkshopPlayer(h, "WorkshopOwner");
        var guest = new WorkshopPlayer(h, "WorkshopGuest");
        // The owner is deliberately absent from the online player list.
        console.setOwner(owner.getUUID());
        console.loadWithComponents(console.saveWithoutMetadata(regs), regs);
        rack.loadWithComponents(rack.saveWithoutMetadata(regs), regs);
        port.loadWithComponents(port.saveWithoutMetadata(regs), regs);
        h.assertTrue(console.mayOperate(guest) && rack.mayOperate(guest) && port.mayOperate(guest),
                "Native devices became private without a configured permit");
        var none = Component.translatable("message.singulo.work_link.none");
        h.assertTrue(none.equals(guest.inspect(rack)) && none.equals(guest.inspect(port)),
                "New standalone endpoints no longer report an empty link");

        var control = workshop(owner.getUUID(), UUID.randomUUID());
        var shelves = workshop(owner.getUUID(), UUID.randomUUID());
        var output = workshop(owner.getUUID(), UUID.randomUUID());
        shelves.put("items", inventory("procedure_card", 53, 1));
        output.put("items", inventory("cobblestone", 26, 11));
        console.loadWithComponents(control, regs);
        rack.loadWithComponents(shelves, regs);
        port.loadWithComponents(output, regs);
        for (int pass = 0; pass < 2; pass++) {
            h.assertTrue(console.mayOperate(owner) && rack.mayOperate(owner) && port.mayOperate(owner)
                    && !console.mayOperate(guest) && !rack.mayOperate(guest) && !port.mayOperate(guest),
                    "Unlinked legacy devices lost their owner on pass " + pass);
            h.assertTrue(none.equals(owner.inspect(rack)) && none.equals(owner.inspect(port))
                    && LOCKED.equals(guest.inspect(rack)) && LOCKED.equals(guest.inspect(port)),
                    "Unlinked legacy endpoints exposed link information on pass " + pass);
            h.assertTrue(rack.items().getStackInSlot(53).is(BuiltInRegistries.ITEM.get(Singulo.id("procedure_card")))
                    && port.handler().getStackInSlot(26).getCount() == 11, "Legacy inventory changed");
            console.loadWithComponents(console.saveWithoutMetadata(regs), regs);
            rack.loadWithComponents(rack.saveWithoutMetadata(regs), regs);
            port.loadWithComponents(port.saveWithoutMetadata(regs), regs);
        }

        control.remove("owner");
        shelves.remove("owner");
        output.remove("owner");
        console.loadWithComponents(control, regs);
        rack.loadWithComponents(shelves, regs);
        port.loadWithComponents(output, regs);
        console.loadWithComponents(console.saveWithoutMetadata(regs), regs);
        rack.loadWithComponents(rack.saveWithoutMetadata(regs), regs);
        port.loadWithComponents(port.saveWithoutMetadata(regs), regs);
        h.assertTrue(console.owner() == null && console.mayOperate(guest) && rack.mayOperate(guest)
                && port.mayOperate(guest), "An ownerless device inherited a stale or invented owner");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void oldWorkshopSharesOnlyAfterTheFirstConfiguredPermit(GameTestHelper h) {
        var regs = h.getLevel().registryAccess();
        var at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(at.west(), SinguloBlocks.ANDROID_RECIPE_RACK.get());
        WorkConsoleBlockEntity console = h.getBlockEntity(at);
        RecipeRackBlockEntity rack = h.getBlockEntity(at.west());
        var owner = new WorkshopPlayer(h, "WorkshopOwner");
        var member = new WorkshopPlayer(h, "WorkshopMember");
        var guest = new WorkshopPlayer(h, "WorkshopGuest");
        var stationId = UUID.randomUUID();
        var rackId = UUID.randomUUID();
        console.loadWithComponents(workshop(owner.getUUID(), stationId, "rack", rack.getBlockPos(), rackId), regs);
        rack.loadWithComponents(workshop(owner.getUUID(), rackId, "console", console.getBlockPos(), stationId), regs);
        h.assertTrue(console.getBlockPos().equals(rack.console()) && rack.mayOperate(owner)
                && !rack.mayOperate(guest), "Restoring both ends unexpectedly made the rack public");
        console.permit().setStackInSlot(0, new ItemStack(SinguloItems.SHIELD_PERMIT.get()));
        console.loadWithComponents(console.saveWithoutMetadata(regs), regs);
        rack.loadWithComponents(rack.saveWithoutMetadata(regs), regs);
        h.assertTrue(!console.mayOperate(member) && !rack.mayOperate(guest), "A blank permit released the owner lock");
        var info = linkInfo(console);
        h.assertTrue(info.equals(owner.inspect(rack)) && LOCKED.equals(member.inspect(rack))
                && LOCKED.equals(guest.inspect(rack)), "A blank permit disclosed the console coordinates");
        var card = console.permit().extractItem(0, 1, false);
        h.assertTrue(!card.isEmpty() && !console.mayOperate(guest), "Removing a blank permit released the owner lock");
        ShieldPermitItem.add(card, member);
        console.permit().setStackInSlot(0, card);
        h.assertTrue(info.equals(member.inspect(rack)) && info.equals(owner.inspect(rack)),
                "A configured member cannot inspect the restored rack");
        h.assertTrue(console.mayOperate(owner) && rack.mayOperate(member) && !rack.mayOperate(guest),
                "The configured permit failed to take over the legacy owner policy");
        console.permit().extractItem(0, 1, false);
        console.loadWithComponents(console.saveWithoutMetadata(regs), regs);
        h.assertTrue(console.mayOperate(guest) && rack.mayOperate(guest),
                "Legacy owner lock returned after the owner switched to standard sharing");
        h.setBlock(at, Blocks.AIR);
        rack.loadWithComponents(rack.saveWithoutMetadata(regs), regs);
        h.assertTrue(rack.console() == null && rack.mayOperate(guest), "Shared rack became private again when detached");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void privateWorkshopSurvivesConsoleRemovalAndReplacementUntilOwnerRelinks(GameTestHelper h) {
        var level = h.getLevel();
        var regs = level.registryAccess();
        var at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(at.west(), SinguloBlocks.ANDROID_RECIPE_RACK.get());
        h.setBlock(at.east(), SinguloBlocks.ANDROID_DELIVERY_PORT.get());
        h.setBlock(at.east().south(), Blocks.CHEST);
        WorkConsoleBlockEntity console = h.getBlockEntity(at);
        RecipeRackBlockEntity rack = h.getBlockEntity(at.west());
        DeliveryPortBlockEntity port = h.getBlockEntity(at.east());
        ChestBlockEntity chest = h.getBlockEntity(at.east().south());
        var owner = new WorkshopPlayer(h, "WorkshopOwner");
        var guest = new WorkshopPlayer(h, "WorkshopGuest");
        UUID stationId = UUID.randomUUID(), rackId = UUID.randomUUID(), portId = UUID.randomUUID();
        var control = workshop(owner.getUUID(), stationId, "rack", rack.getBlockPos(), rackId);
        control.getCompound("links").putLong("port", port.getBlockPos().asLong());
        control.getCompound("links").putUUID("port_id", portId);
        console.loadWithComponents(control, regs);
        rack.loadWithComponents(workshop(owner.getUUID(), rackId, "console", console.getBlockPos(), stationId), regs);
        var output = workshop(owner.getUUID(), portId, "console", console.getBlockPos(), stationId);
        output.put("items", inventory("cobblestone", 26, 11));
        port.loadWithComponents(output, regs);
        h.assertTrue(rack.consoleEntity() == console && port.consoleEntity() == console, "Private workshop did not reconnect");
        h.assertTrue(linkInfo(console).equals(owner.inspect(port)) && LOCKED.equals(guest.inspect(port)),
                "A restored delivery port disclosed the private console coordinates");
        var linkedPort = port.saveWithoutMetadata(regs);
        var linkedRack = rack.saveWithoutMetadata(regs);
        var linkedConsole = console.saveWithoutMetadata(regs);
        var cached = port.automationHandler();
        Runnable standalone = () -> h.assertTrue(cached.getSlots() == 0 && port.console() == null && rack.console() == null
                && port.mayOperate(owner) && rack.mayOperate(owner) && !port.mayOperate(guest) && !rack.mayOperate(guest)
                && port.handler().getStackInSlot(26).getCount() == 11 && chest.isEmpty(), "Lost private standalone equipment");

        h.setBlock(at, Blocks.AIR);
        standalone.run();
        rack.loadWithComponents(rack.saveWithoutMetadata(regs), regs);
        port.loadWithComponents(port.saveWithoutMetadata(regs), regs);
        standalone.run();
        // Reproduce loading the two endpoint chunks after the controller was replaced elsewhere.
        h.setBlock(at, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity replacement = h.getBlockEntity(at);
        replacement.setOwner(guest.getUUID());
        rack.loadWithComponents(linkedRack.copy(), regs);
        port.loadWithComponents(linkedPort.copy(), regs);
        standalone.run();
        // Even with the same owner and reverse positions, a different machine identity is not consent.
        linkedConsole.putUUID("escrow_console_identity", replacement.escrowConsoleIdentity());
        linkedConsole.remove("fabric_workshop_owner_only");
        replacement.loadWithComponents(linkedConsole, regs);
        rack.loadWithComponents(linkedRack, regs);
        port.loadWithComponents(linkedPort, regs);
        standalone.run();

        var card = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
        WorkLocationCardItem.record(card, level, replacement.getBlockPos(), replacement.getBlockState().getBlock());
        port.useItem(guest, card, InteractionHand.MAIN_HAND);
        rack.useItem(guest, card, InteractionHand.MAIN_HAND);
        standalone.run();
        h.runAfterDelay(12, () -> {
            standalone.run();
            port.useItem(owner, card, InteractionHand.MAIN_HAND);
            rack.useItem(owner, card, InteractionHand.MAIN_HAND);
            port.loadWithComponents(port.saveWithoutMetadata(regs), regs);
            rack.loadWithComponents(rack.saveWithoutMetadata(regs), regs);
            h.assertTrue(port.consoleEntity() == replacement && rack.consoleEntity() == replacement
                    && port.mayOperate(guest) && rack.mayOperate(guest) && cached.getSlots() == DeliveryPortBlockEntity.SLOTS,
                    "The owner could not reconnect to a public console");
            h.assertTrue(linkInfo(replacement).equals(guest.inspect(port)) && linkInfo(replacement).equals(guest.inspect(rack)),
                    "Explicit sharing left the console coordinates inaccessible");
        });
        h.runAfterDelay(24, () -> {
            h.assertTrue(chest.countItem(Items.COBBLESTONE) == 11 && port.handler().getStackInSlot(26).isEmpty(),
                    "Explicit relinking failed to resume export exactly once");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void privateWorkshopBlocksCachedHoppersAndAdjacentExportUntilSharing(GameTestHelper h) {
        var level = h.getLevel();
        var regs = level.registryAccess();
        var at = new BlockPos(1, 1, 2);
        var outlet = at.east(2);
        h.setBlock(at, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(outlet, SinguloBlocks.ANDROID_DELIVERY_PORT.get());
        h.setBlock(at.south(), Blocks.CHEST);
        h.setBlock(outlet.south(), Blocks.CHEST);
        WorkConsoleBlockEntity console = h.getBlockEntity(at);
        DeliveryPortBlockEntity port = h.getBlockEntity(outlet);
        ChestBlockEntity left = h.getBlockEntity(at.south());
        ChestBlockEntity right = h.getBlockEntity(outlet.south());
        var consoleFace = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, console.getBlockPos(), Direction.DOWN);
        var portFace = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, port.getBlockPos(), Direction.DOWN);
        var consolePipe = ItemStorage.SIDED.find(level, console.getBlockPos(), Direction.DOWN);
        var portPipe = ItemStorage.SIDED.find(level, port.getBlockPos(), Direction.DOWN);
        h.assertTrue(consoleFace != null && consoleFace.getSlots() == WorkConsoleBlockEntity.OUTBOX_SLOTS
                && portFace != null && portFace.getSlots() == DeliveryPortBlockEntity.SLOTS
                && consolePipe != null && portPipe != null, "New RC2 machines lost their normal automation faces");

        UUID owner = UUID.randomUUID(), stationId = UUID.randomUUID(), portId = UUID.randomUUID();
        console.loadWithComponents(workshop(owner, stationId, "port", port.getBlockPos(), portId), regs);
        console.outbox().setItem(0, new ItemStack(Items.COBBLESTONE, 2));
        var output = workshop(owner, portId);
        output.put("items", inventory("cobblestone", 26, 11));
        port.loadWithComponents(output, regs);
        var cobble = ItemVariant.of(Items.COBBLESTONE);
        Runnable assertPrivate = () -> {
            h.assertTrue(consoleFace.getSlots() == 0 && portFace.getSlots() == 0
                    && consoleFace.extractItem(0, 1, false).isEmpty() && portFace.extractItem(26, 1, false).isEmpty()
                    && portFace.insertItem(26, new ItemStack(Items.COBBLESTONE), false).getCount() == 1,
                    "Cached handler could reach a private delivery slot");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(consolePipe.extract(cobble, 1, tx) == 0 && portPipe.extract(cobble, 1, tx) == 0
                        && consolePipe.insert(cobble, 1, tx) == 0 && portPipe.insert(cobble, 1, tx) == 0,
                        "Fabric Transfer could move items through a private delivery face");
                tx.commit();
            }
            h.assertTrue(left.isEmpty() && right.isEmpty() && console.outbox().countItem(Items.COBBLESTONE) == 2
                    && port.handler().getStackInSlot(26).getCount() == 11, "Exported private cargo to a nearby chest");
        };
        assertPrivate.run();
        // Both devices try to push to their adjacent chest at least once per ten ticks.
        h.runAfterDelay(12, () -> {
            assertPrivate.run();
            output.getCompound("links").putLong("console", console.getBlockPos().asLong());
            output.getCompound("links").putUUID("console_id", stationId);
            port.loadWithComponents(output, regs);
            h.assertTrue(console.getBlockPos().equals(port.console()), "Could not restore the legacy port");
            console.permit().setStackInSlot(0, new ItemStack(SinguloItems.SHIELD_PERMIT.get()));
            console.loadWithComponents(console.saveWithoutMetadata(regs), regs);
            var saved = port.saveWithoutMetadata(regs);
            // Keep the port loaded without its controller, then restore the original position.
            var unavailable = saved.copy();
            unavailable.put("console", NbtUtils.writeBlockPos(console.getBlockPos().offset(1_000_000, 0, 0)));
            port.loadWithComponents(unavailable, regs);
            assertPrivate.run();
            port.loadWithComponents(saved, regs);
            assertPrivate.run();
        });
        h.runAfterDelay(24, () -> {
            assertPrivate.run();
            h.assertTrue(port.insert(new ItemStack(Items.COBBLESTONE)).isEmpty(), "Blocked an internal delivery");
            var card = console.permit().extractItem(0, 1, false);
            ShieldPermitItem.add(card, new WorkshopPlayer(h, "WorkshopMember"));
            console.permit().setStackInSlot(0, card);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(consolePipe.extract(cobble, 1, tx) == 1 && portPipe.extract(cobble, 1, tx) == 1,
                        "Configured sharing did not reopen the cached Fabric faces");
                // Abort both probes. Automatic export should still deliver the entire stock.
            }
        });
        h.runAfterDelay(36, () -> {
            h.assertTrue(left.countItem(Items.COBBLESTONE) == 2 && right.countItem(Items.COBBLESTONE) == 12
                    && console.outbox().isEmpty() && port.handler().getStackInSlot(26).isEmpty(),
                    "Configured sharing failed to resume normal RC2 export");
            h.succeed();
        });
    }

    private static final Component LOCKED = Component.translatable("gui.singulo.work_console.locked");

    private static Component linkInfo(WorkConsoleBlockEntity console) {
        var pos = console.getBlockPos();
        return Component.translatable("message.singulo.work_link.info", pos.getX(), pos.getY(), pos.getZ());
    }

    private static final class WorkshopPlayer extends ServerPlayer {
        private Component actionBar;

        WorkshopPlayer(GameTestHelper h, String name) {
            super(h.getLevel().getServer(), h.getLevel(), new GameProfile(UUID.randomUUID(), name),
                    ClientInformation.createDefault());
        }

        @Override public void displayClientMessage(Component message, boolean overlay) {
            if (overlay) actionBar = message;
        }

        Component inspect(WorkLinkedBlockEntity endpoint) {
            actionBar = null;
            setShiftKeyDown(true);
            try {
                endpoint.openMenu(this);
                return actionBar;
            } finally {
                setShiftKeyDown(false);
            }
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void unloadedGuardDockReceivesLegacyKillOnce(GameTestHelper h) {
        var level = h.getLevel();
        var at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.RUIN_GUARD_DOCK.get());
        GuardDockBlockEntity dock = h.getBlockEntity(at);
        var drone = UUID.randomUUID();
        var saved = new CompoundTag();
        saved.putInt("launched", 1);
        var drones = new ListTag();
        drones.add(NbtUtils.createUUID(drone));
        saved.put("drones", drones);
        dock.loadWithComponents(saved, level.registryAccess());
        var entry = new CompoundTag();
        entry.putUUID("drone", drone);
        entry.putLong("dock", dock.getBlockPos().asLong());
        entry.putBoolean("player_kill", true);
        var ended = new ListTag();
        ended.add(entry);
        var old = new CompoundTag();
        old.put("ended", ended);
        var pending = PendingAndroidLosses.load(old, level.registryAccess());
        pending.deliverReady(level);
        pending.deliverReady(level);
        var restored = dock.saveWithoutMetadata(level.registryAccess());
        var kills = restored.getList("killed", net.minecraft.nbt.Tag.TAG_INT_ARRAY);
        h.assertTrue(dock.aliveDrones() == 0 && kills.size() == 1 && drone.equals(NbtUtils.loadUUID(kills.getFirst())),
                "Lost or repeated a legacy drone kill");
        h.succeed();
    }

    private static CompoundTag workshop(UUID owner, UUID identity) {
        var tag = new CompoundTag();
        tag.putUUID("owner", owner);
        tag.putUUID("escrow_console_identity", identity);
        tag.put("links", new CompoundTag());
        return tag;
    }

    private static CompoundTag workshop(UUID owner, UUID identity, String role, BlockPos position, UUID other) {
        var tag = workshop(owner, identity);
        var links = tag.getCompound("links");
        links.putLong(role, position.asLong());
        links.putUUID(role + "_id", other);
        return tag;
    }

    private static CompoundTag inventory(String path, int index, int count) {
        var items = new CompoundTag();
        var entries = new ListTag();
        var entry = slot(path, index, count);
        if (path.equals("cobblestone")) entry.putString("id", "minecraft:cobblestone");
        entry.putByte("Slot", (byte) index);
        entries.add(entry);
        items.put("Items", entries);
        return items;
    }

    private static CompoundTag slot(String path, int index, int count) {
        var tag = new CompoundTag();
        tag.putString("id", "singulo:" + path);
        tag.putInt("count", count);
        tag.putInt("Slot", index);
        return tag;
    }
}
