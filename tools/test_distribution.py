"""Exercise the production artifact gate with real temporary ZIPs and per-test reports."""
from contextlib import redirect_stdout
import io
import json
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch
import zipfile
import check_release_1211 as release
from check_gametests import DEFAULT_NAMESPACES, inventory


class DistributionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source_entries = inventory()

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        (self.root / 'gametest/logs').mkdir(parents=True)
        (self.root / 'reports/gametest').mkdir(parents=True)
        (self.root / 'libs').mkdir()
        names = sorted(e['name'] for e in self.source_entries if e['namespace'] in DEFAULT_NAMESPACES)
        (self.root / 'gametest/logs/latest.log').write_text(f'All {len(names)} required tests passed :)\n')
        self.report = {'schema': 1, 'complete': True, 'elapsedMillis': 123, 'expected': names, 'results': [
            {'name': n, 'status': 'passed', 'required': True, 'millis': 0} for n in names]}
        self.write_report()
        self.name = 'Singulo-0.0.0-1.21.1N.jar'
        self.entries = {
            'META-INF/neoforge.mods.toml': b'[[mods]]\nmodId="singulo"\nversion="0.0.0"\n'
                b'[[dependencies.singulo]]\nmodId="neoforge"\nversionRange="[21.1,)"\n'
                b'[[dependencies.singulo]]\nmodId="minecraft"\nversionRange="[1.21.1]"\n',
            'example/Main.class': b'\xca\xfe\xba\xbe' + struct.pack('>HH', 0, 65)}

    def write_report(self):
        (self.root / 'reports/gametest/results.json').write_text(json.dumps(self.report))

    def check(self, require_native_bundle=False):
        with zipfile.ZipFile(self.root / 'libs' / self.name, 'w') as jar:
            for name, value in self.entries.items(): jar.writestr(name, value)
        with redirect_stdout(io.StringIO()), patch.object(release, 'inventory', return_value=self.source_entries):
            release.validate(self.root, 'neoforge', self.name, require_native_bundle=require_native_bundle)

    def test_valid_java21_distribution(self): self.check()

    def test_cross_platform_bundle_requires_every_native_library(self):
        for library in release.NATIVE_LIBRARIES:
            self.entries['META-INF/singulo/native/' + library] = b'fixture'
        with patch.object(release, 'release_flavor', return_value='native'):
            self.check(require_native_bundle=True)
            del self.entries['META-INF/singulo/native/macos-x86_64/libsingulo_native.dylib']
            with self.assertRaisesRegex(RuntimeError, 'Missing native library'):
                self.check(require_native_bundle=True)

    @patch.object(release, 'release_flavor', return_value='java')
    def test_java_only_excludes_bundled_native_code(self, _flavor):
        self.check()
        for name in ['META-INF/singulo/native/linux-aarch64/libsingulo_native.so', 'other/engine.dll']:
            with self.subTest(name=name):
                self.entries[name] = b'fixture'
                with self.assertRaisesRegex(RuntimeError, 'Native library in Java-only'):
                    self.check()
                del self.entries[name]
        bundled = io.BytesIO()
        with zipfile.ZipFile(bundled, 'w') as jar:
            jar.writestr('test/libengine.so.2', b'fixture')
        self.entries['META-INF/jarjar/test.jar'] = bundled.getvalue()
        with self.assertRaisesRegex(RuntimeError, 'Native library in Java-only'):
            self.check()

    def test_java_only_tagged_source_rejects_native_and_accepts_non_native(self):
        source = self.tagged_source()
        with (source / 'gradle.properties').open('a') as config:
            config.write('singuloReleaseFlavor=java\n')
        (source / 'native').mkdir()
        (source / 'native/Cargo.toml').write_text('')
        with redirect_stdout(io.StringIO()):
            release.validate(self.root, 'neoforge', source=source)
        with zipfile.ZipFile(self.root / 'libs' / self.name, 'a') as jar:
            jar.writestr('META-INF/singulo/native/windows-x86_64/singulo_native.dll', b'fixture')
        with self.assertRaisesRegex(RuntimeError, 'Native library in Java-only'):
            release.validate(self.root, 'neoforge', source=source)

    def test_test_or_review_code_never_ships(self):
        for name in ['example/FooGameTests.class', 'example/FooGameTests$1.class',
                     'example/TestBuild.class', 'example/test/harness/TestReports.class', 'example/GuiReviewHarness.class']:
            with self.subTest(name=name):
                self.entries[name] = b'fixture'
                with self.assertRaisesRegex(RuntimeError, 'development'): self.check()
                del self.entries[name]

    def test_newer_java_is_rejected(self):
        self.entries['example/Main.class'] = b'\xca\xfe\xba\xbe' + struct.pack('>HH', 0, 66)
        with self.assertRaisesRegex(RuntimeError, 'newer than Java 21'): self.check()

    def test_success_count_cannot_replace_a_missing_result(self):
        self.report['results'].pop(); self.write_report()
        with self.assertRaisesRegex(RuntimeError, 'Missing'): self.check()

    def test_incomplete_report_blocks_distribution(self):
        self.report['complete'] = False; self.write_report()
        with self.assertRaisesRegex(RuntimeError, 'completed'): self.check()

    def test_old_or_concatenated_completion_lines_are_rejected(self):
        path = self.root / 'gametest/logs/latest.log'
        path.write_text(path.read_text() * 2)
        with self.assertRaisesRegex(RuntimeError, 'expected'): self.check()

    def tagged_source(self):
        source = self.root / 'release-source'
        directory = source / 'src/gameTest/java'
        directory.mkdir(parents=True)
        names = []
        for index, namespace in enumerate(DEFAULT_NAMESPACES):
            name = f'oldcase{index}'
            names.append(name)
            (directory / f'Old{index}GameTests.java').write_text(
                f'@GameTestHolder("{namespace}")\n@PrefixGameTestTemplate(false)\n'
                f'class Old{index}GameTests {{ @GameTest(template="empty")\n'
                f'public static void {name}(GameTestHelper h) {{ h.succeed(); }} }}')
        (source / 'gradle.properties').write_text('mod_name=Singulo\nmod_version=0.0.0\n')
        # The tag may contain Python scripts; validation must not execute them.
        (source / 'tools').mkdir()
        (source / 'tools/check_release_1211.py').write_text('raise AssertionError("untrusted tag code executed")')
        self.report.update(expected=names, results=[
            {'name': n, 'status': 'passed', 'required': True, 'millis': 0} for n in names])
        self.write_report()
        (self.root / 'gametest/logs/latest.log').write_text(f'All {len(names)} required tests passed :)\n')
        with zipfile.ZipFile(self.root / 'libs' / self.name, 'w') as jar:
            for name, value in self.entries.items(): jar.writestr(name, value)
        return source

    def test_old_tag_uses_its_own_test_inventory_and_version(self):
        source = self.tagged_source()
        with redirect_stdout(io.StringIO()):
            release.validate(self.root, 'neoforge', source=source)

    def test_tagged_report_still_rejects_same_count_wrong_test(self):
        source = self.tagged_source()
        self.report['results'][0]['name'] = 'wrong_test_from_another_tree'
        self.write_report()
        with self.assertRaisesRegex(RuntimeError, 'Missing, unexpected'):
            release.validate(self.root, 'neoforge', source=source)


if __name__ == '__main__': unittest.main()
