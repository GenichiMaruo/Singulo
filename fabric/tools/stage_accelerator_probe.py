"""Stage the isolated controllers, one collision and the dry precursor recipe."""
import json
from pathlib import Path
import shutil
import sys

source, output = map(Path, sys.argv[1:])
assets = Path("assets/singulo")
# RC1 80836c95 has these extra display keys. The experiment's generated catalog predates them.
curve = {
    "en_us": {
        "gui.singulo.curve.eta": "About %s left",
        "gui.singulo.curve.paid": "Draw %s/t",
        "gui.singulo.curve.rated": "Rated %s/t",
        "gui.singulo.curve.speed": "Speed %s",
        "gui.singulo.curve.stopped": "No power. Check storage and wiring.",
        "gui.singulo.curve.supply": "Supply %s"
    },
    "ja_jp": {
        "gui.singulo.curve.eta": "完成まで約 %s",
        "gui.singulo.curve.paid": "消費 %s/t",
        "gui.singulo.curve.rated": "定格 %s/t",
        "gui.singulo.curve.speed": "処理速度 %s",
        "gui.singulo.curve.stopped": "給電が止まっています。蓄電と配線を確認してください。",
        "gui.singulo.curve.supply": "供給率 %s"
    },
    "ko_kr": {
        "gui.singulo.curve.eta": "완료까지 약 %s",
        "gui.singulo.curve.paid": "소비 %s/t",
        "gui.singulo.curve.rated": "정격 %s/t",
        "gui.singulo.curve.speed": "처리 속도 %s",
        "gui.singulo.curve.stopped": "전력 공급이 멈췄습니다. 저장량과 배선을 확인하세요.",
        "gui.singulo.curve.supply": "공급률 %s"
    },
    "zh_cn": {
        "gui.singulo.curve.eta": "预计剩余 %s",
        "gui.singulo.curve.paid": "消耗 %s/t",
        "gui.singulo.curve.rated": "额定 %s/t",
        "gui.singulo.curve.speed": "处理速度 %s",
        "gui.singulo.curve.stopped": "供电已中断。请检查储能和线路。",
        "gui.singulo.curve.supply": "供电率 %s"
    },
    "zh_tw": {
        "gui.singulo.curve.eta": "預計剩餘 %s",
        "gui.singulo.curve.paid": "消耗 %s/t",
        "gui.singulo.curve.rated": "額定 %s/t",
        "gui.singulo.curve.speed": "處理速度 %s",
        "gui.singulo.curve.stopped": "供電已中斷。請檢查儲能和線路。",
        "gui.singulo.curve.supply": "供電率 %s"
    }
}

def copy(key):
    dest = output / key
    dest.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source / key, dest)


def save(key, data):
    dest = output / key
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def load(key):
    return json.loads((source / key).read_text(encoding="utf-8"))


# The fixture has lit, but no track visual or boost states. Select just the corresponding
# original models. Never load a state definition referencing absent block properties.
compactor = tuple("degenerate_compactor_" + part for part in
                  ("controller", "frame", "plate", "vent", "window", "ram", "anvil"))
for part in ("accelerator_controller", "accelerator_tube", "accelerator_focusing_magnet", *compactor, "compressed_block_2", "collapsar_lining"):
    key = assets / f"blockstates/{part}.json"
    original = load(key)
    if part.endswith("_controller"):
        variants = {"lit=" + entry["when"]["lit"]: entry["apply"] for entry in original["multipart"]
                    if entry["when"].get("facing") == "north"}
        assert set(variants) == {"lit=true", "lit=false"}
    elif part.startswith("accelerator_"):
        variants = {"": original["variants"]["segment=none"]}
    else:
        variants = original["variants"]
    save(key, {"variants": variants})
    copy(assets / f"models/item/{part}.json")
    for variant in variants.values():
        model = assets / ("models/" + variant["model"].removeprefix("singulo:") + ".json")
        copy(model)
        for texture in load(model)["textures"].values():
            if texture.startswith("singulo:"):
                copy(assets / ("textures/" + texture.removeprefix("singulo:") + ".png"))

copy(assets / "textures/block/degenerate_compactor_controller_front_on.png.mcmeta")
copy(assets / "models/item/degenerate_precursor.json")
copy(assets / "textures/item/degenerate_precursor.png")
copy(Path("data/singulo/recipe/degenerate_compactor/degenerate_precursor.json"))
copy(assets / "models/item/magnetic_monopole.json")
copy(assets / "textures/item/magnetic_monopole.png")
copy(assets / "models/item/monopole_upgrade.json")
copy(assets / "textures/item/monopole_upgrade.png")
copy(assets / "blockstates/multiblock_port.json")
# The port model/texture already ship as Handbook artwork.
copy(Path("data/singulo/recipe/particle_accelerator/muon_bundle.json"))
# Only the isolated screen needs the charged catalyst tooltip. RC1 added the lifetime line.
remaining = {
    "ja_jp": "残り寿命　%s",
    "en_us": "Remaining lifetime · %s",
    "ko_kr": "남은 수명　%s",
    "zh_cn": "剩余寿命　%s",
    "zh_tw": "剩餘壽命　%s",
}
for locale, extra in curve.items():
    key = assets / f"lang/{locale}.json"
    translations = load(key)
    labels = {k: v for k, v in translations.items() if k.endswith((".accelerator_controller", ".accelerator_tube",
              ".accelerator_focusing_magnet", ".multiblock_port", ".magnetic_monopole",
              ".monopole_upgrade", ".slot.upgrade")) or k in {
              "gui.singulo.structure.particle_accelerator", "gui.singulo.status.not_formed",
              "gui.singulo.reason.not_formed", "gui.singulo.reason.output_full",
              "tooltip.singulo.seconds", "tooltip.singulo.min_sec"}}
    assert len(extra) == 6 and "block.singulo.accelerator_controller" in labels
    for name in ("gui.singulo.catalyst.loaded", "gui.singulo.catalyst.eject_hint",
                 "gui.singulo.slot.catalyst", "tooltip.singulo.minutes"):
        labels[name] = translations[name]
    labels["gui.singulo.catalyst.remaining"] = remaining[locale]
    for name in (*compactor, "compressed_block_2", "collapsar_lining"):
        labels["block.singulo." + name] = translations["block.singulo." + name]
    for name in ("item.singulo.degenerate_precursor", "gui.singulo.structure.degenerate_compactor", "gui.singulo.lining.count"):
        labels[name] = translations[name]
    save(key, labels | extra)
