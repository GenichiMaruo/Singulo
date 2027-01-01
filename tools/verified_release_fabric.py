"""Promote the Fabric 1.21.1 JAR from the exact tested and tagged source tree; never rebuild or upload here."""
import argparse
import hashlib
import io
import json
from pathlib import Path
import re
import shutil
import subprocess
import zipfile

from check_release_fabric import MINECRAFT, properties, validate
from release_artifact import select_artifact
from verified_release_1211 import api, git

BRANCH = '1.21.1-fabric'
SUFFIX = f'-{MINECRAFT}-Fabric'
TAG = r'v[0-9]+\.[0-9]+\.[0-9]+(?:-beta\.[1-9][0-9]*)?' + re.escape(SUFFIX)
# Client job -> the lines its log must contain exactly once.
CLIENTS = {
    'standard': ('SINGULO_RC2_CLIENT_OK', 'SINGULO_RC2_MENUS_OK opened=32', 'SINGULO_RC2_RENDER_OK', 'SINGULO_RC2_TOOLTIP_OK'),
    'sodium-jei': ('SINGULO_RC2_CLIENT_OK', 'SINGULO_RC2_MENUS_OK opened=32', 'SINGULO_RC2_RENDER_OK', 'SINGULO_RC2_JEI_ATTIRE_OK'),
    'camera': ('SINGULO_RC2_CAMERA_OK',),
}
# Evidence key -> (producer job, artifact name prefix)
PRODUCERS = {'build': ('build-and-gametest', 'pr-validation'),
             'upstream': ('upstream-gametests', 'upstream-gametests'),
             **{name: (f'client ({name})', f'client-{name}') for name in CLIENTS}}
# Every job of pr-validation.yml. test_actions_safety.py keeps this list and the workflow in step.
VALIDATION_JOBS = {job for job, _ in PRODUCERS.values()}


def merged_pr(repo, run, tree):
    """The one merged pull request whose tested head has the tagged tree."""
    listed = run.get('pull_requests') or api(repo, f"commits/{run['head_sha']}/pulls?per_page=100")
    if len(listed) >= 100:
        raise RuntimeError('Possibly incomplete pull request listing')
    matches = []
    for number in {p['number'] for p in listed}:
        pr = api(repo, f'pulls/{number}')
        if (pr['merged'] is True and pr['base']['ref'] == BRANCH and pr['head']['sha'] == run['head_sha']
                and pr['head']['repo']['full_name'] == repo
                and api(repo, f"git/commits/{pr['merge_commit_sha']}")['tree']['sha'] == tree):
            matches.append({'number': number, 'merge_commit': pr['merge_commit_sha']})
    if len(matches) != 1:
        raise RuntimeError('Expected exactly one merged pull request with the tested head and the tagged tree')
    return matches[0]


def inspect(repo, run_id, tag, source):
    props = properties(source)
    if tag != 'v' + props['mod_version'] + SUFFIX or props['minecraft_version'] != MINECRAFT:
        raise RuntimeError('Tag must match the checked-out Fabric version')
    if git(source, 'status', '--porcelain', '--untracked-files=all', '--ignored=matching'):
        raise RuntimeError('Verified tagged source checkout must be clean')
    run = api(repo, f'actions/runs/{run_id}')
    if not (run['conclusion'] == 'success' and run['status'] == 'completed'
            and run['event'] == 'pull_request' and run['path'] == '.github/workflows/pr-validation.yml'
            and run['head_repository']['full_name'] == repo):
        raise RuntimeError('Expected successful PR validation in this repository')
    listing = api(repo, f'actions/runs/{run_id}/jobs?per_page=100')
    jobs = {job['name']: job for job in listing['jobs']}
    if (listing['total_count'] != len(VALIDATION_JOBS) or jobs.keys() != VALIDATION_JOBS
            or any(job['conclusion'] != 'success' for job in jobs.values())):
        raise RuntimeError('Expected the complete successful Fabric validation job set')
    ref = api(repo, f'git/ref/tags/{tag}')['object']
    while ref['type'] == 'tag':
        ref = api(repo, 'git/tags/' + ref['sha'])['object']
    if ref['type'] != 'commit' or ref['sha'] != git(source, 'rev-parse', 'HEAD'):
        raise RuntimeError('Checkout does not match immutable tag')
    if api(repo, f"compare/{ref['sha']}...{BRANCH}")['status'] not in {'ahead', 'identical'}:
        raise RuntimeError(f'Release tag is not on the maintained {BRANCH} branch')
    tree = git(source, 'rev-parse', 'HEAD^{tree}')
    if api(repo, f"git/commits/{run['head_sha']}")['tree']['sha'] != tree:
        raise RuntimeError('PR source differs from tagged tree')
    pull = merged_pr(repo, run, tree)
    artifacts = api(repo, f'actions/runs/{run_id}/artifacts?per_page=100')
    selected, tested_commits = {}, set()
    for key, (job, prefix) in PRODUCERS.items():
        artifact, tested = select_artifact(artifacts, jobs[job], run['run_attempt'],
                                           re.escape(prefix) + r'-(?P<tested>[0-9a-f]{40})-attempt-(?P<attempt>[1-9][0-9]*)')
        digest = next(a for a in artifacts['artifacts'] if a['id'] == artifact['id']).get('digest') or ''
        if not re.fullmatch(r'sha256:[0-9a-f]{64}', digest):
            raise RuntimeError('Missing artifact SHA-256 digest')
        selected[key] = {**artifact, 'digest': digest}
        tested_commits.add(tested)
    if len(tested_commits) != 1:
        raise RuntimeError('Validation jobs tested different commits')
    tested, = tested_commits
    if api(repo, 'git/commits/' + tested)['tree']['sha'] != tree:
        raise RuntimeError('Actual tested merge tree differs from tagged tree')
    return {'repository': repo, 'run_id': run_id, 'run_attempt': run['run_attempt'], 'tag': tag, 'commit': ref['sha'],
            'tree': tree, 'tested_commit': tested, 'merged_pr': pull, 'version': props['mod_version'], 'artifacts': selected}


def download(metadata, destination):
    """Extract every artifact after comparing it with the digest GitHub recorded at upload."""
    for key, artifact in metadata['artifacts'].items():
        archive = subprocess.check_output(['gh', 'api', f"repos/{metadata['repository']}/actions/artifacts/{artifact['id']}/zip"])
        if 'sha256:' + hashlib.sha256(archive).hexdigest() != artifact['digest']:
            raise RuntimeError('Downloaded artifact SHA-256 mismatch')
        root = destination / key
        root.mkdir(parents=True)
        with zipfile.ZipFile(io.BytesIO(archive)) as files:
            for item in files.infolist():
                name = item.filename
                if (name.startswith('/') or '\\' in name or ':' in name or '..' in Path(name).parts
                        or (item.external_attr >> 16) & 0o170000 == 0o120000):
                    raise RuntimeError('Unsafe artifact ZIP path')
            files.extractall(root)


def validate_evidence(artifacts, source):
    """Returns the JAR once the build, the upstream tests and every client run are proven complete."""
    jar = validate(artifacts / 'build', source)
    report = json.loads((artifacts / 'upstream/parity.json').read_text(encoding='utf-8'))
    names = [r['name'] for r in report['results']]
    inventory = (source / 'tools/gametest-inventory.txt').read_text(encoding='utf-8').splitlines()
    expected = sum(not line.startswith('singulo_mekanism:') for line in inventory if line)
    if (not report['complete'] or len(set(names)) != len(names) or set(names) != set(report['expected'])
            or len(names) != expected or any(r['status'] != 'passed' for r in report['results'])):
        raise RuntimeError(f'Expected {expected} passed upstream tests')
    for client, markers in CLIENTS.items():
        log = (artifacts / client / 'client.log').read_text(encoding='utf-8', errors='replace')
        for marker in markers:
            if len(re.findall(re.escape(marker) + r'(?![\w=])', log)) != 1:
                raise RuntimeError(f'Missing or repeated marker in the {client} client: {marker}')
    return jar


def promote(metadata, artifacts, output, source):
    jar = validate_evidence(artifacts, source)
    output.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(jar, output / jar.name)
    digest = hashlib.sha256((output / jar.name).read_bytes()).hexdigest()
    (output / 'provenance.json').write_text(json.dumps({**metadata, 'jar_sha256': digest}, indent=2) + '\n')
    print(f'Promoted {jar.name}: {digest}')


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
    if a.run <= 0 or not re.fullmatch(TAG, a.tag):
        raise RuntimeError('Invalid release tag/run')
    metadata = inspect(a.repo, a.run, a.tag, a.source)
    if a.mode == 'check':
        a.metadata.write_text(json.dumps(metadata, indent=2) + '\n')
        print('Verified the Fabric CI jobs, immutable tag and actual tested source tree')
        return
    if metadata != json.loads(a.metadata.read_text()):
        raise RuntimeError('Provenance changed since the check')
    download(metadata, a.artifacts)
    promote(metadata, a.artifacts, a.output, a.source)


if __name__ == '__main__':
    main()
