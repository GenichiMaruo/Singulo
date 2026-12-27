#!/usr/bin/env python3
"""Preflight a 1.21.1 Fabric experiment save. --output publishes a converted copy only."""
from __future__ import annotations

import argparse
from collections import Counter
from contextlib import contextmanager
from dataclasses import dataclass, field as member
from pathlib import Path
import gzip
import os
import re
import shutil
import struct
import sys
import tempfile
import zlib

from machine_data import LAYOUTS, MACHINE_IDS, TARGETS, block_name, entries, field, translate
from nbt_io import COMPOUND, INT, STRING, Unsupported, Writer, read

DATA_VERSION = 3955
SECTOR = 4096
MAX_DECOMPRESSED = 32 * 1024 * 1024
MARKER = "singulo-machine-migration.txt"
REGION = re.compile(r"r\.(-?\d+)\.(-?\d+)\.mca")
CABLES = {"copper_wire", "superconducting_cable", "topological_wire", "horizon_bus"}
PIPES = {"fluid_pipe", "vacuum_jacketed_pipe", "superfluid_conduit", "horizon_duct"}
MACHINE_BLOCKS = set(LAYOUTS) | CABLES | PIPES | (TARGETS - {"machine", "cable"})


@dataclass
class Report:
    regions: int = 0
    chunks: int = 0
    modified: int = 0
    machines: Counter = member(default_factory=Counter)
    others: Counter = member(default_factory=Counter)
    failures: int = 0
    messages: list[str] = member(default_factory=list)

    def error(self, message):
        self.failures += 1
        if len(self.messages) < 50:
            self.messages.append(str(message))

    def summary(self):
        lines = [
            f"{self.regions} regions, {self.chunks} chunks, {self.modified} chunks to update",
            f"Machine checks: {dict(sorted(self.machines.items()))}",
            f"Other Singulo block entities (outside this migration): {dict(sorted(self.others.items()))}",
            f"Unsupported or damaged entries: {self.failures}",
            *self.messages,
        ]
        if self.failures > len(self.messages):
            lines.append(f"... and {self.failures - len(self.messages)} more")
        return "\n".join(lines)


def unpack(raw, method):
    if method == 3 and len(raw) <= MAX_DECOMPRESSED:
        return raw
    if method not in (1, 2):
        raise Unsupported(f"unsupported region compression {method} (external .mcc and LZ4 require re-saving first)")
    decoder = zlib.decompressobj(31 if method == 1 else 15)
    result = decoder.decompress(raw, MAX_DECOMPRESSED + 1)
    if len(result) > MAX_DECOMPRESSED or not decoder.eof or decoder.unused_data:
        raise Unsupported("truncated, oversized, or concatenated compressed chunk")
    return result


def repack(raw, method):
    if method == 1:
        return gzip.compress(raw, mtime=0)
    if method == 2:
        return zlib.compress(raw)
    return raw


def convert_chunk(raw, cx, cz, report):
    # A vanilla chunk without a Singulo identifier remains byte-for-byte untouched.
    if b"singulo:" not in raw:
        return raw
    name, chunk = read(raw)
    if "block_entities" not in chunk:
        return raw
    positions = set()
    found = False
    for be in entries(chunk, "block_entities"):
        identifier = field(be, "id", STRING, "")
        if not identifier.startswith("singulo:"):
            continue
        be_id = identifier.removeprefix("singulo:")
        if be_id not in TARGETS:
            if all(axis in be for axis in "xyz") and "sections" in chunk:
                pos = tuple(field(be, axis, INT) for axis in "xyz")
                block = block_name(chunk, pos)
                if block.startswith("singulo:") and block.removeprefix("singulo:") in MACHINE_BLOCKS:
                    raise Unsupported(f"unknown machine entity {identifier} at {pos} on {block}")
            report.others[be_id] += 1
            continue
        if field(chunk, "DataVersion", INT) != DATA_VERSION:
            raise Unsupported("target machine is outside Minecraft 1.21.1")
        if (field(chunk, "xPos", INT), field(chunk, "zPos", INT)) != (cx, cz):
            raise Unsupported("chunk position does not match its region table")
        pos = tuple(field(be, axis, INT) for axis in "xyz")
        if (pos[0] // 16, pos[2] // 16) != (cx, cz) or pos in positions:
            raise Unsupported(f"invalid or duplicate machine position {pos}")
        positions.add(pos)
        try:
            block = block_name(chunk, pos)
            if not block.startswith("singulo:"):
                raise Unsupported(f"block entity does not belong to {block}")
            station = block.removeprefix("singulo:")
            expected = {"cable": CABLES, "fluid_pipe": PIPES}.get(be_id, {be_id})
            if be_id not in MACHINE_IDS and station not in expected:
                raise Unsupported(f"{identifier} on unexpected block {block}")
            translate(be, be_id, station)
        except Unsupported as exc:
            raise Unsupported(f"{identifier} at {pos}: {exc}") from exc
        report.machines[station] += 1
        found = True
    if not found:
        return raw
    result = Writer().root(name, chunk)
    read(result)
    return result


def records(stream):
    size = os.fstat(stream.fileno()).st_size
    if size < 2 * SECTOR or size % SECTOR:
        raise Unsupported("invalid region size")
    header = stream.read(SECTOR)
    allocated = {0, 1}
    for index, (address,) in enumerate(struct.iter_unpack(">I", header)):
        if not address:
            continue
        start, count = address >> 8, address & 255
        sectors = range(start, start + count)
        if not count or (start + count) * SECTOR > size or not allocated.isdisjoint(sectors):
            raise Unsupported("overlapping or invalid region sector reference")
        allocated.update(sectors)
        yield index, start, count


def region(path, report, *, staging):
    match = REGION.fullmatch(path.name)
    if not match:
        raise Unsupported("unrecognized region filename")
    rx, rz = map(int, match.groups())
    with path.open("r+b" if staging else "rb") as stream:
        # Validate the original sector map before mutating this disposable copy.
        locations = list(records(stream))
        for index, start, count in locations:
            cx, cz = 32 * rx + index % 32, 32 * rz + index // 32
            report.chunks += 1
            stream.seek(start * SECTOR)
            length, method = struct.unpack(">IB", stream.read(5))
            if not 1 < length <= count * SECTOR - 4:
                raise Unsupported(f"invalid chunk length at ({cx}, {cz})")
            try:
                before = unpack(stream.read(length - 1), method)
                after = convert_chunk(before, cx, cz, report)
            except (Unsupported, UnicodeError, zlib.error, struct.error) as exc:
                report.error(f"{path.name} chunk ({cx}, {cz}): {exc}")
                continue
            if after == before:
                continue
            report.modified += 1
            compressed = repack(after, method)
            chunk = struct.pack(">IB", len(compressed) + 1, method) + compressed
            required = (len(chunk) + SECTOR - 1) // SECTOR
            if required > 255:
                raise Unsupported(f"converted chunk ({cx}, {cz}) requires external storage")
            if not staging:
                continue
            stream.seek(start * SECTOR)
            if required > count:
                stream.write(bytes(count * SECTOR))
                start = stream.seek(0, os.SEEK_END) // SECTOR
                if start >= 2**24:
                    raise Unsupported("region exceeds the Anvil address space")
                count = required
                stream.seek(index * 4)
                stream.write(struct.pack(">I", start * 256 + count))
                stream.seek(start * SECTOR)
            stream.write(chunk)
            stream.write(bytes(count * SECTOR - len(chunk)))


def scan(world, *, staging=False):
    report = Report()
    for path in sorted(world.rglob("*.mca")):
        if path.parent.name != "region":
            continue
        report.regions += 1
        try:
            region(path, report, staging=staging)
        except (OSError, Unsupported, struct.error) as exc:
            report.error(f"{path.relative_to(world)}: {exc}")
    return report


def check_world(source):
    if not source.is_dir() or not (source / "level.dat").is_file() or not (source / "region").is_dir():
        raise Unsupported("choose a Java Edition world containing level.dat and region/")
    if (source / MARKER).exists():
        raise Unsupported("this copy has already been migrated")
    revision = {}
    for path in source.rglob("*"):
        if path.is_symlink() or (not path.is_file() and not path.is_dir()):
            raise Unsupported(f"refusing symbolic link or special file {path.relative_to(source)}")
        info = path.stat()
        revision[path.relative_to(source)] = (info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns, info.st_ctime_ns)
        if path.name == "level.dat" and path.parent != source:
            raise Unsupported("nested world found inside the input directory")
        if path.parent.name == "region" and path.suffix == ".mcc":
            raise Unsupported(f"external region file: {path.relative_to(source)}")
    level = source / "level.dat"
    if level.stat().st_size > MAX_DECOMPRESSED:
        raise Unsupported("oversized level.dat")
    _, root = read(unpack(level.read_bytes(), 1))
    data = field(root, "Data", COMPOUND)
    if field(data, "DataVersion", INT) != DATA_VERSION:
        raise Unsupported("only Java Edition 1.21.1 worlds are supported")
    return revision


@contextmanager
def closed_world(source):
    # Java's DirectoryLock uses an exclusive file lock on session.lock.
    # Open for reading only and retain a shared lock until the copy is complete.
    lock = source / "session.lock"
    if not lock.exists():
        yield
        return
    if lock.is_symlink() or not lock.is_file():
        raise Unsupported("invalid session.lock")
    with lock.open("rb") as file:
        try:
            if os.name == "nt":
                import msvcrt
                msvcrt.locking(file.fileno(), msvcrt.LK_NBRLCK, 1)
            else:
                import fcntl
                fcntl.lockf(file, fcntl.LOCK_SH | fcntl.LOCK_NB)
        except OSError as exc:
            raise Unsupported("close Minecraft and the server before scanning this world") from exc
        yield


def run(source, output=None):
    source = Path(source).resolve(strict=True)
    if output is not None:
        output = Path(output)
        if output.is_symlink() or output.exists():
            raise Unsupported("output must be a new, nonexistent directory")
        output = output.resolve()
        if output == source or source in output.parents or not output.parent.is_dir():
            raise Unsupported("choose a new destination outside the source world, in an existing parent directory")
    with closed_world(source):
        revision = check_world(source)
        report = scan(source)
        if report.failures or output is None:
            return report

        # Validation happens before copying, then again against the isolated copy.
        # Only a complete successful copy is published. The input is never opened for writing.
        with tempfile.TemporaryDirectory(prefix=".singulo-convert-", dir=output.parent) as temporary:
            staged = Path(temporary) / "world"
            # Only the root session lock belongs to Java's DirectoryLock. An unrelated
            # file with that name in a data pack must survive. Do not follow new symlinks.
            shutil.copytree(source, staged, symlinks=True,
                            ignore=lambda directory, names: {"session.lock"} if Path(directory) == source else set())
            check_world(staged)
            converted = scan(staged, staging=True)
            if converted.failures:
                return converted
            # Counts alone would miss a player save or an inventory changing in place.
            if converted != report or check_world(source) != revision:
                raise Unsupported("world changed during migration, no copy published")
            (staged / MARKER).write_text(report.summary() + "\n", encoding="utf-8")
            if output.exists() or output.is_symlink():
                raise Unsupported("destination appeared during migration, no copy published")
            staged.rename(output)
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("world", type=Path)
    parser.add_argument("--output", type=Path, help="new sibling world directory, omit to check only")
    args = parser.parse_args()
    try:
        report = run(args.world, args.output)
    except (OSError, ValueError, struct.error, zlib.error) as exc:
        print(f"Stopped: {exc}", file=sys.stderr)
        return 2
    print(report.summary())
    if report.failures:
        print("Stopped. No converted world created.", file=sys.stderr)
        return 2
    print("Preflight only. No files changed." if args.output is None else f"Created {args.output}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
