package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.HOME;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.cargoDrone;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionFlightGameTests {
    private static ItemStack card() {
        var blocks = new HashMap<BlockPos, BlockState>();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 5; z++) {
            blocks.put(new BlockPos(x, 0, z), Blocks.COBBLESTONE.defaultBlockState());
            if (z % 2 == 0) {
                var part = (x + z / 2) % 2 == 0 ? Blocks.STONE : Blocks.GLASS;
                blocks.put(new BlockPos(x, 1, z), part.defaultBlockState());
            }
        }
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(9, 2, 5, Direction.SOUTH, blocks));
        return card;
    }

    /** 下段と上段の石1個は既設。支払直後に一時停止・読込を挟み、残る石13個とガラス13個を2体で受け取る。 */
    @GameTest(template = "huge", batch = "construction_flight", timeoutTicks = 800)
    public static void oneMixedFlightSuppliesTwoBuildersAcrossPauseAndReload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = TestScope.loggedInPlayer(h, new UUID(0xA17F, h.absolutePos(STATION).asLong()), "mixed_flight");
        owner.setGameMode(GameType.SURVIVAL);
        owner.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(12, 1, 1))));
        var drone = cargoDrone(h, owner.getUUID());
        var crew = List.of(guard(h, owner.getUUID()), guard(h, owner.getUUID(), HOME.east()));
        io.github.genichimaruo.singulo.compat.Legacy.last(crew).moveTo(Vec3.atBottomCenterOf(h.absolutePos(HOME.east().south())));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner.getUUID());
        var card = card();
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        for (var pos : plan.parts(0)) level.setBlock(pos, plan.part(pos), Block.UPDATE_ALL);
        var built = plan.controller.offset(0, 1, 4);
        level.setBlock(built, plan.part(built), Block.UPDATE_ALL);
        var outstanding = new HashSet<>(plan.parts(1));
        outstanding.remove(built);
        var inventory = be.inventory();
        inventory.setStackInSlot(0, card);
        inventory.setStackInSlot(1, new ItemStack(Blocks.STONE, 20));
        inventory.setStackInSlot(2, new ItemStack(Blocks.GLASS, 18));
        be.energy().receiveEnergy(20_000, false);
        h.assertTrue(be.start(), "Rejected recorded construction");

        class Progress implements Runnable {
            boolean landed, paused, resumed;
            final Set<UUID> received = new HashSet<>();

            void checkFreight(boolean returned) {
                var saved = be.saveWithoutMetadata();
                var entries = saved.getList("delivered", Tag.TAG_COMPOUND);
                var actual = new HashSet<BlockPos>();
                for (int i = 0; i < entries.size(); i++) actual.add(BlockPos.of(entries.getCompound(i).getLong("pos")));
                h.assertTrue(entries.size() == 26 && actual.equals(outstanding), "Incomplete or duplicated load " + actual);
                h.assertTrue(inventory.getStackInSlot(1).getCount() == (returned ? 20 : 7)
                        && inventory.getStackInSlot(2).getCount() == (returned ? 18 : 5)
                        && saved.getList("flightCargo", Tag.TAG_COMPOUND).isEmpty() == returned
                        && be.energy().getEnergyStored() == 19_000, "Wrong reservation or fee before pickup");
            }

            @Override
            public void run() {
                if (be.layer() == 1 && drone.docked() && drone.crateTier() != 0
                        && drone.position().distanceToSqr(Vec3.atBottomCenterOf(be.landing())) < 0.01) landed = true;
                if (!paused && be.supplied()) {
                    h.assertTrue(landed, "Released parts before landing");
                    checkFreight(false);
                    h.assertTrue(be.pause(), "Could not pause a delivered load");
                    paused = true;
                    be.load(be.saveWithoutMetadata());
                }
                if (paused && !resumed && be.paused()) {
                    checkFreight(true);
                    h.assertTrue(be.resume(), "Could not resume a delivered load");
                    resumed = true;
                }
                for (var worker : crew) {
                    var step = be.instruction(worker);
                    if (step != null && step.action() == ConstructionStationBlockEntity.Action.PICKUP) {
                        h.assertTrue(landed && step.stand().equals(be.landing()), "Unexpected pickup " + step);
                    }
                    if (!worker.constructionCargo().isEmpty()) received.add(worker.getUUID());
                }
            }
        }
        var progress = new Progress();
        h.onEachTick(progress);
        h.succeedWhen(() -> {
            h.assertTrue(progress.resumed && be.status() == ConstructionStationBlockEntity.Status.FINISHED && drone.idle(),
                    "Mixed load stalled at " + be.status() + ", landed=" + progress.landed + ", resumed=" + progress.resumed
                            + ", deliveries=" + progress.received.size() + ", energy=" + be.energy().getEnergyStored());
            h.assertTrue(progress.received.size() == 2 && plan.parts(1).stream().allMatch(p -> plan.matches(level, p)),
                    "Both workers did not build from the delivery");
            h.assertTrue(inventory.getStackInSlot(1).getCount() == 7 && inventory.getStackInSlot(2).getCount() == 5
                    && be.energy().getEnergyStored() == 19_000 - 26 * ConstructionStationBlockEntity.COST
                    && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Wrong stock or flight charge");
        });
    }

    @GameTest(template = "huge", batch = "construction_flight", timeoutTicks = 400)
    public static void inFlightStockIsPrivateAndCancellationAfterReloadReturnsItOnce(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC418, h.absolutePos(STATION).asLong());
        var drone = cargoDrone(h, owner);
        var worker = guard(h, owner);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var card = card();
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        for (var p : plan.parts(0)) level.setBlock(p, plan.part(p), Block.UPDATE_ALL);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.STONE, 3));
        h.setBlock(STATION.east(), Blocks.BARREL);
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION.east());
        barrel.setItem(0, new ItemStack(Blocks.STONE, 11));
        barrel.setItem(1, new ItemStack(Blocks.GLASS, 13));
        var storage = new ConstructionStorage(level, be.getBlockPos(), owner);
        be.energy().receiveEnergy(20_000, false);
        h.assertTrue(be.start(), "Could not start an external delivery");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!be.supplied() && drone.crateTier() != 0,
                        "Drone did not collect reserved stock " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(be.inventory().getStackInSlot(1).isEmpty() && barrel.isEmpty()
                            && storage.take(Blocks.GLASS, 1) == null && worker.constructionCargo().isEmpty(),
                            "Other machines could withdraw cargo in transit");
                    var saved = be.saveWithoutMetadata();
                    h.assertTrue(!saved.getList("flightCargo", Tag.TAG_COMPOUND).isEmpty()
                            && saved.getList("delivered", Tag.TAG_COMPOUND).isEmpty(), "Stored a receipt instead of cargo");
                    be.load(saved);
                    be.cancel();
                    be.cancel();
                }).thenWaitUntil(() -> h.assertTrue(!be.active() && drone.idle(), "Did not finish recall"))
                .thenExecute(() -> h.assertTrue(barrel.countItem(Blocks.GLASS.asItem()) == 13
                        && barrel.countItem(Blocks.STONE.asItem()) == 11 && be.inventory().getStackInSlot(1).getCount() == 3
                        && be.energy().getEnergyStored() == 20_000 && worker.constructionCargo().isEmpty()
                        && !be.saveWithoutMetadata().contains("flightCargo")
                        && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(),
                        "Lost, duplicated or charged for undelivered stock")).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_flight")
    public static void mixedReservationRollsBackShortagesAndReturnsOnlyUnclaimedItems(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC419, h.absolutePos(STATION).asLong());
        var player = TestScope.loggedInPlayer(h, owner, "flight_refund");
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(12, 1, 1))));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var worker = guard(h, owner);
        h.assertTrue(worker.assignConstruction(be.getBlockPos()), "Cannot assign guard");
        h.setBlock(STATION.east(), Blocks.BARREL);
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION.east());
        barrel.setItem(0, new ItemStack(Items.WATER_BUCKET));
        barrel.setItem(1, new ItemStack(Items.REDSTONE, 10));
        var storage = new ConstructionStorage(h.getLevel(), be.getBlockPos(), owner);
        var materials = new ConstructionMaterials(be.inventory());
        var cargo = new ConstructionFreight();
        var parts = List.of(Blocks.WATER, Blocks.REDSTONE_WIRE, Blocks.STONE_SLAB);
        var need = List.of(BlockPos.ZERO, BlockPos.ZERO.east(), BlockPos.ZERO.east(2), BlockPos.ZERO.east(2));
        Function<BlockPos, Block> part = p -> parts.get(p.getX());
        var original = Map.of(Blocks.WATER, 1, Blocks.REDSTONE_WIRE, 10, Blocks.STONE_SLAB, 1);
        barrel.setItem(2, new ItemStack(Blocks.STONE_SLAB));
        h.assertTrue(!cargo.reserve(need, part, storage, be.inventory(), materials, () -> true)
                && cargo.empty() && storage.counts().equals(original), "A partial double slab was shipped");
        barrel.setItem(3, new ItemStack(Blocks.STONE_SLAB));
        h.assertTrue(cargo.reserve(need, part, storage, be.inventory(), materials, () -> true)
                && cargo.handOver(worker, materials, Blocks.STONE_SLAB, 2)
                && !cargo.handOver(worker, materials, Blocks.STONE_SLAB, 1), "Incorrect handover");
        var tag = new CompoundTag();
        cargo.save(tag);
        cargo.load(tag);
        cargo.refund(storage, materials, false);
        cargo.refund(storage, materials, false);
        h.assertTrue(storage.counts().equals(Map.of(Blocks.WATER, 1, Blocks.REDSTONE_WIRE, 10))
                && worker.inventory().countItem(Blocks.STONE_SLAB.asItem()) == 2, "Claimed cargo was returned twice");
        materials.giveBack(worker, storage, false);
        h.assertTrue(barrel.countItem(Blocks.STONE_SLAB.asItem()) == 2 && worker.constructionCargo().isEmpty(),
                "Lost the worker's original return address");
        worker.clearConstruction();
        // 出庫後に倉庫も本体も満杯になった。所有者の空き枠に1個だけ届く。
        h.assertTrue(cargo.reserve(List.of(BlockPos.ZERO), part, storage, be.inventory(), materials, () -> true),
                "Could not collect the returned water bucket");
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            if (barrel.getItem(i).isEmpty()) barrel.setItem(i, new ItemStack(Blocks.DIRT, 64));
        }
        for (int i = 1; i < be.inventory().getSlots(); i++) {
            be.inventory().setStackInSlot(i, new ItemStack(Blocks.DIRT, 64));
        }
        cargo.refund(storage, materials, false);
        cargo.refund(storage, materials, false);
        h.onEachTick(player::doTick);
        h.succeedWhen(() -> h.assertTrue(player.getInventory().countItem(Items.WATER_BUCKET) == 1
                && barrel.countItem(Items.WATER_BUCKET) == 0 && cargo.empty()
                && h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(),
                "Lost or duplicated an unclaimed water bucket when both destinations filled up"));
    }

    @GameTest(template = "huge", batch = "construction_flight")
    public static void smallerFlightLimitPreservesReservedAndPaidLoadsAcrossReload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var previous = ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.get();
        try {
            var owner = new UUID(0xC419, h.absolutePos(STATION).asLong());
            h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
            ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
            be.setOwner(owner);
            var storage = new ConstructionStorage(h.getLevel(), be.getBlockPos(), owner);
            var materials = new ConstructionMaterials(be.inventory());
            var cargo = new ConstructionFreight();
            for (int slot = 1; slot <= 4; slot++) be.inventory().setStackInSlot(slot, new ItemStack(Blocks.STONE, 64));
            var need = new ArrayList<BlockPos>();
            for (var pos : BlockPos.betweenClosed(0, 0, 0, 7, 3, 7)) need.add(pos.immutable());
            Function<BlockPos, Block> part = p -> Blocks.STONE;
            ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.set(256);
            var paid = cargo.batch(need, null, part);
            h.assertTrue(paid.size() == 256 && cargo.reserve(paid, part, storage, be.inventory(), materials, () -> true),
                    "Could not load the original full flight");
            var tag = new CompoundTag();
            cargo.save(tag);
            ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.set(2);
            cargo.load(tag);
            h.assertTrue(cargo.batch(need, null, part).equals(paid), "Reduced a reserved shipment after reloading");
            cargo.refund(storage, materials, false);
            h.assertTrue(cargo.batch(need, paid, part).equals(paid), "Reduced a paid receipt after refund");
            var totals = new HashMap<Block, Integer>();
            materials.addLocal(totals);
            h.assertTrue(totals.equals(Map.of(Blocks.STONE, 256)) && cargo.empty(), "Wrong refund " + totals);
            h.assertTrue(cargo.batch(need, null, part).equals(need.subList(0, 2)), "Ignored the new minimum capacity");
            ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.set(3);
            var paired = List.of(BlockPos.ZERO, BlockPos.ZERO, BlockPos.ZERO.east(), BlockPos.ZERO.east());
            h.assertTrue(cargo.batch(paired, null, p -> Blocks.STONE_SLAB).equals(paired.subList(0, 2)),
                    "Odd limit split a double slab");
        } finally {
            ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.set(previous);
        }
        h.succeed();
    }

    /** 1枠の大口倉庫から最大便を出庫し、上限を引き下げてから一部だけ護衛へ渡す。 */
    @GameTest(template = "huge", batch = "construction_flight")
    public static void maximumFlightPreservesBulkCargoThroughReloadAndPartialHandover(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        int previous = ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.get();
        try {
            int limit = 16_384;
            ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.set(limit);
            var owner = new UUID(0xC41B, h.absolutePos(STATION).asLong());
            var worker = guard(h, owner);
            h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
            ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
            be.setOwner(owner);
            h.assertTrue(worker.assignConstruction(be.getBlockPos()) && be.value(ConstructionMenu.FLIGHT_CAPACITY) == limit,
                    "Could not use the maximum flight capacity");
            h.setBlock(STATION.east(), SinguloBlocks.HORIZON_VAULT.get());
            HorizonVaultBlockEntity vault = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION.east());
            var storage = new ConstructionStorage(h.getLevel(), be.getBlockPos(), owner);
            var materials = new ConstructionMaterials(be.inventory());
            var cargo = new ConstructionFreight();
            // 仮想的な積載要求。ワールド上にブロックは置かない。
            var need = new ArrayList<BlockPos>(limit + 1);
            for (int i = 0; i <= limit; i++) need.add(new BlockPos(i, 0, 0));
            Function<BlockPos, Block> part = p -> Blocks.STONE;
            var paid = cargo.batch(need, null, part);
            h.assertTrue(paid.size() == limit && paid.equals(need.subList(0, limit)), "Incorrect maximum batch size");
            vault.insert(new ItemStack(Blocks.STONE, limit - 1), false);
            h.assertTrue(!cargo.reserve(paid, part, storage, be.inventory(), materials, () -> true)
                    && cargo.empty() && vault.count() == limit - 1, "Incomplete flight did not restore the whole withdrawal");
            vault.insert(new ItemStack(Blocks.STONE, 2), false);
            h.assertTrue(!cargo.reserve(need, part, storage, be.inventory(), materials, () -> true)
                    && vault.count() == limit + 1, "Oversized flight withdrew stock");
            h.assertTrue(cargo.reserve(paid, part, storage, be.inventory(), materials, () -> true)
                    && vault.count() == 1, "Did not reserve exactly one maximum load");
            var saved = new CompoundTag();
            cargo.save(saved);
            ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.set(2);
            cargo.load(saved);
            int room = worker.constructionCapacity(new ItemStack(Blocks.STONE));
            h.assertTrue(cargo.batch(need, null, part).equals(paid) && room > 0 && room < limit
                    && !cargo.handOver(worker, materials, Blocks.STONE, room + 1) && worker.carryEmpty()
                    && cargo.handOver(worker, materials, Blocks.STONE, room), "Incorrect bulk handover after reload");
            cargo.refund(storage, materials, false);
            cargo.refund(storage, materials, false);
            h.assertTrue(vault.count() == limit + 1 - room && cargo.empty()
                    && worker.inventory().countItem(Items.STONE) == room, "Incorrect partial refund");
            materials.giveBack(worker, storage, false);
            h.assertTrue(vault.count() == limit + 1 && worker.carryEmpty()
                    && cargo.batch(need, null, part).size() == 2 && cargo.batch(need, paid, part).equals(paid),
                    "Lost inventory, paid freight or new capacity after recall");
            worker.clearConstruction();
        } finally {
            ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.set(previous);
        }
        h.succeed();
    }

    /** 設定を書き換えている間は他の建設現場を動かさない。2個で1マスの材料を2組用意する。 */
    @GameTest(template = "huge", batch = "construction_flight_settings", timeoutTicks = 800)
    public static void disablingAirliftCompletesCurrentPairThenUsesGroundPickup(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var scope = TestScope.of(h);
        var oldLimit = ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.get();
        var oldEnabled = ServerConfig.CONSTRUCTION_AIRLIFT.get();
        scope.defer(() -> ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.set(oldLimit));
        scope.defer(() -> ServerConfig.CONSTRUCTION_AIRLIFT.set(oldEnabled));
        ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY.set(2);
        ServerConfig.CONSTRUCTION_AIRLIFT.set(true);
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC41A, h.absolutePos(STATION).asLong());
        var drone = cargoDrone(h, owner);
        var worker = guard(h, owner);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var base = Blocks.COBBLESTONE.defaultBlockState();
        var pair = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(2, 2, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, base, BlockPos.ZERO.east(), base, BlockPos.ZERO.above(), pair, BlockPos.ZERO.east().above(), pair)));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        for (var p : plan.parts(0)) level.setBlockAndUpdate(p, base);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.STONE_SLAB, 4));
        be.energy().setEnergy(20_000);
        h.assertTrue(be.start(), "Could not start the paired flight");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!be.supplied() && drone.crateTier() != 0, "No drone"))
                .thenExecute(() -> {
                    h.assertTrue(be.inventory().getStackInSlot(1).getCount() == 2, "Wrong load for a two-item flight");
                    ServerConfig.CONSTRUCTION_AIRLIFT.set(false);
                }).thenWaitUntil(() -> h.assertTrue(be.supplied(), "Interrupted a flight already under way"))
                .thenWaitUntil(() -> {
                    var step = be.instruction(worker);
                    h.assertTrue(step != null && step.action() == ConstructionStationBlockEntity.Action.PICKUP
                            && step.stand().equals(be.shaft()), "No ground pickup after disabling airlift");
                }).thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED && drone.idle(),
                        "Construction stalled " + be.status() + " " + be.instruction(worker)))
                .thenExecute(() -> h.assertTrue(plan.parts(1).stream().allMatch(p -> plan.matches(level, p))
                        && be.inventory().getStackInSlot(1).isEmpty() && worker.carryEmpty()
                        && be.energy().getEnergyStored() == 19_000 - 2 * ConstructionStationBlockEntity.COST
                        && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(),
                        "Incorrect stock or fees after switching to ground pickup")).thenSucceed();
    }

    @GameTest(template = "forge", batch = "construction_flight")
    public static void combinedFlightLimitSplitsOnlyAfterThe256thPart(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var need = new ArrayList<BlockPos>();
        for (var p : BlockPos.betweenClosed(1, 1, 1, 32, 1, 8)) need.add(h.absolutePos(p.immutable()));
        Function<BlockPos, Block> part = p -> p.getX() % 2 == 0 ? Blocks.STONE : Blocks.GLASS;
        var cargo = new ConstructionFreight();
        var first = cargo.batch(need, null, part);
        h.assertTrue(first.size() == 256 && first.stream().filter(p -> part.apply(p) == Blocks.STONE).count() == 128,
                "Did not use all 256 spaces for the mixed load");
        var extra = h.absolutePos(new BlockPos(33, 1, 1));
        need.add(extra);
        h.assertTrue(cargo.batch(need, null, part).equals(first), "Separate limits per item type");
        need.add(255, need.get(255));
        h.assertTrue(cargo.batch(need, null, part).equals(first.subList(0, 255)), "Split a double slab across flights");
        need.removeAll(first);
        h.assertTrue(cargo.batch(need, null, part).equals(List.of(extra)), "Lost the next flight");
        var match = first.stream().filter(p -> part.apply(p) == part.apply(extra)).findFirst().orElseThrow();
        var other = first.stream().filter(p -> part.apply(p) != part.apply(extra)).findFirst().orElseThrow();
        h.assertTrue(cargo.batch(need, List.of(match), part).equals(List.of(extra))
                && cargo.batch(need, List.of(other), part).isEmpty(), "Retargeted the wrong material");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_flight")
    public static void flightExcludesCarriedPartsAndDoesNotPromiseMissingStock(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var plan = new ConstructionPlan(h.absolutePos(STATION), Direction.SOUTH, card());
        var a = new UUID(0, 1);
        var b = new UUID(0, 2);
        var zones = new ConstructionZones(plan, List.of(a, b));
        Map<UUID, Map<Block, Integer>> cargo = Map.of(a, Map.of(Blocks.STONE, 4), b, Map.of(Blocks.GLASS, 6));
        Map<Block, Integer> stock = new HashMap<>(Map.of(Blocks.STONE, 30, Blocks.GLASS, 3));
        var need = zones.uncovered(plan.parts(1), cargo, stock);
        var load = new ConstructionFreight().batch(need, null, p -> plan.part(p).getBlock());
        h.assertTrue(load.size() == 13 && load.stream().filter(p -> plan.part(p).is(Blocks.STONE)).count() == 10,
                "Expected ten stones and only three available panes of glass");
        h.succeed();
    }
}
