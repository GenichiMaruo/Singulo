package io.github.genichimaruo.singulo.fabric;

import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.reload;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.savedCredit;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.supply;
import static io.github.genichimaruo.singulo.fabric.BlueprintBoardGameTests.item;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.item.UsesData;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Seven copper batches cover both the complete ring wiring and seven actual collision pairs. */
final class AcceleratorProduction {
    private final GameTestHelper h;
    private final ServerLevel level;
    private final ProcessingMachine press, kiln, reactor, tower;
    private final SimpleContainer stock = new SimpleContainer(24), products = new SimpleContainer(1);
    private final Player builder;
    private final BlockPos controller, inlet, outlet, barrel;
    private Accelerator ring;
    private AcceleratorMenu paused;
    private int dust = 560, firing, copper = 2800, nitrogen = 28, coils, wires, upstream, budget, charged;

    AcceleratorProduction(GameTestHelper h) {
        this.h = h;
        level = h.getLevel();
        press = machine(22, SinguloFabric.COMPRESSOR);
        kiln = machine(24, SinguloFabric.KILN);
        reactor = machine(26, SinguloFabric.CATALYTIC_REACTOR);
        tower = BlueprintBoardGameTests.sevenLevelTower(h, h.absolutePos(new BlockPos(24, 2, 12)));
        builder = h.makeMockPlayer(GameType.SURVIVAL);
        controller = h.absolutePos(new BlockPos(5, 2, 3));
        inlet = controller.west();
        outlet = controller.east();
        barrel = outlet.above();
    }

    private ProcessingMachine machine(int x, Block block) {
        var at = new BlockPos(x, 2, 3);
        h.setBlock(at, block);
        return h.getBlockEntity(at);
    }

    private boolean pay(ProcessingMachine m, int rate) {
        if (m.energy().getAmount() != 0) return false;
        supply(h, m.getBlockPos(), rate);
        upstream += rate;
        return true;
    }

    private void tick() {
        if (dust > 0 && pay(press, 40)) dust--;
        if (firing > 0 && pay(kiln, 40)) firing--;
        if (copper > 0 && pay(reactor, 300)) copper--;
        if (tower.towerHeight() == 7) {
            if (nitrogen > 0 && pay(tower, 1786)) nitrogen--;
            if (coils > 0 && pay(tower, 300)) coils--;
            if (wires > 0 && pay(tower, 200)) wires--;
        }
        if (budget > 0 && ring.powerPort().getAmount() == 0) {
            int amount = Math.min(6_000, budget);
            supply(h, inlet, amount);
            budget -= amount;
            charged += amount;
        }
    }

    void run() {
        press.inventory().setItem(0, new ItemStack(Items.TUFF, 56));
        reactor.inventory().setItem(0, new ItemStack(Items.RAW_COPPER, 56));
        var water = FluidStorage.SIDED.find(level, reactor.getBlockPos(), Direction.UP);
        try (var tx = Transaction.openOuter()) {
            long amount = 7 * FluidConstants.BUCKET / 4;
            h.assertTrue(water.insert(FluidVariant.of(Fluids.WATER), amount, tx) == amount, "Reactor water");
            tx.commit();
        }
        h.onEachTick(this::tick);
        h.startSequence().thenWaitUntil(() -> output(press, "zinc_dust", 7)).thenExecute(() -> {
            move(press.getBlockPos(), kiln.getBlockPos(), item("zinc_dust").getItem(), 7);
            h.assertTrue(dust == 0 && press.energy().getAmount() == 0 && press.inventory().isEmpty(), "Tuff settlement");
            firing = 700;
        }).thenWaitUntil(() -> output(kiln, "zinc_ingot", 7)).thenExecute(() -> {
            add(kiln.inventory().removeItem(kiln.outputSlot(), 7));
            h.assertTrue(firing == 0 && kiln.energy().getAmount() == 0 && kiln.inventory().isEmpty(), "Zinc cost");
            kiln.inventory().setItem(0, item("raw_meteoric_iron").copyWithCount(8));
            firing = 480;
        }).thenWaitUntil(() -> output(kiln, "meteoric_iron_ingot", 8)).thenExecute(() ->
                add(kiln.inventory().removeItem(kiln.outputSlot(), 8)))
        .thenWaitUntil(() -> h.assertTrue(reactor.inventory().countItem(Items.COPPER_INGOT) == 42, "Refining"))
        .thenExecute(this::wind)
        .thenWaitUntil(() -> output(tower, "superconducting_coil", 20)).thenExecute(() -> {
            var cells = tower.inventory();
            var made = cells.removeItem(tower.outputSlot(), 20);
            h.assertTrue(coils == 0 && tower.energy().getAmount() == 0 && tower.nitrogenAmount() == 0
                    && cells.removeItem(4, 1).is(SinguloFabric.DEGRADED_CONTROL_UNIT) && cells.isEmpty(), "Coil costs");
            cells.setItem(0, made.split(8));
            add(made);
            wires = 8 * 143;
        }).thenWaitUntil(() -> output(tower, "superconducting_wire", 24)).thenExecute(this::build)
        .thenIdle(3).thenExecute(() -> {
            h.assertTrue(ring.side() == 0 && port(inlet).owner() == null && port(outlet).owner() == null,
                    "Missing corner accepted");
            place(Accelerator.magnet, controller.offset(-3, 0, 1));
            h.assertTrue(stock.countItem(Accelerator.magnet.asItem()) == 1
                    && stock.countItem(item("superconducting_coil").getItem()) == 2
                    && stock.countItem(item("superconducting_wire").getItem()) == 1
                    && stock.countItem(item("zinc_ingot").getItem()) == 7
                    && stock.getItems().stream().mapToInt(ItemStack::getCount).sum() == 11, "Unexpected part surplus");
        }).thenWaitUntil(() -> h.assertTrue(ring.side() == 16 && port(inlet).owner() == ring
                && port(outlet).owner() == ring, "Manufactured ring or ports unformed"))
        .thenExecute(this::start)
        .thenWaitUntil(() -> h.assertTrue(budget == 0 && ring.menuValue(0) == 100, "First half collision"))
        .thenExecute(this::pause).thenIdle(4).thenExecute(this::resume)
        .thenWaitUntil(() -> h.assertTrue(budget == 0 && ring.powerPort().getAmount() == 0, "Last FE stall"))
        .thenExecute(this::finish).thenWaitUntil(() -> h.assertTrue(bin().countItem(HawkingAssembly.RAW) == 7 && ring.slots.isEmpty(),
                "Missing automatic export")).thenExecute(this::collect)
        .thenIdle(17).thenExecute(() -> {
            h.assertTrue(ring.side() == 16 && ring.slots.isEmpty() && ring.powerPort().getAmount() == 0
                    && savedCredit(ring) == 0 && bin().countItem(HawkingAssembly.RAW) == 0
                    && products.countItem(HawkingAssembly.RAW) == 7, "Replayed collision after extraction");
            System.out.println("SINGULO_ACCELERATOR_PRODUCTION_OK copper=42 zinc=7 bismuth=7 meteor=8 coils=20 wires=24"
                    + " crafts=33 tubes=45 magnets=15 ports=2 side=16 upstreamFE=" + upstream
                    + " paused=60000 reload=2 lastFE=1 collisionFE=" + charged + " nihonium=7 repeat=0");
        }).thenSucceed();
    }

    private void output(ProcessingMachine m, String id, int count) {
        h.assertTrue(EntanglementSynthesizer.matches(m.inventory().getItem(m.outputSlot()), id, count), "Missing " + id);
    }

    private void wind() {
        var bag = reactor.inventory();
        h.assertTrue(copper == 0 && firing == 0 && kiln.energy().getAmount() == 0 && kiln.inventory().isEmpty()
                && reactor.energy().getAmount() == 0 && reactor.waterInput().getAmount() == 0
                && bag.countItem(item("bismuth_ingot").getItem()) == 7 && nitrogen == 0
                && tower.nitrogenAmount() == FluidConstants.BUCKET / 5 && tower.energy().getAmount() == 0,
                "Refining or cooling settlement");
        var refined = bag.removeItem(reactor.outputSlot(), 42);
        add(refined.split(2));
        var cells = tower.inventory();
        cells.setItem(0, refined);
        cells.setItem(1, new ItemStack(Items.REDSTONE, 20));
        cells.setItem(2, item("steel_plate").copyWithCount(10));
        cells.setItem(3, item("ceramic_substrate").copyWithCount(10));
        var unit = new ItemStack(SinguloFabric.CONTROL_UNIT);
        unit.set(SinguloFabric.USES, new UsesData(11, 16, 0));
        cells.setItem(4, unit);
        coils = 5 * 429;
    }

    private void add(ItemStack stack) {
        h.assertTrue(!stack.isEmpty() && stock.addItem(stack).isEmpty(), "Part overflow");
    }

    private ItemStack remove(Item item) {
        for (int i = 0; i < stock.getContainerSize(); ++i)
            if (stock.getItem(i).is(item)) return stock.removeItem(i, 1);
        throw new AssertionError("Missing part " + item);
    }

    private void craft(CraftingMenu bench, Player player, String id, int expected, int jobs, String pattern) {
        for (int job = 0; job < jobs; job++) {
            for (int i = 0; i < 9; i++) {
                var part = switch (pattern.charAt(i)) {
                    case 'P' -> item("steel_plate").getItem();
                    case 'F' -> item("basic_frame").getItem();
                    case 'W' -> item("superconducting_wire").getItem();
                    case 'O' -> item("superconducting_coil").getItem();
                    case 'T' -> Accelerator.tube.asItem();
                    case 'M' -> item("meteoric_iron_ingot").getItem();
                    case 'K' -> item("ceramic_substrate").getItem();
                    case 'B' -> item("basic_circuit").getItem();
                    case 'D' -> Items.DIAMOND;
                    case 'G' -> Items.GLASS;
                    case 'I' -> Items.IRON_INGOT;
                    case 'C' -> Items.COPPER_INGOT;
                    case ' ' -> null;
                    default -> throw new IllegalArgumentException(pattern);
                };
                if (part != null) bench.getSlot(i + 1).set(remove(part));
            }
            bench.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(EntanglementSynthesizer.matches(bench.getCarried(), id, expected), "Workbench result " + id);
            add(bench.getCarried());
            bench.setCarried(ItemStack.EMPTY);
            for (int i = 0; i <= 9; i++) h.assertTrue(!bench.getSlot(i).hasItem(), "Unspent grid " + id);
        }
    }

    private void build() {
        add(tower.inventory().removeItem(tower.outputSlot(), 24));
        h.assertTrue(wires == 0 && tower.inventory().isEmpty() && tower.energy().getAmount() == 0
                && upstream == 1_831_908, "Wrong upstream FE or tower surplus");
        add(item("steel_plate").copyWithCount(64));
        add(item("steel_plate").copyWithCount(44));
        add(item("basic_frame").copyWithCount(32));
        add(item("ceramic_substrate").copyWithCount(2));
        add(item("basic_circuit").copyWithCount(2));
        add(new ItemStack(Items.GLASS, 46));
        add(new ItemStack(Items.DIAMOND));
        add(new ItemStack(Items.IRON_INGOT, 4));
        var table = h.absolutePos(new BlockPos(23, 2, 6));
        level.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
        // The vanilla GameTest server mock always reports Creative, even after setGameMode.
        var profile = new GameProfile(UUID.randomUUID(), "ring-builder");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(table.getX() + .5, table.getY(), table.getZ() + 1.5);
            var bench = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, table));
            player.containerMenu = bench;
            h.assertTrue(!player.isCreative() && !player.isSpectator() && bench.stillValid(player), "Table out of reach");
            craft(bench, player, "accelerator_tube", 2, 23, "PWP" + "GFG" + "P P");
            craft(bench, player, "accelerator_focusing_magnet", 2, 8, " F " + "POP" + " M ");
            craft(bench, player, "accelerator_controller", 1, 1, "KDK" + "OTO" + " B ");
            craft(bench, player, "multiblock_port", 2, 1, "I I" + "CBC" + "IFI");
        } finally {
            player.containerMenu = player.inventoryMenu;
            level.getServer().getPlayerList().remove(player);
        }
        var origin = controller.offset(-3, 0, 1);
        for (int x = 0; x < 16; ++x) for (int z = 0; z < 16; ++z) {
            boolean edgeX = x == 0 || x == 15, edgeZ = z == 0 || z == 15;
            if ((!edgeX && !edgeZ) || (x == 0 && z == 0)) continue;
            place(edgeX && edgeZ || z == 0 && x <= 11 ? Accelerator.magnet : Accelerator.tube, origin.offset(x, 0, z));
        }
        place(Accelerator.controller, controller);
        place(AcceleratorPort.block, inlet);
        place(AcceleratorPort.block, outlet);
        level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
        ring = (Accelerator) level.getBlockEntity(controller);
    }

    private void place(Block part, BlockPos pos) {
        var stack = remove(part.asItem());
        builder.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5);
        builder.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        h.assertTrue(level.isEmptyBlock(pos) && ((BlockItem) stack.getItem()).place(
                new BlockPlaceContext(builder, InteractionHand.MAIN_HAND, stack, hit)).consumesAction()
                && stack.isEmpty() && level.getBlockState(pos).is(part), "Unplaced " + part);
    }

    private AcceleratorPort port(BlockPos pos) { return (AcceleratorPort) level.getBlockEntity(pos); }
    private Container bin() { return (Container) level.getBlockEntity(barrel); }

    private void move(BlockPos from, BlockPos to, Item type, int count) {
        var src = ItemStorage.SIDED.find(level, from, Direction.DOWN);
        var dest = ItemStorage.SIDED.find(level, to, Direction.UP);
        h.assertTrue(StorageUtil.move(src, dest, ItemVariant.of(type)::equals, count + 1, null) == count, "Transfer " + type);
    }

    private void start() {
        move(reactor.getBlockPos(), inlet, item("bismuth_ingot").getItem(), 7);
        var target = ItemStorage.SIDED.find(level, inlet, Direction.DOWN);
        var zinc = ItemVariant.of(item("zinc_ingot"));
        h.assertTrue(reactor.inventory().isEmpty() && StorageUtil.move(InventoryStorage.of(stock, null),
                target, zinc::equals, 8, null) == 7 && stock.countItem(zinc.getItem()) == 0, "Collision feed");
        budget = 60_000;
    }

    private void pause() {
        builder.setPos(controller.getX() + .5, controller.getY(), controller.getZ() - 1);
        paused = AcceleratorMenu.at(2, builder, inlet);
        builder.containerMenu = paused;
        h.assertTrue(paused != null && ring.menuValue(1) == 200 && ring.menuValue(4) == 600
                && savedCredit(ring) == 60_000 && ring.powerPort().getAmount() == 0
                && paused.clickMenuButton(builder, ProcessingMachineMenu.TOGGLE_POWER), "Half-paid pause");
        supply(h, outlet, 6_000);
        charged += 6_000;
        ring = reload(h, controller);
    }

    private void resume() {
        h.assertTrue(!paused.clickMenuButton(builder, ProcessingMachineMenu.TOGGLE_POWER)
                && ring.side() == 16 && port(inlet).owner() == ring && port(outlet).owner() == ring
                && ring.menuValue(5) == ProcessingMachine.OFF && savedCredit(ring) == 60_000
                && ring.powerPort().getAmount() == 6_000 && ring.slots.countItem(item("zinc_ingot").getItem()) == 7
                && ring.slots.countItem(item("bismuth_ingot").getItem()) == 7 && bin().isEmpty(), "Stopped work or linkage");
        var menu = AcceleratorMenu.at(3, builder, outlet);
        builder.containerMenu = menu;
        h.assertTrue(menu != null && menu.clickMenuButton(builder, ProcessingMachineMenu.TOGGLE_POWER), "Resume");
        builder.containerMenu = builder.inventoryMenu;
        budget = 839_999 - charged;
    }

    private void finish() {
        h.assertTrue(charged == 839_999 && savedCredit(ring) == 119_999 && bin().countItem(HawkingAssembly.RAW) == 6
                && ring.slots.countItem(item("zinc_ingot").getItem()) == 1
                && ring.slots.countItem(item("bismuth_ingot").getItem()) == 1, "Last FE or early output");
        supply(h, inlet, 1);
        charged++;
    }

    private void collect() {
        var source = ItemStorage.SIDED.find(level, barrel, Direction.DOWN);
        var sink = InventoryStorage.of(products, null);
        var raw = ItemVariant.of(HawkingAssembly.RAW);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(StorageUtil.move(source, sink, raw::equals, 8, tx) == 7, "Barrel withdrawal");
        }
        h.assertTrue(products.isEmpty() && StorageUtil.move(source, sink, raw::equals, 8, null) == 7
                && ring.slots.isEmpty() && savedCredit(ring) == 0 && ring.powerPort().getAmount() == 0, "Final debit or rollback");
        ring = reload(h, controller);
    }
}
