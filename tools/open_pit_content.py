"""0.29.0 アンドロイドの露天採掘と、作業ステーションのモジュール。"""

IDS = {
    '露天採掘ステーション': ('open_pit_station', 'Open-Pit Mining Station', 'machine'),
    'アンドロイド無線給電モジュール': ('wireless_power_module', 'Android Wireless Power Module', 'tool'),
    '採掘速度強化モジュール': ('mining_speed_module', 'Mining Speed Module', 'tool'),
    '反重力モジュール': ('antigravity_module', 'Antigravity Module', 'tool'),
    '廃棄フィルターモジュール': ('discard_filter_module', 'Discard Filter Module', 'tool'),
    '鉱石抽出モジュール': ('ore_extraction_module', 'Ore Extraction Module', 'tool'),
    '質量ペレット変換モジュール': ('mass_pellet_module', 'Mass Pellet Conversion Module', 'tool'),
}

# 廃棄フィルターと質量ペレット変換のモジュールが、選び直すまで収納へ入れない物（タグ singulo:station_discard）
DISCARD = ['cobblestone', 'cobbled_deepslate', 'stone', 'deepslate', 'dirt', 'gravel', 'granite', 'diorite', 'andesite', 'tuff',
           'netherrack', 'basalt', 'blackstone']

# 盤面の記号は、下の材料の順に A, B, C…
DIAGRAMS = {
    # 断面図を出すガラス、アンドロイドを昇降させる重力リフトと両脇の演算部。下はフレームと掘削部を鋼板で挟む。
    # 採掘アップグレードは重ねられず、レシピカードが1枠1個で覚えるので、2個以上は使わない。
    'open_pit_station': 'F/BCB/EAE/EDE',
    # 充電器をコイルで挟み、上の2本の素子から送る。下は制御回路と鋼板の取り付け部。
    'wireless_power_module': 'B.B/CAC/DED',
    # 掘削部をコイルで加速し、上の演算部が動きを先読みする。下は鋼板の取り付け部。
    'mining_speed_module': 'EBE/CAC/D.D',
    # エキゾチック物質を両肩に置き、磁気コイルで挟んだ重力リフトを無重力ブロックで支える。演算部が姿勢を決める。
    'antigravity_module': 'AEA/CBC/DFD/G.G',
    # 上のじょうごから落ちた物を、両脇の回路が見分ける。下は焼却炉の黒曜石と取り付け部。
    'discard_filter_module': '.A./BCB/EDE',
    # スキャナーで探し、もつれ素子とエンダーパールで手元へ引き寄せる。先端は掘削部、下は位相同期板の取り付け部。
    'ore_extraction_module': 'DAD/CBC/E.E',
    # 上のフィルターが選び分けた物を、下の圧縮機が両脇の金属圧縮ブロックとコイルで押し固める。下は制御の演算部と取り付け部。
    'mass_pellet_module': 'DAD/CBC/FEF',
}


def recipes(R):
    R('露天採掘ステーション', 3, '精密組立台', {'基礎フレーム': 1, '量子演算モジュール': 2, '重力リフト': 1, '採掘アップグレード': 1,
                                          '鋼板': 4, 'ガラス': 1}, t=14, fe=2000, cat='machine',
      note='最大80×80マスをアンドロイドが上から掘る。作業中は範囲のチャンクを読み込んでおく')
    R('アンドロイド無線給電モジュール', 3, '精密組立台', {'アンドロイド用無線充電器': 1, '量子もつれ素子': 2, '超伝導コイル': 2, '鋼板': 2,
                                                '基礎回路': 1}, t=8, fe=100, cat='tool',
      note='建設・露天採掘ステーションに積む。担当中のアンドロイドをステーションの電力で充電し続ける')
    R('採掘速度強化モジュール', 3, '精密組立台', {'採掘アップグレード': 1, '量子演算モジュール': 1, '超伝導コイル': 2, '鋼板': 2,
                                         'レッドストーン': 2}, t=8, fe=100, cat='tool',
      note='建設・露天採掘ステーションに積む。採掘と撤去が1つにつき50%速くなり、電力は25%増える')
    R('反重力モジュール', 4, '精密組立台', {'エキゾチック物質': 2, '重力リフト': 1, 'トロイダル磁気コイル': 2, '無重力ブロック': 2,
                                      '量子演算モジュール': 1, '縮退物質殻': 1, '鋼板': 2}, t=14, fe=100, cat='tool',
      note='露天採掘ステーションに積む。アンドロイドが足場を組まず、浮いたまま4段ずつ掘る')
    R('廃棄フィルターモジュール', 3, '精密組立台', {'ホッパー': 1, '基礎回路': 2, '量子演算モジュール': 1, '黒曜石': 1, '鋼板': 2}, t=8, fe=100, cat='tool',
      note='露天採掘ステーションに積む。丸石や土など、選んだ物を収納へ入れずに捨てる')
    R('鉱石抽出モジュール', 4, '精密組立台', {'ニュートリノ・スキャナー': 1, '採掘アップグレード': 1, '量子もつれ素子': 2, 'エンダーパール': 2,
                                        '位相同期板': 2}, t=12, fe=100, cat='tool',
      note='露天採掘ステーションに積む。地形を残し、範囲の鉱石だけを地表から抜き取る')
    R('質量ペレット変換モジュール', 4, '精密組立台', {'廃棄フィルターモジュール': 1, '圧縮機': 1, '金属圧縮ブロックLv1': 2, '超伝導コイル': 2,
                                            '量子演算モジュール': 1, '鋼板': 2}, t=12, fe=100, cat='tool',
      note='廃棄フィルターの上位。選んだ物を捨てる代わりに、圧縮機と同じ割合で質量ペレットへ変える。材料のフィルターの設定を引き継ぐ')


P = 'gui.singulo.open_pit.'
F = 'gui.singulo.discard_filter.'
UI = {
    P + 'status.idle': ('範囲を決めて着工', 'Set the area, then start'),
    P + 'status.loading': ('チャンクを読み込み中', 'Loading chunks'),
    P + 'status.survey': ('地形を測量中', 'Surveying terrain'),
    P + 'status.waiting': ('アンドロイド待ち', 'Waiting for crew'),
    P + 'status.preparing': ('水と溶岩を処理中', 'Sealing fluids'),
    P + 'status.scaffolding': ('足場を組んでいます', 'Building scaffolds'),
    P + 'status.mining': ('採掘中', 'Mining'),
    P + 'method_scaffold': ('足場を組んで1段ずつ掘る', 'Digs one layer at a time from scaffolds'),
    P + 'method_flight': ('反重力で浮いて4段ずつ掘る', 'Digs four layers at a time in flight'),
    P + 'method_ores': ('地形を残して鉱石だけ抜き取る', 'Extracts ores and keeps the terrain'),
    P + 'status.full': ('回収先が満杯', 'Storage full'),
    P + 'status.power': ('電力不足', 'Not enough power'),
    P + 'status.blocked': ('ステーション裏の上空が塞がっている', 'Airspace behind the station is blocked'),
    P + 'status.too_high': ('地形が高すぎる', 'Terrain is too high'),
    P + 'status.too_low': ('ステーションの位置が低すぎる', 'Station is too low to dig'),
    P + 'status.paused': ('一時停止中', 'Paused'),
    P + 'status.finished': ('採掘完了', 'Finished'),
    P + 'width': ('幅', 'Width'),
    P + 'width_hint': ('左右の長さ。8～%sマス。', 'Left to right, 8 to %s blocks.'),
    P + 'length': ('奥行', 'Length'),
    P + 'length_hint': ('ステーションの裏へ伸びる長さ。8～%sマス。', 'Away from the back of the station, 8 to %s blocks.'),
    P + 'depth': ('深さ', 'Depth'),
    P + 'depth_hint': ('ステーションの足元から下へ掘る段数。足元より高い地形は32マス上まで一緒に取り除く。',
                       'Layers below the station floor. Terrain up to 32 blocks above the floor is removed too.'),
    P + 'step': ('段差', 'Step'),
    P + 'step_hint': ('4マス掘り下げるごとに、壁を内側へ寄せる幅。0で垂直の壁になる。',
                      'How far the walls move inward every 4 layers. 0 digs vertical walls.'),
    P + 'offset': ('位置', 'Shift'),
    P + 'offset_hint': ('正面から見て右へずらす幅。', 'Moves the pit to the right as seen from the front.'),
    P + 'vertical': ('垂直', 'None'),
    P + 'adjust_hint': ('クリックで8、Shift＋クリックで1ずつ変える', 'Click to change by 8, Shift-click by 1'),
    P + 'one_hint': ('1ずつ変える', 'Changes by 1'),
    P + 'locked_hint': ('作業中は変えられない。中止してから変える。', 'Cannot be changed while working. Cancel first.'),
    P + 'section': ('幅%1$s × 奥行%2$s × 深さ%3$s', '%1$s wide × %2$s long × %3$s deep'),
    P + 'closed_hint': ('壁を寄せるため、%sマスで底が閉じる', 'The stepped walls meet at %s blocks deep'),
    P + 'volume': ('足元より下の体積 %s マス', 'Volume below the floor: %s blocks'),
    P + 'chunks_hint': ('作業中は%sチャンクを読み込んでおく', 'Keeps %s chunks loaded while working'),
    P + 'chunks_off': ('チャンクの読み込みはサーバー設定で無効', 'Chunk loading is disabled in the server config'),
    P + 'start': ('採掘開始', 'Start'),
    P + 'start_hint': ('枠の中の地形と建物をすべて取り除く。収納や機械は残す。',
                       'Removes all terrain and builds inside the frame. Containers and machines are left in place.'),
    P + 'resume': ('再開', 'Resume'),
    P + 'resume_hint': ('止めたベンチの続きから掘る', 'Continues from the current bench'),
    P + 'pause': ('一時停止', 'Pause'),
    P + 'pause_hint': ('アンドロイドが外へ出てから、チャンクの読み込みを止める', 'Androids leave the pit, then the chunks are released'),
    P + 'cancel': ('中止', 'Cancel'),
    P + 'cancel_hint': ('アンドロイドを帰して、範囲を変えられるようにする。掘った穴は残る。',
                        'Sends the androids home and unlocks the settings. The pit stays as it is.'),
    P + 'crew': ('アンドロイドの数', 'Crew'),
    P + 'crew_hint': ('各軸%1$sブロック以内の、作業を許可した手の空いたアンドロイドを呼ぶ。上限は%2$s体。',
                      'Calls idle androids with work enabled within %1$s blocks on each axis. The limit is %2$s.'),
    P + 'full_hint': ('隣の収納か出力枠に空きを作ると続ける', 'Free some space here or in adjacent storage to continue'),
    P + 'mined': ('掘った数 %s', 'Blocks mined: %s'),
    P + 'discarded': ('捨てた数 %s', 'Items discarded: %s'),
    P + 'converted': ('作った質量ペレット %1$s（変えた物 %2$s）', 'Mass Pellets made: %1$s (from %2$s items)'),
    P + 'excluded': ('残した数 %s（収納・機械・岩盤・保護された場所）', 'Left in place: %s (containers, machines, bedrock, protected blocks)'),
    P + 'modules': ('モジュール', 'Modules'),
    P + 'modules_hint': ('モジュールを6つまで積める。反重力モジュールがないときは足場を組んで掘る。',
                         'Holds up to 6 modules. Without an Antigravity Module, androids dig from scaffolds.'),
    P + 'modules_locked': ('作業中は外せない。先に一時停止か中止をする。', 'Cannot be removed while working. Pause or cancel first.'),
    P + 'work_costs': ('採掘1回 %1$s FE · %2$s tick', 'Per block: %1$s FE · %2$s ticks'),
    P + 'outline': ('範囲表示', 'Outline'),
    P + 'outline_hint': ('採掘する範囲を地上に光の枠で表示する', 'Shows the mining area in the world'),
    'gui.singulo.construction.modules': ('モジュール', 'Modules'),
    'gui.singulo.construction.modules_hint': ('無線給電と採掘速度強化のモジュールを6つまで積める。速度強化は整地と解体に効く。',
                                              'Holds up to 6 Wireless Power or Mining Speed Modules. Mining speed applies to clearing and dismantling.'),
    'message.singulo.open_pit.locked': ('この露天採掘ステーションは持ち主だけが使えます。', 'Only the owner can use this Open-Pit Mining Station.'),
    'tooltip.singulo.wireless_power_module': ('担当中のアンドロイドをステーションの電力で充電し続ける', 'Keeps the assigned androids charged from the station'),
    'tooltip.singulo.mining_speed_module': ('採掘と撤去の速度 +%1$s%%、電力 +%2$s%%', 'Mining and removal speed +%1$s%%, power use +%2$s%%'),
    'tooltip.singulo.antigravity_module': ('アンドロイドが足場を使わず、浮いたまま4段ずつ掘る', 'Androids dig four layers at a time in flight, without scaffolds'),
    'tooltip.singulo.discard_filter_module': ('掘った物のうち、要らない物を収納へ入れずに捨てる', 'Throws away unwanted items instead of storing them'),
    'tooltip.singulo.discard_filter_module.edit': ('手に持って右クリックすると設定を開く', 'Right-click with it in hand to open its settings'),
    'tooltip.singulo.discard_filter_module.blacklist': ('ブラックリスト: 次の物を捨てる', 'Blacklist: discards these items'),
    'tooltip.singulo.discard_filter_module.whitelist': ('ホワイトリスト: 次の物だけを残す', 'Whitelist: keeps only these items'),
    'tooltip.singulo.discard_filter_module.empty': ('捨てる物はない', 'Nothing is discarded'),
    'tooltip.singulo.mass_pellet_module': ('掘った物のうち、要らない物を質量ペレットに変える', 'Turns unwanted items into Mass Pellets'),
    'tooltip.singulo.mass_pellet_module.mass': ('1個に使う質量は圧縮機と同じ。質量のない物は捨てる。',
                                                'Uses as much mass per pellet as a Compressor. Items without mass are thrown away.'),
    'tooltip.singulo.mass_pellet_module.blacklist': ('ブラックリスト: 次の物をペレットに変える', 'Blacklist: converts these items'),
    'tooltip.singulo.mass_pellet_module.whitelist': ('ホワイトリスト: 次の物だけを残す', 'Whitelist: keeps only these items'),
    'tooltip.singulo.mass_pellet_module.empty': ('ペレットに変える物はない', 'Nothing is converted'),
    'tooltip.singulo.mass_pellet_module.exclusive': ('廃棄フィルターモジュールとは一緒に積めない', 'Cannot be fitted together with a Discard Filter Module'),
    F + 'convert.open': ('質量ペレット変換の設定', 'Mass pellet conversion settings'),
    F + 'convert.blacklist_hint': ('一覧の物を質量ペレットに変える', 'Turns the listed items into Mass Pellets'),
    F + 'convert.blacklist_empty': ('何も変えない', 'Nothing is converted'),
    F + 'convert.whitelist_hint': ('一覧の物だけを残し、ほかは質量ペレットに変える。質量のない物は捨てる。一覧が空の間は何も変えない。',
                                   'Keeps only the listed items and turns the rest into Mass Pellets. Items without mass are thrown away. Nothing is converted while the list is empty.'),
    F + 'convert.whitelist_empty': ('空の間は何も変えない', 'Converts nothing while empty'),
    F + 'open': ('廃棄フィルターの設定', 'Discard filter settings'),
    F + 'back': ('ステーションの画面へ戻る', 'Back to the station'),
    F + 'blacklist': ('ブラックリスト', 'Blacklist'),
    F + 'blacklist_hint': ('一覧の物を捨てる', 'Discards the listed items'),
    F + 'blacklist_empty': ('何も捨てない', 'Nothing is discarded'),
    F + 'whitelist': ('ホワイトリスト', 'Whitelist'),
    F + 'whitelist_hint': ('一覧の物だけを残し、ほかは捨てる。一覧が空の間は何も捨てない。',
                           'Keeps only the listed items and discards the rest. Nothing is discarded while the list is empty.'),
    F + 'whitelist_empty': ('空の間は何も捨てない', 'Discards nothing while empty'),
    F + 'reset': ('初期値', 'Default'),
    F + 'reset_hint': ('丸石や土などの、初めの一覧に戻す', 'Restores the starting list of cobblestone, dirt and similar blocks'),
    F + 'clear': ('全消去', 'Clear'),
    F + 'clear_hint': ('一覧を空にする', 'Empties the list'),
    F + 'confirm': ('もう一度押すと実行する', 'Press again to confirm'),
    F + 'add_hint': ('アイテムを持ってクリックで追加（減らない）', 'Click with an item to add it (not used up)'),
    F + 'shift_hint': ('持ち物はShift＋クリックで追加', 'Shift-click your inventory to add from it'),
    F + 'remove_hint': ('クリックで一覧から外す', 'Click to remove it from the list'),
    'tooltip.singulo.ore_extraction_module': ('地形を残し、鉱石だけを抜き取る。時間は%1$s倍、電力は%2$s倍。',
                                              'Extracts only ores and keeps the terrain. Takes %1$s times the time and %2$s times the power.'),
    'tooltip.singulo.station_module.pit_slot': ('露天採掘ステーションに積む（1台に%s個まで）', 'Fits an Open-Pit Mining Station (up to %s per station)'),
    'tooltip.singulo.station_module.slot': ('建設ステーションか露天採掘ステーションに積む（1台に%s個まで）',
                                            'Fits a Construction Station or an Open-Pit Mining Station (up to %s per station)'),
}

DESC = {
    '露天採掘ステーション': (
        '平らな場所に置き、電力を送る。幅・奥行・深さを決め、地上の枠で範囲を確かめて「採掘開始」を押す。近くのアンドロイドが足場を使い、上から1段ずつ掘る。掘った物は隣の倉庫へ、入らなければ出力枠へ入る。',
        'Place it on level ground and supply power. Set the width, length and depth, check the frame in the world and press Start. '
        'Nearby androids dig one layer at a time from scaffolds. Blocks go to adjacent storage first, then to the output slots.'),
    'アンドロイド無線給電モジュール': (
        '建設ステーションか露天採掘ステーションのモジュール欄に1つ積む。担当中のアンドロイドが充電に戻らず働き続ける。',
        'Fit one in a Construction Station or an Open-Pit Mining Station. Assigned androids keep working without returning to charge.'),
    '採掘速度強化モジュール': (
        '露天採掘ステーションか建設ステーションのモジュール欄に4つまで積む。採掘・整地・解体が速くなり、1回の電力が増える。',
        'Fit up to four in an Open-Pit Mining Station or a Construction Station. Mining, clearing and dismantling get faster and use more power per block.'),
    '反重力モジュール': (
        '露天採掘ステーションのモジュール欄に1つ積む。アンドロイドが浮いて採掘場を飛び回り、足場を組まずに4段ずつ掘る。作業中にも足せるが、外すには先に一時停止か中止をする。',
        'Fit one in an Open-Pit Mining Station. Androids fly around the pit and dig four layers at a time without scaffolds. It can be added while work is running, but pause or cancel first to remove it.'),
    '廃棄フィルターモジュール': (
        '露天採掘ステーションのモジュール欄に1つ積む。丸石・土・深層岩などは、掘ったその場で消える。手に持って右クリックすると設定が開き、捨てる物を並べるブラックリストか、残す物だけを並べるホワイトリストを選べる。',
        'Fit one in an Open-Pit Mining Station. Cobblestone, dirt, deepslate and similar blocks vanish as they are mined. Right-click with it in hand to set a blacklist of items to discard or a whitelist of items to keep.'),
    '鉱石抽出モジュール': (
        '露天採掘ステーションのモジュール欄に1つ積む。アンドロイドは地面を掘らず、範囲の地下にある鉱石だけを地表から抜き取る。跡は周りと同じ石で埋まる。',
        'Fit one in an Open-Pit Mining Station. Androids leave the ground in place and pull only the ores below the area to the surface. The gaps are filled with the surrounding stone.'),
    '質量ペレット変換モジュール': (
        '露天採掘ステーションのモジュール欄に、廃棄フィルターモジュールの代わりに1つ積む。丸石・土・深層岩などが、掘ったその場で質量ペレットに変わる。1個に使う質量は圧縮機と同じ。変える物の選び方は廃棄フィルターと同じで、作るときは材料のフィルターの設定を引き継ぐ。',
        'Fit one in an Open-Pit Mining Station in place of a Discard Filter Module. Cobblestone, dirt, deepslate and similar blocks turn into Mass Pellets as they are mined, with the same mass per pellet as a Compressor. It is set up like the filter, and crafting keeps the settings of the filter used.'),
}

SUMMARY = {
    '露天採掘ステーション': ('アンドロイドが最大80×80マスの露天掘りをする。', 'Androids dig an open pit up to 80×80 blocks.'),
    'アンドロイド無線給電モジュール': ('作業中のアンドロイドを無線で充電する。', 'Charges working androids wirelessly.'),
    '採掘速度強化モジュール': ('アンドロイドの採掘と撤去を速くする。', 'Speeds up mining and removal.'),
    '反重力モジュール': ('足場なしで、飛びながら露天採掘をする。', 'Androids mine the pit in flight, without scaffolds.'),
    '廃棄フィルターモジュール': ('採掘で出る要らない物を捨てる。', 'Throws away unwanted blocks from the pit.'),
    '鉱石抽出モジュール': ('地形を残して鉱石だけを採る。', 'Extracts ores and leaves the terrain in place.'),
    '質量ペレット変換モジュール': ('採掘で出る要らない物を質量ペレットに変える。', 'Turns unwanted blocks from the pit into Mass Pellets.'),
}

GUIDE_PAGE = (
    'open_pit', 'アンドロイドに露天採掘を頼む',
    '1. 露天採掘ステーションを精密組立台で作り、正面を自分に向けて平らな場所に置きます。背面の隣の1マスはアンドロイドの出入り口で、その次のマスから採掘場が始まります。出入り口の真上は空けておいてください。\n'
    '2. 画面で幅・奥行・深さ・段差・位置を決めます。既定の上限は80×80マス（5×5チャンク分）です。地上の琥珀色の枠が範囲、右の図が断面です。枠の中の地形と建物はすべて取り除かれます。足元より高い丘や木も32マス上まで対象です。\n'
    '段差は4マス掘り下げるごとに壁を寄せる幅です。0なら垂直に掘ります。狭い範囲で段差を付けると、決めた深さより先に底が閉じます。\n'
    '3. 電力を送り、隣に倉庫を置いて「採掘開始」を押します。各軸16ブロック以内の、作業を許可した自分のアンドロイドが集まります。既定では1ブロック100 FEです。掘った物は隣の倉庫へ先に入り、残りは出力枠に入ります。どちらも満杯なら空きができるまで待ちます。\n'
    '4. アンドロイドは掘る段の下に仮設足場を張り、上から1段ずつ削ります。地面より高い段にも低い段にも、入口からの昇降路で出入りします。4段ごとに、範囲内の水と溶岩を抜き、外周を丸石で止めます。足場は作業が終わると消えます。収納・機械・岩盤・保護された場所は残します。アンドロイドに採掘アップグレードを積むと、幸運などのエンチャントが効きます。\n'
    '5. 作業中は採掘場と周囲のチャンクを読み込んでおくので、離れても進みます。一時停止・中止・完了の後は、アンドロイドが外へ出てから読み込みを止めます。\n'
    '6. モジュール欄には6つまで積めます。作業中は足すことだけができ、外すときは先に一時停止か中止をします。反重力モジュールを積むと、アンドロイドは足場を使わず、浮いたまま4段ずつ掘ります。廃棄フィルターモジュールは、丸石や土などを収納へ入れずに捨てます。モジュールを手に持って右クリックするか、ステーションの画面の右のタブから設定を開き、捨てる物を並べるブラックリストか、残す物だけを並べるホワイトリストを選びます。廃棄フィルターモジュールから作る質量ペレット変換モジュールは、同じように選んだ物を、捨てる代わりに質量ペレットへ変えます。1個に使う質量は圧縮機と同じで、質量のない物は捨てます。この2つは一緒に積めません。鉱石抽出モジュールは地面を掘らず、範囲の鉱石だけを地表から抜き取ります。1個に4倍の時間と10倍の電力を使います。この4つは露天採掘ステーション専用です。\n'
    '7. 無線給電モジュールがあると、アンドロイドが充電に戻らず働き続けます。ない場合は、充電が1割を切ったアンドロイドから外へ出て充電し、半分以上たまると呼び戻されます。採掘速度強化モジュールは1つにつき速度が50%、1ブロックの電力が25%増えます。この2つは建設ステーションにも積めます。建設では、無線給電は作業中のアンドロイドを充電し、速度強化は整地と解体に効きます。',
    'Open-pit mining with androids',
    '1. Craft an Open-Pit Mining Station at a Precision Assembler and place it on level ground facing you. Androids use the first block behind it as their gate. The pit starts at the second block. Keep the air above the gate clear.\n'
    '2. Set the width, length, depth, step and shift on the screen. The default limit is 80×80 blocks, the size of 5×5 chunks. The amber frame in the world marks the area and the diagram shows a cross-section. All terrain and builds inside the frame are removed, including hills and trees up to 32 blocks above the floor.\n'
    'Step sets how far the walls move inward every 4 layers. Use 0 for vertical walls. In a narrow pit, stepped walls can meet before the chosen depth.\n'
    '3. Supply power, place storage next to the station and press Start. Your androids within 16 blocks on each axis join in if work is enabled. Each block costs 100 FE by default. Mined blocks go to adjacent storage first, then to the output slots. If both are full, androids wait for space.\n'
    '4. Androids lay temporary scaffolds under the layer they are working on and remove the ground one layer at a time. A lift from the gate takes them to layers above or below the ground. Every 4 layers, the station drains water and lava inside the area and seals the edge with cobblestone. The scaffolds disappear when the work ends. Containers, machines, bedrock and protected blocks are left in place. A Mining Upgrade on an android applies its enchantments, such as Fortune.\n'
    '5. The pit and the surrounding chunks stay loaded while work is running, so it continues when you leave. After a pause, cancel or finish, the chunks are released once the androids have left the pit.\n'
    '6. The station holds up to 6 modules. While work is running you can add modules but not remove them, so pause or cancel first. With an Antigravity Module, androids skip the scaffolds and dig four layers at a time in flight. A Discard Filter Module throws away cobblestone, dirt and similar blocks instead of storing them. Right-click with the module in hand, or use the tab on the right of the station screen, to open its settings. Choose a blacklist of items to discard or a whitelist of the only items to keep. A Mass Pellet Conversion Module is crafted from a Discard Filter Module and set up the same way, but it turns the unwanted items into Mass Pellets. It uses as much mass per pellet as a Compressor, and items without mass are thrown away. A station holds only one of these two. An Ore Extraction Module leaves the ground in place and pulls only the ores to the surface, using 4 times the time and 10 times the power for each. These four modules only fit an Open-Pit Mining Station.\n'
    '7. With a Wireless Power Module, androids keep working without returning to charge. Without one, androids leave to recharge below 10 percent and are called back once they reach 50 percent. Each Mining Speed Module makes work 50 percent faster and raises the power per block by 25 percent. These two modules also fit a Construction Station. There, wireless power charges the crew during the job and the speed bonus applies to clearing and dismantling.',
)
