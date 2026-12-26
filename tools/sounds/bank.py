"""効果音の定義。イベント名をキーにし、出力先と字幕は gen_data.py の SOUNDS に任せる。"""

LOOP = 6.0
MACHINE, SHOT, BOSS, BIG = -27, -18, -15, -13
RECIPES = {}


def _register(event, **spec):
    if event in RECIPES:
        raise ValueError(f'効果音の定義が重複: {event}')
    RECIPES[event] = spec


def mastered(event):
    """調整済みの単発音を再圧縮せずに使う。"""
    _register(event, kind='mastered', variants=0)


def recipe(event, kind='shot', level=SHOT, variants=0, peak=-2.0, punch_db=0):
    """level は目標 RMS、peak は上限（dBFS）。単発の打撃だけ punch_db で厚みを足せる。"""
    def register(fn):
        if kind not in ('loop', 'shot') or variants < 0:
            raise ValueError(f'効果音の種別または版数が不正: {event}')
        _register(event, fn=fn, kind=kind, level=level, variants=variants, peak=peak, punch_db=punch_db)
        return fn
    return register


def machine(event, level=MACHINE):
    """動作音や場の音として継ぎ目なく繰り返す。"""
    return recipe(event, 'loop', level)
