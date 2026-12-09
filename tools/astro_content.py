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
    '反射鏡のパネル': ('observatory_deck', 'Reflector Panel', 'part_block'),
    '干渉計の腕': ('interferometer_arm', 'Interferometer Arm', 'part_block'),
    'アンテナの架台': ('telescope_mount', 'Antenna Mount', 'part_block'),
    'アンテナの支柱': ('telescope_tube', 'Antenna Mast', 'part_block'),
    '電波受信機': ('telescope_objective', 'Radio Receiver', 'part_block'),
    # 天文観測所で銀河の5つの形と重力波を記録すると使える、段階5のさらに強い防衛戦の触媒
    '星界の誘引触媒': ('stellar_lure_catalyst', 'Stellar Lure Catalyst', 'item'),
}

# 星界の防衛戦（raid/LureBeaconBlockEntity.java・RaidWaves.STELLAR_*、報酬表は raid_content.loot）
STELLAR_HEALTH_PERCENT, STELLAR_ATTACK_PERCENT = 30, 20

# 天文観測所（電波望遠鏡）の部品の数（ObservatoryLayout と同じ。皿の内側8 + 縁12）
OBSERVATORY_PARTS = {'反射鏡のパネル': 20, '干渉計の腕': 4, 'アンテナの架台': 1, 'アンテナの支柱': 2, '電波受信機': 1}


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
    # 天文観測所コア（パラボラアンテナの形）: 上の段の両端と2段目のまん中に反射鏡のパネル（椀の形の皿）、皿の焦点に重力波検出器
    # （受信機）、皿の両脇に量子演算モジュール、下の段に机のモニターの操作盤と鋼板の台
    R('天文観測所コア', 5, '作業台', {'反射鏡のパネル': 3, '重力波検出器': 1, '量子演算モジュール': 2, '机のモニター': 1, '鋼板': 2},
      cat='machine', note='天文観測所（電波望遠鏡）の中心。いちばん下のまん中に置き、ここへ電力を入れる。晴れた夜に空と創世炉の銀河を観測する')
    shaped['天文観測所コア'] = (('PWP', 'QPQ', 'SDS'), {'P': '反射鏡のパネル', 'W': '重力波検出器', 'Q': '量子演算モジュール',
                                                    'D': '机のモニター', 'S': '鋼板'})
    # 反射鏡のパネル: 鋼板を椀の形（パラボラアンテナの皿）に並べ、まん中に基礎フレームの骨組み（4枚）
    R('反射鏡のパネル', 5, '作業台', {'鋼板': 5, '基礎フレーム': 1}, out=4, cat='part')
    shaped['反射鏡のパネル'] = (('S S', 'SFS', ' S '), {'S': '鋼板', 'F': '基礎フレーム'})
    # 干渉計の腕: 斜めに立つ鋼板の脚（皿の縁から受信機へ）と、根もとの干渉計（光格子基板の鏡を2つの超伝導コイルではさむ）
    R('干渉計の腕', 5, '作業台', {'鋼板': 2, '超伝導コイル': 2, '光格子基板': 1}, cat='part')
    shaped['干渉計の腕'] = (('  S', ' S ', 'CLC'), {'S': '鋼板', 'C': '超伝導コイル', 'L': '光格子基板'})
    # アンテナの架台: 上に皿を抱える2本の腕、まん中に回転台の駆動（超伝導コイルを基礎回路ではさむ）、下に鋼板の台
    R('アンテナの架台', 5, '作業台', {'鋼板': 5, '基礎回路': 2, '超伝導コイル': 1}, cat='part')
    shaped['アンテナの架台'] = (('S S', 'KCK', 'SSS'), {'S': '鋼板', 'K': '基礎回路', 'C': '超伝導コイル'})
    # アンテナの支柱: 縦の鋼板の柱のまん中に、受信機からコアへ信号を下ろす銅導線（2本）
    R('アンテナの支柱', 5, '作業台', {'鋼板': 2, '銅導線': 1}, out=2, cat='part')
    shaped['アンテナの支柱'] = ((' S ', ' W ', ' S '), {'S': '鋼板', 'W': '銅導線'})
    # 電波受信機: 上のふたに増幅器（基礎回路）、まん中に検波器（光格子基板）、下に皿を向く朝顔の口（鋼板を開いて並べる）
    R('電波受信機', 5, '作業台', {'鋼板': 6, '基礎回路': 1, '光格子基板': 1}, cat='part')
    shaped['電波受信機'] = (('SKS', 'SLS', 'S S'), {'S': '鋼板', 'K': '基礎回路', 'L': '光格子基板'})
    # 星界の誘引触媒: 精密組立台で、段階5の高脅威の誘引触媒の上に人工星核、両脇に光格子基板、四隅に星屑（assembly_shapes の図）
    R('星界の誘引触媒', 5, '精密組立台', {'高脅威の誘引触媒（段階5）': 1, '星屑': 4, '人工星核': 1, '光格子基板': 2},
      t=10, fe=100, cat='material', note='誘引ビーコンの起動に1つ使う（星界の部隊。天文観測所の記録がそろうと使える）')


def structures(multiblock):
    multiblock('天文観測所', 5, '天文観測所コア', OBSERVATORY_PARTS, cat='multiblock',
               note='5×5×5 の電波望遠鏡。晴れた夜に空と創世炉の銀河を観測して宇宙の記録を集め、記録した銀河の形にちなんだ効果をまわりに与える。'
                    '電力はいちばん下のまん中のコアへ入れる')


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
        '天文観測所（空を向いた電波望遠鏡）の中心。いちばん下のまん中に置き、電力はここへ下や横から入れる。形ができると、部品はひと続きのパラボラアンテナの姿になる。'
        'オーバーワールドの晴れた夜に電波受信機の上に空が見えると、電力（20 kFE/t）を使って空を観測し、'
        '1つ60秒で宇宙の記録を集める。観測するのは、まだ目録にない創世炉の銀河（形と大きさを記録）、なければ今夜の月の満ち欠け。'
        '記録した形に合わせると（4 kFE/t）、まわり32ブロックの人に、渦巻は採掘の速さ・棒渦巻は足の速さ・楕円は暗視・環はコンジットパワー・'
        '不規則は幸運を与え続ける（いずれも I。大きな銀河を記録すると48ブロック）。どこかの創世炉で銀河が生まれたとき動いていれば、重力波も記録する。',
        'The heart of the Astronomical Observatory, a radio telescope facing the sky. It sits at the bottom center and takes power '
        'from below or the sides. Once formed, the parts take on the look of a single parabolic antenna. On a clear Overworld night '
        'with open sky above the radio receiver, it uses '
        'power (20 kFE/t) to observe the sky and gathers space records, 60 seconds each: Genesis galaxies not yet catalogued (recording '
        'their form and size), otherwise tonight\'s moon phase. Tuned to a recorded form (4 kFE/t), it keeps giving players within 32 blocks '
        'Haste (spiral), Speed (barred), Night Vision (elliptical), Conduit Power (ring) or Luck (irregular), all level I (48 blocks after '
        'recording a grand galaxy). If it is running when a galaxy is born in any Genesis Engine, it also records gravitational waves.'),
    '反射鏡のパネル': ('天文観測所の電波望遠鏡の皿を作るパネル。皿の底のまわりと縁に並べる。', 'Panel of the Astronomical Observatory radio dish, laid around the bottom of the dish and along its rim.'),
    '干渉計の腕': ('天文観測所の皿の四隅に立ち、受信機を支える脚の根もと。重力波を聞く干渉計にもなる。', 'Stands at the four corners of the Astronomical Observatory dish and anchors the legs that hold the receiver. It also listens for gravitational waves.'),
    'アンテナの架台': ('天文観測所のコアの上に置き、電波望遠鏡の皿を支える台。', 'Sits on the Astronomical Observatory core and holds up the radio dish.'),
    'アンテナの支柱': ('天文観測所の皿の底と、受信機へ伸びる柱（2段）。', 'Hub of the Astronomical Observatory dish and the mast up to the receiver (two sections).'),
    '電波受信機': ('天文観測所の皿の焦点にある受信機。この上に空が見えないと観測できない。', 'Receiver at the focus of the Astronomical Observatory dish. It must see open sky to observe.'),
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
    '反射鏡のパネル': ('電波望遠鏡の皿のパネル。', 'Panel of the radio dish.'),
    '干渉計の腕': ('電波望遠鏡の四隅の脚の根もと。', 'Corner anchor of the radio telescope.'),
    'アンテナの架台': ('電波望遠鏡の皿を支える台。', 'Mount of the radio dish.'),
    'アンテナの支柱': ('電波望遠鏡の皿の底と柱。', 'Hub and mast of the radio dish.'),
    '電波受信機': ('電波望遠鏡の焦点の受信機。', 'Receiver of the radio telescope.'),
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
    'jei.singulo.mb.observatory': ('5×5×5 の電波望遠鏡。電力は下のまん中のコアへ。晴れた夜に観測する（20 kFE/t、1つ60秒）。形に合わせると 4 kFE/t。',
                                   '5×5×5 radio telescope; power goes into the core at the bottom center. Observes on clear nights (20 kFE/t, 60 s each). Tuning uses 4 kFE/t.'),
    'gui.singulo.observatory.status.0': ('形ができていない', 'Structure incomplete'),
    'gui.singulo.observatory.status.1': ('止めている', 'Stopped'),
    'gui.singulo.observatory.status.2': ('オーバーワールドの空でしか観測できない', 'Only the Overworld sky can be observed'),
    'gui.singulo.observatory.status.3': ('昼は観測できない', 'Cannot observe in daylight'),
    'gui.singulo.observatory.status.4': ('雨や雪の夜は観測できない', 'Cannot observe in rain or snow'),
    'gui.singulo.observatory.status.5': ('電波受信機の上に空が見えない', 'The radio receiver cannot see the sky'),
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
    '空を向いた電波望遠鏡（5×5×5）です。いちばん下のまん中にコアを置き、その上にアンテナの架台、3段目のまん中にアンテナの支柱とまわり8つに反射鏡のパネル、'
    '4段目の外周に反射鏡のパネル（四隅は干渉計の腕）とまん中にアンテナの支柱、てっぺんに電波受信機を置きます。4段目の支柱のまわりは空けておきます（皿のくぼみ）。'
    'ホロ投影機で形を映せます。電力はコアへ下や横から入れます。形ができると、部品はひと続きのパラボラアンテナの姿になります。\n'
    'オーバーワールドの晴れた夜、電波受信機の上に空が見えると、電力（20 kFE/t）を使って1つ60秒で観測し、宇宙の記録を集めます。'
    'まだ目録にない創世炉の銀河があればそれを（形と、ネザースターの大きな銀河を記録）、なければ今夜の月の満ち欠けを観測します。'
    '観測所が動いているあいだに、どこかの創世炉で銀河が生まれると、重力波も記録します。\n'
    '記録した形に合わせると（4 kFE/t）、まわり32ブロック（大きな銀河を記録すると48）の人に弱い効果を与え続けます: '
    '渦巻は採掘の速さ、棒渦巻は足の速さ、楕円は暗視、環はコンジットパワー、不規則は幸運（いずれも I）。\n'
    '銀河の5つの形と重力波を記録すると、星界の誘引触媒で誘引ビーコンを起動できるようになります。いちばん強い防衛戦で、報酬も多くなります。',
    'Astronomical Observatory',
    'A radio telescope facing the sky (5×5×5). Put the core at the bottom center with an Antenna Mount on top. The third layer has '
    'an Antenna Mast in the middle ringed by eight Reflector Panels. The fourth layer has Reflector Panels around the edge '
    '(Interferometer Arms at the corners) and another mast in the middle, with the eight spaces around it left empty for the '
    'hollow of the dish. A Radio Receiver goes on top. A Holo Projector shows the shape. Power goes into the core from below or '
    'the sides. Once formed, the parts take on the look of a single parabolic antenna.\n'
    'On a clear Overworld night with open sky above the radio receiver, it uses power (20 kFE/t) to observe for 60 seconds at a time and '
    'gathers space records: Genesis galaxies not yet catalogued (recording their form, and grand galaxies grown with a nether star), '
    'otherwise tonight\'s moon phase. If it is running when a galaxy is born in any Genesis Engine, it also records gravitational waves.\n'
    'Tuned to a recorded form (4 kFE/t), it keeps giving players within 32 blocks (48 after recording a grand galaxy) a mild effect: '
    'Haste for spiral, Speed for barred, Night Vision for elliptical, Conduit Power for ring and Luck for irregular, all level I.\n'
    'Once all five galaxy forms and a gravitational wave are recorded, the Stellar Lure Catalyst can start a Lure Beacon: '
    'the hardest defense, with richer rewards.',
)
