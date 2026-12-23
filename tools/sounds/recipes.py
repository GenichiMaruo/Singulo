"""Singulo の全効果音。各モジュールを読み込み、イベント名ごとに合成処理を登録する。"""
from bank import LOOP, RECIPES

import automatons  # noqa: F401
import mechanisms  # noqa: F401
import nine_tails  # noqa: F401
import ruins  # noqa: F401
import steel  # noqa: F401
import stellar  # noqa: F401

__all__ = ['LOOP', 'RECIPES']
