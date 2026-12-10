"""0.27.0: 施設転写機（段階2〜5）。古い版で作られたチャンクのために生まれなかった遺構を、今の版の配置で本来の場所に一度だけ生む。

ID・レシピ（精密組立台）・説明・知らせの文言・ハンドブックのページ。Java は item/FacilityImprinterItem・ruin/RuinSeeding。
段階と生める遺構は RuinSeeding.TIERS と同じ（この段階以下の遺構を生める）。
"""

# 段階 → (ID, 英語名, 生める遺構の日本語名)
TIERS = {
    2: ('研究棟',),
    3: ('封鎖培養施設', '地下アンドロイド研究所'),
    4: ('最終実験施設', '機体格納庫'),
    5: ('沈んだ炉心区画',),
}

IDS = {f'施設転写機（段階{t}）': (f'facility_imprinter_{t}', f'Facility Imprinter (Stage {t})', 'tool') for t in TIERS}


def recipes(R, shaped):
    # どれも精密組立台。その遺構の番人に挑む直前にそろう素材（その前の遺構の記録・回収品と、その段階の部品）。図は assembly_shapes。
    # 段階2: 地表観測拠点の観測ログ（座標の記録）を、超伝導コイルの投影器と基礎回路で読み、鋼板の杭で地面へ打ち込む
    R('施設転写機（段階2）', 2, '精密組立台', {'データカード（観測ログ）': 1, '超伝導コイル': 2, '基礎回路': 1, '鋼板': 2},
      t=10, fe=100, cat='tool', note='研究棟が生まれなかった本来の場所に、一度だけ研究棟を生む')
    # 段階3: 研究棟の量子データ片と量子演算モジュール（封鎖培養施設・地下アンドロイド研究所の配置を解く）
    R('施設転写機（段階3）', 3, '精密組立台', {'データカード（量子データ片）': 1, '量子演算モジュール': 1, '超伝導コイル': 2, '鋼板': 2},
      t=12, fe=100, cat='tool', note='封鎖培養施設か地下アンドロイド研究所（とそれより前の遺構）を、本来の場所に一度だけ生む')
    # 段階4: 封鎖培養施設の培養データと、地下アンドロイド研究所の精密アクチュエーター（最終実験施設・機体格納庫）
    R('施設転写機（段階4）', 4, '精密組立台', {'データカード（培養データ）': 1, '精密アクチュエーター': 2, '光格子基板': 2,
                                            '量子演算モジュール': 1, '鋼板': 2},
      t=14, fe=100, cat='tool', note='最終実験施設か機体格納庫（とそれより前の遺構）を、本来の場所に一度だけ生む')
    # 段階5: 炉心の H凝縮体とエキゾチック物質（沈んだ炉心区画）
    R('施設転写機（段階5）', 5, '精密組立台', {'H凝縮体': 2, 'エキゾチック物質': 2, '量子演算モジュール': 1, '光格子基板': 1, '鋼板': 2},
      t=16, fe=100, cat='tool', note='沈んだ炉心区画（とそれより前の遺構）を、本来の場所に一度だけ生む')


# 精密組立台の図（材料の並びの番号 A, B, ...）。上に座標の記録、まん中に投影器、下へ地面に打ち込む鋼板の杭
DIAGRAMS = {
    'facility_imprinter_2': 'A/BCB/D/D',
    'facility_imprinter_3': 'A/CBC/D/D',
    'facility_imprinter_4': 'CAC/BDB/E/E',
    'facility_imprinter_5': 'ADA/BCB/E/E',
}


def _covers(t):
    names = [n for tier, ns in TIERS.items() if tier <= t for n in ns]
    return '・'.join(names)


_EN_RUINS = {'研究棟': 'Research Building', '封鎖培養施設': 'Culture Facility', '地下アンドロイド研究所': 'Underground Android Laboratory',
             '最終実験施設': 'Final Lab', '機体格納庫': 'Android Hangar', '沈んだ炉心区画': 'Sunken Reactor Sector'}


def _covers_en(t):
    return ', '.join(_EN_RUINS[n] for tier, ns in TIERS.items() if tier <= t for n in ns)


DESC = {
    f'施設転写機（段階{t}）': (
        f'古い版で作られたチャンクのために生まれなかった遺構を、今の版なら生まれていたはずの本来の場所に一度だけ生む。生める遺構: {_covers(t)}。'
        '何もない所で使うと、選んだ遺構が生まれなかった近くの場所を探して座標を知らせ、持っている間はそこに光の柱が立つ。スニークして使うと遺構を切り替える。'
        '光の柱から4ブロック以内のブロックに使うと、上書きする範囲を警告する。30秒以内にスニークしながらもう一度使うと、範囲の地形・建造物・収納を上書きして遺構を生む（元に戻せない）。'
        '同じ場所では一度だけ。',
        f'Creates a facility that never generated because its chunks were made by an older version, once, at the spot where the current '
        f'version would have placed it. Can imprint: {_covers_en(t)}. Use it in the air to find the nearest spot where the selected facility '
        'is missing; it shows the coordinates and a light pillar there while held. Sneak-use in the air to choose the facility. Use it on a '
        'block within 4 blocks of the pillar to see the area it would overwrite, then sneak-use it again within 30 seconds to overwrite the '
        'terrain, builds and inventories there and create the facility (this cannot be undone). Each spot works only once.')
    for t in TIERS
}

SUMMARY = {f'施設転写機（段階{t}）': ('生まれなかった遺構を、本来の場所に一度だけ生む。', 'Creates a missing facility once where it belonged.')
           for t in TIERS}

UI = {
    'item.singulo.facility_imprinter.target': ('転写する遺構: %s', 'Facility to imprint: %s'),
    'item.singulo.facility_imprinter.covers': ('生める遺構: %s', 'Can imprint: %s'),
    'item.singulo.facility_imprinter.marker': ('目印: X %s, Z %s', 'Marker: X %s, Z %s'),
    'item.singulo.facility_imprinter.searching': ('%s が生まれなかった場所を探しています…', 'Searching for a missing %s...'),
    'item.singulo.facility_imprinter.not_found': ('%s が生まれなかった場所は、まわり %s ブロックにありません。',
                                                  'No missing %s within %s blocks.'),
    'item.singulo.facility_imprinter.found': ('%s の本来の場所: X %s, Z %s（%s ブロック先）。光の柱から %s ブロック以内のブロックに使ってください。',
                                              'Missing %s at X %s, Z %s (%s blocks away). Use this on a block within %s blocks of the light pillar.'),
    'item.singulo.facility_imprinter.warning': (
        '警告：%s を生むと、(%s, %s, %s) ～ (%s, %s, %s) の地形・ブロック・建造物・収納が上書きされます。先にワールドをバックアップし、'
        '貴重品を移動してください。元に戻せません。続けるには30秒以内に同じ所へスニークしながらもう一度使ってください。',
        'Warning: imprinting %s overwrites terrain, blocks, builds and inventories from (%s, %s, %s) to (%s, %s, %s). Back up the world '
        'and move valuables first. This cannot be undone. Sneak-use this item on the same spot again within 30 seconds to continue.'),
    'item.singulo.facility_imprinter.permission': ('施設の転写は、シングルプレイのワールド所有者かサーバー管理者だけが行えます。',
                                                   'Only the single-player world owner or a server operator can imprint a facility.'),
    'item.singulo.facility_imprinter.disabled': ('マルチプレイでは施設の転写が無効になっています。', 'Facility imprinting is disabled in multiplayer.'),
    'item.singulo.facility_imprinter.not_loaded': ('範囲のチャンクがすべて読み込まれていません。光の柱のそばで少し待ってから使ってください。',
                                                   'Some chunks of the area are not loaded. Wait near the light pillar and try again.'),
    'item.singulo.facility_imprinter.protected': ('範囲にスポーン保護かシールドで守られた所があります。',
                                                  'The area includes spawn-protected or shielded places.'),
    'item.singulo.facility_imprinter.occupied': ('範囲にほかのプレイヤーがいます。範囲の外に出てから、もう一度使ってください。',
                                                 'Another player is within the area. Ask them to leave before continuing.'),
    'item.singulo.facility_imprinter.failed': ('施設を生めませんでした。現地を確かめ、必要ならワールドのバックアップから戻してください。',
                                               'The facility could not be imprinted. Check the site and restore the world backup if necessary.'),
    'item.singulo.facility_imprinter.complete': ('%s が本来の場所に生まれました。この場所ではもう使えません。',
                                                 '%s now stands where it belonged. This spot cannot be used again.'),
}

# ハンドブックの「遺構」の章に足すページ
GUIDE_PAGE = (
    'facility_imprinter', '生まれなかった遺構（施設転写機）',
    '遺構は、まだ作られていないチャンクにだけ生まれます。古い版で歩き回ったあとに mod を更新すると、新しい遺構は、'
    '本来あるはずの場所がもう作られていて生まれず、遠くの新しい土地まで行かないと見つかりません。\n'
    '施設転写機は、そうした場所に遺構を一度だけ生みます。精密組立台で、段階ごとに作ります。段階が上がるほど多くの遺構を生め、生める遺構は説明に出ます。材料は、その遺構の番人に挑む直前にそろう物です。\n'
    '使い方: 何もない所でスニークして使い、生む遺構を選びます。何もない所で使うと、近く（1024ブロック）で生まれなかった場所を探し、座標を知らせます。'
    '持っている間は、その場所に光の柱が立ちます。柱から4ブロック以内のブロックに使うと、上書きする範囲が赤字で出ます。30秒以内にスニークしながらもう一度使うと、'
    '範囲の地形・建造物・収納を上書きして遺構を生みます。元に戻せないので、先にワールドをバックアップしてください。\n'
    '範囲のチャンクがすべて読み込まれていて、ほかのプレイヤーがいず、スポーン保護・シールドで守られた所がないときだけ使えます。使える人は施設再構築装置と同じです'
    '（サーバー設定 facilityReconstruction.multiplayerAccess）。同じ場所では一度だけです。地中に後から置くので、洞窟が遺構の壁を貫いていることがあります。',
    'Missing facilities (Facility Imprinter)',
    'Facilities only generate in chunks that have not been made yet. If you explored with an older version and then updated the mod, a newer '
    'facility may be missing where it belonged, because that land already existed, and you would have to travel '
    'to fresh land to find one.\n'
    'A Facility Imprinter creates such a facility once, at the spot where it belonged. Make it on a Precision Assembler for each stage; '
    'a higher stage covers more facilities, and its tooltip lists them. It uses what you have just before you face the guardian of that facility.\n'
    'How to use: sneak-use it in the air to choose the facility. Use it in the air to search for a nearby spot (within 1024 blocks) where it '
    'is missing; it shows the coordinates, and a light pillar stands there while you hold it. Use it on a block within 4 blocks of the pillar '
    'to see the area it would overwrite in red, then sneak-use it again within 30 seconds to overwrite the terrain, builds and inventories there '
    'and create the facility. This cannot be undone, so back up the world first.\n'
    'It works only when every chunk of the area is loaded, no other player is inside and nothing there is spawn-protected or shielded. The same '
    'players as for the Facility Reconstructor may use it (server setting facilityReconstruction.multiplayerAccess). Each spot works once. '
    'Because the facility is placed into existing ground, caves may cut through its walls.',
)
