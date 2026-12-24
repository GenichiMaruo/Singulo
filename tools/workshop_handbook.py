"""Read the actual 3×3 recipes for the handbook, including spaces and yields."""

from ids import MOD
from recipes import RECIPES, SHAPED

GROUPS = {
    'parts': ('基礎回路', '基礎フレーム', '熱電対モジュール', '銅導線'),
    'devices': ('熱電発電機', '焼成炉', '圧縮機'),
    'expedition': ('探索コンパス', 'ホロ投影機', 'アーカイブ端末'),
}
TITLES = {
    'parts': ('作業台で作る部品', 'Crafting parts'),
    'devices': ('作業台で作る最初の装置', 'Crafting the first machines'),
    'expedition': ('探索の前に作るもの', 'Crafting for exploration'),
}
INTRO = ('標準レシピの各段を上から順に示します。□は空きマス。金属はインゴット、白はホワイトセラミック複合材です。',
         'Default recipes, top row first. Leave □ empty. Metals are ingots. White means White Ceramic Composite.')
LABELS = {
    '鉄インゴット': ('鉄', 'Iron'), '銅インゴット': ('銅', 'Copper'), '鋼鉄インゴット': ('鋼', 'Steel'),
    'レッドストーン': ('赤石', 'Redstone'), 'ホワイトセラミック複合材': ('白', 'White'),
    '基礎フレーム': ('フレーム', 'Frame'), '基礎回路': ('回路', 'Circuit'), '熱電対モジュール': ('熱電対', 'Thermocouple'),
    '溶鉱炉': ('溶鉱炉', 'Blast Furnace'), 'ピストン': ('ピストン', 'Piston'), 'コンパス': ('コンパス', 'Compass'),
    'ガラス': ('ガラス', 'Glass'), 'グロウストーンダスト': ('グロウストーンダスト', 'Glowstone Dust'),
}


def instructions(names, intro, labels, titles):
    lines = [intro]
    for name in names:
        pattern, ingredients = SHAPED[name]
        count = RECIPES[name]['out']
        lines.append(titles[name] + (f' ×{count}' if count > 1 else ''))
        for row in pattern:
            lines.append(' | '.join(labels[ingredients[c]] if c != ' ' else '□' for c in row))
    return '\n'.join(lines)


def page(key, names):
    parts = [key]
    for lang in (0, 1):
        labels = {k: v[lang] for k, v in LABELS.items()}
        titles = {n: MOD[n][1] if lang else n for n in names}
        parts.extend([TITLES[key][lang], instructions(names, INTRO[lang], labels, titles)])
    return tuple(parts)


PAGES = [page(key, names) for key, names in GROUPS.items()]
TOPIC_ICONS = {'stage1.' + k: MOD[names[0]][0] for k, names in GROUPS.items()}
SEARCH_ITEMS = {'stage1.' + k: [MOD[n][0] for n in names[1:]] for k, names in GROUPS.items()}
