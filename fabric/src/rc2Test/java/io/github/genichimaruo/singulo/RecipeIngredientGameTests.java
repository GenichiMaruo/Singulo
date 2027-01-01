package io.github.genichimaruo.singulo;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.genichimaruo.singulo.android.work.ItemCount;
import io.github.genichimaruo.singulo.platform.ComponentIngredient;
import io.github.genichimaruo.singulo.platform.RecipeConditions;
import io.github.genichimaruo.singulo.recipe.RecipePatches;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

public final class RecipeIngredientGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void conditionIdsDoNotCoerceNumbersOrBooleans(GameTestHelper h) {
        for (String condition : java.util.List.of(
                """
                {"type":"neoforge:tag_empty","tag":false}
                """,
                """
                {"type":"neoforge:not","value":{"type":"neoforge:item_exists","item":123}}
                """,
                """
                {"type":"neoforge:not","value":{"type":"neoforge:mod_loaded","modid":true}}
                """)) {
            var source = new JsonObject();
            var conditions = new com.google.gson.JsonArray();
            conditions.add(JsonParser.parseString(condition));
            source.add("neoforge:conditions", conditions);
            try {
                RecipeConditions.translate(source);
                h.fail("An invalid ID could enable a recipe: " + condition);
            } catch (IllegalArgumentException expected) {
                h.assertTrue(expected.getMessage().contains("string"), "Unexpected condition error " + expected);
            }
        }
        var quoted = JsonParser.parseString("""
                {"neoforge:conditions":[{"type":"neoforge:tag_empty","tag":"false"}]}
                """).getAsJsonObject();
        var translated = RecipeConditions.translate(quoted);
        h.assertTrue(translated.get("fabric:load_conditions").toString().contains("minecraft:false"),
                "A string resembling a boolean should remain a valid tag ID");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void neoIngredientListsRequireObjectsButDifferenceAllowsLists(GameTestHelper h) {
        for (String value : java.util.List.of(
                """
                {"type":"neoforge:intersection","children":[[{"item":"minecraft:stone"}]]}
                """,
                """
                {"type":"neoforge:difference","base":{"type":"neoforge:compound",
                 "children":[[],{"item":"minecraft:stone"}]},"subtracted":[]}
                """,
                """
                [{"type":"neoforge:block_tag","tag":"minecraft:convertable_to_mud"},[{"item":"minecraft:stone"}]]
                """)) {
            h.assertTrue(ItemCount.parse(value) == null, "Accepted a nested list as an ingredient object: " + value);
        }
        var valid = ItemCount.parse("""
                {"type":"neoforge:difference","base":[
                    {"type":"neoforge:compound","children":[[]],"ingredients":[{"item":"minecraft:stone"}]},
                    {"item":"minecraft:clay"}],"subtracted":[{"item":"minecraft:clay"}]}
                """);
        h.assertTrue(valid != null && valid.test(new ItemStack(Items.STONE)) && !valid.test(new ItemStack(Items.CLAY)),
                "Lost the compound alias or the list operands of a difference");
        var nativeIngredient = ItemCount.parse("""
                {"fabric:type":"fabric:any","ingredients":[[{"item":"minecraft:clay"},{"item":"minecraft:dirt"}]]}
                """);
        h.assertTrue(nativeIngredient != null && nativeIngredient.test(new ItemStack(Items.CLAY))
                        && nativeIngredient.test(new ItemStack(Items.DIRT)), "Restricted a native Fabric ingredient");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void invalidOverridesCannotFallBackToEarlierMaterials(GameTestHelper h) {
        var ops = h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        // Each override retains an item or tag from a lower pack after singulo:patch merging.
        for (String value : java.util.List.of(
                """
                {"item":"minecraft:stone","type":"neoforge:components","items":"singulo_test:absent","components":{}}
                """,
                """
                {"tag":"minecraft:planks","type":"neoforge:components","items":"minecraft:oak_planks"}
                """,
                """
                {"type":"neoforge:difference","base":{"item":"minecraft:stone"},
                 "subtracted":{"type":"neoforge:components","item":"minecraft:dirt","items":"minecraft:stone"}}
                """)) {
            var recipe = new JsonObject();
            recipe.add("ingredient", JsonParser.parseString(value));
            var converted = RecipeConditions.translate(recipe).get("ingredient");
            h.assertTrue(Ingredient.CODEC_NONEMPTY.parse(ops, converted).result().isEmpty()
                            && ItemCount.parse(value) == null,
                    "A malformed override fell back to the lower pack's material: " + value);
        }

        var block = JsonParser.parseString("""
                {"ingredient":{"item":"minecraft:stone","type":"neoforge:block_tag","tag":"minecraft:convertable_to_mud"}}
                """).getAsJsonObject();
        var converted = RecipeConditions.translate(block).get("ingredient");
        var valid = sent(h, Ingredient.CODEC_NONEMPTY.parse(ops, converted).getOrThrow());
        h.assertTrue(valid.test(new ItemStack(Items.DIRT)) && !valid.test(new ItemStack(Items.STONE))
                        && block.getAsJsonObject("ingredient").has("item"),
                "A valid block tag lost its type or modified its source");
        block.getAsJsonObject("ingredient").remove("tag");
        h.assertTrue(ItemCount.parse(block.get("ingredient").toString()) == null,
                "An incomplete block tag fell back to the old item");
        block.getAsJsonObject("ingredient").addProperty("tag", "#invalid");
        try {
            RecipeConditions.translate(block);
            h.fail("Accepted a malformed block tag");
        } catch (IllegalArgumentException expected) {
            h.assertTrue(ItemCount.parse(block.get("ingredient").toString()) == null,
                    "A malformed block tag survived in a saved order");
        }

        var material = ItemCount.parse("""
                {"item":"minecraft:dirt","type":"neoforge:components","items":"minecraft:stone",
                 "components":{"minecraft:repair_cost":7}}
                """);
        var repaired = new ItemStack(Items.STONE);
        repaired.set(DataComponents.REPAIR_COST, 7);
        h.assertTrue(material != null && material.test(repaired) && !material.test(new ItemStack(Items.STONE))
                        && !material.test(new ItemStack(Items.DIRT)), "A valid override lost its component restriction");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void missingNativeConditionCannotEnableDisabledRecipe(GameTestHelper h) {
        var raw = JsonParser.parseString("""
                {"type":"singulo:machine","neoforge:conditions":[{"type":"neoforge:false"}],
                 "fabric:load_conditions":[{"condition":"fabric:not","value":
                    {"condition":"fabric:or","values":[{"condition":"singulo_test:absent"}]}}]}
                """).getAsJsonObject();
        try {
            RecipeConditions.translate(raw);
            h.fail("A missing addon condition would bypass neoforge:false");
        } catch (IllegalArgumentException expected) {
            h.assertTrue(expected.getMessage().contains("singulo_test:absent"), "Unexpected condition error " + expected);
        }
        raw.add("fabric:load_conditions", JsonParser.parseString("""
                {"condition":"singulo:tag_empty"}
                """));
        try {
            RecipeConditions.translate(raw);
            h.fail("A known condition with no tag would bypass neoforge:false");
        } catch (IllegalArgumentException expected) {
            h.assertTrue(expected.getMessage().contains("tag"), "Unexpected condition error " + expected);
        }
        raw.remove("neoforge:conditions");
        h.assertTrue(RecipeConditions.translate(raw).equals(raw), "Changed native-only conditions");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ignoreTopLevelRecipeMetadataOnlyInSinguloPacks(GameTestHelper h) {
        var draft = ResourceLocation.parse("singulo:_draft");
        var extension = ResourceLocation.parse("example:_metadata/test");
        var separate = ResourceLocation.parse("example:_draft");
        var nested = ResourceLocation.parse("singulo:folder/_recipe");
        var machine = JsonParser.parseString("{\"type\":\"singulo:machine\"}");
        var ordinary = JsonParser.parseString("{\"type\":\"minecraft:crafting_shapeless\"}");
        var sources = java.util.Map.of(draft, ordinary, extension, machine, separate, ordinary, nested, machine);
        var result = RecipePatches.expand(sources, h.getLevel().getServer().getResourceManager());
        h.assertTrue(result.equals(java.util.Map.of(separate, ordinary, nested, machine)) && sources.size() == 4,
                "Leading underscore metadata rule affected an unrelated pack or a nested path");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void differenceWithEmptyExclusionSurvivesSyncAndSave(GameTestHelper h) {
        var source = JsonParser.parseString("""
                {"ingredient":{"type":"neoforge:difference","base":{"item":"minecraft:stone"},"subtracted":[]}}
                """).getAsJsonObject();
        var ops = h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var raw = RecipeConditions.translate(source).get("ingredient");
        var input = Ingredient.CODEC_NONEMPTY.parse(ops, raw).getOrThrow();
        var saved = ItemCount.parse(ItemCount.key(input));
        for (var candidate : java.util.List.of(input, sent(h, input), saved)) {
            h.assertTrue(candidate.test(new ItemStack(Items.STONE)) && !candidate.test(new ItemStack(Items.DIRT))
                    && candidate.getItems().length == 1, "An empty exclusion removed or expanded the base");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void componentItemSetsAfterTagBindingAndSync(GameTestHelper h) {
        var id = ResourceLocation.parse("singulo_test:tag_allowed");
        var recipe = (io.github.genichimaruo.singulo.recipe.MachineRecipe)
                h.getLevel().getRecipeManager().byKey(id).orElseThrow().value();
        var input = recipe.ingredients().getFirst().ingredient();
        var ops = h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var saved = Ingredient.CODEC.encodeStart(ops, input).getOrThrow();
        h.assertTrue(saved.toString().contains("neoforge:and") && saved.toString().contains("#singulo_test:populated"),
                "Saving a component set expanded it before the next reload");
        for (var ingredient : java.util.List.of(input, Ingredient.CODEC.parse(ops, saved).getOrThrow(), sent(h, input))) {
            var stone = new ItemStack(Items.STONE);
            h.assertFalse(ingredient.test(stone), "Lost component predicate");
            stone.set(DataComponents.REPAIR_COST, 7);
            var gravel = new ItemStack(Items.GRAVEL);
            gravel.set(DataComponents.REPAIR_COST, 7);
            var clay = new ItemStack(Items.CLAY);
            clay.set(DataComponents.REPAIR_COST, 7);
            h.assertTrue(ingredient.getItems().length == 2 && ingredient.test(stone) && ingredient.test(gravel)
                            && !ingredient.test(clay), "Wrong intersection, complement, tag lookup or deduplication");
        }
        var empty = JsonParser.parseString("""
                {"fabric:type":"singulo:components","components":{"minecraft:repair_cost":7},
                 "items":{"type":"neoforge:or","values":[
                    {"type":"neoforge:and","values":[]},{"type":"neoforge:or","values":[]}]}}
                """);
        var none = Ingredient.CODEC.parse(ops, empty).getOrThrow();
        var received = sent(h, none);
        var stone = new ItemStack(Items.STONE);
        stone.set(DataComponents.REPAIR_COST, 7);
        h.assertTrue(none.getItems().length == 0 && received.getItems().length == 0
                        && !none.test(stone) && !received.test(stone), "An empty nested set acquired a match");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void plainComponentItemsKeepVanillaEncoding(GameTestHelper h) {
        var ops = h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var vanilla = net.minecraft.core.RegistryCodecs.homogeneousList(Registries.ITEM);
        for (var value : java.util.List.of("\"minecraft:stone\"", "[\"minecraft:stone\",\"minecraft:clay\"]",
                "\"#singulo_test:populated\"")) {
            var items = JsonParser.parseString(value);
            var json = JsonParser.parseString("""
                    {"fabric:type":"singulo:components","components":{"minecraft:repair_cost":7}}
                    """).getAsJsonObject();
            json.add("items", items);
            var input = Ingredient.CODEC.parse(ops, json).getOrThrow();
            var actual = Ingredient.CODEC.encodeStart(ops, input).getOrThrow().getAsJsonObject().get("items");
            var expected = vanilla.encodeStart(ops, vanilla.parse(ops, items).getOrThrow()).getOrThrow();
            var received = sent(h, input);
            h.assertTrue(expected.equals(actual) && input.getItems().length == received.getItems().length,
                    "Simple component items changed their representation: " + value);
            h.assertTrue(received.getCustomIngredient() instanceof ComponentIngredient component
                            && component.items().unwrapKey().isEmpty(),
                    "A login during reload would need a tag which the client may not have yet");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void wrappedRecipePreservesBothNativeConditions(GameTestHelper h) {
        var source = JsonParser.parseString("""
                {"fabric:load_conditions":{"condition":"fabric:true"},
                 "neoforge:conditions":[{"type":"neoforge:true"}],
                 "neoforge:value":{"type":"singulo:machine","fabric:load_conditions":[{"condition":"fabric:false"}]}}
                """).getAsJsonObject();
        var id = ResourceLocation.parse("addon:wrapped");
        h.assertTrue(RecipeConditions.needsConversion(id, source), "Wrapped addon serializer was missed");
        var converted = RecipeConditions.translate(source);
        var conditions = converted.getAsJsonArray("fabric:load_conditions");
        h.assertTrue(conditions.size() == 3 && !converted.has("neoforge:value") && source.has("neoforge:value")
                        && !ResourceCondition.CONDITION_CODEC.parse(JsonOps.INSTANCE, conditions).getOrThrow()
                                .test(h.getLevel().registryAccess()),
                "Wrapped recipe lost conditions or modified the pack's original JSON");
        source.getAsJsonObject("neoforge:value").addProperty("type", "minecraft:crafting_shaped");
        h.assertFalse(RecipeConditions.needsConversion(id, source), "Unrelated addon recipe was claimed");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tagEmptyChecksValuesBeforeBinding(GameTestHelper h) {
        var items = h.getLevel().registryAccess().registryOrThrow(Registries.ITEM);
        var empty = TagKey.create(Registries.ITEM, ResourceLocation.parse("singulo_test:empty"));
        var populated = TagKey.create(Registries.ITEM, ResourceLocation.parse("singulo_test:populated"));
        var absent = TagKey.create(Registries.ITEM, ResourceLocation.parse("singulo_test:absent"));
        h.assertTrue(items.getTag(empty).filter(tag -> tag.size() == 0).isPresent()
                        && new ItemStack(Items.STONE).is(populated) && items.getTag(absent).isEmpty(),
                "Test item tags were not loaded as expected");
        var manager = h.getLevel().getRecipeManager();
        h.assertTrue(manager.byKey(ResourceLocation.parse("singulo_test:tag_allowed")).isPresent(),
                "Empty or missing tag was treated as populated");
        h.assertFalse(manager.byKey(ResourceLocation.parse("singulo_test:tag_rejected")).isPresent(),
                "The current pack's stone tag was treated as empty");
        h.succeed();
    }

    private static Ingredient sent(GameTestHelper h, Ingredient source) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            Ingredient.CONTENTS_STREAM_CODEC.encode(buffer, source);
            Ingredient read = Ingredient.CONTENTS_STREAM_CODEC.decode(buffer);
            h.assertFalse(buffer.isReadable(), "Ingredient left unread packet bytes");
            return read;
        } finally {
            buffer.release();
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void nestedMachineAndShapedIngredients(GameTestHelper h) {
        var source = JsonParser.parseString("""
                {
                  "type": "singulo:machine",
                  "ingredients": [{"ingredient": {
                    "type": "neoforge:intersection", "children": [
                      {"tag": "minecraft:planks"},
                      {"type": "neoforge:components", "items": "minecraft:oak_planks",
                        "components": {"minecraft:repair_cost": 5}}]}}],
                  "restore": [
                    {"item": "minecraft:stone"},
                    {"type": "neoforge:difference",
                     "base": {"type": "neoforge:block_tag", "tag": "minecraft:convertable_to_mud"},
                     "subtracted": {"type": "neoforge:compound", "children": [
                       {"item": "minecraft:dirt"}, {"item": "minecraft:coarse_dirt"}]}}]
                }
                """).getAsJsonObject();
        h.assertTrue(RecipeConditions.needsConversion(ResourceLocation.parse("addon:machine"), source),
                "Missed nested machine inputs");
        var recipe = RecipeConditions.translate(source);
        var ops = h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var input = recipe.getAsJsonArray("ingredients").get(0).getAsJsonObject().get("ingredient");
        var both = sent(h, Ingredient.CODEC_NONEMPTY.parse(ops, input).getOrThrow());
        var oak = new ItemStack(Items.OAK_PLANKS);
        h.assertFalse(both.test(oak), "Lost the component constraint in the intersection");
        oak.set(DataComponents.REPAIR_COST, 5);
        h.assertTrue(both.test(oak) && both.getItems().length == 1 && ItemStack.matches(oak, both.getItems()[0]),
                "No usable example stack for android orders");
        var card = ItemCount.parse(ItemCount.key(both));
        h.assertTrue(card != null && card.test(oak) && !card.test(new ItemStack(Items.OAK_PLANKS)),
                "Saving the intersection to an android card dropped a component constraint");
        var mixed = sent(h, Ingredient.CODEC_NONEMPTY.parse(ops, recipe.get("restore")).getOrThrow());
        h.assertTrue(mixed.test(new ItemStack(Items.STONE)) && mixed.test(new ItemStack(Items.ROOTED_DIRT))
                        && !mixed.test(new ItemStack(Items.DIRT)) && !mixed.test(new ItemStack(Items.COARSE_DIRT)),
                "Block-only tag, subtraction or mixed alternatives changed after synchronization");

        var shaped = JsonParser.parseString("""
                {"key":{"B":{"type":"neoforge:compound","ingredients":[{"item":"minecraft:clay"},
                    {"type":"neoforge:block_tag","tag":"minecraft:convertable_to_mud"}]}}}
                """).getAsJsonObject();
        var key = RecipeConditions.translate(shaped).getAsJsonObject("key").get("B");
        var saved = ItemCount.parse(shaped.getAsJsonObject("key").get("B").toString());
        var original = sent(h, Ingredient.CODEC_NONEMPTY.parse(ops, key).getOrThrow());
        var restored = saved == null ? null : ItemCount.parse(ItemCount.key(saved));
        h.assertTrue(restored != null && restored.test(new ItemStack(Items.CLAY))
                        && restored.test(new ItemStack(Items.DIRT)) && original.getItems().length == 4,
                "Shaped alternatives changed when restored from an android order");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void customDataIsNotIngredientSyntax(GameTestHelper h) {
        var source = JsonParser.parseString("""
                {"type":"singulo:machine","neoforge:conditions":[{"type":"neoforge:true"}],
                 "ingredients":[{"ingredient":{"fabric:type":"fabric:custom_data","base":{"item":"minecraft:paper"},
                    "nbt":{"type":"neoforge:components","children":[{"type":"neoforge:block_tag"}]}}}]}
                """).getAsJsonObject();
        var translated = RecipeConditions.translate(source);
        h.assertTrue(translated.get("ingredients").equals(source.get("ingredients"))
                        && !translated.has("neoforge:conditions") && source.has("neoforge:conditions"),
                "The compatibility pass rewrote user NBT");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void savedOrdersKeepComponentsAndBoundRegistryEntries(GameTestHelper h) {
        var lookup = h.getLevel().registryAccess();
        var input = ItemCount.parse("""
                {"type":"neoforge:components","items":["minecraft:oak_planks","minecraft:birch_planks"],
                 "components":{"minecraft:repair_cost":7}}
                """);
        h.assertTrue(input != null, "Could not resolve the order's item list");
        var oak = new ItemStack(Items.OAK_PLANKS);
        oak.set(DataComponents.REPAIR_COST, 7);
        var birch = new ItemStack(Items.BIRCH_PLANKS);
        birch.set(DataComponents.REPAIR_COST, 7);
        var wrongKind = new ItemStack(Items.SPRUCE_PLANKS);
        wrongKind.set(DataComponents.REPAIR_COST, 7);
        var tag = new ItemCount(oak, 350_000L, input).save(lookup);
        var loaded = ItemCount.load(tag, lookup);
        h.assertTrue(loaded.count == 350_000L && loaded.matches(oak) && loaded.matches(birch)
                        && !loaded.matches(wrongKind) && !loaded.matches(new ItemStack(Items.BIRCH_PLANKS)),
                "Order lost an alternative, a component or its requested count");
        var enchanted = ItemCount.parse("""
                {"type":"neoforge:components","items":"minecraft:iron_sword",
                 "components":{"minecraft:enchantments":{"levels":{"minecraft:sharpness":2}}}}
                """);
        h.assertTrue(enchanted != null, "The server's enchantment registry was not used");
        var fromCard = ItemCount.parse(ItemCount.key(enchanted));
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.enchant(lookup.lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 2);
        h.assertTrue(fromCard != null && fromCard.test(sword) && !fromCard.test(new ItemStack(Items.IRON_SWORD)),
                "Enchantment changed when writing and reading an android card");
        h.succeed();
    }
}
