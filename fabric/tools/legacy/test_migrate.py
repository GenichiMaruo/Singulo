import gzip
import shutil
import struct
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import machine_data as machine
import migrate
import nbt_io as nbt
from nbt_io import BYTE, BYTES, COMPOUND, DOUBLE, FLOAT, INT, LIST, LONG, LONGS, SHORT, STRING
from nbt_io import ListValue, Tag, Unsupported, Writer, compounds, ints, read


def stack(number):
    return {
        "Slot": Tag(BYTE, number),
        "id": Tag(STRING, "minecraft:iron_ingot"),
        "count": Tag(INT, number + 1),
        "components": Tag(COMPOUND, {"minecraft:custom_name": Tag(STRING, f'"材料 {number}"')}),
    }


def processing(station, slots=None):
    layout = machine.LAYOUTS[station]
    if slots is None:
        slots = range(layout.old_size)
    result = {
        "id": Tag(STRING, "singulo:" + (station if station in machine.SEPARATE else "machine")),
        "items": Tag(COMPOUND, {"Items": compounds([stack(s) for s in slots])}),
        "slot_layout": ints([layout.inputs, layout.outputs]),
        "energy": Tag(INT, 2451),
        "enabled": Tag(BYTE, 1),
    }
    for tank in layout.tanks:
        for variant in tank:
            result[variant + "_droplets"] = Tag(LONG, 0)
    return result


def as_chunk(station, data, cx=-1, cz=0):
    # The last entry of a 5-bit packed word is followed by padding, not by a
    # split index. Use a negative world x and a negative section to catch both.
    palette = [{"Name": Tag(STRING, f"minecraft:test_{i}")} for i in range(16)]
    palette.append({"Name": Tag(STRING, "singulo:" + station)})
    states = [0] * 342
    offset = (1 << 8) + (9 << 4) + 12
    states[offset // 12] |= 16 << ((offset % 12) * 5)
    be = {**data, "x": Tag(INT, cx * 16 + 12), "y": Tag(INT, -15), "z": Tag(INT, cz * 16 + 9)}
    section = {"Y": Tag(BYTE, -1), "block_states": Tag(COMPOUND, {
        "palette": compounds(palette), "data": Tag(LONGS, states),
    })}
    return {
        "DataVersion": Tag(INT, 3955), "xPos": Tag(INT, cx), "zPos": Tag(INT, cz),
        "block_entities": compounds([be]), "sections": compounds([section]),
        "unrelated": Tag(STRING, "untouched"),
    }


def make_world(source, station, data, method=2):
    folder = source / "region"
    folder.mkdir(parents=True)
    level = {"Data": Tag(COMPOUND, {"DataVersion": Tag(INT, 3955)})}
    (source / "level.dat").write_bytes(gzip.compress(Writer().root("", level)))
    (source / "session.lock").write_bytes("☃".encode())
    (source / "playerdata").mkdir()
    (source / "playerdata/player.dat").write_bytes(b"untouched")
    path = folder / "r.-1.0.mca"
    chunk = Writer().root("", as_chunk(station, data))
    compressed = migrate.repack(chunk, method)
    body = struct.pack(">IB", len(compressed) + 1, method) + compressed
    sectors = (len(body) + 4095) // 4096
    header = bytearray(8192)
    struct.pack_into(">I", header, 31 * 4, 2 * 256 + sectors)
    struct.pack_into(">I", header, 4096 + 31 * 4, 1234)
    path.write_bytes(header + body.ljust(sectors * 4096, b"\0"))
    return path


def read_world(world):
    region = (world / "region/r.-1.0.mca").read_bytes()
    address = struct.unpack_from(">I", region, 31 * 4)[0]
    offset = (address // 256) * 4096
    length, method = struct.unpack_from(">IB", region, offset)
    payload = migrate.unpack(region[offset + 5:offset + 4 + length], method)
    return read(payload)[1]


def files(world):
    return {file.relative_to(world): file.read_bytes() for file in world.rglob("*") if file.is_file()}


class TestNbt(unittest.TestCase):
    def test_every_java_nbt_type_preserves_bytes(self):
        fields = {
            "byte": Tag(BYTE, -128), "short": Tag(SHORT, -32000), "int": Tag(INT, 100000),
            "long": Tag(LONG, -(2**63)), "float": Tag(FLOAT, 0.25), "double": Tag(DOUBLE, 3.125),
            "bytes": Tag(BYTES, b"\x00\xff\x03"), "string": Tag(STRING, "x\0\ud83d\ude00"),
            "list": Tag(LIST, ListValue(STRING, ["ラベル", "한국어"])),
            "compound": Tag(COMPOUND, {"longs": Tag(LONGS, [2**63 - 1, -1111]), "ints": ints([1, 2])}),
        }
        raw = Writer().root("name", fields)
        name, loaded = read(raw)
        self.assertEqual(Writer().root(name, loaded), raw)
        self.assertIn(b"\xc0\x80", raw)
        with self.assertRaises(Unsupported):
            read(raw[:-1])
        with self.assertRaises(Unsupported):
            read(raw + b"\0")


class TestLayout(unittest.TestCase):
    def test_reloaded_compressor_empty_recipe_sentinel(self):
        be = processing("compressor")
        be["mass_recipe"] = Tag(STRING, "minecraft:")
        be["mass"] = Tag(DOUBLE, 123.5)
        machine.translate(be, "machine", "compressor")
        self.assertNotIn("mass_recipe", be)
        self.assertEqual(be["mass"], Tag(DOUBLE, 123.5))
        selected = processing("compressor")
        selected["mass_recipe"] = Tag(STRING, "singulo:iron")
        with self.assertRaisesRegex(Unsupported, "normal mode"):
            machine.translate(selected, "machine", "compressor")

    def test_all_normal_processing_layouts_preserve_stacks_and_energy(self):
        for station, layout in machine.LAYOUTS.items():
            with self.subTest(station=station):
                data = processing(station)
                be = data["id"].value.removeprefix("singulo:")
                for i, tank in enumerate(layout.tanks, 1):
                    data[tank[0] + "_droplets"] = Tag(LONG, i * 81)
                machine.translate(data, be, station)
                items = machine.inventory(data, "items", layout.new_size)
                restored = list(items.values())
                if station == "precision_assembler":
                    restored.extend(machine.inventory(data, "assembly_grid", 21).values())
                self.assertEqual(sorted(s["count"].value for s in restored), list(range(1, layout.old_size + 1)))
                self.assertEqual(data["energy"].value, 2451)
                self.assertEqual(data["id"].value, "singulo:" +
                                 ("cooling_tower_controller" if station == "cooling_tower_controller" else "machine"))
                for i, tank in enumerate(machine.entries(data, "tanks"), 1):
                    self.assertEqual(tank["Fluid"].value["amount"].value, i)
                    self.assertEqual(tank["Fluid"].value["id"].value, machine.FLUID_IDS[layout.tanks[i - 1][0]])

    def test_assembler_grid_keeps_cells_catalyst_and_returns(self):
        data = processing("precision_assembler")
        data["pending_returns"] = ints([3, 13])
        machine.translate(data, "machine", "precision_assembler")
        items = machine.inventory(data, "items", 6)
        self.assertEqual([items[i]["count"].value - 1 for i in range(5)], [21, 24, 22, 23, 25])
        self.assertNotIn(5, items)
        self.assertEqual(list(data["assembly_returns"].value), [3, 13])
        self.assertEqual(list(data["pending_returns"].value), [])
        self.assertEqual(list(data["slot_layout"].value), [0, 1])
        for i, item in machine.inventory(data, "assembly_grid", 21).items():
            self.assertEqual(item["components"], stack(i)["components"])

    def test_refuses_ambiguous_mixed_tank_unknown_slots_and_active_work(self):
        for reason in ("mixed", "fraction", "unknown", "duplicate", "layout", "active", "paid"):
            with self.subTest(reason=reason), self.assertRaises(Unsupported):
                data = processing("catalytic_reactor")
                if reason == "mixed":
                    data["water_droplets"] = data["nitrogen_droplets"] = Tag(LONG, 81)
                if reason == "fraction":
                    data["nitrogen_droplets"] = Tag(LONG, 80)
                if reason in ("unknown", "duplicate"):
                    data["items"].value["Items"].value.values.append(stack(8 if reason == "unknown" else 0))
                if reason == "layout":
                    data["slot_layout"] = ints([1, 2])
                if reason == "active":
                    data["progress"] = Tag(INT, 1)
                if reason == "paid":
                    data["work_fraction"] = Tag(DOUBLE, 0.25)
                machine.translate(data, "machine", "catalytic_reactor")

    def test_preserves_catalyst_contents_and_rejects_unreadable_items(self):
        data = processing("precision_assembler")
        magazine = Tag(COMPOUND, {"loaded": Tag(COMPOUND, stack(0)), "returns": compounds([stack(2)])})
        data["magazine"] = magazine
        machine.translate(data, "machine", "precision_assembler")
        self.assertEqual(data["magazine"], magazine)
        for item in ("iron_ingot", "singulo:basic_circuit", "third-party.2:parts/bolt_4"):
            machine.check_stack({**stack(0), "id": Tag(STRING, item)}, "valid ID")
        for item in ("", ":air", "minecraft:", "minecraft:bad id", "MOD:gear", "my:mod:gear", "my/mod:gear"):
            with self.subTest(item=item), self.assertRaises(Unsupported):
                machine.check_stack({**stack(0), "id": Tag(STRING, item)}, "damaged ID")
        for key, invalid in (("id", Tag(STRING, "minecraft:air")), ("count", Tag(INT, 100)),
                             ("components", Tag(STRING, "not a patch"))):
            with self.subTest(field=key), self.assertRaises(Unsupported):
                damaged = processing("laser_cooler")
                damaged["magazine"] = Tag(COMPOUND, {"loaded": Tag(COMPOUND, {**stack(0), key: invalid})})
                machine.translate(damaged, "laser_cooler", "laser_cooler")

    def test_refuses_energy_that_would_be_clamped_on_read(self):
        for be, data in (
            ("gravity_lift", {"energy": Tag(INT, 100001)}),
            ("cable", {"pending_power": Tag(LONG, -1)}),
            ("fluid_pump", {"energy": Tag(LONG, 2**31)}),
            ("thermoelectric_generator", {"generation_fraction": Tag(DOUBLE, float("nan"))}),
        ):
            with self.subTest(be=be), self.assertRaises(Unsupported):
                machine.translate(data, be)
        valid = {"energy": Tag(INT, 100000)}
        machine.translate(valid, "gravity_lift")
        self.assertEqual(valid["energy"], Tag(INT, 100000))

    def test_fuel_credit_round_trips_all_135_values(self):
        for numerator in range(135):
            data = {"generation_fraction_units": Tag(INT, numerator), "hydrogen_droplets": Tag(LONG, 162),
                    "oxygen_droplets": Tag(LONG, 81), "standby": Tag(BYTE, 1)}
            machine.translate(data, "hydrogen_fuel_cell")
            self.assertEqual("generation_fraction" in data, numerator != 0)
            self.assertEqual(round(machine.field(data, "generation_fraction", DOUBLE, 0) * 135), numerator)
            self.assertEqual(data["hydrogen"].value["Fluid"].value["amount"].value, 2)
            self.assertEqual(data["oxygen"].value["Fluid"].value["amount"].value, 1)
            self.assertEqual(data["standby"].value, 1)

    def test_pump_credits_and_thermal_neighbors(self):
        pump = {"fabricPrepaidDropletCredit": Tag(LONG, 81 * 54), "fabricDropletCredit": Tag(LONG, -1),
                "fabricMovedDroplets": Tag(LONG, 81 * 4096), "closed": Tag(INT, 3), "nextOutlet": Tag(INT, 5)}
        machine.translate(pump, "fluid_pump")
        self.assertEqual(pump["prepaidMilliFe"], Tag(INT, 54))
        self.assertEqual(pump["tickCredit"], Tag(INT, -1))
        self.assertEqual(pump["movedThisTick"], Tag(LONG, 4096))
        self.assertEqual(pump["nextOutlet"].value, 5)
        generator = {"fabric_cold_source": Tag(LONG, -12), "melt": Tag(DOUBLE, 0.4)}
        machine.translate(generator, "thermoelectric_generator")
        self.assertEqual(generator["meltSource"], Tag(LONG, -12))
        self.assertNotIn("fabric_cold_source", generator)
        with self.assertRaises(Unsupported):
            machine.translate({"fabricPrepaidDropletCredit": Tag(LONG, 82)}, "fluid_pump")


class TestWorld(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.src = Path(temp.name) / "original"
        self.out = Path(temp.name) / "converted"

    def test_preflight_and_copy_never_modify_the_input(self):
        data = processing("laser_cooler")
        data["liquid_helium_droplets"] = Tag(LONG, 81 * 27)
        make_world(self.src, "laser_cooler", data)
        (self.src / "playerdata/session.lock").write_bytes(b"unrelated")
        original = files(self.src)
        report = migrate.run(self.src)
        self.assertEqual(report.modified, 1)
        self.assertEqual(files(self.src), original)
        self.assertFalse(self.out.exists())
        self.assertEqual(migrate.run(self.src, self.out), report)
        self.assertEqual(files(self.src), original)
        self.assertFalse((self.out / "session.lock").exists())
        self.assertEqual((self.out / "playerdata/session.lock").read_bytes(), b"unrelated")
        self.assertEqual((self.out / "playerdata/player.dat").read_bytes(), b"untouched")
        converted = read_world(self.out)
        self.assertEqual(converted["unrelated"].value, "untouched")
        machine_be = machine.entries(converted, "block_entities")[0]
        self.assertEqual(machine_be["id"].value, "singulo:machine")
        self.assertEqual(machine.entries(machine_be, "tanks")[1]["Fluid"].value["amount"].value, 27)
        self.assertEqual(machine.block_name(converted, (-4, -15, 9)), "singulo:laser_cooler")
        with self.assertRaises(Unsupported):
            migrate.run(self.out)

    def test_gzip_and_uncompressed_anvil_chunks(self):
        for method in (1, 3):
            station = "electrolyzer"
            data = processing(station)
            data["water_droplets"] = Tag(LONG, 81 * 16)
            src = self.src.with_name(f"input-{method}")
            dst = self.out.with_name(f"out-{method}")
            make_world(src, station, data, method)
            self.assertEqual(migrate.run(src, dst).modified, 1)
            target = machine.entries(read_world(dst), "block_entities")[0]
            self.assertEqual(machine.entries(target, "tanks")[0]["Fluid"].value["amount"].value, 16)

    def test_rejects_output_collisions_and_nested_paths(self):
        make_world(self.src, "kiln", processing("kiln"))
        self.out.mkdir()
        for dst in (self.src, self.out, self.src / "child"):
            with self.subTest(destination=dst), self.assertRaises(Unsupported):
                migrate.run(self.src, dst)

    def test_unknown_machine_id_stops_but_unrelated_entities_are_copied(self):
        data = {"id": Tag(STRING, "singulo:other"), "unknown": Tag(INT, 47)}
        make_world(self.src, "kiln", data)
        original = files(self.src)
        self.assertEqual(migrate.run(self.src, self.out).failures, 1)
        self.assertFalse(self.out.exists())
        self.assertEqual(files(self.src), original)
        second = self.src.with_name("second")
        make_world(second, "other", data)
        report = migrate.run(second, self.out)
        self.assertEqual(report.failures, 0)
        self.assertEqual(report.others["other"], 1)
        self.assertEqual(read_world(second), read_world(self.out))

    def test_one_bad_dimension_cancels_everything(self):
        make_world(self.src, "kiln", processing("kiln"))
        data = processing("peltier_cooler")
        data["water_droplets"] = Tag(LONG, 82)
        second = self.src.with_name("world2")
        source = make_world(second, "peltier_cooler", data)
        dest = self.src / "DIM-1/region"
        dest.mkdir(parents=True)
        (dest / source.name).write_bytes(source.read_bytes())
        original = files(self.src)
        report = migrate.run(self.src, self.out)
        self.assertEqual(report.failures, 1)
        self.assertEqual(report.modified, 1)
        self.assertFalse(self.out.exists())
        self.assertEqual(files(self.src), original)

    def test_bad_sector_table_or_external_data_blocks_output(self):
        path = make_world(self.src, "kiln", processing("kiln"))
        data = bytearray(path.read_bytes())
        data[0:4] = data[31*4:32*4]
        path.write_bytes(data)
        self.assertEqual(migrate.run(self.src, self.out).failures, 1)
        self.assertFalse(self.out.exists())
        (path.parent / "c.0.0.mcc").touch()
        with self.assertRaises(Unsupported):
            migrate.run(self.src, self.out)

    def test_concurrent_save_aborts_even_when_machine_counts_are_unchanged(self):
        make_world(self.src, "kiln", processing("kiln"))
        copytree = shutil.copytree

        def save_during_copy(src, dst, *args, **kwargs):
            result = copytree(src, dst, *args, **kwargs)
            if Path(src) == self.src:
                (self.src / "playerdata/player.dat").write_bytes(b"external update")
            return result

        with patch("migrate.shutil.copytree", side_effect=save_during_copy), self.assertRaisesRegex(Unsupported, "world changed"):
            migrate.run(self.src, self.out)
        self.assertFalse(self.out.exists())
        self.assertEqual((self.src / "playerdata/player.dat").read_bytes(), b"external update")

    def test_copy_failure_leaves_no_partial_output(self):
        make_world(self.src, "kiln", processing("kiln"))
        original = files(self.src)
        with patch("migrate.shutil.copytree", side_effect=OSError("disk full")), self.assertRaises(OSError):
            migrate.run(self.src, self.out)
        self.assertFalse(self.out.exists())
        self.assertEqual(files(self.src), original)


if __name__ == "__main__":
    unittest.main()
