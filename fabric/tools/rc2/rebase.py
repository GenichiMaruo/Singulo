"""Move the Fabric patches from the pinned upstream revision to a newer one with three-way merges.

The common ancestor is the converted old source, "ours" is that source with the Fabric
patches, "theirs" is the converted new source. Files with conflicts keep diff3 markers in
the merged tree. Resolve them, set REVISION in sources.py, and run `stage.py save` (or
`gametests.py save`) on that tree to write the patches back.
"""
import argparse
from pathlib import Path
import shutil
import subprocess

import gametests
import stage

SETS = {"java": (stage.java_sources, stage.PATCHES),
        "parity": (gametests.suites, gametests.PATCHES)}


def convert(folder, files, revision):
    stage.REVISION = revision
    for name, source in files():
        stage.write(folder / name, source)


def merged(ours, base, theirs):
    result = subprocess.run(["git", "merge-file", "-p", "--diff3", "-L", "fabric", "-L", "old", "-L", "new",
                             str(ours), str(base), str(theirs)], stdout=subprocess.PIPE)
    if result.returncode < 0 or result.returncode > 127:
        raise SystemExit(f"Could not merge {ours}")
    return result.stdout, result.returncode


def rebase(part, revision, work):
    files, patches = SETS[part]
    shutil.rmtree(work, ignore_errors=True)
    base, ours, theirs, output = (work / name for name in ("base", "ours", "theirs", "merged"))
    old = stage.REVISION
    convert(base, files, old)
    shutil.copytree(base, ours)
    stage.apply_patches(ours, patches)
    convert(theirs, files, revision)
    counts = {"new": 0, "updated": 0, "patched": 0, "merged": 0}
    conflicts = []
    for path in sorted(p for p in theirs.rglob("*") if p.is_file()):
        name = path.relative_to(theirs)
        after = path.read_bytes()
        if not (base / name).is_file():
            counts["new"] += 1
            stage.write(output / name, after)
            continue
        before, fabric = (base / name).read_bytes(), (ours / name).read_bytes()
        if fabric == before:
            counts["updated"] += after != before
            stage.write(output / name, after)
        elif after == before:
            counts["patched"] += 1
            stage.write(output / name, fabric)
        else:
            counts["merged"] += 1
            content, count = merged(ours / name, base / name, path)
            stage.write(output / name, content)
            if count:
                conflicts.append((count, name))
    for path in sorted(p for p in base.rglob("*") if p.is_file()):
        name = path.relative_to(base)
        if not (theirs / name).is_file():
            patched = path.read_bytes() != (ours / name).read_bytes()
            print(f"removed upstream: {name.as_posix()}{' (had Fabric changes)' if patched else ''}")
    print(part, counts)
    for count, name in conflicts:
        print(f"{count:3} conflicts  {name.as_posix()}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("part", choices=SETS)
    parser.add_argument("revision", help="full commit hash of the new upstream revision")
    parser.add_argument("directory", type=Path, help="work folder inside fabric/build, replaced on each run")
    args = parser.parse_args()
    target = args.directory.resolve()
    if not target.is_relative_to(stage.FABRIC / "build"):
        parser.error("The work folder must be inside fabric/build")
    rebase(args.part, args.revision, target)
