package io.github.genichimaruo.singulo.test;
import io.github.genichimaruo.singulo.test.harness.GameTest;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.item.CatalystHelper;
import io.github.genichimaruo.singulo.item.UsesHelper;
import io.github.genichimaruo.singulo.machine.*;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.RuinDiscovery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import io.github.genichimaruo.singulo.test.harness.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class BalanceRevisionGameTests {
    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id(id)));
    }

    private static ProbeStationBlockEntity station(GameTestHelper h, int x) {
        var pos = new BlockPos(x, 1, 1);
        h.setBlock(pos, SinguloBlocks.PROBE_STATION.get());
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h,pos);
    }

    private static void tick(GameTestHelper h, ProbeStationBlockEntity station) {
        CatalystDeviceBlockEntity.serverTick(h.getLevel(), station.getBlockPos(), station.getBlockState(), station);
    }

    private static ProbeStationBlockEntity readyProbe(GameTestHelper h, String catalyst) {
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        RuinDiscovery.record(player, "observation_post", new BlockPos(100, 64, 100));
        var probe = station(h, 1);
        probe.registerFrom(player);
        probe.catalystSlot().setStackInSlot(0, item(catalyst));
        return probe;
    }

    @GameTest(template = "empty")
    public static void probePowerScalesSpeedWearAndReturnTime(GameTestHelper h) {
        var probe = readyProbe(h, "time_crystal_catalyst");
        var registry = h.getLevel().registryAccess();
        var fresh = probe.saveWithoutMetadata(registry);
        int life = UsesHelper.remaining(probe.catalyst());
        // 同じ新品の触媒で定格2,000 FEの40%・80%の両境界と、その前後を比べる。
        for (int paid : new int[]{0, 1, 799, 800, 801, 1_200, 1_599, 1_600, 1_601, 1_999, 2_000}) {
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(probe, fresh, registry);
            probe.energy().setEnergy(paid);
            tick(h, probe);
            var saved = probe.saveWithoutMetadata(registry);
            var sync = probe.syncData();
            double speed = Math.pow(paid / 2_000.0, 1.5);
            double wear = paid == 0 ? 0 : speed * Math.clamp(2.0 - paid / 1_600.0, 1, 1.5);
            int seconds = paid == 0 ? 0 : (int) Math.ceil((ProbeStationBlockEntity.MISSION_TICKS - speed) / (20 * speed));
            double used = life - UsesHelper.remaining(probe.catalyst()) + saved.getDoubleOr("wear", 0.0D);
            h.assertTrue(probe.energy().getEnergyStored() == 0 && sync.getInt(CatalystDeviceBlockEntity.D_USAGE) == paid,
                    "Incorrect probe power draw at " + paid);
            h.assertTrue(Math.abs(saved.getDoubleOr("progress", 0.0D) - speed) < 1e-12
                            && sync.getInt(CatalystDeviceBlockEntity.D_SPEED_X100) == Math.round(speed * 100)
                            && sync.getInt(CatalystDeviceBlockEntity.D_VALUE) == seconds,
                    "Probe speed or ETA did not use the actual supply at " + paid);
            h.assertTrue(Math.abs(used - wear) < 1e-12
                            && sync.getInt(CatalystDeviceBlockEntity.D_WEAR_X100) == Math.round(wear * 100),
                    "Probe wear changed discontinuously or was misreported at " + paid);
        }
        h.succeed();
    }

    /** 電力を絞った探査機は遅くなるが、出撃1回で減る触媒は通常の1.5倍を超えない。 */
    @GameTest(template = "empty")
    public static void probeMissionWearStaysBoundedAtLowPower(GameTestHelper h) {
        var probe = readyProbe(h, "time_crystal_catalyst");
        var registry = h.getLevel().registryAccess();
        var fresh = probe.saveWithoutMetadata(registry);
        int life = UsesHelper.remaining(probe.catalyst());
        for (int paid : new int[]{600, 1_000, 1_600}) {
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(probe, fresh, registry);
            int limit = (int) Math.ceil(ProbeStationBlockEntity.MISSION_TICKS / Math.pow(paid / 4_000.0, 1.5));
            int ticks = 0;
            boolean away = false;
            boolean returned = false;
            while (!returned && ticks++ < limit) {
                probe.energy().setEnergy(paid);
                tick(h, probe);
                boolean flying = probe.syncData().getInt(CatalystDeviceBlockEntity.D_VALUE) > 0;
                returned = away && !flying;
                away = flying;
            }
            h.assertTrue(returned, "The probe never returned at " + paid);
            int used = life - UsesHelper.remaining(probe.catalyst());
            h.assertTrue(used >= ProbeStationBlockEntity.MISSION_TICKS - 1
                            && used <= ProbeStationBlockEntity.MISSION_TICKS * 1.5 + 1,
                    "A mission at " + paid + " FE/t used " + used + " ticks of catalyst");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void probeKeepsPaidFractionUntilReturn(GameTestHelper h) {
        var probe = readyProbe(h, "bose_condensate_catalyst");
        var registry = h.getLevel().registryAccess();
        var saved = probe.saveWithoutMetadata(registry);
        saved.putDouble("progress", ProbeStationBlockEntity.MISSION_TICKS - 1);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(probe, saved, registry);
        // 1段下の触媒で半速、1/4給電でさらに1/8。消耗は2倍 × 1.5倍 × 1/8。
        probe.energy().setEnergy(500);
        tick(h, probe);
        var mid = probe.saveWithoutMetadata(registry);
        double expected = ProbeStationBlockEntity.MISSION_TICKS - 1 + 1.0 / 16;
        h.assertTrue(mid.getDoubleOr("progress", 0.0D) == expected && probe.syncData().getInt(CatalystDeviceBlockEntity.D_WEAR_X100) == 38,
                "Tier and power multipliers did not stack");
        var restored = station(h, 5);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(restored, mid, registry);
        tick(h, restored);
        h.assertTrue(restored.status() == CatalystDeviceBlockEntity.Status.NO_POWER
                        && restored.saveWithoutMetadata(registry).getDoubleOr("progress", 0.0D) == expected,
                "Reload or outage discarded a paid fraction of the final tick");
        restored.energy().setEnergy(10_000);
        tick(h, restored);
        h.assertTrue(restored.saveWithoutMetadata(registry).getDoubleOr("progress", 0.0D) == expected + 0.5,
                "The resumed probe lost its half-speed catalyst");
        tick(h, restored);
        var done = restored.saveWithoutMetadata(registry);
        h.assertTrue(done.getDoubleOr("progress", 0.0D) == 0
                        && done.getListOrEmpty("targets").getCompoundOrEmpty(0).getLongOr("next", 0L) > h.getLevel().getGameTime(),
                "The restored mission did not complete");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void catalystWearRespectsConfigurationAndKeepsFieldRadius(GameTestHelper h) {
        double threshold = ServerConfig.UNDERPOWER_THRESHOLD.get();
        double factor = ServerConfig.UNDERPOWER_CONSUMPTION.get();
        try {
            ServerConfig.UNDERPOWER_THRESHOLD.set(0.5);
            ServerConfig.UNDERPOWER_CONSUMPTION.set(2.0);
            h.assertTrue(CatalystHelper.underpowerFactor(0.25) == 2 && CatalystHelper.underpowerFactor(0.375) == 1.5
                            && CatalystHelper.underpowerFactor(0.5) == 1, "Custom wear curve ignored its settings");
            ServerConfig.UNDERPOWER_THRESHOLD.set(0.0);
            h.assertTrue(CatalystHelper.underpowerFactor(0) == 1 && CatalystHelper.underpowerFactor(0.01) == 1,
                    "A zero threshold must disable extra wear");
        } finally {
            ServerConfig.UNDERPOWER_THRESHOLD.set(threshold);
            ServerConfig.UNDERPOWER_CONSUMPTION.set(factor);
        }
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, SinguloBlocks.INERTIAL_STABILIZER.get());
        InertialStabilizerBlockEntity field = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos);
        field.catalystSlot().setStackInSlot(0, item("bose_condensate_catalyst"));
        field.energy().setEnergy(1);
        CatalystDeviceBlockEntity.serverTick(h.getLevel(), field.getBlockPos(), field.getBlockState(), field);
        var edge = field.getBlockPos().east(InertialStabilizerBlockEntity.RADIUS);
        h.assertTrue(field.protects(edge) && !field.protects(edge.east())
                        && field.syncData().getInt(CatalystDeviceBlockEntity.D_WEAR_X100) == 150,
                "Low power changed the stabilizer radius or failed to increase wear");
        CatalystDeviceBlockEntity.serverTick(h.getLevel(), field.getBlockPos(), field.getBlockState(), field);
        h.assertTrue(!field.protects(edge), "The field stayed on without power");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void probeOverflowSurvivesReloadAndDrainsExactlyOnce(GameTestHelper h) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        RuinDiscovery.record(player, "observation_post", new BlockPos(100, 64, 100));
        var first = station(h, 1);
        first.registerFrom(player);
        for (int i = 0; i < first.output().getSlots(); i++) first.output().setStackInSlot(i, new ItemStack(Items.COBBLESTONE, 64));
        long now = h.getLevel().getGameTime();
        first.completeMission(h.getLevel(), now);
        var saved = first.saveWithoutMetadata(h.getLevel().registryAccess());
        var cargo = saved.getList("pending").orElseThrow();
        h.assertTrue(!cargo.isEmpty(), "Blocked output lost the returned loot");
        int expected = 0;
        for (var entry : cargo) expected += ItemStack.CODEC.parse(h.getLevel().registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), entry).getOrThrow().getCount();
        var restored = station(h, 5);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(restored,saved, h.getLevel().registryAccess());
        restored.completeMission(h.getLevel(), now);
        h.assertTrue(restored.saveWithoutMetadata(h.getLevel().registryAccess()).getList("pending").orElseThrow().equals(cargo),
                "A blocked retry rerolled or discarded the loot");
        for (int i = 0; i < restored.output().getSlots(); i++) restored.output().setStackInSlot(i, ItemStack.EMPTY);
        tick(h, restored);
        int actual = 0;
        for (int i = 0; i < restored.output().getSlots(); i++) actual += restored.output().getStackInSlot(i).getCount();
        h.assertTrue(actual == expected, "Reload did not deliver exactly the saved loot");
        tick(h, restored);
        int repeated = 0;
        for (int i = 0; i < restored.output().getSlots(); i++) repeated += restored.output().getStackInSlot(i).getCount();
        h.assertTrue(repeated == expected, "Saved loot was delivered twice");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void probeCooldownAndFullOutputSpendNoEnergyOrLife(GameTestHelper h) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        RuinDiscovery.record(player, "observation_post", new BlockPos(100, 64, 100));
        var probe = station(h, 1);
        probe.registerFrom(player);
        probe.completeMission(h.getLevel(), h.getLevel().getGameTime());
        probe.catalystSlot().setStackInSlot(0, item("time_crystal_catalyst"));
        probe.energy().setEnergy(50_000);
        tick(h, probe);
        int life = UsesHelper.remaining(probe.catalyst());
        for (int i = 0; i < 25; i++) tick(h, probe);
        h.assertTrue(probe.status() == CatalystDeviceBlockEntity.Status.WAITING
                && probe.energy().getEnergyStored() == 50_000 && UsesHelper.remaining(probe.catalyst()) == life,
                "Cooldown consumed power or catalyst");
        for (int i = 0; i < probe.output().getSlots(); i++) probe.output().setStackInSlot(i, new ItemStack(Items.COBBLESTONE, 64));
        tick(h, probe);
        h.assertTrue(probe.status() == CatalystDeviceBlockEntity.Status.OUTPUT_FULL
                && probe.energy().getEnergyStored() == 50_000 && UsesHelper.remaining(probe.catalyst()) == life,
                "Full output consumed power or catalyst");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void probeVisitsOnlyOneTargetPerMission(GameTestHelper h) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        for (int i = 0; i < 3; i++) RuinDiscovery.record(player, "observation_post", new BlockPos(100+i*20, 64, 100));
        var probe = station(h, 1);
        h.assertTrue(probe.registerFrom(player) == 3, "Missing destinations");
        long now = h.getLevel().getGameTime();
        for (int completed = 1; completed <= 3; completed++) {
            probe.completeMission(h.getLevel(), now);
            int visited = 0;
            for (var entry : probe.saveWithoutMetadata(h.getLevel().registryAccess()).getList("targets").orElseThrow())
                if (((net.minecraft.nbt.CompoundTag) entry).getLong("next").orElseThrow() > now) visited++;
            h.assertTrue(visited == completed, "A mission visited multiple targets or starved another target");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void probeResearchRequiresCoreAndManualRuinsStayManual(GameTestHelper h) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        RuinDiscovery.record(player, "research_building", new BlockPos(100, 64, 100));
        RuinDiscovery.record(player, "culture_facility", new BlockPos(200, 64, 100));
        RuinDiscovery.record(player, "final_lab", new BlockPos(300, 64, 100));
        var low = station(h, 1);
        h.assertTrue(low.registerFrom(player) == 1, "A manually explored late ruin became automatable");
        low.catalystSlot().setStackInSlot(0, item("time_crystal_catalyst"));
        low.energy().setEnergy(50_000);
        tick(h, low);
        h.assertTrue(low.status() == CatalystDeviceBlockEntity.Status.NEEDS_UPGRADE, "Time catalyst unlocked research collection");
        var high = station(h, 5);
        high.registerFrom(player);
        high.catalystSlot().setStackInSlot(0, item("singularity_core"));
        high.energy().setEnergy(50_000);
        tick(h, high);
        high.completeMission(h.getLevel(), h.getLevel().getGameTime());
        int next = high.saveWithoutMetadata(h.getLevel().registryAccess()).getList("targets").orElseThrow().getCompound(0).orElseThrow().getLong("next").orElseThrow() > 0 ? 1 : 0;
        h.assertTrue(next == 1 && high.status() == CatalystDeviceBlockEntity.Status.RUNNING, "Core did not unlock research collection");
        h.succeed();
    }
    @GameTest(template = "empty")
    public static void smesRecipesRequireTheirMeaningfulShapedLayout(GameTestHelper h) {
        var recipes = h.getLevel().recipeAccess().recipeMap();
        var recipe = recipes.byType(net.minecraft.world.item.crafting.RecipeType.CRAFTING)
                .stream().filter(r -> r.id().identifier().equals(Singulo.id("crafting/smes_module_from_cell"))).findFirst().orElseThrow().value();
        var stacks = net.minecraft.core.NonNullList.withSize(9, ItemStack.EMPTY);
        var correct = smesUpgradeInput(item("smes_cell"));
        for (int i = 0; i < 9; i++) stacks.set(i, correct.getItem(i));
        h.assertTrue(recipe.matches(CraftingInput.of(3, 3, stacks), h.getLevel()), "Correct layout rejected");
        java.util.Collections.swap(stacks, 4, 7);
        h.assertTrue(!recipe.matches(CraftingInput.of(3, 3, stacks), h.getLevel()), "Arbitrary layout accepted");
        java.util.Collections.swap(stacks, 4, 7);
        stacks.set(7, ItemStack.EMPTY);
        h.assertTrue(!recipe.matches(CraftingInput.of(3, 3, stacks), h.getLevel()), "Time part can be omitted");
        // セルを使わないレシピは精密組立台だけにある
        h.assertTrue(recipes.values().stream().noneMatch(r -> r.id().identifier().equals(Singulo.id("crafting/smes_module")))
                        && recipes.values().stream().filter(r -> r.id().identifier().equals(Singulo.id("precision_assembler/smes_module"))).findFirst().orElseThrow().value()
                        instanceof io.github.genichimaruo.singulo.recipe.MachineRecipe,
                "A new module must be assembled, not hand-crafted");
        h.succeed();
    }

    private static CraftingInput smesUpgradeInput(ItemStack cell) {
        var stacks = net.minecraft.core.NonNullList.withSize(9, ItemStack.EMPTY);
        stacks.set(0, item("entangled_element")); stacks.set(2, item("entangled_element"));
        stacks.set(1, item("toroidal_magnetic_coil"));
        stacks.set(3, item("coolant_cartridge")); stacks.set(5, item("coolant_cartridge"));
        stacks.set(4, cell); stacks.set(7, item("time_crystal_module"));
        return CraftingInput.of(3, 3, stacks);
    }

    @GameTest(template = "empty")
    public static void smesUpgradePreservesChargeWithoutReturningTheConsumedCell(GameTestHelper h) {
        var cell = item("smes_cell");
        var data = new net.minecraft.nbt.CompoundTag(); data.putInt("energy", 7_500_000);
        cell.set(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(
                io.github.genichimaruo.singulo.registry.SinguloBlockEntities.SMES_CELL.get(), data));
        var recipe = h.getLevel().recipeAccess().recipeMap().byType(net.minecraft.world.item.crafting.RecipeType.CRAFTING)
                .stream().filter(r -> r.id().identifier().equals(Singulo.id("crafting/smes_module_from_cell"))).findFirst().orElseThrow().value();
        var input = smesUpgradeInput(cell);
        h.assertTrue(recipe instanceof io.github.genichimaruo.singulo.recipe.SmesUpgradeRecipe && recipe.matches(input, h.getLevel()),
                "Upgrade was not decoded as a shaped charge-preserving recipe");
        var result = recipe.assemble(input);
        var tag = result.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA).copyTagWithoutId();
        h.assertTrue(result.is(item("smes_module").getItem()) && result.getCount() == 1 && tag.getInt("energy").orElseThrow() == 7_500_000,
                "Upgrade lost or multiplied stored charge");
        h.assertTrue(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(result.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA).type()).equals(Singulo.id("smes_module")), "Old block entity type was copied into a module");
        h.assertTrue(recipe.getRemainingItems(input).stream().noneMatch(s -> s.is(item("smes_cell").getItem())), "Consumed cell was returned");
        h.assertTrue(cell.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA).copyTagWithoutId().getInt("energy").orElseThrow() == 7_500_000,
                "Recipe preview mutated the source item");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void upgradingPackedSmesRetainsBothChargingSlots(GameTestHelper h) {
        var level = h.getLevel();
        var from = new BlockPos(2, 1, 2);
        var to = new BlockPos(5, 1, 2);
        h.setBlock(from, SinguloBlocks.SMES_CELL.get());
        SmesCellBlockEntity cell = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, from);
        var charging = item("neutrino_scanner");
        var charged = item("neutrino_scanner");
        io.github.genichimaruo.singulo.item.NeutrinoScannerItem.energy(charging).receiveEnergy(175, false);
        io.github.genichimaruo.singulo.item.NeutrinoScannerItem.energy(charged).receiveEnergy(Integer.MAX_VALUE, false);
        cell.chargeSlots().setStackInSlot(SmesCellBlockEntity.CHARGE_IN, charging);
        cell.chargeSlots().setStackInSlot(SmesCellBlockEntity.CHARGE_OUT, charged);
        cell.energy().setEnergy(1_000_000);

        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var wrench = item("relocation_wrench");
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        player.setShiftKeyDown(true);
        var pos = h.absolutePos(from);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        wrench.getItem().onItemUseFirst(wrench, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        var packed = player.getInventory().getNonEquipmentItems().stream().filter(s -> s.is(SinguloBlocks.SMES_CELL.get().asItem()))
                .findFirst().orElseThrow();
        var input = smesUpgradeInput(packed);
        var recipe = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value();
        var module = recipe.assemble(input);
        h.assertTrue(module.is(SinguloBlocks.SMES_MODULE.get().asItem()) && module.getMaxStackSize() == 1,
                "Expected one packed SMES module");
        h.assertTrue(recipe.getRemainingItems(input).stream().allMatch(ItemStack::isEmpty), "Upgrade also returned the contents");
        player.setShiftKeyDown(false);
        player.setItemInHand(InteractionHand.MAIN_HAND, module);
        var target = h.absolutePos(to);
        var place = new BlockHitResult(Vec3.atCenterOf(target), Direction.UP, target, false);
        ((BlockItem) module.getItem()).place(new BlockPlaceContext(new UseOnContext(player, InteractionHand.MAIN_HAND, place)));
        SmesCellBlockEntity restored = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, to);
        h.assertTrue(restored.energy().getEnergyStored() == 1_000_000, "Packed cell lost stored energy");
        h.assertTrue(ItemStack.matches(charging, restored.chargeSlots().getStackInSlot(SmesCellBlockEntity.CHARGE_IN))
                        && ItemStack.matches(charged, restored.chargeSlots().getStackInSlot(SmesCellBlockEntity.CHARGE_OUT)),
                "Charging slot items or their individual charges changed during upgrade");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void researchMissionCanFinishOnTheLastCoreUse(GameTestHelper h) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        RuinDiscovery.record(player, "research_building", new BlockPos(100, 64, 100));
        var probe = station(h, 1);
        probe.registerFrom(player);
        var saved = probe.saveWithoutMetadata(h.getLevel().registryAccess());
        saved.putInt("progress", ProbeStationBlockEntity.MISSION_TICKS - 1);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(probe,saved, h.getLevel().registryAccess());
        var core = item("singularity_core");
        core.set(io.github.genichimaruo.singulo.registry.SinguloComponents.USES.get(),
                new io.github.genichimaruo.singulo.item.UsesData(1, UsesHelper.get(core).max(), 0));
        probe.catalystSlot().setStackInSlot(0, core);
        probe.energy().setEnergy(50_000);
        tick(h, probe);
        var next = probe.saveWithoutMetadata(h.getLevel().registryAccess()).getList("targets").orElseThrow().getCompound(0).orElseThrow().getLong("next").orElseThrow();
        h.assertTrue(next > h.getLevel().getGameTime(), "Last core use paid for a mission but lost the research visit");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void underTierProbeKeepsFractionalProgress(GameTestHelper h) {
        ServerPlayer player = io.github.genichimaruo.singulo.test.harness.TestScope.player(h);
        RuinDiscovery.record(player, "observation_post", new BlockPos(100, 64, 100));
        var probe = station(h, 1);
        probe.registerFrom(player);
        probe.catalystSlot().setStackInSlot(0, item("bose_condensate_catalyst"));
        probe.energy().setEnergy(100_000);
        for (int i = 0; i < 20; i++) tick(h, probe);
        var saved = probe.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertTrue(saved.getDouble("progress").orElseThrow() == 10, "Lower-tier catalyst ignored its half-speed penalty");
        h.assertTrue(UsesHelper.remaining(probe.catalyst()) == 36_000 - 40, "Lower-tier wear was not doubled");
        var restored = station(h, 5);
        saved.putDouble("progress", 10.5);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(restored,saved, h.getLevel().registryAccess());
        h.assertTrue(restored.saveWithoutMetadata(h.getLevel().registryAccess()).getDouble("progress").orElseThrow() == 10.5,
                "Reload rounded away fractional mission progress");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void reconstructedPartsAndPrimordialSeedKeepTheirUnlockInputs(GameTestHelper h) {
        var coreRecipe = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.PRECISION_ASSEMBLER).stream()
                .filter(r -> r.id().identifier().equals(Singulo.id("precision_assembler/sentinel_core_reconstructed"))).findFirst().orElseThrow().value();
        var parts = new java.util.ArrayList<ItemStack>();
        for (var input : coreRecipe.ingredients()) {
            if (input.uses() == 0) parts.add(input.ingredient().items().map(net.minecraft.world.item.ItemStack::new).toArray(net.minecraft.world.item.ItemStack[]::new)[0].copyWithCount(input.count()));
        }
        h.assertTrue(coreRecipe.plan(parts) == null, "Reconstruction bypassed its BE unlock");
        parts.add(item("muon_catalyst"));
        h.assertTrue(coreRecipe.plan(parts) == null, "Muon catalyst bypassed its BE unlock");
        parts.set(parts.size() - 1, item("bose_condensate_catalyst"));
        h.assertTrue(coreRecipe.plan(parts) != null, "Reconstruction remains blocked after BE unlock");
        var seedRecipe = MachineBlockEntity.stationRecipes(h.getLevel(), MachineType.SINGULARITY_ENCAPSULATOR).stream()
                .filter(r -> r.id().identifier().equals(Singulo.id("singularity_encapsulator/primordial_seed"))).findFirst().orElseThrow().value();
        var seedInputs = new java.util.ArrayList<ItemStack>(java.util.List.of(item("ergosphere_chapter"),
                item("hawking_condensate").copyWithCount(4), item("artificial_star_core"), item("exotic_matter").copyWithCount(8)));
        h.assertTrue(seedRecipe.plan(seedInputs) == null, "Sea loot bypassed the final lab");
        var sample = item("anomaly_sample");
        int life = UsesHelper.remaining(sample);
        seedInputs.add(sample);
        var plan = seedRecipe.plan(seedInputs);
        h.assertTrue(plan != null && plan.uses()[4] == 1 && UsesHelper.remaining(sample) == life,
                "Seed does not require exactly one non-mutating sample use in its plan");
        h.succeed();
    }

}
