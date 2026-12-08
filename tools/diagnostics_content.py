"""0.26.0 Phase 3: 工場モニターの記録と異常の信号の文言とハンドブックのページ。"""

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
}

# ハンドブックの「電力と輸送」の章に足すページ（tools/guide.py が読む）
GUIDE_PAGE = (
    'diagnostics', '工場の見張りと診断',
    '・机のモニター: 使うと工場モニターが開きます（まわり16ブロック、そばのサーバーラック1台ごとに8広がる。4台まで）。プレイヤーが置いた・使ったモニターは、'
    '5秒ごとに発電・消費・蓄電と困りごと（止まっている装置・困っているドローン・電力不足）を記録し、6分ぶん残します。画面の「記録」でグラフを見られます。\n'
    '・困りごとがあると、モニターはまわりへレッドストーン信号（15）を出し、コンパレーターには困りごとの数（15まで）を出します。警報のランプや、'
    '制御ターミナルのプログラムにつなげます。研究所に残されたモニターは、使うまで記録しません。',
    'Monitoring and Diagnostics',
    '- Desk Monitor: use it to open the Factory Monitor (16 blocks around, plus 8 for each Server Rack beside it, up to 4). A monitor a player '
    'placed or used records generation, use, storage and problems (stalled machines, drones in trouble, power shortage) every 5 seconds and '
    'keeps 6 minutes of them. Open History on its screen to see the graph.\n'
    '- While there are problems, the monitor emits a redstone signal (15) around it and gives comparators the number of problems (up to 15). '
    'Wire it to an alarm lamp or a Factory Controller program. Monitors left in laboratories do not record until used.',
)
