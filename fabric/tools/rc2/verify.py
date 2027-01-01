"""Validate the remapped release candidate against the pinned upstream tree and live evidence."""
from __future__ import annotations

import argparse
from collections import Counter
import csv
from io import BytesIO
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET
from zipfile import ZipFile

from sources import JAVA, REVISION
from stage import FABRIC, java_sources, resources, upstream


def check(value, message):
    if not value:
        raise ValueError(message)


def exact(actual, expected, label):
    actual, expected = set(actual), set(expected)
    missing, extra = expected - actual, actual - expected
    check(not missing and not extra, f"{label}: missing {sorted(missing)[:12]}, extra {sorted(extra)[:12]}")


def rows(name):
    with (FABRIC / name).open(encoding="utf-8", newline="") as source:
        yield from csv.DictReader(source, delimiter="\t")


def validate_pack(path, source):
    expected = {Path(*name.parts[len(source.parts):]).as_posix(): content
                for name, content in upstream(source.as_posix())}
    check("pack.mcmeta" in expected, f"Missing pack.mcmeta at {source}")
    with ZipFile(path) as pack:
        files = [name for name in pack.namelist() if not name.endswith("/")]
        exact(files, expected, path.name)
        check(len(files) == len(expected), f"Duplicate files in {path.name}")
        for name, content in expected.items():
            check(pack.read(name) == content, f"Incorrect {name} in {path.name}")
    print(f"Verified {len(files)} original files in {path.name}")


def validate_jar(path):
    print(f"Checking {path.name} against {REVISION[:12]}")
    with ZipFile(path) as jar:
        names = {n for n in jar.namelist() if not n.endswith("/")}
        check(not [k for k, count in Counter(jar.namelist()).items() if count > 1], "Duplicate archive entries")
        bad = jar.testzip()
        check(not bad, f"Corrupt file {bad}")
        meta = json.loads(jar.read("fabric.mod.json"))
        check(meta["id"] == "singulo" and meta["depends"]["minecraft"] == "=1.21.1", "Wrong mod or game version")
        check(meta["icon"] in names and meta["environment"] == "*", "Incomplete Fabric metadata")
        check({"java", "fabricloader", "fabric-api", "team_reborn_energy"} <= meta["depends"].keys(), "Missing runtime dependency")
        for group in ("main", "client", "jade", "jei_mod_plugin"):
            for cls in meta["entrypoints"][group]:
                check(cls.replace(".", "/") + ".class" in names, f"Missing {group} entrypoint {cls}")
        for item in json.loads(jar.read("waila_plugins.json"))["singulo:machine"]["entrypoints"].values():
            check(item.replace(".", "/") + ".class" in names, f"Missing WTHIT class {item}")
        check(jar.read(meta["accessWidener"]).splitlines()[0].split() == [b"accessWidener", b"v2", b"intermediary"],
              "Unremapped or absent access widener")
        nested = {entry["file"] for entry in meta["jars"]}
        exact(nested, {f"META-INF/jars/{name}" for name in ("energy-4.1.0.jar", "core-3.8.1.jar", "toml-3.8.1.jar")},
              "Embedded libraries")
        for lib in nested:
            with ZipFile(BytesIO(jar.read(lib))) as inner:
                check("fabric.mod.json" in inner.namelist(), f"Not loadable as a Fabric dependency: {lib}")
        exact((n for n in names if n.endswith(".jar")), nested, "Unexpected dependency")
        configs = {v if isinstance(v, str) else v["config"] for v in meta["mixins"]}
        exact((n for n in names if n.endswith(".mixins.json")), configs, "Mixin configs")
        mixins = set()
        for cfg in configs:
            obj = json.loads(jar.read(cfg))
            for side in ("mixins", "client", "server"):
                for entry in obj.get(side, []):
                    mixin = obj["package"].replace(".", "/") + "/" + entry + ".class"
                    check(mixin in names and mixin not in mixins, f"Missing/duplicate mixin {mixin}")
                    mixins.add(mixin)
        # Each normal source must be represented. Inner classes may be compiler-generated.
        classes = {n for n in names if n.endswith(".class")}
        java = {name for name, _ in java_sources()}
        adapters = FABRIC / "src/rc2/java"
        java.update(p.relative_to(adapters) for p in adapters.rglob("*.java"))
        top = {n.with_suffix(".class").as_posix() for n in java if n.name != "package-info.java"}
        exact((n for n in classes if "$" not in n), top, "Production classes")
        for cls in classes:
            check(cls.split("$", 1)[0].removesuffix(".class") + ".class" in top, f"Stale nested class {cls}")
            bytecode = jar.read(cls)
            check(not any(key in bytecode for key in (b"net/neoforged/", b"net/minecraft/client/Minecraft;",
                      b"net/minecraft/world/item/ItemStack;", b"mezz/jei/api/neoforge/")), f"Unmapped reference in {cls}")
            if b"Lorg/spongepowered/asm/mixin/Mixin;" in bytecode:
                check(cls in mixins, f"Unregistered mixin {cls}")
        check(not any(n.startswith(("META-INF/neoforge", "fixtures/", "resourcepacks/singulo_hd/",
                                    JAVA.as_posix() + "/test/", JAVA.as_posix() + "/fabric/"))
                      or n.endswith(("GameTests.class", ".java", ".patch")) for n in names), "Test or legacy content in artifact")

        expected = set()
        data_ids = {}
        recipes = {}
        # These three source recipes must remain editable with their upstream patch keys.
        # The loader converts them after merge. Reject any other unconverted data.
        legacy = {
            "precision_assembler/android_gas_tank_upgrade": ["neoforge:conditions", "neoforge:mod_loaded"],
            "precision_assembler/android_dual_tank_upgrade": ["neoforge:conditions", "neoforge:mod_loaded"],
            "compressor/compressed_block_2_mixed": ["neoforge:components"],
        }
        for name, data in resources():
            expected.add(name)
            check(name in names and jar.read(name) == data, f"Resource mismatch: {name}")
            if name.endswith(".json"):
                parsed = json.loads(data)
                allowed = []
                if name.startswith("data/singulo/recipe/"):
                    recipe = name.removeprefix("data/singulo/recipe/")[:-5]
                    recipes[recipe] = parsed["type"]
                    allowed = legacy.get(recipe, [])
                    if "neoforge:conditions" in allowed:
                        check(parsed["neoforge:conditions"] == [{"type": "neoforge:mod_loaded", "modid": "mekanism"}],
                              f"Unexpected optional condition in {recipe}")
                check(re.findall(r'neoforge:[a-z0-9_./-]*', data.decode("utf-8")) == allowed
                      and b'"neoforge_data"' not in data, f"Unexpected NeoForge format in {name}")
                for category, prefix in (("block", "assets/singulo/blockstates/"), ("advancement", "data/singulo/advancement/"),
                                         ("recipe", "data/singulo/recipe/")):
                    if name.startswith(prefix) and not {"fabric:load_conditions", "neoforge:conditions"}.intersection(parsed):
                        value = "singulo:" + name[len(prefix):-5]
                        data_ids.setdefault(category, set()).add(value)
        exact((n for n in names if n.startswith(("data/", "assets/"))),
              (n for n in expected if n.startswith(("data/", "assets/"))), "Pack content")
        baseline = list(rows("rc2-baseline-recipes.tsv"))
        check(len(baseline) == len(recipes) == 675, "Incomplete recipe inventory")
        exact(recipes.items(), ((r["RC2_recipe"], r["type"]) for r in baseline), "Recipe IDs and types")
        languages = {Path(n).stem: json.loads(jar.read(n)) for n in names if n.startswith("assets/singulo/lang/")}
        exact(languages, ("ja_jp", "en_us", "ko_kr", "zh_cn", "zh_tw"), "Translations")
        for locale, messages in languages.items():
            exact(messages, languages["en_us"], locale)
            check(len(messages) >= 5876, f"Missing translations in {locale}")
        sounds = json.loads(jar.read("assets/singulo/sounds.json"))
        for key, sound in sounds.items():
            for ref in sound["sounds"]:
                if isinstance(ref, dict):
                    if ref.get("type") == "event":
                        continue
                    ref = ref["name"]
                if ref.startswith("singulo:"):
                    check(f"assets/singulo/sounds/{ref[8:]}.ogg" in names, f"Missing audio for {key}")
        data_ids["sound_event"] = {"singulo:" + k for k in sounds}
        counts = {k: len(v) for k, v in data_ids.items()}
        check(counts == {"block": 344, "recipe": 673, "advancement": 80, "sound_event": 312}, f"Unexpected counts {counts}")
        print(f"{len(classes)} classes, {len(mixins)} mixins, {len(expected)} resource files, "
              f"{len(languages['en_us'])} keys x 5 locales")
        return data_ids


def validate_live(path, expected):
    registries = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        key, value = line.split("\t")
        ids = registries.setdefault(key.removeprefix("minecraft:"), set())
        check(value not in ids, f"Duplicate live ID {key} {value}")
        ids.add(value)
    # The snapshots are from actual servers using the old and new normal jars. Recipes
    # have a separate inventory because optional Mekanism entries are conditional.
    inventory = list(rows("rc2-registry.tsv"))
    live = {(k, v) for k, ids in registries.items() if k != "recipe" for v in ids}
    exact(live, ((r["registry"].removeprefix("minecraft:"), r["id"]) for r in inventory if r["rc2"] == "yes"),
          "Registry IDs")
    for row in inventory:
        key = row["registry"].removeprefix("minecraft:")
        if row["rc2"] != "yes":
            rule, new_id = row["rc2"].split(":")
            check(rule in ("convert", "alias") and "singulo:" + new_id in registries[key],
                  f"Unresolved legacy registry target {row}")
    for key, ids in expected.items():
        exact(registries.get(key, set()), ids, key)
    for category, count in {"item": 678, "menu": 32, "block_entity_type": 102, "entity_type": 34,
                            "data_component_type": 34, "fluid": 14}.items():
        check(len(registries[category]) == count, f"Incorrect registry size: {category}")
    print("Live registries verified:", {k: len(v) for k, v in sorted(registries.items())})


def validate_xml(path):
    tests = list(ET.parse(path).iter("testcase"))
    failures = [case.attrib.get("name") for case in tests if any(case.find(k) is not None for k in ("failure", "error", "skipped"))]
    check(tests and not failures, f"Empty or incomplete test suite {path}: {failures}")
    group = "rc2Reopen" if path.name in ("seed.xml", "reopen.xml") else "rc2Test"
    expected = []
    for source in (FABRIC / "src" / group / "java").rglob("*.java"):
        text = source.read_text(encoding="utf-8")
        names = re.findall(r"@GameTest\([^)]*\)\s+public (?:static )?void (\w+)\(", text)
        check(len(names) == text.count("@GameTest("), f"Could not enumerate {source.name}")
        expected.extend(f"{source.stem}.{name}".lower() for name in names)
    exact((case.attrib["name"] for case in tests), expected, group)
    check(len(tests) == len(expected), f"Duplicate test results in {path.name}")
    print(f"{len(tests)} successful GameTests in {path.name}")


def validate_parity(path, full):
    result = json.loads(path.read_text(encoding="utf-8"))
    check(result["complete"], "Incomplete upstream test report")
    tests = result["results"]
    names = [v["name"] for v in tests]
    check(len(set(names)) == len(names) and len(names) > 0, "Empty or duplicated tests")
    exact(names, result["expected"], "Expected upstream tests")
    failed = [v["name"] for v in tests if v["status"] != "passed"]
    check(not failed, f"{len(failed)} upstream failures: {failed[:15]}")
    if full:
        # NeoForge records namespace:method, Fabric runs class.method. Method
        # names are unique across all 310 suites in the pinned revision.
        (_, data), = upstream("tools/gametest-inventory.txt")
        methods = [row.split(":", 1)[1] for row in data.decode().splitlines()
                   if not row.startswith("singulo_mekanism:")]
        check(len(tests) == len(methods) == 2116,
              f"Expected all 2116 portable upstream tests, found {len(tests)}")
        exact((name.rsplit(".", 1)[-1] for name in names), methods, "Portable upstream test methods")
    print(f"{len(tests)} successful upstream tests in {path.name}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--hd", type=Path)
    parser.add_argument("--example", type=Path)
    parser.add_argument("--live", type=Path)
    parser.add_argument("--test", type=Path, action="append", default=[])
    parser.add_argument("--parity", type=Path)
    parser.add_argument("--full", action="store_true")
    args = parser.parse_args()
    if args.live and not args.jar:
        parser.error("--live requires --jar")
    if args.full and not args.parity:
        parser.error("--full requires --parity")
    if not (args.jar or args.test or args.parity or args.hd or args.example):
        parser.error("Specify at least one artifact to verify")
    if args.hd:
        validate_pack(args.hd, Path("src/generated/resources/resourcepacks/singulo_hd"))
    if args.example:
        validate_pack(args.example, Path("docs/examples/recipe-pack"))
    if args.jar:
        ids = validate_jar(args.jar)
        if args.live:
            validate_live(args.live, ids)
    for report in args.test:
        validate_xml(report)
    if args.parity:
        validate_parity(args.parity, args.full)
