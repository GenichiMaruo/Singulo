package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.JsonOps;
import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.recipe.v1.ingredient.DefaultCustomIngredients;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import team.reborn.energy.api.EnergyStorage;

/** RC1 unlined, direct-feed variant. Only isolated tests load this station. Boards stay server-only. */
final class DegenerateCompactor extends BlockEntity implements AcceleratorPort.Host {
    private static final String PREFIX = "degenerate_compactor_";
    private static final String CATALYST = "singulo:bose_condensate_catalyst";
    private static final int CAPACITY = 4_000_000, RECEIVE = 400_000;
    static final int TANK_MB = 8_000;
    private static final long MB = FluidConstants.BUCKET / 1_000;
    private enum Job {
        DRY("degenerate_precursor", 4, 1, 200, 20_000, 0,
                List.of("singulo:compressed_block_2", "singulo:pressure_crystal"), 6, 1),
        SHELL("degenerate_matter_shell", 4, 1, 900, 50_000, 1200,
                List.of("singulo:compressed_block_3", "singulo:degenerate_precursor", "singulo:compressed_metal_block_2"), 4, 4, 1),
        STRANGE("degenerate_matter_shell_from_strange_matter", 4, 1, 800, 50_000, 600,
                List.of("singulo:strange_matter", "singulo:compressed_metal_block_2", "singulo:entangled_element"), 32, 1, 1),
        REACTOR("reactor_shell", 5, 24, 1200, 50_000, 0,
                List.of("singulo:degenerate_matter_shell", "singulo:nihonium_frame",
                        "singulo:superconducting_coil", "singulo:time_crystal_module"), 1, 1, 3, 1);

        final ResourceLocation id, output;
        final int stage, yieldCount, ticks, rate, coolant;
        final List<String> parts;
        final int[] counts;
        Job(String path, int stage, int yieldCount, int ticks, int rate, int coolant, List<String> parts, int... counts) {
            this.id = SinguloFabric.id("degenerate_compactor/" + path);
            this.output = SinguloFabric.id(coolant == 0 ? path : "degenerate_matter_shell");
            this.stage = stage;
            this.yieldCount = yieldCount;
            this.ticks = ticks;
            this.rate = rate;
            this.coolant = coolant;
            this.parts = parts;
            this.counts = counts;
        }

        boolean matches(ProcessingMachineRecipe r) {
            return r.station().equals("degenerate_compactor") && r.stage() == stage && r.time() == ticks
                    && r.energy() == rate && r.priority() == 0 && r.minSize() == 0 && r.shape().isEmpty()
                    && r.mass().isEmpty() && r.restore().isEmpty()
                    && (coolant == 0 ? r.fluidIngredients().isEmpty() : r.fluidIngredients().equals(
                            List.of(new ProcessingMachineRecipe.FluidInput("singulo:liquid_nitrogen", coolant))))
                    && r.fluidResults().isEmpty() && r.byproduct().isEmpty() && r.result().getCount() == yieldCount
                    && r.result().getComponentsPatch().isEmpty()
                    && output.equals(BuiltInRegistries.ITEM.getKey(r.result().getItem()))
                    && matchesParts(r, parts, counts, 0);
        }
    }
    private static final List<Job> JOBS = List.of(Job.values());
    private static BlockEntityType<DegenerateCompactor> type;
    private static Block levelTwo, levelThree, metalTwo;
    static final int UPGRADE = 5, BUFFER = 6;
    static Block lining;
    static double liningFactor(int count) { return 1 + 0.05 * Math.clamp(count, 0, 20); }

    static Block controller, frame, plate, ram, anvil, window, vent;

    private static Block part(String name) {
        return Accelerator.registerBlock(name, new Block(BlockBehaviour.Properties.of()
                .strength(3.5F, 6).requiresCorrectToolForDrops()));
    }

    static void registerPrecursor() {
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("degenerate_precursor"),
                new SinguloItem(new Item.Properties(), 4, false));
    }

    // Server fixture only. The client gauge does not need synthetic ingredients.
    static void registerShells() {
        levelThree = part("compressed_block_3");
        // A supplied RC1 ingredient in the server fixture, never a substitute forge recipe.
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("collapsar_ingot"),
                new SinguloItem(new Item.Properties(), 5, false));
        metalTwo = part("compressed_metal_block_2");
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("degenerate_matter_shell"),
                new SinguloItem(new Item.Properties(), 4, false));
        ProcessingMachineRecipe.acceptsCooledShell = r -> Job.SHELL.matches(r) || Job.STRANGE.matches(r);
    }

    static void register() {
        levelTwo = part("compressed_block_2");
        AcceleratorMenu.registerCompactor();
        frame = part(PREFIX + "frame");
        plate = part(PREFIX + "plate");
        lining = part("collapsar_lining");
        ram = part(PREFIX + "ram");
        anvil = part(PREFIX + "anvil");
        window = part(PREFIX + "window");
        vent = part(PREFIX + "vent");
        controller = Accelerator.registerBlock(PREFIX + "controller", new Controller());
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id(PREFIX + "controller"),
                FabricBlockEntityTypeBuilder.create(DegenerateCompactor::new, controller).build());
        EnergyStorage.SIDED.registerForBlockEntity((be, face) -> be.power, type);
        FluidStorage.SIDED.registerForBlockEntity((be, face) -> be.tank, type);
        ItemStorage.SIDED.registerForBlockEntity((be, face) -> face == null ? null : InventoryStorage.of(be.slots, face), type);
    }

    // Only these four dry RC1 recipes may cross the compressor's normal stage ceiling.
    static boolean compression(RecipeHolder<ProcessingMachineRecipe> holder) {
        var r = holder.value();
        boolean mixed = holder.id().equals(SinguloFabric.id("compressor/compressed_block_2_mixed"));
        boolean third = holder.id().equals(SinguloFabric.id("compressor/compressed_block_3"));
        boolean metal = holder.id().equals(SinguloFabric.id("compressor/compressed_metal_block_2"));
        if (!mixed && !third && !metal && !holder.id().equals(SinguloFabric.id("compressor/compressed_block_2"))) return false;
        var product = third ? levelThree : metal ? metalTwo : levelTwo;
        if (product == null || !r.station().equals("compressor") || r.stage() != 4
                || r.time() != (third ? 40 : 20) || r.energy() != (third ? 80 : 40)
                || r.priority() != (mixed ? 1 : 0) || r.minSize() != 0 || !r.shape().isEmpty()
                || r.mass().isPresent() || r.restore().isPresent() || !r.fluidIngredients().isEmpty()
                || !r.fluidResults().isEmpty() || !r.byproduct().isEmpty() || r.ingredients().size() != 1
                || !r.result().is(product.asItem()) || r.result().getCount() != 1
                || !r.result().getComponentsPatch().isEmpty()) return false;
        var part = r.ingredients().getFirst();
        if (part.count() != (mixed ? 8 : 9) || part.tier() != 0 || part.uses() != 0) return false;
        var base = Ingredient.of(third ? levelTwo.asItem() : metal ? SinguloFabric.COMPRESSED_METAL_BLOCK_1.asItem()
                : SinguloFabric.COMPRESSED_BLOCK_1.asItem());
        var expected = mixed ? DefaultCustomIngredients.components(base,
                patch -> patch.set(SinguloFabric.MIXED_SOURCE, true)) : base;
        var codec = Ingredient.CODEC_NONEMPTY;
        var actual = codec.encodeStart(JsonOps.INSTANCE, part.ingredient()).result();
        return actual.isPresent() && actual.equals(codec.encodeStart(JsonOps.INSTANCE, expected).result());
    }

    static boolean matchesParts(ProcessingMachineRecipe r, List<String> parts, int[] counts, int uses) {
        if (r.ingredients().size() != parts.size()) return false;
        // Compare the declared item/tag itself. Tags may still be pending during datapack reload.
        for (int i = 0; i < parts.size(); i++) {
            var part = r.ingredients().get(i);
            int tier = switch (parts.get(i)) {
                case "singulo:bose_condensate_catalyst" -> 3;
                case "singulo:time_crystal_catalyst" -> 4;
                default -> 0;
            };
            if (part.uses() != (tier == 0 ? 0 : uses) || part.tier() != tier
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

    private record Board(String output, int count, int time, int energy, int uses,
                         List<String> shape, List<String> parts) {
        boolean matches(ProcessingMachineRecipe r) {
            if (!r.result().is(BuiltInRegistries.ITEM.get(SinguloFabric.id(PREFIX + output)))
                    || r.result().getCount() != count || r.time() != time || r.energy() != energy
                    || !r.shape().equals(shape)) return false;
            // Board letters index the original list, including the catalyst (which has no cell).
            var counts = new int[parts.size()];
            for (var row : shape) for (char c : row.toCharArray()) if (c != ' ') counts[c - 'A']++;
            counts[parts.indexOf(CATALYST)] = 1;
            return matchesParts(r, parts, counts, uses);
        }
    }

    private static final List<Board> BOARDS = List.of(
            new Board("controller", 1, 160, 20000, 36000,
                    List.of("     ", " CBC ", " DAD ", " CEC ", "  F  "),
                    List.of("singulo:nihonium_frame", "singulo:quantum_computing_module", "singulo:superconducting_coil", "singulo:optical_lattice_substrate", "singulo:topological_wire", "singulo:degenerate_compactor_frame", CATALYST)),
            new Board("frame", 4, 100, 100, 750,
                    List.of("     ", "  A  ", " ABA ", "  C  ", "     "),
                    List.of("c:plates/steel", "c:obsidians", "singulo:basic_frame", CATALYST)),
            new Board("frame", 8, 200, 100, 1500,
                    List.of("   A ", "  ABA", " A D ", "ABA  ", " D   "),
                    List.of("c:plates/steel", "c:obsidians", CATALYST, "singulo:basic_frame")),
            new Board("plate", 4, 100, 100, 750,
                    List.of("     ", "  B  ", " ADA ", "     ", "     "),
                    List.of("c:plates/steel", "c:obsidians", CATALYST, "singulo:degenerate_compactor_frame")),
            new Board("ram", 1, 100, 100, 750,
                    List.of("     ", "  C  ", " AEA ", " B B ", "     "),
                    List.of("minecraft:piston", "c:plates/steel", "singulo:superconducting_coil", CATALYST, "singulo:degenerate_compactor_frame")),
            new Board("anvil", 1, 100, 100, 750,
                    List.of("     ", " CAC ", " BEB ", "  A  ", "     "),
                    List.of("c:plates/steel", "c:obsidians", "singulo:pressure_crystal", CATALYST, "singulo:degenerate_compactor_frame")),
            new Board("window", 2, 100, 100, 750,
                    List.of("     ", "  A  ", " ACA ", "  B  ", "     "),
                    List.of("c:glass_blocks/colorless", "c:plates/steel", "singulo:degenerate_compactor_frame", CATALYST)),
            new Board("vent", 4, 100, 100, 750,
                    List.of("     ", "  B  ", " ADA ", "     ", "     "),
                    List.of("c:plates/steel", "c:ingots/copper", CATALYST, "singulo:degenerate_compactor_frame")));

    static boolean partOutput(ProcessingMachineRecipe r) {
        var key = BuiltInRegistries.ITEM.getKey(r.result().getItem());
        return key.getNamespace().equals(Job.DRY.id.getNamespace())
                && (key.getPath().startsWith(PREFIX) || key.getPath().equals("collapsar_lining"));
    }

    static boolean matchesBoard(ProcessingMachineRecipe r) {
        if (r.result().is(lining.asItem())) {
            return r.stage() == 5 && r.time() == 160 && r.energy() == 100 && r.result().getCount() == 4
                    && r.shape().equals(List.of("     ", " ABA ", " BCB ", " ADA ", "     "))
                    && matchesParts(r, List.of("singulo:nihonium_plate", "c:plates/steel",
                            "singulo:collapsar_ingot", "singulo:nihonium_frame"), new int[]{4, 3, 1, 1}, 0);
        }
        return r.stage() == 4 && BOARDS.stream().anyMatch(b -> b.matches(r));
    }

    private static final class Controller extends Block implements EntityBlock {
        Controller() {
            super(Properties.of().strength(3.5F, 6).requiresCorrectToolForDrops());
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(BlockStateProperties.LIT);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                             Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof DegenerateCompactor be)
                server.openMenu(be);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new DegenerateCompactor(p, s); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return !l.isClientSide && t == type ? (world, p, state, be) -> ((DegenerateCompactor) be).tick() : null;
        }
        @Override protected void onRemove(BlockState s, Level world, BlockPos p, BlockState next, boolean moving) {
            if (!world.isClientSide && !next.is(this) && world.getBlockEntity(p) instanceof DegenerateCompactor be) {
                be.updatePorts(null, List.of());
                Containers.dropContents(world, p, be.slots);
            }
            super.onRemove(s, world, p, next, moving);
        }
    }

    private final Power power = new Power();
    final Slots slots = new Slots();
    private int stored, received, linings;
    private long paid;
    private int duration, workRate, shownDuration, usage;
    private long receiptTick = Long.MIN_VALUE, nextCheck;
    private final ProcessingMachineRecipe[] verified = new ProcessingMachineRecipe[JOBS.size()];
    private Job job = Job.DRY;
    private final Nitrogen tank = new Nitrogen();
    private boolean enabled = true, formed;
    private List<BlockPos> ports = List.of();
    private BlockPos shellCenter;
    private int status = ProcessingMachine.UNFORMED, lastPayment;
    private double estimatedSpeed;

    DegenerateCompactor(BlockPos pos, BlockState state) { super(type, pos, state); }

    @Override public Component getDisplayName() { return controller.getName(); }
    @Override public BlockPos getScreenOpeningData(ServerPlayer player) { return worldPosition; }
    @Override public AcceleratorMenu createMenu(int id, Inventory inventory, Player player) {
        return AcceleratorMenu.forCompactor(id, player, this);
    }

    private AcceleratorRates rates() {
        return AcceleratorRates.current(level == null ? null : level.getServer());
    }

    // Mk1 sets a minimum of 1M FE, below this controller's 4M base. It never stacks.
    private int capacity() {
        int minimum = slots.getItem(BUFFER).is(SinguloFabric.CAPACITY_UPGRADE_1) ? ProcessingStation.MK1_CAPACITY : 0;
        return (int) (Math.max(CAPACITY, minimum) * rates().buffer());
    }

    private long displayed() {
        return enabled && hasJob() ? AcceleratorRates.convert(paid, duration, workRate, shownDuration, usage) : paid;
    }

    private int displayRate() { return Math.max(1, enabled && hasJob() ? usage : workRate); }

    // Both RC1 controllers reserve one fluid pair, so their power fields start at word 20.
    int menuValue(int word) {
        return switch (word) {
            case 0 -> (int) (displayed() / displayRate());
            case 1 -> enabled && hasJob() ? shownDuration : paid > 0 ? duration : 0;
            case 2 -> stored;
            case 3 -> capacity();
            case 4 -> enabled && hasJob() ? usage : 0;
            case 5 -> enabled ? status : ProcessingMachine.OFF;
            case 9 -> formed ? 5 : 0;
            case 10 -> (enabled ? 1 : 0) | 2;
            case 15 -> linings;
            case 16 -> tank.getAmount() == 0 ? 0 : BuiltInRegistries.FLUID.getId(SinguloFabric.NITROGEN) + 1;
            case 17 -> (int) (tank.getAmount() / MB);
            case 20 -> enabled ? lastPayment : 0;
            case 21 -> Float.floatToRawIntBits(enabled ? (float) speed() : 0);
            case 22 -> Float.floatToRawIntBits((float) (displayed() % displayRate()) / displayRate());
            case 23 -> !enabled || estimatedSpeed <= 0 ? 0
                    : (int) Math.ceil((duration - (double) paid / Math.max(1, workRate)) / (20 * estimatedSpeed));
            default -> 0;
        };
    }

    private boolean hasJob() {
        return status == ProcessingMachine.RUNNING || status == ProcessingMachine.NO_POWER || status == ProcessingMachine.OUTPUT_FULL;
    }

    private double speed() {
        return usage > 0 ? (double) lastPayment / usage : status == ProcessingMachine.RUNNING ? 1 : 0;
    }
    long paid() { return paid; }
    boolean enabled() { return enabled; }
    boolean formed() { return formed; }
    void togglePower() { enabled = !enabled; setChanged(); }

    // Shapes.COMPACTOR: local origin is the front bottom corner, controller at (2,1,0).
    private static Block expected(int x, int y, int z) {
        int edges = (x == 0 || x == 4 ? 1 : 0) + (y == 0 || y == 4 ? 1 : 0) + (z == 0 || z == 4 ? 1 : 0);
        if (edges >= 2) return frame;
        if (edges == 0) return Blocks.AIR;
        if (y == 0 || y == 4) return x == 2 && z == 2 ? (y == 0 ? anvil : ram) : plate;
        if (y == 3) return vent;
        if (y == 2 && (x == 2 || z == 2)) return window;
        return y == 1 && x == 2 && z == 0 ? controller : plate;
    }

    @Override public EnergyStorage powerPort() { return power; }
    @Override public Storage<FluidVariant> fluidPort() { return tank; }
    @Override public Storage<ItemVariant> itemPort() { return InventoryStorage.of(slots, Direction.UP); }
    @Override public boolean hasPortOutput() { return !slots.getItem(4).isEmpty(); }

    @Override public boolean acceptsPort(BlockPos pos) {
        if (isRemoved() || !formed || !ports.contains(pos)) return false;
        int x = shellCenter.getX(), z = shellCenter.getZ();
        return level.hasChunksAt(x - 2, z - 2, x + 2, z + 2);
    }

    // Like RC1 PortLinks, rebuild only on shape checks. Never persist a port's owner
    // or touch a neighboring chunk on unload. Rebind replacements at unchanged positions.
    private void updatePorts(Direction back, List<BlockPos> found) {
        formed = back != null;
        if (!formed) linings = 0;
        shellCenter = formed ? worldPosition.relative(back, 2) : null;
        var previous = ports;
        ports = List.copyOf(found);
        for (var pos : previous) {
            if (!ports.contains(pos) && level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof AcceleratorPort port)
                port.unlink(worldPosition);
        }
        for (var pos : ports) {
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof AcceleratorPort port)
                port.link(worldPosition);
        }
    }

    private void checkShell() {
        var found = new ArrayList<BlockPos>();
        for (var back : Direction.Plane.HORIZONTAL) {
            if (matches(back, found)) {
                updatePorts(back, found);
                return;
            }
            found.clear();
        }
        updatePorts(null, List.of());
    }

    private boolean matches(Direction back, List<BlockPos> found) {
        int panels = 0;
        for (int y = 0; y < 5; y++) for (int z = 0; z < 5; z++) for (int x = 0; x < 5; x++) {
            var pos = worldPosition.relative(back.getClockWise(), x - 2).above(y - 1).relative(back, z);
            if (!level.hasChunkAt(pos)) return false;
            var actual = level.getBlockState(pos);
            var wanted = expected(x, y, z);
            if (wanted == plate && actual.is(AcceleratorPort.block)) found.add(pos.immutable());
            else if (wanted == plate && actual.is(lining)) panels++;
            else if (wanted == Blocks.AIR ? !actual.isAir() : !actual.is(wanted)) return false;
        }
        linings = panels;
        return true;
    }

    private int run() {
        if (!enabled) return ProcessingMachine.OFF;
        if (level.getGameTime() >= nextCheck) {
            nextCheck = level.getGameTime() + 40;
            checkShell();
        }
        if (!formed) { paid = 0; return ProcessingMachine.UNFORMED; }
        var input = new ProcessingMachineRecipe.Input(List.of(slots.getItem(0), slots.getItem(1),
                slots.getItem(2), slots.getItem(3)), 0, tank.getAmount(), 0, 0, 0, 0);
        for (var candidate : JOBS) {
            if (tank.getAmount() < MB * candidate.coolant) continue;
            var holder = level.getRecipeManager().byKey(candidate.id).orElse(null);
            if (holder == null || !(holder.value() instanceof ProcessingMachineRecipe r)) continue;
            if (verified[candidate.ordinal()] != r) {
                if (!candidate.matches(r)) continue;
                verified[candidate.ordinal()] = r;
            }
            var plan = r.plan(input);
            if (plan == null) continue;
            if (job != candidate) {
                paid = 0;
                estimatedSpeed = 0;
                job = candidate;
            }
            return process(r, plan);
        }
        paid = 0;
        return ProcessingMachine.IDLE;
    }

    private int process(ProcessingMachineRecipe r, ProcessingMachineRecipe.Plan plan) {
        var chip = slots.getItem(UPGRADE);
        var settings = rates();
        shownDuration = settings.duration(job.ticks, liningFactor(linings), chip);
        // RC1's fixedEnergyPerCraft is false for this controller, including lined shells.
        usage = settings.usage(job.rate, chip);
        var out = slots.getItem(4);
        if (!out.isEmpty() && (!ItemStack.isSameItemSameComponents(out, r.result())
                || r.result().getCount() > out.getMaxStackSize() - out.getCount())) return ProcessingMachine.OUTPUT_FULL;
        if (usage > capacity() || usage > 0 && stored == 0) return ProcessingMachine.NO_POWER;
        if (duration != shownDuration) estimatedSpeed = 0;
        paid = AcceleratorRates.convert(paid, duration, workRate, shownDuration, usage);
        duration = shownDuration;
        workRate = usage;
        long total = (long) duration * Math.max(1, usage);
        if (usage == 0) paid++;
        else {
            lastPayment = (int) Math.min(Math.min(stored, usage), total - paid);
            stored -= lastPayment;
            paid += lastPayment;
        }
        if (paid == total) {
            for (int i = 0; i < 4; i++) if (plan.consumed()[i] > 0) slots.removeItem(i, plan.consumed()[i]);
            if (job.coolant > 0) tank.restore(tank.getAmount() - job.coolant * MB);
            if (out.isEmpty()) slots.setItem(4, r.result().copy());
            else out.grow(r.result().getCount());
            paid = 0;
        }
        return ProcessingMachine.RUNNING;
    }

    // All faces share one recipe-filtered inlet. No output tank or separate inventory on the proxy.
    private final class Nitrogen extends SingleFluidStorage {
        @Override protected long getCapacity(FluidVariant v) { return TANK_MB * MB; }
        @Override protected boolean canInsert(FluidVariant v) {
            return !isRemoved() && v.equals(FluidVariant.of(SinguloFabric.NITROGEN));
        }
        @Override protected boolean canExtract(FluidVariant v) { return false; }
        @Override public boolean supportsExtraction() { return false; }
        @Override protected void onFinalCommit() { setChanged(); }
        void restore(long n) {
            amount = Math.clamp(n, 0L, TANK_MB * MB);
            variant = amount == 0 ? FluidVariant.blank() : FluidVariant.of(SinguloFabric.NITROGEN);
        }
    }

    private void tick() {
        long before = paid;
        lastPayment = 0;
        status = run();
        boolean active = status == ProcessingMachine.RUNNING;
        double speed = speed();
        estimatedSpeed = !active ? 0 : estimatedSpeed == 0 ? speed : estimatedSpeed + .1 * (speed - estimatedSpeed);
        if (active || before != paid) setChanged();
        var state = getBlockState();
        if (state.getValue(BlockStateProperties.LIT) != active)
            level.setBlock(worldPosition, state.setValue(BlockStateProperties.LIT, active), Block.UPDATE_ALL);
    }

    final class Slots extends SimpleContainer implements WorldlyContainer {
        Slots() { super(BUFFER + 1); } // Upgrade positions 5 and 6 are manual only.
        @Override public void setChanged() { super.setChanged(); DegenerateCompactor.this.setChanged(); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0, 1, 2, 3, 4}; }
        @Override public boolean canPlaceItem(int i, ItemStack s) { return !isRemoved() && i >= 0 && i < 4; }
        @Override public boolean canPlaceItemThroughFace(int i, ItemStack s, Direction side) { return canPlaceItem(i, s); }
        @Override public boolean canTakeItemThroughFace(int i, ItemStack s, Direction side) { return !isRemoved() && i == 4; }
    }

    private record Receipt(int energy, int used, long tick) {}
    private final class Power extends SnapshotParticipant<Receipt> implements EnergyStorage {
        @Override public long insert(long max, TransactionContext tx) {
            if (isRemoved() || level == null) return 0;
            long now = level.getGameTime();
            int used = now == receiptTick ? received : 0;
            long accepted = Math.min(max, Math.min(capacity() - stored, (int) (RECEIVE * rates().buffer()) - used));
            if (accepted <= 0) return 0;
            updateSnapshots(tx);
            receiptTick = now;
            stored += (int) accepted;
            received = used + (int) accepted;
            return accepted;
        }
        @Override public long extract(long max, TransactionContext tx) { return 0; }
        @Override public boolean supportsExtraction() { return false; }
        @Override public long getAmount() { return stored; }
        @Override public long getCapacity() { return capacity(); }
        @Override protected Receipt createSnapshot() { return new Receipt(stored, received, receiptTick); }
        @Override protected void readSnapshot(Receipt s) {
            stored = s.energy();
            received = s.used();
            receiptTick = s.tick();
        }
        @Override protected void onFinalCommit() { setChanged(); }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        var stacks = NonNullList.withSize(7, ItemStack.EMPTY);
        for (int i = 0; i < 7; i++) stacks.set(i, slots.getItem(i));
        var items = ContainerHelper.saveAllItems(new CompoundTag(), stacks, registries);
        items.putInt("Size", 7);
        tag.put("items", items);
        tag.putBoolean("enabled", enabled);
        tag.putInt("energy", stored);
        tag.putLong("receipt_tick", receiptTick);
        tag.putInt("received", received);
        tag.putLong("nitrogen_droplets", tank.getAmount());
        int units = Math.max(1, workRate);
        tag.putInt("progress", (int) (paid / units));
        if (paid > 0) {
            tag.putDouble("work_fraction", (double) (paid % units) / units);
            tag.putInt("work_duration", duration);
            tag.putInt("work_rate", workRate);
            tag.putString("work_recipe", job.id.toString());
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var stacks = NonNullList.withSize(7, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("items"), stacks, registries);
        for (int i = 0; i < 7; i++) slots.setItem(i, stacks.get(i));
        enabled = !tag.contains("enabled") || tag.getBoolean("enabled");
        stored = Math.max(0, tag.getInt("energy"));
        receiptTick = tag.contains("receipt_tick") ? tag.getLong("receipt_tick") : Long.MIN_VALUE;
        received = Math.max(0, tag.getInt("received"));
        formed = false;
        linings = shownDuration = usage = 0;
        shellCenter = null;
        ports = List.of();
        status = ProcessingMachine.UNFORMED;
        lastPayment = 0;
        estimatedSpeed = 0;
        nextCheck = 0;
        tank.restore(tag.getLong("nitrogen_droplets"));
        // Older isolated saves contain only the dry 200-tick job.
        String id = tag.contains("work_recipe") ? tag.getString("work_recipe") : Job.DRY.id.toString();
        job = JOBS.stream().filter(j -> j.id.toString().equals(id)).findFirst().orElse(Job.DRY);
        int progress = tag.getInt("progress");
        double fraction = tag.getDouble("work_fraction");
        duration = tag.getInt("work_duration");
        workRate = tag.contains("work_rate") ? tag.getInt("work_rate") : job.rate;
        int units = Math.max(1, workRate);
        boolean legacy = !tag.contains("work_recipe") || !tag.contains("work_rate");
        paid = job.id.toString().equals(id) && (!legacy || duration == job.ticks && workRate == job.rate)
                && duration > 0 && workRate >= 0 && progress >= 0 && progress < duration && fraction >= 0 && fraction < 1
                ? (long) progress * units + Math.min(units - 1, (int) (fraction * units + 1.0e-6)) : 0;
    }
}
