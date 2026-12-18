"""0.29.0 設置型ブラックホール爆弾。"""

IDS = {'設置型ブラックホール爆弾': ('black_hole_charge', 'Black Hole Charge', 'machine')}

# まん中の重力場安定化ユニットが、4つの爆弾を1つにまとめる。爆弾どうしの間を閉じ込め環で仕切り、外側をコラプサーとニホニウムの殻で覆う。下の2つの演算部で起爆する。
DIAGRAMS = {'black_hole_charge': '.FCF./FABAF/CBDBC/FABAF/.ECE.'}


def recipes(R):
    R('設置型ブラックホール爆弾', 5, '精密組立台', {'ブラックホール爆弾': 4, '磁気閉じ込め環': 4, 'コラプサー・インゴット': 4, '重力場安定化ユニット': 1,
                                           '量子演算モジュール': 2, 'ニホニウム板': 6}, t=30, fe=200_000, cat='machine',
      note='床・壁・天井に貼り付ける。秒数を決めて、画面のボタンかレッドストーン信号で起爆する。質量ペレットを入れるほど強い')


P = 'gui.singulo.black_hole_charge.'
UI = {
    P + 'status.idle': ('待機中', 'Idle'),
    P + 'status.armed': ('秒読み中', 'Armed'),
    P + 'pellets': ('質量ペレット %1$s / %2$s', 'Mass Pellets: %1$s / %2$s'),
    P + 'pellets_hint': ('入れるほど威力と範囲が上がる。空でも起爆できる。', 'More pellets raise the power and range. Works empty too.'),
    P + 'locked_hint': ('秒読み中は変えられない。解除してから変える。', 'Cannot be changed during the countdown. Disarm first.'),
    P + 'swallow': ('地形を飲み込む半径 %sブロック', 'Swallows terrain within %s blocks'),
    P + 'blast': ('消失後の爆発で地形が崩れる半径 %sブロック', 'The final blast breaks terrain within %s blocks'),
    P + 'harm': ('爆発のダメージが届く半径 %sブロック', 'The final blast deals damage within %s blocks'),
    P + 'erase': ('半径%sブロックのエンティティをすべて消す', 'Erases every entity within %s blocks'),
    P + 'erase_hint': ('あなたも、味方のアンドロイドも、落ちているアイテムも消える。', 'That includes you, your androids and dropped items.'),
    P + 'timer': ('起爆までの時間', 'Countdown'),
    P + 'timer_hint': ('0秒～5分。ホイールで1秒、Shift＋ホイールで10秒ずつ変える。', '0 seconds to 5 minutes. Scroll for 1 second, Shift-scroll for 10.'),
    P + 'detonate': ('起爆', 'Detonate'),
    P + 'confirm': ('もう一度押すと開始', 'Press again to arm'),
    P + 'detonate_hint': ('秒読みを始める。レッドストーン信号が入ったときも始まる。', 'Starts the countdown. A redstone signal starts it too.'),
    P + 'disarm': ('解除', 'Disarm'),
    P + 'disarm_hint': ('秒読みを止める。壊して回収しても止まる。', 'Stops the countdown. Breaking the charge stops it too.'),
    P + 'silent': ('警告を隠す', 'Hide warnings'),
    P + 'silent_hint': ('音と、ブロックの外に出る光（赤い範囲など）を出さない。本体の光と残り時間は表示する。',
                        'No sounds, and no light outside the block such as the red sphere. The glow of the bomb and the timer still show.'),
    P + 'guarded': ('持ち主専用', 'Owner only'),
    P + 'guarded_hint': ('置いた人だけが操作と解除をできる。ほかの人が壊すと、その場で起爆する。',
                         'Only the player who placed it can use or disarm it. If anyone else breaks it, it detonates at once.'),
    P + 'guarded_owner': ('この設定は、置いた人だけが変えられる。', 'Only the player who placed it can change this setting.'),
    'message.singulo.black_hole_charge.locked': ('この爆弾は持ち主だけが操作できます。壊すと起爆します。',
                                                 'Only the owner can use this charge. Breaking it sets it off.'),
    'tooltip.singulo.black_hole_charge.loaded': ('質量ペレット %1$s個・起爆まで%2$s秒', 'Mass Pellets: %1$s, countdown: %2$s s'),
}

DESC = {'設置型ブラックホール爆弾': (
    '床・壁・天井に貼り付く爆弾。右クリックで画面を開き、質量ペレットと秒数を決めて起爆する。レッドストーン信号でも起爆する。範囲の中のエンティティは、倒れずにそのまま消える。',
    'Sticks to floors, walls and ceilings. Open it to load Mass Pellets and set the countdown, then detonate it by button or redstone. Every entity in range is erased outright.')}

SUMMARY = {'設置型ブラックホール爆弾': (
    '秒読みのあとに大きなブラックホールを開き、最後に爆発する。', 'Opens a large black hole after a countdown, then explodes.')}

GUIDE_PAGE = (
    'black_hole_charge', '設置型ブラックホール爆弾',
    '1. 床・壁・天井の、貼り付けたい面を右クリックして置きます。置いた爆弾を右クリックすると画面が開きます。\n'
    '2. 質量ペレットを64個まで入れます。入れるほど強くなります。空なら地形を飲み込む半径は4ブロック、エンティティを消す半径は10ブロックです。64個ならそれぞれ32ブロックと40ブロックになり、最後の爆発は56ブロック先の地形まで崩します。\n'
    '3. 起爆までの秒数を0秒から5分の間で決め、「起爆」を2回押します。レッドストーン信号が入ったときも、同じ秒数で秒読みが始まります。置いた時点で信号が出ている場所では始まりません。\n'
    '4. 秒読みの間、消える範囲が赤い光の球で表示されます。範囲の外へ離れてください。止めるには画面の「解除」を押すか、爆弾を壊して回収します。\n'
    '「起爆」の右の2つの小さなボタンで、設定を変えられます。「警告を隠す」にすると、秒読みの音も赤い球も出ません。本体の光と残り時間は出ます。「持ち主専用」にすると、置いた人だけが画面を開いて解除でき、ほかの人が壊すとその場で起爆します。\n'
    '5. 時間になるとブラックホールが開き、地形と周りのエンティティを飲み込みます。ブラックホールが消えると爆発し、さらに外側の地形を崩してダメージを与えます。飲み込んだ物と崩れたブロックは戻りません。チェストや機械は中身ごと消えます。岩盤など、プレイヤーが壊せないブロックは残ります。\n'
    '範囲の中のエンティティは、死なない設定のものも含めてすべて消えます。クリエイティブとスペクテイターのプレイヤーは消えません。\n'
    '強い相手の中には、開く直前のブラックホールを遠くへ弾き飛ばすものもいます。飛んだ先で開くので、そうした相手には自分の拠点の近くで使わないでください。',
    'Black Hole Charge',
    '1. Use the charge on a floor, wall or ceiling to stick it there. Use the placed charge to open its screen.\n'
    '2. Load up to 64 Mass Pellets. More pellets make it stronger. An empty charge swallows terrain within 4 blocks and erases entities within 10 blocks. With 64 pellets, these grow to 32 and 40 blocks, and the final explosion breaks terrain up to 56 blocks away.\n'
    '3. Set the countdown between 0 seconds and 5 minutes and press Detonate twice. A redstone signal starts the same countdown. A charge placed next to a signal that is already on does not start.\n'
    '4. During the countdown, a red sphere marks the area that will be erased. Move outside it. To stop, press Disarm or break the charge and pick it up.\n'
    'Two small buttons next to Detonate change how it behaves. Hide warnings turns off the countdown sounds and the red sphere. The glow of the bomb and the timer still show. Owner only lets nobody but the player who placed it open the screen or disarm it, and it detonates at once if anyone else breaks it.\n'
    '5. When time runs out, a black hole opens and swallows terrain and nearby entities. It then collapses in an explosion that breaks terrain further out and deals damage. Nothing swallowed or broken comes back. Chests and machines disappear along with their contents. Unbreakable blocks such as bedrock remain.\n'
    'Every entity in range is erased, even ones that cannot be killed. Players in Creative or Spectator mode are safe.\n'
    'Some powerful foes can fling the black hole far away just before it opens. It opens where it lands, so do not use it on them near your base.',
)
