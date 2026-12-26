"""Validate a production 1.20.1 JAR and its exact nonempty GameTest completion."""
import argparse
import io
import json
from pathlib import Path
import re
import struct
import tomllib
import zipfile
from check_gametests import check, inventory, DEFAULT_NAMESPACES
from distribution_safety import check_jar

# Keep the explicit release count pinned to the same audited group data
# used by promotion; independently validate the complete test names below.
RELEASE_GROUPS = json.loads(Path(__file__).with_name('gametest_groups.json').read_text(encoding='utf8'))
COUNTS = dict.fromkeys(('forge', 'neoforge'), sum(RELEASE_GROUPS.values()))
NATIVE_RELEASE_MIN = (0, 24, 0)
STANDARD_DISTRIBUTION_MIN = (0, 26, 0)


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


def version_tuple(version):
    """'1.0.0-rc1' や '1.0.0' を (1, 0, 0) にする。リリース候補も同じ配布条件で調べる。"""
    match = re.fullmatch(r'([0-9]+)\.([0-9]+)\.([0-9]+)(?:-rc[1-9][0-9]*)?', version)
    if not match:
        raise RuntimeError(f'Unsupported release version: {version}')
    return tuple(map(int, match.groups()))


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


def check_java_only(jar):
    """Reject native code even when bundled in an embedded Java dependency."""
    for entry in jar.infolist():
        name = entry.filename.lower()
        if name.startswith('meta-inf/singulo/native/') or re.search(
                r'\.(?:dll|so(?:\.[\d.]+)?|dylib|jnilib|exe|a|lib)$', name):
            raise RuntimeError(f'Native payload in standard Java-only JAR: {entry.filename}')
        if entry.is_dir():
            continue
        with jar.open(entry) as stream:
            magic = stream.read(4)
            if (magic.startswith((b'MZ', b'\x7fELF')) or magic in
                    {bytes.fromhex(x) for x in ('feedface', 'cefaedfe', 'feedfacf', 'cffaedfe',
                                                'cafebabf', 'bfbafeca', 'bebafeca')}
                    or (magic == b'\xca\xfe\xba\xbe' and not name.endswith('.class'))):
                raise RuntimeError(f'Native binary in standard Java-only JAR: {entry.filename}')
            if name.endswith(('.jar', '.zip')):
                nested = io.BytesIO(magic + stream.read())
                with zipfile.ZipFile(nested) as archive:
                    check_java_only(archive)


def properties(source):
    return dict(line.split('=', 1) for line in (source / 'gradle.properties').read_text(encoding='utf-8').splitlines()
                if '=' in line and not line.startswith('#'))


def release_flavor(source, version):
    flavors = [line.split('=', 1)[1] for line in (source / 'gradle.properties').read_text(encoding='utf-8').splitlines()
               if line.startswith('singuloReleaseFlavor=')]
    if len(flavors) > 1 or (flavors and flavors[0] not in {'java', 'native'}):
        raise RuntimeError('Unknown or duplicate distribution flavor')
    if flavors:
        # The 0.24.1 Java-only tags still contain optional Rust source, so
        # their explicit marker takes precedence over native/Cargo.toml.
        return flavors[0]
    if (source / 'native/Cargo.toml').is_file() or NATIVE_RELEASE_MIN <= version < STANDARD_DISTRIBUTION_MIN:
        return 'native'
    return 'java' if version >= STANDARD_DISTRIBUTION_MIN else None


def check_native_bundle(archive):
    for library in sorted(NATIVE_LIBRARIES):
        entry = 'META-INF/singulo/native/' + library
        try:
            size = archive.getinfo(entry).file_size
        except KeyError as exc:
            raise RuntimeError('Missing native library in distribution: ' + library) from exc
        if not size:
            raise RuntimeError('Empty native library in distribution: ' + library)


def check_distribution(archive, label, source, version, *, require_native_bundle=False, require_java_only=False):
    flavor = release_flavor(source, version)
    if version >= STANDARD_DISTRIBUTION_MIN:
        if require_native_bundle or flavor != 'java':
            raise RuntimeError('Standard Java-only release cannot require a native bundle')
        check_jar(archive, label)
        # Also inspect nested ZIPs and older native library extensions.
        check_java_only(archive)
    elif require_java_only or flavor == 'java':
        if require_native_bundle:
            raise RuntimeError('Java-only release cannot require a native bundle')
        check_java_only(archive)
    elif require_native_bundle or flavor == 'native':
        check_native_bundle(archive)


def validate(root, loader, name=None, source=None, require_native_bundle=False, require_java_only=False):
    # Read verified tagged Java declarations as data, never execute tagged tools.
    # Local/PR builds retain the explicit release-count guard.
    explicit_source = source is not None
    source = Path(__file__).resolve().parent.parent if source is None else source
    entries = inventory(source)
    expected = sum(e['namespace'] in DEFAULT_NAMESPACES for e in entries) if explicit_source else COUNTS[loader]
    if expected <= 0:
        raise RuntimeError('Empty tagged GameTest inventory')
    suffix = "F" if loader == "forge" else "N"
    log = (root / 'gametest/logs/latest.log').read_text()
    counts = re.findall(r'All ([0-9]+) required tests passed', log)
    if counts != [str(expected)]:
        raise RuntimeError(f'{loader}: expected {expected} successful tests, got {counts}')
    # 旧タグの成果物の再検証には、当時の終了処理を許容する。
    if not explicit_source and re.search(r'Failed to remove config .*singulo-server\.toml from tracker', log):
        raise RuntimeError(f'{loader}: failed to unload singulo-server.toml after GameTests')
    if check(root, source=source, entries=entries) != expected:
        raise RuntimeError('Source test inventory differs from release count')
    props = properties(source)
    version = version_tuple(props['mod_version'])
    if name is None:
        name = f"{props['mod_name']}-{props['mod_version']}-1.20.1{suffix}.jar"
    path = root / 'libs' / name
    with zipfile.ZipFile(path) as jar:
        check_required_mixin_mappings(jar)
        names = jar.namelist()
        if len(names) != len(set(names)) or any('ReviewHarness' in n or re.search(r'(?:GameTests(?:\$[^/]*)?|TestBuild|\w*Review(?:\$[^/]*)?)\.class$', n) or '/test/harness/' in n for n in names):
            raise RuntimeError('Duplicate entries or development GUI code in production JAR')
        for n in names:
            if n.endswith('.class') and struct.unpack('>H', jar.read(n)[6:8])[0] > 61:
                raise RuntimeError('Production class requires newer than Java 17: ' + n)
        check_distribution(jar, path.name, source, version, require_native_bundle=require_native_bundle,
                           require_java_only=require_java_only)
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
    mode = p.add_mutually_exclusive_group()
    mode.add_argument('--require-native-bundle', action='store_true', help='Require libraries for all supported release platforms')
    mode.add_argument('--require-java-only', action='store_true', help='Reject native binaries in the production JAR')
    a = p.parse_args()
    validate(a.build_dir, a.loader, source=a.source, require_native_bundle=a.require_native_bundle,
             require_java_only=a.require_java_only)
