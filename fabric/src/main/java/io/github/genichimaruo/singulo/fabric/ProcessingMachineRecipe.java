package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.genichimaruo.singulo.recipe.PortRecipeNumbers;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/** The supported processing, selected dual-fluid input and supported mass subset of the upstream singulo:machine format. */
record ProcessingMachineRecipe(String station, int stage, int time, int energy, List<Part> ingredients,
                        ItemStack result, int priority, List<FluidInput> fluidIngredients, Optional<MassPart> mass, List<FluidProduct> fluidResults, Optional<Ingredient> restore, List<String> shape, ItemStack byproduct, int minSize) implements Recipe<ProcessingMachineRecipe.Input> {
    private static final MapCodec<ProcessingMachineRecipe> CODEC = onlyFields(RecordCodecBuilder.<ProcessingMachineRecipe>mapCodec(i -> i.group(
            Codec.STRING.fieldOf("station").forGetter(ProcessingMachineRecipe::station),
            PortRecipeNumbers.POSITIVE.optionalFieldOf("stage", 1).forGetter(ProcessingMachineRecipe::stage),
            PortRecipeNumbers.POSITIVE.fieldOf("time").forGetter(ProcessingMachineRecipe::time),
            PortRecipeNumbers.NONNEGATIVE.optionalFieldOf("energy", 0).forGetter(ProcessingMachineRecipe::energy),
            Part.CODEC.codec().listOf().fieldOf("ingredients").forGetter(ProcessingMachineRecipe::ingredients),
            PortRecipeNumbers.STACK.optionalFieldOf("result", ItemStack.EMPTY).forGetter(ProcessingMachineRecipe::result),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(ProcessingMachineRecipe::priority),
            FluidInput.CODEC.codec().listOf().optionalFieldOf("fluid_ingredients", List.of()).forGetter(ProcessingMachineRecipe::fluidIngredients),
            MassPart.CODEC.codec().optionalFieldOf("mass").forGetter(ProcessingMachineRecipe::mass),
            FluidProduct.CODEC.codec().listOf().optionalFieldOf("fluid_results", List.of()).forGetter(ProcessingMachineRecipe::fluidResults),
            Ingredient.CODEC_NONEMPTY.optionalFieldOf("restore").forGetter(ProcessingMachineRecipe::restore),
            Codec.STRING.listOf().optionalFieldOf("shape", List.of()).forGetter(ProcessingMachineRecipe::shape),
            PortRecipeNumbers.STACK.optionalFieldOf("byproduct", ItemStack.EMPTY).forGetter(ProcessingMachineRecipe::byproduct),
            PortRecipeNumbers.NONNEGATIVE.optionalFieldOf("min_size", 0).forGetter(ProcessingMachineRecipe::minSize)
    ).apply(i, ProcessingMachineRecipe::new)), Set.of("type", "station", "stage", "time", "energy", "ingredients", "result", "priority",
            "fluid_ingredients", "mass", "fluid_results", "restore", "shape", "byproduct", "min_size")).validate(recipe -> {
        if (recipe.station.equals("degenerate_compactor") && !recipe.fluidIngredients.isEmpty()) {
            return ProcessingMachineRecipe.acceptsCooledShell.test(recipe) ? DataResult.success(recipe)
                    : DataResult.error(() -> "Unsupported fluid compactor recipe");
        }
        if (recipe.station.equals("accretion_jet_forge")) {
            return ProcessingMachineRecipe.acceptsForge.test(recipe) ? DataResult.success(recipe)
                    : DataResult.error(() -> "Unsupported jet forge recipe");
        }
        if (recipe.station.equals("particle_accelerator")) {
            return ProcessingMachineRecipe.acceptsCollision.test(recipe) ? DataResult.success(recipe)
                    : DataResult.error(() -> "Unsupported accelerator collision");
        }
        if (recipe.fluidIngredients.stream().anyMatch(fluid -> fluid.fluid().equals("singulo:hydrogen")))
            return DataResult.error(() -> "Hydrogen feed requires the isolated accelerator");
        if (recipe.minSize != 0 && !(recipe.station.equals("cryogenic_cooling_tower") && recipe.onlyFluid("singulo:helium")))
            return DataResult.error(() -> "Minimum-size gating is only implemented for isolated helium liquefaction");
        if (recipe.station.equals("time_crystal_incubator")) {
            if (recipe.restore.isPresent())
                return TimeCrystalIncubator.restorationRecipe(recipe) ? DataResult.success(recipe)
                        : DataResult.error(() -> "Unsupported isolated seed restoration");
            return recipe.stage == 4 && recipe.ingredients.size() == 5 && recipe.ingredients.stream().filter(part -> part.tier() == 3 && part.uses() > 0).count() == 1
                    && recipe.ingredients.stream().filter(part -> part.tier() == 0 && part.uses() > 0).count() == 1
                    && recipe.result.getItem() instanceof PortCatalystItem catalyst && catalyst.stage == 4 && recipe.result.getCount() == 1
                    && recipe.fluidIngredients.isEmpty() && recipe.fluidResults.isEmpty() && recipe.mass.isEmpty()
                    && recipe.restore.isEmpty() && recipe.shape.isEmpty() && recipe.byproduct.isEmpty()
                    ? DataResult.success(recipe) : DataResult.error(() -> "Unsupported isolated Time Crystal Incubator recipe");
        }
        if (!recipe.station.equals("precision_assembler") && recipe.ingredients.stream().anyMatch(part -> part.tier() != 0))
            return DataResult.error(() -> "Tiered catalyst input is only implemented on the Fabric Time Crystal Incubator");
        if (recipe.station.equals("laser_cooler")) {
            boolean bose = EntanglementSynthesizer.matches(recipe.result, "bose_condensate_catalyst", 1)
                    && recipe.fluidIngredients.size() == 2 && recipe.fluidIngredients.stream().map(FluidInput::fluid)
                            .collect(java.util.stream.Collectors.toSet()).equals(Set.of("singulo:liquid_nitrogen", "singulo:liquid_helium"))
                    && recipe.ingredients.size() == 3 && recipe.ingredients.stream().noneMatch(part -> part.uses() > 0);
            boolean atoms = EntanglementSynthesizer.matches(recipe.result, "cold_atoms", 2) && recipe.onlyFluid("singulo:liquid_helium")
                    && recipe.ingredients.size() == 3 && recipe.ingredients.stream().filter(part -> part.uses() == 1
                            && LaserCooler.matchesTrap(part.ingredient())).count() == 1
                    && recipe.ingredients.stream().filter(part -> part.uses() != 0).count() == 1;
            boolean optical = EntanglementSynthesizer.matches(recipe.result, "optical_lattice_substrate", 2)
                    && recipe.fluidIngredients.isEmpty() && recipe.ingredients.size() == 3
                    && recipe.ingredients.stream().allMatch(part -> part.uses() == 0 && part.count() == 1);
            boolean restoration = EntanglementSynthesizer.matches(recipe.result, "cold_atom_trap", 1)
                    && recipe.restore.filter(LaserCooler::matchesWornTrap).isPresent()
                    && recipe.onlyFluid("singulo:liquid_helium") && recipe.fluidIngredients.getFirst().amount() == 50
                    && recipe.time == 600 && recipe.energy == 4000 && recipe.ingredients.size() == 2
                    && recipe.ingredients.stream().allMatch(part -> part.uses() == 0);
            return recipe.stage == 3 && recipe.mass.isEmpty() && recipe.shape.isEmpty()
                    && recipe.fluidResults.isEmpty() && recipe.byproduct.isEmpty()
                    && (restoration || recipe.restore.isEmpty() && (bose || atoms || optical))
                    ? DataResult.success(recipe) : DataResult.error(() -> "Unsupported laser cooler recipe");
        }
        if (recipe.station.equals("entanglement_synthesizer")) {
            boolean pair = recipe.stage == 3 && recipe.ingredients.size() == 5
                    && EntanglementSynthesizer.matches(recipe.result, "entangled_element", 2)
                    && recipe.onlyFluid("singulo:liquid_nitrogen");
            boolean dry = recipe.fluidIngredients.isEmpty()
                    && (recipe.stage == 3 && recipe.time == 200 && recipe.energy == 2000
                        && recipe.ingredients.size() == 2
                        && recipe.result.is(net.minecraft.world.item.Items.ENDER_PEARL) && recipe.result.getCount() == 1
                    || recipe.stage == 4 && recipe.time == 800 && recipe.energy == 4000
                        && recipe.ingredients.size() == 3
                        && EntanglementSynthesizer.matches(recipe.result, "phase_sync_plate", 1));
            return (pair || dry) && recipe.ingredients.stream().noneMatch(part -> part.uses() > 0)
                    && recipe.fluidResults.isEmpty() && recipe.mass.isEmpty() && recipe.restore.isEmpty()
                    && recipe.shape.isEmpty() && recipe.byproduct.isEmpty()
                    ? DataResult.success(recipe) : DataResult.error(() -> "Unsupported entanglement recipe");
        }
        if (recipe.station.equals("catalytic_reactor")) {
            boolean waterRecipe = !recipe.result.isEmpty() && recipe.onlyFluid("minecraft:water");
            boolean muonRecipe = EntanglementSynthesizer.matches(recipe.result, "muon_catalyst", 1)
                    && recipe.onlyFluid("singulo:liquid_nitrogen") && recipe.fluidIngredients.getFirst().amount() == 20
                    && recipe.time == 400 && recipe.energy == 200 && recipe.ingredients.size() == 5 && recipe.byproduct.isEmpty();
            return recipe.stage == 2 && (waterRecipe || muonRecipe || recipe.recyclesMuonCasings())
                    && !recipe.ingredients.isEmpty() && recipe.ingredients.stream().noneMatch(part -> part.uses() > 0)
                    && recipe.fluidResults.isEmpty() && recipe.mass.isEmpty() && recipe.restore.isEmpty() && recipe.shape.isEmpty()
                    ? DataResult.success(recipe) : DataResult.error(() -> "Unsupported catalytic reactor recipe");
        }
        if (!recipe.byproduct.isEmpty()) return DataResult.error(() -> "A byproduct requires a two-output reactor");
        if (recipe.station.equals("singularity_encapsulator")) {
            boolean vessel = VesselAssembly.FILLED_VESSEL != null && recipe.result.is(VesselAssembly.FILLED_VESSEL)
                    && recipe.result.getCount() == 1 && recipe.stage == 5 && recipe.time == 1200 && recipe.energy == 200_000
                    && recipe.ingredients.size() == 3 && recipe.shape.isEmpty() && recipe.mass.isEmpty()
                    && recipe.restore.isEmpty() && recipe.fluidIngredients.isEmpty() && recipe.fluidResults.isEmpty()
                    && recipe.ingredients.stream().allMatch(part -> part.uses() == 0);
            return vessel || ProcessingMachineRecipe.acceptsBillet.test(recipe) ? DataResult.success(recipe)
                    : DataResult.error(() -> "Unsupported encapsulation recipe");
        }
        if (recipe.station.equals("precision_assembler")) return recipe.validateAssembly();
        if (!recipe.shape.isEmpty()) return DataResult.error(() -> "Assembly shape requires the precision assembler");
        if (recipe.station.equals("archive_terminal")) {
            boolean validOutput = !recipe.result.isEmpty() && (recipe.restore.isEmpty()
                    || recipe.result.getCount() == 1
                    && (recipe.result.is(SinguloFabric.CONTROL_UNIT) || recipe.result.is(RuinCaches.OBSERVATION_LOG)));
            boolean quantumCard = recipe.stage == 3 && EntanglementSynthesizer.matches(recipe.result, "data_card_quantum_fragment", 1)
                    && recipe.restore.isEmpty() && recipe.ingredients.size() == 2
                    && recipe.ingredients.stream().anyMatch(part -> part.uses() == 1 && EntanglementSynthesizer.matchesFragment(part.ingredient()))
                    && recipe.ingredients.stream().anyMatch(part -> part.uses() == 0 && part.count() == 1
                            && part.ingredient().test(new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("blank_data_card")))));
            return (recipe.stage == 1 || quantumCard) && validOutput && recipe.mass.isEmpty() && recipe.fluidIngredients.isEmpty()
                    && recipe.fluidResults.isEmpty() && !recipe.ingredients.isEmpty()
                    && (recipe.restore.isEmpty() || recipe.ingredients.stream().noneMatch(part -> part.uses() > 0))
                    ? DataResult.success(recipe) : DataResult.error(() -> "Unsupported stage-one archive recipe");

        }
        if (recipe.station.equals("cryogenic_cooling_tower")) {
            boolean nitrogen = recipe.ingredients.isEmpty() && recipe.fluidIngredients.isEmpty() && recipe.result.isEmpty()
                    && recipe.fluidResults.size() == 1 && recipe.fluidResults.getFirst().id().equals("singulo:liquid_nitrogen");
            boolean processing = recipe.onlyFluid("singulo:liquid_nitrogen") && !recipe.ingredients.isEmpty()
                    && recipe.fluidResults.isEmpty() && !recipe.result.isEmpty()
                    && recipe.ingredients.stream().filter(part -> part.uses() > 0).allMatch(part ->
                            part.ingredient().test(new ItemStack(SinguloFabric.CONTROL_UNIT)));
            boolean quench = recipe.ingredients.isEmpty() && recipe.fluidResults.isEmpty()
                    && recipe.fluidIngredients.size() == 2
                    && recipe.fluidIngredients.stream().anyMatch(part -> part.fluid().equals("singulo:liquid_nitrogen"))
                    && (recipe.result.is(net.minecraft.world.item.Items.PACKED_ICE) && recipe.fluidIngredients.stream().anyMatch(part -> part.fluid().equals("minecraft:water"))
                    || recipe.result.is(net.minecraft.world.item.Items.OBSIDIAN) && recipe.fluidIngredients.stream().anyMatch(part -> part.fluid().equals("minecraft:lava")));
            boolean wire = EntanglementSynthesizer.matches(recipe.result, "superconducting_wire", 3)
                    && recipe.fluidIngredients.isEmpty() && recipe.fluidResults.isEmpty() && recipe.ingredients.size() == 1
                    && recipe.ingredients.getFirst().uses() == 0 && recipe.ingredients.getFirst().count() == 1
                    && recipe.ingredients.getFirst().ingredient().test(new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("superconducting_coil"))));
            boolean liquefaction = LaserCooler.HELIUM != null && recipe.stage == 3 && recipe.minSize >= 10
                    && recipe.ingredients.isEmpty() && recipe.onlyFluid("singulo:helium") && recipe.result.isEmpty()
                    && recipe.fluidResults.size() == 1 && recipe.fluidResults.getFirst().id().equals("singulo:liquid_helium");
            boolean heliumCartridge = LaserCooler.HELIUM != null && recipe.stage == 3 && recipe.minSize >= 10
                    && recipe.onlyFluid("singulo:helium") && recipe.fluidResults.isEmpty()
                    && EntanglementSynthesizer.matches(recipe.result, "helium_cartridge", 1)
                    && recipe.ingredients.size() == 1
                    && recipe.ingredients.getFirst().uses() == 0 && recipe.ingredients.getFirst().count() == 1
                    && recipe.ingredients.getFirst().ingredient().test(new ItemStack(
                            BuiltInRegistries.ITEM.get(SinguloFabric.id("empty_coolant_cartridge"))));
            boolean vesselWire = recipe.stage == 4 && recipe.time == 400 && recipe.energy == 4_000
                    && EntanglementSynthesizer.matches(recipe.result, "topological_wire", 8)
                    && recipe.ingredients.size() == 2 && recipe.ingredients.getFirst().consumes("entangled_element", 1)
                    && (recipe.ingredients.getLast().consumes("superconducting_wire", 4)
                        || recipe.ingredients.getLast().consumes("superconducting_cable", 16))
                    && recipe.fluidIngredients.isEmpty() && recipe.fluidResults.isEmpty();
            return recipe.mass.isEmpty() && recipe.restore.isEmpty()
                    && (recipe.stage == 2 && (nitrogen || processing || quench || wire) || liquefaction || heliumCartridge || vesselWire)
                    ? DataResult.success(recipe) : DataResult.error(() -> "Unsupported cooling tower recipe");
        }
        if (recipe.ingredients.stream().anyMatch(part -> part.uses() > 0))
            return DataResult.error(() -> "Used ingredients are only implemented on the Fabric archive terminal");
        if (recipe.restore.isPresent()) return DataResult.error(() -> "Restoration requires the archive terminal");
        if (recipe.station.equals("electrolyzer")) {
            if (recipe.result.isEmpty() && recipe.mass.isEmpty() && recipe.ingredients.isEmpty()
                    && recipe.onlyFluid("minecraft:water") && recipe.fluidResults.size() == 2
                    && recipe.fluidResults.stream().map(FluidProduct::id).collect(java.util.stream.Collectors.toSet())
                    .equals(Set.of("singulo:hydrogen", "singulo:oxygen"))) return DataResult.success(recipe);
            return DataResult.error(() -> "Electrolyzer requires water and separate hydrogen and oxygen outputs");
        }
        if (recipe.station.equals("compressor") && recipe.stage == 3) {
            boolean helium = LaserCooler.HELIUM != null && recipe.result.isEmpty() && recipe.ingredients.size() == 1
                    && recipe.ingredients.getFirst().uses() == 0 && recipe.fluidIngredients.isEmpty()
                    && recipe.fluidResults.size() == 1 && recipe.fluidResults.getFirst().id().equals("singulo:helium")
                    && recipe.mass.isEmpty();
            boolean plate = HawkingAssembly.PLATE != null && recipe.result.is(HawkingAssembly.PLATE) && recipe.result.getCount()==1
                    && recipe.ingredients.size()==1 && recipe.ingredients.getFirst().count()==1
                    && recipe.ingredients.getFirst().ingredient().test(new ItemStack(HawkingAssembly.INGOT))
                    && recipe.fluidIngredients.isEmpty() && recipe.fluidResults.isEmpty() && recipe.mass.isEmpty();
            return helium || plate ? DataResult.success(recipe) : DataResult.error(() -> "Unsupported stage-three compressor recipe");
        }
        if (recipe.result.isEmpty() || !recipe.fluidResults.isEmpty()) {
            return DataResult.error(() -> "This station requires an item result and has no fluid outputs");
        }
        if (recipe.station.equals("kiln") && recipe.stage==3) {
            boolean smelt = HawkingAssembly.INGOT!=null && recipe.result.is(HawkingAssembly.INGOT) && recipe.result.getCount()==1
                    && recipe.ingredients.size()==1 && recipe.ingredients.getFirst().count()==2
                    && recipe.ingredients.getFirst().ingredient().test(new ItemStack(HawkingAssembly.RAW))
                    && recipe.fluidIngredients.isEmpty() && recipe.mass.isEmpty();
            return smelt ? DataResult.success(recipe) : DataResult.error(() -> "Unsupported stage-three kiln recipe");
        }
        if (recipe.mass.isPresent()) {
            boolean ordinary = recipe.stage == 1 && !recipe.mass.get().metalOnly();
            return recipe.station.equals("compressor") && (ordinary || recipe.metalCompression())
                    && recipe.ingredients.isEmpty() && recipe.fluidIngredients.isEmpty()
                    ? DataResult.success(recipe)
                    : DataResult.error(() -> "Unsupported compressor mass recipe");
        }
        if (recipe.station.equals(ProcessingStation.PELTIER_COOLER.getSerializedName())) {
            if (recipe.ingredients.isEmpty() && recipe.onlyFluid("minecraft:water")) return DataResult.success(recipe);
            return DataResult.error(() -> "The Peltier cooler requires one water ingredient and no item input");
        }
        if (recipe.ingredients.isEmpty() || !recipe.fluidIngredients.isEmpty()
                && !(recipe.station.equals("kiln") && recipe.onlyFluid("singulo:oxygen"))) {
            return DataResult.error(() -> "This station requires consumed items and does not accept fluids");
        }
        return DataResult.success(recipe);
    });

    // No accelerator station or recipes in the normal profile. Only the GameTest initializer opts in.
    static java.util.function.Predicate<ProcessingMachineRecipe> acceptsCollision = recipe -> false;
    static java.util.function.Predicate<ProcessingMachineRecipe> acceptsCooledShell = recipe -> false;
    static java.util.function.Predicate<ProcessingMachineRecipe> acceptsBillet = recipe -> false;
    static java.util.function.Predicate<ProcessingMachineRecipe> acceptsForge = recipe -> false;
    static java.util.function.Predicate<ProcessingMachineRecipe> acceptsForgeBoard = recipe -> false;

    boolean rc1CatalystBoard() {
        if (!station.equals("precision_assembler") || stage != 3 || energy != 2_000) return false;
        if (time == 240) return EntanglementSynthesizer.matches(result, "laser_cooler", 1);
        return time == 200 && (EntanglementSynthesizer.matches(result, "entanglement_synthesizer", 1)
                || result.is(VoidCollector.Kind.DEEP_SEA.block.asItem()) && result.getCount() == 1);
    }

    // RC2 uses ordinary, uncharged parts. Keep the common tags as tags even before a data reload binds them.
    private static Part boardItem(String id, int count) {
        return new Part(Ingredient.of(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id))), count, 0);
    }

    private static Part boardTag(String id, int count) {
        return new Part(Ingredient.of(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                net.minecraft.resources.ResourceLocation.parse(id))), count, 0);
    }

    private boolean validExtractionBoard(boolean scanner) {
        if (energy != 100 || priority != 0 || minSize != 0 || result.getCount() != 1
                || !result.getComponentsPatch().isEmpty()) return false;
        if (scanner) return stage == 3 && time == 160
                && shape.equals(List.of("     ", " ABA ", " DCD ", " D D ", "     "))
                && ingredients.equals(List.of(boardItem("singulo:entangled_element", 2),
                        boardItem("singulo:superconducting_coil", 1), boardItem("minecraft:ender_eye", 1),
                        boardTag("c:plates/steel", 4)));
        return stage == 4 && time == 240
                && shape.equals(List.of("     ", " DAD ", " CBC ", " E E ", "     "))
                && ingredients.equals(List.of(boardItem("singulo:neutrino_scanner", 1),
                        boardItem("singulo:android_mining_upgrade", 1), boardItem("singulo:entangled_element", 2),
                        boardTag("c:ender_pearls", 2), boardItem("singulo:phase_sync_plate", 2)));
    }

    private DataResult<ProcessingMachineRecipe> validateAssembly() {
        boolean scanner = result.getItem() instanceof io.github.genichimaruo.singulo.item.NeutrinoScannerItem;
        boolean extractionBoard = scanner || result.getItem() instanceof io.github.genichimaruo.singulo.construction.StationModuleItem module
                && module.kind == io.github.genichimaruo.singulo.construction.StationModuleItem.Kind.ORE_EXTRACTION;
        if (extractionBoard && !validExtractionBoard(scanner))
            return DataResult.error(() -> "Invalid neutrino scanner or ore extraction module board");
        boolean lateAssembly = extractionBoard || stage == 3 && (EntanglementSynthesizer.matches(result, "quantum_key", 1)
                || EntanglementSynthesizer.matches(result, "sealed_container_2", 1));
        boolean blueprintBoard = stage == 3 && energy == 100
                && (time == 200 && (EntanglementSynthesizer.matches(result, "quantum_computing_module", 1)
                        || EntanglementSynthesizer.matches(result, "construction_scanner", 1)
                        || EntanglementSynthesizer.matches(result, "construction_station", 1))
                    || time == 160 && EntanglementSynthesizer.matches(result, "blueprint_table", 1)
                    || time == 280 && EntanglementSynthesizer.matches(result, "open_pit_station", 1));
        // The two stage-2 gravity boards use ordinary assembly. Only the lift
        // needs a stage-3 exception, without a catalyst or extra output.
        boolean gravityLift = stage == 3 && time == 160 && energy == 2_000 && byproduct.isEmpty()
                && EntanglementSynthesizer.matches(result, "gravity_lift", 1)
                && ingredients.size() == 6 && ingredients.get(1).consumes("zero_gravity_block", 1)
                && ingredients.get(2).consumes("superconducting_coil", 2)
                && ingredients.get(5).consumes("basic_circuit", 1)
                && shape.equals(List.of("     ", " ABA ", " CDC ", " EFE ", "     "));
        boolean gravityStabilizer = stage == 5 && VoidCollector.DUST != null
                && EntanglementSynthesizer.matches(result, "gravity_field_stabilizer", 1);
        boolean vesselParts = stage == 5 && time == 200 && energy == 100
                && (EntanglementSynthesizer.matches(result, "confinement_ring", 1)
                    || EntanglementSynthesizer.matches(result, "empty_black_hole_vessel", 1));
        boolean reactorAttachment = stage == 5 && result.getCount() == 1
                && (HawkingAssembly.COLLECTOR != null && result.is(HawkingAssembly.COLLECTOR)
                    || HawkingAssembly.JET != null && result.is(HawkingAssembly.JET)
                    && time == 180 && energy == 100 && byproduct.isEmpty() && ingredients.size() == 4
                    && ingredients.stream().allMatch(part -> part.tier() == 0)
                    && ingredients.get(0).consumes("optical_lattice_substrate", 2)
                    && ingredients.get(1).consumes("superconducting_coil", 2)
                    && ingredients.get(2).consumes("entangled_element", 1)
                    && ingredients.get(3).consumes("nihonium_plate", 2)
                    && shape.equals(List.of("     ", " A A ", " BCB ", " D D ", "     ")));
        boolean singularityKey = stage == 5 && VesselAssembly.FILLED_VESSEL != null
                && EntanglementSynthesizer.matches(result,"singularity_key",1) && time == 300 && energy == 200_000;
        var charges = ingredients.stream().filter(part -> part.uses() > 0).toList();
        boolean chargedMachine = stage == 3 && charges.size() == 1 && charges.getFirst().tier() == 2
                && charges.getFirst().uses() == 24_000
                && rc1CatalystBoard();
        if ((stage != 2 && !chargedMachine && !singularityKey && !lateAssembly && !blueprintBoard
                && !gravityLift && !gravityStabilizer && !vesselParts && !reactorAttachment
                && !acceptsForgeBoard.test(this)) || result.isEmpty() || ingredients.isEmpty() || restore.isPresent() || mass.isPresent()
                || !fluidIngredients.isEmpty() || !fluidResults.isEmpty() || !charges.isEmpty() && !chargedMachine) {
            return DataResult.error(() -> "Unsupported shaped assembly or off-board catalyst");
        }
        if (shape.size() != 5 || shape.stream().anyMatch(row -> row.length() != 5))
            return DataResult.error(() -> "Assembly needs five rows of five characters");
        int[] counts = new int[ingredients.size()];
        for (int row = 0; row < 5; row++) for (int col = 0; col < 5; col++) {
            char cell = shape.get(row).charAt(col);
            if (cell == ' ') continue;
            int index = cell - 'A';
            if ((row == 0 || row == 4) && (col == 0 || col == 4)
                    || index < 0 || index >= counts.length || cell > 'Z') {
                return DataResult.error(() -> "Invalid assembly board cell: " + cell);
            }
            counts[index]++;
        }
        for (int i = 0; i < counts.length; i++) if (counts[i] != (ingredients.get(i).uses() > 0 ? 0 : ingredients.get(i).count()))
            return DataResult.error(() -> "Assembly board counts differ from ingredient quantities");
        return DataResult.success(this);
    }

    private Plan assemblyPlan(Input input) {
        if (input.size() != 21 && input.size() != 22) return null;
        int[] consumed = new int[21];
        for (int cell = 0; cell < consumed.length; cell++) {
            int square = ProcessingStation.assemblySquare(cell);
            char symbol = shape.get(square / 5).charAt(square % 5);
            ItemStack stack = input.getItem(cell);
            if (symbol == ' ') {
                if (!stack.isEmpty()) return null;
            } else {
                if (stack.isEmpty() || stack.getItem().hasCraftingRemainingItem() || !ingredients.get(symbol - 'A').ingredient().test(stack)) return null;
                consumed[cell] = 1;
            }
        }
        int[] uses = new int[input.size()];
        double speed = 1;
        for (var part : ingredients) {
            if (part.uses() == 0) continue;
            if (input.size() != 22) return null;
            var stack = input.getItem(21);
            // A tiered charge accepts any catalyst meeting the minimum tier.
            if (!(stack.getItem() instanceof PortCatalystItem c) || stack.getCount() != 1) return null;
            if (part.tier() == 0 && !part.ingredient().test(stack)) return null;
            int payment = part.tier() == 0 ? part.uses() : c.payment(part.uses(), part.tier());
            if (payment <= 0 || c.data(stack).remaining() < payment) return null;
            uses[21] = payment;
            if (part.tier() > 0) speed = 1 + 0.25 * Math.min(c.stage - part.tier(), 2);
        }
        return new Plan(consumed, uses, speed);
    }

    // This is the only dry reactor operation. Do not admit arbitrary item-only recipes
    // or a tag that also accepts charged catalysts.
    private boolean recyclesMuonCasings() {
        if (time != 200 || energy != 200 || priority != 0 || !fluidIngredients.isEmpty()
                || !byproduct.isEmpty() || ingredients.size() != 1 || ingredients.getFirst().count() != 4
                || !EntanglementSynthesizer.matches(result, "muon_bundle", 2)
                || !result.getComponentsPatch().isEmpty()) return false;
        var spent = BuiltInRegistries.ITEM.get(SinguloFabric.id("spent_muon_catalyst"));
        var ops = com.mojang.serialization.JsonOps.INSTANCE;
        var actual = Ingredient.CODEC_NONEMPTY.encodeStart(ops, ingredients.getFirst().ingredient()).result();
        return actual.isPresent() && actual.equals(Ingredient.CODEC_NONEMPTY.encodeStart(ops, Ingredient.of(spent)).result());
    }

    private boolean onlyFluid(String id) {
        return fluidIngredients.size() == 1 && fluidIngredients.getFirst().fluid().equals(id);
    }

    record FluidProduct(String id, int amount) {
        private static final MapCodec<FluidProduct> CODEC = onlyFields(RecordCodecBuilder.<FluidProduct>mapCodec(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(FluidProduct::id),
                Codec.intRange(1, ProcessingMachine.WATER_CAPACITY_MB).fieldOf("amount").forGetter(FluidProduct::amount)
        ).apply(i, FluidProduct::new)), Set.of("id", "amount"));
        long droplets() { return amount * (FluidConstants.BUCKET / 1_000); }
    }

    // NeoForge recipe amounts are mB; Fabric Transfer represents a bucket as 81,000 droplets.
    // Only the original Lv1 metal operation may pass the existing compressor stage ceiling.
    boolean metalCompression() {
        return station.equals("compressor") && stage == 4 && time == 10 && energy == 20
                && mass.isPresent() && mass.get().metalOnly() && mass.get().amount() == 9
                && result.is(SinguloFabric.COMPRESSED_METAL_BLOCK_1.asItem()) && result.getCount() == 1
                && byproduct.isEmpty();
    }

    boolean free() { return ingredients.isEmpty() && fluidIngredients.isEmpty() && mass.isEmpty() && restore.isEmpty(); }

    record MassPart(double amount, boolean metalOnly) {
        private static final MapCodec<MassPart> CODEC = onlyFields(RecordCodecBuilder.<MassPart>mapCodec(i -> i.group(
                Codec.DOUBLE.fieldOf("amount").forGetter(MassPart::amount),
                Codec.BOOL.optionalFieldOf("metal_only", false).forGetter(MassPart::metalOnly)
        ).apply(i, MassPart::new)), Set.of("amount", "metal_only")).validate(part ->
                Double.isFinite(part.amount) && part.amount > 0 && part.amount <= 1e9
                        ? DataResult.success(part) : DataResult.error(() -> "Invalid mass requirement"));
    }

    record FluidInput(String fluid, int amount) {
        private static final MapCodec<FluidInput> CODEC = onlyFields(RecordCodecBuilder.<FluidInput>mapCodec(i -> i.group(
                Codec.STRING.fieldOf("fluid").forGetter(FluidInput::fluid),
                Codec.intRange(1, ProcessingMachine.WATER_CAPACITY_MB).fieldOf("amount").forGetter(FluidInput::amount)
        ).apply(i, FluidInput::new)), Set.of("fluid", "amount")).validate(part -> Set.of("minecraft:water", "minecraft:lava", "singulo:hydrogen", "singulo:oxygen", "singulo:liquid_nitrogen", "singulo:liquid_helium", "singulo:helium").contains(part.fluid)
                ? DataResult.success(part) : DataResult.error(() -> "Unsupported processing fluid"));
        long droplets() { return amount * (FluidConstants.BUCKET / 1_000); }
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, ProcessingMachineRecipe> STREAM =
            ByteBufCodecs.fromCodecWithRegistries(CODEC.codec());

    record Part(Ingredient ingredient, int count, int uses, int tier) {
        Part(Ingredient ingredient, int count, int uses) { this(ingredient, count, uses, 0); }
        private boolean consumes(String id, int amount) {
            return uses == 0 && count == amount
                    && ingredient.test(new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id))));
        }

        private static final MapCodec<Part> CODEC = onlyFields(RecordCodecBuilder.<Part>mapCodec(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(Part::ingredient),
                PortRecipeNumbers.POSITIVE.optionalFieldOf("count", 1).forGetter(Part::count),
                PortRecipeNumbers.NONNEGATIVE.optionalFieldOf("uses", 0).forGetter(Part::uses),
                Codec.intRange(0, 5).optionalFieldOf("tier", 0).forGetter(Part::tier)
        ).apply(i, Part::new)), Set.of("ingredient", "count", "uses", "tier")).validate(part ->
                part.uses == 0 && part.tier == 0 || part.uses > 0 && part.count == 1 ? DataResult.success(part)
                        : DataResult.error(() -> "Invalid charged or tiered input"));
    }

    record Input(List<ItemStack> items, long fluidAmount, long nitrogenAmount, double mass, long liquidHeliumAmount, long heliumGasAmount, long lavaAmount) implements RecipeInput {
        Input(List<ItemStack> items, long fluidAmount, double mass) { this(items, fluidAmount, 0, mass, 0, 0, 0); }
        Input(List<ItemStack> items) { this(items, 0, 0); }
        Input(List<ItemStack> items, long water) { this(items, water, 0); }
        @Override public boolean isEmpty() { return fluidAmount == 0 && nitrogenAmount == 0 && liquidHeliumAmount == 0 && heliumGasAmount == 0 && lavaAmount == 0 && mass == 0 && RecipeInput.super.isEmpty(); }
        @Override public ItemStack getItem(int index) { return items.get(index); }
        @Override public int size() { return items.size(); }
    }

    /** Reject unsupported recipe constraints, rather than making a fluid or catalyst recipe free. */
    private static <R> MapCodec<R> onlyFields(MapCodec<R> delegate, Set<String> fields) {
        return new MapCodec<>() {
            @Override public <T> DataResult<R> decode(DynamicOps<T> ops, MapLike<T> input) {
                var extra = input.entries().map(entry -> ops.getStringValue(entry.getFirst()).result().orElse(""))
                        .filter(key -> !fields.contains(key)).sorted().toList();
                return extra.isEmpty() ? delegate.decode(ops, input)
                        : DataResult.error(() -> "Unported Singulo machine recipe fields: " + extra);
            }

            @Override public <T> RecordBuilder<T> encode(R r, DynamicOps<T> ops, RecordBuilder<T> prefix) {
                return delegate.encode(r, ops, prefix);
            }

            @Override public <T> Stream<T> keys(DynamicOps<T> ops) { return delegate.keys(ops); }
        };
    }

    /** Match quantities across input slots, in the same ingredient and slot order as upstream. */
    record Plan(int[] consumed, int[] uses, double catalystSpeed) {
        Plan(int[] consumed, int[] uses) { this(consumed, uses, 1); }
    }

    Plan plan(Input input) {
        if (station.equals("time_crystal_incubator")) return TimeCrystalIncubator.plan(this, input);
        if (!shape.isEmpty()) return assemblyPlan(input);
        boolean missingFluid = fluidIngredients.stream().anyMatch(fluid -> (switch (fluid.fluid()) {
            case "singulo:liquid_nitrogen" -> input.nitrogenAmount();
            case "singulo:liquid_helium" -> input.liquidHeliumAmount();
            case "singulo:helium" -> input.heliumGasAmount();
            case "minecraft:lava" -> input.lavaAmount();
            default -> input.fluidAmount();
        }) < fluid.droplets());
        if (missingFluid || mass.isPresent() && input.mass() + Math.min(1e-6, mass.get().amount() / 1e6) < mass.get().amount()) return null;
        int[] consumed = new int[input.size()];
        int[] uses = new int[input.size()];
        int restoreSlot = restorationSlot(input);
        if (restore.isPresent() && restoreSlot < 0) return null;
        if (restoreSlot >= 0) consumed[restoreSlot] = 1;
        for (Part part : ingredients) {
            if (part.uses() > 0) {
                int slot = 0;
                for (; slot < input.size(); slot++) {
                    ItemStack stack = input.getItem(slot);
                    if (consumed[slot] == 0 && uses[slot] == 0 && part.ingredient().test(stack)
                            && (station.equals("cryogenic_cooling_tower") ? ControlUnitItem.canSpend(stack, part.uses())
                                    : EntanglementSynthesizer.isFragment(stack) ? EntanglementSynthesizer.canSpendFragment(stack, part.uses())
                                    : LaserCooler.isTrap(stack) ? LaserCooler.canSpendTrap(stack, part.uses())
                                    : RuinCaches.canUseLog(stack, part.uses()))) break;
                }
                if (slot == input.size()) return null;
                uses[slot] = part.uses();
                continue;
            }
            int need = part.count();
            for (int slot = 0; slot < input.size() && need > 0; slot++) {
                ItemStack stack = input.getItem(slot);
                if (slot == restoreSlot || uses[slot] != 0 || !part.ingredient().test(stack)) continue;
                int take = Math.min(need, stack.getCount() - consumed[slot]);
                consumed[slot] += take;
                need -= take;
            }
            if (need != 0) return null;
        }
        return new Plan(consumed, uses);
    }

    @Override public boolean matches(Input input, Level level) { return plan(input) != null; }
    int restorationSlot(Input input) {
        if (restore.isEmpty()) return -1;
        for (int i = 0; i < input.size(); i++) {
            var stack = input.getItem(i);
            if (restore.get().test(stack)
                    && (result.is(SinguloFabric.CONTROL_UNIT) && ControlUnitItem.canRestore(stack)
                        || result.is(RuinCaches.OBSERVATION_LOG) && RuinCaches.canRepairLog(stack)
                        || station.equals("time_crystal_incubator") && TimeCrystalIncubator.canRestore(stack, result)
                        || LaserCooler.isTrap(result) && LaserCooler.canRestoreTrap(stack))) return i;
        }
        return -1;
    }
    @Override public ItemStack assemble(Input input, HolderLookup.Provider registries) {
        if (restore.isEmpty()) return result.copy();
        int slot = restorationSlot(input);
        if (slot < 0) return ItemStack.EMPTY;
        if (result.is(RuinCaches.OBSERVATION_LOG)) return RuinCaches.repairLog(input.getItem(slot), result);
        if (station.equals("time_crystal_incubator")) return TimeCrystalIncubator.restore(input.getItem(slot), result);
        if (LaserCooler.isTrap(result)) return LaserCooler.restoreTrap(input.getItem(slot), result);
        return ControlUnitItem.restore(input.getItem(slot), result);
    }
    @Override public boolean canCraftInDimensions(int width, int height) { return true; }
    @Override public boolean isSpecial() { return true; }
    @Override public ItemStack getResultItem(HolderLookup.Provider registries) { return result.copy(); }
    @Override public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> list = NonNullList.create();
        ingredients.forEach(part -> list.add(part.ingredient()));
        restore.ifPresent(list::add);
        return list;
    }
    @Override public RecipeSerializer<?> getSerializer() { return SinguloFabric.MACHINE_SERIALIZER; }
    @Override public RecipeType<?> getType() { return SinguloFabric.MACHINE_RECIPE; }

    static final class Serializer implements RecipeSerializer<ProcessingMachineRecipe> {
        @Override public MapCodec<ProcessingMachineRecipe> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, ProcessingMachineRecipe> streamCodec() { return STREAM; }
    }
}
