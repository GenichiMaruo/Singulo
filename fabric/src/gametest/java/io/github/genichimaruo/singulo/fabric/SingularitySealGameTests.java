package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlock;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity.Phase;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class SingularitySealGameTests implements FabricGameTest, ModInitializer {
    private static SealedContainerBlock block;
    @Override public void onInitialize() {
        block = SealedContainers.registerTierFourIsolated();
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("singularity_key"), new SinguloItem(new Item.Properties().rarity(Rarity.EPIC), 5, false));
        // Hawking condensate is owned by the isolated Penrose initializer. Set its default
        // after registration without changing the shared factory or individual loot stacks.
        DefaultItemComponentEvents.MODIFY.register(context -> context.modify(item("hawking_condensate"),
                components -> components.set(DataComponents.RARITY, Rarity.EPIC)));
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(name)).orElseThrow();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void singularitySealUsesOriginalItemDefaultsAndLampPlacement(GameTestHelper h) {
        for (String name : new String[]{"sealed_record", "jet_condensate", "hawking_condensate", "exotic_matter",
                "crystal_memory", "dimensional_pocket", "singularity_key"}) {
            int stage = switch (name) {
                case "crystal_memory" -> 1;
                case "exotic_matter" -> 4;
                default -> 5;
            };
            var stack = new ItemStack(item(name));
            var rarity = stage == 5 ? Rarity.EPIC : stage == 4 ? Rarity.RARE : Rarity.COMMON;
            h.assertTrue(stack.getItem() instanceof SinguloItem ingredient && ingredient.stage() == stage
                    && stack.getRarity() == rarity && stack.getMaxStackSize() == (name.equals("dimensional_pocket") ? 1 : 64),
                    "Incorrect default components or stage for " + name);
        }
        var lamp = BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id("ruin_lamp_crimson")).orElseThrow();
        var stack = new ItemStack(item("ruin_lamp_crimson"), 2);
        var actual = new ArrayList<Component>();
        stack.getItem().appendHoverText(stack, Item.TooltipContext.EMPTY, actual, TooltipFlag.NORMAL);
        var expected = new ArrayList<Component>();
        SinguloItem.addStageLine(expected, 1);
        h.assertTrue(lamp.asItem() == stack.getItem() && stack.getRarity() == Rarity.COMMON
                && stack.getMaxStackSize() == 64 && actual.equals(expected), "Crimson lamp stage or identity mismatch");
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var floor = h.absolutePos(new BlockPos(2, 1, 2));
        h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        player.setPos(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 2.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
        var result = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        h.assertTrue(result.consumesAction() && h.getLevel().getBlockState(floor.above()).is(lamp)
                && stack.getCount() == 1, "Stage one must allow ordinary survival placement of one lamp");
        h.succeed();
    }

    @GameTest(template=EMPTY_STRUCTURE, timeoutTicks=180)
    public void singularitySealConsumesCorrectKeyAndPreservesStoredItems(GameTestHelper h) {
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(2,2,2));
        level.setBlockAndUpdate(pos,block.defaultBlockState());
        var player=h.makeMockPlayer(GameType.SURVIVAL);
        var container=(SealedContainerBlockEntity)level.getBlockEntity(pos);
        var key=new ItemStack(SealedContainerBlockEntity.keyItem(4),2);
        var quantum=new ItemStack(SealedContainerBlockEntity.keyItem(2));
        container.setItem(3,new ItemStack(Items.IRON_INGOT,7));
        player.setShiftKeyDown(true);
        container.interact(player,key);
        h.assertTrue(container.phase()==Phase.SEALING && key.getCount()==1,"Survival sealing pays exactly one singularity key");
        h.startSequence().thenIdle(54).thenExecute(() -> {
            h.assertTrue(container.phase()==Phase.SEALED,"Stored-item seal must complete");
            container.interact(player,quantum);
            h.assertTrue(container.phase()==Phase.SEALED && quantum.getCount()==1,"Wrong tier must not open or consume");
            player.setShiftKeyDown(false);
            container.interact(player,key);
            h.assertTrue(container.phase()==Phase.UNSEALING && key.isEmpty(),"Correct original key must start opening and consume once");
            var snapshot=container.saveWithoutMetadata(level.registryAccess());
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos,block.defaultBlockState());
            level.getBlockEntity(pos).loadWithComponents(snapshot,level.registryAccess());
        }).thenIdle(93).thenExecute(() -> {
            var restored=(SealedContainerBlockEntity)level.getBlockEntity(pos);
            var item=restored.getItem(3);
            h.assertTrue(restored.getType()==SealedContainers.TYPE && restored.tier()==4 && restored.phase()==Phase.OPEN
                    && item.is(Items.IRON_INGOT) && item.getCount()==7 && !restored.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"),
                    "Original shared identity, paid phase and non-generated inventory must survive reload");
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 160)
    public void singularitySealChecksLootAvailabilityAcrossRestart(GameTestHelper h) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var pos = phase.equals("standard") ? h.absolutePos(new BlockPos(2, 2, 2)) : new BlockPos(169, -57, 169);
        level.getChunkAt(pos);
        var key = ResourceKey.create(Registries.LOOT_TABLE, SinguloFabric.id("sealed/tier_4"));
        var registries = level.getServer().reloadableRegistries();
        if (Boolean.getBoolean("singulo.fabric.tierFourLoot")) {
            var table = registries.get().registryOrThrow(Registries.LOOT_TABLE).getOptional(key).orElseThrow();
            checkOriginalLoot(h, pos, table, phase);
            return;
        }
        h.assertTrue(registries.get().registryOrThrow(Registries.LOOT_TABLE).getOptional(key).isEmpty()
                && registries.getLootTable(key) == LootTable.EMPTY, "Expected missing tier four and vanilla empty fallback");
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX(), pos.getY(), pos.getZ() + 1.5);
        var held = new ItemStack(SealedContainerBlockEntity.keyItem(4), 2);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            var box = (SealedContainerBlockEntity) level.getBlockEntity(pos);
            var authored = new CompoundTag();
            authored.putInt("Loot", 1); // Both original antechamber containers have only this tag.
            box.loadWithComponents(authored, level.registryAccess());
            box.interact(player, held);
            h.assertTrue(box.phase() == Phase.SEALED && held.getCount() == 2
                    && box.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"),
                    "Missing definition must not charge a fresh key or clear pending loot");

            // Existing save after payment, with the table lost during the countdown.
            var paid = box.saveWithoutMetadata(level.registryAccess());
            paid.putString("Phase", "UNSEALING");
            paid.putLong("PhaseStart", -SealedContainerBlockEntity.UNSEAL_TICKS);
            box.loadWithComponents(paid, level.registryAccess());
            box.setChanged();
        }
        var restored = (SealedContainerBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(restored != null && restored.tier() == 4 && restored.phase() == Phase.UNSEALING,
                "Missing paid tier-four container");
        for (int i = 0; i < 2; ++i) {
            SealedContainerBlockEntity.serverTick(level, pos, level.getBlockState(pos), restored);
            restored.interact(player, held);
            var saved = restored.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(restored.phase() == Phase.UNSEALING && saved.getBoolean("Loot")
                    && saved.getLong("PhaseStart") == -SealedContainerBlockEntity.UNSEAL_TICKS
                    && held.getCount() == 2 && restored.isEmpty() && !restored.stillValid(player)
                    && !restored.canPlaceItem(0, held) && restored.createMenu(1, player.getInventory(), player) == null,
                    "A paid unresolved seal must remain inaccessible and retry without charging again");
        }
        h.succeed();
    }

    private static void checkOriginalLoot(GameTestHelper h, BlockPos pos, LootTable table, String phase) {
        var level = h.getLevel();
        var snapshot = SinguloFabric.id("test/tier_four_after_withdrawal");
        var storage = level.getServer().getCommandStorage();
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX(), pos.getY(), pos.getZ() + 1.5);
        var key = new ItemStack(SealedContainerBlockEntity.keyItem(4), 2);
        if (phase.equals("reopen")) {
            var box = (SealedContainerBlockEntity) level.getBlockEntity(pos);
            var saved = storage.get(snapshot);
            h.assertTrue(box != null && box.tier() == 4 && box.phase() == Phase.OPEN && !box.isEmpty()
                    && box.getItem(0).isEmpty() && !saved.getBoolean("Loot")
                    && saved.equals(box.saveWithoutMetadata(level.registryAccess())),
                    "Reopen must read the original world and preserve every slot after withdrawal");
            box.interact(player, key);
            SealedContainerBlockEntity.serverTick(level, pos, level.getBlockState(pos), box);
            h.assertTrue(key.getCount() == 2 && saved.equals(box.saveWithoutMetadata(level.registryAccess())),
                    "An open seal must not charge or restore the withdrawn record after restart");
            h.succeed();
            return;
        }

        // Probe the registered table with private seeded RNGs. No sampled stacks enter the world.
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .create(LootContextParamSets.CHEST);
        var materials = new HashSet<Item>();
        int pockets = 0;
        for (long seed = 1; seed <= 64; seed++) {
            var sample = table.getRandomItems(params, seed);
            checkRoll(h, sample);
            materials.add(sample.get(1).getItem());
            materials.add(sample.get(2).getItem());
            if (sample.size() == 5) pockets++;
        }
        h.assertTrue(pockets > 0 && pockets < 64 && materials.equals(Set.of(item("jet_condensate"),
                item("hawking_condensate"), item("exotic_matter"), item("crystal_memory"))),
                "The original table must resolve all four materials and both optional pocket outcomes");

        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var box = (SealedContainerBlockEntity) level.getBlockEntity(pos);
        var authored = new CompoundTag();
        authored.putInt("Loot", 1);
        box.loadWithComponents(authored, level.registryAccess());
        var wrong = new ItemStack(SealedContainerBlockEntity.keyItem(2));
        box.interact(player, wrong);
        h.assertTrue(box.phase() == Phase.SEALED && wrong.getCount() == 1 && box.isEmpty(), "Wrong key opened tier four");
        box.interact(player, key);
        box.interact(player, key);
        h.assertTrue(key.getCount() == 1 && box.phase() == Phase.UNSEALING && box.isEmpty()
                && box.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"), "Charge once without early loot");
        h.runAfterDelay(SealedContainerBlockEntity.UNSEAL_TICKS + 2, () -> {
            // A persistence fixture can be outside the ticking area of the test structure.
            SealedContainerBlockEntity.serverTick(level, pos, level.getBlockState(pos), box);
            h.assertTrue(box.phase() == Phase.OPEN && !box.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"),
                    "The paid seal did not settle at the end of the countdown");
            var roll = new ArrayList<ItemStack>();
            for (int i = 0; i < box.getContainerSize(); i++) {
                if (box.getItem(i).isEmpty()) continue;
                h.assertTrue(i == roll.size(), "Expected contiguous authored slots");
                roll.add(box.getItem(i));
            }
            checkRoll(h, roll);
            SinguloFabric.LOGGER.info("Tier-four survival roll: {}", roll);
            h.assertTrue(box.removeItem(0, 1).is(item("sealed_record")), "Could not withdraw guaranteed record");
            var after = box.saveWithoutMetadata(level.registryAccess());
            box.interact(player, key);
            SealedContainerBlockEntity.serverTick(level, pos, level.getBlockState(pos), box);
            h.assertTrue(key.getCount() == 1 && after.equals(box.saveWithoutMetadata(level.registryAccess())),
                    "Repeat interaction must preserve all slots without another charge");
            if (phase.equals("seed")) storage.set(snapshot, after);
            h.succeed();
        });
    }

    private static void checkRoll(GameTestHelper h, List<ItemStack> stacks) {
        h.assertTrue(stacks.size() == 4 || stacks.size() == 5, "Unexpected tier-four roll length");
        h.assertTrue(stacks.getFirst().is(item("sealed_record")) && stacks.getFirst().getCount() == 1,
                "Expected one sealed record");
        for (int i = 1; i <= 2; i++) {
            var stack = stacks.get(i);
            int n = stack.getCount();
            h.assertTrue((stack.is(item("jet_condensate")) && n >= 1 && n <= 2)
                    || (stack.is(item("hawking_condensate")) && n == 1)
                    || (stack.is(item("exotic_matter")) && n >= 2 && n <= 4)
                    || (stack.is(item("crystal_memory")) && n >= 2 && n <= 3), "Unexpected material roll " + stack);
        }
        if (stacks.size() == 5) {
            h.assertTrue(stacks.get(3).is(item("dimensional_pocket")) && stacks.get(3).getCount() == 1,
                    "Only the optional pocket may precede the lamps");
        }
        var lamps = stacks.getLast();
        h.assertTrue(lamps.is(item("ruin_lamp_crimson")) && lamps.getCount() >= 2 && lamps.getCount() <= 4,
                "Expected two to four crimson lamps");
    }
}
