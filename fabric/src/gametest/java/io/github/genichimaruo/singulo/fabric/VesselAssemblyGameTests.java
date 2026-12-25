package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntFunction;

public final class VesselAssemblyGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize() { VesselAssembly.registerIsolated(); }

    private static ItemStack item(String id,int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)), count);
    }

    static ProcessingMachineRecipe recipe(GameTestHelper h,String key) {
        return h.getLevel().getRecipeManager().getAllRecipesFor(SinguloFabric.MACHINE_RECIPE).stream()
                .filter(r->r.id().equals(SinguloFabric.id(key))).findFirst().orElseThrow().value();
    }

    static void arrange(ProcessingMachine machine,ProcessingMachineRecipe recipe,IntFunction<ItemStack> supply) {
        for(int i=0;i<21;i++){
            int square=ProcessingStation.assemblySquare(i);
            char cell=recipe.shape().get(square/5).charAt(square%5);
            if(cell!=' ') machine.inventory().setItem(i,supply.apply(cell));
        }
    }

    private static ProcessingMachine formTower(GameTestHelper h, BlockPos at) {
        var level = h.getLevel();
        CoolingTower.blueprint(at, Direction.EAST, 7).forEach(level::setBlockAndUpdate);
        return (ProcessingMachine) level.getBlockEntity(at);
    }

    // The machines, items and recipes for the empty vessel are ordinary registrations.
    // The test supplies the ingredients, structure and FE. Filling the vessel is still isolated.
    @GameTest(template = "singulo:cold_chain", timeoutTicks = 640)
    public void topologicalWireFromCablesResumesPaidTowerWork(GameTestHelper h) {
        var level = h.getLevel();
        var at = h.absolutePos(new BlockPos(4, 2, 5));
        var tower = formTower(h, at);
        var recipe = recipe(h, "cryogenic_cooling_tower/topological_wire_from_superconducting_cable");
        h.assertTrue(recipe.stage() == 4 && recipe.time() == 400 && recipe.energy() == 4_000,
                "Original cable conversion cost changed");

        // A full nitrogen tank prevents the tower from spending FE on its idle recipe.
        var initial = tower.saveWithoutMetadata(level.registryAccess());
        initial.putLong("nitrogen_droplets", 8 * FluidConstants.BUCKET);
        tower.loadWithComponents(initial, level.registryAccess());
        tower.inventory().setItem(0, item("entangled_element", 1));
        tower.inventory().setItem(1, item("superconducting_cable", 15));
        var current = new AtomicReference<>(tower);
        long[] paid = {0};
        h.onEachTick(() -> {
            var machine = current.get();
            if (machine.towerHeight() != 7 || machine.energy().getAmount() >= 4_000
                    || !machine.inventory().getItem(machine.outputSlot()).isEmpty()) return;
            try (var tx = Transaction.openOuter()) {
                long accepted = machine.energy().insert(2_000, tx);
                h.assertTrue(accepted == 2_000, "Tower did not accept its original input rate");
                tx.commit();
                paid[0] += accepted;
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(paid[0] == 4_000, "Tower did not charge"))
        .thenIdle(4).thenExecute(() -> {
            h.assertTrue(tower.progress() == 0 && tower.energy().getAmount() == 4_000
                    && tower.inventory().getItem(1).getCount() == 15, "Fifteen cables must not start a batch");
            tower.inventory().setItem(1, item("superconducting_cable", 16));
            tower.inventory().setItem(tower.outputSlot(), item("topological_wire", 57));
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(tower.state() == ProcessingMachine.OUTPUT_FULL && tower.progress() == 0
                    && tower.energy().getAmount() == 4_000 && tower.inventory().getItem(1).getCount() == 16
                    && tower.inventory().getItem(0).getCount() == 1, "Seven free spaces cannot accept eight wires");
            tower.inventory().removeItem(tower.outputSlot(), 57);
        }).thenWaitUntil(() -> h.assertTrue(tower.progress() >= 100, "Cable batch never started"))
        .thenExecute(() -> {
            var saved = tower.saveWithoutMetadata(level.registryAccess());
            int ticks = tower.progress();
            level.removeBlockEntity(at);
            var controller = (ProcessingMachineBlock) SinguloFabric.COOLING_TOWER_CONTROLLER;
            var restored = (ProcessingMachine) controller.newBlockEntity(at, level.getBlockState(at));
            level.setBlockEntity(restored);
            restored.loadWithComponents(saved, level.registryAccess());
            current.set(restored);
            h.assertTrue(restored.progress() == ticks && restored.energy().getAmount() == paid[0] - 4_000L * ticks
                    && restored.inventory().getItem(1).getCount() == 16, "Saved work or cable count changed");
        }).thenWaitUntil(() -> h.assertTrue(EntanglementSynthesizer.matches(
                current.get().inventory().getItem(current.get().outputSlot()), "topological_wire", 8),
                "Cable batch did not finish after reload")).thenExecute(() -> {
            var restored = current.get();
            h.assertTrue(paid[0] == 286L * 4_000 && restored.energy().getAmount() == 0
                    && restored.inventory().getItem(0).isEmpty() && restored.inventory().getItem(1).isEmpty(),
                    "A height-seven tower must consume exactly one element, sixteen cables and 286 paid ticks");
        }).thenSucceed();
    }

    @GameTest(template="singulo:cold_chain", timeoutTicks=1090)
    public void vacantVesselAssemblesFromActualTopologicalWire(GameTestHelper h) {
        var level=h.getLevel();
        var at=h.absolutePos(new BlockPos(4,2,5));
        var tower=formTower(h, at);
        var pos=new BlockPos(2,2,1);
        h.setBlock(pos,SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine assembler=h.getBlockEntity(pos);
        var wire=recipe(h,"cryogenic_cooling_tower/topological_wire");
        var ring=recipe(h,"precision_assembler/confinement_ring");
        var vessel=recipe(h,"precision_assembler/empty_black_hole_vessel");
        h.assertTrue(wire.stage()==4 && wire.time()==400 && wire.energy()==4000
                && ring.stage()==5 && ring.time()==200 && ring.energy()==100
                && vessel.stage()==5 && vessel.time()==200 && vessel.energy()==100,
                "Original 400×4000/200×100/200×100 recipe costs changed");
        tower.inventory().setItem(0,item("entangled_element",1));
        tower.inventory().setItem(1,item("superconducting_wire",4));
        int[] phase={0};
        int[] paid={0,0,0};
        h.onEachTick(()->{
            int step=phase[0];
            if(step>=3 || step==0 && tower.towerHeight()!=7)return;
            var machine=step==0?tower:assembler;
            if(!machine.inventory().getItem(machine.outputSlot()).isEmpty() || machine.energy().getAmount()>=(step==0?4000:100))return;
            int cost=step==0?2000:100;
            try(var tx=Transaction.openOuter()){
                h.assertTrue(machine.energy().insert(cost,tx)==cost,"Exact original per-tick energy wasn't accepted");
                tx.commit();
            }
            paid[step]++;
        });
        h.startSequence().thenWaitUntil(()->h.assertTrue(EntanglementSynthesizer.matches(tower.inventory().getItem(tower.outputSlot()),"topological_wire",8),
                "Formed original cooling tower did not turn entangled element and superconducting wire into eight topological wires")).thenExecute(()->{
            var wires=tower.inventory().removeItem(tower.outputSlot(),8);
            h.assertTrue(paid[0]==572 && tower.inventory().getItem(0).isEmpty() && tower.inventory().getItem(1).isEmpty(),"Height seven needs 286 original 4000-FE work ticks delivered in pairs, and exact items");
            arrange(assembler,ring,ch->switch(ch){
                case 'A'->wires.split(1);
                case 'B'->item("meteoric_iron_ingot",1);
                case 'C'->item("superconducting_coil",1);
                default->throw new IllegalStateException();
            });
            h.assertTrue(wires.getCount()==4,"Confinement ring did not take exactly four tower-produced cables");
            phase[0]=1;
        }).thenWaitUntil(()->h.assertTrue(EntanglementSynthesizer.matches(assembler.inventory().getItem(assembler.outputSlot()),"confinement_ring",1),
                "Original Stage-5 confinement ring did not assemble")).thenExecute(()->{
            var authenticRing=assembler.inventory().removeItem(assembler.outputSlot(),1);
            h.assertTrue(paid[1]==200 && java.util.stream.IntStream.range(0,21).allMatch(i->assembler.inventory().getItem(i).isEmpty()),"Confinement ring did not consume exact placed components");
            arrange(assembler,vessel,ch->switch(ch){
                case 'A'->item("steel_plate",1);
                case 'B'->authenticRing;
                case 'C'->item("optical_lattice_substrate",1);
                case 'D'->new ItemStack(Items.GLASS);
                default->throw new IllegalStateException();
            });
            phase[0]=2;
        }).thenWaitUntil(()->h.assertTrue(EntanglementSynthesizer.matches(assembler.inventory().getItem(assembler.outputSlot()),"empty_black_hole_vessel",1),
                "Original shaped empty vessel did not assemble")).thenExecute(()->{
            phase[0]=3;
            h.assertTrue(paid[2]==200 && java.util.stream.IntStream.range(0,21).allMatch(i->assembler.inventory().getItem(i).isEmpty()),"Vessel's genuine ring, glass, substrate, steel, or FE not consumed");
        }).thenSucceed();
    }

    // Continue the real cooled-shell sequence. Only the shell comes from the preceding chain.
    static void makeBillet(GameTestHelper h, GameTestSequence sequence, BlockPos boardPos, SimpleContainer shell) {
        var level = h.getLevel();
        var made = new SimpleContainer(1);
        var machine = new ProcessingMachine[1];
        var budget = powerBudget(h, machine);
        sequence.thenExecute(() -> {
            level.setBlockAndUpdate(boardPos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
            var assembler = machine[0] = (ProcessingMachine) level.getBlockEntity(boardPos);
            var grid = assembler.inventory();
            grid.setItem(1, item("quantum_computing_module", 1));
            for (int i : new int[]{4, 6, 14, 16}) grid.setItem(i, item("exotic_matter", 1));
            grid.setItem(9, item("time_crystal_module", 1));
            grid.setItem(10, item("nihonium_frame", 1));
            grid.setItem(11, item("time_crystal_module", 1));
            grid.setItem(15, item("reactor_shell", 1));
            AcceleratorGameTests.supply(h, boardPos, 100_000);
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(machine[0].energy().getAmount() == 100_000 && machine[0].progress() == 0,
                    "Incomplete encapsulator board charged");
            machine[0].inventory().setItem(5, item("degenerate_nucleus", 1));
            budget[0] = 179 * 100_000 - 1;
        }).thenWaitUntil(() -> h.assertTrue(machine[0].progress() == 179 && machine[0].energy().getAmount() == 99_999,
                "Encapsulator board did not stop one FE short")).thenExecute(() -> {
            var assembler = machine[0] = AcceleratorGameTests.reloadProcessor(h, boardPos);
            h.assertTrue(budget[0] == 0 && assembler.inventory().getItem(assembler.outputSlot()).isEmpty()
                    && assembler.progress() == 179 && assembler.energy().getAmount() == 99_999, "Early board result");
            AcceleratorGameTests.supply(h, boardPos, 1);
        }).thenWaitUntil(() -> h.assertTrue(machine[0].inventory().getItem(machine[0].outputSlot())
                .is(VesselAssembly.ENCAPSULATOR.asItem()), "No assembled encapsulator")).thenExecute(() -> {
            made.setItem(0, AcceleratorGameTests.take(h, boardPos, VesselAssembly.ENCAPSULATOR.asItem()));
            h.assertTrue(machine[0].inventory().isEmpty() && machine[0].energy().getAmount() == 0, "Board residue");
        });
        encapsulate(h, sequence, boardPos.east(2), shell, made);
    }

    private static int[] powerBudget(GameTestHelper h, ProcessingMachine[] machine) {
        var budget = new int[1];
        h.onEachTick(() -> {
            if (budget[0] > 0 && machine[0].energy().getAmount() == 0) {
                int amount = Math.min(budget[0], Math.min(machine[0].capacity(), 4_000_000));
                AcceleratorGameTests.supply(h, machine[0].getBlockPos(), amount);
                budget[0] -= amount;
            }
        });
        return budget;
    }

    static void encapsulate(GameTestHelper h, GameTestSequence sequence, BlockPos pos, SimpleContainer shell,
                            SimpleContainer assembled) {
        var level = h.getLevel();
        var billet = new SimpleContainer(1);
        var machine = new ProcessingMachine[1];
        var budget = powerBudget(h, machine);
        sequence.thenExecute(() -> {
            var made = assembled.removeItem(0, 1);
            h.assertTrue(made.is(VesselAssembly.ENCAPSULATOR.asItem()) && assembled.isEmpty(), "Missing assembled station");
            var block = ((BlockItem) made.getItem()).getBlock();
            h.assertTrue(level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos, block.defaultBlockState()), "Placement failed");
            made.shrink(1);
            var station = machine[0] = (ProcessingMachine) level.getBlockEntity(pos);
            h.assertTrue(station.capacity() == 40_000_000 && station.outputSlot() == 6 && made.isEmpty(), "Wrong station");
            var bag = new SimpleContainer(shell.removeItem(0, 1), new ItemStack(Items.NETHERITE_INGOT), item("jet_condensate", 3),
                    item("exotic_matter", 2), item("nihonium_plate", 2));
            var input = ItemStorage.SIDED.find(level, pos, Direction.NORTH);
            h.assertTrue(shell.isEmpty() && StorageUtil.move(InventoryStorage.of(bag, null), input, any -> true, 9, null) == 9
                    && bag.isEmpty(), "Original inputs not transferred");
            AcceleratorGameTests.supply(h, pos, 4_000_000);
        }).thenIdle(4).thenExecute(() -> {
            var station = machine[0];
            h.assertTrue(station.progress() == 0 && station.energy().getAmount() == 4_000_000,
                    "Three jet condensates started a billet");
            var input = ItemStorage.SIDED.find(level, pos, Direction.NORTH);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(input.insert(ItemVariant.of(item("jet_condensate", 1)), 1, tx) == 1, "Fourth condensate");
                tx.commit();
            }
            budget[0] = 1200 * 200_000 - 4_000_000 - 1;
        }).thenWaitUntil(() -> h.assertTrue(machine[0].progress() == 600, "No paid encapsulation")).thenExecute(() -> {
            var station = machine[0] = AcceleratorGameTests.reloadProcessor(h, pos);
            var saved = station.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(saved.getString("recipe").equals("singulo:singularity_encapsulator/collapsar_billet")
                    && saved.getInt("paid_duration") == 1200 && saved.getLong("paid_usage") == 200_000
                    && station.progress() == 600 && station.energy().getAmount() + budget[0] == 119_999_999,
                    "Changed paid billet terms");
        }).thenWaitUntil(() -> h.assertTrue(machine[0].progress() == 1199 && machine[0].energy().getAmount() == 199_999,
                "Billet did not stop one FE short")).thenIdle(3).thenExecute(() -> {
            var inv = machine[0].inventory();
            h.assertTrue(budget[0] == 0 && inv.getItem(6).isEmpty() && inv.countItem(Items.NETHERITE_INGOT) == 1
                    && inv.countItem(item("degenerate_matter_shell", 1).getItem()) == 1
                    && inv.countItem(item("jet_condensate", 1).getItem()) == 4
                    && inv.countItem(item("exotic_matter", 1).getItem()) == 2
                    && inv.countItem(item("nihonium_plate", 1).getItem()) == 2, "Early billet settlement");
            inv.setItem(6, new ItemStack(Items.STICK, 64));
            AcceleratorGameTests.supply(h, pos, 1);
        }).thenIdle(4).thenExecute(() -> {
            var station = machine[0] = AcceleratorGameTests.reloadProcessor(h, pos);
            h.assertTrue(station.energy().getAmount() == 200_000 && station.progress() == 1199
                    && station.inventory().removeItem(6, 64).getCount() == 64, "Blocked output lost work");
        }).thenWaitUntil(() -> h.assertTrue(machine[0].inventory().getItem(6).is(item("collapsar_billet", 1).getItem()),
                "Billet not completed")).thenExecute(() -> {
            billet.setItem(0, AcceleratorGameTests.take(h, pos, item("collapsar_billet", 1).getItem()));
            machine[0] = AcceleratorGameTests.reloadProcessor(h, pos);
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(machine[0].inventory().isEmpty() && machine[0].energy().getAmount() == 0
                    && machine[0].progress() == 0, "Repeated billet or unpaid input");
            var drops = net.minecraft.world.level.block.Block.getDrops(level.getBlockState(pos), level, pos, machine[0]);
            h.assertTrue(drops.size() == 1 && drops.getFirst().is(VesselAssembly.ENCAPSULATOR.asItem())
                    && drops.getFirst().getCount() == 1, "Empty station should drop itself once");
            System.out.println("SINGULO_ENCAPSULATOR_BILLET_OK board_FE=18000000 shell=1 billet_FE=240000000"
                    + " ticks=1200 missing=2 lastFE=2 full=1 reload=4 extracted=1 emptyDrop=1");
        });
        new JetForgeProbe(h).append(sequence, billet);
    }

    @GameTest(template="singulo:cold_chain", timeoutTicks=1260)
    public void encapsulatorFillsOriginalVessel(GameTestHelper h) {
        var pos = new BlockPos(2,2,1);
        h.setBlock(pos,VesselAssembly.ENCAPSULATOR);
        ProcessingMachine machine=h.getBlockEntity(pos);
        var inv=machine.inventory();
        inv.setItem(0,item("empty_black_hole_vessel",1));
        inv.setItem(1,new ItemStack(PenroseIgnition.CONDENSATE));
        inv.setItem(2,item("exotic_matter",2));
        int[] paid={0};
        h.onEachTick(()->{
            if(paid[0]>=1200)return;
            try(var tx=Transaction.openOuter()){
                h.assertTrue(machine.energy().insert(200_000,tx)==200_000,"Original work tick energy not accepted");
                tx.commit();
                paid[0]++;
            }
        });
        h.startSequence().thenWaitUntil(()->h.assertTrue(inv.getItem(machine.outputSlot()).is(VesselAssembly.FILLED_VESSEL),
                "Original encapsulator did not fill the empty vessel")).thenExecute(()->{
            h.assertTrue(inv.getItem(machine.outputSlot()).getCount()==1 && paid[0]==1200 && machine.energy().getAmount()==0,
                    "Encapsulation did not consume the exact original energy and duration");
            h.assertTrue(inv.getItem(0).isEmpty() && inv.getItem(1).isEmpty() && inv.getItem(2).isEmpty(),
                    "Encapsulation did not consume exact original ingredients");
        }).thenSucceed();
    }

    @GameTest(template="singulo:cold_chain", timeoutTicks=400)
    public void originalSingularityKeyNeedsRealCapacityUpgrade(GameTestHelper h) {
        var pos=new BlockPos(2,2,1);
        h.setBlock(pos,SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine assembler=h.getBlockEntity(pos);
        arrange(assembler,recipe(h,"precision_assembler/singularity_key"),ch->switch(ch){
            case 'A'->new ItemStack(PenroseIgnition.CONDENSATE);
            case 'B'->new ItemStack(VesselAssembly.FILLED_VESSEL);
            case 'C'->item("gravity_field_stabilizer",1);
            default->throw new IllegalStateException();
        });
        var inv=assembler.inventory();
        var port=assembler.energy();
        try(var tx=Transaction.openOuter()) {
            h.assertTrue(port.getCapacity()==100_000 && port.insert(200_000,tx)==100_000,
                    "Unupgraded assembler must retain the original buffer");
            tx.commit();
        }
        int[] ticks={0};
        h.startSequence().thenIdle(5).thenExecute(()->{
            h.assertTrue(assembler.progress()==0 && inv.getItem(assembler.outputSlot()).isEmpty(),
                    "Key produced without the original capacity upgrade");
            var upgrade=new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1);
            int slot=ProcessingStation.PRECISION_ASSEMBLER.capacitySlot();
            h.assertTrue(inv.canPlaceItem(slot,upgrade) && !inv.canPlaceItem(slot,new ItemStack(Items.DIAMOND)),
                    "Dedicated slot did not distinguish the original upgrade");
            inv.setItem(slot,upgrade);
            h.assertTrue(port.getCapacity()==1_000_000,"Mk1 buffer is not the original capacity");
            try(var tx=Transaction.openOuter()){
                h.assertTrue(port.insert(100_000,tx)==100_000,"Could not complete the first paid work tick");
                tx.commit();
            }
            ticks[0]=1;
            h.onEachTick(()->{
                if(ticks[0]>=300 || port.getAmount()>=200_000)return;
                try(var tx=Transaction.openOuter()){
                    h.assertTrue(port.insert(200_000,tx)==200_000,"Key work tick energy was not accepted");
                    tx.commit();
                }
                ticks[0]++;
            });
        }).thenWaitUntil(()->h.assertTrue(EntanglementSynthesizer.matches(inv.getItem(assembler.outputSlot()),"singularity_key",1),
                "Upgraded assembler did not make the original key")).thenExecute(()->{
            h.assertTrue(ticks[0]==300 && port.getAmount()==0 && inv.getItem(ProcessingStation.PRECISION_ASSEMBLER.capacitySlot()).is(SinguloFabric.CAPACITY_UPGRADE_1)
                    && java.util.stream.IntStream.range(0,21).allMatch(i->inv.getItem(i).isEmpty()),
                    "Unexpected charged ticks, upgrade loss or unconsumed ingredients");
        }).thenSucceed();
    }

    @GameTest(template="singulo:cold_chain", timeoutTicks=280)
    public void laserCoolerRequiresAndReturnsOriginalMuonCatalyst(GameTestHelper h) {
        makeChargedMachine(h, "laser_cooler", 240, 2_000, ch -> switch (ch) {
            case 'A' -> item("basic_frame",1);
            case 'B' -> new ItemStack(Items.DIAMOND);
            case 'C' -> item("superconducting_coil",1);
            case 'D' -> item("ceramic_substrate",1);
            case 'E' -> new ItemStack(Items.GLOWSTONE_DUST);
            case 'F' -> item("sentinel_core",1);
            default -> throw new IllegalArgumentException();
        });
    }

    @GameTest(template="singulo:cold_chain", timeoutTicks=240)
    public void synthesizerPaysAcrossMatchingCatalystReserve(GameTestHelper h) {
        makeChargedMachine(h, "entanglement_synthesizer", 200, 2_000, ch -> switch (ch) {
            case 'A' -> item("basic_frame",1);
            case 'B' -> item("superconducting_coil",1);
            case 'C' -> item("ceramic_substrate",1);
            case 'D' -> new ItemStack(Items.DIAMOND);
            case 'E' -> new ItemStack(Items.GLASS);
            default -> throw new IllegalArgumentException();
        });
    }

    private static void makeChargedMachine(GameTestHelper h, String id, int ticks, int rate, IntFunction<ItemStack> parts) {
        var pos = new BlockPos(2,2,1);
        h.setBlock(pos,SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine machine = h.getBlockEntity(pos);
        var recipe = recipe(h,"precision_assembler/" + id);
        h.assertTrue(recipe.time() == ticks && recipe.energy()==rate, "Original machine assembly costs changed");
        arrange(machine,recipe,parts);
        var inv = machine.inventory();
        var station = ProcessingStation.PRECISION_ASSEMBLER;
        var muon = item("muon_catalyst",1);
        var catalyst = (PortCatalystItem) muon.getItem();
        inv.setItem(station.catalystSlot(),catalyst.spend(muon,23_000));
        inv.setItem(station.spentSlot(),new ItemStack(Items.COBBLESTONE));
        long budget = (long) ticks * rate;
        if (budget > machine.capacity()) inv.setItem(station.capacitySlot(), new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(budget,tx) == budget,"Exact work budget did not fit");
            tx.commit();
        }
        h.startSequence().thenIdle(3).thenExecute(() -> {
            h.assertTrue(machine.progress()==0 && machine.energy().getAmount()==budget,
                    "Assembly accepted an underfunded catalyst");
            inv.setItem(station.catalystSlot(),muon);
        }).thenIdle(3).thenExecute(() -> {
            h.assertTrue(machine.progress()==0 && machine.energy().getAmount()==budget
                    && inv.getItem(station.catalystSlot()).is(muon.getItem()),
                    "A blocked spent output must not start a job or debit its reserve");
            inv.setItem(station.spentSlot(),ItemStack.EMPTY);
        }).thenWaitUntil(() -> h.assertTrue(EntanglementSynthesizer.matches(inv.getItem(station.outputSlot()),id,1),
                "Original assembly with pooled catalyst did not complete")).thenExecute(() -> {
            var stored = machine.saveWithoutMetadata(h.getLevel().registryAccess());
            var loaded = ItemStack.parse(h.getLevel().registryAccess(),stored.getCompound("magazine").getCompound("loaded")).orElseThrow();
            h.assertTrue(machine.energy().getAmount()==0 && inv.getItem(station.catalystSlot()).isEmpty()
                    && inv.getItem(station.spentSlot()).is(catalyst.spent)
                    && inv.getItem(station.spentSlot()).getCount()==1 && catalyst.data(loaded).remaining()==1_000
                    && java.util.stream.IntStream.range(0,21).allMatch(i -> inv.getItem(i).isEmpty()),
                    "Assembly must spend exactly 24,000 uses and return one empty shell without losing residue");
        }).thenSucceed();
    }
}
