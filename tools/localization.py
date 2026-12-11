"""Offline generation and validation of the additional language catalogs."""
import argparse
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LANG = ROOT / 'src/generated/resources/assets/singulo/lang'
LOCALES = ('zh_cn', 'zh_tw', 'ko_kr')
FORMAT = re.compile(r'%(?:(\d+)\$)?([-+#0 ]*\d*(?:\.\d+)?[sdf])|%%')
# Refer to the same named controls/items in menus, tooltips and handbook instructions.
TERMINOLOGY = {
    'zh_cn': {'自动弹出': '自动排出', '机器人': '仿生人', '工作位置卡': '作业位置卡', '残滓': '残渣', '工厂控制终端': '控制终端',
              '核面食': '核意面', '鉨': '鿭', '用途：': '用于：', 'Jet Forge': '喷流锻造炉'},
    'zh_tw': {'機器人': '仿生人', '工作位置卡': '作業位置卡', '殘滓': '殘渣', '工廠控制終端': '控制終端', '全息': '全像',
              '坍縮星': '塌縮星', '用途：': '用於：', 'Jet Forge': '噴流鍛造爐'},
    'ko_kr': {'보호막 탑': '실드 타워', '냉원자 트랩': '냉각 원자 트랩', '제어 유닛': '제어 장치', '비컨': '비콘', '제작법': '레시피',
              '제어 단말': '제어 터미널', '홀로 프로젝터': '홀로그램 투영기', '정밀 조립대': '정밀 조립기', '콜랩서': '콜랍사',
              '크리스탈': '크리스털', 'Jet Forge': '제트 단조로'},
}


def arguments(text):
    result, index = [], 1
    for match in FORMAT.finditer(text):
        if match.group() == '%%':
            continue
        position, spec = match.groups()
        result.append((int(position) if position else index, spec))
        if not position:
            index += 1
    return sorted(result)


def generate(reference, check=False):
    japanese = json.loads((LANG / 'ja_jp.json').read_text(encoding='utf-8'))
    if set(japanese) != set(reference):
        raise ValueError(f'ja_jp: missing or extra keys: {set(japanese) ^ set(reference)}')
    for key, target in japanese.items():
        if arguments(reference[key]) != arguments(target):
            raise ValueError(f'ja_jp: format arguments differ: {key}')
    for locale in LOCALES:
        catalog = json.loads((ROOT / f'tools/locales/{locale}.json').read_text(encoding='utf-8'))
        if set(catalog) != set(reference):
            raise ValueError(f'{locale}: missing or extra keys: {set(catalog) ^ set(reference)}')
        translations = {}
        for key, source in reference.items():
            entry = catalog[key]
            target = entry['translation']
            if entry['source'] != source:
                raise ValueError(f'{locale}: outdated source: {key}')
            if not target.strip() or 'SGTOKEN' in target:
                raise ValueError(f'{locale}: incomplete translation: {key}')
            if arguments(source) != arguments(target):
                raise ValueError(f'{locale}: format arguments differ: {key}')
            for inconsistent, preferred in TERMINOLOGY.get(locale, {}).items():
                if inconsistent in target:
                    raise ValueError(f'{locale}: inconsistent terminology in {key}: use {preferred}')
            translations[key] = target
        path = LANG / f'{locale}.json'
        if check:
            actual = json.loads(path.read_text(encoding='utf-8'))
            if actual != translations:
                raise ValueError(f'{locale}: generated file differs from catalog')
        else:
            path.write_text(json.dumps(dict(sorted(translations.items())), ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        print(f'{locale}: {len(translations)} translations validated')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    options = parser.parse_args()
    reference = json.loads((LANG / 'en_us.json').read_text(encoding='utf-8'))
    generate(reference, options.check)
