"""Materialize RC2 from the repository. Never build the NeoForge mod or load it on Fabric."""
import argparse
import difflib
import io
from pathlib import Path
import subprocess
import tarfile

import models
import tag_names
from sources import JAVA, REVISION, convert, fabric_calls

FABRIC = Path(__file__).resolve().parents[2]
ROOT = FABRIC.parent
PATCHES = FABRIC / "src/rc2/patches"


def upstream(*folders):
    """Read only regular files from the exact committed source, including in dirty worktrees."""
    try:
        archive = subprocess.check_output(["git", "-c", "core.autocrlf=false", "archive",
                                           "--format=tar", REVISION, *folders], cwd=ROOT)
    except subprocess.CalledProcessError as error:
        raise SystemExit(f"Need Singulo RC2 history. Run git fetch --no-tags origin {REVISION}") from error
    with tarfile.open(fileobj=io.BytesIO(archive)) as files:
        for entry in files:
            if entry.isfile():
                yield Path(entry.name), files.extractfile(entry).read()


def write(path, data):
    path.parent.mkdir(exist_ok=True, parents=True)
    if isinstance(data, str):
        data = data.encode("utf-8")
    path.write_bytes(data)


def java_sources():
    for path, data in upstream("src/main/java", "src/generated/java"):
        name = Path(*path.parts[3:])
        yield name, fabric_calls(convert(data.decode("utf-8").replace("\r\n", "\n")))


def stage_java(destination):
    for path, source in java_sources():
        write(destination / path, source)
    apply_patches(destination, PATCHES)


def apply_patches(destination, folder):
    patches = sorted(folder.glob("*.patch"))
    if patches:
        # Prefix all diff paths with the isolated Gradle output. Do not touch the index.
        prefix = destination.resolve().relative_to(ROOT).as_posix()
        # A checkout with autocrlf can write these files before Git reads the new
        # .gitattributes. Context lines must match the LF-normalized Java above.
        patch = b"".join(file.read_bytes().replace(b"\r\n", b"\n") for file in patches)
        subprocess.run(["git", "-c", "core.autocrlf=false", "apply", "--no-index",
                        "--whitespace=nowarn", f"--directory={prefix}", "-"],
                       input=patch, cwd=ROOT, check=True)


def save_patches(source, files=java_sources, folder=PATCHES):
    """Regenerate readable, unified diffs after editing the staged Java tree."""
    changes = {}
    for name, before in files():
        after = (source / name).read_text(encoding="utf-8")
        if after == before:
            continue
        package = name.relative_to(JAVA).parts[0].split(".")[0] if name.is_relative_to(JAVA) else "fixture"
        path = name.as_posix()
        diff = difflib.unified_diff(before.splitlines(True), after.splitlines(True), f"a/{path}", f"b/{path}")
        changes.setdefault(package, []).append("".join(diff))
    for package, diffs in changes.items():
        write(folder / f"{package}.patch", "".join(sorted(diffs)))
    for patch in folder.glob("*.patch"):
        if patch.stem not in changes:
            patch.unlink()


def resources():
    layers = models.RenderLayers()
    for path, data in upstream("src/main/resources", "src/generated/resources"):
        name = Path(*path.parts[3:])
        if name.parts[0] not in {"assets", "data", "waila_plugins.json", "singulo_logo.png", "pack.mcmeta"}:
            continue
        # Recipe packs can delete or replace RC2 fields by name. RecipePatches
        # translates the final merged source before Fabric checks conditions.
        if name.is_relative_to("assets/singulo/lang") and name.suffix == ".json":
            data = tag_names.translated(data, name.stem)
        layers.collect(name, data)
        yield name.as_posix(), models.convert(name, data)
    for name, data in layers.extra.items():
        yield name.as_posix(), data.encode()
    yield "singulo-render-layers.json", layers.encode().encode()


def stage_resources(destination):
    for name, data in resources():
        write(destination / name, data)
    # Upstream exposes this pack in the dev client and excludes it from the
    # published mod. Ship it separately so players can opt into the same art.
    for path, data in upstream("src/generated/resources/resourcepacks/singulo_hd"):
        write(destination / Path(*path.parts[3:]), data)


def stage_example(destination):
    for path, data in upstream("docs/examples/recipe-pack"):
        write(destination / Path(*path.parts[3:]), data)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("java", "resources", "example", "save"))
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    {"java": stage_java, "resources": stage_resources, "example": stage_example,
     "save": save_patches}[args.action](args.directory)
