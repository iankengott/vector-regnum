#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd -P)"
cd -- "$REPO_ROOT"
# shellcheck source=scripts/lib/test-host.sh
source scripts/lib/test-host.sh
vr_require_test_host || {
    printf 'Priority 29 verification needs the guarded Hermes mirror or a scripts/local-test.sh job.\n' >&2
    exit 1
}
python3 - <<'PY'
import json
from pathlib import Path
import re
root = Path('.')
resources = root / 'src/main/resources/assets/vector_regnum'
english = json.loads((resources / 'lang/en_us.json').read_text())
spanish = json.loads((resources / 'lang/es_es.json').read_text())
assert english.keys() == spanish.keys(), 'locale key sets differ'
for key in english:
    pattern = r'%(?:\d+\$)?[sdif]'
    here, there = re.findall(pattern, english[key]), re.findall(pattern, spanish[key])
    # Numbered values may come in another order in another language.
    if all('$' in value for value in here + there):
        here, there = sorted(here), sorted(there)
    assert here == there, key
manual = json.loads((resources / 'guide/field_manual.json').read_text())
translated = json.loads((resources / 'guide/field_manual_es_es.json').read_text())
assert manual['version'] == translated['version'] == 16
assert 'CURRENT_GUIDE_VERSION = 28' in (root / 'src/main/java/vectorregnum/neoforge/TutorialGuide.java').read_text()
def pages(book):
    return {p['id']: p for c in book['chapters'] for p in c['pages']}
assert pages(manual).keys() == pages(translated).keys()
for key, page in pages(manual).items():
    assert page.get('required_unlocks', []) == pages(translated)[key].get('required_unlocks', []), key
for path in (root / 'src/main/resources/data/vector_regnum/advancement').rglob('*.json'):
    advancement = json.loads(path.read_text())
    for field in ('title', 'description'):
        value = advancement.get('display', {}).get(field)
        if isinstance(value, dict) and 'translate' in value:
            assert value['translate'] in english, (path, value['translate'])
for name in ('INSTALLING.md', 'MIGRATION.md', 'CHANGELOG.md', 'LICENSE',
             'docs/PRIORITY_29_IMPLEMENTATION_CONTRACT.md', 'docs/PRIORITY_29_DECISIONS.tsv'):
    assert (root / name).stat().st_size > 0, name
print(f'PRIORITY29_RESOURCES_OK locale_keys={len(english)} manual_pages={len(pages(manual))}')
PY
./gradlew --no-daemon test --tests '*Priority29*'
find src -type f -name '*.json' -print0 | xargs -0 -r -n1 jq empty
find scripts -type f -name '*.sh' -print0 | xargs -0 -r -n1 bash -n
python3 - <<'PY'
import ast
from pathlib import Path
for path in Path('scripts').rglob('*.py'):
    ast.parse(path.read_text(), filename=str(path))
PY
printf 'PRIORITY29_VERIFY_OK\n'
