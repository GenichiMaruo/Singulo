package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.construction.StationModuleItem.Kind;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class StationModuleGameTests implements FabricGameTest, ModInitializer {
    private static Map<Kind, StationModuleItem> modules;

    @Override
    public void onInitialize() { modules = StationModuleItem.registerIsolated(); }

    private static ItemStack stack(Kind kind, int count) { return new ItemStack(modules.get(kind), count); }

    public static void checkAssembledOreModule(GameTestHelper h, ItemStack result) {
        var construction = new StationModules(false, () -> {});
        var pit = new StationModules(true, () -> {});
        h.assertTrue(!construction.insert(0, result) && pit.insert(0, result) && result.isEmpty()
                && pit.oresOnly() && !pit.insert(1, stack(Kind.ORE_EXTRACTION, 1)), "Wrong extraction slot or limit");
        var tag = new CompoundTag();
        var registries = h.getLevel().registryAccess();
        pit.save(registries, tag);
        var restored = new StationModules(true, () -> {});
        restored.load(registries, tag);
        h.assertTrue(restored.oresOnly() && restored.remove(0, true).isEmpty()
                && restored.remove(0, false).is(modules.get(Kind.ORE_EXTRACTION)) && !restored.oresOnly(),
                "Extraction module save or active lock");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void modulesRespectStationLimitsAndLocks(GameTestHelper h) {
        var construction = new StationModules(false, () -> {});
        h.assertTrue(construction.insert(0, stack(Kind.WIRELESS_POWER, 1)) && construction.wireless()
                && !construction.insert(1, stack(Kind.WIRELESS_POWER, 1)), "Wrong wireless limit");
        for (int i = 1; i <= 4; i++) h.assertTrue(construction.insert(i, stack(Kind.MINING_SPEED, 1)), "Speed slot " + i);
        h.assertTrue(!construction.insert(5, stack(Kind.MINING_SPEED, 1)) && construction.speedPercent() == 300
                && construction.miningFe(200) == 400, "Wrong speed cap or fee");
        for (Kind kind : Kind.values())
            if (kind.pitOnly) h.assertTrue(!construction.insert(5, stack(kind, 1)), "Pit-only module installed in construction");
        var pit = new StationModules(true, () -> {});
        var spare = stack(Kind.DISCARD_FILTER, 1);
        var stock = stack(Kind.MINING_SPEED, 3);
        h.assertTrue(pit.insert(4, stock) && stock.getCount() == 2 && pit.item(4).getCount() == 1, "Module slot admitted more than one");
        h.assertTrue(pit.insert(1, spare) && spare.isEmpty() && pit.item(1).getCount() == 1
                && pit.remove(1, true).isEmpty() && !pit.insert(1, stack(Kind.MASS_PELLET, 1))
                && !pit.insert(2, stack(Kind.MASS_PELLET, 1)), "Filter exclusion, lock or stack conservation failed");
        h.assertTrue(pit.insert(0, stack(Kind.ANTIGRAVITY, 1)) && pit.insert(2, stack(Kind.ORE_EXTRACTION, 1))
                && pit.antigravity() && pit.oresOnly() && !pit.converts(), "Different pit modules must coexist");
        h.assertTrue(pit.remove(1, false).is(modules.get(Kind.DISCARD_FILTER))
                && pit.insert(5, stack(Kind.MASS_PELLET, 1)) && pit.converts()
                && !pit.insert(3, stack(Kind.DISCARD_FILTER, 1)), "Replacement or symmetric exclusion failed");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void moduleSavePreservesSlotsAndBothFilterModes(GameTestHelper h) {
        var registries = h.getLevel().registryAccess();
        var pit = new StationModules(true, () -> {});
        var original = stack(Kind.MASS_PELLET, 1);
        var missing = ResourceLocation.fromNamespaceAndPath("missing_mod", "old_loot");
        var remembered = new DiscardFilter(false, Optional.of(List.of(ResourceLocation.withDefaultNamespace("dirt"), missing)),
                List.of(ResourceLocation.withDefaultNamespace("gold_ingot")));
        remembered.save(original);
        h.assertTrue(pit.insert(5, original), "Could not install filter");
        var root = new CompoundTag();
        var materialInventory = new CompoundTag();
        materialInventory.putInt("Size", 19);
        root.put("items", materialInventory);
        pit.save(registries, root);
        var restored = new StationModules(true, () -> {});
        restored.load(registries, root);
        var saved = restored.item(5);
        h.assertTrue(restored.item(0).isEmpty() && saved.is(modules.get(Kind.MASS_PELLET))
                && DiscardFilter.of(saved).equals(remembered) && root.get("items").equals(materialInventory),
                "Saved slot, old material table or filter contents changed");
        var namedDirt = new ItemStack(Items.DIRT);
        namedDirt.set(DataComponents.CUSTOM_NAME, Component.literal("Keep this"));
        h.assertTrue(restored.discards(new ItemStack(Items.DIRT)) && !restored.discards(namedDirt)
                && remembered.mode(true).discards(new ItemStack(Items.DIRT))
                && !remembered.mode(true).discards(new ItemStack(Items.GOLD_INGOT))
                && !new DiscardFilter(true, Optional.empty(), List.of(missing)).discards(new ItemStack(Items.STONE)),
                "Filter incorrectly discarded a kept, named or missing-mod-protected item");
        restored.load(registries, new CompoundTag());
        h.assertTrue(restored.item(5).isEmpty() && !restored.converts(), "Legacy save without modules must start empty");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void defaultModuleDiscardTagProtectsValuables(GameTestHelper h) {
        var pit = new StationModules(true, () -> {});
        h.assertTrue(pit.insert(0, stack(Kind.DISCARD_FILTER, 1))
                && pit.discards(new ItemStack(Items.COBBLESTONE)) && pit.discards(new ItemStack(Items.DEEPSLATE))
                && !pit.discards(new ItemStack(Items.DIAMOND_ORE)), "Original default discard tag missing or too broad");
        var installed = pit.remove(0, false);
        DiscardFilter.DEFAULT.clear().save(installed);
        h.assertTrue(pit.insert(0, installed) && !pit.discards(new ItemStack(Items.COBBLESTONE)),
                "An explicitly cleared blacklist reverted to the default tag");
        h.succeed();
    }
}
