package io.github.genichimaruo.singulo.fabric;

import static io.github.genichimaruo.singulo.fabric.BlueprintBoardGameTests.item;

import io.github.genichimaruo.singulo.item.UsesData;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Items;

/** Actual controller inputs for the existing pressure-chain GameTest. The core and fragment are supplied. */
final class CompactorElectronics {
    private static final long MB = FluidConstants.BUCKET / 1000;
    private final GameTestHelper h;
    private final Consumer<ItemStack> stock, recovery;
    private final boolean culture;
    private final BlockPos coolerSite;
    private final int wires, pairs, lenses;
    private final ProcessingMachine tower, archive, synth;
    private ProcessingMachine laser, board;
    private int towerTicks, towerRate, archiveTicks, pairTicks, opticsTicks, total;
    private ItemStack cartridges, elements, fourth, spareCoils, core;
    private int coolerBudget;

    static void start(GameTestHelper h, CompactorAssembly parts) {
        new CompactorElectronics(h, parts::add, stack -> parts.recoveryCoils = stack, null).run();
    }

    static SimpleContainer forCulture(GameTestHelper h, BlockPos coolerSite) {
        var bag = new SimpleContainer(4);
        Consumer<ItemStack> store = stack -> h.assertTrue(!stack.isEmpty() && bag.addItem(stack).isEmpty(),
                "Unexpected electronics stock");
        new CompactorElectronics(h, store, store, coolerSite).run();
        return bag;
    }

    private CompactorElectronics(GameTestHelper h, Consumer<ItemStack> stock, Consumer<ItemStack> recovery, BlockPos coolerSite) {
        this.h = h;
        this.stock = stock;
        this.recovery = recovery;
        culture = coolerSite != null;
        this.coolerSite = culture ? coolerSite : h.absolutePos(new BlockPos(20, 2, 29));
        wires = culture ? 2 : 1;
        pairs = wires * 3;
        lenses = culture ? 3 : 1;
        archiveTicks = pairs * 200;
        tower = BlueprintBoardGameTests.sevenLevelTower(h, h.absolutePos(new BlockPos(culture ? 8 : 24, 2, 31)));
        archive = place("archive_terminal", 21);
        synth = place("entanglement_synthesizer", 23);
        board = place("precision_assembler", 27);
        var fragment = item("quantum_data_fragment");
        fragment.set(SinguloFabric.USES, new UsesData(16 - pairs, 16, 0));
        archive.inventory().setItem(0, fragment);
        archive.inventory().setItem(1, item("blank_data_card").copyWithCount(pairs));
        var steel = item("steel_plate");
        var air = ItemStack.EMPTY;
        cartridges = BlueprintBoardGameTests.craft(h, "empty_coolant_cartridge", 4,
                air, steel, air, steel, new ItemStack(Items.GLASS), steel, air, steel, air);
        towerJob(3 * 14, 1786);
    }

    private ProcessingMachine place(String name, int z) {
        var at = new BlockPos(20, 2, z);
        h.setBlock(at, BuiltInRegistries.BLOCK.get(SinguloFabric.id(name)));
        return h.getBlockEntity(at);
    }

    private boolean pay(ProcessingMachine machine, int amount) {
        if (machine.energy().getAmount() != 0) return false;
        AcceleratorGameTests.supply(h, machine.getBlockPos(), amount);
        total += amount;
        return true;
    }

    private void towerJob(int ticks, int rate) {
        h.assertTrue(towerTicks == 0 && tower.energy().getAmount() == 0, "Unpaid tower work");
        towerTicks = ticks;
        towerRate = rate;
    }

    private void tick() {
        if (towerTicks > 0 && tower.towerHeight() == 7 && pay(tower, towerRate)) towerTicks--;
        if (archiveTicks > 0 && pay(archive, 40)) archiveTicks--;
        if (pairTicks > 0 && pay(synth, 4000)) pairTicks--;
        if (coolerBudget > 0) {
            int next = Math.min(2_000, coolerBudget);
            if (pay(board, next)) coolerBudget -= next;
        }
        if (opticsTicks > 0 && pay(laser, 4000)) opticsTicks--;
    }

    private static boolean has(ProcessingMachine machine, String id, int count) {
        return EntanglementSynthesizer.matches(machine.inventory().getItem(machine.outputSlot()), id, count);
    }

    private static ItemStack pull(ProcessingMachine machine) {
        return machine.inventory().removeItem(machine.outputSlot(), 64);
    }

    private void run() {
        h.onEachTick(this::tick);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(tower.nitrogenAmount() == 300 * MB,
                "Three nitrogen batches missing")).thenExecute(() -> {
            var cells = tower.inventory();
            cells.setItem(0, new ItemStack(Items.COPPER_INGOT, 24));
            cells.setItem(1, new ItemStack(Items.REDSTONE, 12));
            cells.setItem(2, item("steel_plate").copyWithCount(6));
            cells.setItem(3, item("ceramic_substrate").copyWithCount(6));
            var unit = new ItemStack(SinguloFabric.CONTROL_UNIT);
            unit.set(SinguloFabric.USES, new UsesData(13, 16, 0));
            cells.setItem(4, unit);
            towerJob(3 * 429, 300);
        }).thenWaitUntil(() -> h.assertTrue(has(tower, "superconducting_coil", 12), "Missing live coils"))
                .thenExecute(() -> {
            var coils = pull(tower);
            var spent = tower.inventory().removeItem(4, 1);
            h.assertTrue(spent.is(SinguloFabric.DEGRADED_CONTROL_UNIT) && tower.inventory().isEmpty()
                    && tower.nitrogenAmount() == 180 * MB, "Coil material, nitrogen or control-unit cost");
            stock.accept(coils.split(5));
            recovery.accept(coils.split(2));
            tower.inventory().setItem(0, coils.split(wires));
            spareCoils = coils;
            towerJob(wires * 143, 200);
        }).thenWaitUntil(() -> h.assertTrue(has(tower, "superconducting_wire", wires * 3), "Missing wire"))
                .thenExecute(() -> {
            synth.inventory().setItem(3, pull(tower));
            h.assertTrue(tower.inventory().isEmpty() && tower.nitrogenAmount() == 180 * MB, "Wire cost");
            tower.inventory().setItem(0, cartridges.split(1));
            towerJob(14, 20);
        }).thenWaitUntil(() -> h.assertTrue(has(tower, "coolant_cartridge", 1)
                && has(archive, "data_card_quantum_fragment", pairs), "No coolant or encoded cards"))
                .thenExecute(this::synthesize)
                .thenExecute(() -> {
                    CosmicMuonGameTests.loadCoolerBoard(h, board, item("sentinel_core"), item("muon_catalyst"),
                            spareCoils.split(1));
                    core = board.inventory().removeItem(5, 1);
                    h.assertTrue(board.capacity() == 100_000 && pay(board, 2_000), "Unmodified assembler intake");
                }).thenIdle(4).thenExecute(() -> {
                    h.assertTrue(board.progress() == 0 && board.energy().getAmount() == 2_000
                            && board.inventory().getItem(board.outputSlot()).isEmpty()
                            && EntanglementSynthesizer.matches(core, "sentinel_core", 1), "Worked without core");
                    board.inventory().setItem(5, core);
                    coolerBudget = 477_999;
                }).thenWaitUntil(() -> h.assertTrue(board.progress() == 120, "Cooler never reached half payment"))
                .thenExecute(() -> checkCoolerSave(120, 239_999))
                .thenWaitUntil(() -> h.assertTrue(board.progress() == 239 && board.state() == ProcessingMachine.NO_POWER,
                        "Missing last FE did not stall assembly"))
                .thenExecute(() -> checkCoolerSave(239, 1_999))
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(coolerBudget == 0 && board.energy().getAmount() == 1_999 && board.progress() == 239
                            && board.inventory().getItem(board.outputSlot()).isEmpty(), "Last FE lost across reload");
                    AcceleratorGameTests.supply(h, board.getBlockPos(), 1);
                    total++;
                }).thenWaitUntil(() -> h.assertTrue(has(board, "laser_cooler", 1), "No paid Laser Cooler"))
                .thenExecute(this::installCooler)
                .thenWaitUntil(() -> h.assertTrue(has(synth, "entangled_element", pairs * 2), "Missing element pairs"))
                .thenExecute(this::arrange)
                .thenIdle(4).thenExecute(() -> {
            h.assertTrue(board.progress() == 0 && board.energy().getAmount() == 20_000
                    && board.inventory().countItem(elements.getItem()) == 3 && board.inventory().getItem(board.outputSlot()).isEmpty()
                    && laser.progress() == 0 && laser.energy().getAmount() == 4000
                    && laser.inventory().getItem(laser.outputSlot()).isEmpty(), "Incomplete electronics consumed power");
            board.inventory().setItem(4, fourth);
            laser.inventory().setItem(2, elements.split(lenses));
            opticsTicks = lenses * 400 - 1;
        }).thenWaitUntil(() -> h.assertTrue(board.progress() == 100, "Module not half paid")).thenExecute(() -> {
            board = AcceleratorGameTests.reloadProcessor(h, board.getBlockPos());
            h.assertTrue(board.progress() == 100 && board.energy().getAmount() == 10_000
                    && board.inventory().countItem(elements.getItem()) == 4
                    && board.inventory().getItem(5).is(item("coolant_cartridge").getItem()), "Lost module work");
        }).thenWaitUntil(() -> h.assertTrue(laser.progress() == 200, "Optics not half paid")).thenExecute(() -> {
            laser = AcceleratorGameTests.reloadProcessor(h, laser.getBlockPos());
            h.assertTrue(laser.progress() == 200 && opticsTicks * 4000L + laser.energy().getAmount() == lenses * 1_600_000 - 800_000
                    && laser.inventory().getItem(2).is(elements.getItem()), "Lost substrate work");
        }).thenWaitUntil(() -> h.assertTrue(has(board, "quantum_computing_module", 1)
                && has(laser, "optical_lattice_substrate", lenses * 2), "Missing controller electronics"))
                .thenExecute(this::deliver);
    }

    private void checkCoolerSave(int progress, int outstanding) {
        board = AcceleratorGameTests.reloadProcessor(h, board.getBlockPos());
        var access = h.getLevel().registryAccess();
        var saved = board.saveWithoutMetadata(access);
        var loaded = ItemStack.parse(access, saved.getCompound("magazine").getCompound("loaded")).orElseThrow();
        var muon = (PortCatalystItem) item("muon_catalyst").getItem();
        h.assertTrue(board.progress() == progress && saved.getInt("paid_duration") == 240
                && saved.getLong("paid_usage") == 2_000 && board.energy().getAmount() + coolerBudget == outstanding
                && EntanglementSynthesizer.matches(board.inventory().getItem(5), "sentinel_core", 1)
                && EntanglementSynthesizer.matches(board.inventory().getItem(15), "superconducting_coil", 1)
                && loaded.is(muon) && muon.data(loaded).remaining() == 24_000
                && board.inventory().getItem(ProcessingStation.PRECISION_ASSEMBLER.spentSlot()).isEmpty()
                && board.inventory().getItem(board.outputSlot()).isEmpty(), "Cooler save changed inputs or paid terms");
    }

    private void installCooler() {
        var level = h.getLevel();
        var made = pull(board);
        var spent = board.inventory().removeItem(ProcessingStation.PRECISION_ASSEMBLER.spentSlot(), 64);
        var muon = (PortCatalystItem) item("muon_catalyst").getItem();
        board = AcceleratorGameTests.reloadProcessor(h, board.getBlockPos());
        h.assertTrue(spent.is(muon.spent) && spent.getCount() == 1 && board.inventory().isEmpty()
                && board.progress() == 0 && board.energy().getAmount() == 0
                && !board.saveWithoutMetadata(level.registryAccess()).getCompound("magazine").contains("loaded")
                && EntanglementSynthesizer.matches(spareCoils, "superconducting_coil", 4 - wires), "Cooler settlement or replay");
        var pos = coolerSite;
        var builder = h.makeMockPlayer(GameType.SURVIVAL);
        if (culture) builder.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        builder.setItemInHand(InteractionHand.MAIN_HAND, made);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        h.assertTrue(level.getBlockState(pos).isAir() && made.getItem() instanceof BlockItem block
                && block.place(new BlockPlaceContext(builder, InteractionHand.MAIN_HAND, made, hit)).consumesAction()
                && made.isEmpty() && level.getBlockEntity(pos).getType() == LaserCooler.TYPE, "Cooler placement");
        laser = (ProcessingMachine) level.getBlockEntity(pos);
        var loot = new SimpleContainer(1);
        for (int i = 0; i < lenses; ++i) {
            var sand = h.absolutePos(new BlockPos(13 - 4 * i, 2, 27));
            h.assertTrue(loot.addItem(BlueprintBoardGameTests.strikeSand(h, sand)).isEmpty(), "Lightning loot overflow");
        }
        laser.inventory().setItem(0, loot.removeItem(0, lenses));
        laser.inventory().setItem(1, new ItemStack(Items.QUARTZ, lenses));
        System.out.println("SINGULO_COMPACTOR_COOLER_OK suppliedCore=1 missing=blocked saved=120+239 lastFE=1"
                + " ticks=240 FE=480000 muon=24000 spent=1 placed=1 repeat=0");
    }

    private void synthesize() {
        h.assertTrue(archiveTicks == 0 && archive.energy().getAmount() == 0
                && archive.inventory().getItem(0).get(SinguloFabric.USES).remaining() == 0
                && archive.inventory().getItem(1).isEmpty() && towerTicks == 0 && tower.energy().getAmount() == 0
                && cartridges.getCount() == 3 && tower.nitrogenAmount() == 80 * MB, "Card or cartridge accounting");
        var cells = synth.inventory();
        cells.setItem(0, new ItemStack(Items.QUARTZ, pairs * 2));
        cells.setItem(1, new ItemStack(Items.AMETHYST_SHARD, pairs * 2));
        cells.setItem(2, new ItemStack(Items.DIAMOND, pairs));
        cells.setItem(4, pull(archive));
        var inlet = FluidStorage.SIDED.find(h.getLevel(), synth.getBlockPos(), Direction.DOWN);
        var source = FluidStorage.SIDED.find(h.getLevel(), tower.getBlockPos(), Direction.DOWN);
        var nitrogen = FluidVariant.of(SinguloFabric.NITROGEN);
        h.assertTrue(StorageUtil.move(source, inlet, nitrogen::equals, pairs * 10 * MB, null) == pairs * 10 * MB, "Nitrogen transfer");
        pairTicks = pairs * 600;
    }

    private void arrange() {
        elements = pull(synth);
        h.assertTrue(pairTicks == 0 && synth.energy().getAmount() == 0 && synth.inventory().isEmpty()
                && synth.nitrogenAmount() == 0 && tower.nitrogenAmount() == (80 - pairs * 10) * MB, "Unsettled element batches");
        var module = BlueprintBoardGameTests.recipe(h, "quantum_computing_module");
        h.assertTrue(module.stage() == 3 && module.time() == 200 && module.energy() == 100
                && module.shape().equals(List.of("     ", " ACA ", "  B  ", " A A ", "     ")), "RC1 module board");
        BlueprintBoardGameTests.arrange(board, module, ch -> switch (ch) {
            case 'A' -> elements.split(1);
            case 'B' -> item("basic_circuit");
            case 'C' -> pull(tower);
            default -> throw new IllegalArgumentException();
        });
        fourth = board.inventory().removeItem(4, 1);
        h.assertTrue(pay(board, 20_000) && pay(laser, 4000), "Initial electronics power");
    }

    private void deliver() {
        h.assertTrue(total == (culture ? 20_266_592 : 9_813_992) && opticsTicks == 0 && laser.energy().getAmount() == 0
                && board.energy().getAmount() == 0 && laser.nitrogenAmount() == 0 && laser.heliumAmount() == 0
                && EntanglementSynthesizer.matches(elements, "entangled_element", culture ? 5 : 1), "Power, fluid or surplus mismatch");
        var module = pull(board);
        var optics = pull(laser);
        board = AcceleratorGameTests.reloadProcessor(h, board.getBlockPos());
        laser = AcceleratorGameTests.reloadProcessor(h, laser.getBlockPos());
        h.assertTrue(board.inventory().isEmpty() && laser.inventory().isEmpty() && tower.inventory().isEmpty()
                && board.progress() == 0 && laser.progress() == 0 && pull(board).isEmpty() && pull(laser).isEmpty(),
                "Controller inputs duplicated after withdrawal");
        stock.accept(module);
        stock.accept(optics);
        if (culture) {
            stock.accept(spareCoils);
            stock.accept(elements);
            System.out.println("SINGULO_CULTURE_ELECTRONICS_OK cards=6 coils=12 wires=6 leftMB=20 pairs=6"
                    + " module=1 optics=6 elements=5 stockCoils=9 FE=" + total);
            return;
        }
        System.out.println("SINGULO_COMPACTOR_ELECTRONICS_OK cards=3 coils=12 spare=3 wires=3 nitrogen=300 leftMB=50 pairs=3"
                + " surplus=1 module=1 optics=2 FE=9813992 missing=blocked saved=100+200 repeat=0");
    }
}
