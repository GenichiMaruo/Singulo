package io.github.genichimaruo.singulo;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.item.HandbookItem;
import io.github.genichimaruo.singulo.item.UsesData;
import io.github.genichimaruo.singulo.item.UsesItem;
import io.github.genichimaruo.singulo.platform.ConfigFiles;
import io.github.genichimaruo.singulo.platform.EntityData;
import io.github.genichimaruo.singulo.platform.LegacyConfigChecks;
import io.github.genichimaruo.singulo.platform.RecipeConditions;
import io.github.genichimaruo.singulo.platform.common.ModConfigSpec;
import io.github.genichimaruo.singulo.registry.LegacyIds;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloCreativeTab;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import io.github.genichimaruo.singulo.wormhole.UnstableMouthItem;
import io.github.genichimaruo.singulo.wormhole.WormholeData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Properties;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ShulkerBoxSlot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.AABB;

public final class PlatformGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void liveContent(GameTestHelper h) throws IOException {
        var ids = new TreeSet<String>();
        for (var registry : BuiltInRegistries.REGISTRY) {
            for (var id : registry.keySet()) {
                if (id.getNamespace().equals("singulo")) ids.add(registry.key().location() + "\t" + id);
            }
        }
        var recipes = h.getLevel().getRecipeManager().getRecipes().stream()
                .map(r -> r.id()).filter(id -> id.getNamespace().equals("singulo")).toList();
        var advancements = h.getLevel().getServer().getAdvancements().getAllAdvancements().stream()
                .map(r -> r.id()).filter(id -> id.getNamespace().equals("singulo")).toList();
        recipes.forEach(id -> ids.add("minecraft:recipe\t" + id));
        advancements.forEach(id -> ids.add("minecraft:advancement\t" + id));
        Path report = Path.of("../reports/rc2/registry.tsv");
        Files.createDirectories(report.getParent());
        Files.write(report, ids);
        long blocks = ids.stream().filter(key -> key.startsWith("minecraft:block\t")).count();
        long menus = ids.stream().filter(key -> key.startsWith("minecraft:menu\t")).count();
        h.assertTrue(blocks == 344, "Wrong number of registered blocks: " + blocks);
        h.assertTrue(menus == 32, "Wrong number of registered menus: " + menus);
        h.assertTrue(recipes.size() == 673, "Expected 675 recipes less two Mekanism recipes, found " + recipes.size());
        h.assertTrue(advancements.size() == 80, "Wrong number of advancements: " + advancements.size());
        h.assertTrue(ServerConfig.SPEC.isLoaded(), "Server configuration was not loaded");
        h.assertTrue(BuiltInRegistries.CREATIVE_MODE_TAB.get(Singulo.id("singulo"))
                == SinguloCreativeTab.MAIN.get(), "Lost prototype creative tab");
        for (String oldMenu : java.util.List.of("cosmic_muon_collector", "fluid_pump")) {
            h.assertTrue(BuiltInRegistries.MENU.get(Singulo.id(oldMenu))
                    == SinguloMenus.DEVICE.get(), "Lost prototype menu " + oldMenu);
        }
        LegacyIds.ITEMS.forEach((oldName, newName) -> h.assertTrue(
                BuiltInRegistries.ITEM.get(Singulo.id(oldName)) == BuiltInRegistries.ITEM.get(Singulo.id(newName)),
                "Lost item alias " + oldName));
        LegacyIds.BLOCKS.forEach((oldName, newName) -> h.assertTrue(
                BuiltInRegistries.BLOCK.get(Singulo.id(oldName)) == BuiltInRegistries.BLOCK.get(Singulo.id(newName)),
                "Lost block alias " + oldName));
        LegacyIds.BLOCK_ENTITIES.forEach((oldName, newName) -> h.assertTrue(
                BuiltInRegistries.BLOCK_ENTITY_TYPE.get(Singulo.id(oldName)) == BuiltInRegistries.BLOCK_ENTITY_TYPE.get(Singulo.id(newName)),
                "Lost block entity alias " + oldName));
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void creativeTabPreservesOrderAndHidesUnavailableUpgrades(GameTestHelper h) {
        var tab = SinguloCreativeTab.MAIN.get();
        var level = h.getLevel();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess()));
        var unavailable = java.util.Set.of("android_gas_tank_upgrade", "android_dual_tank_upgrade");
        var expected = SinguloItems.TAB_ORDER.stream().map(item -> item.getId())
                .filter(id -> !unavailable.contains(id.getPath())).toList();
        var displayed = tab.getDisplayItems().stream().map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem())).toList();
        h.assertTrue(expected.contains(Singulo.id("handbook")) && expected.size() + 2 == SinguloItems.TAB_ORDER.size(),
                "Missing handbook or Mekanism upgrade definitions");
        h.assertTrue(displayed.equals(expected), "Creative tab entries or order changed");
        WorkshopStorageGameTests.connectChemicalProvider(h);
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess()));
        h.assertTrue(tab.getDisplayItems().stream().map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem())).toList()
                .equals(SinguloItems.TAB_ORDER.stream().map(item -> item.getId()).toList()),
                "Provider-dependent Android upgrades missing");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void handbookGrantSurvivesAnUpgrade(GameTestHelper h) {
        var oldPlayer = h.makeMockPlayer(GameType.SURVIVAL);
        oldPlayer.setAttached(EntityData.HANDBOOK_GIVEN, true);
        HandbookItem.onLogin(oldPlayer);
        h.assertTrue(oldPlayer.getInventory().countItem(SinguloItems.HANDBOOK.get()) == 0,
                "A returning player received another handbook");
        var newPlayer = h.makeMockPlayer(GameType.SURVIVAL);
        HandbookItem.onLogin(newPlayer);
        HandbookItem.onLogin(newPlayer);
        h.assertTrue(newPlayer.getInventory().countItem(SinguloItems.HANDBOOK.get()) == 1
                && newPlayer.getAttachedOrElse(EntityData.HANDBOOK_GIVEN, false), "First join did not grant exactly one book");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void stackAwareRules(GameTestHelper h) {
        var catalyst = BuiltInRegistries.ITEM.stream().filter(i -> i instanceof UsesItem u && u.isCatalyst())
                .findFirst().orElseThrow().getDefaultInstance();
        h.assertTrue(catalyst.getMaxStackSize() == UsesItem.CATALYST_STACK, "Fresh catalyst cannot stack");
        catalyst.set(SinguloComponents.USES.get(), new UsesData(1, 10, 0));
        h.assertTrue(catalyst.getMaxStackSize() == 1, "Used catalyst can stack");
        var blueprint = new ItemStack(SinguloItems.BLUEPRINT_RUIN_PANELS.get());
        h.assertTrue(ItemStack.matches(blueprint, blueprint.getRecipeRemainder()), "Crafting consumed blueprint");
        var slot = new ShulkerBoxSlot(new SimpleContainer(1), 0, 0, 0);
        var box = new ShulkerBoxBlockEntity(BlockPos.ZERO, Blocks.SHULKER_BOX.defaultBlockState());
        var vault = new ItemStack(SinguloBlocks.HORIZON_VAULT.get());
        h.assertTrue(slot.mayPlace(vault), "Empty vault rejected");
        vault.set(SinguloComponents.VAULT_COUNT.get(), 7500L);
        h.assertFalse(slot.mayPlace(vault), "Packed vault can go into a shulker");
        h.assertFalse(box.canPlaceItemThroughFace(0, vault, Direction.UP), "Hopper can nest a vault");
        h.assertTrue(new BundleContents.Mutable(BundleContents.EMPTY).tryInsert(vault) == 0, "Packed vault can go into a bundle");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void droppedMouthExpires(GameTestHelper h) {
        var level = h.getLevel();
        var pair = UnstableMouthItem.createPair(level);
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var first = new ItemEntity(level, pos.getX(), pos.getY(), pos.getZ(), pair[0]);
        var second = new ItemEntity(level, pos.getX(), pos.getY(), pos.getZ(), pair[1]);
        second.getItem().set(SinguloComponents.WORMHOLE.get(),
                new WormholeData(12L, level.getGameTime() - UnstableMouthItem.LIFETIME));
        first.tick();
        second.tick();
        h.assertTrue(!first.isRemoved() && second.isRemoved(), "Drop expiry is not stack specific");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void customPackConditionsAndComponents(GameTestHelper h) {
        var raw = JsonParser.parseString("""
                {
                  "type": "singulo:machine",
                  "fabric:load_conditions": {"condition": "fabric:true"},
                  "neoforge:conditions": [{"type": "neoforge:and", "values": [
                    {"type": "neoforge:item_exists", "item": "singulo:handbook"},
                    {"type": "neoforge:not", "value": {"type": "neoforge:false"}},
                    {"type": "neoforge:or", "values": [
                      {"type": "neoforge:mod_loaded", "modid": "singulo"},
                      {"type": "neoforge:false"}]}]}],
                  "ingredients": [{"ingredient": {"type": "neoforge:components",
                    "items": ["minecraft:oak_planks", "minecraft:birch_planks"],
                    "components": {"minecraft:repair_cost": 7}}}]
                }
                """).getAsJsonObject();
        h.assertTrue(RecipeConditions.needsConversion(ResourceLocation.parse("addon:recipe"), raw),
                "Addon namespace was skipped");
        var result = RecipeConditions.translate(raw);
        var registries = h.getLevel().registryAccess();
        var conditions = result.getAsJsonArray("fabric:load_conditions");
        h.assertTrue(raw.has("neoforge:conditions") && !result.has("neoforge:conditions") && conditions.size() == 2
                && ResourceCondition.CONDITION_CODEC.parse(JsonOps.INSTANCE, conditions).getOrThrow().test(registries),
                "Condition translation changed the source or lost a condition");
        var json = result.getAsJsonArray("ingredients").get(0).getAsJsonObject().getAsJsonObject("ingredient");
        var ops = registries.createSerializationContext(JsonOps.INSTANCE);
        var loose = Ingredient.CODEC_NONEMPTY.parse(ops, json).getOrThrow();
        json.addProperty("strict", true);
        json.addProperty("items", "#minecraft:planks");
        var strict = Ingredient.CODEC_NONEMPTY.parse(ops, json).getOrThrow();
        var plank = new ItemStack(Items.BIRCH_PLANKS);
        h.assertTrue(!loose.test(plank) && !strict.test(plank), "Missing component accepted");
        plank.set(DataComponents.REPAIR_COST, 7);
        h.assertTrue(loose.test(plank) && strict.test(plank) && loose.getItems().length == 2,
                "Item list or tag with required components did not match");
        plank.set(DataComponents.CUSTOM_NAME, Component.literal("extra"));
        h.assertTrue(loose.test(plank) && !strict.test(plank), "Strict ingredient accepted extra components");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void invalidTomlValueKeepsOtherStartupSettingsAndLastGoodReload(GameTestHelper h) throws IOException {
        var file = Files.createTempFile(Path.of("."), "config-recovery", ".toml");
        var builder = new ModConfigSpec.Builder();
        var separate = builder.define("separate", false);
        builder.push("transport");
        var rate = builder.defineInRange("rate", 7, 1, 100);
        var limit = builder.defineInRange("limit", 50L, 2L, Long.MAX_VALUE);
        var factor = builder.defineInRange("factor", 1.0, 0.0, 10.0);
        var enabled = builder.define("enabled", true);
        var mode = builder.defineInList("mode", "north", java.util.List.of("north", "south"));
        builder.pop();
        var spec = builder.build();
        String bad = """
                separate = true
                [transport]
                rate = 222
                limit = -1
                factor = 100.0
                enabled = false
                mode = "invalid"
                """;
        try {
            Files.writeString(file, bad);
            h.assertTrue(spec.load(file, new Properties()) && separate.get() && !enabled.get()
                            && rate.get() == 100 && limit.get() == 2L && factor.get() == 10.0 && mode.get().equals("north"),
                    "Invalid setting lost unrelated startup values or bypassed the declared range");
            spec.save();
            h.assertTrue(Files.readString(file).equals(bad), "Migration overwrote a damaged user config");
            Files.writeString(file, "[transport]\nrate = 66\nlimit = 9223372036854775806\n");
            h.assertTrue(spec.load(file, new Properties()) && rate.get() == 66 && limit.get() == Long.MAX_VALUE - 1,
                    "Could not apply a repaired file or lost precision");
            String good = spec.snapshot();
            Files.writeString(file, bad);
            h.assertTrue(!spec.load(file, new Properties()) && spec.snapshot().equals(good),
                    "An invalid reload partially changed a live world");
            spec.reset();
            String scalar = "separate = true\ntransport = false\n";
            Files.writeString(file, scalar);
            h.assertTrue(spec.load(file, new Properties()) && separate.get() && rate.get() == 7,
                    "A damaged section discarded another section");
            spec.save();
            h.assertTrue(Files.readString(file).equals(scalar), "Overwrote a damaged TOML section");
            spec.reset();
            Files.writeString(file, """
                    [transport]
                    rate = "45"
                    factor = "2.0"
                    enabled = "FaLsE"
                    limit = 75
                    """);
            h.assertTrue(spec.load(file, new Properties()) && rate.get() == 7 && factor.get() == 1.0
                            && !enabled.get() && limit.get() == 75L,
                    "Quoted numbers or mixed-case boolean differ from the NeoForge config spec");
            spec.reset();
            Files.delete(file);
            var legacy = new Properties();
            legacy.setProperty("transport.rate", "45");
            legacy.setProperty("transport.factor", "2.0");
            h.assertTrue(spec.load(file, legacy) && rate.get() == 45 && factor.get() == 2.0,
                    "Legacy property strings were incorrectly handled as typed TOML");
        } finally {
            Files.deleteIfExists(file);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void liveTomlRetainsValuesDuringReplacementAndUsesNumericRanges(GameTestHelper h) throws IOException {
        var file = Files.createTempFile(Path.of("."), "config-reload", ".toml");
        var builder = new ModConfigSpec.Builder();
        var rate = builder.defineInRange("rate", 7, 1, 100);
        var limit = builder.defineInRange("limit", 50L, 1L, 500L);
        var spec = builder.build();
        try {
            Files.writeString(file, "rate = 36\nlimit = 63\n");
            h.assertTrue(spec.load(file, new Properties()), "Initial configuration failed");
            String good = spec.snapshot();
            for (String edit : java.util.List.of("", " \n\t", "rate = 100.5\n", "limit = 500.5\n")) {
                Files.writeString(file, edit);
                h.assertTrue(!spec.load(file, new Properties()) && spec.snapshot().equals(good),
                        "Empty edit or out-of-range number replaced the active settings");
                spec.save();
                h.assertTrue(Files.readString(file).equals(edit), "A pending edit was overwritten");
            }
            Files.writeString(file, "rate = 37.9\nlimit = 64.125\n");
            h.assertTrue(spec.load(file, new Properties()) && rate.get() == 37 && limit.get() == 64,
                    "Typed TOML numbers were not converted like NeoForge's integer settings");
        } finally {
            Files.deleteIfExists(file);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tomlAndNetworkSnapshot(GameTestHelper h) throws IOException {
        var folder = Files.createTempDirectory(Path.of("."), "config-test");
        var file = folder.resolve("test.toml");
        var builder = new ModConfigSpec.Builder();
        builder.push("transport");
        var rate = builder.defineInRange("rate", 7, 1, 100);
        var enabled = builder.define("enabled", true);
        builder.pop();
        var spec = builder.build();
        try {
            LegacyConfigChecks.ruins(h, folder);
            var old = new Properties();
            old.setProperty("transport.rate", "42");
            h.assertTrue(spec.load(file, old) && rate.get() == 42, "Old properties lost");
            Files.writeString(file, "[transport]\nrate = 12\nenabled = false\nunknownKey = 199\n");
            h.assertTrue(spec.load(file, old) && rate.get() == 12 && !enabled.get(), "TOML lost priority over old values");
            rate.set(77);
            rate.save();
            h.assertTrue(Files.readString(file).contains("unknownKey"), "Unrelated user configuration overwritten");
            String packet = spec.snapshot();
            h.assertFalse(packet.contains("unknownKey"), "Private settings leaked into client sync");
            spec.reset();
            spec.receive(packet);
            h.assertTrue(rate.get() == 77 && !enabled.get(), "Balance snapshot did not round-trip");
            h.succeed();
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(folder);
        }
    }

    /** NeoForge registers this for its deferred eggs. Vanilla only covers eggs that exist at bootstrap. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void dispensersHatchEverySpawnEgg(GameTestHelper h) {
        var level = h.getLevel();
        var at = h.absolutePos(new BlockPos(3, 2, 3));
        var eggs = BuiltInRegistries.ITEM.stream().filter(item -> item instanceof SpawnEggItem
                && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("singulo")).toList();
        h.assertTrue(eggs.size() == 19, "Wrong number of spawn eggs: " + eggs.size());
        for (var egg : eggs) {
            level.setBlock(at, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST), 2);
            var dispenser = (DispenserBlockEntity) level.getBlockEntity(at);
            dispenser.setItem(0, new ItemStack(egg, 2));
            level.getBlockState(at).tick(level, at, level.random);
            var type = ((SpawnEggItem) egg).getType(new ItemStack(egg));
            var near = new AABB(at).inflate(3);
            h.assertTrue(level.getEntities(type, near, entity -> true).size() == 1, "Dispenser did not hatch " + egg);
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, near).isEmpty(), "Dispenser threw out " + egg);
            h.assertTrue(dispenser.getItem(0).getCount() == 1, "Dispenser did not use exactly one " + egg);
            level.getEntities(type, near, entity -> true).forEach(net.minecraft.world.entity.Entity::discard);
            dispenser.clearContent();
        }
        h.succeed();
    }

    /** When this fails, raise ConfigFiles.CHANNEL and then update the expected value. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void syncedLayoutMatchesTheJoinChannel(GameTestHelper h) throws ReflectiveOperationException {
        // Found by type: the field has another name in the production game.
        var items = Arrays.stream(SynchedEntityData.class.getDeclaredFields())
                .filter(field -> field.getType() == SynchedEntityData.DataItem[].class).findFirst().orElseThrow();
        items.setAccessible(true);
        var layout = new TreeSet<String>();
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals("singulo")) continue;
            var line = new StringBuilder(id.getPath());
            for (var item : (SynchedEntityData.DataItem<?>[]) items.get(type.create(h.getLevel()).getEntityData())) {
                line.append(' ').append(EntityDataSerializers.getSerializedId(item.getAccessor().serializer()));
            }
            layout.add(line.toString());
        }
        String actual = ConfigFiles.CHANNEL + " decor=" + RuinAndroid.DECOR_SLOTS + " entities=" + layout.size()
                + " data=" + Integer.toHexString(String.join("\n", layout).hashCode());
        h.assertTrue(actual.equals("balance_v3 decor=6 entities=34 data=3a6e6809"), "Synced data changed: " + actual);
        h.succeed();
    }
}
