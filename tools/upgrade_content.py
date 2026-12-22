# -*- coding: utf-8 -*-
"""0.24.0: アンドロイドの改良（メモリ改良台・改良型とコラプサーのアンドロイドキット）。

改良は設計メモリのデータコンポーネント（singulo:android_upgrades）に記録する。Java は android.AndroidUpgrades（段数と項目・キットの決まり）、
android.AndroidUpgradeBenchBlockEntity（改良台）。精密組立台の配置は assembly_shapes.DIAGRAMS。
"""

IDS = {
    'アンドロイドメモリ改良台': ('android_upgrade_bench', 'Android Memory Upgrade Bench', 'machine'),
    '改良型アンドロイドキット': ('improved_android_kit', 'Improved Android Kit', 'item'),
    'コラプサー・アンドロイドキット': ('collapsar_android_kit', 'Collapsar Android Kit', 'item'),
}


def recipes(R, shaped):
    # 配置は精密組立台（assembly_shapes.DIAGRAMS）
    R('アンドロイドメモリ改良台', 4, '精密組立台', {'ニホニウム筐体': 1, '融合回路': 2, '量子演算モジュール': 1, '超伝導コイル': 2,
                                            '光格子基板': 2}, t=12, fe=20000, cat='machine',
      note='小型クリスタルメモリを1段ずつ改良する（体力・基礎攻撃力・走りの速さ・武器の改造。6段まで）')
    R('改良型アンドロイドキット', 4, '精密組立台', {'アンドロイドキット': 1, '精密アクチュエーター': 2, '光格子基板': 2, '量子もつれ素子': 1},
      t=8, fe=100, cat='part', note='改良が1〜3段のメモリで1体印刷するたびに1つ使う')
    R('コラプサー・アンドロイドキット', 5, '精密組立台', {'改良型アンドロイドキット': 1, 'コラプサー・インゴット': 2, 'コラプサー内張り': 1},
      t=10, fe=100, cat='part', note='改良が4〜6段のメモリで1体印刷するたびに1つ使う')


DESC = {
    'アンドロイドメモリ改良台': ('小型クリスタルメモリを1段ずつ改良する装置。メモリと材料を入れ、項目（体力・基礎攻撃力・走りの速さ・武器の改造）を選んで「改良」を押すと、電力を使って1段上げる。1〜3段目は融合回路2・精密アクチュエーター1・200,000 FE、4〜6段目は融合回路3・精密アクチュエーター1・コラプサー・インゴット1・1,000,000 FE。改良したメモリで印刷するには、段数に合うキットが要る。',
                         'Upgrades a Compact Crystal Memory one level at a time. Put in a memory and materials, choose an item (health, base attack, running speed or weapon) and press Upgrade to spend power on one level. Levels 1 to 3 take 2 Fusion Circuits, 1 Precision Actuator and 200,000 FE; levels 4 to 6 add a Collapsar Ingot, take 3 Fusion Circuits and 1,000,000 FE. Printing from an upgraded memory needs the kit for its level.'),
    '改良型アンドロイドキット': ('改良が1〜3段の小型クリスタルメモリで、アンドロイドを1体印刷するたびに1つ使う。精密アクチュエーターで手足を、光格子基板で改良した回路を組む。改良していないメモリには使えない。',
                         'Used up each time an android is printed from a Compact Crystal Memory upgraded to level 1 to 3. Precision actuators drive the limbs and lattice substrates carry the upgraded circuits. Not for memories without upgrades.'),
    'コラプサー・アンドロイドキット': ('改良が4〜6段の小型クリスタルメモリで、アンドロイドを1体印刷するたびに1つ使う。改良型アンドロイドキットを、コラプサー・インゴットの骨組みで組み直したもの。',
                            'Used up each time an android is printed from a Compact Crystal Memory upgraded to level 4 to 6. An Improved Android Kit rebuilt on a frame of collapsar ingots.'),
}

SUMMARY = {
    'アンドロイドメモリ改良台': ('アンドロイドのメモリを1段ずつ改良する。', 'Upgrades android memories one level at a time.'),
    '改良型アンドロイドキット': ('改良1〜3段のメモリで印刷するたびに1つ使う。', 'Used per print from a level 1 to 3 memory.'),
    'コラプサー・アンドロイドキット': ('改良4〜6段のメモリで印刷するたびに1つ使う。', 'Used per print from a level 4 to 6 memory.'),
}

UI = {
    'gui.singulo.android_upgrade_bench.item.0': ('体力', 'Health'),
    'gui.singulo.android_upgrade_bench.item.1': ('攻撃', 'Attack'),
    'gui.singulo.android_upgrade_bench.item.2': ('速さ', 'Speed'),
    'gui.singulo.android_upgrade_bench.item.3': ('武器', 'Weapon'),
    'gui.singulo.android_upgrade_bench.effect.0': ('最大体力 +20%%（1段ごと。3回まで）', 'Max health +20%% per level (up to 3)'),
    'gui.singulo.android_upgrade_bench.effect.1': ('与えるダメージ +15%%（1段ごと。3回まで）', 'Damage dealt +15%% per level (up to 3)'),
    'gui.singulo.android_upgrade_bench.effect.2': ('走りの速さ +10%%（1段ごと。3回まで）', 'Running speed +10%% per level (up to 3)'),
    'gui.singulo.android_upgrade_bench.effect.3': ('型ごとの武器の改造（%s回まで）', 'Weapon modification for this kind (up to %s)'),
    'gui.singulo.android_upgrade_bench.level': ('%s / %s 回', '%s / %s'),
    # 武器の改造で変わること（型ごと。1回ごと）
    'gui.singulo.android_upgrade_bench.weapon.blade': ('光柱: 相手のまわりに立てる柱 +1本', 'Light pillars: +1 pillar around the target'),
    'gui.singulo.android_upgrade_bench.weapon.whip': ('鞭の届く距離 +1.2ブロック', 'Whip reach +1.2 blocks'),
    'gui.singulo.android_upgrade_bench.weapon.saber': ('斬撃波 +1つ（扇に開く）', 'Sword waves: +1 wave, fanned out'),
    'gui.singulo.android_upgrade_bench.weapon.axe': ('叩きつけの衝撃波 +2ブロック・跳びかかりの輪 +0.6ブロック', 'Slam shockwave +2 blocks, leap ring +0.6 blocks'),
    'gui.singulo.android_upgrade_bench.weapon.bit': ('ふだん浮かべるビット +1つ', 'Bits deployed: +1'),
    'gui.singulo.android_upgrade_bench.weapon.gunner': ('カートリッジ1本の弾 +1発', 'Rounds per cartridge: +1'),
    'gui.singulo.android_upgrade_bench.weapon.katana': ('紅一閃の追い斬り +1回', 'Crimson flash: +1 follow-up cut'),
    'gui.singulo.android_upgrade_bench.weapon.spark': ('アークの連鎖 +1体', 'Arc chain: +1 target'),
    'gui.singulo.android_upgrade_bench.weapon.shift': ('1回目と3回目: 砲の弾 +1発。2回目: 道具を変える時間が短くなる', '1st and 3rd: +1 cannon shot. 2nd: faster tool changes'),
    'gui.singulo.android_upgrade_bench.weapon.scythe': ('引き寄せと皆既の届く半径 +1ブロック・黒い太陽が開いている時間 +0.5秒', 'Pull and totality radius +1 block, black sun lasts +0.5 s'),
    'gui.singulo.android_upgrade_bench.start': ('改良', 'Upgrade'),
    'gui.singulo.android_upgrade_bench.stop': ('やめる', 'Stop'),
    'gui.singulo.android_upgrade_bench.tier': ('改良 %s / %s 段', 'Upgraded %s / %s'),
    'gui.singulo.android_upgrade_bench.kit': ('印刷に使うキット: %s', 'Prints with: %s'),
    'gui.singulo.android_upgrade_bench.cost': ('%s 段目に使う物', 'Needed for level %s'),
    'gui.singulo.android_upgrade_bench.need': ('%s × %s（あと %s）', '%s × %s (%s short)'),
    'gui.singulo.android_upgrade_bench.have': ('%s × %s', '%s × %s'),
    'gui.singulo.android_upgrade_bench.fe': ('電力 %s FE', 'Power %s FE'),
    'gui.singulo.android_upgrade_bench.progress': ('改良中 %s%%', 'Upgrading %s%%'),
    'gui.singulo.android_upgrade_bench.problem.no_memory': ('小型クリスタルメモリを入れる', 'Put in a compact crystal memory'),
    'gui.singulo.android_upgrade_bench.problem.max_tier': ('これ以上改良できない（6段）', 'Fully upgraded (6 levels)'),
    'gui.singulo.android_upgrade_bench.problem.no_item': ('上げる項目を選ぶ', 'Choose what to upgrade'),
    'gui.singulo.android_upgrade_bench.problem.item_max': ('この項目はもう上げられない', 'This item is at its limit'),
    'gui.singulo.android_upgrade_bench.problem.no_material': ('材料が足りない', 'Not enough materials'),
    'gui.singulo.android_station.status.13': ('キットが合いません（%sが要ります）', 'Wrong kit (needs %s)'),
    'gui.singulo.portable_printer.wrong_kit': ('キットがメモリの改良に合わない', 'The kit does not match the memory upgrades'),
    'tooltip.singulo.android_upgrades': ('改良 %s 段（体力 %s・攻撃 %s・速さ %s・武器 %s）', 'Upgraded %s (health %s, attack %s, speed %s, weapon %s)'),
    'tooltip.singulo.android_upgrades.kit': ('印刷するたびに%sを1つ使う', 'Uses one %s per print'),
}

# ハンドブック（アンドロイドの章の最後、プログラムのページのあと）
GUIDE_PAGE = (
    'upgrade', 'メモリを改良する',
    'アンドロイドメモリ改良台に小型クリスタルメモリと材料を入れ、上げる項目を選んで「改良」を押すと、電力を使ってメモリを1段改良します。'
    '体力（+20%）・攻撃（+15%）・速さ（+10%）はそれぞれ3回まで、武器の改造は型ごとに2〜3回までで、合わせて6段まで上げられます。武器の行にカーソルを合わせると、その型で変わることが出ます。\n'
    '1〜3段目は融合回路2・精密アクチュエーター1と200,000 FE、4〜6段目は融合回路3・精密アクチュエーター1・コラプサー・インゴット1と1,000,000 FE を使います。融合回路は、深い遺構の番人が落とします。\n'
    '改良したメモリで印刷するには、段数に合うキットが要ります（1〜3段は改良型アンドロイドキット、4〜6段はコラプサー・アンドロイドキット）。今いるアンドロイドは、印刷し直すと新しい改良になります。'
    '改良したアンドロイドは籠手と肩当ての縁が光り、右肩の光の粒で段数が分かります。',
    'Upgrading memories',
    'Put a Compact Crystal Memory and materials in the Android Memory Upgrade Bench, choose an item and press Upgrade to raise the memory one level with power. '
    'Health (+20%), attack (+15%) and speed (+10%) go up to three times each, and the weapon modification two or three times depending on the kind, up to six levels in all. '
    'Hover over the weapon row to see what changes for that kind.\n'
    'Levels 1 to 3 take 2 Fusion Circuits, 1 Precision Actuator and 200,000 FE. Levels 4 to 6 take 3 Fusion Circuits, 1 Precision Actuator, 1 Collapsar Ingot and 1,000,000 FE. '
    'Fusion Circuits come from a guardian of a deep ruin.\n'
    'Printing from an upgraded memory needs the kit for its level: an Improved Android Kit for levels 1 to 3 and a Collapsar Android Kit for levels 4 to 6. '
    'Androids already out take on the new upgrades when they are printed again. '
    'Upgraded androids have glowing gauntlet and shoulder trims, and the lights on the right shoulder show the level.',
)

# ハンドブック（アンドロイドの章。ハンドブックは遺構とボスの名前を出さない）
JAM_PAGE = (
    'jam', '妨害で止まったとき',
    'いちばん奥の番人の中には、戦いのあいだ部屋を力場で閉ざし、連れてきた護衛を妨害で止めるものがいます。止まっている間は傷つかず、敵にも狙われません。'
    '番人を倒すか、番人が元に戻ると動き出します。ステーションの欄には「妨害で停止」と出ます。\n'
    '携帯ジャマーを使うと、近くの遺構のアンドロイドと警備ドローンをしばらく止められます（上位の遺構の敵ほど早く動き出す）。'
    '1回に40,000 FE を使い、満タンで3回使えます。スニークして電力を持つブロックを右クリックするか、電力ストレージの充電の枠で充電します。',
    'When androids are jammed',
    'Some of the deepest guardians seal their room with a force field during the fight and jam the escorts you bring. '
    'Jammed androids take no damage and are not targeted. They start again when the guardian is defeated or resets. '
    'The station shows them as jammed.\n'
    'A Portable Jammer stops nearby ruin androids and security drones for a while (enemies from higher-tier ruins recover sooner). '
    'Each use takes 40,000 FE, enough for three uses when full. Charge it by sneaking and right-clicking a block that holds power, '
    'or in the charging slot of an energy storage block.',
)
