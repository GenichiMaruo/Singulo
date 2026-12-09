"""Validate a production 26.1.2 JAR and its exact nonempty GameTest completion."""
import argparse
from pathlib import Path
import re
import struct
try:
    import tomllib
except ModuleNotFoundError:  # Local Python 3.10 validation; CI uses Python 3.12.
    import tomli as tomllib
import zipfile
from check_gametests import check, inventory, require_manifest, DEFAULT_NAMESPACES
from distribution_safety import check_jar

# 26.1.2 is NeoForge-only, without Mekanism integration.
COUNTS = {'neoforge': 1226}
NATIVE_LIBRARIES = (
    'linux-x86_64/libsingulo_native.so',
    'linux-aarch64/libsingulo_native.so',
    'windows-x86_64/singulo_native.dll',
    'macos-aarch64/libsingulo_native.dylib',
    'macos-x86_64/libsingulo_native.dylib',
)


def validate(root, loader, name=None, source=None, require_native_bundle=False):
    # Tagged archives use their declarations, never their Python. Local CI also
    # checks the exact manifest tracked with this branch.
    tagged_source = source is not None
    source = Path(__file__).resolve().parent.parent if source is None else source
    ordinary_java_build = (source / 'tools/distribution_safety.py').is_file() and not (source / 'native/Cargo.toml').is_file()
    entries = inventory(source)
    if ordinary_java_build:
        require_manifest(source, entries)
    expected = sum(e['namespace'] in DEFAULT_NAMESPACES for e in entries)
    properties = dict(line.split('=', 1) for line in (source / 'gradle.properties').read_text().splitlines()
                      if '=' in line and not line.startswith('#'))
    flavor = properties.get('singuloReleaseFlavor', 'java' if ordinary_java_build else 'native')
    if flavor not in {'java', 'native'}:
        raise RuntimeError('Unknown Singulo release flavor: ' + flavor)
    forbid_native_bundle = flavor == 'java'
    if forbid_native_bundle and require_native_bundle:
        raise RuntimeError('Cannot require a native bundle in the Java distribution')
    require_native_bundle = require_native_bundle or (
        tagged_source and not forbid_native_bundle and (source / 'native/Cargo.toml').is_file())
    if expected <= 0:
        raise RuntimeError('Empty tagged GameTest inventory')
    log = (root / 'gametest/logs/latest.log').read_text()
    validate_completion(log, expected)
    parse_errors = sorted(set(re.findall(r"Couldn't parse data file '(singulo:[^']+)'", log)))
    if parse_errors:
        raise RuntimeError('Singulo game data failed to load: ' + ', '.join(parse_errors))
    if check(root, source=source) != expected:
        raise RuntimeError('Source test inventory differs from release count')
    if name is None:
        name = f"{properties['mod_name']}-{properties['mod_version']}-26.1.2N.jar"
    path = root / 'libs' / name
    validate_distribution(path, loader, require_native_bundle=require_native_bundle,
                          forbid_native_bundle=forbid_native_bundle)
    if ordinary_java_build:
        with zipfile.ZipFile(path) as jar:
            check_jar(jar, path.name)
    print(f'{loader}: {expected} tests and Java 25 distribution validated: {path}')


def validate_completion(log, expected):
    counts = re.findall(r'All ([0-9]+) required tests passed', log)
    if counts != [str(expected + 1)]:
        raise RuntimeError(f'expected {expected} custom + 1 vanilla successful tests, got {counts}')
    # Official GameTestInstances.bootstrap uses TestData(..., required=false).
    # We still require its successful execution explicitly; custom tests remain required.
    builtins = re.findall(r'SINGULO_VANILLA_TEST (\S+) (\S+) required=(\S+)', log)
    if builtins != [('minecraft:always_pass', 'passed', 'false')]:
        raise RuntimeError('Missing, failed or duplicate vanilla always_pass evidence')


def validate_distribution(path, loader="neoforge", require_native_bundle=False, forbid_native_bundle=False):
    """Inspect packaging independently; this alone never certifies release readiness."""
    name = path.name
    with zipfile.ZipFile(path) as jar:
        names = jar.namelist()
        if len(names) != len(set(names)) or any('ReviewHarness' in n or 'ReviewScreenshot' in n or 'ReviewLightmap' in n or 'ReviewEnvironment' in n
                or re.search(r'(?:GameTests(?:\$[^/]*)?|TestBuild)\.class$', n)
                or '/test/harness/' in n or '/singulo/review/' in n
                or n == 'singulo-test-suites.list' or '/compat/mekanism/' in n for n in names):
            raise RuntimeError('Duplicate entries or development GUI code in production JAR')
        for n in names:
            if n.endswith('.class') and struct.unpack('>H', jar.read(n)[6:8])[0] > 69:
                raise RuntimeError('Production class requires newer than Java 25: ' + n)
        if forbid_native_bundle:
            for n in names:
                normalized = n.lower()
                if (normalized.startswith('meta-inf/singulo/native/')
                        or re.search(r'\.(?:dll|exe|dylib|jnilib|so(?:\.\d+)*|jar|zip)$', normalized)):
                    raise RuntimeError('Native or nested payload in Java-only distribution: ' + n)
        if require_native_bundle:
            for library in NATIVE_LIBRARIES:
                entry = 'META-INF/singulo/native/' + library
                if entry not in names or not jar.getinfo(entry).file_size:
                    raise RuntimeError('Missing native library in distribution: ' + library)
        meta = tomllib.loads(jar.read('META-INF/neoforge.mods.toml').decode())
        mod = next(m for m in meta['mods'] if m['modId'] == 'singulo')
        if name != f"Singulo-{mod['version']}-26.1.2N.jar":
            raise RuntimeError('Version/loader in filename does not match JAR metadata')
        dependencies = meta['dependencies']['singulo']
        deps = {d['modId']: d for d in dependencies}
        if len(deps) != len(dependencies):
            raise RuntimeError('Duplicate mod dependency')
        if 'mekanism' in deps or 'forge' in deps:
            raise RuntimeError('Unsupported dependency in the NeoForge-only non-Mekanism port')
        if loader not in deps or deps['minecraft']['versionRange'] != '[26.1.2]' or deps[loader].get('type') != 'required' or deps['minecraft'].get('type') != 'required':
            raise RuntimeError('Wrong loader or Minecraft dependency')


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--loader', choices=tuple(COUNTS), required=True)
    p.add_argument('--build-dir', type=Path, required=True)
    p.add_argument('--source', type=Path, help='Verified source checkout used for exact test membership')
    p.add_argument('--require-native-bundle', action='store_true')
    a = p.parse_args()
    validate(a.build_dir, a.loader, source=a.source, require_native_bundle=a.require_native_bundle)
