"""0.26.0 Phase 5: 拠点の物理インフラ・待機ドック・連動装飾（重力リフトほか）。

ID・レシピ・説明・画面の文言・ハンドブックのページ。立体モデルと絵は infra_models.py。
"""

IDS = {
    # 置いた面の向きへ光の昇降路を伸ばし、プレイヤー・アンドロイド・アイテムを運ぶ（gravity/GravityLiftBlock.java）
    '重力リフト': ('gravity_lift', 'Gravity Lift', 'machine'),
}

# 重力リフトの数（gravity/GravityLiftBlockEntity.java と同じ）
LIFT_LENGTH, LIFT_IDLE_FE, LIFT_CARRY_FE = 32, 20, 80


def recipes(R, shaped):
    # 重力リフト: 上に無重力ブロックの光の口とガラスの覆い、まん中に向きを決める超伝導コイル2つとエンダーパールの芯、下は鋼板と基礎回路の台
    R('重力リフト', 3, '作業台', {'ガラス': 2, '無重力ブロック': 1, '超伝導コイル': 2, 'エンダーパール': 1, '鋼板': 2, '基礎回路': 1},
      cat='machine', note='置いた面の向きへ光の昇降路を伸ばし、中のプレイヤー・アンドロイド・アイテムを運ぶ')
    shaped['重力リフト'] = (('GZG', 'CEC', 'SBS'), {'G': 'ガラス', 'Z': '無重力ブロック', 'C': '超伝導コイル', 'E': 'エンダーパール',
                                                  'S': '鋼板', 'B': '基礎回路'})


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

SUMMARY = {
    '重力リフト': ('光の昇降路で、人・アンドロイド・アイテムを運ぶ。', 'Carries players, androids and items along a light shaft.'),
}

UI = {
    'message.singulo.gravity_lift.away': ('流れ: 台から離れる向き', 'Flow: away from the lift'),
    'message.singulo.gravity_lift.toward': ('流れ: 台へ近づく向き', 'Flow: toward the lift'),
    'message.singulo.gravity_lift.angled': ('斜め上（45度）へ傾けた', 'Angled 45 degrees upward'),
    'message.singulo.gravity_lift.straight': ('まっすぐに戻した', 'Straightened'),
    'message.singulo.gravity_lift.vertical': ('上下向きのリフトは傾けられない', 'Upright lifts cannot be angled'),
    'gui.singulo.gravity_lift.report': ('昇降路 %s ブロック・運搬中 %s', 'Shaft %s blocks, carrying %s'),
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
