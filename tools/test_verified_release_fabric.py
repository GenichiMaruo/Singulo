"""Fail-closed checks of the Fabric release provenance and evidence, without network access."""
import copy
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import check_release_fabric as check
import verified_release_fabric as release

ROOT = Path(__file__).resolve().parent.parent
TAG = 'v1.0.0-beta.1-1.21.1-Fabric'


class ProvenanceTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.source = Path(tmp.name)
        (self.source / 'fabric').mkdir()
        self.version('1.0.0-beta.1')
        self.head, self.tested, self.merge, self.tree = 'a' * 40, 'b' * 40, 'e' * 40, 'c' * 40
        self.jobs = [{'id': i + 1, 'name': job, 'conclusion': 'success', 'started_at': '2027-01-02T10:00:00Z',
                      'completed_at': '2027-01-02T10:10:00Z'} for i, (job, _) in enumerate(release.PRODUCERS.values())]
        self.artifacts = [{'id': i + 1, 'name': f'{prefix}-{self.tested}-attempt-1', 'expired': False,
                           'created_at': '2027-01-02T10:09:00Z', 'digest': 'sha256:' + 'd' * 64}
                          for i, (_, prefix) in enumerate(release.PRODUCERS.values())]
        self.run = {'status': 'completed', 'conclusion': 'success', 'event': 'pull_request', 'run_attempt': 1,
                    'path': '.github/workflows/pr-validation.yml', 'head_repository': {'full_name': 'owner/repo'},
                    'head_sha': self.head, 'pull_requests': [{'number': 7}]}
        self.pull = {'merged': True, 'base': {'ref': '1.21.1-fabric'}, 'merge_commit_sha': self.merge,
                     'head': {'sha': self.head, 'repo': {'full_name': 'owner/repo'}}}
        self.compare = {'status': 'identical'}
        self.trees = {self.head: self.tree, self.tested: self.tree, self.merge: self.tree}

    def version(self, value):
        (self.source / 'fabric/gradle.properties').write_text(f'minecraft_version=1.21.1\nmod_version={value}\n')

    def inspect(self, dirty=''):
        def api(_repo, endpoint):
            if endpoint.startswith('git/commits/'):
                return {'tree': {'sha': self.trees[endpoint.rsplit('/', 1)[1]]}}
            return copy.deepcopy({
                'actions/runs/1': self.run, 'pulls/7': self.pull,
                'commits/' + self.head + '/pulls?per_page=100': [{'number': 7}],
                'actions/runs/1/jobs?per_page=100': {'total_count': len(self.jobs), 'jobs': self.jobs},
                'actions/runs/1/artifacts?per_page=100': {'total_count': len(self.artifacts), 'artifacts': self.artifacts},
                'git/ref/tags/' + TAG: {'object': {'type': 'commit', 'sha': self.merge}},
                f'compare/{self.merge}...1.21.1-fabric': self.compare}[endpoint])

        def git(_source, *args):
            return dirty if args[0] == 'status' else self.tree if args[-1] == 'HEAD^{tree}' else self.merge
        with patch.object(release, 'api', side_effect=api), patch.object(release, 'git', side_effect=git):
            return release.inspect('owner/repo', 1, TAG, self.source)

    def rejected(self, message):
        with self.assertRaisesRegex(RuntimeError, message):
            self.inspect()

    def test_complete_validation_is_accepted(self):
        result = self.inspect()
        self.assertEqual(result['artifacts'].keys(), release.PRODUCERS.keys())
        self.assertEqual(result['merged_pr'], {'number': 7, 'merge_commit': self.merge})
        self.run['pull_requests'] = []  # GitHub omits the association after the head branch is deleted.
        self.assertEqual(self.inspect()['merged_pr']['number'], 7)

    def test_every_job_must_succeed(self):
        for job in self.jobs:
            with self.subTest(job=job['name']):
                job['conclusion'] = 'failure'
                self.rejected('complete successful')
                job['conclusion'] = 'success'
        self.jobs.append({**self.jobs[0], 'name': 'unknown'})
        self.rejected('complete successful')

    def test_run_must_be_a_pull_request_of_this_repository(self):
        for key, value in {'event': 'push', 'path': '.github/workflows/other.yml', 'conclusion': 'failure',
                           'head_repository': {'full_name': 'fork/repo'}}.items():
            with self.subTest(key=key), patch.dict(self.run, {key: value}):
                self.rejected('successful PR validation')

    def test_pull_request_must_be_merged_into_the_fabric_branch(self):
        for key, value in {'merged': False, 'base': {'ref': '1.21.1'}, 'merge_commit_sha': self.head[:-1] + 'f',
                           'head': {'sha': 'f' * 40, 'repo': {'full_name': 'owner/repo'}}}.items():
            self.trees[self.head[:-1] + 'f'] = 'f' * 40
            with self.subTest(key=key), patch.dict(self.pull, {key: value}):
                self.rejected('exactly one merged')

    def test_tested_tagged_and_maintained_sources_must_match(self):
        for commit, message in ((self.head, 'PR source'), (self.tested, 'tested merge tree')):
            with self.subTest(commit=commit), patch.dict(self.trees, {commit: 'f' * 40}):
                self.rejected(message)
        self.compare['status'] = 'diverged'
        self.rejected('maintained')

    def test_tag_version_and_clean_checkout_are_required(self):
        with self.assertRaisesRegex(RuntimeError, 'clean'):
            self.inspect(dirty=' M file')
        self.version('1.0.0-beta.2')
        self.rejected('Tag must match')

    def test_every_artifact_needs_a_digest_and_the_same_commit(self):
        for artifact in self.artifacts:
            with self.subTest(artifact=artifact['name']), patch.dict(artifact, {'digest': None}):
                self.rejected('digest')
        other = 'f' * 40
        self.trees[other] = self.tree
        self.artifacts[1]['name'] = self.artifacts[1]['name'].replace(self.tested, other)
        self.rejected('different commits')

    def test_tag_format(self):
        for tag in (TAG, 'v1.0.0-1.21.1-Fabric', 'v1.0.1-beta.12-1.21.1-Fabric'):
            self.assertRegex(tag, '^' + release.TAG + '$')
        for tag in ('v1.0.0', 'v1.0.0-beta1-1.21.1-Fabric', 'v1.0.0-beta.0-1.21.1-Fabric', 'v1.0.0-1.21.1N'):
            self.assertNotRegex(tag, '^' + release.TAG + '$')


class EvidenceTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.source = self.root / 'source'
        (self.source / 'tools').mkdir(parents=True)
        (self.source / 'tools/gametest-inventory.txt').write_text('singulo:one\nsingulo:two\nsingulo_mekanism:three\n')
        (self.root / 'upstream').mkdir()
        self.report = {'complete': True, 'expected': ['a.one', 'a.two'],
                       'results': [{'name': 'a.one', 'status': 'passed'}, {'name': 'a.two', 'status': 'passed'}]}
        for client, markers in release.CLIENTS.items():
            (self.root / client).mkdir()
            (self.root / client / 'client.log').write_text('\n'.join(m + ' detail' for m in markers))

    def evidence(self):
        (self.root / 'upstream/parity.json').write_text(json.dumps(self.report))
        with patch.object(release, 'validate', return_value='jar'):
            return release.validate_evidence(self.root, self.source)

    def test_complete_evidence(self):
        self.assertEqual(self.evidence(), 'jar')

    def test_upstream_report_must_be_complete(self):
        self.report['results'][1]['status'] = 'failed'
        with self.assertRaisesRegex(RuntimeError, 'upstream'):
            self.evidence()
        self.report['results'].pop()
        self.report['expected'].pop()
        with self.assertRaisesRegex(RuntimeError, 'upstream'):
            self.evidence()

    def test_every_client_marker_is_required_once(self):
        for client, markers in release.CLIENTS.items():
            log = self.root / client / 'client.log'
            good = log.read_text()
            for marker in markers:
                with self.subTest(client=client, marker=marker):
                    log.write_text(good.replace(marker, 'x'))
                    with self.assertRaisesRegex(RuntimeError, client):
                        self.evidence()
                    log.write_text(good + '\n' + marker)
                    with self.assertRaisesRegex(RuntimeError, client):
                        self.evidence()
                    log.write_text(good)

    def test_marker_counts_are_exact(self):
        log = self.root / 'standard/client.log'
        log.write_text(log.read_text().replace('opened=32', 'opened=321'))
        with self.assertRaisesRegex(RuntimeError, 'standard'):
            self.evidence()

    def test_download_checks_the_digest_and_paths(self):
        def archive(name):
            data = io.BytesIO()
            with zipfile.ZipFile(data, 'w') as z:
                z.writestr(name, 'x')
            return data.getvalue()
        for index, (name, digest, message) in enumerate((('ok.txt', None, None), ('ok.txt', 'sha256:0', 'mismatch'),
                                                         ('../bad.txt', None, 'Unsafe'))):
            data = archive(name)
            metadata = {'repository': 'owner/repo', 'artifacts': {
                'build': {'id': 1, 'digest': digest or 'sha256:' + hashlib.sha256(data).hexdigest()}}}
            target = self.root / f'download{index}'
            with self.subTest(name=name, digest=digest), patch.object(release.subprocess, 'check_output', return_value=data):
                if message:
                    with self.assertRaisesRegex(RuntimeError, message):
                        release.download(metadata, target)
                else:
                    release.download(metadata, target)
                    self.assertEqual((target / 'build/ok.txt').read_text(), 'x')


class DistributionTests(unittest.TestCase):
    VERSION = '1.0.0-beta.1'

    def validate(self, change=None, name=None, extra=()):
        meta = {'id': 'singulo', 'version': self.VERSION,
                'depends': {'minecraft': '=1.21.1', 'fabricloader': '*', 'fabric-api': '*', 'java': '>=21'}}
        if change:
            change(meta)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / (name or check.jar_name(self.VERSION))
            with zipfile.ZipFile(path, 'w') as jar:
                jar.writestr('fabric.mod.json', json.dumps(meta))
                for entry in [*check.NESTED, *extra]:
                    jar.writestr(entry, b'')
            with patch.object(check, 'check_jar'):  # Covered by test_distribution_safety.py.
                check.validate_distribution(path, self.VERSION)

    def test_release_jar(self):
        self.validate()

    def test_metadata_and_name_must_match_the_version(self):
        for change in (lambda m: m.update(version='1.0.0'), lambda m: m['depends'].update(minecraft='1.21.x'),
                       lambda m: m['depends'].pop('fabric-api')):
            with self.assertRaises(RuntimeError):
                self.validate(change)
        with self.assertRaises(RuntimeError):
            self.validate(name='Singulo-1.0.0-beta.1-1.21.1N.jar')

    def test_tests_and_unknown_libraries_are_rejected(self):
        for entry in ('io/github/genichimaruo/singulo/PlatformGameTests.class', 'META-INF/jars/other.jar',
                      'io/github/genichimaruo/singulo/test/harness/Parity.class', 'io/github/genichimaruo/singulo/fabric/probe/Rc2ClientProbe.class',
                      'META-INF/neoforge.mods.toml'):
            with self.subTest(entry=entry), self.assertRaises(RuntimeError):
                self.validate(extra=[entry])

    def test_report_must_hold_every_declared_test(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / 'A.java').write_text('@GameTest(template = X) void one() {} @GameTest(template = X) void two() {}')
            report = root / 'gametest.xml'
            for body, good in (('<testcase name="one"/><testcase name="two"/>', True), ('<testcase name="one"/>', False),
                               ('<testcase name="one"/><testcase name="one"/>', False),
                               ('<testcase name="one"/><testcase name="two"><failure/></testcase>', False)):
                report.write_text(f'<testsuite>{body}</testsuite>')
                with self.subTest(body=body):
                    if good:
                        self.assertEqual(check.validate_report(report, root), 2)
                    else:
                        with self.assertRaises(RuntimeError):
                            check.validate_report(report, root)

    def test_source_version_has_a_changelog(self):
        version = check.properties(ROOT)['mod_version']
        self.assertTrue((ROOT / f'docs/curseforge/changelog-{version}-fabric.md').is_file(), version)


if __name__ == '__main__':
    unittest.main()
