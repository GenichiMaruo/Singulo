package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Server GameTests only. Validates the exact boards used along the accelerator production chain. */
public final class AcceleratorContainment implements Accelerator.Exterior {
    static Block matter;
    private static final List<String> FRAME = List.of("     ", "  C  ", " BAB ", "  C  ", "     ");
    private static final List<String> FRAME_PARTS = List.of("singulo:basic_frame",
            "singulo:nihonium_plate", "singulo:superconducting_wire");
    private static final int[] FRAME_COUNTS = {1, 2, 2};
    private static final List<String> BOARD = List.of("     ", " CBC ", " AFA ", " EDE ", "     ");
    private static final List<String> PARTS = List.of("singulo:superconducting_coil",
            "singulo:accelerator_focusing_magnet", "c:glass_blocks/colorless", "singulo:degenerate_precursor",
            "singulo:nihonium_plate", "singulo:nihonium_frame");
    private static final int[] COUNTS = {2, 1, 2, 1, 2, 1};

    static void register() {
        DegenerateCompactor.registerPrecursor();
        // The first nucleus is supplied. Subsequent nuclei can use the RC1 reconstruction board.
        for (String id : List.of("time_crystal_module", "degenerate_nucleus"))
            Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new SinguloItem(new Item.Properties().rarity(Rarity.RARE), 4, false));
        var billet = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("collapsar_billet"),
                new SinguloItem(new Item.Properties().rarity(Rarity.EPIC), 5, false));
        ProcessingMachineRecipe.acceptsBillet = r -> r.result().is(billet) && r.result().getCount() == 1
                && r.stage() == 5 && r.time() == 1200 && r.energy() == 200_000 && r.shape().isEmpty()
                && plain(r) && matchesParts(r, List.of("c:ingots/netherite", "singulo:degenerate_matter_shell",
                        "singulo:jet_condensate", "singulo:exotic_matter", "singulo:nihonium_plate"),
                        new int[]{1, 1, 4, 2, 2});
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("nihonium_frame"),
                new SinguloItem(new Item.Properties(), 3, false));
        matter = Accelerator.registerBlock("strange_matter",
                new Block(BlockBehaviour.Properties.of().strength(3.5F, 6).requiresCorrectToolForDrops()));
        AcceleratorCollector.register();
        AcceleratorStrangelet.register();
        Accelerator.exteriorFactory = AcceleratorContainment::new;
    }

    public static boolean frameOutput(Object candidate) {
        return candidate instanceof ProcessingMachineRecipe r
                && r.result().is(BuiltInRegistries.ITEM.get(SinguloFabric.id("nihonium_frame")));
    }

    public static boolean compactorOutput(Object candidate) {
        return candidate instanceof ProcessingMachineRecipe r && DegenerateCompactor.partOutput(r);
    }

    public static boolean encapsulatorOutput(Object candidate) {
        return candidate instanceof ProcessingMachineRecipe r && VesselAssembly.ENCAPSULATOR != null
                && r.result().is(VesselAssembly.ENCAPSULATOR.asItem());
    }

    private static boolean plain(ProcessingMachineRecipe r) {
        return r.priority() == 0 && r.minSize() == 0 && r.mass().isEmpty() && r.restore().isEmpty()
                && r.fluidIngredients().isEmpty() && r.fluidResults().isEmpty() && r.byproduct().isEmpty()
                && r.result().getComponentsPatch().isEmpty();
    }

    public static boolean crystalOutput(Object candidate) {
        if (!(candidate instanceof ProcessingMachineRecipe r)) return false;
        var id = BuiltInRegistries.ITEM.getKey(r.result().getItem());
        return id.getNamespace().equals("singulo") && switch (id.getPath()) {
            case "time_crystal_incubator", "time_crystal_module", "degenerate_nucleus" -> true;
            default -> false;
        };
    }

    private static boolean crystalBoard(ProcessingMachineRecipe r) {
        if (r.stage() != 4) return false;
        if (EntanglementSynthesizer.matches(r.result(), "time_crystal_incubator", 1))
            return r.time() == 200 && r.energy() == 20_000
                    && r.shape().equals(List.of(" B B ", " CEC ", " DAD ", " BFB ", "     "))
                    && DegenerateCompactor.matchesParts(r, List.of("singulo:nihonium_frame",
                    "singulo:optical_lattice_substrate", "singulo:entangled_element", "singulo:superconducting_coil",
                    "minecraft:clock", "singulo:degenerate_nucleus", "singulo:bose_condensate_catalyst"),
                    new int[]{1,4,2,2,1,1,1}, 36_000);
        if (EntanglementSynthesizer.matches(r.result(), "time_crystal_module", 4))
            return r.time() == 200 && r.energy() == 2_000
                    && r.shape().equals(List.of("     ", "     ", " CBC ", "     ", "     "))
                    && DegenerateCompactor.matchesParts(r, List.of("singulo:time_crystal_catalyst",
                    "singulo:optical_lattice_substrate", "c:plates/steel"), new int[]{1,1,2}, 36_000);
        return EntanglementSynthesizer.matches(r.result(), "degenerate_nucleus", 1)
                && r.time() == 1800 && r.energy() == 50_000
                && r.shape().equals(List.of("     ", "  C  ", " BAB ", "     ", "     "))
                && DegenerateCompactor.matchesParts(r, List.of("singulo:degenerate_precursor", "singulo:phase_sync_plate",
                "singulo:quantum_computing_module", "singulo:time_crystal_catalyst"), new int[]{1,2,1,1}, 4500);
    }

    public static boolean reactorOutput(Object candidate) {
        if (!(candidate instanceof ProcessingMachineRecipe r)) return false;
        var id = BuiltInRegistries.ITEM.getKey(r.result().getItem());
        return id.getNamespace().equals("singulo") && switch (id.getPath()) {
            case "reactor_core_controller", "reactor_gyro_drive", "reactor_stabilizer" -> true;
            default -> false;
        };
    }

    private static boolean reactorBoard(ProcessingMachineRecipe r) {
        if (r.stage() != 5 || r.time() != 180) return false;
        return switch (BuiltInRegistries.ITEM.getKey(r.result().getItem()).getPath()) {
            case "reactor_core_controller" -> r.energy() == 100_000
                    && r.shape().equals(List.of("     ", " CDC ", " BAB ", " CDC ", "  E  "))
                    && matchesParts(r, List.of("singulo:nihonium_frame", "singulo:quantum_computing_module",
                    "singulo:time_crystal_module", "singulo:gravity_field_stabilizer", "singulo:reactor_shell"),
                    new int[]{1,2,4,2,1});
            case "reactor_gyro_drive" -> r.energy() == 100
                    && r.shape().equals(List.of("     ", " BAD ", " CEC ", " DAB ", "     "))
                    && DegenerateCompactor.matchesParts(r, List.of("singulo:nihonium_plate", "singulo:meteoric_iron_ingot",
                    "singulo:superconducting_coil", "singulo:entangled_element", "singulo:reactor_shell",
                    "singulo:time_crystal_catalyst"), new int[]{2,2,2,2,1,1}, 1125);
            case "reactor_stabilizer" -> r.energy() == 100
                    && r.shape().equals(List.of("     ", " DCD ", " BAB ", " EFE ", "     "))
                    && matchesParts(r, List.of("singulo:reactor_shell", "singulo:superconducting_coil",
                    "singulo:entangled_element", "c:nuggets/gold", "singulo:white_ceramic_composite", "singulo:cold_atoms"),
                    new int[]{1,2,1,2,2,1});
            default -> false;
        };
    }

    public static boolean matchesBoard(Object candidate) {
        if (!(candidate instanceof ProcessingMachineRecipe r) || !r.station().equals("precision_assembler")
                || !plain(r)) return false;
        if (crystalOutput(r)) return crystalBoard(r);
        if (compactorOutput(r)) return DegenerateCompactor.matchesBoard(r);
        if (r.result().getCount() != 1) return false;
        if (reactorOutput(r)) return reactorBoard(r);
        if (encapsulatorOutput(r)) return r.stage() == 5 && r.time() == 180 && r.energy() == 100_000
                && r.shape().equals(List.of("  C  ", " BFB ", " DAD ", " BEB ", "     "))
                && matchesParts(r, List.of("singulo:nihonium_frame", "singulo:exotic_matter",
                        "singulo:quantum_computing_module", "singulo:time_crystal_module",
                        "singulo:reactor_shell", "singulo:degenerate_nucleus"), new int[]{1, 4, 1, 2, 1, 1});
        if (frameOutput(r)) return r.stage() == 3 && r.time() == 200 && r.energy() == 400
                && r.shape().equals(FRAME) && matchesParts(r, FRAME_PARTS, FRAME_COUNTS);
        return r.stage() == 4 && r.time() == 240 && r.energy() == 20_000
                && r.result().is(AcceleratorCollector.block.asItem()) && r.shape().equals(BOARD)
                && matchesParts(r, PARTS, COUNTS);
    }

    private static boolean matchesParts(ProcessingMachineRecipe r, List<String> parts, int[] counts) {
        return DegenerateCompactor.matchesParts(r, parts, counts, 0);
    }

    // Optional deterministic inputs belong to a single test controller, never to the world RNG.
    DoubleSupplier draw;
    IntUnaryOperator offset;

    private static void add(ServerLevel level, BlockPos pos, List<AcceleratorCollector> result) {
        if (level.hasChunkAt(pos) && level.getBlockState(pos).is(AcceleratorCollector.block)
                && level.getBlockEntity(pos) instanceof AcceleratorCollector c && !c.isRemoved()) result.add(c);
    }

    @Override public void inspect(Accelerator owner, BoundingBox box, AcceleratorRates settings, boolean completed) {
        if (!(owner.getLevel() instanceof ServerLevel world)) return;
        int y = box.minY(), side = box.getXSpan();
        var collectors = new ArrayList<AcceleratorCollector>();
        // Match Structures.forEachOuter order. The diagonal corners and the inner edge do not count.
        for (int x = box.minX(); x <= box.maxX(); x++) {
            add(world, new BlockPos(x, y, box.minZ() - 1), collectors);
            add(world, new BlockPos(x, y, box.maxZ() + 1), collectors);
        }
        for (int z = box.minZ(); z <= box.maxZ(); z++) {
            add(world, new BlockPos(box.minX() - 1, y, z), collectors);
            add(world, new BlockPos(box.maxX() + 1, y, z), collectors);
        }
        for (var c : collectors) c.link(side);
        if (!completed) return;
        for (var c : collectors) if (c.collect()) return;
        if (!collectors.isEmpty() || !eligible(side, settings.strangeletEnabled(), owner.menuValue(2),
                owner.menuValue(3))) return;
        if ((draw == null ? world.random.nextDouble() : draw.getAsDouble()) >= 1.0 / 400) return;

        IntUnaryOperator next = offset == null ? world.random::nextInt : offset;
        for (int i = 0; i < 16; i++) {
            var p = owner.getBlockPos().offset(next.applyAsInt(9) - 4, next.applyAsInt(3), next.applyAsInt(9) - 4);
            if (world.hasChunkAt(p) && world.getBlockState(p).isAir()) {
                world.setBlock(p, AcceleratorStrangelet.block.defaultBlockState(), Block.UPDATE_ALL);
                return;
            }
        }
    }

    static boolean eligible(int side, boolean enabled, int remaining, int capacity) {
        return side >= 24 && enabled && remaining < capacity / 5;
    }
}
