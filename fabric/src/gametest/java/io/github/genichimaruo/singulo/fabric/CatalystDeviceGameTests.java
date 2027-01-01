package io.github.genichimaruo.singulo.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class CatalystDeviceGameTests implements ModInitializer, FabricGameTest {
    private static final BlockPos AT = new BlockPos(2, 2, 2);

    @Override public void onInitialize() {
        for (var kind : CatalystDevice.Kind.values()) CatalystDeviceBlock.register(kind);
        ServerWorldEvents.UNLOAD.register((server, level) -> CatalystDevice.forget(level));
    }

    private static PortCatalystItem catalyst(String name) {
        return (PortCatalystItem) BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(name)).orElseThrow();
    }

    private static CatalystDevice start(GameTestHelper h, CatalystDevice.Kind kind, ItemStack supply) {
        var level = h.getLevel();
        var id = SinguloFabric.id(kind.id);
        h.setBlock(AT, BuiltInRegistries.BLOCK.getOptional(id).orElseThrow());
        var pos = h.absolutePos(AT);
        var be = (CatalystDevice) level.getBlockEntity(pos);
        h.assertTrue(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).equals(id), "Wrong device identity");
        for (var face : Direction.values()) {
            var energy = EnergyStorage.SIDED.find(level, pos, face);
            h.assertTrue(energy == be.energyPort(null) && energy.supportsInsertion() == (kind.receive > 0)
                    && energy.supportsExtraction() == (kind.export > 0), "Wrong direction " + face);
        }
        try (var tx = Transaction.openOuter()) {
            var port = ItemStorage.SIDED.find(level, pos, Direction.UP);
            h.assertTrue(port.insert(ItemVariant.of(supply), 1, tx) == 1, "Catalyst rejected");
            tx.commit();
        }
        return be;
    }

    private static void step(GameTestHelper h, CatalystDevice be) {
        CatalystDevice.tick(h.getLevel(), be.getBlockPos(), be.getBlockState(), be);
    }

    private static CatalystDevice reload(GameTestHelper h, CatalystDevice be) {
        var level = h.getLevel();
        var saved = be.saveWithoutMetadata(level.registryAccess());
        var pos = be.getBlockPos();
        level.removeBlockEntity(pos);
        var next = (CatalystDevice) be.getType().create(pos, level.getBlockState(pos));
        next.loadWithComponents(saved, level.registryAccess());
        level.setBlockEntity(next);
        return next;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void heatEngineDrainsLastPartialAndQueuesOneCasing(GameTestHelper h) {
        var muon = catalyst("muon_catalyst");
        var be = start(h, CatalystDevice.Kind.ENGINE, muon.spend(new ItemStack(muon), muon.lifetime - 1));
        step(h, be);
        var next = reload(h, be);
        step(h, next);
        step(h, next);
        h.assertTrue(next.energyPort(null).getAmount() == 50_000 && next.slots.getItem(0).isEmpty()
                && next.slots.getItem(1).is(muon.spent) && next.slots.getItem(1).getCount() == 1,
                "Spent or duplicated the last partial charge");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void heatEngineHonorsStandbyAndSavedPowerSwitch(GameTestHelper h) {
        var be = start(h, CatalystDevice.Kind.ENGINE, new ItemStack(catalyst("bose_condensate_catalyst")));
        for (int i = 0; i < 21; i++) step(h, be);
        var reg = h.getLevel().registryAccess();
        var before = be.saveWithoutMetadata(reg).getCompound("magazine");
        step(h, be);
        h.assertTrue(be.energyPort(null).getAmount() == 4_000_000 &&
                be.saveWithoutMetadata(reg).getCompound("magazine").equals(before), "Charged during standby");
        be.togglePower();
        var next = reload(h, be);
        try (var tx = Transaction.openOuter()) {
            for (int i = 0; i < 3; i++) h.assertTrue(next.energyPort(null).extract(Long.MAX_VALUE, tx) == 400_000, "Export");
            tx.commit();
        }
        step(h, next);
        h.assertTrue(next.energyPort(null).getAmount() == 2_800_000, "Disabled engine restarted");
        next.togglePower();
        step(h, next);
        h.assertTrue(next.energyPort(null).getAmount() == 3_000_000, "Tier three generation");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void heatEngineKeepsFractionalWear(GameTestHelper h) {
        var be = start(h, CatalystDevice.Kind.ENGINE, new ItemStack(catalyst("time_crystal_catalyst")));
        step(h, be);
        var next = reload(h, be);
        step(h, next);
        var tag = next.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertTrue(tag.getInt("energy") == 500_000 && Math.abs(tag.getDouble("wear") - 0.6) < 1e-9,
                "Lost the tier 4 wear carry");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void stabilizerUnderpowerSphereAndRemoval(GameTestHelper h) {
        var be = start(h, CatalystDevice.Kind.STABILIZER, new ItemStack(catalyst("bose_condensate_catalyst")));
        var level = h.getLevel();
        var p = be.getBlockPos();
        var inside = p.above(16);
        var outside = inside.east();
        var hits = new ArrayList<>(List.of(inside, outside));
        step(h, be);
        CatalystDevice.filterDamage(level, hits);
        h.assertTrue(hits.size() == 2, "Unpowered field");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(be.energyPort(null).insert(100, tx) == 100, "Energy rejected");
            tx.commit();
        }
        step(h, be);
        CatalystDevice.filterDamage(level, hits);
        h.assertTrue(hits.equals(List.of(outside)) && be.energyPort(null).getAmount() == 0
                && be.saveWithoutMetadata(level.registryAccess()).getDouble("wear") == 0.5, "Sphere or wear");
        h.setBlock(AT, Blocks.AIR);
        hits.add(inside);
        CatalystDevice.filterDamage(level, hits);
        h.assertTrue(hits.size() == 2, "Ghost field after removal");
        h.succeed();
    }
}
