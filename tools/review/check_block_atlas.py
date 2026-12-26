"""実機撮影した6方向のタイルを検査し、状態を検索できるローカル用の索引を作る。"""
import argparse
from collections import Counter, defaultdict
import csv
import json
from pathlib import Path

from PIL import Image, ImageChops

TILE = 112
VIEWS = 6
BACKGROUND = Image.new('RGB', (TILE, TILE), (27, 37, 51))
INDEX = """<!doctype html><html lang="ja"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>Singulo | ブロックの描画</title>
<style>
body{background:#101921;color:#e7eff6;margin:auto;padding:1em;max-width:1050px;font:16px/1.6 sans-serif}
select,input,button{background:#233342;color:inherit;font:inherit;border:1px solid #54748c;padding:.4em;border-radius:4px;max-width:100%}
button{cursor:pointer}a{color:#8ee7ee} .tile{display:block;aspect-ratio:6;background-size:200% 800%;image-rendering:pixelated}
article{border-top:1px solid #405669;padding:1em 0}small{display:block;overflow-wrap:anywhere;color:#a2c1d7}
nav{position:sticky;top:0;padding:10px 0;background:#101921}h1{font-size:1.4em}strong{color:#8ee7ee}
</style><h1>Singulo ｜ ブロックの描画</h1>
<p>左から水平・斜め上・斜め下、反対側の水平・斜め上・斜め下。画像を選ぶと元の撮影シートが開きます。
水面と動的な部品はワールドで別に確認します。INVISIBLE は静的な形状を描かない状態です。柱も腕もない塀の組み合わせは通常の設置では生じません。</p>
<nav><input id="query" placeholder="名前・IDを検索" aria-label="検索">
<button id="prev">前</button> <select id="blocks" aria-label="ブロック"></select> <button id="next">次</button>
<input id="state" placeholder="状態を絞る　例 lit=true" aria-label="状態">
<strong id="count"></strong></nav><main></main>
<script>
const data = __DATA__, q = document.querySelector('#query'), select = document.querySelector('select');
function render() {
  const main = document.querySelector('main');
  main.replaceChildren();
  const terms = document.querySelector('#state').value.trim().toLowerCase().split(/\\s+/);
  const rows = (data[select.value]?.states ?? []).filter(row => terms.every(t => row[2].includes(t)));
  document.querySelector('#count').textContent = ' ' + rows.length + ' 状態';
  for(const [page, slot, label, shape] of rows){
    const a = document.createElement('a'), item = document.createElement('article'), desc = document.createElement('small');
    a.href = 'sheet-' + String(page).padStart(4,'0') + '.png';
    a.className = 'tile';
    a.style.backgroundImage = 'url(' + a.href + ')';
    a.style.backgroundPosition = (slot%2)*100 + '% ' + (Math.floor(slot/2)*100/7) + '%';
    desc.textContent = shape + ' ｜ ' + (label || '標準') + '  ·  ' + page + ' / ' + slot;
    item.append(desc,a);main.append(item);
  }
  window.scrollTo(0,0);
}
function filter() {
  select.replaceChildren();
  for(const [id, block] of Object.entries(data)){
    const text = block.name + '  /  ' + id;
    if(text.toLowerCase().includes(q.value.trim().toLowerCase())) select.add(new Option(text,id));
  }
  render();
}
q.oninput = filter;select.onchange = render;document.querySelector('#state').oninput = render;
for(const [id,dir] of [['prev',-1],['next',1]]){
  document.getElementById(id).onclick = () => {
    if(!select.length) return;
    select.selectedIndex = (select.selectedIndex + dir + select.length) % select.length;
    render();
  };
}
filter();
</script></html>"""


def measure(tile):
    delta = ImageChops.difference(tile, BACKGROUND)
    red, green, blue = delta.split()
    mask = ImageChops.lighter(red, ImageChops.lighter(green, blue))
    bounds = mask.getbbox()
    if not bounds:
        return 0, False, False
    # 欠損テクスチャ特有の、緑成分のないマゼンタを拾う。発光テクスチャとの区別は目で行う。
    r, g, b = tile.split()
    magenta = ImageChops.darker(r, b).point([0] * 100 + [255] * 156)
    magenta = ImageChops.darker(magenta, g.point([255] * 3 + [0] * 253))
    return TILE * TILE - mask.histogram()[0], magenta.histogram()[255] > 20, 0 in bounds[:2] or TILE in bounds[2:]


def check(directory, world):
    with (directory / 'states.tsv').open(encoding='utf8') as f:
        rows = list(csv.DictReader(f, delimiter='\t'))
    if not rows:
        raise ValueError('empty atlas')
    data, counts, warnings = {}, Counter(), defaultdict(set)
    page = None
    with (directory / 'coverage.csv').open('w', encoding='utf8', newline='') as out:
        writer = csv.writer(out)
        writer.writerow(['id', 'page', 'slot', 'state', 'shape', *['pixels_' + str(i) for i in range(VIEWS)], 'review'])
        for n, row in enumerate(rows):
            p, slot = int(row['page']), int(row['slot'])
            if (p, slot) != divmod(n, 16):
                raise ValueError(f'out of order at {n}')
            if page != p:
                with Image.open(directory / f'sheet-{p:04}.png') as img:
                    sheet = img.convert('RGB')
                if sheet.size != (12*TILE, 8*TILE) or sheet.getpixel((0, 0)) != BACKGROUND.getpixel((0, 0)):
                    raise ValueError(f'unexpected frame {p}')
                page = p
            values = []
            for view in range(VIEWS):
                x, y = (slot % 2 * VIEWS + view) * TILE, slot // 2 * TILE
                values.append(measure(sheet.crop((x, y, x + TILE, y + TILE))))
            area, pink, edge = zip(*values)
            key, state, shape = row['id'], row['state'], row['shape']
            counts[shape] += 1
            data.setdefault(key, dict(name=row['name'], states=[]))['states'].append([p, slot, state, shape])
            flags = []
            # 柱も腕もない塀は状態の総当たりでしか出現せず、描く面がない。
            no_wall = (key.endswith('_wall') and 'up=false' in state
                       and all(side + '=none' in state for side in ('north', 'south', 'east', 'west')))
            if no_wall and not max(area):
                flags.append('no-wall')
            elif shape == 'MODEL' and min(area) == 0:
                flags.append('empty' if max(area) == 0 else 'edge-on')
            if any(pink):
                flags.append('magenta')
            if any(edge):
                flags.append('border')
            for flag in flags:
                warnings[flag].add(key)
            writer.writerow([key, p, slot, state, shape, *area, ' '.join(flags)])
    print(f'{len(data)} blocks, {len(rows)} states, {len(rows)*VIEWS} views, {counts}')
    for flag, keys in warnings.items():
        print(flag, sorted(keys))
    if world:
        with (world / 'world.tsv').open(encoding='utf8') as f:
            samples = list(csv.DictReader(f, delimiter='\t'))
        if {sample['id'] for sample in samples} != data.keys():
            raise ValueError('world/atlas id mismatch')
        pages = {f"world-{int(s['page']):03}" for s in samples} | {'detail', 'walls', 'pipes'}
        for extra in ('barrier', 'gate', 'ice'):
            if (world / f'{extra}-0.png').exists():
                pages.add(extra)
        for prefix in pages:
            for view in range(VIEWS):
                with Image.open(world / f'{prefix}-{view}.png') as im:
                    if im.size != sheet.size or im.getcolors(1) is not None:
                        raise ValueError(f'check {prefix}-{view}')
        print(f'world: {len(samples)} samples, {len(pages)*VIEWS} frames including detail')
    payload = json.dumps(data, ensure_ascii=False, separators=(',', ':')).replace('<', '\\u003c')
    (directory / 'index.html').write_text(INDEX.replace('__DATA__', payload), encoding='utf8')
    if warnings['empty']:
        raise ValueError('fully blank MODEL tiles')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('atlas', type=Path)
    parser.add_argument('--world', type=Path)
    args = parser.parse_args()
    check(args.atlas, args.world)
