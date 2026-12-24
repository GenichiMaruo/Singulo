"""Exact-arithmetic checks for the audit, without starting Minecraft or loading its ZIP."""
import unittest
from balance_audit import Model, Bill, NATURAL, RAID_DROPS, reachable, upkeep_furnaces


class BalanceArithmeticTests(unittest.TestCase):
    def model(self):
        m=Model.__new__(Model);m.all=[];m.routes={};m.meta={}
        return m

    def test_observatory_uses_runtime_parts_and_reusable_blueprint(self):
        m=self.model()
        parts={'singulo:observatory_core':1, 'singulo:observatory_deck':20,
               'singulo:interferometer_arm':4, 'singulo:telescope_mount':1,
               'singulo:telescope_objective':1, 'singulo:telescope_tube':2}
        m.add_structures({'observatory/5':parts})
        bill=Bill(m,True)
        bill.need('singulo:observatory',1)
        self.assertEqual(bill.raw,parts)
        self.assertNotIn('singulo:observatory',NATURAL)
        m.routes['singulo:desk_monitor']=m.synthetic('desk',{'singulo:blueprint_lab_furniture':1})
        self.assertIn('singulo:desk_monitor',reachable(m))
        bill.need('singulo:desk_monitor',2)
        self.assertEqual(bill.assets,{'singulo:blueprint_lab_furniture'})

    def test_base_structure_size_is_independent_of_export_order(self):
        m=self.model()
        m.add_structures({'cooling_tower/10':{},'cooling_tower/7':{},'particle_accelerator/8':{},
                          'particle_accelerator/16':{},'wormhole_generator/5':{}})
        self.assertEqual(m.struct_keys,{'cryogenic_cooling_tower':'cooling_tower/7',
                                        'particle_accelerator':'particle_accelerator/8',
                                        'wormhole_generator':'wormhole_generator/5'})

    def test_raid_loot_requires_beacon_and_catalyst(self):
        m=self.model()
        self.assertTrue(RAID_DROPS <= NATURAL)
        self.assertEqual(len(RAID_DROPS),5)
        m.routes['singulo:lure_beacon']=m.synthetic('beacon',{})
        self.assertFalse(RAID_DROPS & reachable(m))
        m.routes['singulo:lure_catalyst_2']=m.synthetic('lure',{'singulo:observation_log':1})
        self.assertTrue(RAID_DROPS <= reachable(m))
        del m.routes['singulo:lure_beacon']
        self.assertFalse(RAID_DROPS & reachable(m))

    def test_fusion_circuit_is_nine_tails_loot(self):
        m=self.model()
        circuit='singulo:fusion_circuit'
        self.assertIn(circuit,NATURAL)
        self.assertNotIn(circuit,reachable(m,['nine_tails']))
        self.assertIn(circuit,reachable(m))

    def test_reactor_free_ending_has_enough_upkeep_power(self):
        self.assertEqual(upkeep_furnaces(),30)

    def test_crafting_batches_reuse_leftovers(self):
        m=self.model();m.routes['wire']=m.synthetic('wire',{'minecraft:raw_copper':3},8)
        b=Bill(m,True);b.need('wire',1);b.need('wire',1)
        self.assertEqual(b.raw['minecraft:raw_copper'],3)
        self.assertEqual(b.stock['wire'],6)

    def test_amortized_bill_is_fractional_without_rounding(self):
        m=self.model();m.routes['wire']=m.synthetic('wire',{'minecraft:raw_copper':3},8)
        b=Bill(m);b.need('wire',1)
        self.assertEqual(float(b.raw['minecraft:raw_copper']),3/8)

    def test_metal_mass_is_storage_block_mass_not_ingot_count(self):
        m=self.model();m.routes['minecraft:iron_block']=m.synthetic('iron block',{'minecraft:raw_iron':9})
        m.routes['metal1']={**m.synthetic('metal1',{}),'mass':{'amount':9,'metal':True}}
        m.routes['metal2']=m.synthetic('metal2',{'metal1':9})
        b=Bill(m,True);b.need('metal2',1)
        self.assertEqual(b.raw['minecraft:raw_iron'],243)

    def test_catalyst_life_is_shared_across_operations(self):
        m=self.model();m.routes['singulo:time_crystal_catalyst']=m.synthetic('crystal',{'raw_seed':1})
        m.routes['module']=m.synthetic('module',{})
        m.routes['module']['inputs']=[{'options':['singulo:time_crystal_catalyst'],'count':1,'uses':36000,'tier':4}]
        b=Bill(m,True);b.need('module',1);b.need('module',1)
        self.assertEqual(b.raw['raw_seed'],2)
        self.assertEqual(b.use_stock['singulo:time_crystal_catalyst'],36000)
        self.assertEqual(b.life['singulo:time_crystal_catalyst'],72000)

    def test_free_liquid_nitrogen_keeps_energy_when_tower_speeds_up(self):
        m=self.model()
        m.routes['nitrogen']={**m.synthetic('nitrogen',{},100,20,1250),'station':'cryogenic_cooling_tower'}
        for stage,energy in [(2,25004),(3,25000)]:
            b=Bill(m,True,stage);b.need('nitrogen',100)
            self.assertEqual(b.energy,energy)

    def test_large_accelerator_halves_recipe_work_and_energy(self):
        m=self.model()
        m.routes['metal']={**m.synthetic('metal',{},1,200,1000),'station':'particle_accelerator','min_size':16}
        b=Bill(m,True,4);b.need('metal',1)
        self.assertEqual(b.energy,100000)
        self.assertEqual(b.work['particle_accelerator'],100)

    def test_cycles_fail_instead_of_becoming_free_materials(self):
        m=self.model();m.routes['a']=m.synthetic('a',{'b':1});m.routes['b']=m.synthetic('b',{'a':1})
        with self.assertRaisesRegex(RuntimeError,'cycle'):Bill(m).need('a',1)


if __name__=='__main__':unittest.main()
