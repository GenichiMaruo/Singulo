"""Exercise the production artifact gate with real temporary ZIPs and per-test reports."""
from contextlib import redirect_stdout
import io
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import zipfile
import check_release_1201 as release
from check_gametests import DEFAULT_NAMESPACES, inventory
from distribution_safety import KEY_CLASSES
from test_distribution_safety import java_class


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
        self.version = release.properties(Path(__file__).resolve().parents[1])['mod_version']
        self.name = f'Singulo-{self.version}-1.20.1N.jar'
        self.entries = {
            'META-INF/mods.toml': (f'[[mods]]\nmodId="singulo"\nversion="{self.version}"\n'
                '[[dependencies.singulo]]\nmodId="forge"\nversionRange="[47.1.106,)"\n'
                '[[dependencies.singulo]]\nmodId="minecraft"\nversionRange="[1.20.1]"\n').encode(),
            'example/Main.class': java_class(major=61)}
        self.entries.update((name, java_class(name.removesuffix('.class'), major=61)) for name in KEY_CLASSES)

        keys = {
            'MixedGlassExplosionMixin': {
                'explode': 'Lnet/minecraft/world/level/Explosion;m_46061_()V',
                'Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;':
                    'Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;',
                'Lnet/minecraft/world/level/ExplosionDamageCalculator;shouldBlockExplode(Lnet/minecraft/world/level/Explosion;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;F)Z':
                    'Lnet/minecraft/world/level/ExplosionDamageCalculator;m_6714_(Lnet/minecraft/world/level/Explosion;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;F)Z',
            },
            'AndroidWeaponTerrainMixin': {
                'renderLevel': 'Lnet/minecraft/client/renderer/LevelRenderer;m_109599_(Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V',
                'Lnet/minecraft/client/renderer/LevelRenderer;renderChunkLayer(Lnet/minecraft/client/renderer/RenderType;Lcom/mojang/blaze3d/vertex/PoseStack;DDDLorg/joml/Matrix4f;)V':
                    'Lnet/minecraft/client/renderer/LevelRenderer;m_172993_(Lnet/minecraft/client/renderer/RenderType;Lcom/mojang/blaze3d/vertex/PoseStack;DDDLorg/joml/Matrix4f;)V',
            },
        }
        mappings = {f'io/github/genichimaruo/singulo/mixin/{name}': entries for name, entries in keys.items()}
        self.entries['singulo.refmap.json'] = json.dumps({'mappings': mappings, 'data': {'searge': mappings}})


    def write_report(self):
        (self.root / 'reports/gametest/results.json').write_text(json.dumps(self.report))

    def write_jar(self):
        with zipfile.ZipFile(self.root / 'libs' / self.name, 'w') as jar:
            for name, value in self.entries.items(): jar.writestr(name, value)

    def check(self, source=None, require_native_bundle=False):
        self.write_jar()
        with redirect_stdout(io.StringIO()):
            release.validate(self.root, 'neoforge', source=source, require_native_bundle=require_native_bundle)

    def test_config_cleanup_failure_after_success_is_rejected(self):
        with (self.root / 'gametest/logs/latest.log').open('a') as log:
            log.write('[Server thread/ERROR] Failed to remove config ./world/serverconfig/singulo-server.toml from tracker!\n')
        with self.assertRaisesRegex(RuntimeError, 'singulo-server.toml'):
            self.check()

    def test_standalone_cli_runs_the_full_distribution_check(self):
        self.write_jar()
        args = [sys.executable, '-B', release.__file__, '--loader', 'neoforge', '--build-dir', str(self.root)]
        good = subprocess.run(args, capture_output=True, text=True)
        self.assertEqual(good.returncode, 0, good.stderr)
        key = KEY_CLASSES[0]
        self.entries[key] = java_class(key.removesuffix('.class'), major=61, debug=False)
        self.write_jar()
        bad = subprocess.run(args, capture_output=True, text=True)
        self.assertNotEqual(bad.returncode, 0)
        self.assertIn('Stripped debug information', bad.stderr)

    def test_current_distribution_rejects_native_load_calls_and_bad_zip_paths(self):
        bad_entries = [
            ('example/Loader.class', java_class('example/Loader', major=61,
                calls=[('java/lang/System', 'load', '(Ljava/lang/String;)V')]), 'Native library loading'),
            ('../bad.txt', b'data', 'Unsafe entry path'),
        ]
        for name, entry, error in bad_entries:
            with self.subTest(name=name):
                self.entries[name] = entry
                with self.assertRaisesRegex(RuntimeError, error):
                    self.check()
                del self.entries[name]

    def test_current_distribution_cannot_enable_native_mode(self):
        with self.assertRaisesRegex(RuntimeError, 'Standard Java-only release cannot require a native bundle'):
            self.check(require_native_bundle=True)


    def test_missing_refmap_blocks_distribution(self):
        del self.entries['singulo.refmap.json']
        with self.assertRaisesRegex(RuntimeError, 'missing a readable singulo.refmap'):
            self.check()

    def test_missing_srg_target_blocks_distribution(self):
        refmap = json.loads(self.entries['singulo.refmap.json'])
        del refmap['data']['searge']['io/github/genichimaruo/singulo/mixin/MixedGlassExplosionMixin']['explode']
        self.entries['singulo.refmap.json'] = json.dumps(refmap)
        with self.assertRaisesRegex(RuntimeError, 'Missing searge refmap target: MixedGlassExplosionMixin explode'):
            self.check()


    def test_cross_platform_bundle_requires_every_native_library(self):
        source = self.tagged_source('0.24.0')
        (source / 'native').mkdir()
        (source / 'native/Cargo.toml').touch()
        for library in release.NATIVE_LIBRARIES:
            self.entries['META-INF/singulo/native/' + library] = b'fixture'
        self.check(source=source)
        del self.entries['META-INF/singulo/native/macos-x86_64/libsingulo_native.dylib']
        with self.assertRaisesRegex(RuntimeError, 'Missing native library'):
            self.check(source=source)

    def test_java_only_excludes_bundled_native_code(self):
        self.check()
        for name in ['META-INF/singulo/native/linux-aarch64/libsingulo_native.so', 'other/engine.dll']:
            with self.subTest(name=name):
                self.entries[name] = b'fixture'
                with self.assertRaisesRegex(RuntimeError, 'Native (?:library|payload).*Java-only'):
                    self.check()
                del self.entries[name]
        bundled = io.BytesIO()
        with zipfile.ZipFile(bundled, 'w') as jar:
            jar.writestr('test/libengine.so.2', b'fixture')
        self.entries['META-INF/jarjar/test.jar'] = bundled.getvalue()
        with self.assertRaisesRegex(RuntimeError, 'Native (?:library|payload).*Java-only'):
            self.check()

    def test_java_only_tagged_source_rejects_native_and_accepts_non_native(self):
        self.entries['example/OptionalLegacyLoader.class'] = java_class('example/OptionalLegacyLoader', major=61,
            calls=[('java/lang/System', 'loadLibrary', '(Ljava/lang/String;)V')])
        source = self.tagged_source('0.24.1')
        with (source / 'gradle.properties').open('a') as config:
            config.write('singuloReleaseFlavor=java\n')
        (source / 'native').mkdir()
        (source / 'native/Cargo.toml').write_text('')
        with redirect_stdout(io.StringIO()):
            release.validate(self.root, 'neoforge', source=source)
        with zipfile.ZipFile(self.root / 'libs' / self.name, 'a') as jar:
            jar.writestr('META-INF/singulo/native/windows-x86_64/singulo_native.dll', b'fixture')
        with self.assertRaisesRegex(RuntimeError, 'Native (?:library|payload).*Java-only'):
            release.validate(self.root, 'neoforge', source=source)

    def test_duplicate_or_invalid_flavor_cannot_override_the_tag(self):
        source = self.tagged_source('0.24.0')
        config = source / 'gradle.properties'
        baseline = config.read_text()
        for override in ('singuloReleaseFlavor=invalid\n',
                         'singuloReleaseFlavor=java\nsinguloReleaseFlavor=java\n'):
            with self.subTest(override=override):
                config.write_text(baseline + override)
                with self.assertRaisesRegex(RuntimeError, 'Unknown or duplicate distribution flavor'):
                    self.check(source=source)

    def test_test_or_review_code_never_ships(self):
        for name in ['example/FooGameTests.class', 'example/FooGameTests$1.class',
                     'example/TestBuild.class', 'example/DroneModelReview.class', 'example/PopupInputReview.class', 'example/test/harness/TestReports.class', 'example/GuiReviewHarness.class']:
            with self.subTest(name=name):
                self.entries[name] = b'fixture'
                with self.assertRaisesRegex(RuntimeError, 'development'): self.check()
                del self.entries[name]

    def test_newer_java_is_rejected(self):
        self.entries['example/Main.class'] = java_class(major=62)
        with self.assertRaisesRegex(RuntimeError, 'newer than Java 17'): self.check()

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

    def tagged_source(self, version='0.23.2'):
        self.name = f'Singulo-{version}-1.20.1N.jar'
        meta = 'META-INF/mods.toml'
        self.entries[meta] = self.entries[meta].replace(self.version.encode(), version.encode())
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
        (source / 'gradle.properties').write_text(f'mod_name=Singulo\nmod_version={version}\n')
        # The tag may contain Python scripts; validation must not execute them.
        (source / 'tools').mkdir()
        (source / 'tools/check_release_1201.py').write_text('raise AssertionError("untrusted tag code executed")')
        self.report.update(expected=names, results=[
            {'name': n, 'status': 'passed', 'required': True, 'millis': 0} for n in names])
        self.write_report()
        (self.root / 'gametest/logs/latest.log').write_text(f'All {len(names)} required tests passed :)\n')
        self.write_jar()
        return source

    def test_release_candidates_use_the_standard_distribution_rules(self):
        self.assertEqual(release.version_tuple('1.0.0-rc1'), (1, 0, 0))
        self.assertEqual(release.version_tuple('0.30.1'), (0, 30, 1))
        for bad in ('1.0', '1.0.0-rc0', '1.0.0-beta', '1.0.0-rc1-test'):
            with self.subTest(version=bad), self.assertRaisesRegex(RuntimeError, 'Unsupported release version'):
                release.version_tuple(bad)

    def test_current_release_counts_match_exact_inventory(self):
        from collections import Counter
        import verified_release
        regular = [e for e in self.source_entries if e['namespace'] in DEFAULT_NAMESPACES]
        self.assertEqual(dict(Counter(e['namespace'] for e in regular)), verified_release.GROUPS)
        self.assertEqual(release.COUNTS, {'forge': len(regular), 'neoforge': len(regular)})

    def test_wrong_current_release_count_is_rejected(self):
        with patch.dict(release.COUNTS, neoforge=len(self.report['expected']) + 1):
            with self.assertRaisesRegex(RuntimeError, 'expected'):
                self.check()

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
