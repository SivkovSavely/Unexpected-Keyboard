# Unicode layout

To enable the layout, choose **Add an alternate layout** in Settings and select
**Unicode**. Switch layouts with the usual swipe on Space. Tap the block
name to browse blocks, or use the arrows to step through blocks and pages.
Hold a character to see its code point, name, and general category without
typing it. Tap the white outlined star in the popup to save the character,
or the filled gold star to remove it. **Favorites** spans the top of the block
picker. The keyboard still starts on **Basic Latin**.

Tap the magnifying glass to search by code point (`U+1F600`, `0x1F600`, or
`1F600`) or by name (`grinning face`). Name search ignores case and punctuation
and tolerates a small typo. Use the results arrows to browse matches. Tap a
result to jump to its block and page; the key is highlighted, but nothing is
typed until you tap the key itself.

## Data

The layout uses the final [Unicode Character Database 18.0.0][ucd] ([release
 announcement][release]). Android packages `assets/unicode/ucd.bin.gz` as
`assets/unicode/ucd.bin`, so there is no runtime download and metadata does not depend on
the Android version. The data is copyright Unicode, Inc. and is distributed
under the [Unicode License V3](../assets/unicode/LICENSE.txt), included alongside
the asset in the app.

- All 353 ranges in `Blocks.txt` are listed in numeric order, with inclusive
  endpoints. Those ranges cover 316,784 code points, including holes, controls,
  private-use areas, surrogates, and noncharacters. Gaps *between* official
  blocks (`No_Block`) are not listed as blocks.
- Names come from `extracted/DerivedName.txt` (including Hangul and algorithmic
  ideograph names). For controls with no Name property, the first `control`
  alias in `NameAliases.txt` is shown, or the first `figment` alias if there is
  no control alias. Unassigned, private-use, surrogate, and noncharacter
  descriptions are fallback labels, not Unicode character names.
- General categories come from `extracted/DerivedGeneralCategory.txt` and are
  displayed in English. Uppercasing uses the simple one-code-point mapping from
  `UnicodeData.txt`, or leaves the code point unchanged. There are no
  locale-sensitive mappings or multi-character expansions.
- Previews show up to the first three printable code points of a block in
  numeric order. They skip General Category `C*` and `Z*` and the
  `Default_Ignorable_Code_Point` property from `DerivedCoreProperties.txt`.
  Visible combining marks are prefixed with a dotted circle for display only.
  The device font still determines which glyphs appear; there is no bundled
  font for newly assigned or otherwise unsupported characters.
- Insertion emits the original Unicode scalar as UTF-16, with no normalization,
  replacement, or display placeholder. Standalone surrogates are informational
  only. Receiving editors may handle special scalars differently.

## Regeneration

Run from the repository root with Python 3 and internet access:

```sh
python3 gen_unicode.py
```

The generator checks the SHA-256 of each input against the pinned values and
writes a gzip file with no timestamp or embedded filename. `--output PATH`
allows regenerating to another location for comparison. To update the Unicode
version, select a final release, update `VERSION` and `SHA256` in the generator,
regenerate the asset, refresh the bundled [official license][license] and this
document, and update the version-specific fixtures in `UnicodeDataTest`.

[ucd]: https://www.unicode.org/Public/18.0.0/ucd/
[release]: https://blog.unicode.org/2026/09/announcing-unicode-standard-version-180.html
[license]: https://www.unicode.org/license.txt
