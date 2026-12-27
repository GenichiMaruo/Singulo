package io.github.genichimaruo.singulo.android;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity;
import io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import io.github.genichimaruo.singulo.platform.EntityData;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

    private static CompoundTag workshop(UUID owner, UUID identity, String role, BlockPos position, UUID other) {
        var tag = new CompoundTag();
        tag.putUUID("owner", owner);
        tag.putUUID("escrow_console_identity", identity);
        var links = new CompoundTag();
        links.putLong(role, position.asLong());
        links.putUUID(role + "_id", other);
        tag.put("links", links);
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
