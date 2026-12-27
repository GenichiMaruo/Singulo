"""Stage the upstream server tests separately from the distributable Fabric mod."""
import argparse
import json
from pathlib import Path
import re

from sources import PACKAGE, convert, fabric_calls
from stage import FABRIC, upstream, write, apply_patches, save_patches

PATCHES = FABRIC / "src/rc2Parity/patches"
# These four suites instantiate Mekanism classes that are only available on NeoForge.
EXCLUDED = {"MekanismQioGameTests", "MekanismStockGameTests", "MekanismGameTests", "MekanismCardboardGameTests"}
HOLDER = r'@(?:net\.neoforged\.neoforge\.gametest\.)?GameTestHolder\(([^)]+)\)'
PREFIX = r'@(?:net\.neoforged\.neoforge\.gametest\.)?PrefixGameTestTemplate\(false\)'


def adapt_test(source):
    holder = re.search(HOLDER, source)
    if holder:
        namespace = holder[1].strip('"') if holder[1] != 'Singulo.MODID' else 'singulo'
        source = re.sub(HOLDER + r'\s*' + PREFIX + r'\s*', '', source)
        source = re.sub(r'import net\.neoforged\.neoforge\.gametest\..*;\n', '', source)
        source = re.sub(r'private (\w+GameTests\(\))', r'public \1', source)
        source = re.sub(r'(@GameTest\([^)]*?\btemplate\s*=\s*)("[a-z_]+"|[A-Z]+)',
                        lambda m: m[1] + '"' + namespace + ':" + ' + m[2], source)
    source = fabric_calls(convert(source))
    platform = PACKAGE + '.platform.'
    for receiver in ('h.getLevel()', 'helper.getLevel()', 'filled.getResult()', 'printer'):
        for call, target in [('getCapability', 'get'), ('invalidateCapabilities', 'invalidate')]:
            source = source.replace(receiver + '.' + call + '(', platform + 'capabilities.Capabilities.' + target + '(' + receiver + ', ')
    return source


def suites():
    for path, data in upstream("src/gameTest/java"):
        if path.stem in EXCLUDED:
            continue
        name = Path(*path.parts[3:])
        yield name, adapt_test(data.decode("utf-8").replace("\r\n", "\n"))


def stage_java(destination):
    for name, source in suites():
        write(destination / name, source)
    apply_patches(destination, PATCHES)


def stage_resources(destination, selection):
    registered = []
    requested = set(filter(None, selection.split(",")))
    for path, source in suites():
        if not path.name.endswith('GameTests.java') or (requested and path.stem not in requested):
            continue
        registered.append('.'.join(path.with_suffix('').parts))
    missing = requested - {name.rsplit('.', 1)[-1] for name in registered}
    if missing or not registered:
        raise ValueError(f"Unknown or unavailable suites: {sorted(missing)}")
    metadata = {
        "schemaVersion": 1, "id": "singulo-parity-tests", "version": "1.0.0",
        "name": "Singulo upstream test fixtures (Fabric)", "environment": "server",
        "entrypoints": {"main": [PACKAGE + ".test.harness.ParityBootstrap"], "fabric-gametest": sorted(registered)},
        "mixins": ["singulo.parity.mixins.json"],
        "depends": {"fabric-gametest-api-v1": "*", "singulo": "*"},
    }
    write(destination / 'fabric.mod.json', json.dumps(metadata, indent=2) + '\n')
    for path, data in upstream("src/gameTest/resources", "docs/examples/recipe-pack"):
        name = Path(*path.parts[3:])
        if path.parts[0] == "docs":
            name = Path('fixtures/recipe-pack') / name
        write(destination / name, data)
    print(f"Selected {len(registered)} upstream test suites")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("java", "resources", "save"))
    parser.add_argument("directory", type=Path)
    parser.add_argument("--classes", default="")
    args = parser.parse_args()
    if args.action == "java":
        stage_java(args.directory)
    elif args.action == "resources":
        stage_resources(args.directory, args.classes)
    else:
        save_patches(args.directory, suites, PATCHES)
