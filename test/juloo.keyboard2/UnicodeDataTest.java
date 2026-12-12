package juloo.keyboard2;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

public class UnicodeDataTest
{
  private static UnicodeData data;

  @BeforeClass public static void loadAsset() throws IOException
  {
    try (InputStream input = new GZIPInputStream(new FileInputStream("assets/unicode/ucd.bin.gz")))
    {
      data = new UnicodeData(input);
    }
  }

  @Test public void allOfficialBlocksAreSortedWithInclusiveBounds()
  {
    assertEquals(353, data.blocks.size());
    assertBlock(data.blocks.get(0), "Basic Latin", 0x0000, 0x007F);
    assertBlock(block("High Private Use Surrogates"), "High Private Use Surrogates", 0xDB80, 0xDBFF);
    assertBlock(block("Seal"), "Seal", 0x3D000, 0x3FC3F);
    assertBlock(data.blocks.get(352), "Supplementary Private Use Area-B", 0x100000, 0x10FFFF);

    int last = -1;
    int count = 0;
    for (UnicodeData.Block b : data.blocks)
    {
      assertTrue(b.name, last < b.start && b.start <= b.end && b.end <= 0x10FFFF);
      last = b.end;
      count += b.end - b.start + 1;
    }
    assertEquals(316784, count);
  }

  @Test public void controlsUseOfficialAliasesInsteadOfUnicodeDataPlaceholders()
  {
    assertEquals("NULL", data.name(0));
    assertEquals("START OF HEADING", data.name(1));
    assertEquals("CHARACTER TABULATION", data.name(9));
    assertEquals("LINE FEED", data.name(0x000A));
    assertEquals("PADDING CHARACTER", data.name(0x0080));
    assertEquals("NEXT LINE", data.name(0x0085));
    assertEquals("Control", data.category(1));
  }

  @Test public void namesCoverExplicitAlgorithmicAndNewCharacters()
  {
    assertEquals("GREEK SMALL LETTER LAMDA", data.name(0x03BB));
    assertEquals("GRINNING FACE", data.name(0x1F600));
    assertEquals("HANGUL SYLLABLE GA", data.name(0xAC00));
    assertEquals("HANGUL SYLLABLE HIH", data.name(0xD7A3));
    assertEquals("CJK UNIFIED IDEOGRAPH-4E00", data.name(0x4E00));
    assertEquals("CJK UNIFIED IDEOGRAPH-2B81E", data.name(0x2B81E));
    assertEquals("TANGUT IDEOGRAPH-17000", data.name(0x17000));
    assertEquals("SMALL SEAL CHARACTER-3FC3F", data.name(0x3FC3F));
    assertEquals("LIGHTHOUSE", data.name(0x1F6D9));
    assertEquals("Other Symbol", data.category(0x1F6D9));
  }

  @Test public void generalCategoryIsAvailableForHolesAndSpecialCodePoints()
  {
    assertEquals("Uppercase Letter", data.category('A'));
    assertEquals("Nonspacing Mark", data.category(0x0301));
    assertEquals("Space Separator", data.category(0x00A0));
    assertEquals("Other Letter", data.category(0x3D000));
    assertEquals("Unassigned", data.category(0x0378)); // Hole in Greek and Coptic.
    assertEquals("Unassigned", data.name(0x2B81F)); // After the last assigned CJK name in this block.
    assertEquals("Surrogate", data.category(0xD800));
    assertEquals("Surrogate", data.category(0xDFFF));
    assertEquals("Private Use", data.category(0xE000));
    assertEquals("Private Use", data.category(0x100000));
    assertEquals("Noncharacter", data.name(0x10FFFF));
    assertEquals("Unassigned", data.category(0x10FFFF));
  }

  @Test public void notationHasAtLeastFourUppercaseHexDigits()
  {
    assertEquals("U+0000", UnicodeData.notation(0));
    assertEquals("U+00AF", UnicodeData.notation(0xAF));
    assertEquals("U+D800", UnicodeData.notation(0xD800));
    assertEquals("U+1F600", UnicodeData.notation(0x1F600));
    assertEquals("U+10FFFF", UnicodeData.notation(0x10FFFF));
  }

  @Test public void insertionIsExactAndOnlyRejectsNonScalars()
  {
    assertEquals("\0", UnicodeData.text(0));
    assertEquals("\r", UnicodeData.text(13));
    assertEquals("\u0301", UnicodeData.text(0x0301));
    assertEquals("\u0378", UnicodeData.text(0x0378));
    assertEquals("\uE000", UnicodeData.text(0xE000));
    assertEquals("\uDB80\uDC00", UnicodeData.text(0xF0000));
    assertEquals("\uD83D\uDE00", UnicodeData.text(0x1F600));
    assertEquals("\uDBFF\uDFFF", UnicodeData.text(0x10FFFF));
    assertNull(UnicodeData.text(0xD800));
    assertNull(UnicodeData.text(0xDFFF));
    assertNull(UnicodeData.text(-1));
    assertNull(UnicodeData.text(0x110000));
  }

  @Test public void labelsDistinguishInvisibleCharactersFromInsertableText()
  {
    assertEquals("A", data.label('A'));
    assertEquals("\uD83D\uDE00", data.label(0x1F600));
    assertEquals("\u2400", data.label(0));
    assertEquals("\u2421", data.label(0x007F));
    assertEquals("\u2423", data.label(' '));
    assertEquals("U+200D", data.label(0x200D));
    assertEquals("U+034F", data.label(0x034F));
    assertEquals("U+D800", data.label(0xD800));
    assertEquals("\u25CC\u0301", data.label(0x0301));
  }

  @Test public void previewsAreTheFirstThreePrintableCharactersOfEachBlock()
  {
    assertEquals("! \" #", data.preview(block("Basic Latin")));
    assertEquals("\u00A1 \u00A2 \u00A3", data.preview(block("Latin-1 Supplement")));
    assertEquals("\u25CC\u0300 \u25CC\u0301 \u25CC\u0302", data.preview(block("Combining Diacritical Marks")));
    assertEquals("\uD8B4\uDC00 \uD8B4\uDC01 \uD8B4\uDC02", data.preview(block("Seal")));
    assertEquals("", data.preview(block("Variation Selectors")));
    assertEquals("", data.preview(block("High Private Use Surrogates")));
    assertEquals("", data.preview(block("Supplementary Private Use Area-B")));
  }

  @Test public void uppercaseUsesSimpleUcdMappingsWithoutExpanding()
  {
    assertEquals('A', data.uppercase('a'));
    assertEquals(0x039B, data.uppercase(0x03BB));
    assertEquals(0x10400, data.uppercase(0x10428));
    assertEquals(0xA7DD, data.uppercase(0x0277)); // Unicode 18 uppercase form.
    assertEquals(0x00DF, data.uppercase(0x00DF)); // Not a full mapping to SS.
    assertEquals(0x1F6D9, data.uppercase(0x1F6D9));
    assertEquals(0xD800, data.uppercase(0xD800));
  }

  private static UnicodeData.Block block(String name)
  {
    for (UnicodeData.Block b : data.blocks)
      if (b.name.equals(name))
        return b;
    throw new AssertionError("Missing block: " + name);
  }

  private static void assertBlock(UnicodeData.Block b, String name, int start, int end)
  {
    assertEquals(name, b.name);
    assertEquals(start, b.start);
    assertEquals(end, b.end);
  }
}
