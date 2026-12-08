"""0.26.0 Phase 4: 創世炉の銀河の「その後」（銀河ホロ投影台・天文観測所）。

ID・レシピ・説明・画面の文言・ハンドブックのページ。立体モデルと絵は astro_models.py。
"""

IDS = {
    # 創世炉が生んだ銀河を選んで、上に立体の像を映す飾り（卓上型・大型）
    '銀河ホロ投影台': ('galaxy_projector', 'Galaxy Holo Projector', 'machine'),
    '大型銀河ホロ投影台': ('grand_galaxy_projector', 'Grand Galaxy Holo Projector', 'machine'),
    # 晴れた夜に空と創世炉の銀河を観測して宇宙の記録を集めるマルチブロック
    '天文観測所': ('observatory', 'Astronomical Observatory', 'structure'),
    '天文観測所コア': ('observatory_core', 'Observatory Core', 'machine'),
    '観測所の床板': ('observatory_deck', 'Observatory Deck', 'part_block'),
    '干渉計の腕': ('interferometer_arm', 'Interferometer Arm', 'part_block'),
    '望遠鏡の架台': ('telescope_mount', 'Telescope Mount', 'part_block'),
    '望遠鏡の鏡筒': ('telescope_tube', 'Telescope Tube', 'part_block'),
    '望遠鏡の対物鏡': ('telescope_objective', 'Telescope Objective', 'part_block'),
    # 天文観測所で銀河の5つの形と重力波を記録すると使える、段階5のさらに強い防衛戦の触媒
    '星界の誘引触媒': ('stellar_lure_catalyst', 'Stellar Lure Catalyst', 'item'),
}

# 星界の防衛戦（raid/LureBeaconBlockEntity.java・RaidWaves.STELLAR_*、報酬表は raid_content.loot）
STELLAR_HEALTH_PERCENT, STELLAR_ATTACK_PERCENT = 30, 20

# 天文観測所の部品の数（ObservatoryLayout と同じ。床の25 + 手すりの11）
OBSERVATORY_PARTS = {'観測所の床板': 36, '干渉計の腕': 4, '望遠鏡の架台': 1, '望遠鏡の鏡筒': 2, '望遠鏡の対物鏡': 1}


def recipes(R, shaped):
    # 銀河ホロ投影台: 上に像を映すホロ投影機、まん中に像を結ぶ光格子基板、両脇に星屑、下に鋼板の台
    R('銀河ホロ投影台', 5, '作業台', {'ホロ投影機': 1, '光格子基板': 1, '星屑': 2, '鋼板': 3}, cat='machine',
      note='創世炉が生んだ銀河を選んで、上に小さな立体の像を映す')
    shaped['銀河ホロ投影台'] = ((' H ', 'SLS', 'PPP'), {'H': 'ホロ投影機', 'S': '星屑', 'L': '光格子基板', 'P': '鋼板'})
    # 大型: 卓上型2台を両脇に並べ、まん中に人工星核と創世炉の枠、上に光格子基板、下に鋼板の台
    R('大型銀河ホロ投影台', 5, '作業台', {'銀河ホロ投影台': 2, '人工星核': 1, '光格子基板': 2, '創世炉の枠': 1, '鋼板': 3},
      cat='machine', note='銀河の像を大きく（直径4ブロックほど）映す。遠くからも見える')
    shaped['大型銀河ホロ投影台'] = (('LAL', 'TFT', 'PPP'), {'L': '光格子基板', 'A': '人工星核', 'T': '銀河ホロ投影台',
                                                        'F': '創世炉の枠', 'P': '鋼板'})
    # 天文観測所コア: 上に表示の机のモニター、まん中に重力波検出器と両脇の量子演算モジュール、上の角に光格子基板、
    # 下に鋼板と基礎フレームの台
    R('天文観測所コア', 5, '作業台', {'机のモニター': 1, '重力波検出器': 1, '量子演算モジュール': 2, '光格子基板': 2, '鋼板': 2,
                                     '観測所の床板': 1}, cat='machine', note='天文観測所の中心。晴れた夜に空と創世炉の銀河を観測する')
    shaped['天文観測所コア'] = (('LDL', 'QWQ', 'SFS'), {'L': '光格子基板', 'D': '机のモニター', 'Q': '量子演算モジュール',
                                                    'W': '重力波検出器', 'S': '鋼板', 'F': '観測所の床板'})
    # 床板: 基礎フレームを鋼板で囲む（8枚）
    R('観測所の床板', 5, '作業台', {'鋼板': 8, '基礎フレーム': 1}, out=8, cat='part')
    shaped['観測所の床板'] = (('SSS', 'SFS', 'SSS'), {'S': '鋼板', 'F': '基礎フレーム'})
    # 干渉計の腕: ガラスの光路の両脇に超伝導コイル、まん中に光格子基板の鏡、四隅を鋼板で押さえる
    R('干渉計の腕', 5, '作業台', {'鋼板': 4, 'ガラス': 2, '超伝導コイル': 2, '光格子基板': 1}, cat='part')
    shaped['干渉計の腕'] = (('SGS', 'CLC', 'SGS'), {'S': '鋼板', 'G': 'ガラス', 'C': '超伝導コイル', 'L': '光格子基板'})
    # 望遠鏡の架台: 鋼板の台の上に、向きを保つ超伝導コイルと基礎回路の駆動
    R('望遠鏡の架台', 5, '作業台', {'鋼板': 5, '基礎回路': 1, '超伝導コイル': 1}, cat='part')
    shaped['望遠鏡の架台'] = (('SKS', ' C ', 'SSS'), {'S': '鋼板', 'K': '基礎回路', 'C': '超伝導コイル'})
    # 望遠鏡の鏡筒: 鋼板を筒に巻く（2本）
    R('望遠鏡の鏡筒', 5, '作業台', {'鋼板': 6}, out=2, cat='part')
    shaped['望遠鏡の鏡筒'] = (('S S', 'S S', 'S S'), {'S': '鋼板'})
    # 望遠鏡の対物鏡: 上にガラスとダイヤモンドのレンズ、まん中に光格子基板、下は鋼板の筒
    R('望遠鏡の対物鏡', 5, '作業台', {'ガラス': 2, 'ダイヤモンド': 1, '光格子基板': 1, '鋼板': 4}, cat='part')
    shaped['望遠鏡の対物鏡'] = (('GDG', 'SLS', 'S S'), {'G': 'ガラス', 'D': 'ダイヤモンド', 'L': '光格子基板', 'S': '鋼板'})
    # 星界の誘引触媒: 精密組立台で、段階5の高脅威の誘引触媒の上に人工星核、両脇に光格子基板、四隅に星屑（assembly_shapes の図）
    R('星界の誘引触媒', 5, '精密組立台', {'高脅威の誘引触媒（段階5）': 1, '星屑': 4, '人工星核': 1, '光格子基板': 2},
      t=10, fe=100, cat='material', note='誘引ビーコンの起動に1つ使う（星界の部隊。天文観測所の記録がそろうと使える）')


def structures(multiblock):
    multiblock('天文観測所', 5, '天文観測所コア', OBSERVATORY_PARTS, cat='multiblock',
               note='5×5×5。晴れた夜に空と創世炉の銀河を観測して宇宙の記録を集め、記録した銀河の形にちなんだ効果をまわりに与える。'
                    '床板の代わりにマルチブロック搬入出ポートを置くと、電力を入れられる')


DESC = {
    '銀河ホロ投影台': (
        '創世炉が生んだ銀河を、上に小さな立体の像として映し続ける台。素手で使うと次の銀河を選び、スニークして使うと映すのを止める・再び映す。'
        '覚えた銀河は、夜空の銀河が入れ替わって消えても映し続ける。',
        'Projects a small 3D image of a galaxy born in a Genesis Engine above it. Use it empty-handed to choose the next galaxy, and '
        'sneak-use it to switch the projection off or on. It keeps showing the chosen galaxy even after that galaxy leaves the night sky.'),
    '大型銀河ホロ投影台': (
        '銀河の像を、直径4ブロックほどの大きさで映す台。使い方は銀河ホロ投影台と同じで、遠く（128ブロック）からも見える。',
        'Projects a galaxy about four blocks across. It works like the Galaxy Holo Projector and can be seen from 128 blocks away.'),
}

DESC.update({
    '天文観測所コア': (
        '天文観測所の中心。形ができていて、オーバーワールドの晴れた夜に対物鏡の上に空が見えると、電力（20 kFE/t）を使って空を観測し、'
        '1つ60秒で宇宙の記録を集める。観測するのは、まだ目録にない創世炉の銀河（形と大きさを記録）、なければ今夜の月の満ち欠け。'
        '記録した形に合わせると（4 kFE/t）、まわり32ブロックの人に、渦巻は採掘の速さ・棒渦巻は足の速さ・楕円は暗視・環はコンジットパワー・'
        '不規則は幸運を与え続ける（いずれも I。大きな銀河を記録すると48ブロック）。どこかの創世炉で銀河が生まれたとき動いていれば、重力波も記録する。',
        'The heart of the Astronomical Observatory. Once formed, on a clear Overworld night with open sky above the objective, it uses '
        'power (20 kFE/t) to observe the sky and gathers space records, 60 seconds each: Genesis galaxies not yet catalogued (recording '
        'their form and size), otherwise tonight\'s moon phase. Tuned to a recorded form (4 kFE/t), it keeps giving players within 32 blocks '
        'Haste (spiral), Speed (barred), Night Vision (elliptical), Conduit Power (ring) or Luck (irregular), all level I (48 blocks after '
        'recording a grand galaxy). If it is running when a galaxy is born in any Genesis Engine, it also records gravitational waves.'),
    '観測所の床板': ('天文観測所の床と手すり。マルチブロック搬入出ポートと入れ替えられる。', 'Floor and railing of the Astronomical Observatory. Can be swapped for a Multiblock Port.'),
    '干渉計の腕': ('天文観測所の四隅に立つ、重力波を聞く干渉計の腕。', 'Interferometer arms at the corners of the Astronomical Observatory that listen for gravitational waves.'),
    '望遠鏡の架台': ('天文観測所の望遠鏡を支える台。', 'Holds up the telescope of the Astronomical Observatory.'),
    '望遠鏡の鏡筒': ('天文観測所の望遠鏡の筒（2段）。', 'Tube of the Astronomical Observatory telescope (two sections).'),
    '望遠鏡の対物鏡': ('天文観測所の望遠鏡の先のレンズ。この上に空が見えないと観測できない。', 'Lens at the top of the Astronomical Observatory telescope. It must see open sky to observe.'),
})

def _stellar_desc():
    import raid_content as r
    h = round((r.THREAT_HEALTH_PERCENT_TOTAL / 100) * (1 + STELLAR_HEALTH_PERCENT / 100) * 100) - 100
    a = round((r.THREAT_ATTACK_PERCENT_TOTAL / 100) * (1 + STELLAR_ATTACK_PERCENT / 100) * 100) - 100
    return (
        f'星の光を封じた、段階5の高脅威の誘引触媒。天文観測所で銀河の5つの形と重力波を記録したワールドでだけ、誘引ビーコンを起動できる。'
        f'部隊の体力は{h}%、攻撃は{a}%上がり、どの波ももう1つの方向から来る。'
        f'報酬抽選1回につき遺構の素材を{r.STELLAR_MAIN_ROLLS}回引き、{r.STELLAR_COMPOSITE_PERCENT}%で戦術複合材、'
        f'{r.STELLAR_DEFENSE_PERCENT}%で守りの素材、{r.STELLAR_STARDUST_PERCENT}%で星屑が出る。起動のたびに1つ使う。',
        f'A stage 5 high-threat lure catalyst sealed with starlight. It starts a Lure Beacon only in a world whose Astronomical '
        f'Observatory has recorded all five galaxy forms and a gravitational wave. Raiders have {h}% more health and {a}% more attack, '
        f'and every wave comes from one more direction. Each reward roll draws ruin materials {r.STELLAR_MAIN_ROLLS} times, with an '
        f'{r.STELLAR_COMPOSITE_PERCENT}% chance of Tactical Composite, {r.STELLAR_DEFENSE_PERCENT}% of a defense material and '
        f'{r.STELLAR_STARDUST_PERCENT}% of Stardust. One is used per defense.')


DESC['星界の誘引触媒'] = _stellar_desc()

SUMMARY = {
    '銀河ホロ投影台': ('生んだ銀河を、立体の像で飾る。', 'Displays a galaxy you created.'),
    '大型銀河ホロ投影台': ('生んだ銀河を、大きな像で飾る。', 'Displays a galaxy you created, large.'),
    '天文観測所コア': ('夜空と銀河を観測して、宇宙の記録を集める。', 'Observes the night sky and galaxies to gather space records.'),
    '観測所の床板': ('天文観測所の床。', 'Floor of the Astronomical Observatory.'),
    '干渉計の腕': ('天文観測所の四隅の腕。', 'Corner arm of the Astronomical Observatory.'),
    '望遠鏡の架台': ('天文観測所の望遠鏡の台。', 'Mount of the observatory telescope.'),
    '望遠鏡の鏡筒': ('天文観測所の望遠鏡の筒。', 'Tube of the observatory telescope.'),
    '望遠鏡の対物鏡': ('天文観測所の望遠鏡のレンズ。', 'Lens of the observatory telescope.'),
    '星界の誘引触媒': ('宇宙の記録がそろうと、いちばん強い防衛戦を始められる。', 'Starts the hardest defense once the space records are complete.'),
}

UI = {
    'message.singulo.galaxy_projector.shown': ('銀河 %s / %s を映す: %s', 'Projecting galaxy %s of %s: %s'),
    'message.singulo.galaxy_projector.no_galaxies': ('まだ銀河が生まれていない（創世炉で宇宙を生むと、その銀河を映せる）',
                                                     'No galaxies yet (give birth to a universe in a Genesis Engine to project its galaxy)'),
    'message.singulo.galaxy_projector.empty': ('まだ銀河を選んでいない（素手で使って選ぶ）', 'No galaxy chosen yet (use it empty-handed to choose one)'),
    'message.singulo.galaxy_projector.on': ('映す', 'Projection on'),
    'message.singulo.galaxy_projector.off': ('映すのを止めた', 'Projection off'),
    # 天文観測所（astro/ObservatoryBlockEntity.java・client/ObservatoryScreen.java）
    'multiblock.singulo.observatory': ('天文観測所', 'Astronomical Observatory'),
    'jei.singulo.mb.observatory': ('5×5×5。晴れた夜に観測する（20 kFE/t、1つ60秒）。形に合わせると 4 kFE/t。',
                                   '5×5×5. Observes on clear nights (20 kFE/t, 60 s each). Tuning uses 4 kFE/t.'),
    'gui.singulo.observatory.status.0': ('形ができていない', 'Structure incomplete'),
    'gui.singulo.observatory.status.1': ('止めている', 'Stopped'),
    'gui.singulo.observatory.status.2': ('オーバーワールドの空でしか観測できない', 'Only the Overworld sky can be observed'),
    'gui.singulo.observatory.status.3': ('昼は観測できない', 'Cannot observe in daylight'),
    'gui.singulo.observatory.status.4': ('雨や雪の夜は観測できない', 'Cannot observe in rain or snow'),
    'gui.singulo.observatory.status.5': ('対物鏡の上に空が見えない', 'The objective cannot see the sky'),
    'gui.singulo.observatory.status.6': ('電力が足りない', 'Not enough power'),
    'gui.singulo.observatory.status.7': ('観測中（%s / 100）', 'Observing (%s/100)'),
    'gui.singulo.observatory.status.8': ('今夜、新しく観測するものはない', 'Nothing new to observe tonight'),
    'gui.singulo.observatory.record.form': ('%s', '%s galaxy'),
    'gui.singulo.observatory.record.5': ('大きな銀河', 'Grand galaxy'),
    'gui.singulo.observatory.record.14': ('重力波', 'Gravitational waves'),
    'gui.singulo.observatory.record.moon': ('月: %s', 'Moon: %s'),
    'gui.singulo.observatory.record.5.hint': ('ネザースターで育てた大きな銀河を観測する。効果の範囲が広がる',
                                              'Observe a grand galaxy grown with a nether star. Widens the effect range'),
    'gui.singulo.observatory.record.14.hint': ('観測所が動いているあいだに、どこかの創世炉で銀河が生まれると記録する',
                                               'Recorded when a galaxy is born in any Genesis Engine while the observatory runs'),
    'gui.singulo.observatory.record.moon.hint': ('その満ち欠けの晴れた夜に観測する', 'Observe on a clear night with this phase'),
    'gui.singulo.observatory.moon.0': ('満月', 'Full moon'),
    'gui.singulo.observatory.moon.1': ('欠けはじめの月', 'Waning gibbous'),
    'gui.singulo.observatory.moon.2': ('下弦の月', 'Last quarter'),
    'gui.singulo.observatory.moon.3': ('細く欠けた月', 'Waning crescent'),
    'gui.singulo.observatory.moon.4': ('新月', 'New moon'),
    'gui.singulo.observatory.moon.5': ('三日月', 'Waxing crescent'),
    'gui.singulo.observatory.moon.6': ('上弦の月', 'First quarter'),
    'gui.singulo.observatory.moon.7': ('満ちていく月', 'Waxing gibbous'),
    'gui.singulo.observatory.recorded': ('記録した', 'Recorded'),
    'gui.singulo.observatory.missing': ('まだ記録していない', 'Not recorded yet'),
    'gui.singulo.observatory.form.hint': ('この形の銀河を観測すると記録し、%s の効果に合わせられる', 'Observe a galaxy of this form to record it and tune to %s'),
    'gui.singulo.observatory.catalog': ('観測した銀河: %s（目録は %s まで）', 'Galaxies catalogued: %s (up to %s kept)'),
    'gui.singulo.observatory.records': ('宇宙の記録: %s / %s', 'Space records: %s of %s'),
    'gui.singulo.observatory.target.galaxy': ('観測: %s', 'Observing: %s galaxy'),
    'gui.singulo.observatory.target.moon': ('観測: %s', 'Observing: %s'),
    'gui.singulo.observatory.target.none': ('観測するものはない', 'Nothing to observe'),
    'gui.singulo.observatory.observe.tip': ('晴れた夜に、1つを %s 秒かけて観測する（%s FE/t）', 'Each observation takes %s s on a clear night (%s FE/t)'),
    'gui.singulo.observatory.energy': ('蓄電: %s / %s FE', 'Stored: %s / %s FE'),
    'gui.singulo.observatory.tune.none': ('合わせない', 'No tuning'),
    'gui.singulo.observatory.tune': ('%sに合わせる', 'Tune to %s galaxies'),
    'gui.singulo.observatory.tune.tip': ('まわりの人に %s I（範囲 %s ブロック、%s FE/t）', 'Gives nearby players %s I (%s blocks, %s FE/t)'),
    'gui.singulo.observatory.tune.locked': ('この形の銀河をまだ記録していない', 'This galaxy form is not recorded yet'),
    'gui.singulo.observatory.range': ('効果の範囲: %s ブロック（大きな銀河を記録すると %s）', 'Effect range: %s blocks (%s after recording a grand galaxy)'),
    'message.singulo.observatory.new_record': ('新しい宇宙の記録: %s', 'New space record: %s'),
    'message.singulo.observatory.catalogued': ('銀河を目録に加えた: %s（%s 個目）', 'Galaxy catalogued: %s (no. %s)'),
    # 星界の防衛戦（raid/LureBeaconBlockEntity.java・client/LureBeaconScreen.java）
    'gui.singulo.lure_beacon.problem.stellar_records': ('天文観測所で銀河の5つの形と重力波を記録すると使える',
                                                       'Record all five galaxy forms and a gravitational wave at an Astronomical Observatory first'),
    'gui.singulo.lure_beacon.start_stellar': ('星界の防衛戦を始めた（段階%s）。部隊はいちばん強く、四方から来る。%s秒後に第1波が来る',
                                              'Stellar defense started (stage %s): the strongest force, from more directions. Wave 1 arrives in %s s'),
    'gui.singulo.lure_beacon.log.stellar': ('星界', 'Stellar'),
}

# ハンドブックの「創世炉」の章に足すページ（tools/guide.py が読む）
PROJECTOR_PAGE = (
    'projector', '銀河を飾る',
    '銀河ホロ投影台は、創世炉が生んだ銀河を上に立体の像として映します。素手で使うたびに、夜空の銀河を順に選びます（形・腕の色・大きさは創世炉で決めたとおり）。'
    'スニークして使うと、映すのを止める・再び映すを切り替えます。\n'
    '選んだ銀河は台が覚えているので、夜空の銀河が8つを超えて古いものが消えても、そのまま映し続けます。'
    '大型銀河ホロ投影台は直径4ブロックほどの像を映し、128ブロック先からも見えます。遠くからは星を間引いて軽く描きます。',
    'Displaying galaxies',
    'The Galaxy Holo Projector shows a galaxy born in a Genesis Engine as a 3D image above it. Each use with an empty hand picks the '
    'next galaxy in the night sky (with the form, arm color and size set at the Genesis Engine). Sneak-use it to switch the '
    'projection off or on.\n'
    'The projector remembers its galaxy, so it keeps showing it even after the night sky passes eight galaxies and the oldest fade. '
    'The Grand Galaxy Holo Projector shows an image about four blocks across, visible from 128 blocks away. Distant images are drawn '
    'with fewer stars to stay light.',
)

# ハンドブックの「創世炉」の章に足すページ（建造の図は guide_visuals.BLUEPRINTS）
OBSERVATORY_PAGE = (
    'observatory', '天文観測所',
    '5×5の床板の上に、低い手すり（床板）と四隅の干渉計の腕を立て、まん中に望遠鏡（架台・鏡筒2段・対物鏡）を組みます。コアは手すりの手前の中央です。'
    'ホロ投影機で形を映せます。床板の代わりにマルチブロック搬入出ポートを置くと、電力を入れられます。\n'
    'オーバーワールドの晴れた夜、対物鏡の上に空が見えると、電力（20 kFE/t）を使って1つ60秒で観測し、宇宙の記録を集めます。'
    'まだ目録にない創世炉の銀河があればそれを（形と、ネザースターの大きな銀河を記録）、なければ今夜の月の満ち欠けを観測します。'
    '観測所が動いているあいだに、どこかの創世炉で銀河が生まれると、重力波も記録します。\n'
    '記録した形に合わせると（4 kFE/t）、まわり32ブロック（大きな銀河を記録すると48）の人に弱い効果を与え続けます: '
    '渦巻は採掘の速さ、棒渦巻は足の速さ、楕円は暗視、環はコンジットパワー、不規則は幸運（いずれも I）。\n'
    '銀河の5つの形と重力波を記録すると、星界の誘引触媒で誘引ビーコンを起動できるようになります。いちばん強い防衛戦で、報酬も多くなります。',
    'Astronomical Observatory',
    'Lay a 5×5 deck, raise a low railing of deck blocks with interferometer arms at the four corners, and build the telescope in the '
    'middle (mount, two tube sections, objective). The core sits in the middle of the front railing. A Holo Projector shows the '
    'shape. Multiblock Ports placed instead of deck blocks take in power.\n'
    'On a clear Overworld night with open sky above the objective, it uses power (20 kFE/t) to observe for 60 seconds at a time and '
    'gathers space records: Genesis galaxies not yet catalogued (recording their form, and grand galaxies grown with a nether star), '
    'otherwise tonight\'s moon phase. If it is running when a galaxy is born in any Genesis Engine, it also records gravitational waves.\n'
    'Tuned to a recorded form (4 kFE/t), it keeps giving players within 32 blocks (48 after recording a grand galaxy) a mild effect: '
    'Haste for spiral, Speed for barred, Night Vision for elliptical, Conduit Power for ring and Luck for irregular, all level I.\n'
    'Once all five galaxy forms and a gravitational wave are recorded, the Stellar Lure Catalyst can start a Lure Beacon: '
    'the hardest defense, with richer rewards.',
)
