"""Verify Java-only production archives reject direct and nested native payloads."""
import io
import unittest
import zipfile

from check_release_1201 import check_java_only


def pack(entries):
    data = io.BytesIO()
    with zipfile.ZipFile(data, 'w') as jar:
        for name, payload in entries.items():
            jar.writestr(name, payload)
    data.seek(0)
    return data


class JavaOnlyTests(unittest.TestCase):
    def check(self, entries):
        with zipfile.ZipFile(pack(entries)) as jar:
            check_java_only(jar)

    def test_java_dependency_and_class_are_allowed(self):
        self.check({'metadata.json': b'{}', 'lib/mixin.jar': pack(
            {'Example.class': b'\xca\xfe\xba\xbe\x00\x00\x00='}).getvalue()})

    def test_native_extensions_and_managed_resource_path_are_rejected(self):
        for path in ('some/Lib.DLL', 'liblibrary.so.1.2', 'engine.dylib',
                     'META-INF/singulo/native/rogue.dat'):
            with self.subTest(path=path), self.assertRaisesRegex(RuntimeError, 'Native payload'):
                self.check({path: b'test'})

    def test_native_magic_is_rejected_in_nested_archives(self):
        for magic in (b'\x7fELF', b'MZ\x90\x00', b'\xcf\xfa\xed\xfe', b'\xca\xfe\xba\xbe'):
            with self.subTest(magic=magic), self.assertRaisesRegex(RuntimeError, 'Native binary'):
                self.check({'lib/adapter.jar': pack({'renamed.data': magic}).getvalue()})

