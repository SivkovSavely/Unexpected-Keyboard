"""Run python3 gen_emoji_search.py to refresh the offline index and Unicode license."""

import hashlib
import io
import json
from pathlib import Path
import re
import tarfile
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parent
VERSION = '48.0.0'
PACKAGES = [
    ('cldr-annotations-full', 'annotations',
     '6ada74c15f05e8007fae6bc311e044a94729b1e1df4ab4873f53cf77b723e487'),
    ('cldr-annotations-derived-full', 'annotationsDerived',
     '64f0bfd89ded2edd7a7de8adf416392482b951d3c60a146f62649fe02d8ef290'),
]


def normalize(text):
    return re.sub('[^a-zа-я0-9]+', ' ', text.lower().replace('ё', 'е')).strip()


def main():
    locales = {'en': {}, 'ru': {}}
    licenses = set()
    for package, folder, digest in PACKAGES:
        url = f'https://registry.npmjs.org/{package}/-/{package}-{VERSION}.tgz'
        with urlopen(url, timeout=30) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != digest:
            raise ValueError(f'Checksum mismatch: {url}')
        with tarfile.open(fileobj=io.BytesIO(data), mode='r:gz') as archive:
            licenses.add(archive.extractfile('package/LICENSE').read())
            for lang, entries in locales.items():
                path = f'package/{folder}/{lang}/annotations.json'
                entries.update(json.load(archive.extractfile(path))[folder]['annotations'])

    rows = []
    keyboard = (ROOT / 'res/raw/emojis.txt').read_text(encoding='utf-8')
    for emoji in keyboard.split('\n\n')[0].splitlines():
        key = emoji.replace('\ufe0f', '')  # CLDR omits emoji presentation selectors.
        entries = [locale[key] for locale in locales.values()]
        names = [normalize(entry['tts'][0]) for entry in entries]
        if not all(names):
            raise ValueError(f'Missing name: {emoji}')
        keywords = {word for entry in entries for term in entry['default']
                    for word in normalize(term).split()}
        keywords.difference_update(' '.join(names).split())
        rows.append('\t'.join([emoji, *names, ' '.join(sorted(keywords))]))

    assets = ROOT / 'assets'
    (assets / 'emoji_search_LICENSE.txt').write_bytes(b'\n'.join(sorted(licenses)))
    (assets / 'emoji_search.tsv').write_bytes(('\n'.join(rows) + '\n').encode())
    print(f'CLDR {VERSION}: {len(rows)} bilingual emoji')


if __name__ == '__main__':
    main()
