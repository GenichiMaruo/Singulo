"""Check exact GameTest membership and completion, independently of the success count."""
import argparse
from collections import Counter
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parent.parent
OPTIONAL_NAMESPACES = {'singulo_mekanism'}
DEFAULT_NAMESPACES = ('singulo', 'singulo_prototype', 'singulo_progression', 'singulo_gunner',
                      'singulo_cable', 'singulo_rayleigh', 'singulo_panel_review', 'singulo_scaling')

# Mark annotation tokens outside Java literals and comments. Keep string values for
# template/namespace constants. The marker cannot occur as a Java identifier.
JAVA_TOKENS = re.compile(r'"""(?:\\.|(?!""").)*"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\''
                         r'|/\*.*?\*/|//[^\n]*|@\s*'
                         r'(?:(?:net\.minecraft\.gametest\.framework|net\.neoforged\.neoforge\.gametest|io\.github\.genichimaruo\.singulo\.test\.harness)\.)?GameTest\b', re.S)
TEST_MARK = '\0T'
TEST_METHOD = re.compile(TEST_MARK + r'\s*(?:\(([^)]*)\))?\s*(?:@\w+(?:\([^)]*\))?\s*)*'
                         r'public\s+static\s+void\s+(\w+)\s*\(GameTestHelper\s+\w+\)')


def mark_java_token(match):
    token = match[0]
    if token.startswith('@'):
        return TEST_MARK
    if token.startswith('/'):
        return ' '
    return token


def inventory(root=ROOT):
    """Read @GameTest methods, refusing unfamiliar declarations instead of silently skipping them."""
    entries = []
    for source_dir in ('src/main/java', 'src/gameTest/java'):
        for path in sorted((root / source_dir).rglob('*.java')):
            text = path.read_bytes().decode('utf-8')
            if 'GameTest' not in text or '@' not in text:
                continue
            text = text.replace('\r\n', '\n').replace('\r', '\n')
            text = JAVA_TOKENS.sub(mark_java_token, text)
            text = text.replace('@net.neoforged.neoforge.gametest.', '@').replace('@io.github.genichimaruo.singulo.test.harness.', '@')
            if TEST_MARK not in text:
                continue
            relative = str(path.relative_to(root))
            if not path.name.endswith('GameTests.java'):
                raise RuntimeError('Test file must belong to the gameTest source set: ' + relative)
            holder = re.search(r'@GameTestHolder\(([^)]+)\)', text)
            if not holder or '@PrefixGameTestTemplate(false)' not in text:
                raise RuntimeError(f'Unsupported test holder/prefix: {relative}')
            constants = dict(re.findall(r'(?:static\s+final\s+String)\s+(\w+)\s*=\s*"([^"]*)"', text))
            constants['Singulo.MODID'] = 'singulo'

            def string(value):
                value = value.strip()
                if value.startswith('"') and value.endswith('"'):
                    return value[1:-1]
                if value in constants:
                    return constants[value]
                raise RuntimeError(f'Unknown test constant in {relative}: {value}')

            namespace = string(holder[1])
            methods = list(TEST_METHOD.finditer(text))
            if len(methods) != text.count(TEST_MARK):
                raise RuntimeError(f'Unparsed test declaration: {relative}')
            for m in methods:
                attrs = dict(re.findall(r'(\w+)\s*=\s*([^,]+)', m[1] or ''))
                if attrs.get('required', 'true').strip() != 'true':
                    raise RuntimeError('Optional test would hide a regression: ' + m[2])
                if attrs.get('attempts', '1').strip() != '1' or attrs.get('requiredSuccesses', '1').strip() != '1':
                    raise RuntimeError('Retries must not hide unstable tests: ' + m[2])
                ns = string(attrs['templateNamespace']) if 'templateNamespace' in attrs else namespace
                entries.append({'name': f'{namespace}:{path.stem.lower()}.{m[2].lower()}', 'namespace': ns,
                                'source': str(path.relative_to(root))})
    if not entries:
        raise RuntimeError('No GameTests found')
    duplicates = [name for name, n in Counter(e['name'] for e in entries).items() if n != 1]
    if duplicates:
        raise RuntimeError('Duplicate GameTest names: ' + ', '.join(duplicates))
    return entries


MANIFEST = 'tools/gametest-inventory.txt'


def manifest_text(entries):
    """Ignore file moves; require all namespace/name pairs to stay accounted for."""
    return ''.join(f"{e['namespace']}:{e['name']}\n" for e in
                   sorted(entries, key=lambda e: (e['namespace'], e['name'])))


def require_manifest(source, entries=None):
    path = source / MANIFEST
    want = manifest_text(inventory(source) if entries is None else entries)
    have = path.read_text(encoding='utf-8') if path.is_file() else ''
    if have != want:
        added = sorted(set(want.splitlines()) - set(have.splitlines()))
        removed = sorted(set(have.splitlines()) - set(want.splitlines()))
        raise RuntimeError(f'GameTest manifest differs: added={added}, removed={removed}. '
                           'Review the delta, then run tools/check_gametests.py --write-manifest.')


def validate_report(report, expected):
    expected = set(expected)
    if not expected:
        raise RuntimeError('Empty expected test selection')
    if type(report.get('schema')) is not int or report['schema'] != 1 or report.get('complete') is not True:
        raise RuntimeError('Missing completed GameTest report')
    registered = report.get('expected', [])
    results = report.get('results', [])
    names = [r['name'] for r in results]
    if len(registered) != len(set(registered)) or set(registered) != expected:
        raise RuntimeError('Registered tests differ from source inventory')
    if len(names) != len(set(names)) or set(names) != expected:
        raise RuntimeError('Missing, unexpected or duplicate GameTest results')
    if any(r.get('status') != 'passed' or r.get('required') is not True for r in results):
        raise RuntimeError('Failed or optional GameTest result')
    if any(type(r.get('millis')) is not int or r['millis'] < 0 for r in results):
        raise RuntimeError('Invalid GameTest timing')
    return len(names)


def check(root, namespaces=DEFAULT_NAMESPACES, source=ROOT, classes=(), *, entries=None):
    if entries is None:
        entries = inventory(source)
    unknown = {e['namespace'] for e in entries} - set(DEFAULT_NAMESPACES) - OPTIONAL_NAMESPACES
    if unknown:
        raise RuntimeError('Test namespace is absent from the full suite configuration')
    namespaces = set(namespaces)
    if namespaces - {e['namespace'] for e in entries}:
        raise RuntimeError('Unknown/empty test namespace')
    classes = set(classes)
    if 'AndroidGameTests' in classes:
        android = {Path(e['source']).stem for e in entries if Path(e['source']).parent.parts[-2:] == ('test', 'android')}
        if not android:
            raise RuntimeError('Empty AndroidGameTests group')
        classes.remove('AndroidGameTests')
        classes.update(android)
    if classes - {Path(e['source']).stem for e in entries}:
        raise RuntimeError('Unknown test class')
    expected = [e['name'] for e in entries if e['namespace'] in namespaces
                and (not classes or Path(e['source']).stem in classes)]
    report = json.loads((root / 'reports/gametest/results.json').read_text())
    total = validate_report(report, expected)
    print(f'Exact GameTest membership verified: {total}; suite {report["elapsedMillis"] / 1000:.3f}s')
    return total


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--build-dir', type=Path, default=Path('build'))
    parser.add_argument('--namespaces', default=','.join(DEFAULT_NAMESPACES))
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument('--inventory', action='store_true')
    modes.add_argument('--check-manifest', action='store_true')
    modes.add_argument('--write-manifest', action='store_true')
    modes.add_argument('--list-classes', action='store_true')
    parser.add_argument('--classes', default='')
    args = parser.parse_args()
    if args.check_manifest:
        require_manifest(ROOT)
        print('GameTest manifest matches source declarations')
    elif args.write_manifest:
        (ROOT / MANIFEST).write_text(manifest_text(inventory()), encoding='utf-8', newline='\n')
    elif args.list_classes:
        entries = inventory()
        namespaces = set(args.namespaces.split(','))
        if namespaces - {e['namespace'] for e in entries}:
            parser.error('Unknown/empty test namespace')
        print(','.join(sorted({Path(e['source']).stem for e in entries if e['namespace'] in namespaces})))
    elif args.inventory:
        entries = inventory()
        print(json.dumps({'total': len(entries), 'namespaces': dict(Counter(e['namespace'] for e in entries))}, indent=2))
    else:
        check(args.build_dir, args.namespaces.split(','), classes=tuple(filter(None, args.classes.split(','))))
