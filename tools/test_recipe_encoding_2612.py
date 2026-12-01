"""Regression coverage for the deployed recipe JSON, not just the generator."""
import unittest

from gen_data import check_recipe_encoding, recipe_26


class RecipeEncoding2612Tests(unittest.TestCase):
    def test_generated_recipes_use_current_ingredient_codecs(self):
        self.assertEqual(check_recipe_encoding(), [])

    def test_custom_ingredient_and_result_are_not_rewritten(self):
        data = {
            "ingredient": {"item": "minecraft:paper"},
            "ingredients": [{"ingredient": {"tag": "c:ingots/iron"}, "count": 2}],
            "key": {"A": {"neoforge:ingredient_type": "example:custom", "item": {"item": "minecraft:paper"}}},
            "result": {"id": "minecraft:paper", "components": {"custom": {"item": "minecraft:stone"}}},
        }
        result = recipe_26(data)
        self.assertEqual(result["ingredient"], "minecraft:paper")
        self.assertEqual(result["ingredients"], [{"ingredient": "#c:ingots/iron", "count": 2}])
        self.assertEqual(result["key"], data["key"])
        self.assertEqual(result["result"], data["result"])
