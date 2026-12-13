package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.SideConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionStorageGameTests {
    private static final BlockPos AT = new BlockPos(2, 1, 2);

    private static ConstructionStorage storage(GameTestHelper h, UUID owner) {
        h.setBlock(AT, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        station.setOwner(owner);
        return new ConstructionStorage(h.getLevel(), station.getBlockPos(), owner);
    }

    private static RuinAndroid guard(GameTestHelper h, UUID owner, BlockPos stand) {
        var worker = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel());
        worker.makeGuard(owner, stand, RuinAndroid.MODE_GUARD, 30);
        worker.moveTo(Vec3.atBottomCenterOf(stand));
        h.assertTrue(h.getLevel().addFreshEntity(worker), "Failed to spawn idle guard");
        TestScope.of(h).defer(worker::discard);
        return worker;
    }

    @GameTest(template = "empty")
    public static void recoveredBlocksSkipOtherConstructionStations(GameTestHelper h) {
        var storage = storage(h, TestScope.player(h).getUUID());
        h.setBlock(AT.below(), SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity other = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.below());
        other.setOwner(new UUID(0xC123, other.getBlockPos().asLong()));
        var stone = new ItemStack(Blocks.STONE);
        h.assertTrue(!storage.deposit(stone, true, () -> true).isEmpty(), "Counted a station as free storage");
        h.setBlock(AT.east(), Blocks.CHEST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.east());
        h.assertTrue(storage.deposit(stone, false, () -> true).isEmpty()
                && other.inventory().getStackInSlot(1).isEmpty() && chest.getItem(0).is(Items.STONE)
                && storage.counts().equals(Map.of(Blocks.STONE, 1)), "Sent recovered material to another site");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void partsReturnOnlyToTheirSourceAndKeepOverflow(GameTestHelper h) {
        var storage = storage(h, TestScope.player(h).getUUID());
        h.setBlock(AT.north(), Blocks.CHEST);
        h.setBlock(AT.east(), Blocks.BARREL);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.north());
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.east());
        var named = new ItemStack(Items.IRON_BLOCK);
        named.setHoverName(Component.literal("Keep"));
        chest.setItem(0, named);
        chest.setItem(1, new ItemStack(Items.IRON_INGOT, 3));
        chest.setItem(2, new ItemStack(Items.IRON_BLOCK, 2));
        chest.setItem(3, new ItemStack(Items.IRON_BLOCK, 3));
        barrel.setItem(0, new ItemStack(Items.IRON_BLOCK, 4));
        h.assertTrue(storage.counts().equals(Map.of(Blocks.IRON_BLOCK, 9)), "Count included a named block or non-block");
        var load = storage.take(Blocks.IRON_BLOCK, 8);
        h.assertTrue(load != null && load.side() == Direction.NORTH && load.key().equals(chest.getBlockPos())
                && load.stack().getCount() == 5 && ItemStack.isSameItemSameTags(chest.getItem(0), named)
                && chest.countItem(Items.IRON_BLOCK) == 1 && barrel.countItem(Items.IRON_BLOCK) == 4,
                "Withdrawal changed a tagged item or mixed two storages");
        for (int i = 2; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.STONE, 64));
        chest.setItem(2, new ItemStack(Items.IRON_BLOCK, 62));
        var rest = storage.giveBack(load);
        h.assertTrue(rest.getCount() == 3 && chest.getItem(2).getCount() == 64 && barrel.countItem(Items.IRON_BLOCK) == 4,
                "Overflow disappeared or went to a different storage");
        chest.setItem(3, ItemStack.EMPTY);
        var oldLink = new ConstructionStorage.Withdrawal(load.side(), barrel.getBlockPos(), rest);
        h.assertTrue(storage.giveBack(oldLink).getCount() == 3 && chest.getItem(3).isEmpty(), "Ignored a changed storage key");
        h.assertTrue(storage.giveBack(new ConstructionStorage.Withdrawal(load.side(), load.key(), rest)).isEmpty()
                && chest.getItem(3).getCount() == 3, "Could not return the remainder after space opened up");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stationChecksOwnerLocksAndOutputFacesOnEveryAccess(GameTestHelper h) {
        var owner = TestScope.player(h).getUUID();
        var storage = storage(h, owner);
        h.setBlock(AT.east(), Blocks.CHEST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.east());
        chest.setItem(0, new ItemStack(Items.STONE, 5));
        var type = MachineType.PRECISION_ASSEMBLER;
        h.setBlock(AT.above(), SinguloBlocks.MACHINES.get(type).get());
        MachineBlockEntity machine = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.above());
        machine.items().setStackInSlot(type.outputSlot(), new ItemStack(Items.IRON_BLOCK, 6));
        machine.setSide(0, SideConfig.Face.BOTTOM, SideConfig.INPUT, false);
        h.assertTrue(storage.counts().equals(Map.of(Blocks.STONE, 5)) && storage.take(Blocks.IRON_BLOCK, 1) == null,
                "An input face supplied material");
        machine.setSide(0, SideConfig.Face.BOTTOM, SideConfig.OUTPUT, false);
        h.assertTrue(storage.counts(Set.of(Blocks.STONE)).equals(Map.of(Blocks.STONE, 5)), "Count ignored the plan filter");
        machine.setSide(0, SideConfig.Face.BOTTOM, SideConfig.INPUT, false);
        var load = storage.take(Blocks.STONE, 2);
        h.assertTrue(load != null && load.stack().getCount() == 2, "Failed to take two blocks");
        Consumer<PlayerInteractEvent.RightClickBlock> deny = e -> {
            if (e.getPos().equals(chest.getBlockPos()) && owner.equals(e.getEntity().getUUID())) e.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(deny);
        try {
            h.assertTrue(storage.counts().isEmpty() && storage.take(Blocks.STONE, 1) == null
                    && storage.giveBack(load).getCount() == 2 && chest.countItem(Items.STONE) == 3,
                    "Used a revoked permission or the wrong actor");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(deny);
        }
        var registries = h.getLevel().registryAccess();
        var tag = chest.saveWithoutMetadata();
        tag.putString("Lock", "station key");
        chest.load(tag);
        machine.setSide(0, SideConfig.Face.BOTTOM, SideConfig.OUTPUT, false);
        h.assertTrue(storage.counts().equals(Map.of(Blocks.IRON_BLOCK, 6)) && storage.take(Blocks.STONE, 1) == null
                && storage.giveBack(load).getCount() == 2, "Lock was ignored or output was hidden");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void builderReturnsUnspentPartsToBothStoresAfterReload(GameTestHelper h) {
        var owner = TestScope.player(h).getUUID();
        var storage = storage(h, owner);
        ConstructionStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        var inventory = station.inventory();
        for (int i = 1; i < inventory.getSlots(); i++) inventory.setStackInSlot(i, new ItemStack(Items.DIRT, 64));
        h.setBlock(AT.north(), Blocks.CHEST);
        h.setBlock(AT.east(), Blocks.BARREL);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.north());
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.east());
        chest.setItem(0, new ItemStack(Items.IRON_BLOCK, 3));
        barrel.setItem(0, new ItemStack(Items.IRON_BLOCK, 5));
        var worker = guard(h, owner, station.getBlockPos().south());
        h.assertTrue(worker.assignConstruction(station.getBlockPos()), "Failed to assign builder");
        var materials = new ConstructionMaterials(inventory);
        h.assertTrue(materials.load(worker, storage, Blocks.IRON_BLOCK, 7) == 7 && chest.isEmpty()
                && barrel.countItem(Items.IRON_BLOCK) == 1 && worker.inventory().countItem(Items.IRON_BLOCK) == 7,
                "Material did not reach the worker directly from both sources");
        h.assertTrue(!materials.place(worker, storage, Blocks.IRON_BLOCK, () -> false)
                && worker.inventory().countItem(Items.IRON_BLOCK) == 7, "Failed placement lost a part");
        h.assertTrue(materials.place(worker, storage, Blocks.IRON_BLOCK, () -> true), "Missing part at placement");
        var tag = new CompoundTag();
        tag.put("sources", materials.save());
        worker.load(worker.saveWithoutId(new CompoundTag()));
        var restored = new ConstructionMaterials(inventory);
        restored.load(tag);
        restored.giveBack(worker, storage, false);
        restored.giveBack(worker, storage, false);
        h.assertTrue(chest.countItem(Items.IRON_BLOCK) == 2 && barrel.countItem(Items.IRON_BLOCK) == 5
                && worker.constructionCargo().isEmpty(), "Reload or repeated cancellation misplaced construction material");
        for (int i = 1; i < inventory.getSlots(); i++)
            h.assertTrue(inventory.getStackInSlot(i).is(Items.DIRT) && inventory.getStackInSlot(i).getCount() == 64,
                    "External stock displaced a station stack");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void bulkLoadKeepsTheRemainderAcrossReloadAndPartialReturns(GameTestHelper h) {
        var owner = TestScope.player(h).getUUID();
        var storage = storage(h, owner);
        ConstructionStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        var inventory = station.inventory();
        inventory.setStackInSlot(1, new ItemStack(Items.IRON_BLOCK, 64));
        inventory.setStackInSlot(2, new ItemStack(Items.IRON_BLOCK, 12));
        h.setBlock(AT.north(), Blocks.CHEST);
        h.setBlock(AT.east(), Blocks.BARREL);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.north());
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.east());
        chest.setItem(0, new ItemStack(Items.IRON_BLOCK, 64));
        chest.setItem(1, new ItemStack(Items.IRON_BLOCK, 64));
        chest.setItem(2, new ItemStack(Items.IRON_BLOCK, 39));
        barrel.setItem(0, new ItemStack(Items.IRON_BLOCK, 32));
        var worker = guard(h, owner, station.getBlockPos().south());
        var slots = worker.carrySlots();
        worker.inventory().setItem(slots[0], new ItemStack(Items.IRON_BLOCK, 11));
        for (int i = 5; i < slots.length; i++) worker.inventory().setItem(slots[i], new ItemStack(Items.DIRT));
        h.assertTrue(worker.assignConstruction(station.getBlockPos()), "Failed to assign builder");
        var materials = new ConstructionMaterials(inventory);
        // 私物を除く4枠。最初の端数に重ね、本体76個・チェスト167個・樽13個で満杯になる。
        h.assertTrue(materials.load(worker, storage, Blocks.IRON_BLOCK, 7) == 7
                && materials.load(worker, storage, Blocks.IRON_BLOCK, 300) == 249
                && materials.load(worker, storage, Blocks.IRON_BLOCK, 1) == 0, "Bulk pickup ignored the actual capacity");
        h.assertTrue(chest.isEmpty() && barrel.countItem(Items.IRON_BLOCK) == 19 && inventory.getStackInSlot(1).isEmpty()
                && inventory.getStackInSlot(2).isEmpty() && worker.constructionCargo().size() == 4
                && worker.constructionCargo().stream().allMatch(s -> s.getCount() == 64)
                && worker.inventory().getItem(slots[0]).getCount() == 11, "Pickup mixed personal stock or overfilled a slot");
        for (int i = 0; i < 83; i++)
            h.assertTrue(materials.place(worker, storage, Blocks.IRON_BLOCK, () -> true), "Could not use a loaded part");
        var tag = new CompoundTag();
        tag.put("sources", materials.save());
        worker.load(worker.saveWithoutId(new CompoundTag()));
        var restored = new ConstructionMaterials(inventory);
        restored.load(tag);
        // チェストへ戻す160個のうち、最初は1枠だけ空ける。樽の分は先に返せる。
        for (int i = 1; i < inventory.getSlots(); i++) inventory.setStackInSlot(i, new ItemStack(Items.DIRT, 64));
        for (int i = 1; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.DIRT, 64));
        restored.giveBack(worker, storage, false);
        h.assertTrue(chest.countItem(Items.IRON_BLOCK) == 64 && barrel.countItem(Items.IRON_BLOCK) == 32
                && worker.inventory().countItem(Items.IRON_BLOCK) == 11 + 96, "Failed to retain the unreturned stacks");
        chest.setItem(1, ItemStack.EMPTY);
        chest.setItem(2, ItemStack.EMPTY);
        restored.giveBack(worker, storage, false);
        restored.giveBack(worker, storage, false);
        h.assertTrue(chest.countItem(Items.IRON_BLOCK) == 160 && barrel.countItem(Items.IRON_BLOCK) == 32
                && worker.inventory().countItem(Items.IRON_BLOCK) == 11 && worker.constructionCargo().isEmpty()
                && restored.save().isEmpty(), "Bulk return lost, duplicated, or retained a part");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stationLeavesWorkConsoleReservationsInSharedChest(GameTestHelper h) {
        var player = TestScope.player(h);
        var storage = storage(h, player.getUUID());
        h.setBlock(AT.east(), Blocks.CHEST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.east());
        chest.setItem(0, new ItemStack(Items.IRON_BLOCK, 2));
        chest.setItem(1, new ItemStack(Items.IRON_BLOCK, 4));
        h.setBlock(AT.east(2), SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.east(2));
        var worker = guard(h, player.getUUID(), console.getBlockPos().south());
        h.assertTrue(console.start(player, new ItemStack(Items.IRON_BLOCK), 3, List.of(worker.getUUID()), null) == null,
                "Could not reserve three blocks for the console");
        var order = console.orders().get(0);
        try {
            h.assertTrue(storage.counts().equals(Map.of(Blocks.IRON_BLOCK, 3)), "Stock did not exclude the reservation");
            var load = storage.take(Blocks.IRON_BLOCK, 6);
            h.assertTrue(load != null && load.stack().getCount() == 3 && chest.countItem(Items.IRON_BLOCK) == 3
                    && storage.take(Blocks.IRON_BLOCK, 1) == null, "Took material reserved by a work order");
        } finally {
            console.cancel(order.id, null);
        }
        h.assertTrue(storage.counts().equals(Map.of(Blocks.IRON_BLOCK, 3)), "Cancelled order still holds material");
        h.succeed();
    }
}
