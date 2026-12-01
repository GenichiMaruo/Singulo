"""Validate a production 1.20.1 JAR and its exact nonempty GameTest completion."""
import argparse
import json
from pathlib import Path
import re
import struct
import tomllib
import zipfile
from check_gametests import check, inventory, DEFAULT_NAMESPACES

COUNTS = {'forge': 1154, 'neoforge': 1154}


NATIVE_LIBRARIES = {
    'windows-x86_64/singulo_native.dll',
    'linux-x86_64/libsingulo_native.so', 'linux-aarch64/libsingulo_native.so',
    'macos-x86_64/libsingulo_native.dylib', 'macos-aarch64/libsingulo_native.dylib',
}


MIXIN_TARGETS = {
    'MixedGlassExplosionMixin': {
        'explode': 'm_46061_',
        'Level;getBlockState(': 'm_8055_',
        'ExplosionDamageCalculator;shouldBlockExplode(': 'm_6714_',
    },
    'AndroidWeaponTerrainMixin': {
        'renderLevel': 'm_109599_',
        'LevelRenderer;renderChunkLayer(': 'm_172993_',
    },
}


def check_required_mixin_mappings(jar):
    try:
        refmap = json.loads(jar.read('singulo.refmap.json'))
    except (KeyError, UnicodeDecodeError, json.JSONDecodeError) as error:
        raise RuntimeError('Production JAR is missing a readable singulo.refmap.json') from error
    for namespace, mappings in (('default', refmap.get('mappings', {})),
                                ('searge', refmap.get('data', {}).get('searge', {}))):
        for mixin, targets in MIXIN_TARGETS.items():
            entries = mappings.get(f'io/github/genichimaruo/singulo/mixin/{mixin}', {})
            for selector, srg in targets.items():
                if not any((key == selector or selector in key)
                           and f';{srg}(' in value for key, value in entries.items()):
                    raise RuntimeError(f'Missing {namespace} refmap target: {mixin} {selector} -> {srg}')


def validate(root, loader, name=None, source=None, require_native_bundle=False):
    # Read verified tagged Java declarations as data, never execute tagged tools.
    # Local/PR builds retain the explicit release-count guard.
    expected = COUNTS[loader] if source is None else sum(
        e['namespace'] in DEFAULT_NAMESPACES for e in inventory(source))
    source = Path(__file__).resolve().parent.parent if source is None else source
    if expected <= 0:
        raise RuntimeError('Empty tagged GameTest inventory')
    suffix = "F" if loader == "forge" else "N"
    log = (root / 'gametest/logs/latest.log').read_text()
    counts = re.findall(r'All ([0-9]+) required tests passed', log)
    if counts != [str(expected)]:
        raise RuntimeError(f'{loader}: expected {expected} successful tests, got {counts}')
    if check(root, source=source) != expected:
        raise RuntimeError('Source test inventory differs from release count')
    if name is None:
        properties = dict(line.split('=', 1) for line in (source / 'gradle.properties').read_text().splitlines()
                          if '=' in line and not line.startswith('#'))
        name = f"{properties['mod_name']}-{properties['mod_version']}-1.20.1{suffix}.jar"
    path = root / 'libs' / name
    with zipfile.ZipFile(path) as jar:
        check_required_mixin_mappings(jar)
        names = jar.namelist()
        if len(names) != len(set(names)) or any('ReviewHarness' in n or re.search(r'(?:GameTests(?:\$[^/]*)?|TestBuild|\w*Review(?:\$[^/]*)?)\.class$', n) or '/test/harness/' in n for n in names):
            raise RuntimeError('Duplicate entries or development GUI code in production JAR')
        for n in names:
            if n.endswith('.class') and struct.unpack('>H', jar.read(n)[6:8])[0] > 61:
                raise RuntimeError('Production class requires newer than Java 17: ' + n)
        if require_native_bundle:
            for library in sorted(NATIVE_LIBRARIES):
                entry = 'META-INF/singulo/native/' + library
                if entry not in names or not jar.getinfo(entry).file_size:
                    raise RuntimeError('Missing native library in distribution: ' + library)
        meta = tomllib.loads(jar.read('META-INF/mods.toml').decode())
        mod = next(m for m in meta['mods'] if m['modId'] == 'singulo')
        if name != f"Singulo-{mod['version']}-1.20.1{suffix}.jar":
            raise RuntimeError('Version/loader in filename does not match JAR metadata')
        deps = {d['modId']: d for d in meta['dependencies']['singulo']}
        if 'forge' not in deps or deps['minecraft']['versionRange'] != '[1.20.1]':
            raise RuntimeError('Wrong loader or Minecraft dependency')
    print(f'{loader}: {expected} tests and Java 17 distribution validated: {path}')


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--loader', choices=tuple(COUNTS), required=True)
    p.add_argument('--build-dir', type=Path, required=True)
    p.add_argument('--source', type=Path, help='Verified source checkout used for exact test membership')
    p.add_argument('--require-native-bundle', action='store_true', help='Require libraries for all supported release platforms')
    a = p.parse_args()
    validate(a.build_dir, a.loader, source=a.source, require_native_bundle=a.require_native_bundle)
