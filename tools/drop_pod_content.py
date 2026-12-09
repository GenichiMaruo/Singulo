"""0.26.0 Phase 6: 小規模地表イベント遺構（軌道落下ポッド／墜落衛星）。

ワールド生成データ（バイオームタグ・構造物・構造物セット）、保管庫の中身（旧文明のサンプルプログラムカード・
防衛設備の試作品断片・クリスタルメモリ）、ハンドブックのページ。
"""

MODID = 'singulo'

BIOMES = [
    'minecraft:plains', 'minecraft:sunflower_plains', 'minecraft:savanna', 'minecraft:savanna_plateau',
    'minecraft:windswept_savanna', 'minecraft:desert', 'minecraft:badlands', 'minecraft:meadow',
    'minecraft:forest', 'minecraft:birch_forest', 'minecraft:taiga', 'minecraft:snowy_plains',
]

# 旧文明のサンプルプログラムカード（Phase 2 の導入になる実用的な短いスクリプト）
SAMPLE_PROGRAMS = [
    (
        '# Archive-01: Power Watch\n'
        'while True:\n'
        '    p = power()\n'
        '    if p.percent < 25:\n'
        '        emit("back", 15)\n'
        '    else:\n'
        '        emit("back", 0)\n'
        '    wait(2)\n'
    ),
    (
        '# Archive-02: Beacon Relay\n'
        'while True:\n'
        '    b = beacon()\n'
        '    if b and b.active:\n'
        '        if b.core < 60:\n'
        '            emit("back", 15)\n'
        '            broadcast("defend", b.pos)\n'
        '        else:\n'
        '            emit("back", 8)\n'
        '    else:\n'
        '        emit("back", 0)\n'
        '    wait(2)\n'
    ),
    (
        '# Archive-03: Stall Alarm\n'
        'while True:\n'
        '    p = power()\n'
        '    emit("back", min(15, p.stalled))\n'
        '    wait(2)\n'
    ),
    (
        '# Archive-04: Perimeter Guard\n'
        'while True:\n'
        '    for m in mobs(here(), 12, "hostile"):\n'
        '        attack(m, here(), 16)\n'
        '    wait(1)\n'
    ),
]


def snbt_quote(value):
    # SNBT quotes and backslashes are escaped; literal newlines are preserved.
    return '"' + value.replace('\\', '\\\\').replace('"', '\\"') + '"'


def write_all(write_json, data_dir, mid):
    """軌道落下ポッド／墜落衛星のワールド生成 JSON と保管庫の loot table を書き出す。"""
    write_json(data_dir / 'tags' / 'worldgen' / 'biome' / 'has_structure' / 'orbital_drop_pod.json', {'values': BIOMES})
    write_json(data_dir / 'worldgen' / 'structure' / 'orbital_drop_pod.json', {
        'type': f'{MODID}:orbital_drop_pod',
        'biomes': f'#{MODID}:has_structure/orbital_drop_pod',
        'step': 'surface_structures',
        'spawn_overrides': {},
        'terrain_adaptation': 'none',
    })
    write_json(data_dir / 'worldgen' / 'structure_set' / 'orbital_drop_pod.json', {
        'structures': [{'structure': f'{MODID}:orbital_drop_pod', 'weight': 1}],
        'placement': {'type': 'minecraft:random_spread', 'spacing': 24, 'separation': 10, 'salt': 19370619},
    })

    program_entries = [
        {
            'type': 'minecraft:item',
            'name': mid('プログラムカード'),
            'weight': 1,
            'functions': [{
                'function': 'minecraft:set_nbt',
                # The 1.20.1 component bridge stores the program in stack NBT.
                'tag': '{' + snbt_quote(f'{MODID}:program') + ':' + snbt_quote(src) + '}',
            }],
        }
        for src in SAMPLE_PROGRAMS
    ]
    defense_parts = [
        {'type': 'minecraft:item', 'name': mid('粒子収束レンズ'), 'weight': 3},
        {'type': 'minecraft:item', 'name': mid('重力井戸の核'), 'weight': 3},
        {'type': 'minecraft:item', 'name': mid('再生装甲材'), 'weight': 3},
        {'type': 'minecraft:item', 'name': mid('妨害信号核'), 'weight': 3},
        {'type': 'minecraft:item', 'name': mid('戦術複合材'), 'weight': 2},
    ]
    salvage_parts = [
        {'type': 'minecraft:item', 'name': mid('鋼板'), 'weight': 4,
         'functions': [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 2, 'max': 5}}]},
        {'type': 'minecraft:item', 'name': mid('基礎回路'), 'weight': 3,
         'functions': [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 1, 'max': 3}}]},
        {'type': 'minecraft:item', 'name': mid('状態表示灯'), 'weight': 2,
         'functions': [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 1, 'max': 2}}]},
        {'type': 'minecraft:item', 'name': mid('プログラムカード'), 'weight': 2},
    ]
    pools = [
        {'rolls': 1, 'entries': program_entries},
        {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': mid('クリスタルメモリ'),
         'functions': [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 1, 'max': 2}}]}]},
        {'rolls': {'type': 'minecraft:uniform', 'min': 1, 'max': 2}, 'entries': defense_parts},
        {'rolls': {'type': 'minecraft:uniform', 'min': 1, 'max': 2}, 'entries': salvage_parts},
    ]
    write_json(data_dir / 'loot_table' / 'ruins' / 'orbital_drop_pod.json', {'type': 'minecraft:chest', 'pools': pools})


# ハンドブックの「遺構」の章に足すページ（tools/guide.py が読む）
GUIDE_PAGE = (
    'drop_pod', '軌道落下ポッドと墜落衛星',
    '平原や砂漠、森林などの地表を探索していると、焦げた小さなクレーターの中に軌道落下ポッドや折れた太陽電池翼を持つ墜落衛星が見つかることがあります。\n'
    '中央に残された保管庫からは、旧文明のサンプルプログラムが書き込まれたプログラムカード（電力監視・ビーコン連動・停止警報・周囲迎撃など）が手に入ります。'
    'そのまま制御ターミナルや組立ステーションで使ったり、開いて書き換えたりして自動化の足がかりにできます。\n'
    'あわせてクリスタルメモリや、拠点防衛戦の砲台・罠の素材となる試作品断片も回収できます。',
    'Orbital Drop Pods & Crashed Satellites',
    'While exploring dry Overworld biomes such as plains, deserts and forests, you may come across small scorched craters holding an '
    'orbital drop pod or a crashed satellite with broken solar wings.\n'
    'Its central cache contains a pre-written Program Card from the old civilization (such as power watch, beacon relay, stall alarm, '
    'or perimeter guard) that you can run directly in a Factory Controller or Assembly Station—or open and adapt to your own base.\n'
    'You will also salvage Crystal Memory records and prototype defense materials useful for base defense turrets and traps.',
)
