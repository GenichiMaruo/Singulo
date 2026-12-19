"""既定値で終盤の所要時間・材料供給・電力の余裕を検証する。"""

import math
import unittest

import rc_power_balance as power


class PowerBalanceTests(unittest.TestCase):
    def test_full_rate_keeps_milestones_and_buffer_time(self):
        before, after = power.OLD, power.RC
        self.assertEqual(after.birth_energy(), 2_970 * power.GFE)
        self.assertEqual(2 * after.birth_energy(), 3 * before.birth_energy())
        for cfg in (before, after):
            self.assertEqual(cfg.seed, 1500 * cfg.limit)
            self.assertEqual(4 * cfg.limit, 40 * cfg.upkeep)
            self.assertEqual(cfg.synthesis_ticks("c:stones"), 1)
            self.assertEqual(cfg.synthesis_ticks("minecraft:diamond"), 100)
            self.assertEqual(cfg.synthesis_ticks("minecraft:nether_star"), 50_000)

    def test_transfer_and_stabilization_thresholds(self):
        wire = int(power.DEFAULT["topologicalCableRate"])
        self.assertEqual(wire, power.OLD.upkeep)
        self.assertLess(wire, power.RC.upkeep)
        self.assertGreater(power.sustained(2000, .9), power.RC.upkeep)
        self.assertLess(power.sustained(5000, .99), power.RC.limit)
        self.assertGreaterEqual(int(power.DEFAULT["horizonCableRate"]), power.MAX_OUTPUT)
        self.assertGreaterEqual(power.MAX_OUTPUT, power.RC.limit)
        self.assertLessEqual(power.RC.limit, 2**31 - 1)

    def test_jet_forge_can_run_alone_or_share_one_batch(self):
        ticks, peak, cost = power.forge(1)
        self.assertEqual((ticks, peak, cost), (1570, 250 * power.MFE, 316_250_000_000))
        _, parallel, total = power.forge(power.BATCH)
        self.assertLessEqual(parallel, int(power.DEFAULT["jetForgeMaxInput"]))
        self.assertLess(power.OLD.limit + parallel, power.MAX_OUTPUT)
        self.assertLess(power.RC.limit + peak, power.MAX_OUTPUT)
        self.assertGreater(power.RC.limit + total / ticks, power.MAX_OUTPUT)
        self.assertLess(power.RC.upkeep + parallel, power.MAX_OUTPUT)

    def test_fuel_shortfall_and_startup(self):
        self.assertEqual(power.PRESS_TICKS, 41)
        self.assertEqual(power.run(0, power.MAX_OUTPUT), (0, 0, 1200))
        demand = power.RC.limit + power.INGOT["energy"]
        few = power.run(4, demand)
        full = power.run(11, demand)
        self.assertLess(few[1], demand * 1200 / 2)
        self.assertGreater(few[2], 600)
        self.assertEqual(full[2], 4)
        self.assertEqual(full[1], demand * (1200 - full[2]))
        self.assertLessEqual(full[1], full[0] * power.pellet_fe(1))

    def test_synthesis_cannot_recover_the_cost_as_fuel(self):
        mass = power.PELLET["mass"]["amount"] / power.PELLET["result"]["count"]
        self.assertEqual(mass, power.REACTOR["PELLET_MASS"])
        self.assertEqual(power.pellet_fe(1), 8_452_994_616)
        self.assertLess(power.pellet_fe(1), power.RC.base * mass)
        self.assertEqual(math.ceil(power.RC.birth_energy() / power.pellet_fe(1)), 352)
