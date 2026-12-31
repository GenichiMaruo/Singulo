# -*- coding: utf-8 -*-
"""1.0.0 アンドロイド仕立て台: アンドロイドの装飾と服だけを作る台。

装飾と服の並べ方は、それぞれを足した所（recipes.py・decor_content.py・attire_content.py）に作業台のレシピとして書き、
move() で製作場所をまとめて仕立て台に移す。レシピの種類は singulo:android_attire で、作業台では作れない
（ほかの mod の作業台のレシピとも重ならない）。ティーカップは焼いて作るので、かまどのまま。
"""

STATION = 'アンドロイド仕立て台'
ID = 'android_tailoring_table'

IDS = {
    STATION: (ID, 'Android Tailoring Table', 'machine'),
}

UI = {
    f'gui.singulo.{ID}.turn': ('ドラッグで回す', 'Drag to turn'),
    f'gui.singulo.{ID}.place': ('クリックで材料を並べる（Shiftで作れるだけ）', 'Click to place materials (Shift for as many as possible)'),
}


def is_attire(recipe):
    """アンドロイドの装飾か服のレシピか（test_tailoring.py が、Java 側の装飾の一覧と同じかを確かめる）。"""
    return recipe['station'] in ('作業台', STATION) and recipe.get('note', '').startswith(('アンドロイドの装飾', 'アンドロイドの服'))


def recipes(R, shaped):
    # 仕立て台: 作業台の上に布（羊毛）と左右の糸、両わきを鋼板で支え、下の板材の間に採寸の基礎回路
    R(STATION, 1, '作業台', {'糸': 2, '羊毛': 1, '鋼板': 2, '作業台（ブロック）': 1, '板材': 2, '基礎回路': 1}, cat='machine',
      note='装飾と服を作る。電力は使わない')
    shaped[STATION] = (('SWS', 'PCP', 'BKB'), {'S': '糸', 'W': '羊毛', 'P': '鋼板', 'C': '作業台（ブロック）', 'B': '板材', 'K': '基礎回路'})


def move(recipes_):
    for recipe in recipes_.values():
        if is_attire(recipe):
            recipe['station'] = STATION


DESC = {
    STATION: ('アンドロイドの装飾と服を作る台。電力は使わない。一覧から選ぶと材料が並び、着た姿を姿見で確かめられる。'
              '並べた材料は画面を閉じても台に残り、壊すと落ちる。',
              'Makes android decorations and outfits. Needs no power. Pick one from the list to lay out its materials and see it worn in the mirror. '
              'Materials stay on the table when you close the screen, and drop when you break it.'),
}
SUMMARY = {
    STATION: ('アンドロイドの装飾と服を作る台。', 'Makes android decorations and outfits.'),
}
