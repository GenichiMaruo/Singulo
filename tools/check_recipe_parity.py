"""Ensure the port keeps the reviewed 1.21.1 recipe costs after legacy JSON normalization."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
base = json.loads((ROOT / 'docs/0.25.0/recipe-parity-1.20.1.json').read_text(encoding="utf8"))
addition = json.loads((ROOT / 'docs/0.26.0/recipe-parity-1.20.1.json').read_text(encoding="utf8"))
overlap = base['recipes'].keys() & addition['recipes'].keys()
if overlap:
    raise SystemExit(f'0.26.0 recipe additions overlap the 0.25.0 baseline: {sorted(overlap)}')
expected = {**base['recipes'], **addition['recipes']}
sources = f'{base["source"]} + {addition["source"]}'
root = ROOT / 'src/generated/resources/data/singulo/recipes'
actual = {}
for path in root.rglob('*.json'):
    data = json.dumps(json.loads(path.read_text(encoding="utf8")), sort_keys=True, ensure_ascii=False, separators=(',', ':')).encode()
    actual[path.relative_to(root).as_posix()] = hashlib.sha256(data).hexdigest()
if actual != expected:
    differing = sorted(key for key in actual.keys() | expected.keys() if actual.get(key) != expected.get(key))
    raise SystemExit(f'Recipe parity failed against {sources}: {differing}')
print(f'{len(actual)} recipes match the reviewed sources {sources} after 1.20.1 normalization')
