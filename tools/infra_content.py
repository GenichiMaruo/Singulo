"""0.26.0 Phase 5: 拠点の物理インフラ・待機ドック・連動装飾（重力リフトほか）。

ID・レシピ・説明・画面の文言・ハンドブックのページ。立体モデルと絵は infra_models.py。
"""

IDS = {
    # 置いた面の向きへ光の昇降路を伸ばし、プレイヤー・アンドロイド・アイテムを運ぶ（gravity/GravityLiftBlock.java）
    '重力リフト': ('gravity_lift', 'Gravity Lift', 'machine'),
    # 紐づけた護衛アンドロイドが、手の空いたときに戻って充電しながら待つ台（android/StandbyDockBlock.java）
    'アンドロイド待機ドック': ('standby_dock', 'Android Standby Dock', 'machine'),
    # 付けた先の装置の様子を色と明滅で示す壁掛け表示灯（monitor/StatusLampBlock.java）
    '状態表示灯': ('status_lamp', 'Status Lamp', 'lab'),
    # 短い名前と付けた先の装置の様子を空間表示するホログラム看板（monitor/HoloSignBlock.java）
    'ホログラム看板': ('holo_sign', 'Hologram Sign', 'lab'),
}

# 重力リフトの数（gravity/GravityLiftBlockEntity.java と同じ）
LIFT_LENGTH, LIFT_IDLE_FE, LIFT_CARRY_FE = 32, 20, 80


def recipes(R, shaped):
    # 重力リフト: 上に無重力ブロックの光の口とガラスの覆い、まん中に向きを決める超伝導コイル2つとエンダーパールの芯、下は鋼板と基礎回路の台
    R('重力リフト', 3, '作業台', {'ガラス': 2, '無重力ブロック': 1, '超伝導コイル': 2, 'エンダーパール': 1, '鋼板': 2, '基礎回路': 1},
      cat='machine', note='置いた面の向きへ光の昇降路を伸ばし、中のプレイヤー・アンドロイド・アイテムを運ぶ')
    # アンドロイド待機ドック: 上にアンドロイドが立つホワイトパネルの台、まん中に充電の超伝導コイル2つと基礎回路、下は鋼板の台
    R('アンドロイド待機ドック', 2, '作業台', {'ホワイトパネル': 3, '超伝導コイル': 2, '基礎回路': 1, '鋼板': 3},
      cat='machine', note='紐づけた護衛アンドロイドが、手の空いたときに戻って充電しながら待つ')
    # 状態表示灯: 上に光のドームのガラス、左右に信号のレッドストーン、まん中に基礎回路、下に鋼板の台
    R('状態表示灯', 1, '作業台', {'ガラス': 1, 'レッドストーン': 2, '基礎回路': 1, '鋼板': 1}, out=2,
      cat='part', note='付けた先の装置の様子を色と明滅で示し、コンパレーターへ状態を出す')
    # ホログラム看板: 上に映す窓のガラス、まん中にホロ投影機、下に鋼板の枠と基礎回路
    R('ホログラム看板', 1, '作業台', {'ガラス': 3, 'ホロ投影機': 1, '鋼板': 2, '基礎回路': 1}, out=2,
      cat='part', note='短い名前と付けた先の装置の様子を前の空中に映す')
    shaped['アンドロイド待機ドック'] = (('WWW', 'CBC', 'SSS'), {'W': 'ホワイトパネル', 'C': '超伝導コイル', 'B': '基礎回路', 'S': '鋼板'})
    shaped['重力リフト'] = (('GZG', 'CEC', 'SBS'), {'G': 'ガラス', 'Z': '無重力ブロック', 'C': '超伝導コイル', 'E': 'エンダーパール',
                                                  'S': '鋼板', 'B': '基礎回路'})
    shaped['状態表示灯'] = ((' G ', 'RKR', ' S '), {'G': 'ガラス', 'R': 'レッドストーン', 'K': '基礎回路', 'S': '鋼板'})
    shaped['ホログラム看板'] = (('GGG', ' H ', 'SKS'), {'G': 'ガラス', 'H': 'ホロ投影機', 'S': '鋼板', 'K': '基礎回路'})


DESC = {
    '重力リフト': (
        f'置いた面の向きへ、ふさがれていないところまで（最大{LIFT_LENGTH}ブロック）光の昇降路を伸ばし、中のプレイヤー・アンドロイド・アイテムを運ぶ。'
        f'素手で使うと流れの向き（台から離れる・台へ近づく）を切り替え、壁に付けた横向きのリフトはスニークして使うと斜め上へ傾ける。'
        f'横向き・斜めの道は高さ2ブロックの空きが要る。運んでいるあいだは落下ダメージを受けず、出口の手前でゆっくりになる。'
        f'スニークすると道の中で止まる。電力は道を出しているあいだ{LIFT_IDLE_FE} FE/t、運ぶもの1つにつき{LIFT_CARRY_FE} FE/t。'
        f'レッドストーンの信号で止まる。',
        f'Projects a light shaft from the face it is placed on, up to {LIFT_LENGTH} blocks or the first obstruction, and carries '
        f'players, androids and items inside. Use it empty-handed to switch the flow (away from or toward the lift); sneak-use a '
        f'wall-mounted lift to angle it 45 degrees upward. Sideways and angled shafts need two blocks of headroom. Riders take no '
        f'fall damage and slow down before the exit. Sneak to hold still inside the shaft. Uses {LIFT_IDLE_FE} FE/t while the shaft '
        f'is on, plus {LIFT_CARRY_FE} FE/t per rider. A redstone signal stops it.'),
}

DESC['アンドロイド待機ドック'] = (
    '素手で使うと、近く（16ブロック）にいる自分の護衛アンドロイドのうち、まだどのドックにも紐づいていない、いちばん近い1体と紐づける。'
    '持ち場で待つ護衛は、戦っていない・仕事がない・充電や修理に戻っていないときにドックへ戻り、台の上で前を向いて立って待つ。'
    'ドックに電力があれば、組立ステーションの半分の速さで充電する。敵が来ればすぐに戦いに出る。持ち場（ステーション）の守る範囲の外のドックへは戻らない。'
    '紐づいていれば、使うと様子を知らせ、スニークして使うと紐づけを外す。壊しても外れる。',
    'Use it empty-handed to link the nearest of your own guard androids within 16 blocks that is not linked to another dock. '
    'A guard holding its post returns to the dock whenever it is not fighting, working or going back to recharge or repair, and '
    'stands on the dock facing forward. With power, the dock charges it at half the speed of an Assembly Station. It leaves at '
    'once when enemies come, and ignores docks outside the guard range of its station. Use a linked dock to check on it; '
    'sneak-use to unlink. Breaking the dock also unlinks it.')

DESC['状態表示灯'] = (
    '機械・誘引ビーコン・制御ターミナル・マルチブロックのコントローラーや搬入出ポートの壁や上面に付ける表示灯。'
    '付けた先の装置の様子を1秒ごとに読み、色と明滅で知らせる: 稼働は緑、待機は琥珀のゆっくりした明滅、電源停止は暗い赤、'
    '警告（電力不足・満杯・未形成・ビーコンの耐久の危険など）は赤の速い点滅。装置でない場所では消える。'
    'コンパレーターへ状態の番号（なし0・停止1・待機2・稼働3・警告4）を出す。',
    'A wall- or face-mounted indicator lamp for machines, Lure Beacons, Factory Controllers and multiblock controllers or ports. '
    'It polls the attached block every second and shows its state by color and blink: green when running, slow-pulsing amber '
    'when idle, dim red when powered off, and fast-blinking red on warnings (no power, full, unformed or low beacon integrity). '
    'Stays dark when not attached to a reporting device. Outputs its state to a comparator (0 none, 1 off, 2 idle, 3 run, 4 warn).')

DESC['ホログラム看板'] = (
    '壁や装置の側面に取り付け、短い名前と付けた先の装置の様子を前の空中に映す看板。'
    '金床で名前を付けたアイテムを持って使うと、その名前を書く（アイテムは減らない、32文字まで）。'
    '素手で使うと表示（名前だけ・名前と様子・名前と様子と数値）を切り替え、スニークして素手で使うと名前を消す。',
    'Mounts on a wall or machine face and projects a short label along with the attached device status into the air in front of it. '
    'Use it with any item renamed in an anvil to set the label (up to 32 characters; the item is not consumed). '
    'Use it empty-handed to cycle display modes (label only, status, or status with power/progress); sneak-use empty-handed to clear the label.')

SUMMARY = {
    '重力リフト': ('光の昇降路で、人・アンドロイド・アイテムを運ぶ。', 'Carries players, androids and items along a light shaft.'),
    'アンドロイド待機ドック': ('護衛アンドロイドが戻って、充電しながら待つ台。', 'A pedestal where a guard android waits and recharges.'),
    '状態表示灯': ('付けた先の装置の状態を色と明滅で示す表示灯。', 'Shows an attached machine\'s status with color and blinking.'),
    'ホログラム看板': ('短い名前と装置の様子を空間表示する看板。', 'Projects a short label and attached machine status in midair.'),
}

UI = {
    'message.singulo.gravity_lift.away': ('流れ: 台から離れる向き', 'Flow: away from the lift'),
    'message.singulo.gravity_lift.toward': ('流れ: 台へ近づく向き', 'Flow: toward the lift'),
    'message.singulo.gravity_lift.angled': ('斜め上（45度）へ傾けた', 'Angled 45 degrees upward'),
    'message.singulo.gravity_lift.straight': ('まっすぐに戻した', 'Straightened'),
    'message.singulo.gravity_lift.vertical': ('上下向きのリフトは傾けられない', 'Upright lifts cannot be angled'),
    'gui.singulo.gravity_lift.report': ('昇降路 %s ブロック・運搬中 %s', 'Shaft %s blocks, carrying %s'),
    # アンドロイド待機ドック（android/StandbyDockBlock.java）
    'message.singulo.standby_dock.linked': ('%s と紐づけた', 'Linked with %s'),
    'message.singulo.standby_dock.unlinked': ('紐づけを外した', 'Unlinked'),
    'message.singulo.standby_dock.none': ('近く（%s ブロック）に、紐づけられる自分の護衛アンドロイドがいない',
                                        'None of your guard androids within %s blocks can be linked'),
    'message.singulo.standby_dock.docked': ('%s がドックで待機している', '%s is waiting on the dock'),
    'message.singulo.standby_dock.away': ('%s と紐づいている（今はドックにいない）', 'Linked with %s (not on the dock now)'),
    'message.singulo.standby_dock.far': ('紐づけたアンドロイド（近くにいない）', 'the linked android (not nearby)'),
    'gui.singulo.standby_dock.report.free': ('紐づいていない', 'Not linked'),
    'gui.singulo.standby_dock.report.docked': ('待機中', 'Waiting on the dock'),
    'gui.singulo.standby_dock.report.away': ('不在', 'Away'),
    # 状態表示灯・ホログラム看板（monitor/StatusLampBlock.java, HoloSignBlock.java）
    'gui.singulo.status_lamp.none': ('未接続', 'Unlinked'),
    'gui.singulo.status_lamp.run': ('稼働', 'Running'),
    'gui.singulo.status_lamp.idle': ('待機', 'Idle'),
    'gui.singulo.status_lamp.stop': ('停止', 'Stopped'),
    'gui.singulo.status_lamp.warn': ('警告', 'Warning'),
    'gui.singulo.holo_sign.mode.0': ('名前のみ', 'Label only'),
    'gui.singulo.holo_sign.mode.1': ('名前と状態', 'Label & status'),
    'gui.singulo.holo_sign.mode.2': ('名前・状態・数値', 'Label, status & values'),
    'message.singulo.holo_sign.text': ('ホログラム看板の文字を設定: %s', 'Hologram sign label set: %s'),
    'message.singulo.holo_sign.cleared': ('ホログラム看板の文字を消した', 'Hologram sign label cleared'),
    'message.singulo.holo_sign.mode': ('表示モード: %s', 'Display mode: %s'),
}

# ハンドブックの「電力と輸送」の章に足すページ（tools/guide.py が読む）
LIFT_PAGE = (
    'lift', '重力リフト',
    '重力リフトは、置いた面の向きへ光の昇降路を伸ばします。床に置けば上へ、天井に付ければ下へ、壁に付ければ横へ伸び、'
    'ふさがれていないところまで（最大32ブロック）届きます。中に入ったプレイヤーやアイテムを流れの向きへ運び、出口の手前でゆっくりになります。\n'
    '素手で使うと流れの向き（台から離れる・台へ近づく）を切り替えます。壁のリフトはスニークして使うと斜め上（45度）へ傾き、坂道のように運びます。'
    '横向き・斜めの道は、高さ2ブロックの空きが要ります。\n'
    '運んでいるあいだは落下ダメージを受けません。スニークすると道の中で止まります。電力は道を出しているあいだ20 FE/t、運ぶもの1つにつき80 FE/t。'
    'レッドストーンの信号で止められます。',
    'Gravity Lift',
    'The Gravity Lift projects a light shaft from the face it is placed on: up from a floor, down from a ceiling or sideways from '
    'a wall, up to 32 blocks or the first obstruction. It carries players and items inside along the flow and slows '
    'them before the exit.\n'
    'Use it empty-handed to switch the flow (away from or toward the lift). Sneak-use a wall lift to angle it 45 degrees upward '
    'like a ramp. Sideways and angled shafts need two blocks of headroom.\n'
    'Riders take no fall damage. Sneak to hold still inside the shaft. It uses 20 FE/t while the shaft is on, plus 80 FE/t per '
    'rider. A redstone signal stops it.',
)

# ハンドブックの「アンドロイド」の章に足すページ
DOCK_PAGE = (
    'standby_dock', '待機ドック',
    'アンドロイド待機ドックを素手で使うと、近く（16ブロック）にいる自分の護衛のうち、まだどのドックにも紐づいていない、いちばん近い1体と紐づけます。\n'
    '持ち場で待つ護衛は、戦っていない・仕事がない・充電や修理に戻っていないとき、ドックへ戻って台の上で前を向いて立ちます。'
    'ドックに電力をつなぐと、待っているあいだ組立ステーションの半分の速さで充電します。敵が来ればすぐに戦いに出て、終わればまた戻ります。'
    'ステーションの守る範囲の外のドックへは戻りません。\n'
    '紐づいたドックを使うと様子がわかり、スニークして使うと紐づけを外します。飾った部屋の真ん中に置けば、展示台のように映えます。',
    'Standby dock',
    'Use an Android Standby Dock empty-handed to link the nearest of your own guards within 16 blocks that is not linked to another '
    'dock.\n'
    'A guard holding its post walks back to the dock whenever it is not fighting, working or going back to recharge or repair, and '
    'stands on it facing forward. Connect power to the dock to charge the guard at half the speed of an Assembly Station while it '
    'waits. It leaves at once when enemies come and returns when the fight is over. It ignores docks outside the guard range of '
    'its station.\n'
    'Use a linked dock to check on it; sneak-use to unlink. Placed in a decorated room, it doubles as a display stand.',
)

# ハンドブックの「電力と輸送」の章に足すページ（状態表示灯・ホログラム看板）
DISPLAY_PAGE = (
    'status_display', '状態表示灯とホログラム看板',
    '状態表示灯を機械・誘引ビーコン・制御ターミナル・マルチブロックのコントローラーや搬入出ポートに取り付けると、'
    '1秒ごとに状態を読み取って色と明滅で知らせます。稼働は緑、待機は琥珀のゆっくりした明滅、電源停止は暗い赤、'
    '電力不足・満杯・未形成・ビーコンの耐久低下などの警告は赤の速い点滅になります。コンパレーターをつなぐと状態の番号（なし0・停止1・待機2・稼働3・警告4）を出力します。\n'
    'ホログラム看板は壁や装置の側面に付け、前の空中に名前と装置の様子を浮かべて表示します。金床で名前を付けたアイテムを持って使うと'
    'その名前を看板へ写せます（アイテムは消費しません）。素手で使うと「名前のみ」「名前と状態」「名前・状態・数値（蓄電・進み具合）」を切り替え、'
    'スニークして素手で使うと名前を消します。',
    'Status Lamps & Hologram Signs',
    'Attach a Status Lamp to a machine, Lure Beacon, Factory Controller, or multiblock controller/port to see its status at a glance: '
    'green when running, slow-pulsing amber when idle, dim red when switched off, and fast-blinking red on warnings (no power, full, '
    'unformed or low beacon integrity). A comparator reads the state as a signal strength (0 none, 1 off, 2 idle, 3 run, 4 warn).\n'
    'A Hologram Sign mounts on a wall or machine side and projects a label and live status in front of it. Use any item renamed in an '
    'anvil on the sign to copy its name (the item is kept). Use empty-handed to cycle between label only, label & status, and label with '
    'power/progress percentages; sneak-use empty-handed to clear the label.',
)
