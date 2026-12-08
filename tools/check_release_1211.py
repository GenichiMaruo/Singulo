"""Validate a production 1.21.1 JAR and its exact nonempty GameTest completion."""
import argparse
import io
from pathlib import Path
import re
import struct
import tomllib
import zipfile
from check_gametests import check, inventory, require_manifest, DEFAULT_NAMESPACES

# 0.9.0 以降の 1.21.1 は NeoForge 版のみ（Forge 版は 0.8.1 まで）
LOADERS = ('neoforge',)
def reject_native_members(jar, depth=0):
    # Since 0.26.0 every distribution is Java only: CurseForge's automatic review rejects native code.
    if depth > 5:
        raise RuntimeError('Too many nested archives in Java-only distribution')
    for member in jar.infolist():
        name = member.filename
        if name.startswith('META-INF/singulo/native/') or re.search(r'\.(?:dll|dylib|so(?:\.\d+)*|exe)$', name, re.I):
            raise RuntimeError('Native library in Java-only distribution: ' + name)
        if name.lower().endswith('.jar'):
            if member.file_size > 12 * 1024 * 1024:
                raise RuntimeError('Oversized nested JAR in Java-only distribution: ' + name)
            with zipfile.ZipFile(io.BytesIO(jar.read(member))) as nested:
                reject_native_members(nested, depth + 1)


def validate(root, loader, name=None, source=None):
    if loader not in LOADERS:
        raise RuntimeError(f"Unsupported Minecraft 1.21.1 loader: {loader}")
    # Old tags predate the manifest. Parse their declarations, never their code.
    local = source is None
    source = Path(__file__).resolve().parent.parent if local else source
    entries = inventory(source)
    if local:
        require_manifest(source, entries)
    expected = sum(e['namespace'] in DEFAULT_NAMESPACES for e in entries)
    if expected <= 0:
        raise RuntimeError('Empty tagged GameTest inventory')
    log = (root / 'gametest/logs/latest.log').read_text()
    counts = re.findall(r'All ([0-9]+) required tests passed', log)
    if counts != [str(expected)]:
        raise RuntimeError(f'{loader}: expected {expected} successful tests, got {counts}')
    if check(root, source=source, entries=entries) != expected:
        raise RuntimeError('Source test inventory differs from release count')
    if name is None:
        properties = dict(line.split('=', 1) for line in (source / 'gradle.properties').read_text().splitlines()
                          if '=' in line and not line.startswith('#'))
        name = f"{properties['mod_name']}-{properties['mod_version']}-1.21.1N.jar"
    path = root / 'libs' / name
    with zipfile.ZipFile(path) as jar:
        names = jar.namelist()
        if len(names) != len(set(names)) or any('ReviewHarness' in n
                or re.search(r'(?:Review(?:Checks)?|GameTests|TestBuild)(?:\$[^/]*)?\.class$', n)
                or '/test/harness/' in n or '/singulo/review/' in n for n in names):
            raise RuntimeError('Duplicate entries or development GUI code in production JAR')
        for n in names:
            if n.endswith('.class') and struct.unpack('>H', jar.read(n)[6:8])[0] > 65:
                raise RuntimeError('Production class requires newer than Java 21: ' + n)
        reject_native_members(jar)
        meta = tomllib.loads(jar.read('META-INF/neoforge.mods.toml').decode())
        mod = next(m for m in meta['mods'] if m['modId'] == 'singulo')
        if name != f"Singulo-{mod['version']}-1.21.1N.jar":
            raise RuntimeError('Version/loader in filename does not match JAR metadata')
        deps = {d['modId']: d for d in meta['dependencies']['singulo']}
        if loader not in deps or deps['minecraft']['versionRange'] != '[1.21.1]':
            raise RuntimeError('Wrong loader or Minecraft dependency')
    print(f'{loader}: {expected} tests and Java 21 distribution validated: {path}')


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--loader', choices=LOADERS, required=True)
    p.add_argument('--build-dir', type=Path, required=True)
    p.add_argument('--source', type=Path, help='Verified source checkout used for exact test membership')
    a = p.parse_args()
    validate(a.build_dir, a.loader, source=a.source)
