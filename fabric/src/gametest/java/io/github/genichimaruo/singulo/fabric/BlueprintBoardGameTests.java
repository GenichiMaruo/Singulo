package io.github.genichimaruo.singulo.fabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.item.UsesData;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.List;

import java.util.function.IntFunction;
import java.util.stream.IntStream;

public final class BlueprintBoardGameTests implements ModInitializer, FabricGameTest {
    @Override
    public void onInitialize() {
        for (String id : new String[]{"quantum_computing_module",
                "holo_projector"}) {
            Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id),
                    new SinguloItem(new Item.Properties(), 3, false));
        }
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 445)
    public void originalQuantumModuleFeedsBlueprintTableBoard(GameTestHelper h) {
        assembleConstructionBoard(h, false);
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 685)
    public void originalCoolantAndLightningFeedConstructionScanner(GameTestHelper h) {
        assembleConstructionBoard(h, true);
    }

    private static void assembleConstructionBoard(GameTestHelper h, boolean scanner) {
        var at = new BlockPos(2, 2, 1);
        h.setBlock(at, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine assembler = h.getBlockEntity(at);
        var quantum = recipe(h, "quantum_computing_module");
        var resultId = scanner ? "construction_scanner" : "blueprint_table";
        var destination = recipe(h, resultId);
        int destinationTicks = scanner ? 200 : 160;
        h.assertTrue(quantum.stage() == 3 && quantum.time() == 200 && quantum.energy() == 100
                        && destination.stage() == 3 && destination.time() == destinationTicks && destination.energy() == 100,
                "Original quantum-module or blueprint-table cost changed");
        var level = h.getLevel();
        var plate = item("steel_plate");
        var glass = new ItemStack(Items.GLASS);
        var air = ItemStack.EMPTY;
        var grid = CraftingInput.of(3, 3, List.of(air, plate, air, plate, glass, plate, air, plate, air));
        var crafted = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
                .orElseThrow().value().assemble(grid, level.registryAccess());
        h.assertTrue(crafted.is(item("empty_coolant_cartridge").getItem()) && crafted.getCount() == 4,
                "Original steel-and-glass grid did not make four empty cartridges");

        var towerPos = h.absolutePos(new BlockPos(4, 2, 5));
        var tower = sevenLevelTower(h, towerPos);
        ProcessingMachine laser;
        if (scanner) {
            var shard = strikeSand(h, h.absolutePos(new BlockPos(1, 2, 3)));
            var optics = new BlockPos(1, 2, 1);
            h.setBlock(optics, BuiltInRegistries.BLOCK.get(SinguloFabric.id("laser_cooler")));
            laser = h.getBlockEntity(optics);
            laser.inventory().setItem(0, shard);
            laser.inventory().setItem(1, new ItemStack(Items.QUARTZ));
            laser.inventory().setItem(2, item("entangled_element"));
        } else laser = null;

        long batch = FluidConstants.BUCKET / 10;
        int[] step = {-2};
        int[] towerPaid = {0, 0};
        int[] paid = {0, 0};
        int[] opticalPaid = {0};
        h.onEachTick(() -> {
            if (laser != null && opticalPaid[0] < 400 && laser.energy().getAmount() == 0) {
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(laser.energy().insert(4000, tx) == 4000, "Exact Laser Cooler power rejected");
                    tx.commit();
                }
                opticalPaid[0]++;
            }
            int phase = step[0];
            if (phase < 0) {
                int index = phase + 2;
                if (tower.towerHeight() == 7 && tower.energy().getAmount() == 0 && towerPaid[index] < 14) {
                    try (var tx = Transaction.openOuter()) {
                        int fe = phase == -2 ? 1786 : 20;
                        h.assertTrue(tower.energy().insert(fe, tx) == fe, "Exact tower action energy rejected");
                        tx.commit();
                    }
                    towerPaid[index]++;
                }
                return;
            }
            if (phase >= 2 || paid[phase] >= (phase == 0 ? 200 : destinationTicks)
                    || assembler.energy().getAmount() != 0) return;
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(assembler.energy().insert(100, tx) == 100, "Exact action energy rejected");
                tx.commit();
            }
            paid[phase]++;
        });
        h.startSequence().thenWaitUntil(() ->
                h.assertTrue(tower.nitrogenAmount() == batch, "Formed tower did not produce its own nitrogen"))
        .thenExecute(() -> {
            h.assertTrue(towerPaid[0] == 14 && tower.energy().getAmount() == 0, "Unexpected nitrogen cost");
            tower.inventory().setItem(0, crafted.split(1));
            step[0] = -1;
        }).thenWaitUntil(() -> {
            var result = tower.inventory().getItem(tower.outputSlot());
            h.assertTrue(result.is(item("coolant_cartridge").getItem()) && result.getCount() == 1,
                    "Original cartridge did not fill at the tower");
        }).thenExecute(() -> {
            h.assertTrue(towerPaid[1] == 14 && tower.energy().getAmount() == 0 && tower.nitrogenAmount() == 0
                            && tower.inventory().getItem(0).isEmpty() && crafted.getCount() == 3,
                    "Tower did not spend exactly one empty cartridge, 100 mB nitrogen and 280 FE at height seven");
            var coolant = tower.inventory().removeItem(tower.outputSlot(), 1);
            arrange(assembler, quantum, ch -> switch (ch) {
                case 'A' -> item("entangled_element");
                case 'B' -> item("basic_circuit");
                case 'C' -> coolant;
                default -> throw new IllegalArgumentException();
            });
            step[0] = 0;
        }).thenWaitUntil(() -> {
            var result = assembler.inventory().getItem(assembler.outputSlot());
            h.assertTrue(result.is(item("quantum_computing_module").getItem()) && result.getCount() == 1,
                    "Original module did not assemble");
        }).thenWaitUntil(() -> {
            if (laser != null) {
                h.assertTrue(EntanglementSynthesizer.matches(laser.inventory().getItem(laser.outputSlot()),
                        "optical_lattice_substrate", 2), "Fulgurite did not become two original substrates");
            }
        }).thenExecute(() -> {
            checkSpent(h, assembler, paid[0], 200);
            var assembled = assembler.inventory().removeItem(assembler.outputSlot(), 1);
            if (laser != null) {
                h.assertTrue(opticalPaid[0] == 400 && laser.energy().getAmount() == 0
                        && IntStream.range(0, 4).allMatch(i -> laser.inventory().getItem(i).isEmpty()),
                        "Laser Cooler did not spend exactly its inputs and energy");
                var substrate = laser.inventory().removeItem(laser.outputSlot(), 1);
                arrange(assembler, destination, ch -> switch (ch) {
                    case 'A' -> new ItemStack(Items.GLASS);
                    case 'B' -> substrate;
                    case 'C' -> new ItemStack(Items.REDSTONE);
                    case 'D' -> assembled;
                    case 'E' -> item("steel_plate");
                    case 'F' -> item("basic_frame");
                    default -> throw new IllegalArgumentException();
                });
            } else arrange(assembler, destination, ch -> switch (ch) {
                case 'A' -> item("steel_plate");
                case 'B' -> new ItemStack(Items.GLASS);
                case 'C' -> new ItemStack(Items.REDSTONE);
                case 'D' -> assembled;
                case 'E' -> item("basic_frame");
                default -> throw new IllegalArgumentException();
            });
            step[0] = 1;
        }).thenWaitUntil(() -> {
            var result = assembler.inventory().getItem(assembler.outputSlot());
            h.assertTrue(result.is(item(resultId).getItem()) && result.getCount() == 1,
                    "Construction board did not assemble from its genuine precursors");
        }).thenExecute(() -> {
            checkSpent(h, assembler, paid[1], destinationTicks);
            if (laser != null) h.assertTrue(laser.inventory().getItem(laser.outputSlot()).getCount() == 1,
                    "Fabrication consumed the unused second substrate");
            step[0] = 2;
        }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 1480)
    public void constructionStationUsesOriginalCoilsLiftAndModuleBoards(GameTestHelper h) {
        var level = h.getLevel();
        var workbench = new BlockPos(2, 2, 1);
        h.setBlock(workbench, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine board = h.getBlockEntity(workbench);
        var towerPos = h.absolutePos(new BlockPos(4, 2, 5));
        var tower = sevenLevelTower(h, towerPos);
        var air = ItemStack.EMPTY;
        var steel = item("steel_plate");
        var glass = new ItemStack(Items.GLASS);
        var circuit = item("basic_circuit");
        var copper = new ItemStack(Items.COPPER_INGOT);
        var composite = item("white_ceramic_composite");
        var pearl = new ItemStack(Items.ENDER_PEARL);
        var cartridges = craft(h, "empty_coolant_cartridge", 4, air, steel, air, steel, glass, steel, air, steel, air);
        var panels = craft(h, "white_panel", 8, air, composite, air, composite, steel, composite, air, composite, air);
        var projector = craft(h, "holo_projector", 1, air, glass, air, copper, glass, copper, air, circuit, air);
        var filled = new ItemStack[2];
        var modules = new ItemStack[2];
        var coilAndLift = new ItemStack[2];
        // At height seven nitrogen and coolant each take 14 work ticks; coil production takes 429.
        int[] limits = {14, 429, 14, 14, 14, 14, 14, 100, 160, 200, 200, 200};
        int[] power = {1786, 300, 1786, 20, 1786, 20, 0, 100, 2_000, 100, 100, 100};
        int[] phase = {0};
        int[] paid = new int[limits.length];
        long batch = FluidConstants.BUCKET / 10;
        h.onEachTick(() -> {
            var i = phase[0];
            if (i >= limits.length || power[i] == 0 || paid[i] >= limits[i]
                    || (i < 7 && tower.towerHeight() != 7)) return;
            var machine = i < 7 ? tower : board;
            if (machine.energy().getAmount() != 0) return;
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(machine.energy().insert(power[i], tx) == power[i], "Exact station energy rejected");
                tx.commit();
            }
            paid[i]++;
        });
        var seq = h.startSequence().thenWaitUntil(() ->
                h.assertTrue(tower.nitrogenAmount() == batch, "Original nitrogen did not condense"))
                .thenExecute(() -> {
                    var inv = tower.inventory();
                    inv.setItem(0, new ItemStack(Items.COPPER_INGOT, 8));
                    inv.setItem(1, new ItemStack(Items.REDSTONE, 4));
                    inv.setItem(2, item("steel_plate").copyWithCount(2));
                    inv.setItem(3, item("ceramic_substrate").copyWithCount(2));
                    var unit = new ItemStack(SinguloFabric.CONTROL_UNIT);
                    unit.set(SinguloFabric.USES, new UsesData(15, 16, 0));
                    inv.setItem(4, unit);
                    phase[0] = 1;
                }).thenWaitUntil(() -> assertOutput(h, tower, "superconducting_coil", 4))
                .thenExecute(() -> {
                    coilAndLift[0] = tower.inventory().removeItem(tower.outputSlot(), 4);
                    h.assertTrue(paid[1] == 429 && tower.nitrogenAmount() == batch * 3 / 5
                            && tower.inventory().getItem(4).is(SinguloFabric.DEGRADED_CONTROL_UNIT),
                            "The original coil run must spend 40 mB and the last control-unit use");
                    tower.inventory().removeItemNoUpdate(4);
                    phase[0] = 2;
                });
        for (int iteration = 0; iteration < 2; iteration++) {
            int n = iteration;
            long nitrogen = batch * 8 / 5;
            seq.thenWaitUntil(() -> h.assertTrue(tower.nitrogenAmount() == nitrogen, "Unexpected nitrogen before fill"))
                    .thenExecute(() -> {
                        tower.inventory().setItem(0, cartridges.split(1));
                        phase[0] = 3 + n * 2;
                    }).thenWaitUntil(() -> assertOutput(h, tower, "coolant_cartridge", 1))
                    .thenExecute(() -> {
                        filled[n] = tower.inventory().removeItem(tower.outputSlot(), 1);
                        h.assertTrue(tower.nitrogenAmount() == batch * 3 / 5, "Fill did not spend exactly 100 mB");
                        phase[0] = 4 + n * 2;
                    });
        }
        seq.thenExecute(() -> {
            var zero = recipe(h, "zero_gravity_block");
            h.assertTrue(zero.stage() == 2 && zero.time() == 100 && zero.energy() == 100,
                    "RC2 zero-gravity board cost changed");
            arrange(board, zero, ch -> switch (ch) {
                case 'A' -> panels.split(1);
                case 'B' -> coilAndLift[0].split(1);
                case 'C' -> pearl.copy();
                default -> throw new IllegalArgumentException();
            });
            phase[0] = 7;
        }).thenWaitUntil(() -> assertOutput(h, board, "zero_gravity_block", 4)).thenExecute(() -> {
            checkSpent(h, board, paid[7], 100);
            var gravityBlocks = board.inventory().removeItem(board.outputSlot(), 4);
            h.assertTrue(gravityBlocks.getItem() instanceof net.minecraft.world.item.BlockItem placement
                            && placement.getBlock() instanceof io.github.genichimaruo.singulo.gravity.GravityPanelBlock,
                    "Zero-gravity board output is not a real placeable panel");
            arrangeLift(h, board, gravityBlocks.split(1), coilAndLift[0]);
            h.assertTrue(gravityBlocks.getCount() == 3 && coilAndLift[0].isEmpty() && panels.getCount() == 4,
                    "Gravity components disappeared or did not carry over");
            phase[0] = 8;
        }).thenWaitUntil(() -> assertOutput(h, board, "gravity_lift", 1)).thenExecute(() -> {
            checkSpent(h, board, paid[8], 160);
            coilAndLift[1] = board.inventory().removeItem(board.outputSlot(), 1);
        });
        for (int iteration = 0; iteration < 2; iteration++) {
            int n = iteration;
            seq.thenExecute(() -> {
                arrange(board, recipe(h, "quantum_computing_module"), ch -> switch (ch) {
                    case 'A' -> item("entangled_element");
                    case 'B' -> circuit.copy();
                    case 'C' -> filled[n];
                    default -> throw new IllegalArgumentException();
                });
                phase[0] = 9 + n;
            }).thenWaitUntil(() -> assertOutput(h, board, "quantum_computing_module", 1)).thenExecute(() -> {
                checkSpent(h, board, paid[9 + n], 200);
                modules[n] = board.inventory().removeItem(board.outputSlot(), 1);
            });
        }
        seq.thenExecute(() -> {
            var nextModule = java.util.Arrays.asList(modules).iterator();
            arrange(board, recipe(h, "construction_station"), ch -> switch (ch) {
                case 'A' -> projector;
                case 'B' -> nextModule.next();
                case 'C' -> coilAndLift[1];
                case 'D' -> steel.copy();
                case 'E' -> item("basic_frame");
                default -> throw new IllegalArgumentException();
            });
            phase[0] = 11;
        }).thenWaitUntil(() -> assertOutput(h, board, "construction_station", 1)).thenExecute(() ->
                checkSpent(h, board, paid[11], 200)).thenSucceed();
    }

    private static void arrangeLift(GameTestHelper h, ProcessingMachine board, ItemStack zero, ItemStack coils) {
        var lift = recipe(h, "gravity_lift");
        h.assertTrue(lift.stage() == 3 && lift.time() == 160 && lift.energy() == 2_000
                && lift.shape().equals(List.of("     ", " ABA ", " CDC ", " EFE ", "     ")),
                "RC2 lift cost or layout changed");
        arrange(board, lift, ch -> switch (ch) {
            case 'A' -> new ItemStack(Items.GLASS);
            case 'B' -> zero;
            case 'C' -> coils.split(1);
            case 'D' -> new ItemStack(Items.ENDER_PEARL);
            case 'E' -> item("steel_plate");
            case 'F' -> item("basic_circuit");
            default -> throw new IllegalArgumentException();
        });
    }

    private static void payBoard(GameTestHelper h, ProcessingMachine board, int fe) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(board.energy().insert(fe, tx) == fe, "Board rejected exact work energy");
            tx.commit();
        }
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 530)
    public void originalOpenPitBoardProducesPlaceableOwnerStation(GameTestHelper h) {
        var level = h.getLevel();
        var workbench = new BlockPos(1, 2, 1);
        h.setBlock(workbench, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine board = h.getBlockEntity(workbench);
        var steel = item("steel_plate");
        var glass = new ItemStack(Items.GLASS);
        var oldGrid = CraftingInput.of(3, 3, List.of(glass.copy(), item("zero_gravity_block"), glass.copy(),
                item("superconducting_coil"), new ItemStack(Items.ENDER_PEARL), item("superconducting_coil"),
                steel.copy(), item("basic_circuit"), steel.copy()));
        h.assertTrue(level.getRecipeManager().byKey(SinguloFabric.id("crafting/gravity_lift")).isEmpty()
                        && level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, oldGrid, level).isEmpty(),
                "Legacy workbench bypass still available");
        arrangeLift(h, board, item("zero_gravity_block"), item("superconducting_coil").copyWithCount(2));
        int[] paid = {0};
        boolean[] pit = {false};
        h.onEachTick(() -> {
            if (paid[0] >= (pit[0] ? 280 : 159) || board.energy().getAmount() != 0) return;
            payBoard(h, board, pit[0] ? 100 : 2_000);
            paid[0]++;
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(board.progress() == 159 && paid[0] == 159,
                "Lift did not reach the last paid tick")).thenExecute(() -> payBoard(h, board, 1_999))
                .thenIdle(3).thenExecute(() -> {
            h.assertTrue(board.inventory().getItem(board.outputSlot()).isEmpty() && board.progress() == 159
                            && IntStream.range(0, 21).map(i -> board.inventory().getItem(i).getCount()).sum() == 9,
                    "Lift consumed inputs or completed with 1 FE missing");
            payBoard(h, board, 1);
        }).thenWaitUntil(() -> assertOutput(h, board, "gravity_lift", 1)).thenExecute(() -> {
            checkSpent(h, board, paid[0] * 2_000 + 1_999 + 1, 320_000);
            var lift = board.inventory().removeItem(board.outputSlot(), 1);
            h.assertTrue(lift.getItem() instanceof net.minecraft.world.item.BlockItem liftItem
                    && liftItem.getBlock() == BuiltInRegistries.BLOCK.get(SinguloFabric.id("gravity_lift")),
                    "Crafted lift is not the registered functional lift");
            var stationRecipe = recipe(h, "open_pit_station");
            h.assertTrue(stationRecipe.stage() == 3 && stationRecipe.time() == 280 && stationRecipe.energy() == 100,
                    "Original pit board requirements changed");
            arrange(board, stationRecipe, ch -> switch (ch) {
                case 'A' -> item("basic_frame");
                case 'B' -> item("quantum_computing_module");
                case 'C' -> lift;
                case 'D' -> item("android_mining_upgrade");
                case 'E' -> steel.copy();
                case 'F' -> glass.copy();
                default -> throw new IllegalArgumentException();
            });
            paid[0] = 0;
            pit[0] = true;
        }).thenWaitUntil(() -> assertOutput(h, board, "open_pit_station", 1)).thenExecute(() -> {
            checkSpent(h, board, paid[0], 280);
            var stack = board.inventory().removeItem(board.outputSlot(), 1);
            var floor = new BlockPos(6, 1, 1);
            h.setBlock(floor, Blocks.STONE);
            h.setBlock(floor.above(), Blocks.AIR);
            var clicked = h.absolutePos(floor);
            var owner = h.makeMockServerPlayerInLevel();
            owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            owner.getAbilities().instabuild = false;
            owner.setPos(clicked.getX() + 1.5, clicked.getY() + 1, clicked.getZ() + .5);
            var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
            owner.setItemInHand(hand, stack);
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(clicked),
                    Direction.UP, clicked, false);
            var placement = stack.useOn(new net.minecraft.world.item.context.UseOnContext(owner, hand, hit));
            h.assertTrue(placement.consumesAction() && stack.isEmpty(),
                    "Board output placement " + placement + " left " + stack.getCount() + " items in hand");
            var stationPos = clicked.above();
            var station = level.getBlockEntity(stationPos);
            h.assertTrue(station != null && station.getType() == BuiltInRegistries.BLOCK_ENTITY_TYPE.get(SinguloFabric.id("open_pit_station"))
                            && station.saveWithoutMetadata(level.registryAccess()).hasUUID("owner")
                            && station.saveWithoutMetadata(level.registryAccess()).getUUID("owner").equals(owner.getUUID()),
                    "Placed board output did not create a station claimed by its placer");
        }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 175)
    public void stageTwoReceiverPowersOriginalZeroGravityField(GameTestHelper h) {
        var boardPos = new BlockPos(2, 2, 1);
        h.setBlock(boardPos, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine board = h.getBlockEntity(boardPos);
        var receiverRecipe = recipe(h, "gravity_panel_receiver");
        h.assertTrue(receiverRecipe.stage() == 2 && receiverRecipe.time() == 120
                && receiverRecipe.energy() == 100, "Original receiver board cost changed");
        arrange(board, receiverRecipe, ch -> switch (ch) {
            case 'A' -> item("basic_frame");
            case 'B' -> item("superconducting_coil");
            case 'C' -> item("basic_circuit");
            case 'D' -> item("steel_plate");
            default -> throw new IllegalArgumentException();
        });
        var receiverAt = new BlockPos(3, 2, 4);
        var panelAt = receiverAt.east();
        var secondAt = panelAt.east();
        var zero = BuiltInRegistries.BLOCK.get(SinguloFabric.id("zero_gravity_block"));
        var receiver = BuiltInRegistries.BLOCK.get(SinguloFabric.id("gravity_panel_receiver"));
        var powered = io.github.genichimaruo.singulo.gravity.GravityPanelBlock.POWERED;
        var level = h.getLevel();
        var pos = h.absolutePos(panelAt);
        var above = net.minecraft.world.phys.Vec3.atBottomCenterOf(pos.above());
        int[] paid = {0};
        boolean[] supply = {true};
        h.onEachTick(() -> {
            if (paid[0] < 120 && board.energy().getAmount() == 0) {
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(board.energy().insert(100, tx) == 100, "Board rejected exact work energy");
                    tx.commit();
                    paid[0]++;
                }
            }
            if (supply[0] && h.getBlockState(receiverAt).is(receiver)) {
                var port = team.reborn.energy.api.EnergyStorage.SIDED.find(level, h.absolutePos(receiverAt), Direction.NORTH);
                try (var tx = Transaction.openOuter()) {
                    port.insert(30, tx);
                    tx.commit();
                }
            }
        });
        var pig = new net.minecraft.world.entity.animal.Pig[1];
        h.startSequence().thenWaitUntil(() -> assertOutput(h, board, "gravity_panel_receiver", 1))
                .thenExecute(() -> {
                    checkSpent(h, board, paid[0], 120);
                    var built = board.inventory().removeItem(board.outputSlot(), 1);
                    h.assertTrue(built.getItem() instanceof net.minecraft.world.item.BlockItem placement
                            && placement.getBlock() == receiver, "Board output is not the ordinary receiver");
                    h.setBlock(receiverAt, receiver);
                    h.setBlock(panelAt, zero);
                    h.setBlock(secondAt, zero);
                    pig[0] = h.spawn(net.minecraft.world.entity.EntityType.PIG, panelAt.above());
                    pig[0].setNoAi(true);
                    pig[0].setPos(above.x, above.y, above.z);
                    pig[0].setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                }).thenWaitUntil(() -> {
                    h.assertTrue(h.getBlockState(panelAt).getValue(powered)
                                    && !h.getBlockState(secondAt).getValue(powered),
                            "Thirty FE must fund exactly the nearest complete panel");
                    h.assertTrue(io.github.genichimaruo.singulo.gravity.ZeroGravity.weightless(pig[0]),
                            "Living tick did not apply the original gravity modifier");
                    h.assertTrue(io.github.genichimaruo.singulo.gravity.ZeroGravity.inZone(level, above.x, above.y + 4.99, above.z)
                                    && !io.github.genichimaruo.singulo.gravity.ZeroGravity.inZone(level, above.x, above.y + 5, above.z),
                            "Field height is not the original default of five blocks");
                }).thenExecute(() -> supply[0] = false).thenWaitUntil(() -> {
                    h.assertTrue(!h.getBlockState(panelAt).getValue(powered)
                                    && !io.github.genichimaruo.singulo.gravity.ZeroGravity.weightless(pig[0]),
                            "Unpaid panel kept the field or the entity modifier");
                }).thenSucceed();
    }

    static ProcessingMachine sevenLevelTower(GameTestHelper h, BlockPos towerPos) {
        var level = h.getLevel();
        var back = Direction.EAST;
        var block = SinguloFabric.COOLING_TOWER_CONTROLLER;
        level.setBlockAndUpdate(towerPos, block.defaultBlockState().setValue(ProcessingMachineBlock.FACING, back.getOpposite()));
        for (int y = 0; y < 7; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            var part = CoolingTower.expected(x, y, z, 7, block);
            if (part != null && part != block)
                level.setBlockAndUpdate(CoolingTower.position(towerPos, back, x, y, z), part.defaultBlockState());
        }
        return (ProcessingMachine) level.getBlockEntity(towerPos);
    }

    static ItemStack strikeSand(GameTestHelper h, BlockPos sand) {
        var level = h.getLevel();
        level.setBlockAndUpdate(sand, Blocks.RED_SAND.defaultBlockState());
        level.setBlockAndUpdate(sand.above(), Blocks.LIGHTNING_ROD.defaultBlockState());
        OpticalSubstrateGameTests.strike(h, sand.above(2));
        h.assertTrue(level.getBlockState(sand).is(BuiltInRegistries.BLOCK.get(SinguloFabric.id("fulgurite_block"))),
                "Lightning did not turn ordinary red sand into Fulgurite");
        h.assertTrue(level.destroyBlock(sand, true), "Fulgurite could not be harvested");
        var chunks = level.getEntitiesOfClass(ItemEntity.class, new AABB(sand).inflate(1),
                drop -> drop.getItem().is(item("fulgurite").getItem()));
        h.assertTrue(chunks.size() == 1 && chunks.getFirst().getItem().getCount() >= 2,
                "Ordinary Fulgurite loot not found");
        return chunks.getFirst().getItem().split(1);
    }

    static ItemStack craft(GameTestHelper h, String id, int count, ItemStack... slots) {
        var level = h.getLevel();
        var input = CraftingInput.of(3, 3, List.of(slots));
        var result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow().value().assemble(input, level.registryAccess());
        h.assertTrue(EntanglementSynthesizer.matches(result, id, count), "Exact crafting grid failed: " + id);
        return result;
    }

    private static void assertOutput(GameTestHelper h, ProcessingMachine machine, String id, int count) {
        h.assertTrue(EntanglementSynthesizer.matches(machine.inventory().getItem(machine.outputSlot()), id, count),
                "Output mismatch: " + id);
    }

    static ProcessingMachineRecipe recipe(GameTestHelper h, String key) {
        return h.getLevel().getRecipeManager().getAllRecipesFor(SinguloFabric.MACHINE_RECIPE).stream()
                .filter(r -> r.id().equals(SinguloFabric.id("precision_assembler/" + key)))
                .findFirst().orElseThrow().value();
    }

    static ItemStack item(String key) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(key)));
    }

    static void arrange(ProcessingMachine assembler, ProcessingMachineRecipe recipe,
            IntFunction<ItemStack> ingredient) {
        for (int i = 0; i < 21; i++) {
            int square = ProcessingStation.assemblySquare(i);
            char cell = recipe.shape().get(square / 5).charAt(square % 5);
            if (cell != ' ') assembler.inventory().setItem(i, ingredient.apply(cell));
        }
    }

    private static void checkSpent(GameTestHelper h, ProcessingMachine assembler, int paid, int expected) {
        h.assertTrue(paid == expected && assembler.energy().getAmount() == 0
                        && IntStream.range(0, 21).allMatch(i -> assembler.inventory().getItem(i).isEmpty()),
                "Precise ingredients or energy were not consumed");
    }
}
