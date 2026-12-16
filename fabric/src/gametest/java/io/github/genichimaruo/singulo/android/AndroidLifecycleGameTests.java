package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.Level;

public final class AndroidLifecycleGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void androidOriginalPrintAndHomeSurviveSavedState(GameTestHelper h) throws IOException {
        var initial = new AndroidLifecycle(2800);
        var home = GlobalPos.of(Level.NETHER, new BlockPos(4, 12, 7));
        initial.startFacilityPrint(home);
        initial.skipPrinting(29);
        initial.setCharge(1987, 2800);
        initial.markFactory(true);
        initial.jamFor(80);
        initial.jamFor(10);
        var saved = serialized(initial);
        h.assertTrue(saved.getInt("print") == 29 && saved.getInt("charge") == 1987 && saved.getInt("jam_ticks") == 80
                && saved.getBoolean("facility_spawned") && saved.getString("home_dimension").equals("minecraft:the_nether"),
                "Original NBT lost partial printing, origin, home dimension, or charge");
        var reopened = new AndroidLifecycle(2800);
        reopened.load(saved, Level.OVERWORLD, 2800);
        h.assertTrue(!reopened.printed() && reopened.facilitySpawned() && reopened.factoryMade() && reopened.prototype()
                && reopened.jammed() && reopened.localHome(Level.OVERWORLD) == null
                && home.pos().equals(reopened.localHome(Level.NETHER)),
                "Saved Android reattached to a same-coordinate station in the wrong dimension");
        for (int i = 1; i <= 80; i++) reopened.advanceJam(i, false);
        h.assertTrue(!reopened.jammed(), "Saved temporary jam did not expire");
        for (int i = 0; i < 30; i++) h.assertTrue(!reopened.advancePrinting(), "Print completed before the original 60 ticks");
        h.assertTrue(reopened.advancePrinting() && reopened.printed() && !reopened.advancePrinting(),
                "Expected one completion exactly at tick 60");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidLegacyOwnerAndVariantIdsNeverSubstitute(GameTestHelper h) throws IOException {
        var original = new CompoundTag();
        var pos = new BlockPos(15, 9, -32);
        UUID owner = UUID.randomUUID();
        UUID jammer = UUID.randomUUID();
        original.put("home", NbtUtils.writeBlockPos(pos));
        original.putBoolean("guard", true);
        original.putUUID("owner", owner);
        original.putUUID("jammed_by", jammer);
        var restored = new AndroidLifecycle(2800);
        restored.load(original, Level.OVERWORLD, 2800);
        h.assertTrue(restored.guard() && owner.equals(restored.owner()) && pos.equals(restored.unresolvedHome())
                && restored.localHome(Level.OVERWORLD) == null, "Legacy owned station link was guessed without its UUID evidence");
        restored.advanceJam(20, false);
        restored.advanceJam(40, true);
        restored.advanceJam(60, false);
        restored.advanceJam(80, false);
        h.assertTrue(restored.jammed(), "Boss jam ended before three missing checks");
        restored.advanceJam(100, false);
        h.assertTrue(!restored.jammed(), "Boss jam did not release after three missing checks");
        var saved = serialized(restored);
        h.assertTrue(owner.equals(saved.getUUID("owner")) && !saved.contains("home_dimension")
                && NbtUtils.readBlockPos(saved, "home").orElseThrow().equals(pos), "An unresolved home was lost or rewritten");
        h.assertTrue(Arrays.stream(RuinAndroidKind.values()).map(v -> v.entityId.getPath()).toList()
                .equals(List.of("blade_android", "whip_android", "saber_android"))
                && RuinAndroidKind.byId("invalid") == null, "Fabricator IDs or original ordering changed");
        for (var variant : RuinAndroidKind.values()) {
            h.assertTrue(variant.memoryId.equals(SinguloFabric.id("android_memory_" + variant.id))
                    && BuiltInRegistries.ENTITY_TYPE.containsKey(variant.entityId),
                    "The isolated full variant binding used the wrong type or memory ID");
        }
        h.succeed();
    }

    private static CompoundTag serialized(AndroidLifecycle lifecycle) throws IOException {
        CompoundTag data = new CompoundTag();
        lifecycle.save(data);
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(data, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), NbtAccounter.unlimitedHeap());
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ruinDesignMemoryPersistsAndRequiresOriginalKitTiers(GameTestHelper h) {
        var registry = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        var lookup = h.getLevel().registryAccess();
        for (RuinAndroidKind kind : RuinAndroidKind.values()) {
            var item = registry.get(kind.memoryId);
            var memory = new net.minecraft.world.item.ItemStack(item);
            h.assertTrue(io.github.genichimaruo.singulo.fabric.RuinAndroidMemories.kindOf(memory) == kind
                            && AndroidUpgrades.of(memory).isNone() && memory.getMaxStackSize() == 64,
                    "Original ruin memory does not match its variant and base stack");
            var baseKit = new net.minecraft.world.item.ItemStack(registry.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id(AndroidUpgrades.KIT)));
            h.assertTrue(AndroidUpgrades.kitFits(memory, baseKit) && AndroidUpgrades.KIT.equals(AndroidUpgrades.kitFor(0)),
                    "Base memory accepted the wrong kit");
            var tierThree = new AndroidUpgrades(1, 0, 0, 2);
            AndroidUpgrades.set(memory, tierThree);
            var restored = net.minecraft.world.item.ItemStack.parse(lookup, memory.save(lookup)).orElseThrow();
            h.assertTrue(AndroidUpgrades.of(restored).equals(tierThree)
                            && AndroidUpgrades.IMPROVED_KIT.equals(AndroidUpgrades.kitFor(tierThree.tier()))
                            && !AndroidUpgrades.kitFits(restored, baseKit) && !tierThree.canRaise(AndroidUpgrades.WEAPON, kind),
                    "Saved component lost tier, original kit requirement, or weapon cap");
            AndroidUpgrades.set(restored, tierThree.raise(AndroidUpgrades.HEALTH));
            h.assertTrue(AndroidUpgrades.COLLAPSAR_KIT.equals(AndroidUpgrades.kitFor(AndroidUpgrades.of(restored).tier()))
                            && !AndroidUpgrades.kitFits(restored, baseKit),
                    "A fourth improvement did not require the original high-tier kit");
            AndroidUpgrades.set(restored, AndroidUpgrades.NONE);
            h.assertTrue(!restored.has(io.github.genichimaruo.singulo.fabric.RuinAndroidMemories.UPGRADES)
                            && net.minecraft.world.item.ItemStack.isSameItemSameComponents(restored, new net.minecraft.world.item.ItemStack(item)),
                    "Cleared upgrade component did not restore stack identity");
        }
        h.succeed();
    }
}
