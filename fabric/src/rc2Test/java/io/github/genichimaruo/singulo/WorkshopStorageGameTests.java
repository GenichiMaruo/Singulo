package io.github.genichimaruo.singulo;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.work.Chemicals;
import io.github.genichimaruo.singulo.android.work.FluidSamples;
import io.github.genichimaruo.singulo.android.work.ItemCount;
import io.github.genichimaruo.singulo.android.work.LiquidStores;
import io.github.genichimaruo.singulo.android.work.PathRule;
import io.github.genichimaruo.singulo.android.work.QioStores;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkConsoleMenu;
import io.github.genichimaruo.singulo.api.android.AndroidRecipe;
import io.github.genichimaruo.singulo.api.android.AndroidSharedStorage;
import io.github.genichimaruo.singulo.api.android.FabricAndroidStorage;
import io.github.genichimaruo.singulo.forge.JetForgeBlockEntity;
import io.github.genichimaruo.singulo.platform.RecipeConditions;
import io.github.genichimaruo.singulo.platform.capabilities.FluidBridge;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;

/** Test providers only. No dependency on another mod or an extra registry entry. */
public final class WorkshopStorageGameTests implements FabricGameTest {
    private static final ResourceLocation GAS = ResourceLocation.parse("singulo_test:gas");

    @GameTest(template = EMPTY_STRUCTURE)
    public void displayedComponentVariantReachesProcessAndAssemblyCards(GameTestHelper h) {
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        var console = (WorkConsoleBlockEntity) h.getBlockEntity(pos);
        var ops = h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var recipe = RecipeConditions.translate(JsonParser.parseString("""
                {"station":"compressor","time":1,"ingredients":[{"ingredient":[
                  {"type":"neoforge:components","items":"minecraft:stone","components":{"minecraft:repair_cost":1}},
                  {"type":"neoforge:components","items":"minecraft:stone","components":{"minecraft:repair_cost":7}}
                ]}],"result":{"id":"minecraft:gravel"}}
                """).getAsJsonObject());
        var shown = new ItemStack(Items.STONE);
        shown.set(DataComponents.REPAIR_COST, 7);
        var process = MachineRecipe.CODEC.codec().parse(ops, recipe).getOrThrow();
        console.setMachineProcess(process, List.of(shown));
        h.assertTrue(ItemStack.matches(console.encoder().getItem(0), shown), "Wrong processing sample");
        recipe.addProperty("station", "precision_assembler");
        var assembly = MachineRecipe.CODEC.codec().parse(ops, recipe).getOrThrow();
        console.setMachineProcess(assembly, List.of(shown));
        h.assertTrue(console.mode() == WorkConsoleBlockEntity.MODE_ASSEMBLY
                        && ItemStack.matches(console.board().getItem(0), shown), "Wrong assembly sample");
        shown.set(DataComponents.REPAIR_COST, 9);
        console.setMachineProcess(process, List.of(shown));
        h.assertTrue(console.encoder().getItem(0).getOrDefault(DataComponents.REPAIR_COST, 0) == 1,
                "Accepted a component value absent from all server examples");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void processSamplesFitExactlyOrKeepPreviousCard(GameTestHelper h) {
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        var console = (WorkConsoleBlockEntity) h.getBlockEntity(pos);
        var half = FluidSamples.of(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 500_000));
        var exact = FluidSamples.withAmount(half, 1_000_000);
        var tooMuch = FluidSamples.withAmount(half, 1_000_001);
        var previous = new ItemStack(Items.GOLD_INGOT);
        var gold = List.of(previous);
        var next = List.of(new ItemStack(Items.IRON_INGOT));
        int originalMode = console.mode();
        console.setProcess(List.of(half, half, half), next);
        h.assertTrue(console.mode() == originalMode, "Overflow changed the encoder mode");
        h.assertTrue(WorkConsoleBlockEntity.canSetProcess(List.of(half, half), gold), "Exact mB limit rejected");
        console.setProcess(List.of(half, half), gold);
        for (var invalid : List.of(List.of(exact, FluidSamples.withAmount(half, 1)), List.of(tooMuch),
                List.of(new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE)))) {
            h.assertFalse(WorkConsoleBlockEntity.canSetProcess(invalid, next), "JEI accepted a truncated sample");
            console.setProcess(invalid, next);
        }
        console.setProcess(next, List.of(tooMuch));
        console.setProcess(next, List.of(half, half, half, half));
        h.assertTrue(ItemStack.matches(console.encoder().getItem(0), exact)
                        && ItemStack.matches(console.encoder().getItem(WorkConsoleBlockEntity.RESULT), previous),
                "A rejected transfer changed the previous order");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void shiftDoubleClickOnlyMovesMatchingConsoleRouteCards(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 1, 2));
        var level = h.getLevel();
        level.setBlockAndUpdate(pos, SinguloBlocks.ANDROID_WORK_CONSOLE.get().defaultBlockState());
        var console = (WorkConsoleBlockEntity) level.getBlockEntity(pos);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getCenter());
        console.setOwner(UUID.randomUUID());
        var permit = new ItemStack(SinguloItems.SHIELD_PERMIT.get());
        console.permit().setStackInSlot(0, permit.copy());
        var card = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
        var labelled = card.copy();
        labelled.set(DataComponents.CUSTOM_NAME, Component.literal("Spare"));
        console.routes().setStackInSlot(0, card.copy());
        console.routes().setStackInSlot(PathRule.COLS, labelled.copy());
        console.routes().setStackInSlot(PathRule.COLS * 2, card.copy());
        console.outbox().setItem(0, card.copy());
        var menu = (WorkConsoleMenu) console.createMenu(1, player.getInventory(), player);
        menu.setCarried(card.copy());
        menu.clicked(WorkConsoleMenu.SLOT_GRID, 0, ClickType.PICKUP, player);
        menu.setCarried(ItemStack.EMPTY);
        h.assertTrue(menu.clickMenuButton(player, WorkConsoleMenu.BUTTON_ROUTES_ON), "Could not open the routes page");
        var first = menu.getSlot(WorkConsoleMenu.SLOT_ROUTE);
        var locked = menu.getSlot(WorkConsoleMenu.SLOT_PERMIT);
        var sample = menu.getSlot(WorkConsoleMenu.SLOT_GRID);
        h.assertTrue(first.isActive() && !locked.mayPickup(player) && !sample.mayPickup(player)
                && first.container != locked.container && first.container != sample.container,
                "Quick-move groups included a locked permit or a virtual slot");
        // AbstractContainerScreen.mouseReleased uses this predicate for a shift-double-click.
        var lastQuickMoved = first.getItem().copy();
        menu.clicked(first.index, 0, ClickType.QUICK_MOVE, player);
        for (var slot : menu.slots) {
            if (slot.mayPickup(player) && slot.hasItem() && slot.container == first.container
                    && AbstractContainerMenu.canItemQuickReplace(slot, lastQuickMoved, true)) {
                menu.clicked(slot.index, 0, ClickType.QUICK_MOVE, player);
            }
        }
        h.assertTrue(player.getInventory().countItem(card.getItem()) == 2 && !first.hasItem()
                && console.routes().getStackInSlot(PathRule.COLS * 2).isEmpty()
                && ItemStack.matches(console.routes().getStackInSlot(PathRule.COLS), labelled)
                && ItemStack.matches(sample.getItem(), card) && ItemStack.matches(locked.getItem(), permit)
                && ItemStack.matches(console.outbox().getItem(0), card) && menu.getCarried().isEmpty(),
                "Quick move missed matching rows or moved a different component, sample, permit or outbox item");
        h.succeed();
    }

    /** The water chamber dispenses whole buckets. The lava chamber permits partial draws. */
    private record Chamber(ContainerItemContext context, String key, FluidVariant fluid, boolean whole)
            implements SingleSlotStorage<FluidVariant> {
        @Override public long getAmount() {
            return context.getItemVariant().toStack().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                    .copyTag().getLong(key);
        }
        @Override public long getCapacity() { return 1000 * FluidStack.MB; }
        @Override public boolean isResourceBlank() { return getAmount() == 0; }
        @Override public FluidVariant getResource() { return isResourceBlank() ? FluidVariant.blank() : fluid; }
        @Override public long insert(FluidVariant resource, long max, TransactionContext tx) { return 0; }
        @Override public long extract(FluidVariant resource, long max, TransactionContext tx) {
            if (!resource.equals(fluid)) return 0;
            long held = getAmount();
            if (held == 0 || max <= 0 || whole && max < held) return 0;
            long moved = Math.min(held, max);
            var copy = context.getItemVariant().toStack();
            CustomData.update(DataComponents.CUSTOM_DATA, copy, tag -> tag.putLong(key, held - moved));
            return context.exchange(ItemVariant.of(copy), 1, tx) == 1 ? moved : 0;
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidPreservesOtherFluidsInMultiTankItems(GameTestHelper h) {
        FluidStorage.ITEM.registerForItems((stack, context) -> {
            if (!stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains("test_water")) return null;
            return new CombinedStorage<FluidVariant, Chamber>(List.of(
                    new Chamber(context, "test_water", FluidVariant.of(Fluids.WATER), true),
                    new Chamber(context, "test_lava", FluidVariant.of(Fluids.LAVA), false)));
        }, Items.ECHO_SHARD);
        var android = new BladeAndroid(SinguloEntities.BLADE_ANDROID.get(), h.getLevel());
        android.inventory().setItem(RuinAndroid.SLOT_TANK,
                new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("android_tank_upgrade"))));
        int capacity = android.fluidCapacity();
        var water = new FluidStack(Fluids.WATER, capacity - 500);
        h.assertTrue(android.hasTank() && capacity >= 1000 && android.fillTanks(water, false) == capacity - 500,
                "Android fixture did not leave half a bucket free");
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var item = new ItemStack(Items.ECHO_SHARD);
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> {
            tag.putLong("test_water", 1000 * FluidStack.MB);
            tag.putLong("test_lava", 500 * FluidStack.MB);
        });
        player.containerMenu.setCarried(item.copy());
        h.assertTrue(!android.useTankContainer(player, 0) && ItemStack.matches(player.containerMenu.getCarried(), item)
                && android.tankAmount(water) == capacity - 500, "A rejected bucket silently drained the lava chamber");
        android.drainTanks(water, 500, false);
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.putLong("test_water", 0));
        h.assertTrue(android.useTankContainer(player, 0) && ItemStack.matches(player.containerMenu.getCarried(), item)
                && android.tankAmount(water) == capacity, "A full bucket should move without touching the other chamber");
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.putLong("test_lava", 0));
        h.assertTrue(android.useTankContainer(player, 1) && ItemStack.matches(player.containerMenu.getCarried(), item)
                && android.tankAmount(new FluidStack(Fluids.LAVA, 1)) == 500, "The remaining lava could not be recovered");
        player.containerMenu.setCarried(new ItemStack(Items.BUCKET));
        h.assertTrue(android.useTankContainer(player, 0) && player.containerMenu.getCarried().is(Items.WATER_BUCKET)
                && android.tankAmount(water) == capacity - 1000, "A vanilla bucket lost water on withdrawal");
        h.succeed();
    }

    private static void fillInventory(Player player) {
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidReturnsStackedContainersAtomically(GameTestHelper h) {
        var android = new BladeAndroid(SinguloEntities.BLADE_ANDROID.get(), h.getLevel());
        android.inventory().setItem(RuinAndroid.SLOT_TANK,
                new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("android_tank_upgrade"))));
        var water = new FluidStack(Fluids.WATER, 1000);
        h.assertTrue(android.hasTank() && android.fillTanks(water, false) == 1000, "Missing Android fixture water");
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var buckets = new ItemStack(Items.BUCKET, 2);
        player.containerMenu.setCarried(buckets.copy());
        fillInventory(player);
        h.assertTrue(!android.useTankContainer(player, 0) && android.tankAmount(water) == 1000
                && ItemStack.matches(buckets, player.containerMenu.getCarried()), "Full inventory consumed or dropped a bucket");
        player.getInventory().setItem(8, ItemStack.EMPTY);
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(android.useTankContainer(player, 0) && android.tankAmount(water) == 0
                    && player.containerMenu.getCarried().getCount() == 1 && player.getInventory().getItem(8).is(Items.WATER_BUCKET),
                    "The filled bucket was not returned to the only free slot");
        }
        h.assertTrue(android.tankAmount(water) == 1000 && player.getInventory().getItem(8).isEmpty()
                && ItemStack.matches(buckets, player.containerMenu.getCarried()), "Aborting duplicated water or lost a bucket");
        h.assertTrue(android.useTankContainer(player, 0) && android.tankAmount(water) == 0
                && ItemStack.matches(new ItemStack(Items.BUCKET), player.containerMenu.getCarried())
                && player.getInventory().getItem(8).is(Items.WATER_BUCKET), "Commit did not move exactly one bucket");
        h.succeed();
    }

    private record Tank(ContainerItemContext context, ResourceLocation type, long capacity, Runnable onMove)
            implements SingleSlotStorage<ResourceLocation> {
        Tank(ContainerItemContext context) { this(context, GAS, 4_000_000_000L, null); }

        static Tank filled(ResourceLocation type, long quantity) {
            var stack = new ItemStack(Items.STICK);
            stack.set(SinguloComponents.VAULT_COUNT.get(), quantity);
            var contents = InventoryStorage.of(new SimpleContainer(stack), null);
            return new Tank(ContainerItemContext.ofSingleSlot(contents.getSlot(0)), type, Long.MAX_VALUE, null);
        }
        @Override public long getAmount() {
            return context.getItemVariant().toStack().getOrDefault(SinguloComponents.VAULT_COUNT.get(), 0L);
        }
        @Override public long getCapacity() { return capacity; }
        @Override public boolean isResourceBlank() { return getAmount() == 0; }
        @Override public ResourceLocation getResource() { return type; }
        @Override public long insert(ResourceLocation resource, long max, TransactionContext tx) {
            return resource.equals(type) ? change(Math.min(max, getCapacity() - getAmount()), tx) : 0;
        }
        @Override public long extract(ResourceLocation resource, long max, TransactionContext tx) {
            return resource.equals(type) ? change(-Math.min(max, getAmount()), tx) : 0;
        }

        private long change(long delta, TransactionContext tx) {
            if (onMove != null) onMove.run();
            var stack = context.getItemVariant().toStack();
            long next = getAmount() + delta;
            if (stack.is(Items.PRISMARINE_SHARD) || stack.is(Items.PRISMARINE_CRYSTALS)) {
                stack = new ItemStack(next == 0 ? Items.PRISMARINE_SHARD : Items.PRISMARINE_CRYSTALS);
            }
            if (next == 0) stack.remove(SinguloComponents.VAULT_COUNT.get());
            else stack.set(SinguloComponents.VAULT_COUNT.get(), next);
            return context.exchange(ItemVariant.of(stack), 1, tx) == 1 ? Math.abs(delta) : 0;
        }
    }

    // Run immediately after checking the tab without a provider. Registration lasts for
    // the test server's lifetime and must not depend on the ordering of parallel tests.
    static void connectChemicalProvider(GameTestHelper h) {
        FabricAndroidStorage.registerChemical(GAS, new FabricAndroidStorage.Chemical(
                Component.literal("Test gas"), 0xFF123456, null, true));
        var container = new SimpleContainer(new ItemStack(Items.STICK));
        var tank = new Tank(ContainerItemContext.ofSingleSlot(InventoryStorage.of(container, null).getSlot(0)));
        FabricAndroidStorage.CHEMICAL_BLOCK.registerForBlocks((world, pos, state, be, side) ->
                side == Direction.UP ? tank : null, Blocks.LAPIS_BLOCK);
        FabricAndroidStorage.CHEMICAL_ITEM.registerForItems((stack, ctx) -> new Tank(ctx), Items.STICK);
        var cell = new BlockPos(2, 1, 2);
        var at = h.absolutePos(cell);
        h.setBlock(cell, Blocks.LAPIS_BLOCK);
        var key = GAS.toString();
        h.assertTrue(Chemicals.present() && Chemicals.exists(key) && Chemicals.name(key).getString().equals("Test gas")
                && Chemicals.tint(key) == 0x123456 && Chemicals.gaseous(key), "Chemical metadata missing");
        h.assertTrue(Chemicals.store(h.getLevel(), at, Direction.DOWN) == null, "Bypassed chemical tank side");
        var port = Chemicals.store(h.getLevel(), at, Direction.UP);
        h.assertTrue(port != null && port.insert("singulo_test:unknown", 123, false) == 0, "Unknown chemical accepted");
        long amount = 3_000_000_000L;
        h.assertTrue(port.insert(key, amount, true) == amount && port.contents().isEmpty(), "Simulation mutated tank");
        h.assertTrue(port.insert(key, amount, false) == amount && port.contents().equals(Map.of(key, amount)),
                "Chemical count changed units or overflowed");
        var item = new ItemStack(Items.STICK);
        var handheld = Chemicals.itemStore(item);
        h.assertTrue(handheld != null && Chemicals.itemStore(item.copyWithCount(2)) == null, "Stacked tank accepted");
        try (var outer = Transaction.openOuter()) {
            long drained = port.extract(key, 543, false);
            h.assertTrue(drained == 543 && handheld.insert(key, drained, false) == drained
                    && Chemicals.contained(item).equals(Map.entry(key, drained)), "Item mutation not visible within transaction");
        }
        h.assertTrue(port.amount(key) == amount && handheld.amount(key) == 0 && Chemicals.contained(item) == null,
                "Nested rollback lost gas or left phantom gas in an item");
        h.assertTrue(handheld.insert(key, 100, false) == 100 && handheld.extract(key, 101, false) == 100
                && ItemStack.matches(item, new ItemStack(Items.STICK)), "Tank did not return to its empty state");
        h.setBlock(cell, Blocks.AIR);
        h.assertTrue(port.contents().isEmpty() && port.amount(key) == 0 && port.extract(key, 1, false) == 0
                && port.insert(key, 1, false) == 0 && tank.getAmount() == amount,
                "Removing a chemical port left its previous network available");
        verifyChemicalExchange(h);
        verifyConsole(h, cell);
    }

    private static void verifyChemicalExchange(GameTestHelper h) {
        var reenter = new AtomicReference<Runnable>();
        FabricAndroidStorage.CHEMICAL_ITEM.registerForItems((stack, ctx) -> new Tank(ctx, GAS, 4_000_000_000L, () -> {
            var callback = reenter.getAndSet(null);
            if (callback != null) callback.run();
        }), Items.PRISMARINE_SHARD, Items.PRISMARINE_CRYSTALS);
        var full = new ItemStack(Items.PRISMARINE_CRYSTALS);
        full.set(SinguloComponents.VAULT_COUNT.get(), 571L);
        var key = GAS.toString();
        h.assertTrue(Chemicals.itemStore(full).extract(key, 571, false) == 0 && Chemicals.contained(full).getValue() == 571,
                "A reference-only caller lost the replacement item");
        var android = new BladeAndroid(SinguloEntities.BLADE_ANDROID.get(), h.getLevel());
        android.inventory().setItem(RuinAndroid.SLOT_TANK,
                new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("android_gas_tank_upgrade"))));
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        fillInventory(player);
        player.containerMenu.setCarried(full.copyWithCount(2));
        h.assertTrue(!android.useChemContainer(player, 0) && android.chemAmount(key) == 0
                && ItemStack.matches(full.copyWithCount(2), player.containerMenu.getCarried()),
                "A chemical container was lost when there was no space to return it");
        player.containerMenu.setCarried(full.copy());
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(android.useChemContainer(player, 0) && player.containerMenu.getCarried().is(Items.PRISMARINE_SHARD)
                    && android.chemAmount(key) == 571, "Could not replace the cursor with an empty chemical container");
        }
        h.assertTrue(android.chemAmount(key) == 0 && ItemStack.matches(full, player.containerMenu.getCarried()),
                "Aborting a chemical exchange changed the tank or cursor");
        var other = h.makeMockPlayer(GameType.SURVIVAL);
        other.containerMenu.setCarried(full.copy());
        reenter.set(() -> h.assertTrue(!android.useChemContainer(other, 0) && android.fillChem(key, 571, false) == 0,
                "A nested deposit could overwrite another player's chemical transfer"));
        h.assertTrue(android.useChemContainer(player, 0) && reenter.get() == null && android.chemAmount(key) == 571
                && player.containerMenu.getCarried().is(Items.PRISMARINE_SHARD)
                && ItemStack.matches(full, other.containerMenu.getCarried()), "A nested deposit consumed two containers");
        var empty = new ItemStack(Items.PRISMARINE_SHARD);
        other.containerMenu.setCarried(empty.copy());
        reenter.set(() -> h.assertTrue(!android.useChemContainer(other, 0) && !android.clearChem(0)
                && android.drainChem(key, 571, false) == 0, "A nested withdrawal spent already committed chemicals"));
        h.assertTrue(android.useChemContainer(player, 0) && reenter.get() == null && android.chemAmount(key) == 0
                && ItemStack.matches(full, player.containerMenu.getCarried()) && ItemStack.matches(empty, other.containerMenu.getCarried()),
                "A nested withdrawal duplicated the tank contents");
    }

    /** A separator with two different products, one visible through two faces, plus unlimited storage. */
    private static void verifyConsole(GameTestHelper h, BlockPos cell) {
        var other = ResourceLocation.parse("singulo_test:second");
        FabricAndroidStorage.registerChemical(other, new FabricAndroidStorage.Chemical(
                Component.literal("Second product"), 0xEAFFDD, null, false));
        var first = Tank.filled(GAS, 350);
        var second = Tank.filled(other, 712);
        var unlimited = Tank.filled(GAS, Long.MAX_VALUE);
        FabricAndroidStorage.CHEMICAL_BLOCK.registerForBlocks((world, pos, state, be, side) -> {
            if (side == Direction.EAST || side == Direction.WEST) return first;
            return side == Direction.NORTH ? second : null;
        }, Blocks.RAW_COPPER_BLOCK);
        FabricAndroidStorage.CHEMICAL_BLOCK.registerForBlocks((world, pos, state, be, side) -> unlimited,
                Blocks.RAW_IRON_BLOCK);
        h.setBlock(cell, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity console = h.getBlockEntity(cell);
        verifySharedPorts(h, cell, console);
        h.setBlock(cell.above(), Blocks.RAW_COPPER_BLOCK);
        var stores = LiquidStores.at(h.getLevel(), console.getBlockPos());
        var stock = console.stock();
        for (var product : java.util.List.of(first, second)) {
            long initial = product.getAmount();
            var sample = AndroidRecipe.chemicalSample(product.type().toString(), 1);
            h.assertTrue(stores.amount(sample) == initial && ItemCount.get(stock, sample) == initial
                    && stores.drain(sample, Long.MAX_VALUE, true) == initial && product.getAmount() == initial,
                    "Missing or duplicate chemical output " + product.type());
            h.assertTrue(stores.drain(sample, 5, false) == 5 && product.getAmount() == initial - 5,
                    "Console did not debit the selected tank");
        }
        h.setBlock(cell.west(), Blocks.RAW_IRON_BLOCK);
        var gas = AndroidRecipe.chemicalSample(GAS.toString(), 1);
        h.assertTrue(ItemCount.get(console.stock(), gas) == Long.MAX_VALUE
                && LiquidStores.at(h.getLevel(), console.getBlockPos()).amount(gas) == Long.MAX_VALUE,
                "Combined creative and ordinary stock overflowed");
    }

    private record Shared<T>(long sharedStorageKey, Storage<T> backing) implements Storage<T>, AndroidSharedStorage {
        @Override public Iterator<StorageView<T>> iterator() { return backing.iterator(); }
        @Override public long insert(T type, long max, TransactionContext tx) { return backing.insert(type, max, tx); }
        @Override public long extract(T type, long max, TransactionContext tx) { return backing.extract(type, max, tx); }
    }

    /** Different Fabric views of one network, plus a second network on just one chemical face. */
    private static void verifySharedPorts(GameTestHelper h, BlockPos cell, WorkConsoleBlockEntity console) {
        long network = 0x51234567A1234567L;
        var inventory = InventoryStorage.of(new SimpleContainer(new ItemStack(Items.AMETHYST_SHARD, 17)), null);
        var fluid = new SingleVariantStorage<FluidVariant>() {
            @Override protected FluidVariant getBlankVariant() { return FluidVariant.blank(); }
            @Override protected long getCapacity(FluidVariant variant) { return Long.MAX_VALUE; }
        };
        fluid.variant = FluidVariant.of(Fluids.WATER);
        fluid.amount = 350 * FluidStack.MB;
        var tank = Tank.filled(GAS, 90);
        var separate = Tank.filled(GAS, 25);
        var block = Blocks.LIME_GLAZED_TERRACOTTA;
        var east = h.absolutePos(cell.east());
        ItemStorage.SIDED.registerForBlocks((world, pos, state, be, side) -> new Shared<>(network, inventory), block);
        FluidStorage.SIDED.registerForBlocks((world, pos, state, be, side) -> new Shared<>(network, fluid), block);
        FabricAndroidStorage.CHEMICAL_BLOCK.registerForBlocks((world, pos, state, be, side) ->
                pos.equals(east) && side == Direction.UP ? new Shared<>(network ^ (1L << 40), separate)
                        : new Shared<>(network, tank), block);
        h.setBlock(cell.east(), block);
        h.setBlock(cell.west(), block);
        var stock = console.stock();
        var water = FluidSamples.of(new FluidStack(Fluids.WATER, 1));
        var gas = AndroidRecipe.chemicalSample(GAS.toString(), 1);
        var stores = LiquidStores.at(h.getLevel(), console.getBlockPos());
        h.assertTrue(ItemCount.get(stock, new ItemStack(Items.AMETHYST_SHARD)) == 17 && console.storages().size() == 1,
                "Fabric item adapters lost the shared inventory key");
        h.assertTrue(ItemCount.get(stock, water) == 350 && stores.amount(water) == 350,
                "Shared fluid tank was counted once per interface");
        h.assertTrue(ItemCount.get(stock, gas) == 115 && stores.amount(gas) == 115,
                "Shared chemical tank duplicated or the other network on the same block was lost");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(stores.drain(gas, 115, false) == 115 && tank.getAmount() == 0 && separate.getAmount() == 0,
                    "Shared chemical extraction did not use exactly the two distinct tanks");
        }
        h.assertTrue(stores.amount(gas) == 115 && tank.getAmount() == 90 && separate.getAmount() == 25,
                "Aborting the combined extraction changed one of the networks");
        h.setBlock(cell.east(), Blocks.AIR);
        h.setBlock(cell.west(), Blocks.AIR);
    }

    private record Network(String security, UUID owner, String name, Storage<ItemVariant> items)
            implements FabricAndroidStorage.Frequency {}
    private record Panel(boolean allowsPublicAutomation, Network frequency) implements FabricAndroidStorage.Dashboard {
        @Override public Direction facing() { return Direction.EAST; }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sharedStockRequiresPublicRearAccessAndRollsBack(GameTestHelper h) {
        var inventory = new SingleVariantStorage<ItemVariant>() {
            @Override protected ItemVariant getBlankVariant() { return ItemVariant.blank(); }
            @Override protected long getCapacity(ItemVariant variant) { return Long.MAX_VALUE; }
        };
        inventory.variant = ItemVariant.of(Items.COPPER_INGOT);
        long start = 3_000_000_000L;
        inventory.amount = start;
        var network = new Network("public", null, "test", inventory);
        var panel = new Panel(true, network);
        var denied = new Panel(false, network);
        FabricAndroidStorage.DASHBOARD.registerForBlocks((world, pos, state, be, side) ->
                state.is(Blocks.GOLD_BLOCK) ? denied : panel, Blocks.DIAMOND_BLOCK, Blocks.GOLD_BLOCK);
        var origin = new BlockPos(2, 1, 1);
        h.setBlock(origin, Blocks.DIAMOND_BLOCK);
        h.setBlock(origin.south(), Blocks.DIAMOND_BLOCK);
        h.setBlock(origin.south(2), Blocks.GOLD_BLOCK);
        var pos = h.absolutePos(origin);
        var level = h.getLevel();
        h.assertTrue(QioStores.dashboard(level, pos, Direction.WEST) == null
                && QioStores.dashboard(level, pos.south(2), Direction.EAST) == null, "Front or private access allowed");
        var first = QioStores.dashboard(level, pos, Direction.EAST);
        var second = QioStores.dashboard(level, pos.south(), Direction.EAST);
        h.assertTrue(first != null && second != null && QioStores.seenKey(first).equals(QioStores.seenKey(second)),
                "Shared stock counted as two suppliers");
        h.assertTrue(first == second, "Live frequency lost its handler");
        h.assertTrue(first.insertItem(0, new ItemStack(Items.COPPER_INGOT, 5), false).isEmpty()
                && second.getStoredAmount(0) == start + 5 && inventory.amount == start + 5,
                "First insertion double counted the post-transfer snapshot");
        h.assertTrue(first.extractItem(0, 5, false).getCount() == 5, "First insertion could not be reversed");
        h.assertTrue(first.getStoredAmount(0) == start && first.extractItem(0, 8, true).getCount() == 8
                && inventory.amount == start, "Stock overflowed or simulation changed supplier");
        try (var tx = Transaction.openOuter()) {
            var moved = first.extractItem(0, 17, false);
            h.assertTrue(moved.getCount() == 17 && second.getStoredAmount(0) == start - 17, "Stale count on second panel");
        }
        h.assertTrue(first.getStoredAmount(0) == start && inventory.amount == start, "Aborted stock change leaked");
        var part = first.extractItem(0, 29, false);
        h.assertTrue(inventory.amount == start - 29 && second.insertItem(0, part, false).isEmpty()
                && inventory.amount == start && first.getStoredAmount(0) == start, "Shared inventory lost items");
        h.setBlock(origin.west(), SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity console = h.getBlockEntity(origin.west());
        var copper = new ItemStack(Items.COPPER_INGOT);
        h.assertTrue(ItemCount.get(console.stock(), copper) == start && ItemCount.get(console.available(), copper) == start,
                "The work console truncated network stock to an ItemStack count");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void jetForgeCommitsOnlyTheQuotedCoolantAndContainer(GameTestHelper h) {
        var level = h.getLevel();
        var origin = new BlockPos(1, 1, 1);
        // The core polls containers once every five ticks, offset by its packed position.
        var pos = origin.above(Math.floorMod(-level.getGameTime() - h.absolutePos(origin).asLong(), 5));
        h.setBlock(pos, SinguloBlocks.JET_FORGE_CORE.get());
        JetForgeBlockEntity forge = h.getBlockEntity(pos);
        Runnable tick = () -> JetForgeBlockEntity.serverTick(level, forge.getBlockPos(), forge.getBlockState(), forge);
        int in = JetForgeBlockEntity.SLOT_IN, out = JetForgeBlockEntity.SLOT_EMPTY;
        var helium = FluidVariant.of(SinguloFluids.get("liquid_helium"));
        long dose = 1000 * FluidStack.MB;
        var notified = new AtomicReference<Runnable>();
        var first = SingleFluidStorage.withFixedCapacity(dose, () -> {
            var action = notified.getAndSet(null);
            if (action != null) action.run();
        });
        first.variant = helium;
        first.amount = dose;
        var second = SingleFluidStorage.withFixedCapacity(dose, () -> {});
        second.variant = FluidVariant.of(helium.getFluid(), DataComponentPatch.builder()
                .set(DataComponents.CUSTOM_NAME, Component.literal("other helium")).build());
        second.amount = dose;
        var selected = new AtomicReference<>(first);
        var afterProbe = new AtomicReference<Runnable>();
        var duringDraw = new AtomicReference<Consumer<TransactionContext>>();
        // An item linked to a selectable external tank. Both the network debit and
        // the exchange of the physical item participate in the caller's transaction.
        FluidStorage.ITEM.registerForItems((stack, context) -> {
            if (!stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean("forge_test")) return null;
            return new Storage<FluidVariant>() {
                @Override public Iterator<StorageView<FluidVariant>> iterator() { return selected.get().iterator(); }
                @Override public long insert(FluidVariant fluid, long max, TransactionContext tx) { return 0; }
                @Override public long extract(FluidVariant fluid, long max, TransactionContext tx) {
                    if (max < dose || selected.get().extract(fluid, dose, tx) != dose
                            || context.exchange(ItemVariant.of(Items.GLASS_BOTTLE), 1, tx) != 1) return 0;
                    tx.addOuterCloseCallback(result -> {
                        if (result.wasAborted()) {
                            var action = afterProbe.getAndSet(null);
                            if (action != null) action.run();
                        }
                    });
                    var draw = duringDraw.getAndSet(null);
                    if (draw != null) draw.accept(tx);
                    return dose;
                }
            };
        }, Items.NAUTILUS_SHELL);
        var linked = new ItemStack(Items.NAUTILUS_SHELL);
        CustomData.update(DataComponents.CUSTOM_DATA, linked, tag -> tag.putBoolean("forge_test", true));
        forge.items().setStackInSlot(in, linked.copy());
        int initial = forge.tank().getCapacity() - 1000;
        h.assertTrue(initial > 0 && forge.tank().fill(new FluidStack(helium, initial), FluidAction.EXECUTE) == initial,
                "Could not leave exactly one dose free in the forge");
        Runnable unchanged = () -> h.assertTrue(first.amount == dose && second.amount == dose
                        && FluidStack.matches(forge.tank().getFluid(), new FluidStack(helium, initial))
                        && ItemStack.matches(forge.items().getStackInSlot(in), linked) && forge.items().getStackInSlot(out).isEmpty(),
                "A rejected draw debited the network, changed the forge tank or consumed the container");

        afterProbe.set(() -> selected.set(second));
        tick.run();
        h.assertTrue(selected.get() == second, "The external container was never probed");
        unchanged.run();

        selected.set(first);
        afterProbe.set(() -> duringDraw.set(tx -> h.assertTrue(
                new FluidBridge(forge::tank).insert(helium, dose / 2, tx) == dose / 2, "Competing fill failed")));
        tick.run();
        h.assertTrue(afterProbe.get() == null && duringDraw.get() == null, "The competing fill did not run");
        unchanged.run();

        var replacement = new ItemStack(Items.STONE);
        afterProbe.set(() -> forge.items().setStackInSlot(in, replacement.copy()));
        tick.run();
        h.assertTrue(ItemStack.matches(replacement, forge.items().getStackInSlot(in)),
                "An unrelated input was consumed after a container swap");
        forge.items().setStackInSlot(in, linked.copy());
        unchanged.run();

        var full = new ItemStack(Items.GLASS_BOTTLE, 64);
        forge.items().setStackInSlot(out, full.copy());
        tick.run();
        h.assertTrue(ItemStack.matches(forge.items().getStackInSlot(out), full), "The return slot overflowed");
        forge.items().setStackInSlot(out, ItemStack.EMPTY);
        unchanged.run();

        forge.items().setStackInSlot(out, new ItemStack(Items.GLASS_BOTTLE, 2));
        var accepted = new AtomicReference<Integer>();
        notified.set(() -> accepted.set(forge.tank().fill(new FluidStack(helium, 500), FluidAction.EXECUTE)));
        try (var outer = Transaction.openOuter()) {
            tick.run();
            h.assertTrue(first.amount == 0 && forge.tank().getSpace() == 0 && forge.items().getStackInSlot(in).isEmpty()
                    && forge.items().getStackInSlot(out).getCount() == 3, "The pending transfer was incomplete");
        }
        h.assertTrue(accepted.get() == null && first.amount == dose && forge.tank().getFluidAmount() == initial
                && ItemStack.matches(forge.items().getStackInSlot(in), linked)
                && ItemStack.matches(forge.items().getStackInSlot(out), new ItemStack(Items.GLASS_BOTTLE, 2)),
                "Aborting the enclosing transaction changed coolant, inventory or notifications");
        tick.run();
        h.assertTrue(Integer.valueOf(0).equals(accepted.get()) && first.amount == 0 && second.amount == dose
                && forge.tank().getSpace() == 0 && forge.items().getStackInSlot(in).isEmpty()
                && ItemStack.matches(forge.items().getStackInSlot(out), new ItemStack(Items.GLASS_BOTTLE, 3)),
                "The container notified a competing fill before its own coolant and slots were settled");
        h.succeed();
    }
}
