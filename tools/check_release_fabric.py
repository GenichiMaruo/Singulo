"""Validate the production Fabric 1.21.1 JAR and the GameTest reports of its build.

    python tools/check_release_fabric.py fabric/build

fabric/tools/rc2/verify.py compares the JAR with the pinned upstream sources and needs the Git history.
This check needs only the build output, so the publication workflow repeats it on the downloaded artifact.
"""
import argparse
import json
from pathlib import Path
import re
import struct
import xml.etree.ElementTree as ET
import zipfile

from distribution_safety import check_jar

MINECRAFT = '1.21.1'
NESTED = {f'META-INF/jars/{name}.jar' for name in ('energy-4.1.0', 'core-3.8.1', 'toml-3.8.1')}
REPORTS = {'gametest': 'rc2Test', 'seed': 'rc2Reopen', 'reopen': 'rc2Reopen'}


def properties(source):
    text = (source / 'fabric/gradle.properties').read_text(encoding='utf-8')
    return dict(line.split('=', 1) for line in text.splitlines() if '=' in line and not line.startswith('#'))


def jar_name(version):
    return f'Singulo-{version}-{MINECRAFT}-Fabric.jar'


def validate_distribution(path, version):
    if path.name != jar_name(version):
        raise RuntimeError('Version or loader in the file name does not match the source: ' + path.name)
    with zipfile.ZipFile(path) as jar:
        check_jar(jar, path.name)
        names = jar.namelist()
        meta = json.loads(jar.read('fabric.mod.json'))
        if (meta['id'], meta['version']) != ('singulo', version):
            raise RuntimeError('Wrong mod ID or version in fabric.mod.json')
        depends = meta['depends']
        if depends.get('minecraft') != '=' + MINECRAFT or not {'fabricloader', 'fabric-api', 'java'} <= depends.keys():
            raise RuntimeError('Wrong Minecraft version or missing Fabric dependency')
        if {n for n in names if n.endswith('.jar')} != NESTED:
            raise RuntimeError('Unexpected embedded libraries')
        for n in names:
            if (re.search(r'GameTests(?:\$[^/]*)?\.class$', n) or n.startswith('META-INF/neoforge')
                    or any(part in n for part in ('/singulo/test/', '/singulo/fabric/'))):
                raise RuntimeError('Test or NeoForge content in the production JAR: ' + n)
            if n.endswith('.class') and struct.unpack('>H', jar.read(n)[6:8])[0] > 65:
                raise RuntimeError('Production class requires newer than Java 21: ' + n)


def validate_report(path, sources):
    """Every test declared in the sources passed once."""
    cases = list(ET.parse(path).iter('testcase'))
    failed = [c.get('name') for c in cases if any(c.find(k) is not None for k in ('failure', 'error', 'skipped'))]
    declared = sum(f.read_text(encoding='utf-8').count('@GameTest(') for f in sources.rglob('*.java'))
    if failed or not declared or len({c.get('name') for c in cases}) != len(cases) or len(cases) != declared:
        raise RuntimeError(f'{path.name}: expected {declared} passed tests, found {len(cases)} with failures {failed}')
    return declared


def validate(build, source):
    version = properties(source)['mod_version']
    jar = build / 'libs' / jar_name(version)
    validate_distribution(jar, version)
    counts = {name: validate_report(build / f'reports/rc2/{name}.xml', source / 'fabric/src' / group / 'java')
              for name, group in REPORTS.items()}
    print(f'{jar.name}: Java 21 Fabric distribution and tests validated: {counts}')
    return jar


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument('build', type=Path)
    validate(p.parse_args().build, Path(__file__).resolve().parent.parent)
