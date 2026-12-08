"""0.26.0 Phase 3: 工場モニターの記録と異常の信号、測量メガネの診断の表示の文言とハンドブックのページ。"""

UI = {
    # 工場モニターの記録（monitor/FactoryMonitorBlockEntity.java・client/FactoryMonitorScreen.java）
    'gui.singulo.monitor.tab.list': ('一覧', 'List'),
    'gui.singulo.monitor.tab.graph': ('記録', 'History'),
    'gui.singulo.monitor.tab.tip': ('モニターは %s 秒ごとに電力と困りごとを記録し、%s 分ぶん残す（プレイヤーが置いた・使ったモニターだけ）',
                                    'The monitor records power and problems every %s s and keeps %s min of them (only monitors a player placed or used)'),
    'gui.singulo.monitor.history.empty': ('記録はまだない', 'Nothing recorded yet'),
    'gui.singulo.monitor.history.now': ('今', 'Now'),
    'gui.singulo.monitor.history.ago': ('%s 秒前', '%s s ago'),
    'gui.singulo.monitor.history.problems': ('止まった装置 %s・困っているドローン %s', 'Stalled machines: %s, drones in trouble: %s'),
    'gui.singulo.monitor.history.problems.label': ('困りごと', 'Problems'),
    'gui.singulo.monitor.history.shortage': ('電力不足（消費が発電を上回り、蓄電が1割を切った）',
                                             'Power shortage (using more than generated, under a tenth stored)'),
    # 測量メガネの診断の表示（android/work/SurveyGlassesItem.java・client/DiagnosticsRenderer.java）
    'key.singulo.survey_mode': ('測量メガネの表示を切り替え', 'Cycle Survey Glasses view'),
    'tooltip.singulo.survey_glasses.mode': ('表示: %s', 'View: %s'),
    'gui.singulo.glasses.mode': ('表示: %s', 'View: %s'),
    'gui.singulo.glasses.mode.now': ('測量メガネ: %s', 'Survey Glasses: %s'),
    'gui.singulo.glasses.mode.not_worn': ('測量メガネを掛けていない', 'You are not wearing Survey Glasses'),
    'gui.singulo.glasses.mode.0': ('標準', 'Standard'),
    'gui.singulo.glasses.mode.1': ('ドローン', 'Drones'),
    'gui.singulo.glasses.mode.2': ('パイプ', 'Pipes'),
    'gui.singulo.glasses.mode.3': ('防衛', 'Defense'),
    'gui.singulo.glasses.mode.4': ('シールド', 'Shield'),
    'gui.singulo.glasses.mode.0.hint': ('手に持ったカードの場所、アンドロイドの作業の印、近くのパイプの流れ',
                                        'Places on the cards in your hands, android work icons and nearby pipe flow'),
    'gui.singulo.glasses.mode.1.hint': ('飛んでいるドローンから行き先へ線（道が見つからないものは赤）、ステーションへ薄い線',
                                        'Lines from flying drones to where they are heading (red if they cannot find a path) and faint lines to their station'),
    'gui.singulo.glasses.mode.2.hint': ('48ブロックまでのパイプの流れと、詰まったパイプから立つ琥珀の光の柱',
                                        'Pipe flow up to 48 blocks away, with amber pillars over clogged pipes'),
    'gui.singulo.glasses.mode.3.hint': ('誘引ビーコンの過密を数える範囲の輪と、その中の防衛設備（種類の色。電力のないものは暗い）',
                                        'The ring where a Lure Beacon counts defense crowding, and the devices inside it (colored by kind, dim without power)'),
    'gui.singulo.glasses.mode.4.hint': ('動いているシールドの境目（足もとと頭の高さの輪）と、守りの中か外か',
                                        'The edge of active shields (rings at foot and head height) and whether you are inside'),
    'gui.singulo.glasses.drones': ('ドローン %s 機（道が見つからない %s）', '%s drones (%s cannot find a path)'),
    'gui.singulo.glasses.defense.none': ('近くに誘引ビーコンはない', 'No Lure Beacon nearby'),
    'gui.singulo.glasses.defense.active': ('防衛中: 過密を数える範囲 %s ブロック（段階 %s）', 'Under attack: crowding counted within %s blocks (stage %s)'),
    'gui.singulo.glasses.defense.idle': ('待機中: 防衛戦の間、%s ブロックの中を数える（段階 %s）', 'Idle: during a defense, counts within %s blocks (stage %s)'),
    'gui.singulo.glasses.defense.kind': ('%s: 電力あり %s / %s 台（割増なし %s）', '%s: %s powered of %s (%s without surcharge)'),
    'gui.singulo.glasses.defense.kind.turret': ('砲台', 'Turrets'),
    'gui.singulo.glasses.defense.kind.jammer': ('ジャマー', 'Jammers'),
    'gui.singulo.glasses.defense.kind.anti_air': ('対空', 'Anti-air'),
    'gui.singulo.glasses.shield.none': ('近くに動いているシールドはない', 'No active shield nearby'),
    'gui.singulo.glasses.shield.inside': ('シールドの中: 境目まで %s ブロック（半径 %s）', 'Inside a shield: %s blocks to the edge (radius %s)'),
    'gui.singulo.glasses.shield.outside': ('シールドの外: 境目まで %s ブロック（半径 %s）', 'Outside shields: %s blocks to the nearest edge (radius %s)'),
}

# ハンドブックの「電力と輸送」の章に足すページ（tools/guide.py が読む）
GUIDE_PAGE = (
    'diagnostics', '工場の見張りと診断',
    '・机のモニター: 使うと工場モニターが開きます（まわり16ブロック、そばのサーバーラック1台ごとに8広がる。4台まで）。プレイヤーが置いた・使ったモニターは、'
    '5秒ごとに発電・消費・蓄電と困りごと（止まっている装置・困っているドローン・電力不足）を記録し、6分ぶん残します。画面の「記録」でグラフを見られます。\n'
    '・困りごとがあると、モニターはまわりへレッドストーン信号（15）を出し、コンパレーターには困りごとの数（15まで）を出します。警報のランプや、'
    '制御ターミナルのプログラムにつなげます。研究所に残されたモニターは、使うまで記録しません。\n'
    '・測量メガネの表示: 持ってスニークして使う画面か、掛けたまま N キー（操作の設定で変えられる）で切り替えます。\n'
    '　標準: 手に持ったカードの場所・作業の印・近くのパイプ。\n'
    '　ドローン: 飛んでいるドローンから行き先へ線（道が見つからないものは赤）と、ステーションへの薄い線。\n'
    '　パイプ: 48ブロックまでの流れと、詰まったパイプから立つ琥珀の光の柱。\n'
    '　防衛: 誘引ビーコンのまわり134ブロックの、過密を数える輪と、その中の設備。左上に種類ごとの電力のある台数と割増なしの数。\n'
    '　シールド: 動いているシールドの境目の輪と、守りの中か外か。\n'
    '表示は手元の世界で分かることだけを使い、サーバーへ余分なやりとりをしません。',
    'Monitoring and Diagnostics',
    '- Desk Monitor: use it to open the Factory Monitor (16 blocks around, plus 8 for each Server Rack beside it, up to 4). A monitor a player '
    'placed or used records generation, use, storage and problems (stalled machines, drones in trouble, power shortage) every 5 seconds and '
    'keeps 6 minutes of them. Open History on its screen to see the graph.\n'
    '- While there are problems, the monitor emits a redstone signal (15) around it and gives comparators the number of problems (up to 15). '
    'Wire it to an alarm lamp or a Factory Controller program. Monitors left in laboratories do not record until used.\n'
    '- Survey Glasses views: switch them on the screen opened by sneak-using the glasses in hand, or with the N key while wearing them '
    '(rebind it in Controls).\n'
    '  Standard: places on the cards in your hands, work icons and nearby pipes.\n'
    '  Drones: lines from flying drones to where they are heading (red if they cannot find a path) and faint lines to their station.\n'
    '  Pipes: flow up to 48 blocks away, with amber pillars over clogged pipes.\n'
    '  Defense: the 134-block ring around a Lure Beacon where defense crowding is counted, and the devices inside it. The top left lists '
    'powered devices of each kind and how many are allowed without a surcharge.\n'
    '  Shield: rings at the edge of active shields and whether you are inside.\n'
    'Views use only what your client already knows and send nothing extra to the server.',
)
