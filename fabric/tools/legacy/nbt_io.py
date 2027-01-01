"""Read/write Java Edition NBT without inferring a tag type from its value.

Unknown screen, item, data pack and vanilla fields retain their original types.
Round-trip checks reject encodings which would change untouched data on write.
"""
from __future__ import annotations

import io
import struct
from array import array
from dataclasses import dataclass
from sys import byteorder

END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTES, STRING, LIST, COMPOUND, INTS, LONGS = range(13)
NUMBERS = {BYTE: "b", SHORT: "h", INT: "i", LONG: "q", FLOAT: "f", DOUBLE: "d"}
ARRAYS = {INTS: "i", LONGS: "q"}
MAX_DEPTH = 128
MAX_LIST = 1_000_000


class Unsupported(ValueError):
    """A lossless conversion cannot be guaranteed for this input."""


@dataclass(slots=True)
class Tag:
    kind: int
    value: object


@dataclass(slots=True)
class ListValue:
    element: int
    values: list


def compounds(entries: list[dict]) -> Tag:
    return Tag(LIST, ListValue(COMPOUND, entries))


def ints(values) -> Tag:
    return Tag(INTS, array("i", values))


class Reader:
    def __init__(self, data: bytes):
        self.data = memoryview(data)
        self.pos = 0

    def take(self, size: int):
        if size < 0 or self.pos + size > len(self.data):
            raise Unsupported("truncated or negative-length NBT field")
        start = self.pos
        self.pos += size
        return self.data[start:self.pos]

    def number(self, fmt):
        return struct.unpack(">" + fmt, self.take(struct.calcsize(">" + fmt)))[0]

    def string(self):
        # Java's modified UTF-8 encodes NUL as C0 80 and astral characters as
        # two surrogate code units. Retain those code units verbatim.
        raw = bytes(self.take(self.number("H")))
        return raw.replace(b"\xc0\x80", b"\x00").decode("utf-8", "surrogatepass")

    def payload(self, kind, depth=0):
        if depth > MAX_DEPTH:
            raise Unsupported("NBT nesting too deep")
        if kind in NUMBERS:
            return self.number(NUMBERS[kind])
        if kind == STRING:
            return self.string()
        if kind == COMPOUND:
            result = {}
            while (child := self.number("B")) != END:
                name = self.string()
                if name in result:
                    raise Unsupported(f"duplicate NBT field {name!r}")
                result[name] = Tag(child, self.payload(child, depth + 1))
            return result
        if kind == LIST:
            child = self.number("B")
            length = self.number("i")
            if child > LONGS or (child == END and length) or not 0 <= length <= MAX_LIST:
                raise Unsupported("invalid or oversized NBT list")
            return ListValue(child, [self.payload(child, depth + 1) for _ in range(length)])
        if kind == BYTES:
            return bytes(self.take(self.number("i")))
        if kind in ARRAYS:
            values = array(ARRAYS[kind])
            count = self.number("i")
            values.frombytes(self.take(count * values.itemsize))
            if byteorder == "little":
                values.byteswap()
            return values
        raise Unsupported(f"unknown NBT tag type {kind}")

    def root(self):
        if self.number("B") != COMPOUND:
            raise Unsupported("expected a root compound")
        name = self.string()
        fields = self.payload(COMPOUND)
        if self.pos != len(self.data):
            raise Unsupported("extra data after NBT root")
        return name, fields


class Writer:
    def __init__(self):
        self.buffer = io.BytesIO()

    def number(self, fmt, value):
        self.buffer.write(struct.pack(">" + fmt, value))

    def string(self, value):
        raw = value.encode("utf-8", "surrogatepass").replace(b"\x00", b"\xc0\x80")
        self.number("H", len(raw))
        self.buffer.write(raw)

    def payload(self, kind, value):
        if kind in NUMBERS:
            self.number(NUMBERS[kind], value)
        elif kind == STRING:
            self.string(value)
        elif kind == COMPOUND:
            for key, field in value.items():
                self.number("B", field.kind)
                self.string(key)
                self.payload(field.kind, field.value)
            self.number("B", END)
        elif kind == LIST:
            self.number("B", value.element)
            self.number("i", len(value.values))
            for entry in value.values:
                self.payload(value.element, entry)
        elif kind == BYTES:
            self.number("i", len(value))
            self.buffer.write(value)
        elif kind in ARRAYS:
            values = array(ARRAYS[kind], value)
            self.number("i", len(values))
            if byteorder == "little":
                values.byteswap()
            self.buffer.write(values.tobytes())
        else:
            raise Unsupported(f"unknown NBT type {kind}")

    def root(self, name: str, fields: dict) -> bytes:
        self.number("B", COMPOUND)
        self.string(name)
        self.payload(COMPOUND, fields)
        return self.buffer.getvalue()


def read(data: bytes):
    name, fields = Reader(data).root()
    if Writer().root(name, fields) != data:
        raise Unsupported("input NBT does not round-trip byte for byte")
    return name, fields
