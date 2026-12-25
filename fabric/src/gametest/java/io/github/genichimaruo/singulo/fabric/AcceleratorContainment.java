package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.JsonOps;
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
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Server GameTests only. Includes the unlined compactor and its exact assembly boards. */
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
        for (String id : List.of("degenerate_precursor", "nihonium_frame"))
            Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id),
                    new SinguloItem(new Item.Properties(), id.equals("nihonium_frame") ? 3 : 4, false));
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

    public static boolean matchesBoard(Object candidate) {
        if (!(candidate instanceof ProcessingMachineRecipe r) || !r.station().equals("precision_assembler")
                || r.priority() != 0 || r.minSize() != 0 || r.mass().isPresent() || r.restore().isPresent()
                || !r.fluidIngredients().isEmpty() || !r.fluidResults().isEmpty() || !r.byproduct().isEmpty()
                || !r.result().getComponentsPatch().isEmpty()) return false;
        if (compactorOutput(r)) return DegenerateCompactor.matchesBoard(r);
        if (r.result().getCount() != 1) return false;
        if (frameOutput(r)) return r.stage() == 3 && r.time() == 200 && r.energy() == 400
                && r.shape().equals(FRAME) && matchesParts(r, FRAME_PARTS, FRAME_COUNTS);
        return r.stage() == 4 && r.time() == 240 && r.energy() == 20_000
                && r.result().is(AcceleratorCollector.block.asItem()) && r.shape().equals(BOARD)
                && matchesParts(r, PARTS, COUNTS);
    }

    private static boolean matchesParts(ProcessingMachineRecipe r, List<String> parts, int[] counts) {
        return matchesParts(r, parts, counts, 0);
    }

    static boolean matchesParts(ProcessingMachineRecipe r, List<String> parts, int[] counts, int uses) {
        if (r.ingredients().size() != parts.size()) return false;
        // Compare the declared item/tag itself. Tags may still be pending during datapack reload.
        for (int i = 0; i < parts.size(); i++) {
            var part = r.ingredients().get(i);
            boolean catalyst = parts.get(i).equals("singulo:bose_condensate_catalyst");
            if (part.uses() != (catalyst ? uses : 0) || part.tier() != (catalyst ? 3 : 0)
                    || part.count() != counts[i]) return false;
            var json = Ingredient.CODEC_NONEMPTY.encodeStart(JsonOps.INSTANCE, part.ingredient()).result().orElse(null);
            if (json != null && json.isJsonArray() && json.getAsJsonArray().size() == 1)
                json = json.getAsJsonArray().get(0);
            String key = parts.get(i).startsWith("c:") ? "tag" : "item";
            if (json == null || !json.isJsonObject() || json.getAsJsonObject().size() != 1
                    || !json.getAsJsonObject().has(key)
                    || !parts.get(i).equals(json.getAsJsonObject().get(key).getAsString())) return false;
        }
        return true;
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
