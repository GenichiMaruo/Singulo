"""Exercise the distribution safety checks with hand-built class files and real temporary ZIPs."""
import io
import struct
import unittest
from unittest.mock import patch
import zipfile
import distribution_safety as safety

ACC_PUBLIC, ACC_STATIC = 0x0001, 0x0008


def java_class(name='example/Main', methods=None, calls=(), strings=(), debug=True, major=65):
    """A class file javac could have written. methods: (access, name, descriptor, max_locals); calls: (owner, name, descriptor)."""
    pool, index = [], {}

    def const(key, raw):
        if key not in index:
            pool.append(raw)
            index[key] = len(pool)
        return index[key]

    def utf8(text):
        data = text.encode()
        return const(('utf8', text), b'\x01' + struct.pack('>H', len(data)) + data)

    def cls(text):
        return const(('class', text), b'\x07' + struct.pack('>H', utf8(text)))

    def method_ref(owner, member, descriptor):
        nat = const(('nat', member, descriptor), b'\x0c' + struct.pack('>HH', utf8(member), utf8(descriptor)))
        return const(('method', owner, member, descriptor), b'\x0a' + struct.pack('>HH', cls(owner), nat))

    this, sup = cls(name), cls('java/lang/Object')
    for call in calls:
        method_ref(*call)
    for text in strings:
        const(('string', text), b'\x08' + struct.pack('>H', utf8(text)))
    if methods is None:
        methods = [(ACC_PUBLIC | ACC_STATIC, 'main', '([Ljava/lang/String;)V', 1)]
    body = bytearray()
    for access, member, descriptor, max_locals in methods:
        body += struct.pack('>HHH', access, utf8(member), utf8(descriptor))
        if access & safety.ACC_NATIVE:
            body += struct.pack('>H', 0)
            continue
        attributes = []
        if debug:
            attributes.append((utf8('LineNumberTable'), struct.pack('>HHH', 1, 0, 1)))
            if max_locals:
                attributes.append((utf8('LocalVariableTable'),
                                   struct.pack('>HHHHHH', 1, 0, 1, utf8('args'), utf8('[Ljava/lang/String;'), 0)))
        code = struct.pack('>HHI', 1, max_locals, 1) + b'\xb1' + struct.pack('>HH', 0, len(attributes))
        for attribute, data in attributes:
            code += struct.pack('>HI', attribute, len(data)) + data
        body += struct.pack('>HHI', 1, utf8('Code'), len(code)) + code
    header = b'\xca\xfe\xba\xbe' + struct.pack('>HH', 0, major) + struct.pack('>H', len(pool) + 1) + b''.join(pool)
    return (header + struct.pack('>HHHHHH', ACC_PUBLIC, this, sup, 0, 0, len(methods)) + bytes(body)
            + struct.pack('>H', 0))


def jar_bytes(entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, 'w', zipfile.ZIP_DEFLATED) as jar:
        for name, value in entries.items():
            jar.writestr(name, value)
    return buffer.getvalue()


ELF = b'\x7fELF\x02\x01\x01' + bytes(57)
PE = b'MZ' + bytes(0x3A) + struct.pack('<I', 0x40) + b'PE\0\0' + bytes(16)
MACH_O = b'\xcf\xfa\xed\xfe' + bytes(28)


class DistributionSafetyTests(unittest.TestCase):
    def setUp(self):
        self.entries = {'example/Main.class': java_class(), 'assets/example/lang/en_us.json': b'{"a": "b"}'}
        patcher = patch.object(safety, 'KEY_CLASSES', ('example/Main.class',))
        patcher.start()
        self.addCleanup(patcher.stop)

    def check(self, entries=None):
        with zipfile.ZipFile(io.BytesIO(jar_bytes(self.entries if entries is None else entries))) as jar:
            return safety.check_jar(jar, 'test.jar')

    def test_plain_javac_output_passes(self):
        self.assertEqual(self.check(), 1)

    def test_classfile_uses_modified_utf8_not_utf8(self):
        cls = java_class(strings=('modified-utf8',))
        marker = b'modified-utf8'
        encoded = b'first\xc0\x80\xed\xa0\xbd\xed\xb8\x80'
        cls = cls.replace(struct.pack('>H', len(marker)) + marker, struct.pack('>H', len(encoded)) + encoded)
        self.assertEqual(self.check({'example/Main.class': cls}), 1)
        self.assertEqual(safety.decode_class_utf8(encoded), 'first\0\ud83d\ude00')
        for bad in (b'\0', b'\xf0\x9f\x98\x80', b'\xc0\x81', b'\xe0\x80\x80', b'\xc2'):
            with self.subTest(data=bad), self.assertRaises(ValueError):
                safety.decode_class_utf8(bad)

    def test_duplicate_entries_are_rejected(self):
        buffer = io.BytesIO()
        with zipfile.ZipFile(buffer, 'w') as jar:
            jar.writestr('example/Main.class', java_class())
            with self.assertWarns(UserWarning):
                jar.writestr('example/Main.class', java_class())
        with zipfile.ZipFile(io.BytesIO(buffer.getvalue())) as jar:
            with self.assertRaisesRegex(RuntimeError, 'Duplicate entries'):
                safety.check_jar(jar, 'test.jar')

    def test_crc_mismatch_is_rejected(self):
        buffer = io.BytesIO()
        with zipfile.ZipFile(buffer, 'w') as jar:
            jar.writestr('example/Main.class', java_class())
            jar.writestr('data.txt', b'x' * 64, compress_type=zipfile.ZIP_STORED)
        data = bytearray(buffer.getvalue())
        with zipfile.ZipFile(io.BytesIO(bytes(data))) as jar:
            info = jar.getinfo('data.txt')
        # Change the stored content without its recorded CRC.
        data[info.header_offset + 30 + len(info.filename) + len(info.extra) + 10] ^= 0x55
        with zipfile.ZipFile(io.BytesIO(bytes(data))) as jar:
            with self.assertRaisesRegex(RuntimeError, 'Corrupt entry .*data.txt'):
                safety.check_jar(jar, 'test.jar')

    def test_unsafe_paths_are_rejected(self):
        for name in ['../escape.txt', '/absolute.txt']:
            with self.subTest(name=name):
                with self.assertRaisesRegex(RuntimeError, 'Unsafe entry path'):
                    self.check({**self.entries, name: b'x'})

    def test_native_libraries_are_rejected_by_name(self):
        for name in ['META-INF/singulo/native/linux-x86_64/libsingulo_native.so', 'lib/engine.dll',
                     'lib/libengine.so.2', 'lib/libengine.dylib', 'lib/engine.jnilib', 'tools/run.exe']:
            with self.subTest(name=name):
                with self.assertRaisesRegex(RuntimeError, 'Native library'):
                    self.check({**self.entries, name: b'fixture'})

    def test_native_content_is_rejected_under_any_name(self):
        for kind, data in [('ELF', ELF), ('PE', PE), ('Mach-O', MACH_O)]:
            with self.subTest(kind=kind):
                with self.assertRaisesRegex(RuntimeError, f'Native library .*{kind} content'):
                    self.check({**self.entries, 'assets/example/textures/innocent.png': data})

    def test_fat_mach_o_cannot_hide_outside_class_entries(self):
        fat = b'\xca\xfe\xba\xbe' + struct.pack('>I', 2) + bytes(40)
        with self.assertRaisesRegex(RuntimeError, 'Mach-O content outside'):
            self.check({**self.entries, 'data/example/blob.bin': fat})
        with self.assertRaisesRegex(RuntimeError, 'Unreadable class file'):
            self.check({**self.entries, 'example/Fat.class': fat})

    def test_nested_jars_are_checked(self):
        nested = jar_bytes({'inner/Plain.class': java_class('inner/Plain'), 'inner/blob.bin': ELF})
        with self.assertRaisesRegex(RuntimeError, r'ELF content'):
            self.check({**self.entries, 'META-INF/jarjar/lib.jar': nested})
        loader = jar_bytes({'inner/Loader.class': java_class('inner/Loader', calls=[
            ('java/lang/System', 'loadLibrary', '(Ljava/lang/String;)V')])})
        with self.assertRaisesRegex(RuntimeError, r'test.jar!META-INF/jarjar/lib.jar'):
            self.check({**self.entries, 'META-INF/jarjar/lib.jar': loader})

    def test_native_loading_calls_are_rejected(self):
        for owner, member in [('java/lang/System', 'load'), ('java/lang/System', 'loadLibrary'),
                              ('java/lang/Runtime', 'load'), ('java/lang/Runtime', 'loadLibrary')]:
            with self.subTest(call=f'{owner}.{member}'):
                loader = java_class('example/Loader', calls=[(owner, member, '(Ljava/lang/String;)V')])
                with self.assertRaisesRegex(RuntimeError, 'Native library loading'):
                    self.check({**self.entries, 'example/Loader.class': loader})

    def test_unrelated_load_methods_pass(self):
        other = java_class('example/Config', calls=[('java/util/Properties', 'load', '(Ljava/io/InputStream;)V')],
                           strings=['load'])
        self.assertEqual(self.check({**self.entries, 'example/Config.class': other}), 2)

    def test_reflective_load_library_string_is_rejected(self):
        loader = java_class('example/Loader', strings=['loadLibrary'])
        with self.assertRaisesRegex(RuntimeError, 'Reflective native library loading'):
            self.check({**self.entries, 'example/Loader.class': loader})

    def test_native_methods_are_rejected(self):
        bridge = java_class('example/Bridge', methods=[
            (ACC_PUBLIC | ACC_STATIC, 'main', '([Ljava/lang/String;)V', 1),
            (ACC_PUBLIC | ACC_STATIC | safety.ACC_NATIVE, 'find', '()[J', 0)])
        with self.assertRaisesRegex(RuntimeError, r'Native method in test.jar: example/Bridge.class.find'):
            self.check({**self.entries, 'example/Bridge.class': bridge})

    def test_truncated_or_padded_classes_are_rejected(self):
        for label, data in [('truncated', java_class()[:-3]), ('padded', java_class() + b'\0'),
                            ('header only', b'\xca\xfe\xba\xbe' + struct.pack('>HH', 0, 65))]:
            with self.subTest(label=label):
                with self.assertRaisesRegex(RuntimeError, 'Unreadable class file'):
                    self.check({**self.entries, 'example/Other.class': data})

    def test_stripped_key_class_is_rejected(self):
        with self.assertRaisesRegex(RuntimeError, r'Stripped debug information .*Main.class.main'):
            self.check({**self.entries, 'example/Main.class': java_class(debug=False)})

    def test_missing_key_class_is_rejected(self):
        with self.assertRaisesRegex(RuntimeError, 'Missing main class'):
            self.check({'assets/example/lang/en_us.json': b'{}'})

    def test_mostly_stripped_jar_is_rejected(self):
        entries = dict(self.entries)
        for i in range(30):
            entries[f'example/Stripped{i}.class'] = java_class(f'example/Stripped{i}', debug=False)
        with self.assertRaisesRegex(RuntimeError, r'only 1 of 31 method bodies'):
            self.check(entries)

    def test_methods_without_locals_need_no_table(self):
        empty = java_class('example/Empty', methods=[(ACC_PUBLIC | ACC_STATIC, 'run', '()V', 0)], debug=False)
        self.assertEqual(self.check({**self.entries, 'example/Empty.class': empty}), 2)


if __name__ == '__main__':
    unittest.main()
