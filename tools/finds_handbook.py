"""レシピ一覧に表れない入手先。アイテムの H 表示と詳細ツールチップで使う。"""

_RUIN_MATERIALS = (
    '研究棟・封鎖培養施設・最終実験施設の遺構保管庫を探しましょう。',
    'Search Ruin Caches in Research Buildings, Culture Facilities and Final Labs.',
)
_FABRICATOR = (
    '遺構の印刷台から出撃したアンドロイドを全て倒すと、50%の確率でその型のメモリが出ます。',
    'Defeat every android sent out by a Ruin Android Fabricator for a 50% chance of a memory for that model.',
)
_CONTROL_ROOM = (
    '最終実験施設や沈んだ炉心区画で、計器や操作卓の並ぶ部屋を探しましょう。',
    'Look in the control rooms of the Final Lab or Sunken Reactor Sector.',
)
_SPENT = (
    '触媒を使い切ると排出されます。精密組立台では失活触媒の専用枠を確認してください。',
    'Collect it when a catalyst runs out. Check the dedicated Spent slot on the Precision Assembler.',
)

HOWTO = {
    'overclock_chip': (
        '遺構の封印コンテナ（磁気錠）から出ることがあります。覚醒した番人との再戦でも入手できます。',
        'Look in Sealed Containers with Magnetic Locks in ruins, or win a rematch against an awakened guardian.',
    ),
    'gravity_boots': (
        '遺構の封印コンテナ（量子錠）から出ることがあります。',
        'Sometimes found in Sealed Containers with Quantum Locks in ruins.',
    ),
    'catalyst_stabilizer': (
        '遺構の封印コンテナ（時間錠）から出ることがあります。',
        'Sometimes found in Sealed Containers with Temporal Locks in ruins.',
    ),
    'dimensional_pocket': (
        '遺構の封印コンテナ（特異点錠）から出ることがあります。',
        'Sometimes found in Sealed Containers with Singularity Locks in ruins.',
    ),
    'sealed_record': (
        '遺構の未開封の封印コンテナ（特異点錠）に1つ入っています。',
        'An unopened Sealed Container with a Singularity Lock in a ruin holds one record.',
    ),
    'blueprint_ruin_panels': (
        '地表観測拠点や研究棟の遺構保管庫を探しましょう。',
        'Search Ruin Caches at Observation Posts and Research Buildings.',
    ),
    'blueprint_pristine_ruin': _RUIN_MATERIALS,
    'blueprint_ruin_glass': _RUIN_MATERIALS,
    'blueprint_lighting': (
        '地表観測拠点と封鎖培養施設の遺構保管庫、地下アンドロイド研究所の物資箱を探しましょう。',
        'Search Observation Post and Culture Facility caches or supply chests in the Underground Android Laboratory.',
    ),
    'blueprint_lab_building': (
        '地下アンドロイド研究所の物資箱や実験室の収納を探しましょう。',
        'Check supply chests and research rooms in the Underground Android Laboratory.',
    ),
    'blueprint_lab_furniture': (
        '地下アンドロイド研究所の事務室・個室・厨房の収納を探しましょう。',
        'Check the office, private rooms and kitchen in the Underground Android Laboratory.',
    ),
    'blueprint_rayleigh': (
        '地下アンドロイド研究所では屋外試験場の観測小屋が狙い目です。実験室にも入っていることがあります。',
        'In the Underground Android Laboratory, try the observation hut on the outdoor test ground first. Check research rooms too.',
    ),
    'precision_actuator': (
        '機体格納庫や地下アンドロイド研究所の遺構保管庫を探しましょう。研究所の実験室でも見つかります。',
        'Search Ruin Caches in the Android Hangar and Underground Android Laboratory. Check the laboratory research rooms too.',
    ),
    'crystal_memory': (
        '地表観測拠点などの遺構保管庫を探しましょう。アーカイブ端末で記録を解読できます。',
        'Search Ruin Caches at Observation Posts and other ruins. Decode the memory at an Archive Terminal.',
    ),
    'sentinel_core': (
        '最初の1個は研究棟の残響の番人から入手。増設分は段階3でBE凝縮触媒を使い、精密組立台で再構成できます。',
        'Defeat the Echo Sentinel in a Research Building for the first core. Reconstruct more in a Precision Assembler with a BE Condensate Catalyst at stage 3.',
    ),
    'degenerate_nucleus': (
        '最初の1個は封鎖培養施設の重力の澱から入手。増設分は段階4で時間結晶触媒を使い、精密組立台で再構成できます。',
        'Defeat the Gravity Remnant in a Culture Facility for the first nucleus. Reconstruct more in a Precision Assembler with a Time Crystal Catalyst at stage 4.',
    ),
    'android_memory_blade': _FABRICATOR,
    'android_memory_saber': _FABRICATOR,
    'android_memory_whip': _FABRICATOR,
    'raw_meteoric_iron': (
        '隕石クレーターの隕鉄塊か隕石の核を、鉄以上のツルハシで掘ります。',
        'Mine Meteoric Iron Chunks or the Meteorite Core in a crater with an iron pickaxe or better.',
    ),
    'stardust': (
        '隕石の溶融殻に育つ星屑の結晶を壊します。繰り返し採るなら殻は残しましょう。',
        'Break the Stardust Clusters on Meteorite Fusion Crust. Leave the crust in place for more to grow.',
    ),
    'void_dust': (
        'ジ・エンドで真下にブロックのない場所に虚空捕集器を置きます。電力不要で毎分1個集まります。',
        'Place a Void Collector in the End with a clear drop to the void. It gathers one per minute without power.',
    ),
    'annunciator_panel': _CONTROL_ROOM,
    'control_cabinet': _CONTROL_ROOM,
    'dial_panel': _CONTROL_ROOM,
    'mimic_panel': _CONTROL_ROOM,
    'operator_chair': _CONTROL_ROOM,
    'operator_desk': _CONTROL_ROOM,
    'coolant_cladding': (
        '沈んだ炉心区画で、壁や配管を覆う青緑色の板を探しましょう。',
        'Look for blue-green panels along walls and pipes in the Sunken Reactor Sector.',
    ),
    'spent_muon_catalyst': _SPENT,
    'spent_bose_condensate_catalyst': _SPENT,
    'spent_time_crystal_catalyst': _SPENT,
    'spent_singularity_core': _SPENT,
    'nutrient_bar': (
        'フードプリンターで作れます。必要なペーストはタンパク質2、炭水化物4です。',
        'Use a Food Printer with 2 Protein paste and 4 Carbohydrate paste.',
    ),
    'printed_steak': (
        'フードプリンターで作れます。必要なペーストはタンパク質8です。',
        'Use a Food Printer with 8 Protein paste.',
    ),
    'spiral_pasta': (
        'フードプリンターで作れます。必要なペーストはタンパク質2、炭水化物6です。',
        'Use a Food Printer with 2 Protein paste and 6 Carbohydrate paste.',
    ),
    'honeycomb_cake': (
        'フードプリンターで作れます。必要なペーストは炭水化物3、甘味4です。',
        'Use a Food Printer with 3 Carbohydrate paste and 4 Sweet paste.',
    ),
    'fruit_gel_cube': (
        'フードプリンターで作れます。必要なペーストは甘味4です。',
        'Use a Food Printer with 4 Sweet paste.',
    ),
}
