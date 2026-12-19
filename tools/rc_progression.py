"""Measure successive construction goals, carrying integer leftovers between stages."""

import json
from pathlib import Path

from balance_audit import Bill, Model, itemid
from recipes import MILESTONES


def progression(model):
    bill = Bill(model, integer=True)
    for stage, items in MILESTONES.items():
        bill.stage = stage
        for name, count in items.items():
            bill.need(itemid(name), count)
        if stage == 4:
            bill.need('analysis:accelerator_upgrade', 1)
        yield str(stage), bill.summary()
    bill.need('analysis:genesis_engine/7', 1)
    bill.need('singulo:primordial_seed', 1)
    yield 'genesis', bill.summary()


if __name__ == '__main__':
    runtime = Path('build/balance/runtime.json')
    if not runtime.exists():
        raise SystemExit('Export effective recipes with tools/review/balance.gradle first.')
    model = Model(json.loads(runtime.read_bytes()))
    print('Stage | Raw iron | Raw copper | Quartz | Recipe time (s) | Recipe energy (FE)')
    for stage, totals in progression(model):
        raw = totals['raw']
        values = [raw.get('minecraft:' + name, 0) for name in ('raw_iron', 'raw_copper', 'quartz')]
        values.extend([totals['serial_machine_seconds'], totals['energy_fe']])
        print(stage, *(f'{value:,.2f}'.rstrip('0').rstrip('.') for value in values), sep=' | ')
