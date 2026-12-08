"""0.26.0 Phase 4: 創世炉の銀河の「その後」（銀河ホロ投影台）。

ID・レシピ・説明・画面の文言・ハンドブックのページ。立体モデルと絵は astro_models.py。
"""

IDS = {
    # 創世炉が生んだ銀河を選んで、上に立体の像を映す飾り（卓上型・大型）
    '銀河ホロ投影台': ('galaxy_projector', 'Galaxy Holo Projector', 'machine'),
    '大型銀河ホロ投影台': ('grand_galaxy_projector', 'Grand Galaxy Holo Projector', 'machine'),
}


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

SUMMARY = {
    '銀河ホロ投影台': ('生んだ銀河を、立体の像で飾る。', 'Displays a galaxy you created.'),
    '大型銀河ホロ投影台': ('生んだ銀河を、大きな像で飾る。', 'Displays a galaxy you created, large.'),
}

UI = {
    'message.singulo.galaxy_projector.shown': ('銀河 %s / %s を映す: %s', 'Projecting galaxy %s of %s: %s'),
    'message.singulo.galaxy_projector.no_galaxies': ('まだ銀河が生まれていない（創世炉で宇宙を生むと、その銀河を映せる）',
                                                     'No galaxies yet (give birth to a universe in a Genesis Engine to project its galaxy)'),
    'message.singulo.galaxy_projector.empty': ('まだ銀河を選んでいない（素手で使って選ぶ）', 'No galaxy chosen yet (use it empty-handed to choose one)'),
    'message.singulo.galaxy_projector.on': ('映す', 'Projection on'),
    'message.singulo.galaxy_projector.off': ('映すのを止めた', 'Projection off'),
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
