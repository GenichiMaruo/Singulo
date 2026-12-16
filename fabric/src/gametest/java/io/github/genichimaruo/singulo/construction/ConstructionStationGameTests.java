package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class ConstructionStationGameTests implements FabricGameTest, ModInitializer {
    private static ConstructionStationBlock stationBlock;

    @Override public void onInitialize() {
        stationBlock = ConstructionStationBlock.registerIsolated((level, pos, player) -> !player.getTags().contains("station-denied"));
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void constructionStationPreservesOwnershipStockAndParkedOrigin(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(1, 2, 1);
        h.setBlock(pos, stationBlock);
        var abs = h.absolutePos(pos);
        var actor = h.makeMockServerPlayerInLevel();
        var other = h.makeMockServerPlayerInLevel();
        actor.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 2);
        other.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 2.5);
        ConstructionStationBlockEntity be = h.getBlockEntity(pos);
        stationBlock.setPlacedBy(level, abs, be.getBlockState(), actor, ItemStack.EMPTY);
        be.claim(other);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        h.assertTrue(actor.getUUID().equals(be.owner()) && be.insert(actor, 0, card) == 0,
                "Placement owner could be stolen or blank card was accepted");
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        var materials = new ItemStack(Items.OAK_PLANKS, 8);
        var altered = materials.copy();
        altered.set(DataComponents.CUSTOM_NAME, Component.literal("Keep me"));
        h.assertTrue(be.insert(other, 0, card) == 0 && be.insert(other, 1, materials) == 0
                && be.insert(actor, 1, altered) == 0 && be.insert(actor, 0, card) == 1
                && be.insert(actor, 1, materials) == 8 && be.take(other, 1, 8).isEmpty(),
                "Station crossed card/stock/owner boundaries or accepted a data-bearing item");
        var energy = EnergyStorage.SIDED.find(level, abs, Direction.WEST);
        h.assertTrue(energy != null && energy.getCapacity() == 1_000_000, "Original station receiver missing");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(energy.insert(40000, tx) == 32000 && energy.extract(1, tx) == 0, "Station power limits or direction changed");
        }
        h.assertTrue(energy.getAmount() == 0, "Rolled-back station charging leaked");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(energy.insert(800, tx) == 800, "Could not commit station charge");
            tx.commit();
        }
        actor.addTag("station-denied");
        h.assertTrue(be.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD) == null,
                "Current region denial did not override station ownership");
        actor.removeTag("station-denied");
        var preview = be.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD);
        h.assertTrue(preview != null && preview.stock().get(Blocks.OAK_PLANKS) == 8
                && preview.counts().required().get(Blocks.OAK_PLANKS) == 1
                && level.isEmptyBlock(preview.plan().controller) && energy.getAmount() == 800,
                "Preview mutated the world/FE or reported the wrong original supplies");
        var saved = be.saveWithoutMetadata(level.registryAccess());
        // Seed original upstream in-progress save fields, not a Fabric-created live job.
        saved.putBoolean("running", true);
        saved.putBoolean("paused", false);
        saved.putString("workMode", "REPAIR");
        saved.putInt("layer", 2);
        var crew = new ListTag();
        crew.add(NbtUtils.createUUID(other.getUUID()));
        saved.put("crew", crew);
        h.setBlock(pos, Blocks.AIR);
        h.setBlock(pos, stationBlock);
        ConstructionStationBlockEntity restored = h.getBlockEntity(pos);
        restored.loadWithComponents(saved, level.registryAccess());
        var again = restored.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(restored.status() == ConstructionStationBlockEntity.Status.PAUSED
                && restored.mode() == ConstructionStationBlockEntity.Mode.REPAIR && restored.locked(0)
                && restored.take(actor, 0, 1).isEmpty() && restored.item(1).getCount() == 8
                && restored.power().getAmount() == 800 && again.getInt("layer") == 2
                && again.get("crew").equals(crew) && again.getBoolean("running") && again.getBoolean("paused")
                && level.isEmptyBlock(preview.plan().controller), "Same-origin job lost its locked card, stock, crew or progress");
        var elsewhere = pos.west();
        h.setBlock(elsewhere, stationBlock);
        ConstructionStationBlockEntity moved = h.getBlockEntity(elsewhere);
        moved.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(!moved.locked(0) && moved.status() == ConstructionStationBlockEntity.Status.IDLE
                && moved.item(1).getCount() == 8 && moved.power().getAmount() == 800,
                "Moving a saved station recreated the job or lost its physical stock");
        h.succeed();
    }
}
