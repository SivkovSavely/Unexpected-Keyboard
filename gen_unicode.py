"""Generate the offline Unicode picker data from the pinned, final UCD."""

import argparse
import gzip
import hashlib
import io
from pathlib import Path
import struct
from urllib.request import urlopen


VERSION = "18.0.0"
SOURCE = f"https://www.unicode.org/Public/{VERSION}/ucd/"
SHA256 = {
    "Blocks.txt": "a58f8d322f3c5e254f9f97b1cbf76a454a7e02de6ac35619a5e4f27aaabfd553",
    "extracted/DerivedName.txt": "ac6cf808ea4ee29323031d5ba9449de13da51398a3f5ce401546d8fceb976df7",
    "NameAliases.txt": "3d5cf5e468901b080cd99adf2230061b748083705fe633db43ac8b73ec7a13da",
    "extracted/DerivedGeneralCategory.txt": "d6b151d2d40ee9b1876d26f417980f45ffae47b6055ccf7203cb31f07a030f94",
    "DerivedCoreProperties.txt": "09c928886a178fcafd93c29e4bd59073a058e5a100b716d425cb563ab50f68c9",
    "UnicodeData.txt": "0736451de439ae7baf1425136617da495e09ee5afbe6e394374db7009ea08950",
}
OUTPUT = Path(__file__).resolve().parent / "assets/unicode/ucd.bin.gz"
LIMIT = 0x110000
# java.lang.Character's stable category IDs. 17 is unused.
CATEGORIES = "Cn Lu Ll Lt Lm Lo Mn Me Mc Nd Nl No Zs Zl Zp Cc Cf -- Co Cs Pd Ps Pe Pc Po Sm Sc Sk So Pi Pf".split()
HIDDEN = 0x80


def rows(path):
    with urlopen(SOURCE + path, timeout=30) as response:
        raw = response.read()
    if hashlib.sha256(raw).hexdigest() != SHA256[path]:
        raise ValueError(f"SHA-256 mismatch for {SOURCE + path}")
    for line in raw.decode("utf-8").splitlines():
        line = line.partition("#")[0].strip()
        if line:
            yield [field.strip() for field in line.split(";")]


def bounds(field):
    start, _, end = field.partition("..")
    return int(start, 16), int(end or start, 16)


def generate():
    blocks = sorted((*bounds(codes), name) for codes, name in rows("Blocks.txt"))
    names = {bounds(codes): name for codes, name in rows("extracted/DerivedName.txt")}
    # Prefer the first control alias; use the first figment for the three
    # controls with no control alias. Never replace a formal Name property.
    aliases = list(rows("NameAliases.txt"))
    for alias_type in ("control", "figment"):
        for code, name, kind in aliases:
            if kind == alias_type:
                names.setdefault(bounds(code), name)

    properties = bytearray(LIMIT)
    for codes, category in rows("extracted/DerivedGeneralCategory.txt"):
        start, end = bounds(codes)
        prop = CATEGORIES.index(category)
        if category[0] in "CZ":
            prop |= HIDDEN
        properties[start:end + 1] = bytes([prop]) * (end - start + 1)
    for codes, prop, *_ in rows("DerivedCoreProperties.txt"):
        if prop == "Default_Ignorable_Code_Point":
            start, end = bounds(codes)
            for cp in range(start, end + 1):
                properties[cp] |= HIDDEN
    runs = [(cp, prop) for cp, prop in enumerate(properties) if cp == 0 or prop != properties[cp - 1]]

    uppercase = sorted((int(fields[0], 16), int(fields[12], 16))
                       for fields in rows("UnicodeData.txt") if fields[12])

    raw = io.BytesIO()
    raw.write(b"UCD1")
    raw.write(struct.pack(">I", len(blocks)))
    for start, end, name in blocks:
        name = name.encode("ascii")
        raw.write(struct.pack(">IIH", start, end, len(name)))
        raw.write(name)

    raw.write(struct.pack(">I", len(runs)))
    for start, prop in runs:
        raw.write(struct.pack(">IB", start, prop))

    pool = bytearray()
    raw.write(struct.pack(">I", len(names)))
    for (start, end), name in sorted(names.items()):
        raw.write(struct.pack(">III", start, end, len(pool)))
        pool.extend(name.encode("ascii"))
    raw.write(struct.pack(">I", len(pool)))
    raw.write(pool)

    raw.write(struct.pack(">I", len(uppercase)))
    for cp, upper in uppercase:
        raw.write(struct.pack(">II", cp, upper))

    compressed = io.BytesIO()
    with gzip.GzipFile(filename="", fileobj=compressed, mode="wb", mtime=0) as archive:
        archive.write(raw.getbuffer())
    return compressed.getvalue()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=OUTPUT)
    output = parser.parse_args().output
    data = generate()
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_bytes(data)
    print(f"Unicode {VERSION}: wrote {output} ({len(data):,} bytes)")
