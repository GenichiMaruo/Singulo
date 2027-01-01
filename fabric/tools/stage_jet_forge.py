"""Stage only the isolated GameTest. Use the RC1 Java detector and the independent Python bill of materials."""
import gzip
from pathlib import Path
import runpy
import struct
import sys

layout, template, target = map(Path, sys.argv[1:])
package = "io.github.genichimaruo.singulo"
java = target / "java" / Path(*package.split(".")) / "fabric/JetForgeLayout.java"
java.parent.mkdir(parents=True, exist_ok=True)
source = layout.read_text(encoding="utf8")
# Keep all coordinate arithmetic, priorities and ring construction in the original class.
for old, new in [
    (f"package {package}.forge;", f"package {package}.fabric;"),
    (f"import {package}.multiblock.ShapeSpec;", ""),
    (f"import {package}.multiblock.ShapeSpec.Slot;", f"import {package}.fabric.JetForge.Slot;"),
    (f"import {package}.registry.SinguloBlocks;", ""),
    ("public static final ShapeSpec SPEC = new ShapeSpec(W, H, D, CX, CY, CZ, JetForgeLayout::slot);", ""),
    ("SinguloBlocks.REACTOR_STABILIZER", "PenroseIgnition.PARTS.get(PenroseIgnition.Role.STABILIZER)"),
    ("SinguloBlocks.JET_FORGE_", "JetForge."),
]:
    if old not in source:
        raise ValueError(f"Review changed JetForgeLayout binding: {old}")
    source = source.replace(old, new)
java.write_text(source, encoding="utf8")

# Add the actual forge above the existing cooled-shell fixture. Back NORTH,
# positive local x EAST. Install the controller in the test after removing a part.
forge = runpy.run_path(str(template))
parts, air = forge["counts"]()
if sum(parts.values()) != 726 or air != 1233:
    raise ValueError("Review changed RC1 forge dimensions or bill of materials")


def string(value):
    return struct.pack(">H", len(value)) + value.encode("ascii")


def integers(name, *values):
    return b"\x09" + string(name) + b"\x03" + struct.pack(">i", len(values)) + struct.pack(">iii", *values)


def compounds(name, entries):
    return b"\x09" + string(name) + b"\x0a" + struct.pack(">i", len(entries)) + b"".join(entries)


palette = ["minecraft:air"]
blocks = []
for y in range(forge["H"]):
    for x in range(forge["W"]):
        for z in range(forge["D"]):
            kind, part = forge["slot"](x, y, z)
            if not part:
                continue
            block = "singulo:reactor_stabilizer" if part == "stabilizer" else "singulo:jet_forge_" + part
            if block not in palette:
                palette.append(block)
            blocks.append(integers("pos", 2 + x, 10 + y, 18 - z)
                          + b"\x03" + string("state") + struct.pack(">i", palette.index(block)) + b"\x00")
nbt = (b"\x0a\x00\x00\x03" + string("DataVersion") + struct.pack(">i", 3955)
       + integers("size", 48, 28, 36)
       + compounds("palette", [b"\x08" + string("Name") + string(block) + b"\x00" for block in palette])
       + compounds("blocks", blocks) + compounds("entities", []) + b"\x00")
path = target / "resources/data/singulo/structure/jet_forge_bay.nbt"
path.parent.mkdir(parents=True, exist_ok=True)
path.write_bytes(gzip.compress(nbt, mtime=0))
