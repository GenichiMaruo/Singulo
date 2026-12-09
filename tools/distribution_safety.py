"""Check a distribution JAR for ordinary Java bytecode, sound ZIP contents and no native loading.

    python tools/distribution_safety.py build/<loader>/libs/Singulo-<version>-1.20.1F.jar

Since 0.26.0 the JAR must contain:

- a sound ZIP: no duplicate entries, every CRC matches, only stored or deflated entries, no absolute or parent paths
- no native code: no .dll/.so/.dylib/.jnilib/.exe entries and no ELF, PE or Mach-O content under any name,
  also inside nested JARs
- class files that parse completely, without System/Runtime load or loadLibrary references, no reflective
  "loadLibrary" string and no native methods
- javac's debug information, which a post-processing step that strips or rewrites classes would remove:
  the main classes keep a LocalVariableTable on every method body that has locals, and at least 95% of all
  such bodies in the JAR keep one
"""
import argparse
import io
from pathlib import Path
import re
import struct
import sys
import zipfile
import zlib

NATIVE_NAME = re.compile(r'\.(?:dll|dylib|jnilib|so(?:\.\d+)*|exe)$', re.I)
MACH_O = {b'\xfe\xed\xfa\xce', b'\xfe\xed\xfa\xcf', b'\xce\xfa\xed\xfe', b'\xcf\xfa\xed\xfe'}
LOADERS = {'java/lang/System', 'java/lang/Runtime'}
LOAD_METHODS = {'load', 'loadLibrary'}
ACC_NATIVE = 0x0100
# These classes retain javac debug information through the standard loader remap.
KEY_CLASSES = (
    'io/github/genichimaruo/singulo/Singulo.class',
    'io/github/genichimaruo/singulo/drone/DroneRoute.class',
    'io/github/genichimaruo/singulo/drone/DroneGridSearch.class',
    'io/github/genichimaruo/singulo/client/JetTubeMesh.class',
)
MAX_DEPTH = 5
MIN_LOCAL_VARIABLE_SHARE = 0.95


def decode_class_utf8(data):
    """Decode the JVM's CONSTANT_Utf8 encoding (JVMS 4.4.7), not standard UTF-8."""
    if re.search(rb'[\x00\xf0-\xff]', data):
        raise ValueError('invalid byte in class-file modified UTF-8')
    # NUL has the otherwise-illegal two-byte encoding C0 80. Supplementary
    # characters are represented by two independently encoded UTF-16 surrogates.
    return data.replace(b'\xc0\x80', b'\0').decode('utf-8', 'surrogatepass')


class ClassFile:
    """The parts of a class file these checks need. Raises ValueError unless the whole file parses."""

    def __init__(self, data):
        self.data, self.pos = data, 0
        if self.u4() != 0xCAFEBABE:
            raise ValueError('not a class file')
        self.minor, self.major = self.u2(), self.u2()
        count = self.u2()
        self.pool = [None] * count
        i = 1
        while i < count:
            tag = self.u1()
            if tag == 1:
                self.pool[i] = ('utf8', decode_class_utf8(self.bytes(self.u2())))
            elif tag in (3, 4):
                self.bytes(4)
            elif tag in (5, 6):
                self.bytes(8)
                i += 1
            elif tag in (7, 8, 16, 19, 20):
                self.pool[i] = ('ref', tag, self.u2())
            elif tag in (9, 10, 11, 12, 17, 18):
                self.pool[i] = ('pair', tag, self.u2(), self.u2())
            elif tag == 15:
                self.bytes(1)
                self.pool[i] = ('ref', tag, self.u2())
            else:
                raise ValueError(f'unknown constant pool tag {tag}')
            i += 1
        self.access = self.u2()
        self.name = self.class_name(self.u2())
        self.u2()  # super class
        self.bytes(2 * self.u2())  # interfaces
        for _ in range(self.u2()):  # fields
            self.u2(), self.u2(), self.u2()
            self.attributes()
        self.methods = []
        for _ in range(self.u2()):
            access, name, descriptor = self.u2(), self.utf8(self.u2()), self.utf8(self.u2())
            attributes = self.attributes()
            self.methods.append((access, name, descriptor, attributes))
        self.attributes()
        if self.pos != len(data):
            raise ValueError('trailing bytes after the class file')

    def u1(self):
        return self.bytes(1)[0]

    def u2(self):
        return struct.unpack('>H', self.bytes(2))[0]

    def u4(self):
        return struct.unpack('>I', self.bytes(4))[0]

    def bytes(self, n):
        if self.pos + n > len(self.data):
            raise ValueError('truncated class file')
        chunk = self.data[self.pos:self.pos + n]
        self.pos += n
        return chunk

    def utf8(self, index):
        entry = self.pool[index] if 0 < index < len(self.pool) else None
        if not entry or entry[0] != 'utf8':
            raise ValueError(f'constant {index} is not UTF-8')
        return entry[1]

    def class_name(self, index):
        entry = self.pool[index] if 0 < index < len(self.pool) else None
        if not entry or entry[:2] != ('ref', 7):
            raise ValueError(f'constant {index} is not a class')
        return self.utf8(entry[2])

    def attributes(self):
        found = {}
        for _ in range(self.u2()):
            name, length = self.utf8(self.u2()), self.u4()
            found.setdefault(name, []).append(self.bytes(length))
        return found

    def member_refs(self):
        """(owner, name) of every field, method and interface method reference."""
        for entry in self.pool:
            if entry and entry[0] == 'pair' and entry[1] in (9, 10, 11):
                nat = self.pool[entry[3]]
                if not nat or nat[:2] != ('pair', 12):
                    raise ValueError('member reference without a name and type')
                yield self.class_name(entry[2]), self.utf8(nat[2])

    def string_constants(self):
        for entry in self.pool:
            if entry and entry[:2] == ('ref', 8):
                yield self.utf8(entry[2])

    def code_bodies(self):
        """(method name, max_locals, attribute names of its Code) for every method with a body."""
        for _access, name, _descriptor, attributes in self.methods:
            for code in attributes.get('Code', []):
                body = ClassFile.__new__(ClassFile)
                body.data, body.pos, body.pool = code, 0, self.pool
                body.u2()  # max_stack
                max_locals = body.u2()
                body.bytes(body.u4())
                body.bytes(8 * body.u2())  # exception table
                names = body.attributes()
                if body.pos != len(code):
                    raise ValueError(f'malformed Code attribute in {name}')
                yield name, max_locals, names


def native_content(data):
    """The kind of native executable data starts with, or None."""
    if data[:4] == b'\x7fELF':
        return 'ELF'
    if data[:4] in MACH_O:
        return 'Mach-O'
    if data[:2] == b'MZ' and len(data) >= 0x40:
        offset = struct.unpack('<I', data[0x3C:0x40])[0]
        if data[offset:offset + 4] == b'PE\0\0':
            return 'PE'
    return None


def check_jar(jar, label='JAR', depth=0, key_classes=None):
    """Raise RuntimeError on the first problem. Returns the number of class files checked."""
    if key_classes is None:
        key_classes = KEY_CLASSES if depth == 0 else ()
    if depth > MAX_DEPTH:
        raise RuntimeError(f'Too many nested archives in {label}')
    infos = jar.infolist()
    names = [i.filename for i in infos]
    if len(names) != len(set(names)):
        raise RuntimeError(f'Duplicate entries in {label}')
    try:
        bad = jar.testzip()
    except (zipfile.BadZipFile, zlib.error, EOFError) as ex:
        raise RuntimeError(f'Corrupt entry in {label}: {ex}') from None
    if bad is not None:
        raise RuntimeError(f'Corrupt entry (CRC mismatch) in {label}: {bad}')
    classes = bodies = described = 0
    for info in infos:
        name = info.filename
        if info.compress_type not in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED):
            raise RuntimeError(f'Unusual compression in {label}: {name}')
        if name.startswith('/') or '\\' in name or '..' in name.split('/'):
            raise RuntimeError(f'Unsafe entry path in {label}: {name}')
        if name.endswith('/'):
            continue
        if name.startswith('META-INF/singulo/native/') or NATIVE_NAME.search(name):
            raise RuntimeError(f'Native library in Java-only distribution: {name}')
        data = jar.read(info)
        kind = native_content(data)
        if kind:
            raise RuntimeError(f'Native library in Java-only distribution ({kind} content): {name}')
        if name.lower().endswith('.jar'):
            if info.file_size > 12 * 1024 * 1024:
                raise RuntimeError(f'Oversized nested JAR in Java-only distribution: {name}')
            with zipfile.ZipFile(io.BytesIO(data)) as nested:
                classes += check_jar(nested, f'{label}!{name}', depth + 1, key_classes=())
        elif name.endswith('.class'):
            with_locals, with_table = check_class(name, data, label)
            bodies += with_locals
            described += with_table
            classes += 1
        elif data[:4] == b'\xca\xfe\xba\xbe':
            # A fat Mach-O binary shares the class file magic. Class files must be named as such.
            raise RuntimeError(f'Class or Mach-O content outside a .class entry in {label}: {name}')
    for key in key_classes:
        if key not in names:
            raise RuntimeError(f'Missing main class in {label}: {key}')
        require_local_variables(key, jar.read(key), label)
    if depth == 0 and bodies and described < MIN_LOCAL_VARIABLE_SHARE * bodies:
        raise RuntimeError(f'Stripped debug information in {label}: only {described} of {bodies} method bodies '
                           'keep a LocalVariableTable')
    return classes


def check_class(name, data, label):
    """Returns how many method bodies have locals and how many of them keep a LocalVariableTable."""
    try:
        cls = ClassFile(data)
        refs = list(cls.member_refs())
        strings = set(cls.string_constants())
        bodies = [attributes for _method, max_locals, attributes in cls.code_bodies() if max_locals]
    except ValueError as ex:
        raise RuntimeError(f'Unreadable class file in {label}: {name} ({ex})') from None
    for owner, member in refs:
        if owner in LOADERS and member in LOAD_METHODS:
            raise RuntimeError(f'Native library loading in {label}: {name} calls {owner}.{member}')
    if 'loadLibrary' in strings:
        raise RuntimeError(f'Reflective native library loading in {label}: {name}')
    for access, method, _descriptor, _attributes in cls.methods:
        if access & ACC_NATIVE:
            raise RuntimeError(f'Native method in {label}: {name}.{method}')
    return len(bodies), sum('LocalVariableTable' in attributes for attributes in bodies)


def require_local_variables(name, data, label):
    """Every method body that has locals keeps javac's LocalVariableTable (and LineNumberTable)."""
    cls = ClassFile(data)
    bodies = 0
    for method, max_locals, attributes in cls.code_bodies():
        if max_locals == 0:
            continue
        bodies += 1
        if 'LocalVariableTable' not in attributes or 'LineNumberTable' not in attributes:
            raise RuntimeError(f'Stripped debug information in {label}: {name}.{method} has no LocalVariableTable')
    if bodies == 0:
        raise RuntimeError(f'No method bodies to check in {label}: {name}')


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('jar', type=Path)
    args = parser.parse_args()
    with zipfile.ZipFile(args.jar) as jar:
        classes = check_jar(jar, args.jar.name)
    print(f'{args.jar.name}: {classes} classes, no native code, javac debug information kept')


if __name__ == '__main__':
    try:
        main()
    except RuntimeError as ex:
        sys.exit(str(ex))
