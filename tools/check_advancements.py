"""Validate the generated progression tree, criteria, icons and handbook index."""
import json
from pathlib import Path
from advancements import ADVANCEMENTS, HIDDEN_ADVANCEMENTS, SECRET_RECIPES, validate_advancements

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / 'src/generated/resources/data/singulo/advancements'
ASSETS = ROOT / 'src/generated/resources/assets/singulo'
validate_advancements()
expected = {a[0] for a in ADVANCEMENTS}
actual = {p.stem for p in DATA.glob('*.json')}
if expected != actual:
    raise ValueError(f'Generated advancement IDs differ: {expected ^ actual}')
index = json.loads((ASSETS / 'guide/advancements.json').read_text(encoding='utf-8'))['advancements']
expected_index = [dict(id=a[0], parent=a[1], stage=a[5], **({'hidden': True} if a[0] in HIDDEN_ADVANCEMENTS else {})) for a in ADVANCEMENTS]
if index != expected_index:
    raise ValueError('Handbook progression index is out of sync')
# 同じ5本を進捗ごとに読み直さず、照合するキーだけを検査中に保持する。
translation_keys = {
    lang: set(json.loads((ASSETS / 'lang' / f'{lang}.json').read_text(encoding='utf-8')))
    for lang in ('ja_jp', 'en_us', 'zh_cn', 'zh_tw', 'ko_kr')
}
for aid, parent, icon, frame, cond, stage, *_ in ADVANCEMENTS:
    adv = json.loads((DATA / f'{aid}.json').read_text(encoding='utf-8'))
    if adv.get('parent') != (f'singulo:{parent}' if parent else None):
        raise ValueError(f'{aid}: stale parent')
    if cond[0] == 'collect_items':
        criteria = adv['criteria']
        required = {p.stem for p in (ASSETS / 'models/item').glob('android_memory_*.json')}
        if not required or set(criteria) != required or 'requirements' in adv:
            raise ValueError(f'{aid}: expected one mandatory criterion per android memory')
        for item, criterion in criteria.items():
            if criterion != {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [{'items': [f'singulo:{item}']}]}}:
                raise ValueError(f'{aid}: invalid collection criterion for {item}')
    elif set(adv['criteria']) != {'done'}:
        raise ValueError(f'{aid}: changed criterion key would invalidate existing progress')
    if adv['display']['hidden'] != (aid in HIDDEN_ADVANCEMENTS):
        raise ValueError(f'{aid}: handbook and advancement visibility differ')
    icon_id = adv['display']['icon']['item']
    if icon_id.startswith('singulo:') and not (ASSETS / 'models/item' / (icon_id.split(':')[1] + '.json')).is_file():
        raise ValueError(f'{aid}: nonexistent icon {icon_id}')
    for lang, translations in translation_keys.items():
        for key in ('title', 'description'):
            if adv['display'][key]['translate'] not in translations:
                raise ValueError(f'{aid}: missing {lang} {key}')
recipes = [json.loads(p.read_text(encoding='utf-8')) for p in (DATA.parent / 'recipes').rglob('*.json')]
if {p.stem for p in (DATA / 'secret_recipe').glob('*.json')} != set(SECRET_RECIPES):
    raise ValueError('Secret recipe advancements differ')
for item, key in SECRET_RECIPES.items():
    adv = json.loads((DATA / 'secret_recipe' / f'{item}.json').read_text(encoding='utf-8'))
    made = [r for r in recipes if isinstance(r.get('result'), dict) and f'singulo:{item}' in (r['result'].get('id'), r['result'].get('item'))]
    if set(adv['criteria']) != {key}:
        raise ValueError(f'{item}: criteria do not match the key ingredient')
    if len(made) != 1 or f'singulo:{key}' not in {i['ingredient']['item'] for i in made[0]['ingredients']}:
        raise ValueError(f'{item}: the key is not an ingredient')
    if set(adv) != {'criteria'}:
        raise ValueError(f'{item}: a display or optional criteria would reveal the recipe early')
print(f'{len(expected)} advancements: tree, criteria, icons, handbook and 5 languages validated')
