package io.github.genichimaruo.singulo.android;

import static io.github.genichimaruo.singulo.fabric.FieldOrderParts.assemble;
import static io.github.genichimaruo.singulo.fabric.FieldOrderParts.craft;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.ChunkPos;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.Direction;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class AndroidFieldWorkGameTests implements FabricGameTest {
    // Same geometry as RC2, translated two blocks to keep safe landing candidates inside the floor.
    private static final BlockPos CONSOLE = new BlockPos(2, 1, 2), PORT = new BlockPos(5, 1, 2),
            RACK = new BlockPos(6, 1, 2), A = new BlockPos(2, 1, 7), B = new BlockPos(3, 1, 7);

    private static FieldWorkshop node(GameTestHelper h, BlockPos at) {
        return (FieldWorkshop) h.getLevel().getBlockEntity(h.absolutePos(at));
    }

    private static ItemStack card(GameTestHelper h, BlockPos start, BlockPos end) {
        var recipe = new CompoundTag();
        recipe.putString("mode", "procedure");
        var grid = new ListTag();
        for (int i = 0; i < 9; i++) grid.add(new CompoundTag());
        recipe.put("grid", grid);
        recipe.put("extras", new ListTag());
        recipe.put("output", new ItemStack(Items.COBBLESTONE).save(h.getLevel().registryAccess()));
        var step = new CompoundTag();
        step.putInt("kind", 2);
        step.putLong("pos", start.asLong());
        step.putLong("corner", end.asLong());
        step.putString("dimension", h.getLevel().dimension().location().toString());
        step.putInt("option", 0);
        var steps = new ListTag();
        steps.add(step);
        recipe.put("steps", steps);
        var result = new ItemStack(FieldWorkshop.CARD);
        CustomData.update(DataComponents.CUSTOM_DATA, result, tag -> tag.put("android_recipe", recipe));
        return result;
    }

    private static void setup(FieldWorkshop console, ServerPlayer owner, FieldWorkshop rack, FieldWorkshop port, ItemStack card) {
        console.claim(owner);
        rack.claim(owner);
        port.claim(owner);
        var location = new ItemStack(FieldWorkshop.LOCATION);
        FieldLocationCard.record(location, owner.level(), console.getBlockPos(), FieldWorkshop.CONSOLE);
        if (!rack.toggle(owner, location) || !port.toggle(owner, location)) throw new AssertionError("Link failed");
        card.set(DataComponents.MAX_STACK_SIZE, 1);
        rack.items.set(19, card);
        rack.setChanged();
    }

    private static boolean carriesOne(RuinAndroid unit, ItemStack target) {
        var held = FieldMiningGoal.cargo(unit);
        return held != null && ItemStack.matches(target, held);
    }

    private static void trap(GameTestHelper h, RuinAndroid unit) {
        for (var p : BlockPos.betweenClosed(7, 1, 7, 9, 3, 9)) {
            boolean inside = p.getX() == 8 && p.getZ() == 8 && p.getY() < 3;
            h.setBlock(p, inside ? Blocks.AIR : Blocks.OBSIDIAN);
        }
        unit.getNavigation().stop();
        unit.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 8))));
        unit.setDeltaMovement(Vec3.ZERO);
    }

    private static void reloadNodes(GameTestHelper h) {
        var registry = h.getLevel().registryAccess();
        for (var pos : new BlockPos[]{CONSOLE, RACK, PORT}) {
            var old = node(h, pos);
            var state = old.getBlockState();
            var saved = old.saveWithoutMetadata(registry);
            h.getLevel().removeBlockEntity(h.absolutePos(pos));
            h.setBlock(pos, Blocks.AIR);
            h.setBlock(pos, state);
            var restored = node(h, pos);
            h.assertTrue(restored != old, "Retained live workshop instead of decoding it");
            restored.loadWithComponents(saved, registry);
        }
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 2400)
    public void minerLostInACaveReturnsAndFinishesTheOrder(GameTestHelper h) {
        runOrder(h, false);
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 2400)
    public void sameFieldOrderResumesWithOneCarriedStone(GameTestHelper h) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        if (phase.equals("standard")) runOrder(h, true);
        else diskOrder(h, phase);
    }

    private static RuinAndroid start(GameTestHelper h, ServerPlayer owner, FieldWorkshop console,
                                     BlockPos spawn, BlockPos destination, UUID id) {
        var level = h.getLevel();
        var type = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var first = (RuinAndroid) type.create(level);
        var data = new CompoundTag();
        first.addAdditionalSaveData(data);
        data.putBoolean("guard", true);
        data.putUUID("owner", owner.getUUID());
        data.putInt("charge", 1600);
        first.readAdditionalSaveData(data);
        first.setUUID(id);
        first.moveTo(Vec3.atBottomCenterOf(spawn));
        h.assertTrue(level.addFreshEntity(first), "Worker failed to spawn");
        h.assertTrue(level.getEntity(first.getId()) == first, "Worker not yet tracked in the server chunk");
        var target = new ItemStack(Items.COBBLESTONE);
        h.assertTrue(!console.start(owner, target, 2, first, destination) && console.empty(), "Missing mining module accepted");
        var inventory = NonNullList.withSize(36, ItemStack.EMPTY);
        inventory.set(4, new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("android_mining_upgrade"))));
        inventory.set(5, new ItemStack(Items.DIAMOND));
        data.put("items", ContainerHelper.saveAllItems(new CompoundTag(), inventory, level.registryAccess()));
        first.readAdditionalSaveData(data);
        h.assertTrue(console.start(owner, target, 2, first, destination), "Cannot order two cobblestone");
        return first;
    }

    // The GameTest template is cleared between servers. Reserve one remote chunk in the
    // disposable persistence world. Never construct a worker or submit an order on reopen.
    private static final BlockPos SITE = new BlockPos(34_816, 160, 34_816);
    private static final UUID WORKER = UUID.fromString("142042cf-31c8-4025-91b0-0de846467270");

    private static FieldWorkshop station(ServerLevel level, BlockPos relative) {
        return (FieldWorkshop) level.getBlockEntity(SITE.offset(relative));
    }

    private static void checkCheckpoint(GameTestHelper h, RuinAndroid unit, FieldWorkshop console, String phase) {
        var level = h.getLevel();
        var order = console.job(unit);
        h.assertTrue(WORKER.equals(unit.getUUID()) && unit.charge() == 1594 && console.orderId() == 1
                && order != null && order.getLong("count") == 2 && order.getLong("collected") == 1
                && carriesOne(unit, new ItemStack(Items.COBBLESTONE)) && station(level, PORT).delivered() == 0
                && (level.getBlockState(SITE.offset(A)).isAir() != level.getBlockState(SITE.offset(B)).isAir()),
                "Expected original order and miner carrying the first cobblestone on " + phase);
        System.out.println("SINGULO_FIELD_ORDER " + phase + " worker=" + unit.getUUID() + " owner=" + unit.owner()
                + " console=" + unit.work.assignment().getCompound("work_state").getUUID("work_console_identity")
                + " order=" + console.orderId() + " held=1 delivered=0 charge=" + unit.charge());
    }

    private static void seedOrder(GameTestHelper h, ChunkPos chunk) {
        var level = h.getLevel();
        h.assertTrue(level.getBlockEntity(SITE.offset(CONSOLE)) == null, "Refusing to overwrite an existing order");
        for (var p : BlockPos.betweenClosed(SITE, SITE.offset(10, 0, 10)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(SITE.offset(CONSOLE), FieldWorkshop.CONSOLE.defaultBlockState());
        level.setBlockAndUpdate(SITE.offset(RACK), FieldWorkshop.RACK.defaultBlockState());
        level.setBlockAndUpdate(SITE.offset(PORT), FieldWorkshop.PORT.defaultBlockState());
        for (var p : new BlockPos[]{A, B}) level.setBlockAndUpdate(SITE.offset(p), Blocks.STONE.defaultBlockState());
        var owner = h.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        owner.moveTo(Vec3.atBottomCenterOf(SITE.offset(5, 1, 4)));
        var console = station(level, CONSOLE);
        setup(console, owner, station(level, RACK), station(level, PORT), card(h, SITE.offset(A), SITE.offset(B)));
        var worker = start(h, owner, console, SITE.offset(3, 1, 4), SITE.offset(PORT), WORKER);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(carriesOne(worker, new ItemStack(Items.COBBLESTONE)),
                "Worker did not mine the first stone")).thenExecute(() -> {
            checkCheckpoint(h, worker, console, "seed");
            // Normal disconnected-owner pause. Leave the order, cargo and worker untouched.
            owner.discard();
        }).thenIdle(40).thenExecute(() -> {
            checkCheckpoint(h, worker, console, "offline");
            level.setChunkForced(chunk.x, chunk.z, false);
        }).thenSucceed();
    }

    private static void diskOrder(GameTestHelper h, String phase) {
        var level = h.getLevel();
        var chunk = new ChunkPos(SITE);
        level.setChunkForced(chunk.x, chunk.z, true);
        level.getChunkAt(SITE);
        if (phase.equals("seed")) {
            h.startSequence().thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(chunk.toLong())
                    && level.isPositionEntityTicking(SITE), "Waiting for the persistence chunk to track workers"))
                    .thenExecute(() -> seedOrder(h, chunk));
            return;
        }

        var console = station(level, CONSOLE);
        h.assertTrue(console != null && !console.empty(), "Missing saved field order");
        var server = level.getServer();
        var sequence = h.startSequence().thenWaitUntil(() ->
                h.assertTrue(level.getEntity(WORKER) instanceof RuinAndroid, "Original worker not restored"));
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var player = new ServerPlayer[1];
        sequence.thenExecute(() -> {
            var unit = (RuinAndroid) level.getEntity(WORKER);
            checkCheckpoint(h, unit, console, "reopen");
            var cookie = CommonListenerCookie.createInitial(new GameProfile(unit.owner(), "FieldOwner"), false);
            var owner = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
            player[0] = owner;
            server.getPlayerList().placeNewPlayer(connection, owner, cookie);
            owner.setGameMode(GameType.SURVIVAL);
            owner.teleportTo(SITE.getX() + 5.5, SITE.getY() + 1, SITE.getZ() + 4.5);
        }).thenWaitUntil(() -> h.assertTrue(console.empty() && station(level, PORT).delivered() == 2,
                "Saved order failed to finish")).thenIdle(40).thenExecute(() -> {
            var unit = (RuinAndroid) level.getEntity(WORKER);
            var saved = new CompoundTag();
            unit.addAdditionalSaveData(saved);
            var inventory = NonNullList.withSize(36, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(saved.getCompound("items"), inventory, level.registryAccess());
            h.assertTrue(unit.isAlive() && unit.charge() == 1588 && FieldMiningGoal.equipped(unit)
                    && level.getBlockState(SITE.offset(A)).isAir() && level.getBlockState(SITE.offset(B)).isAir()
                    && ItemStack.matches(inventory.get(5), new ItemStack(Items.DIAMOND))
                    && inventory.stream().noneMatch(i -> i.is(Items.COBBLESTONE))
                    && !saved.contains("work_order") && !saved.contains("work_console") && !saved.contains("work_state")
                    && console.empty() && station(level, PORT).delivered() == 2, "Duplicate delivery or lost cargo on restart");
            System.out.println("SINGULO_FIELD_ORDER done worker=" + unit.getUUID()
                    + " delivered=2 held=0 pending=0 charge=" + unit.charge());
            server.getPlayerList().remove(player[0]);
            channel.finishAndReleaseAll();
            unit.discard();
            level.setChunkForced(chunk.x, chunk.z, false);
        }).thenSucceed();
    }

    private static void runOrder(GameTestHelper h, boolean reload) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 10, 0, 10)) h.setBlock(p, Blocks.STONE);
        h.setBlock(CONSOLE, FieldWorkshop.CONSOLE);
        h.setBlock(RACK, FieldWorkshop.RACK);
        h.setBlock(PORT, FieldWorkshop.PORT);
        h.setBlock(A, Blocks.STONE);
        h.setBlock(B, Blocks.STONE);
        var owner = h.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        owner.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 4))));
        var console = node(h, CONSOLE);
        setup(console, owner, node(h, RACK), node(h, PORT), card(h, h.absolutePos(A), h.absolutePos(B)));
        var first = start(h, owner, console, h.absolutePos(new BlockPos(3, 1, 4)), h.absolutePos(PORT), UUID.randomUUID());
        var type = first.getType();
        var target = new ItemStack(Items.COBBLESTONE);
        int id = console.orderId();
        var uuid = first.getUUID();
        var worker = new RuinAndroid[]{first};
        var saved = new CompoundTag();
        var sequence = h.startSequence().thenWaitUntil(() ->
                h.assertTrue(h.getBlockState(A).isAir() != h.getBlockState(B).isAir(), "First stone not mined"))
                .thenExecute(() -> {
                    h.assertTrue(id > 0 && console.job(first) != null && first.charge() == 1594
                            && carriesOne(first, target) && node(h, PORT).delivered() == 0,
                            "First extraction not paid or not in custody");
                    if (!reload) trap(h, first);
                    else {
                        first.saveWithoutId(saved);
                        first.discard();
                        reloadNodes(h);
                    }
                });
        if (reload) sequence.thenIdle(2).thenExecute(() -> {
            var next = (RuinAndroid) type.create(level);
            next.load(saved);
            h.assertTrue(uuid.equals(next.getUUID()) && level.addFreshEntity(next), "Failed to restore original worker");
            worker[0] = next;
            h.assertTrue(node(h, CONSOLE).orderId() == id && node(h, CONSOLE).job(next) != null
                    && next.charge() == 1594 && carriesOne(next, target)
                    && node(h, PORT).delivered() == 0, "Original order or cargo lost at reload");
        });
        else sequence.thenIdle(100).thenExecute(() -> h.assertTrue(
                first.blockPosition().equals(h.absolutePos(new BlockPos(8, 1, 8))) && first.charge() == 1594
                        && node(h, PORT).delivered() == 0 && console.orderId() == id, "Cave did not stall worker"));
        sequence.thenWaitUntil(() -> h.assertTrue(node(h, PORT).delivered() == 2 && node(h, CONSOLE).empty(),
                "Order unfinished, delivered " + node(h, PORT).delivered() + " at " + worker[0].position()))
                .thenExecute(() -> {
                    if (reload) reloadNodes(h);
                }).thenIdle(40).thenExecute(() -> {
                    var unit = worker[0];
                    var restored = NonNullList.withSize(36, ItemStack.EMPTY);
                    var tag = new CompoundTag();
                    unit.addAdditionalSaveData(tag);
                    ContainerHelper.loadAllItems(tag.getCompound("items"), restored, level.registryAccess());
                    h.assertTrue(uuid.equals(unit.getUUID()) && unit.isAlive() && unit.charge() == 1588
                            && h.getBlockState(A).isAir() && h.getBlockState(B).isAir()
                            && !tag.contains("work_state") && !tag.contains("work_console") && !tag.contains("work_order")
                            && FieldMiningGoal.equipped(unit) && ItemStack.matches(new ItemStack(Items.DIAMOND), restored.get(5))
                            && restored.stream().noneMatch(i -> i.is(Items.COBBLESTONE))
                            && node(h, PORT).delivered() == 2 && node(h, CONSOLE).empty(), "Lost inventory or duplicated delivery");
                    System.out.println("SINGULO_FIELD_ORDER " + (reload ? "decoded" : "cave")
                            + " worker=" + unit.getUUID() + " delivered=2 held=0 pending=0 charge=" + unit.charge());
                    unit.discard();
                    owner.discard();
                }).thenSucceed();
    }

    private static void use(ServerPlayer p, BlockPos at, boolean sneak) {
        p.setShiftKeyDown(sneak);
        var hit = new BlockHitResult(at.getCenter().add(0, .5, 0), Direction.UP, at, false);
        try {
            var result = p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            if (!result.consumesAction()) throw new AssertionError("Rejected use at " + at);
        } finally {
            p.setShiftKeyDown(false);
        }
    }

    // Use the same null-host constructor as the client factory. Forward slot and data changes
    // through the vanilla listener, without changing the server player's actual open menu.
    private static FieldMenu mirror(ServerPlayer p, FieldMenu source) {
        var copy = FieldMenu.client(source.containerId, p.getInventory(), source.kind);
        source.addSlotListener(new net.minecraft.world.inventory.ContainerListener() {
            @Override public void slotChanged(net.minecraft.world.inventory.AbstractContainerMenu menu,
                                              int index, ItemStack stack) {
                if (index < source.slots.size() - 36) copy.getSlot(index).set(stack.copy());
            }
            @Override public void dataChanged(net.minecraft.world.inventory.AbstractContainerMenu menu,
                                              int index, int value) {
                copy.setData(index, (short)value);
            }
        });
        return copy;
    }

    private static void click(ServerPlayer p, FieldMenu m, int slot) {
        m.clicked(slot, 0, ClickType.PICKUP, p);
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 800)
    public void fieldWorkshopUsesPlacedPortsRecordedCardsAndEquippedWorker(GameTestHelper h) {
        var level = h.getLevel();
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 10, 0, 10)) h.setBlock(pos, Blocks.STONE);
        h.setBlock(A, Blocks.STONE);
        h.setBlock(B, Blocks.STONE);
        var p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 4))));
        var hand = InteractionHand.MAIN_HAND;
        var devices = new ItemStack[]{assemble(h, false), craft(h, "android_delivery_port"), craft(h, "android_recipe_rack")};
        var locations = craft(h, "work_location_card");
        var positions = new BlockPos[]{CONSOLE, PORT, RACK};
        for (int i = 0; i < devices.length; i++) {
            p.setItemInHand(hand, devices[i]);
            use(p, h.absolutePos(positions[i].below()), false);
            h.assertTrue(node(h, positions[i]).local(p) && p.getMainHandItem().isEmpty(), "Placement/ownership");
        }
        var c = h.absolutePos(CONSOLE);
        p.setItemInHand(hand, locations.split(1));
        use(p, c, true);
        use(p, h.absolutePos(RACK), false);
        use(p, h.absolutePos(PORT), false);
        h.assertTrue(node(h, CONSOLE).linkedTo(node(h, PORT)), "Port did not link");
        use(p, h.absolutePos(PORT), false);
        h.assertTrue(!node(h, CONSOLE).linkedTo(node(h, PORT)), "Second click did not unlink");
        use(p, h.absolutePos(PORT), false);
        p.getInventory().setItem(15, p.getMainHandItem().copy());
        for (int i = 0; i < 2; i++) {
            p.setItemInHand(hand, locations.split(1));
            use(p, h.absolutePos(i == 0 ? A : B), true);
            p.getInventory().setItem(9 + i, p.getMainHandItem().copy());
        }
        p.setItemInHand(hand, ItemStack.EMPTY);
        p.getInventory().setItem(11, craft(h, "procedure_card"));
        p.getInventory().setItem(12, new ItemStack(Items.COBBLESTONE));
        use(p, c, false);
        var m = (FieldMenu) p.containerMenu;
        h.assertTrue(!m.clickMenuButton(p, 0), "Blank procedure encoded");
        for (int i = 0; i < 3; i++) {
            click(p, m, 5 + i);
            click(p, m, i);
        }
        click(p, m, 8);
        click(p, m, 4);
        click(p, m, 8);
        h.assertTrue(m.clickMenuButton(p, 0) && !m.clickMenuButton(p, 0) && m.getSlot(2).getItem().getCount() == 3
                && p.getInventory().getItem(12).getCount() == 1, "Ghost sample or blank card debit changed");
        click(p, m, 3);
        click(p, m, 9);
        p.closeContainer();
        h.assertTrue(!m.clickMenuButton(p, 5), "Closed screen accepted");
        use(p, h.absolutePos(RACK), false);
        var rack = (FieldMenu) p.containerMenu;
        var rackView = mirror(p, rack);
        click(p, rack, 54 + 4);
        var written = rack.getCarried().copy();
        h.assertTrue(rackView.getSlot(19).mayPlace(written) && !rackView.getSlot(18).mayPlace(written),
                "Empty rack must allow a written card only outside the location column");
        click(p, rack, 19);
        rack.broadcastChanges();
        h.assertTrue(rackView.getSlot(19).hasItem() && !rackView.getSlot(1).mayPlace(written)
                && !rack.getSlot(1).mayPlace(written), "Second rack card accepted");
        click(p, rack, 19);
        rack.broadcastChanges();
        h.assertTrue(rackView.getSlot(1).mayPlace(written) && rack.getSlot(1).mayPlace(written),
                "Removing the only card must free the rack");
        click(p, rack, 19);
        p.closeContainer();
        var unit = (RuinAndroid) BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android")).create(level);
        var tag = new CompoundTag();
        unit.addAdditionalSaveData(tag);
        tag.putBoolean("guard", true);
        tag.putUUID("owner", p.getUUID());
        tag.putInt("charge", 1600);
        unit.readAdditionalSaveData(tag);
        unit.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 4))));
        h.assertTrue(level.addFreshEntity(unit), "Blade spawn");
        use(p, c, false);
        var empty = (FieldMenu) p.containerMenu;
        h.assertTrue(!empty.clickMenuButton(p, 4) && !empty.clickMenuButton(p, 5), "Unequipped assignment");
        p.closeContainer();
        p.getInventory().setItem(14, assemble(h, true));
        unit.interact(p, hand);
        var gear = (FieldMenu) p.containerMenu;
        var gearView = mirror(p, gear);
        click(p, gear, 2 + 5);
        var upgrade = gear.getCarried().copy();
        for (int slot : new int[]{1, 0}) {
            int other = 1 - slot;
            h.assertTrue(gearView.getSlot(slot).mayPlace(upgrade) && gear.getSlot(slot).mayPlace(upgrade),
                    "Mining slot did not reopen");
            click(p, gear, slot);
            gear.broadcastChanges();
            h.assertTrue(gearView.getSlot(slot).hasItem() && !gearView.getSlot(other).mayPlace(upgrade)
                    && !gear.getSlot(other).mayPlace(upgrade), "Duplicate mining tool accepted");
            if (slot == 1) {
                click(p, gear, slot);
                gear.broadcastChanges();
            }
        }
        p.closeContainer();
        use(p, c, false);
        var order = (FieldMenu) p.containerMenu;
        var orderView = mirror(p, order);
        h.assertTrue(!orderView.canStart() && order.clickMenuButton(p, 4) && order.chosenId() == unit.getId()
                && order.clickMenuButton(p, 3), "Worker selection or quantity failed");
        order.broadcastChanges();
        var console = node(h, CONSOLE);
        h.assertTrue(orderView.canStart() && orderView.amount() == 2 && console.empty(),
                "Valid preview missing or created an order");
        var link = p.getInventory().getItem(15);
        for (var pos : new BlockPos[]{RACK, PORT}) {
            var endpoint = node(h, pos);
            h.assertTrue(endpoint.toggle(p, link) && !order.clickMenuButton(p, 5),
                    "Stale preview authorized an unlinked order");
            order.broadcastChanges();
            h.assertTrue(!orderView.canStart() && console.empty() && endpoint.toggle(p, link),
                    "Unlinked endpoint still offered an order or could not reconnect");
            order.broadcastChanges();
            h.assertTrue(orderView.canStart(), "Relink did not restore eligibility");
        }
        var cards = node(h, RACK).items;
        var original = cards.get(19);
        var invalid = original.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, invalid,
                badCard -> badCard.getCompound("android_recipe").putString("mode", "invalid"));
        for (var bad : new ItemStack[]{ItemStack.EMPTY, invalid}) {
            cards.set(19, bad);
            order.broadcastChanges();
            h.assertTrue(!orderView.canStart() && !order.clickMenuButton(p, 5) && console.empty(),
                    "Missing or invalid procedure enabled start");
        }
        cards.set(19, original);
        order.broadcastChanges();
        h.assertTrue(orderView.canStart() && order.clickMenuButton(p, 5)
                && !order.clickMenuButton(p, 5), "Order not assigned once");
        order.broadcastChanges();
        h.assertTrue(orderView.active() && !orderView.canStart(), "Active order still available to start");
        p.closeContainer();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(node(h, PORT).delivered() == 2
                && node(h, CONSOLE).empty(), "Actual field delivery"))
                .thenExecute(() -> {
                    use(p, h.absolutePos(PORT), false);
                    var port = (FieldMenu) p.containerMenu;
                    h.assertTrue(port.quickMoveStack(p, 0).getCount() == 2 && port.quickMoveStack(p, 0).isEmpty()
                            && node(h, PORT).delivered() == 0 && p.getInventory().countItem(Items.COBBLESTONE) == 3
                            && unit.charge() == 1588 && h.getBlockState(A).isAir() && h.getBlockState(B).isAir(),
                            "Expected sample plus two paid drops");
                    p.closeContainer();
                    unit.discard();
                    p.discard();
                }).thenSucceed();
    }
}
