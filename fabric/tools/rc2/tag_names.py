"""Fabric-specific translations and convention tag labels."""
import json
from pathlib import Path

LOCALES = Path(__file__).resolve().parents[1] / "locales"
LABELS = {
    "desc.singulo.android_dual_tank_upgrade": "Requires a compatible Fabric mod that provides chemical storage. In the tank slot it gives two liquid tanks and two chemical tanks (16,000 mB each, the same total as a Tank Upgrade), for work that uses both. Glass tubes and gas cylinders show at its waist. It cannot be removed while they hold anything.",
    "desc.singulo.android_gas_tank_upgrade": "Requires a compatible Fabric mod that provides chemical storage. In the tank slot it gives two tanks for chemicals such as gases, infuse types, pigments and slurries (32,000 mB each, one chemical per tank), so work can carry chemicals from the stockpile to machines. Gas cylinders show at its waist. Click a tank in the screen with a chemical tank to fill or draw. It cannot be removed while they hold anything.",
    "gui.singulo.android.chem.hint": "Click with a compatible chemical tank to fill or drain",
    "gui.singulo.work_console.needs_chem_tank": "This order moves chemicals (such as gases), so only androids with a Gas Tank Upgrade or a Gas & Liquid Upgrade can be chosen",
    "summary.singulo.android_gas_tank_upgrade": "Adds tanks for carrying chemicals.",
    "tooltip.singulo.needs_mekanism": "Requires a compatible Fabric mod that provides chemical storage",
    "disconnect.singulo.fabric_protocol": "Install the matching Singulo Fabric RC2 build for Minecraft 1.21.1.",
    "tag.item.singulo.carbon": "Carbon Sources",
    "tag.item.singulo.ceramic_flux": "Ceramic Fluxes",
    "tag.item.singulo.food_paste.carb": "Food Paste Ingredients (Carbohydrates)",
    "tag.item.singulo.food_paste.protein": "Food Paste Ingredients (Protein)",
    "tag.item.singulo.food_paste.sweet": "Food Paste Ingredients (Sweet)",
    "tag.item.singulo.helium_bearing_stone": "Helium-Bearing Rocks",
    "tag.item.singulo.limestone": "Limestone Sources",
    "tag.item.singulo.metal_core": "Metal Core Materials",
    "tag.item.singulo.muon_catalysts": "Muon Catalysts",
    "tag.item.singulo.star_core": "Star Cores",
    "tag.item.singulo.station_discard": "Items Discarded by the Station",
    "tag.item.singulo.tidal_spindle_feedstock": "Tidal Spindle Materials",
    "tag.item.c.plates": "Metal Plates",
}
# These convention tags contain a single material. Use its existing RC2 name in all locales.
MATERIALS = {
    "tag.item.c.dusts.zinc": "zinc_dust",
    "tag.item.c.plates.steel": "steel_plate",
    **{"tag.item.c.ingots." + metal: metal + "_ingot" for metal in ("zinc", "collapsar", "nihonium", "steel", "bismuth")},
}


def translated(data, language):
    strings = json.loads(data)
    if language == "en_us":
        labels = LABELS
    else:
        catalog = json.loads((LOCALES / (language + ".json")).read_text(encoding="utf-8"))
        if catalog.keys() != LABELS.keys() or any(catalog[k]["source"] != source for k, source in LABELS.items()):
            raise ValueError(f"Stale Fabric labels for {language}")
        labels = {k: item["translation"] for k, item in catalog.items()}
    strings.update(labels)
    strings.update({k: strings["item.singulo." + item] for k, item in MATERIALS.items()})
    return (json.dumps(strings, indent=2, sort_keys=True, ensure_ascii=False) + "\n").encode()
