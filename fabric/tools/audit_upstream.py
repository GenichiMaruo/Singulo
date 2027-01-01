"""Inventory the pinned upstream tree. Resource counts are not gameplay coverage."""
import argparse
import json
import re
import subprocess
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BASELINE = "132365c2e35b458a5b313a2836527cd0ae592455"
JAVA = "src/main/java/io/github/genichimaruo/singulo/"
DATA = "src/generated/resources/data/singulo/"
ASSETS = "src/generated/resources/assets/singulo/"


def git(*args: str) -> str:
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True)


def audit(ref: str) -> dict:
    revision = git("rev-parse", "--verify", f"{ref}^{{commit}}").strip()
    filenames = git("ls-tree", "-r", "--name-only", revision).splitlines()
    java = [name for name in filenames if name.startswith(JAVA) and name.endswith(".java")]
    domains = Counter(name[len(JAVA):].split("/", 1)[0] if "/" in name[len(JAVA):] else "(entrypoints)"
                      for name in java)
    data = Counter(name[len(DATA):].split("/", 1)[0] for name in filenames if name.startswith(DATA))
    assets = Counter(name[len(ASSETS):].split("/", 1)[0] for name in filenames if name.startswith(ASSETS))
    recipe_types = Counter(
        name[len(DATA + "recipe/"):].split("/", 1)[0]
        for name in filenames if name.startswith(DATA + "recipe/") and name.endswith(".json")
    )
    platform = Counter()
    for line in subprocess.run(
        ["git", "grep", "-l", "-E", r"(^import [^;]*net\.neoforged\.|net\.neoforged\.neoforge\.)",
         revision, "--", JAVA], cwd=ROOT, text=True, check=True, capture_output=True,
    ).stdout.splitlines():
        if line.endswith(".java"):
            module = line.split(":", 1)[1][len(JAVA):]
            platform[module.split("/", 1)[0] if "/" in module else "(entrypoints)"] += 1
    return {
        "baseline": revision,
        "main_java": len(java),
        "main_java_with_direct_neoforge_reference": sum(platform.values()),
        "java_by_package": dict(sorted(domains.items())),
        "neoforge_references_by_package": dict(sorted(platform.items())),
        "generated_data_files": dict(sorted(data.items())),
        "generated_asset_files": dict(sorted(assets.items())),
        "recipe_groups": dict(sorted(recipe_types.items())),
        "upstream_gametest_sources": sum(name.startswith("src/gameTest/java/") and name.endswith(".java") for name in filenames),
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ref", default=BASELINE)
    args = parser.parse_args()
    print(json.dumps(audit(args.ref), indent=2))
