package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.Program;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundContainerSetDataPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.ItemStack;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidStationMenuGameTests {
    @GameTest(template = "empty")
    public static void publicStationRequiresExplicitProgramPermission(GameTestHelper helper) {
        var player = TestScope.player(helper);
        var pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = helper.getBlockEntity(pos, AndroidStationBlockEntity.class);
        station.setOwner(java.util.UUID.randomUUID());
        player.setPos(Vec3.atCenterOf(station.getBlockPos()));
        var menu = (AndroidStationMenu) station.createMenu(1, player.getInventory(), player);
        player.containerMenu = menu;
        var card = item("program_card");
        var permit = item("shield_permit");
        var location = item("work_location_card");
        int program = AndroidStationBlockEntity.SLOT_PROGRAM;
        int access = AndroidStationBlockEntity.SLOT_PERMIT;
        int route = AndroidStationBlockEntity.SLOT_ROUTE;
        station.items().setStackInSlot(program, card);
        helper.assertTrue(menu.stillValid(player) && menu.clickMenuButton(player, AndroidStationBlockEntity.BUTTON_MODE_FOLLOW),
                "Ordinary public controls were locked");
        helper.assertFalse(menu.clickMenuButton(player, AndroidStationBlockEntity.BUTTON_MODE_PROGRAM), "Public visitor enabled code mode");
        menu.saveProgram(player, "# visitor");
        helper.assertTrue(ProgramCardItem.source(station.items().getStackInSlot(program)).isEmpty() && !menu.getSlot(program).mayPlace(card)
                && !menu.getSlot(program).mayPickup(player) && menu.quickMoveStack(player, program).isEmpty()
                && !menu.getSlot(access).mayPlace(permit) && !menu.getSlot(route).mayPlace(location), "Public settings slot was writable");
        var pipes = station.automationItems();
        helper.assertTrue(!pipes.isItemValid(access, permit) && !pipes.insertItem(access, permit, false).isEmpty()
                && !pipes.insertItem(route, location, false).isEmpty() && !pipes.isItemValid(program, card),
                "Automated insertion accepted program inputs");
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, player);
        station.items().setStackInSlot(access, permit);
        helper.assertTrue(menu.clickMenuButton(player, AndroidStationBlockEntity.BUTTON_MODE_PROGRAM) && menu.stillValid(player)
                && menu.getSlot(program).mayPlace(card) && menu.getSlot(route).mayPlace(location), "Named collaborator could not program");
        menu.saveProgram(player, "# member");
        helper.assertTrue(ProgramCardItem.source(station.items().getStackInSlot(program)).equals("# member")
                && !menu.getSlot(access).mayPickup(player), "Collaborator permissions differed from the permit policy");
        station.items().setStackInSlot(access, ItemStack.EMPTY);
        helper.assertFalse(menu.stillValid(player), "Removing permission left an active programming session open");
        player.closeContainer();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void stationCoalescesRestartsAndChecksTheGuardLink(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = helper.getBlockEntity(pos, AndroidStationBlockEntity.class);
        int[] forced = {0};
        var owner = java.util.UUID.randomUUID();
        station.setOwner(owner);
        var guard = new BladeAndroid(SinguloEntities.BLADE_ANDROID.get(), level) {
            @Override
            void setProgram(String text, java.util.List<AndroidProgram.Point> points, boolean restart) {
                if (restart) forced[0]++;
            }
        };
        guard.setPos(Vec3.atBottomCenterOf(station.getBlockPos().above()));
        guard.makeGuard(owner, station.getBlockPos(), RuinAndroid.MODE_GUARD, 30);
        level.addFreshEntity(guard);
        TestScope.of(helper).defer(guard::discard);
        var saved = station.saveWithoutMetadata(level.registryAccess());
        saved.store("android0", net.minecraft.core.UUIDUtil.CODEC, guard.getUUID());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(station, saved, level.registryAccess());
        station.press(AndroidStationBlockEntity.BUTTON_MODE_PROGRAM);
        station.press(AndroidStationBlockEntity.BUTTON_PROGRAM_RESTART);
        station.press(AndroidStationBlockEntity.BUTTON_PROGRAM_RESTART);
        helper.assertTrue(forced[0] == 0, "A button press dispatched a synchronous restart");
        AndroidStationBlockEntity.serverTick(level, station.getBlockPos(), station.getBlockState(), station);
        helper.assertTrue(forced[0] == 1, "Two edits were not delivered as one restart");
        station.press(AndroidStationBlockEntity.BUTTON_PROGRAM_RESTART);
        AndroidStationBlockEntity.serverTick(level, station.getBlockPos(), station.getBlockState(), station);
        helper.assertTrue(forced[0] == 1, "The same tick restarted a guard twice");
        station.setOwner(null);
        station.press(AndroidStationBlockEntity.BUTTON_MODE_PROGRAM);
        helper.assertTrue(guard.mode() == RuinAndroid.MODE_GUARD, "An unowned station ran code under the old guard owner");
        guard.link(helper.absolutePos(pos.east(3)), RuinAndroid.MODE_GUARD, 30);
        AndroidStationBlockEntity.serverTick(level, station.getBlockPos(), station.getBlockState(), station);
        helper.assertFalse(station.manages(guard.getUUID()), "Station retained a guard linked to another home");
        helper.assertTrue(guard.mode() == RuinAndroid.MODE_GUARD, "Foreign guard received station settings");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void programCardKeepsSavedTextWithinItsComponentLimit(GameTestHelper helper) {
        ItemStack card = item("program_card");
        String limit = "#".repeat(Program.MAX_SOURCE);
        ProgramCardItem.setSource(card, limit);
        ProgramCardItem.setSource(card, limit + "x");
        helper.assertTrue(ProgramCardItem.source(card).equals(limit), "An out-of-range save replaced the accepted text");
        ItemStack paper = new ItemStack(Items.PAPER);
        ProgramCardItem.setSource(paper, "# note");
        helper.assertFalse(paper.has(SinguloComponents.PROGRAM.get()), "Ordinary paper accepted a card save");
        ProgramCardItem.setSource(card, "  \n");
        helper.assertFalse(card.has(SinguloComponents.PROGRAM.get()), "Erasing the card retained a component");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void programSaveStaysWithTheOpenStation(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.ANDROID_STATION.get());
        var station = helper.getBlockEntity(pos, AndroidStationBlockEntity.class);
        int slot = AndroidStationBlockEntity.SLOT_PROGRAM;
        station.items().setStackInSlot(slot, item("program_card"));
        var player = TestScope.player(helper);
        station.setOwner(player.getUUID());
        player.setPos(Vec3.atCenterOf(station.getBlockPos()));
        var menu = (AndroidStationMenu) station.createMenu(1, player.getInventory(), player);
        player.containerMenu = menu;
        menu.saveProgram(player, "# first");
        helper.assertTrue(ProgramCardItem.source(station.items().getStackInSlot(slot)).equals("# first"), "Open station missed save");
        player.closeContainer();
        menu.saveProgram(player, "# after closing");
        helper.assertTrue(ProgramCardItem.source(station.items().getStackInSlot(slot)).equals("# first"), "Closed station accepted save");
        helper.setBlock(pos, Blocks.AIR);
        helper.setBlock(pos, SinguloBlocks.ANDROID_STATION.get());
        var replacement = helper.getBlockEntity(pos, AndroidStationBlockEntity.class);
        replacement.items().setStackInSlot(slot, item("program_card"));
        player.containerMenu = menu;
        helper.assertFalse(menu.stillValid(player), "The old station's slots stayed valid after replacement");
        menu.saveProgram(player, "# old menu");
        helper.assertTrue(ProgramCardItem.source(replacement.items().getStackInSlot(slot)).isEmpty(), "Replacement card changed");
        player.closeContainer();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void stationMenuShowsCurrentPrintCost(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, SinguloBlocks.ANDROID_STATION.get());
        var station = (AndroidStationBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, pos);
        var player = TestScope.player(helper);
        var server = station.createMenu(1, player.getInventory(), player);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            buffer.writeBlockPos(station.getBlockPos());
            var client = AndroidStationMenu.client(1, player.getInventory(), buffer);
            server.addSlotListener(new ContainerListener() {
                @Override
                public void slotChanged(AbstractContainerMenu menu, int slot, ItemStack stack) {}

                @Override
                public void dataChanged(AbstractContainerMenu menu, int slot, int value) {
                    buffer.clear();
                    var codec = ClientboundContainerSetDataPacket.STREAM_CODEC;
                    codec.encode(buffer, new ClientboundContainerSetDataPacket(menu.containerId, slot, value));
                    var packet = codec.decode(buffer);
                    client.setData(packet.getId(), packet.getValue());
                }
            });

            station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, item(AndroidKind.BLADE.memoryId()));
            assertPrintCost(helper, server, client, 40_000);
            station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, item(AndroidKind.GUNNER.memoryId()));
            assertPrintCost(helper, server, client, 120_000);
            station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PRINT_UNIT, item("android_factory_print_unit"));
            assertPrintCost(helper, server, client, 60_000);
            station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, item(AndroidKind.BLADE.memoryId()));
            assertPrintCost(helper, server, client, 20_000);
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id(id)));
    }

    private static void assertPrintCost(GameTestHelper helper, AbstractContainerMenu server, AndroidStationMenu client, int expected) {
        server.broadcastChanges();
        int actual = client.value(AndroidStationBlockEntity.D_PRINT_FE);
        helper.assertTrue(actual == expected, "Expected " + expected + " FE on the client, got " + actual);
    }
}
