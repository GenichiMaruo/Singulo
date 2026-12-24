"""IDs shared by the Fabric resource staging and artifact audits."""
RUIN_BLUEPRINTS = ("blueprint_ruin_panels", "blueprint_ruin_glass", "blueprint_pristine_ruin", "blueprint_lighting")
RUIN_SHAPED_PREFIXES = ("ruin_panel", "cracked_ruin_panel", "mossy_ruin_panel", "tiled_ruin_panel",
                        "pristine_ruin_panel", "pristine_ruin_tile")
RUIN_SHAPES = tuple(f"{prefix}_{shape}" for prefix in RUIN_SHAPED_PREFIXES for shape in ("stairs", "slab", "wall"))
RUIN_BLOCKS = (
    *RUIN_SHAPED_PREFIXES[:-1], *RUIN_SHAPES,
    "vented_ruin_panel", "striped_ruin_panel", "scorched_ruin_panel",
    "pristine_ruin_tiles", "pristine_ruin_pillar", "pristine_ruin_light",
    "ruin_lamp", "ruin_lamp_amber", "ruin_lamp_verdant", "ruin_lamp_violet", "ruin_lamp_crimson",
    "broken_ruin_glass", "intact_ruin_glass", "reinforced_ruin_glass",
)
RUIN_RECIPES = {
    "data/singulo/recipe/crafting/status_lamp.json",
    "data/singulo/recipe/crafting/program_card_copy.json",
    *(f"data/singulo/recipe/crafting/{name}.json" for name in RUIN_BLOCKS),
    *(f"data/singulo/recipe/stonecutting/{name}.json" for name in RUIN_SHAPES),
}

# Shared lab furnishings and structural blocks, distinct from the old ruin
# materials whose full blueprint recipes are already enabled.
FACILITY_BLOCKS = (
    "lab_panel", "lab_panel_lined", "lab_tiles", "control_cabinet", "coolant_cladding", "lab_frame",
    "dial_panel", "mimic_panel", "annunciator_panel", "operator_desk", "operator_chair",
    "paper_stack", "trash_bin", "server_rack", "facility_light", "emergency_light",
    "lab_reactor_core", "power_conduit", "factory_conveyor", "lab_terminal",
)
LAB_LOG_KEYS = tuple(f"lab.singulo.log.{index}{suffix}" for index in range(16) for suffix in ("", ".title"))
FACILITY_RECIPES = {f"data/singulo/recipe/crafting/{name}.json"
                    for name in ("facility_light", "emergency_light")}

# The local generated snapshot predates the v0.30.1 player-owned Android wording.
ORBITAL_ATTACK_ERROR = {
    "en_us": "Cannot fight %s (player-owned androids, tamed pets and bosses)",
    "ja_jp": "%s とは戦えない（プレイヤーのアンドロイド・飼われた動物・ボス）",
    "ko_kr": "%s와는 싸울 수 없습니다(플레이어의 안드로이드, 길들인 동물, 보스)",
    "zh_cn": "不能与 %s 战斗（玩家的仿生人、驯服的动物、首领）",
    "zh_tw": "不能與 %s 戰鬥（玩家的仿生人、馴服的動物、首領）"
}
