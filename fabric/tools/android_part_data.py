"""Pinned equipment/recipes that use only genuinely ported Fabric ingredients."""
ANDROID_PARTS = (
    "android_kit", "android_production_upgrade", "android_battery_upgrade",
    "android_backpack_upgrade", "android_tank_upgrade", "drone_kit",
    "android_armor_plate", "android_weapon_module", "android_mining_upgrade",
    "android_felling_upgrade", "android_fishing_upgrade", "android_farming_upgrade",
)
ANDROID_PART_LABELS = (
    *(f"item.singulo.{part}" for part in ANDROID_PARTS),
    *(f"tooltip.singulo.{part}" for part in ANDROID_PARTS[6:]),
    "tooltip.singulo.android_weapon_module.slot",
)
ANDROID_ENCHANTMENT_TAGS = ("armor", "chest_armor", "mining", "mining_loot", "fishing", "sword")
