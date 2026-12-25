"""Stage the RC1 encounter for the isolated server mod only. No client or worldgen registration."""
from hashlib import sha1
from pathlib import Path
import re
import sys

source, resources, output = map(Path, sys.argv[1:])
loot = resources / "data/singulo/loot_table"


def pinned(path, blob):
    # 80836c9527be2ca5e6f7bd4fd4ecd7b76c99d297, independent of checkout line endings.
    data = path.read_text(encoding="utf-8").encode()
    if sha1(f"blob {len(data)}\0".encode() + data).hexdigest() != blob:
        raise SystemExit(f"Recheck RC1 encounter input: {path}")
    return data.decode()


pinned(loot / "entities/gravity_remnant.json", "0f41f1b947dec27af042c77f49fa6b2baf21add7")
pinned(loot / "ruins/culture_facility.json", "deb3498946eecf4d7c4e6df67c32da5555f1e87a")
output.mkdir(parents=True, exist_ok=True)
for name, blob in (("GravityRemnant.java", "459b4de97eeaa29929953c03d8e1863a2b27f941"),
                   ("GravityDebris.java", "77ab8568b974c6a34a95a78feabb8aafa4b67115")):
    text = pinned(source / name, blob)
    text = re.sub(r"(?m)^import io\.github\.genichimaruo\.singulo\.registry\.Singulo\w+;\n", "", text)
    text = text.replace("javax.annotation.Nullable", "org.jetbrains.annotations.Nullable")
    text = text.replace("io.github.genichimaruo.singulo.registry.SinguloSounds.get", "CultureGameTests.sound")
    text = text.replace("SinguloSounds.get", "CultureGameTests.sound")
    text = text.replace("SinguloEntities.GRAVITY_DEBRIS.get()", "CultureGameTests.DEBRIS")
    text = re.sub(r"SinguloBlocks\.(\w+)\.get\(\)", lambda m: f'CultureGameTests.block("{m[1].lower()}")', text)
    text = text.replace("SinguloDamageTypes.tidal", "io.github.genichimaruo.singulo.fabric.FacilityEntities.tidal")
    # Existing isolated BossScaling uses the original defaults. Omit NeoForge diagnostic logging only.
    text = re.sub(r"        var config = .*?REMNANT_HEALTH;\n        double base = .*?;", "        double base = HEALTH;", text)
    text = text.replace('            BossCombatLog.slammed(e, this, "slam_fall");\n', '')
    (output / name).write_text(text, encoding="utf-8")
