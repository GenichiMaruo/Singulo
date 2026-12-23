"""Promote the 1.21.1 NeoForge artifact from the exact tested/tagged source tree (Forge ended with 0.8.1)."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
from check_release_1211 import validate
from release_artifact import select_artifact


def api(repo, endpoint):
    return json.loads(subprocess.check_output(['gh', 'api', f'repos/{repo}/{endpoint}'], text=True))


def git(source, *args):
    return subprocess.check_output(['git', '-C', str(source), *args], text=True).strip()


# Every job of pr-validation.yml. test_actions_safety.py keeps this list and the workflow in step.
VALIDATION_JOBS = {'build-and-gametest', 'optional-mekanism', 'client-review (screens)', 'client-review (effects)',
                   'client-review (sodium-lighting)', 'client-review (sodium-effects)'}


def inspect(repo, run_id, tag, source):
    props = dict(line.split('=', 1) for line in (source / 'gradle.properties').read_text().splitlines()
                 if '=' in line and not line.startswith('#'))
    if tag != 'v' + props['mod_version'] or props['minecraft_version'] != '1.21.1':
        raise RuntimeError('Tag must match the checked-out 1.21.1 version')
    if git(source, 'status', '--porcelain', '--untracked-files=all', '--ignored=matching'):
        raise RuntimeError('Verified tagged source checkout must be clean')
    run = api(repo, f'actions/runs/{run_id}')
    if not (run['conclusion'] == 'success' and run['status'] == 'completed'
            and run['event'] == 'pull_request' and run['path'] == '.github/workflows/pr-validation.yml'
            and run['head_repository']['full_name'] == repo):
        raise RuntimeError('Expected successful PR validation in this repository')
    jobs = api(repo, f'actions/runs/{run_id}/jobs?per_page=100')['jobs']
    required = set(VALIDATION_JOBS)
    if (source / 'native/Cargo.toml').is_file():
        required.update({'native-windows-x86_64', 'native-linux-aarch64', 'native-macos-aarch64'})
    if len(jobs) != len(required) or {j['name'] for j in jobs} != required or any(j['conclusion'] != 'success' for j in jobs):
        raise RuntimeError('The NeoForge/GUI job, real Mekanism validation, every client review and all native builds for this tag must succeed')
    ref = api(repo, f'git/ref/tags/{tag}')['object']
    while ref['type'] == 'tag':
        ref = api(repo, 'git/tags/' + ref['sha'])['object']
    if ref['type'] != 'commit' or ref['sha'] != git(source, 'rev-parse', 'HEAD'):
        raise RuntimeError('Checkout does not match immutable tag')
    if api(repo, f"compare/{ref['sha']}...1.21.1")['status'] not in {'ahead', 'identical'}:
        raise RuntimeError('Release tag is not on the maintained 1.21.1 branch')
    tree = git(source, 'rev-parse', 'HEAD^{tree}')
    if api(repo, f"git/commits/{run['head_sha']}")['tree']['sha'] != tree:
        raise RuntimeError('PR source differs from tagged tree')
    artifacts = api(repo, f'actions/runs/{run_id}/artifacts?per_page=100')
    producer = next(job for job in jobs if job['name'] == 'build-and-gametest')
    artifact, tested = select_artifact(
        artifacts, producer, run['run_attempt'],
        r'pr-validation-(?P<tested>[0-9a-f]{40})(?:-attempt-(?P<attempt>[1-9][0-9]*))?')
    selected = {'neoforge': artifact}
    if api(repo, 'git/commits/' + tested)['tree']['sha'] != tree:
        raise RuntimeError('Actual tested merge tree differs from tagged tree')
    return {'repository': repo, 'run_id': run_id, 'run_attempt': run['run_attempt'],
            'tag': tag, 'commit': ref['sha'], 'tree': tree, 'tested_commit': tested,
            'version': props['mod_version'], 'mod_name': props['mod_name'], 'artifacts': selected}


def promote(metadata, artifacts, output, source):
    output.mkdir(parents=True, exist_ok=True)
    hashes = {}
    for loader, suffix in [('neoforge', 'N')]:
        root = artifacts / metadata['artifacts'][loader]['name']
        name = f"{metadata['mod_name']}-{metadata['version']}-1.21.1{suffix}.jar"
        validate(root, loader, name, source=source)
        gui = (root / 'gui-review/logs/latest.log').read_text()
        pixels = json.loads((root / 'gui-review/inventory-pixels.json').read_text())
        if 'SINGULO_GUI_COMPLETE 22' not in gui or 'SINGULO_SEARCH_COMPLETE' not in gui or 'SINGULO_HANDBOOK_SEARCH_COMPLETE' not in gui or 'SINGULO_MACHINE_GUI_COMPLETE 250' not in gui or len(list((root / 'gui-review/screenshots').glob('*.png'))) != 273:
            raise RuntimeError('Missing real GUI/search validation for ' + loader)
        if 'SINGULO_JEI_SYNC_COMPLETE' not in gui:
            raise RuntimeError('Missing bidirectional JEI search validation')
        if len(pixels) != 3 or sum(p['checked_empty_slot_centers'] for p in pixels) != 105:
            raise RuntimeError('Missing inventory PNG verification for ' + loader)
        machine = json.loads((root / 'gui-review/machine-pixels.json').read_text())
        if (machine.get('machine_captures') != 250 or machine.get('headers_without_title_status_overlap') != 80
                or machine.get('generator_font_probes') != 5 or machine.get('jet_forge_inventory_slots') != 700
                or machine.get('supply_port_inventory_slots') != 350 or machine.get('supply_port_tooltips') != 5
                or set(machine.get('languages', [])) != {'ja_jp', 'en_us', 'zh_cn', 'zh_tw', 'ko_kr'}):
            raise RuntimeError('Missing machine PNG verification for ' + loader)
        target = output / name
        shutil.copyfile(root / 'libs' / name, target)
        hashes[loader] = hashlib.sha256(target.read_bytes()).hexdigest()
        print(f'Promoted {name}: {hashes[loader]}')
    return hashes


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('mode', choices=('check', 'promote'))
    p.add_argument('--repo', required=True)
    p.add_argument('--run', type=int, required=True)
    p.add_argument('--tag', required=True)
    p.add_argument('--source', type=Path, required=True)
    p.add_argument('--metadata', type=Path, default=Path('verified-release.json'))
    p.add_argument('--artifacts', type=Path, default=Path('verified-artifacts'))
    p.add_argument('--output', type=Path, default=Path('release-artifacts'))
    a = p.parse_args()
    if a.run <= 0 or not re.fullmatch(r'v[0-9]+\.[0-9]+\.[0-9]+(?:-rc[1-9][0-9]*)?', a.tag):
        raise RuntimeError('Invalid release tag/run')
    metadata = inspect(a.repo, a.run, a.tag, a.source)
    if a.mode == 'promote':
        if metadata != json.loads(a.metadata.read_text()):
            raise RuntimeError('Provenance changed during artifact download')
        hashes = promote(metadata, a.artifacts, a.output, a.source)
        (a.output / 'provenance.json').write_text(json.dumps({**metadata, 'jar_sha256': hashes}, indent=2) + '\n')
    else:
        a.metadata.write_text(json.dumps(metadata, indent=2) + '\n')
        if os.environ.get('GITHUB_OUTPUT'):
            with open(os.environ['GITHUB_OUTPUT'], 'a') as output:
                for loader in ('neoforge',):
                    output.write(f"{loader}_artifact={metadata['artifacts'][loader]['name']}\n")
        print('Verified the NeoForge CI jobs, immutable tag and actual tested source tree')


if __name__ == '__main__':
    main()
