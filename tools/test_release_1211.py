"""Release provenance must reject mixed trees, missing artifacts and failed validation (1.21.1 is NeoForge only from 0.9.0)."""
import copy
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import verified_release_1211 as release


class ProvenanceTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.source = Path(self.tmp.name)
        (self.source / 'gradle.properties').write_text('mod_version=0.8.1\nminecraft_version=1.21.1\nmod_name=Singulo\n')
        self.sha, self.tested, self.tree = 'a' * 40, 'b' * 40, 'c' * 40
        self.data = {
            'actions/runs/1': {'status': 'completed', 'conclusion': 'success', 'event': 'pull_request',
                              'path': '.github/workflows/pr-validation.yml', 'head_repository': {'full_name': 'owner/repo'},
                              'head_sha': self.sha, 'run_attempt': 1},
            'actions/runs/1/jobs?per_page=100': {'jobs': [{'id': 1, 'name': n, 'conclusion': 'success', 'started_at': '2026-11-08T10:00:00Z', 'completed_at': '2026-11-08T10:10:00Z'} for n in ['build-and-gametest', *sorted(release.VALIDATION_JOBS - {'build-and-gametest'})]]},
            'git/ref/tags/v0.8.1': {'object': {'type': 'commit', 'sha': self.sha}},
            'git/commits/' + self.sha: {'tree': {'sha': self.tree}},
            'git/commits/' + self.tested: {'tree': {'sha': self.tree}},
            'compare/' + self.sha + '...1.21.1': {'status': 'identical'},
            'actions/runs/1/artifacts?per_page=100': {'total_count': 1, 'artifacts': [
                {'id': i, 'name': n + '-validation-' + self.tested, 'expired': False, 'created_at': '2026-11-08T10:09:00Z'} for i, n in enumerate(['pr'])]},
        }

    def inspect(self):
        with patch.object(release, 'api', side_effect=lambda repo, endpoint: copy.deepcopy(self.data[endpoint])), \
             patch.object(release, 'git', side_effect=lambda source, *args: '' if args[0] == 'status' else self.tree if args[-1] == 'HEAD^{tree}' else self.sha):
            return release.inspect('owner/repo', 1, 'v0.8.1', self.source)

    def test_neoforge_selected_from_actual_tested_commit(self):
        m = self.inspect()
        self.assertEqual(set(m['artifacts']), {'neoforge'})
        self.assertEqual(m['tested_commit'], self.tested)

    def test_quick_checks_cannot_authorize_publication(self):
        self.data['actions/runs/1']['path'] = '.github/workflows/pr-quick-checks.yml'
        with self.assertRaisesRegex(RuntimeError, 'Expected successful PR validation'):
            self.inspect()

    def test_successful_run_with_skipped_draft_job_cannot_authorize_publication(self):
        self.data['actions/runs/1/jobs?per_page=100']['jobs'][0]['conclusion'] = 'skipped'
        with self.assertRaisesRegex(RuntimeError, 'must succeed'):
            self.inspect()

    def test_mekanism_failure_blocks_upload(self):
        self.data['actions/runs/1/jobs?per_page=100']['jobs'][1]['conclusion'] = 'failure'
        with self.assertRaisesRegex(RuntimeError, 'Mekanism validation'):
            self.inspect()

    def test_dirty_tag_checkout_is_rejected_before_api_access(self):
        with patch.object(release, 'git', return_value=' M src/main/java/Changed.java'), patch.object(release, 'api') as api:
            with self.assertRaisesRegex(RuntimeError, 'must be clean'):
                release.inspect('owner/repo', 1, 'v0.8.1', self.source)
        api.assert_not_called()

    def test_unmerged_or_diverged_tag_cannot_publish(self):
        for status in ('behind', 'diverged'):
            with self.subTest(status=status):
                self.data['compare/' + self.sha + '...1.21.1']['status'] = status
                with self.assertRaisesRegex(RuntimeError, 'maintained 1.21.1 branch'):
                    self.inspect()

    def test_older_merged_tag_remains_publishable(self):
        self.data['compare/' + self.sha + '...1.21.1']['status'] = 'ahead'
        self.assertEqual(self.inspect()['commit'], self.sha)

    def test_leftover_forge_job_is_rejected(self):
        self.data['actions/runs/1/jobs?per_page=100']['jobs'].append({'name': 'forge', 'conclusion': 'success'})
        with self.assertRaisesRegex(RuntimeError, 'Mekanism validation'):
            self.inspect()

    def test_native_release_requires_all_architecture_jobs(self):
        (self.source / 'native').mkdir()
        (self.source / 'native/Cargo.toml').touch()
        jobs = self.data['actions/runs/1/jobs?per_page=100']['jobs']
        with self.assertRaisesRegex(RuntimeError, 'native builds'):
            self.inspect()
        jobs.extend({'name': job, 'conclusion': 'success'} for job in
                    ('native-windows-x86_64', 'native-linux-aarch64', 'native-macos-aarch64'))
        self.assertEqual(self.inspect()['commit'], self.sha)
        jobs[-1]['conclusion'] = 'failure'
        with self.assertRaisesRegex(RuntimeError, 'native builds'):
            self.inspect()

    def test_any_client_review_failure_blocks_upload(self):
        reviews = [j for j in self.data['actions/runs/1/jobs?per_page=100']['jobs'] if j['name'].startswith('client-review')]
        self.assertEqual(len(reviews), 4)
        for job in reviews:
            with self.subTest(job=job['name']):
                job['conclusion'] = 'failure'
                with self.assertRaisesRegex(RuntimeError, 'every client review'):
                    self.inspect()
                job['conclusion'] = 'success'

    def test_missing_artifact_is_rejected(self):
        self.data['actions/runs/1/artifacts?per_page=100']['artifacts'].pop()
        self.data['actions/runs/1/artifacts?per_page=100']['total_count'] = 0
        with self.assertRaisesRegex(RuntimeError, 'exactly one artifact'):
            self.inspect()

    def test_actual_merge_tree_must_match_release(self):
        self.data['git/commits/' + self.tested]['tree']['sha'] = 'd' * 40
        with self.assertRaisesRegex(RuntimeError, 'Actual tested merge tree'):
            self.inspect()

    def test_wrong_version_is_rejected_before_api_access(self):
        (self.source / 'gradle.properties').write_text('mod_version=0.8.2\nminecraft_version=1.21.1\nmod_name=Singulo\n')
        with self.assertRaisesRegex(RuntimeError, 'Tag must match'):
            self.inspect()


class PromotionTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.base = Path(self.tmp.name)
        self.root = self.base / 'artifacts' / 'validated'
        self.gui = self.root / 'gui-review'
        (self.gui / 'logs').mkdir(parents=True)
        (self.gui / 'screenshots').mkdir()
        (self.root / 'libs').mkdir()
        self.jar = 'Singulo-0.10.0-1.21.1N.jar'
        (self.root / 'libs' / self.jar).write_bytes(b'the exact validated jar')
        self.metadata = {'mod_name': 'Singulo', 'version': '0.10.0',
                         'artifacts': {'neoforge': {'name': 'validated'}}}
        self.markers = 'SINGULO_GUI_COMPLETE 22\nSINGULO_MACHINE_GUI_COMPLETE 250\nSINGULO_SEARCH_COMPLETE\nSINGULO_HANDBOOK_SEARCH_COMPLETE\nSINGULO_JEI_SYNC_COMPLETE\n'
        (self.gui / 'logs/latest.log').write_text(self.markers)
        (self.gui / 'inventory-pixels.json').write_text(json.dumps([{'checked_empty_slot_centers': 35}] * 3))
        self.machine = {'languages': ['ja_jp', 'en_us', 'zh_cn', 'zh_tw', 'ko_kr'], 'machine_captures': 250, 'jet_forge_inventory_slots': 700,
                        'headers_without_title_status_overlap': 80, 'generator_font_probes': 5, 'supply_port_inventory_slots': 350, 'supply_port_tooltips': 5}
        (self.gui / 'machine-pixels.json').write_text(json.dumps(self.machine))
        for i in range(273):
            (self.gui / 'screenshots' / f'{i}.png').touch()

    def promote(self):
        with patch.object(release, 'validate'):
            return release.promote(self.metadata, self.base / 'artifacts', self.base / 'output', self.base / 'release-source')

    def test_promote_passes_verified_tag_to_trusted_validator(self):
        with patch.object(release, 'validate') as validate:
            release.promote(self.metadata, self.base / 'artifacts', self.base / 'output', self.base / 'release-source')
        validate.assert_called_once_with(self.root, 'neoforge', self.jar, source=self.base / 'release-source')

    def test_full_gui_evidence_promotes_exact_validated_bytes(self):
        self.promote()
        self.assertEqual((self.base / 'output' / self.jar).read_bytes(), b'the exact validated jar')

    def test_legacy_gui_completion_is_not_enough(self):
        (self.gui / 'logs/latest.log').write_text(self.markers.replace('SINGULO_MACHINE_GUI_COMPLETE 250\n', ''))
        with self.assertRaisesRegex(RuntimeError, 'GUI/search validation'):
            self.promote()

    def test_missing_supply_port_evidence_blocks_promotion(self):
        self.machine.pop('supply_port_inventory_slots')
        (self.gui / 'machine-pixels.json').write_text(json.dumps(self.machine))
        with self.assertRaisesRegex(RuntimeError, 'machine PNG verification'):
            self.promote()

    def test_incomplete_machine_pixel_evidence_blocks_promotion(self):
        self.machine['headers_without_title_status_overlap'] = 79
        (self.gui / 'machine-pixels.json').write_text(json.dumps(self.machine))
        with self.assertRaisesRegex(RuntimeError, 'machine PNG verification'):
            self.promote()


if __name__ == '__main__':
    unittest.main()
