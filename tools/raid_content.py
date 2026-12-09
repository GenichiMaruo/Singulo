# -*- coding: utf-8 -*-
"""0.25.0: 拠点防衛戦（誘引ビーコン）。

仕様の決まりは docs/0.25.0/base-defense.md。Java は raid.LureBeaconBlockEntity（ビーコンと波の進み）、raid.RaidWaves（数値）、
raid.RaidAssaultGoal（部隊の動き）、raid.DropPod（降下ポッドの見た目）、raid.LureBeaconMenu と client.LureBeaconScreen（画面）。
起動には誘引触媒（段階2〜5の4種。ひし形の結晶）を使う。触媒の段階が部隊の強さになる。
"""

THREAT_DEFENSE_PERCENT = {2: 5, 3: 6, 4: 7, 5: 9}

IDS = {
    '誘引ビーコン': ('lure_beacon', 'Lure Beacon', 'machine'),
    # 架橋係が置く足場（アイテムなし。gen_data.ITEMLESS_BLOCKS）
    'ホログラムの足場': ('raid_hologram', 'Hologram Scaffold', 'part_glass'),
    '誘引触媒（段階2）': ('lure_catalyst_2', 'Lure Catalyst (Stage 2)', 'item'),
    '誘引触媒（段階3）': ('lure_catalyst_3', 'Lure Catalyst (Stage 3)', 'item'),
    '誘引触媒（段階4）': ('lure_catalyst_4', 'Lure Catalyst (Stage 4)', 'item'),
    '誘引触媒（段階5）': ('lure_catalyst_5', 'Lure Catalyst (Stage 5)', 'item'),
    # 高脅威の誘引触媒: 部隊が強くなる代わりに、遺構の素材と守りの素材の報酬が増える（戦術複合材の使い道。戦術複合材は増えない）
    **{f'高脅威の誘引触媒（段階{n}）': (f'high_threat_lure_catalyst_{n}', f'High-Threat Lure Catalyst (Stage {n})', 'item')
       for n in range(2, 6)},
    # 守りの設備と、その素材（防衛戦でだけ手に入る。指揮官を倒すと1つ選べる）
    '粒子ビーム砲台': ('beam_turret', 'Particle Beam Turret', 'machine'),
    '待ち伏せジャマー塔': ('jammer_tower', 'Ambush Jammer Tower', 'machine'),
    # 0.26.0: 空の敵だけを撃つ塔（粒子ビーム砲台と役目を分ける）
    '対空レーザー塔': ('anti_air_laser_tower', 'Anti-Air Laser Tower', 'machine'),
    '自己修復の装甲壁': ('regenerating_armor_wall', 'Self-Repairing Armor Wall', 'machine'),
    '重力井戸の罠': ('gravity_well_trap', 'Gravity Well Trap', 'machine'),
    '粒子収束レンズ': ('particle_focus_lens', 'Particle Focus Lens', 'item'),
    '重力井戸の核': ('gravity_well_core', 'Gravity Well Core', 'item'),
    '再生装甲材': ('regenerative_plating', 'Regenerative Plating', 'item'),
    '妨害信号核': ('jamming_signal_core', 'Jamming Signal Core', 'item'),
    # 防衛戦の主な報酬。アンドロイドの Mk2 以上の装甲板・出力増幅器と、特化モジュールの材料
    '戦術複合材': ('tactical_composite', 'Tactical Composite', 'item'),
}

# 装置の見た目（向き・灯）を借りるが、装置ではない（boosted の状態を持たない）ブロック
UNBOOSTED_BLOCKS = {'regenerating_armor_wall', 'gravity_well_trap'}

# 守りの設備の素材（Java の LureBeaconBlockEntity.CHOICE_ITEMS と同じ並び）
DEFENSE_MATERIALS = ['粒子収束レンズ', '重力井戸の核', '再生装甲材', '妨害信号核']

# 誘引触媒の段階 → (ひし形の中心に封じる遺構の物, 左右の部品)。遺構の信号を、ガラスの殻に閉じ込める
CATALYSTS = {
    2: ('データカード（観測ログ）', 'レッドストーン'),
    3: ('データカード（量子データ片）', '超伝導コイル'),
    4: ('データカード（培養データ）', 'クリスタルメモリ'),
    5: ('エキゾチック物質', '融合回路'),
}
# ひし形の結晶の色（段階ごと）。tools/raid_art.py と画面の差し色に使う
CATALYST_COLORS = {2: (255, 154, 80), 3: (110, 205, 238), 4: (130, 232, 150), 5: (255, 110, 170)}


def recipes(R, shaped):
    # ガラスの灯の下に、遺構の信号を出す超伝導コイル。台は鋼板の枠と、波を数える基礎回路
    R('誘引ビーコン', 2, '作業台', {'ガラス': 3, '超伝導コイル': 1, 'レッドストーン': 2, '鋼板': 2, '基礎回路': 1}, cat='machine',
      note='画面の枠に誘引触媒を入れて起動し、防衛戦を始める')
    shaped['誘引ビーコン'] = (('GGG', 'RAR', 'SBS'), {'G': 'ガラス', 'A': '超伝導コイル', 'R': 'レッドストーン', 'S': '鋼板', 'B': '基礎回路'})
    # 誘引触媒: ひし形に並べたガラスの殻のまん中へ、遺構のデータを封じる。左右の部品で信号を強める
    for stage, (core, side) in CATALYSTS.items():
        name = f'誘引触媒（段階{stage}）'
        R(name, stage, '作業台', {'ガラス': 2, core: 1, side: 2}, out=2, cat='material',
          note=f'誘引ビーコンの起動に1つ使う（段階{stage}の部隊）')
        shaped[name] = ((' G ', 'SCS', ' G '), {'G': 'ガラス', 'C': core, 'S': side})
    # 高脅威の誘引触媒: 精密組立台で、まん中の誘引触媒を戦術複合材の十字（8個）で囲み、斜めに4つの守りの素材を置く
    for stage in CATALYSTS:
        R(f'高脅威の誘引触媒（段階{stage}）', stage, '精密組立台',
          {f'誘引触媒（段階{stage}）': 1, '戦術複合材': 8, '粒子収束レンズ': 1, '重力井戸の核': 1, '再生装甲材': 1, '妨害信号核': 1},
          t=10, fe=100, cat='material', note=f'誘引ビーコンの起動に1つ使う（段階{stage}の高脅威の部隊）')
    # 守りの設備: 防衛戦の素材が要。砲台と塔は上に素材（レンズ・信号核）、胴に超伝導コイル、台に基礎回路
    R('粒子ビーム砲台', 2, '作業台', {'粒子収束レンズ': 1, '鋼板': 4, '超伝導コイル': 1, '基礎回路': 1}, cat='machine',
      note='電力で、近づいた敵を撃つ')
    shaped['粒子ビーム砲台'] = ((' L ', 'SCS', 'SBS'), {'L': '粒子収束レンズ', 'S': '鋼板', 'C': '超伝導コイル', 'B': '基礎回路'})
    R('待ち伏せジャマー塔', 2, '作業台', {'妨害信号核': 1, '鋼板': 3, 'レッドストーン': 2, '基礎回路': 1}, cat='machine',
      note='電力で、まわりの遺構のアンドロイドとドローンを時々止める')
    shaped['待ち伏せジャマー塔'] = ((' J ', 'RSR', 'SBS'), {'J': '妨害信号核', 'S': '鋼板', 'R': 'レッドストーン', 'B': '基礎回路'})
    # 対空レーザー塔（0.26.0）: 空を向く粒子収束レンズ、その両脇でビームを曲げる収束磁石、
    # 速い的を追う量子演算モジュールの射撃管制を鋼板の台に収める
    R('対空レーザー塔', 3, '作業台', {'粒子収束レンズ': 1, '収束磁石': 2, '鋼板': 3, '量子演算モジュール': 1}, cat='machine',
      note='電力で、空の敵（ドローン・飛ぶモブ）だけを撃つ')
    shaped['対空レーザー塔'] = ((' L ', 'MSM', 'SBS'), {'L': '粒子収束レンズ', 'M': '収束磁石', 'S': '鋼板', 'B': '量子演算モジュール'})
    # 装甲壁: 鋼板の壁のまん中に再生装甲材を埋める（8枚）
    R('自己修復の装甲壁', 2, '作業台', {'再生装甲材': 1, '鋼板': 8}, out=8, cat='machine', note='崩されても、少したつとその場で直る')
    shaped['自己修復の装甲壁'] = (('SSS', 'SPS', 'SSS'), {'S': '鋼板', 'P': '再生装甲材'})
    # 罠: 黒曜石の踏み板のまん中に重力井戸の核（2つ）
    R('重力井戸の罠', 2, '作業台', {'重力井戸の核': 1, '黒曜石': 2, '鋼板': 3}, out=2, cat='machine', note='踏んだ敵を引き寄せて足を止める')
    shaped['重力井戸の罠'] = (('OGO', 'SSS'), {'O': '黒曜石', 'G': '重力井戸の核', 'S': '鋼板'})


DESC = {
    '誘引ビーコン': ('遺構の信号をまねて、遺構の部隊を拠点へ呼ぶ。画面の枠に誘引触媒を入れて起動すると防衛戦が始まり、'
                '一定の時間ごとに攻撃の波が来る。部隊は離れた所へ降下ポッドで群れで降りてきて、ビーコンを目指して押し寄せる。'
                '波ごとに数が増え、触媒の段階で強さが決まる。部隊はビーコンを叩き、耐久が尽きると負け。中心から水平2.4ブロック以内に入った敵は、コアが壁で囲われていても削れる。'
                '波を1つ守り切るたびに、報酬が画面の報酬の枠へ出てくる。撤収はいつでも画面からできる。'
                'プレイヤーが倒れても、離れても続く。防衛戦の間は壊せない。範囲の機械も巻き込むので、専用の防衛拠点に置くのがおすすめ。',
                'Mimics a ruin signal to call a ruin strike force to your base. Put a Lure Catalyst in its slot and press Start: '
                'attack waves then arrive on a timer. The force lands in drop pods some distance away and swarms toward the beacon. '
                'Each wave is larger, and the catalyst stage sets the strength. The force strikes the beacon and you lose when it breaks. '
                'Enemies within 2.4 blocks horizontally of the center wear it down even if the core is walled in. '
                'Every wave you hold puts rewards into the reward slots on the screen. You can retreat from the screen at any time. '
                'The defense goes on even if you fall or leave. It cannot be removed during a defense. '
                'A dedicated outpost is recommended, since fights spill into nearby machines.'),
    '粒子ビーム砲台': ('電力で動く砲台。20ブロック以内で見えている一番近い敵を、1秒ごとに粒子ビームで撃つ（1発 4,000 FE）。'
                '護衛のアンドロイドと飼われた動物は撃たない。防衛戦の外でも、ほかの MOD の敵にも効く。',
                'A powered turret. Every second it fires a particle beam at the nearest visible enemy within 20 blocks (4,000 FE per shot). '
                'It never targets guard androids or tamed animals, and it works outside defenses and on other mods\' enemies too.'),
    '待ち伏せジャマー塔': ('電力で動く妨害塔。8秒ごとに、12ブロック以内の遺構のアンドロイドと警備ドローンを3秒止める（1回 30,000 FE。止める相手がいるときだけ）。'
                  '指揮官には効きにくく、破砕型は何度か受けると振り切る。',
                  'A powered jamming tower. Every 8 seconds it stops ruin androids and security drones within 12 blocks for 3 seconds '
                  '(30,000 FE per pulse, only when there is something to stop). Commanders resist it, and breakers shrug it off after a few hits.'),
    '対空レーザー塔': ('電力で動く対空の塔。32ブロック以内で見えている空の敵だけを、0.5秒ごとにレーザーで撃つ（1発 3,000 FE）。'
                '遺構の警備ドローン（防衛戦の運び手・狩り手）を先に、次にファントム・ガスト・ヴェックス・ブレイズなど飛ぶ敵や、'
                '足元が3ブロック以上空いている敵を狙う。地上の敵は撃たない。防衛戦の外でも、ほかの MOD の敵にも効く。',
                'A powered anti-air tower. Every half second it fires a laser at a visible airborne enemy within 32 blocks (3,000 FE per shot). '
                'It targets ruin security drones (strike-force carriers and hunters) first, then flyers such as phantoms, ghasts, vexes and blazes, '
                'and enemies with at least 3 blocks of air below them. It ignores enemies on the ground, '
                "and works outside defenses and on other mods' enemies too."),
    '自己修復の装甲壁': ('防衛戦の部隊が崩しても持ち去れず、15秒たつとその場で直る壁（中に何かいれば待つ）。崩れている間は通り抜けられる。'
                 'プレイヤーはふつうに壊して回収できる。',
                 'A wall the strike force can knock down but never carry off. It repairs itself in place after 15 seconds '
                 '(waiting while something is inside). It can be passed while down. Players can mine it normally.'),
    '重力井戸の罠': ('敵が上に乗ると、まわり5ブロックの敵を中心へ引き寄せ、3秒足を止める。そのあと10秒休む。電力は要らない。'
                '破砕型は何度か受けると振り切る。防衛戦の外でも働く。',
                'When an enemy steps on it, it pulls enemies within 5 blocks to the center and roots them for 3 seconds, '
                'then rests for 10 seconds. It needs no power. Breakers shrug it off after a few hits. It works outside defenses too.'),
    'ホログラムの足場': ('防衛戦の架橋係が、足場のない所に置く光の床。上を歩ける。壊しても何も落ちず、防衛戦が終わると消える。',
                 'A floor of light that strike-force bridgers place where there is no ground. It can be walked on, drops nothing '
                 'when broken, and vanishes when the defense ends.'),
    '粒子収束レンズ': ('防衛戦でだけ手に入る素材。粒子ビーム砲台と対空レーザー塔の要。',
                'A material found only in base defenses. The heart of a Particle Beam Turret and an Anti-Air Laser Tower.'),
    '重力井戸の核': ('防衛戦でだけ手に入る素材。重力井戸の罠の要。', 'A material found only in base defenses. The heart of a Gravity Well Trap.'),
    '再生装甲材': ('防衛戦でだけ手に入る素材。自己修復の装甲壁の要。', 'A material found only in base defenses. The core of Self-Repairing Armor Walls.'),
    '妨害信号核': ('防衛戦でだけ手に入る素材。待ち伏せジャマー塔の要。', 'A material found only in base defenses. The heart of an Ambush Jammer Tower.'),
    '戦術複合材': ('遺構の部隊の装甲から剥がした、炭素の織り目の板を重ねた複合材。防衛戦の波を守り切ると、報酬として出てくる。'
              'アンドロイドの装甲板（Mk2・Mk3）、出力増幅器（Mk2・Mk3）と、特化モジュールの材料になる。',
              'Layered carbon-weave plating stripped from strike-force armor. Holding a base-defense wave yields it as a reward. '
              'Used for android armor plates (Mk2, Mk3), output amplifiers (Mk2, Mk3) and specialty modules.'),
    **{f'高脅威の誘引触媒（段階{n}）': (
        f'戦術複合材と4つの守りの素材で信号を強めた誘引触媒。誘引ビーコンに入れて起動すると、段階{n}の高脅威の部隊が来る。'
        f'部隊の体力は25%、攻撃は15%上がる。報酬抽選1回につき遺構の素材を2回引き、{THREAT_DEFENSE_PERCENT[n]}%の確率で守りの素材が1個出る。起動のたびに1つ使う。',
        f'A Lure Catalyst boosted with Tactical Composite and the four defense materials. Load it into a Lure Beacon to call a '
        f'high-threat stage {n} strike force: +25% health and +15% attack. Each reward draw rolls twice for ruin materials '
        f'and has a {THREAT_DEFENSE_PERCENT[n]}% chance to grant one defense material. One is used per defense.') for n in range(2, 6)},
    **{f'誘引触媒（段階{n}）': (f'遺構の信号を封じたひし形の結晶。誘引ビーコンの枠に入れて起動すると、段階{n}の部隊が来る。起動のたびに1つ使う。',
                             f'A rhombic crystal holding a captured ruin signal. Load it into a Lure Beacon to call a stage {n} strike force. '
                             'One is used per defense.') for n in range(2, 6)},
}

SUMMARY = {
    '誘引ビーコン': ('遺構の部隊を呼んで、防衛戦をする。', 'Calls a ruin strike force for a base defense.'),
    'ホログラムの足場': ('架橋係が置く光の床。防衛戦が終わると消える。', 'A floor of light from bridgers that vanishes when the defense ends.'),
    '粒子ビーム砲台': ('電力で、近づいた敵を撃つ。', 'Shoots nearby enemies with power.'),
    '待ち伏せジャマー塔': ('電力で、まわりの遺構のアンドロイドとドローンを時々止める。', 'Periodically stops nearby ruin androids and drones.'),
    '対空レーザー塔': ('電力で、ドローンや飛ぶモブなど空の敵だけを撃つ。', 'Shoots only airborne enemies, such as drones and flyers, with power.'),
    '自己修復の装甲壁': ('崩されても、少したつとその場で直る。', 'Repairs itself in place after being knocked down.'),
    '重力井戸の罠': ('踏んだ敵を引き寄せて足を止める。', 'Pulls in and roots enemies that step on it.'),
    '粒子収束レンズ': ('粒子ビーム砲台と対空レーザー塔の素材。', 'Material for a Particle Beam Turret and an Anti-Air Laser Tower.'),
    '重力井戸の核': ('重力井戸の罠の素材。', 'Material for a Gravity Well Trap.'),
    '再生装甲材': ('自己修復の装甲壁の素材。', 'Material for Self-Repairing Armor Walls.'),
    '妨害信号核': ('待ち伏せジャマー塔の素材。', 'Material for an Ambush Jammer Tower.'),
    '戦術複合材': ('防衛戦の報酬。アンドロイドの Mk2 以上の装備とモジュールに使う。', 'A base-defense reward for Mk2+ android gear and modules.'),
    **{f'高脅威の誘引触媒（段階{n}）': (f'段階{n}の、強い部隊と多い報酬の防衛戦を始める。',
                                   f'Starts a tougher, richer stage {n} defense.') for n in range(2, 6)},
    **{f'誘引触媒（段階{n}）': (f'誘引ビーコンで段階{n}の防衛戦を始める。', f'Starts a stage {n} defense at a Lure Beacon.') for n in range(2, 6)},
}

UI = {
    'entity.singulo.drop_pod': ('降下ポッド', 'Drop Pod'),
    'gui.singulo.lure_beacon.start': ('防衛戦を始めた（段階%s）。%s秒後に第1波が来る', 'Defense started (stage %s). Wave 1 arrives in %s s'),
    'gui.singulo.lure_beacon.start_threat': ('高脅威の防衛戦を始めた（段階%s）。部隊は強く、報酬は多い。%s秒後に第1波が来る',
                                             'High-threat defense started (stage %s): a tougher force for richer rewards. Wave 1 arrives in %s s'),
    'gui.singulo.lure_beacon.problem.no_catalyst': ('誘引触媒を入れる', 'Insert a Lure Catalyst'),
    'gui.singulo.lure_beacon.problem.disabled': ('このサーバーでは防衛戦が無効', 'Base defense is disabled on this server'),
    'gui.singulo.lure_beacon.problem.peaceful': ('ピースフルでは防衛戦を始められない', 'A defense cannot start on Peaceful'),
    'gui.singulo.lure_beacon.wave': ('第%s波が来る: %s体・%s', 'Wave %s incoming: %s enemies from %s'),
    'gui.singulo.lure_beacon.next_commander': ('指揮官が来る', 'A commander is coming'),
    'gui.singulo.lure_beacon.paid': ('第%s波を守り切った。報酬%s回分をビーコンに出した', 'Wave %s held. %s reward draws added to the beacon'),
    'gui.singulo.lure_beacon.retreat': ('撤収した（第%s波まで守り切った）', 'Retreated after holding %s waves'),
    'gui.singulo.lure_beacon.lost': ('ビーコンが壊された（第%s波まで守り切った）', 'The beacon fell after holding %s waves'),
    'gui.singulo.lure_beacon.bar.first': ('防衛戦 — 第1波まで %s秒', 'Defense: wave 1 in %s s'),
    'gui.singulo.lure_beacon.bar.wave': ('防衛戦 第%s波 — 次の波まで%s秒・ビーコン %s%%', 'Defense wave %s: next in %s s, beacon %s%%'),
    'gui.singulo.lure_beacon.state.idle': ('待機', 'Idle'),
    'gui.singulo.lure_beacon.state.first': ('開始まで %s秒', 'Starts in %s s'),
    'gui.singulo.lure_beacon.state.wave': ('第%s波', 'Wave %s'),
    'gui.singulo.lure_beacon.stage': ('段階%s', 'Stage %s'),
    'gui.singulo.lure_beacon.button.start': ('起動', 'Start'),
    'gui.singulo.lure_beacon.button.retreat': ('撤収', 'Retreat'),
    'gui.singulo.lure_beacon.button.retreat_confirm': ('撤収する？', 'Confirm?'),
    'gui.singulo.lure_beacon.button.preview': ('範囲', 'Range'),
    'gui.singulo.lure_beacon.tip.catalyst': ('誘引触媒を入れる', 'Insert a Lure Catalyst'),
    'gui.singulo.lure_beacon.tip.catalyst_stage': ('触媒の段階で部隊の強さが決まる。起動で1つ使う', 'Its stage sets the strength. One is used per start'),
    'gui.singulo.lure_beacon.tip.wave': ('今の波。一定の時間ごとに次の波が来る（前の波の敵が残っていても来る）',
                                         'Current wave. The next one comes on a timer, even if enemies remain'),
    'gui.singulo.lure_beacon.tip.integrity': ('ビーコンの耐久 %s/%s。尽きると負け。波を守り切ると少し直る',
                                              'Beacon integrity %s/%s. You lose at zero. Each held wave repairs a little'),
    'gui.singulo.lure_beacon.tip.next_count': ('次の波の敵は最大%s体', 'Up to %s enemies in the next wave'),
    'gui.singulo.lure_beacon.tip.time': ('次の波まで', 'Time to the next wave'),
    'gui.singulo.lure_beacon.tip.start': ('誘引触媒を1つ使って防衛戦を始める', 'Use one Lure Catalyst to start a defense'),
    'gui.singulo.lure_beacon.tip.retreat': ('防衛戦を終える（2回押す）。報酬は波ごとにもう出ている', 'End the defense (press twice). Rewards are already paid per wave'),
    'gui.singulo.lure_beacon.tip.preview': ('範囲をホログラムで見せる。通常の降下帯は水色の円（%s）から橙の円（%s）まで。'
                                            '赤い円（半径%s）に入った敵は、壁で囲ってもコアを削る',
                                            'Show the ranges as a hologram. Pods normally land between the blue circle (%s) and the orange circle (%s). '
                                            'Enemies inside the red circle (radius %s) wear down the core even through walls'),
    'gui.singulo.lure_beacon.tip.rewards': ('報酬の枠。波を守り切るたびに入る。敵から取り返した物もここへ入る',
                                            'Reward slots. Filled each time a wave is held, and with items recovered from enemies'),
    'gui.singulo.lure_beacon.tip.waiting': ('枠がいっぱいで、あと%s個が空くのを待っている', '%s more items are waiting for free slots'),
    'gui.singulo.lure_beacon.button.zone': ('区画%s', 'Zone %s'),
    'gui.singulo.lure_beacon.button.clear_marks': ('印を消す', 'Clear marks'),
    'gui.singulo.lure_beacon.tip.zone': ('敵がブロックを壊せる区画の半径（%sブロック）。左クリックで広く、右クリックで狭く。起動の前に決める。範囲の表示で白い円',
                                         'Radius of the zone where enemies may break blocks (%s blocks). Left-click widens, right-click narrows. '
                                         'Set it before starting. Shown as the white circle'),
    'gui.singulo.lure_beacon.tip.zone_locked': ('防衛戦の間は変えられない', 'Cannot be changed during a defense'),
    'gui.singulo.lure_beacon.tip.clear_marks': ('建て直しの印（壊された物の元の場所と向き。%s個）を消す。元の物を置き直すと、その印は自然に消える',
                                                'Clear the rebuild marks (%s; where broken blocks stood and how they faced). '
                                                'A mark also disappears once the original block is put back'),
    'gui.singulo.lure_beacon.log': ('防衛記録', 'Defense log'),
    'gui.singulo.lure_beacon.log.empty': ('まだ防衛戦の記録がない', 'No defenses recorded yet'),
    'gui.singulo.lure_beacon.log.best': ('最高 第%s波（段階%s）', 'Best: wave %s (stage %s)'),
    'gui.singulo.lure_beacon.log.runs': ('%s回', '%s runs'),
    'gui.singulo.lure_beacon.log.no_kills': ('まだ撃破がない', 'No kills yet'),
    'gui.singulo.lure_beacon.log.dir.n': ('北', 'North'),
    'gui.singulo.lure_beacon.log.dir.ne': ('北東', 'Northeast'),
    'gui.singulo.lure_beacon.log.dir.e': ('東', 'East'),
    'gui.singulo.lure_beacon.log.dir.se': ('南東', 'Southeast'),
    'gui.singulo.lure_beacon.log.dir.s': ('南', 'South'),
    'gui.singulo.lure_beacon.log.dir.sw': ('南西', 'Southwest'),
    'gui.singulo.lure_beacon.log.dir.w': ('西', 'West'),
    'gui.singulo.lure_beacon.log.dir.nw': ('北西', 'Northwest'),
    'gui.singulo.lure_beacon.log.breaches': ('突破（壊されたブロック）: %s', 'Breaches (blocks broken): %s'),
    'gui.singulo.lure_beacon.log.reaches': ('到達（ビーコンへの攻撃）: %s', 'Reached (hits on the beacon): %s'),
    'gui.singulo.lure_beacon.log.peak': ('守りの設備の電力の最大: %s/秒', 'Peak defense power: %s/s'),
    'gui.singulo.lure_beacon.log.run': ('段階%s・第%s波まで', 'Stage %s, reached wave %s'),
    'gui.singulo.lure_beacon.log.threat': ('高脅威', 'High threat'),
    'gui.singulo.lure_beacon.log.end.0': ('ビーコンが壊された', 'The beacon fell'),
    'gui.singulo.lure_beacon.log.end.1': ('撤収した', 'Retreated'),
    'gui.singulo.lure_beacon.log.end.2': ('ビーコンが外された', 'The beacon was removed'),
    'gui.singulo.lure_beacon.log.kills': ('撃破 %s体', 'Kills: %s'),
    'gui.singulo.lure_beacon.log.dir_tip': ('方角ごとの突破（琥珀）と到達（赤）。濃いほど多い。まんなかがビーコン', 'Breaches (amber) and beacon hits (red) by direction; darker means more. The beacon is in the middle'),
    'gui.singulo.lure_beacon.log.chart_tip': ('いちばん新しい防衛戦の、波ごとの守りの設備の電力の最大（1秒あたり）', 'Peak defense power per second for each wave of the latest defense'),
    'gui.singulo.lure_beacon.tip.choices': ('指揮官の報酬: 防衛素材を1つ選ぶ（%s回分。1回%s個）', 'Commander reward: pick one defense material (%s left, %s each)'),
    'gui.singulo.lure_beacon.zone_machines': ('壊せる区画（半径%s）に、壊されうる機械と容器が%s個ある。壊された物は敵が持ち去り、倒すと取り返せる',
                                              '%2$s machines and containers sit inside the breakable zone (radius %1$s). '
                                              'Enemies carry off what they break; defeat them to get it back'),
    'gui.singulo.lure_beacon.reinforce': ('増援が来る: %s体・%s', 'Reinforcements incoming: %s from %s'),
    'gui.singulo.lure_beacon.calling': ('指揮官が増援を呼んでいる（%s）。倒すか怯ませれば止まる', 'The commander is calling reinforcements (%s). Defeat or stagger it to stop them'),
    'gui.singulo.lure_beacon.call_stopped': ('指揮官の合図を止めた', 'The commander\'s call was interrupted'),
    'gui.singulo.lure_beacon.draining': ('指揮官がシールドの電力を吸っている。外へ出て止めよう', 'The commander is draining the shield. Go out and stop it'),
    'gui.singulo.lure_beacon.shield_down': ('シールドの電力が尽きた。%s秒間守りが切れる', 'The shield ran dry and is down for %s s'),
    'gui.singulo.lure_beacon.commander_down': ('指揮官を倒した。ビーコンの画面で防衛素材を1つ選べる', 'Commander defeated. Pick a defense material on the beacon screen'),
    'gui.singulo.lure_beacon.recovered': ('持ち去られた物を取り返した', 'You took back the stolen items'),
    'gui.singulo.lure_beacon.medic_memory': ('指揮官の残骸から、支援型アンドロイドの設計メモリが見つかった（報酬の枠）',
                                             'A Medic Android design memory was found in the commander\'s wreck (reward slots)'),
    'gui.singulo.android.intercept.on': ('防衛戦: 迎撃に参加する', 'Base defense: joins the interception'),
    'gui.singulo.android.intercept.off': ('防衛戦: 今の作業を続ける', 'Base defense: keeps its current task'),
    'gui.singulo.android.intercept.hint': ('迎撃に参加する護衛は、ビーコンの範囲にいれば作業を中断して部隊を迎え撃ち、終われば戻る。続ける護衛は、打ってきた相手にだけ応じる',
                                           'Interceptors within the beacon range drop their task to fight the strike force and return afterward. '
                                           'Others only answer attackers'),
    'gui.singulo.lure_beacon.report.integrity': ('ビーコンの耐久 %s/%s', 'Beacon integrity %s/%s'),
    'gui.singulo.defense_device.crowded': ('防衛戦の過密: 同じ設備 %s/%s 台、消費電力 ×%s', 'Defense overcrowded: %s/%s of this device, power use ×%s'),
    'gui.singulo.lure_beacon.report.enemies': ('出ている敵 %s', 'Enemies out: %s'),
    'gui.singulo.lure_beacon.report.next': ('次の波まで %s秒', 'Next wave in %s s'),
    'gui.singulo.lure_beacon.dir_sep': ('・', ', '),
    'gui.singulo.lure_beacon.dir.0': ('南', 'south'),
    'gui.singulo.lure_beacon.dir.1': ('南西', 'southwest'),
    'gui.singulo.lure_beacon.dir.2': ('西', 'west'),
    'gui.singulo.lure_beacon.dir.3': ('北西', 'northwest'),
    'gui.singulo.lure_beacon.dir.4': ('北', 'north'),
    'gui.singulo.lure_beacon.dir.5': ('北東', 'northeast'),
    'gui.singulo.lure_beacon.dir.6': ('東', 'east'),
    'gui.singulo.lure_beacon.dir.7': ('南東', 'southeast'),
}

# 段階ごとの報酬表（1回引くと1つ出る）。その段階の遺構で手に入る素材（ボスの素材は入れない: ボスを倒さずに大量に集まると、
# ボスの報酬の値打ちが下がる）。戦術複合材と守りの素材は、それぞれ別の引きで、まれに出る（下の割合）
REWARDS = {
    2: [('基礎回路', 1, 2, 4), ('超伝導コイル', 1, 2, 3), ('劣化した制御ユニット', 1, 2, 3),
        ('観測ログ', 1, 1, 1), ('自己修理キット', 1, 1, 2), ('redstone', 2, 4, 3)],
    3: [('量子データ片', 1, 1, 1), ('劣化した冷却原子トラップ', 1, 1, 2), ('超伝導コイル', 1, 2, 3),
        ('劣化した制御ユニット', 1, 2, 3), ('自己修理キット', 1, 1, 2)],
    4: [('培養データ', 1, 1, 1), ('劣化した時間結晶の種', 1, 1, 3), ('劣化した冷却原子トラップ', 1, 2, 2),
        ('自己修理キット', 1, 1, 2)],
    5: [('劣化したアノマリー・サンプル', 1, 1, 2), ('劣化した時間結晶の種', 1, 2, 2), ('自己修理キット', 1, 1, 2)],
}
# 戦術複合材が1回引くごとに1個出る割合。装備は消耗しない（一度作れば済む）ので控えめにする: 1人で20波まで（95回引く）遊ぶと
# 段階2〜5で約3・6・7・11個。段階の装備（護衛 2N+4 体ぶん）がそろうのに、その段階を20波まで7回ほど遊ぶ量
COMPOSITE_CHANCE = {2: 0.03, 3: 0.06, 4: 0.075, 5: 0.12}
# 守りの設備の素材が1回引くごとに出る割合（別の引き。4つの素材のどれか1つ）。指揮官を倒したときの1つ選べる素材とは別。
# 防衛戦の間に割増なしで動かせる台数（RaidWaves.turretAllowance など）があるので、たくさんは要らない
DEFENSE_CHANCE = {2: 0.02, 3: 0.025, 4: 0.03, 5: 0.04}


def _entry(name, lo, hi, weight, mid):
    e = {'type': 'minecraft:item', 'name': f'minecraft:{name}' if name.isascii() else mid(name), 'weight': weight}
    if hi > 1:
        e['functions'] = [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': lo, 'max': hi}}]
    return e


def _rare(names, chance, mid):
    """names のどれか1つが chance の割合で出る引き（それぞれ重み1。空の重みで割合を合わせる）。"""
    empty = round(len(names) * (1 - chance) / chance)
    return {'rolls': 1, 'entries': [_entry(m, 1, 1, 1, mid) for m in names] + [{'type': 'minecraft:empty', 'weight': empty}]}


THREAT_MAIN_ROLLS = 2
# 高脅威の体力・攻撃（RaidWaves.THREAT_*）。星界はこの上に astro_content.STELLAR_* を掛ける
THREAT_HEALTH_PERCENT_TOTAL, THREAT_ATTACK_PERCENT_TOTAL = 125, 115
# 星界の防衛戦（0.26.0）の報酬表 raid/stellar: 段階5の遺構の素材を3回、戦術複合材・守りの素材・星屑をそれぞれの確率で
STELLAR_MAIN_ROLLS, STELLAR_COMPOSITE_PERCENT, STELLAR_DEFENSE_PERCENT, STELLAR_STARDUST_PERCENT = 3, 18, 18, 35


def _chance(names, percent, mid, lo=1, hi=1):
    return {'rolls': 1, 'conditions': [{'condition': 'minecraft:random_chance', 'chance': percent / 100}],
            'entries': [_entry(m, lo, hi, 1, mid) for m in names]}


def loot(write_json, data, mid):
    """報酬表 data/singulo/loot_table/raid/stage_N.json を書く（遺構の素材の引き、まれな戦術複合材の引き、まれな守りの素材の引き）。"""
    for stage, entries in REWARDS.items():
        main = {'rolls': 1, 'entries': [_entry(*e, mid) for e in entries]}
        write_json(data / 'loot_table' / 'raid' / f'stage_{stage}.json',
                   {'type': 'minecraft:chest', 'pools': [main, _rare(['戦術複合材'], COMPOSITE_CHANCE[stage], mid),
                                                         _rare(DEFENSE_MATERIALS, DEFENSE_CHANCE[stage], mid)]})
        threat_defense = {
            'rolls': 1,
            'conditions': [{'condition': 'minecraft:random_chance', 'chance': THREAT_DEFENSE_PERCENT[stage] / 100}],
            'entries': [_entry(m, 1, 1, 1, mid) for m in DEFENSE_MATERIALS],
        }
        write_json(data / 'loot_table' / 'raid' / f'threat_{stage}.json',
                   {'type': 'minecraft:chest', 'pools': [dict(main, rolls=THREAT_MAIN_ROLLS),
                                                         _rare(['戦術複合材'], COMPOSITE_CHANCE[stage], mid),
                                                         threat_defense]})
        if stage == 5:
            write_json(data / 'loot_table' / 'raid' / 'stellar.json',
                       {'type': 'minecraft:chest', 'pools': [dict(main, rolls=STELLAR_MAIN_ROLLS),
                                                             _chance(['戦術複合材'], STELLAR_COMPOSITE_PERCENT, mid),
                                                             _chance(DEFENSE_MATERIALS, STELLAR_DEFENSE_PERCENT, mid),
                                                             _chance(['星屑'], STELLAR_STARDUST_PERCENT, mid, 1, 3)]})


def tags(write_json, data):
    """データパックから防衛戦で保護するブロックを指定できる。"""
    write_json(data / 'tags' / 'block' / 'raid_unbreakable.json', {'values': []})


# 0.25.0 手引き書の章（工場の増設の章のあと）。(id, アイコン, 題, 題(英), ページ)
CHAPTER = ('base_defense', 'singulo:lure_beacon', '拠点防衛戦', 'Base Defense', [
    ('flow', '防衛戦の流れ',
     '誘引ビーコンの枠に誘引触媒を入れて起動すると、5秒後に最初の波が来て、そのあと1分ごとに次の波が来ます。'
     '部隊はビーコンから90〜110ブロック離れた所へ降下ポッドで降り、ビーコンへ押し寄せます。'
     '範囲表示のボタンで、降下する帯（水色と橙の幕）、壊せる区画（白い幕）、コアを削られる半径2.4ブロック（赤い円）が見えます。\n'
     '敵がビーコンを叩くと耐久が減り、尽きると負けです。中心から水平2.4ブロック以内に入った敵は、コアが壁で囲われていても削ります。'
     '波を1つ守り切るごとに報酬が報酬の枠へ出て、耐久が少し戻ります。報酬には戦術複合材も混ざり、アンドロイドの Mk2 以上の装甲板・出力増幅器と特化モジュールに使います。'
     '高脅威では部隊の体力が25%、攻撃が15%上がります。報酬抽選1回につき遺構の素材を2回引き、守りの素材が1個出る確率は段階2から順に5%・6%・7%・9%です。'
     '撤収はいつでも画面からできます。'
     '画面右のレールの「防衛記録」で、最高到達波、方角ごとの突破と到達、波ごとの守りの設備の電力の最大、撃破数、直近8回の防衛戦を確かめられます。',
     'How a defense goes',
     'Load a Lure Catalyst into a Lure Beacon and press Start. The first wave comes after 5 seconds, then a new one every minute. '
     'The strike force lands in drop pods 90–110 blocks away and pushes toward the beacon. '
     'The preview button shows the landing band (blue and orange curtains), the breakable zone (white curtain) and the 2.4-block core reach (red circle).\n'
     'Enemies that strike the beacon wear its integrity down; you lose when it runs out. Enemies within 2.4 blocks horizontally of the center wear it down even if the core is walled in. '
     'Each wave you hold puts rewards into the reward slots and restores some integrity. Rewards include Tactical Composite, used for Mk2+ android armor plates, output amplifiers and specialty modules. '
     'High-threat forces gain 25% health and 15% attack. Each reward draw rolls twice for ruin materials. At stages 2 through 5, the chance of one defense material is 5%, 6%, 7% and 9%, respectively. '
     'You can retreat from the screen at any time. '
     "The Defense Log tab on the screen's right rail shows the best wave reached, breaches and beacon hits by direction, each wave's peak defense power, kills, and the last 8 defenses."),
    ('zone', '壊せる区画と建て直し',
     '部隊は、ビーコンの壊せる区画（半径16〜48ブロック。画面のボタンで変えられる）の中でだけブロックを壊します。'
     '通常の部隊も破砕型も、起動者が採掘できる障害物を壊します。アンドロイド遮断ガラス、機械、容器も対象です。'
     '壊した物は壊した個体が持ち去り、倒すとその場で取り返せます（起動した人や同じチームの仲間が倒すと持ち物へ、ほかは報酬の枠へ）。中身のあるブロックは中身ごと戻ります。\n'
     '壊された場所には青い印が残り、元のブロックと向きがわかります。画面のボタンで印を消せます。'
     '作業指令台の注文中タブで「建て直し」を押すと、近くのアンドロイドが印の場所へ物を運び、元の向きで置き直します。報酬の枠に取り返した物（中身ごと）を先に使い、なければ資材の受け渡し場所から取ります。'
     '起動した人が壊せない場所（土地保護など）や、ティア4以上のシールドの中は壊されません。'
     'すべて設定（raidBlockBreaking・raidBreakOtherModContents）で変えられます。',
     'Breakable zone and rebuilding',
     'The strike force only breaks blocks inside the beacon\'s breakable zone (radius 16–48, set with the screen buttons). '
     'All troops can break obstacles the starter could mine, including android barrier glass, machines and containers. '
     'Whoever breaks a block carries it off, and you get it back by defeating them: into your inventory if you started the defense or share its team, otherwise into the reward slots. Blocks with contents come back with them.\n'
     'A blue mark shows each broken block and its facing so you can rebuild. The screen button clears the marks. '
     "Press Rebuild on a Work Console's running-orders tab and nearby androids carry the blocks back and place them in their original facing. They use items recovered into the reward slots first (with their contents), then items from the supply points. "
     'Blocks the starter could not break (claims and the like) and blocks under a tier 4+ shield stay safe. '
     'All of this can be changed in the config (raidBlockBreaking, raidBreakOtherModContents).'),
    ('enemies', '部隊の顔ぶれ',
     '・破砕型: 大きく足の速い斧のアンドロイド。槌を振りかぶってから壁を打ち破ります。妨害を何度か受けると、少しの間振り切ります。\n'
     '・ドローン: 運び手は2波目から。アンドロイドを1体ぶら下げて壊せる区画の縁まで運び、降ろしたあとは狩り手になります。'
     '狩り手は3波目から。ビーコンのそばのプレイヤーと護衛のアンドロイドを空から撃ち、相手がいなければビーコンを撃ちます。\n'
     '・指揮官: 5波ごとに最後の1体として現れます。ビーコンがシールドに覆われていれば、縁の外で立ち止まって塔の電力を吸い、尽きるとしばらく守りが切れます。'
     'シールドがなければ、ときどき立ち止まって側面へ増援を呼びます。合図の間に大きなダメージを与えれば止められます。'
     '指揮官を倒すと、守りの設備の素材を1つ選んで受け取れます。\n'
     '・架橋係: 1波目から。谷・堀・崖のように足場のない所や、高い所にあるビーコンへは、光の足場を置いて渡ったり登ったりします。'
     '足場は防衛戦が終わると消えます。\n'
     '・隠し型: 段階4は10波目、段階5は6波目から、射撃・刀・放電・換装の型が少しずつ混ざります。',
     'The strike force',
     '- Breakers: large, fast axe androids that wind up before smashing through walls. After a few disruptions they shrug them off for a while.\n'
     '- Drones: carriers come from wave 2, each hauling one android to the edge of the breakable zone, then turn hunter. '
     'Hunters come from wave 3 and shoot players and guard androids near the beacon from the air, or the beacon itself if no one is there.\n'
     '- Commanders: arrive last every fifth wave. If a shield covers the beacon, they stop outside its edge and drain the tower; once it is empty, the shield drops for a while. '
     'Without a shield, they sometimes stop to call reinforcements to a flank. Deal heavy damage during the call to stop it. '
     'Defeat a commander to pick one defense material.\n'
     '- Bridgers: from wave 1. Where there is no ground, such as a ravine, moat or cliff, or when the beacon sits up high, '
     'they place hologram scaffolds to cross or climb. The scaffolds vanish when the defense ends.\n'
     '- Hidden models: gunner, katana, spark and shift androids start to mix in from wave 10 at stage 4 and wave 6 at stage 5.'),
    ('devices', '守りの設備',
     '防衛戦でだけ手に入る4つの素材から作ります。素材は波の報酬にまれに混ざるほか、指揮官を倒すと1つ選べます。どれも防衛戦の外でも働きます。\n'
     '・粒子ビーム砲台: 電力で、見えている一番近い敵を撃つ。\n'
     '・待ち伏せジャマー塔: 電力で、まわりの遺構のアンドロイドとドローンを止める。\n'
     '・対空レーザー塔: 電力で、空の敵だけを撃つ。運び手と狩り手のドローンを先に狙う。\n'
     '・自己修復の装甲壁: 部隊に崩されても持ち去られず、しばらくして直る。\n'
     '・重力井戸の罠: 乗った敵のまわりを引き寄せて足を止める。電力は要らない。\n'
     '防衛戦の間は、ビーコンから134ブロック以内で電力の入った砲台・ジャマー塔・対空レーザー塔を数えます。段階ごとの数（砲台: 段階2〜5で2・3・4・6台、ジャマー塔: 1・1・1・2台、対空レーザー塔: 1・1・2・2台）を超えると、'
     'その範囲の同じ設備はすべて、1台超えるごとに消費電力が1.2倍になります。主力は護衛のアンドロイドで、設備はその助けです。\n'
     '工場モニターで、ビーコンの波・耐久・次の波までの時間と、設備の電力を確かめられます。',
     'Defense devices',
     'Built from four materials found only in base defenses. They rarely show up in wave rewards, and defeating a commander lets you pick one. All of them work outside defenses too.\n'
     '- Particle Beam Turret: uses power to shoot the nearest visible enemy.\n'
     '- Ambush Jammer Tower: uses power to stop nearby ruin androids and drones.\n'
     '- Anti-Air Laser Tower: uses power to shoot only airborne enemies, carrier and hunter drones first.\n'
     '- Self-Repairing Armor Wall: knocked down but never carried off, and repairs itself.\n'
     '- Gravity Well Trap: pulls in enemies around whoever steps on it and roots them. Needs no power.\n'
     'During a defense, powered turrets, jammer towers and anti-air laser towers within 134 blocks of the beacon are counted. Above the stage\'s allowance '
     '(turrets: 2, 3, 4, 6 for stages 2–5; jammer towers: 1, 1, 1, 2; anti-air laser towers: 1, 1, 2, 2), every device of that kind in range uses 1.2 times the power for each one over. '
     'Guard androids are the main force; devices back them up.\n'
     'The Factory Monitor shows the beacon\'s wave, integrity and time to the next wave, and each device\'s power.'),
    ('guards', '護衛のアンドロイド',
     '護衛のアンドロイドは、ビーコンの参加範囲に入った部隊を迎え撃ちに出ます。'
     'アンドロイドの画面の照準のボタンで迎撃を切ると、自分や主人を襲った相手だけに応戦します。\n'
     'プログラムでは raid_wave()（今の波）、raid_core()（ビーコンの耐久 %）、raid_next()（次の波までの秒数）で、近くの防衛戦の様子を読めます。\n'
     '10波目以降で指揮官を倒すと、その防衛戦で1つ、支援型アンドロイド「メリス」の設計メモリが報酬の枠に入ります。メリスは戦うのが苦手な代わりに、'
     '背嚢から小型の修理ドローンを飛ばして同じ持ち主のアンドロイドを直し、戦っている仲間を鼓舞して力・耐性・速さを与え、危ない仲間や持ち主に障壁（衝撃吸収）を張ります。',
     'Guard androids',
     'Guard androids head out to meet strike forces that enter the beacon\'s range. '
     'Turn interception off with the crosshair button on the android screen and they only answer whoever attacks them or their owner.\n'
     'Programs can read a nearby defense with raid_wave() (current wave), raid_core() (beacon integrity in %) and raid_next() (seconds to the next wave).\n'
     'Defeating a commander at wave 10 or later puts one design memory for the Medic Android "Melisse" into the reward slots, once per defense. '
     'Melisse is a poor fighter, but sends tiny repair drones from her pack to mend androids with the same owner, rallies allies in '
     'combat with strength, resistance and speed, and raises barriers (absorption) on allies or owners in danger.'),
])
