package juloo.keyboard2;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

public class UnicodeSearchTest
{
  private static UnicodeData data;

  @BeforeClass public static void loadAsset() throws IOException
  {
    try (InputStream input = new GZIPInputStream(new FileInputStream("assets/unicode/ucd.bin.gz")))
    {
      data = new UnicodeData(input);
    }
  }

  @Test public void hexadecimalFormsFindExactCodePointIncludingUnassignedPoints()
  {
    assertArrayEquals(new int[] {0x1F600}, find("U+1f600"));
    assertArrayEquals(new int[] {0x1F600}, find("0x1F600"));
    assertArrayEquals(new int[] {0x0378}, find("378"));
    assertEquals(0xD800, find("D800")[0]);
  }

  @Test public void explicitHexRejectsBlockGapsAndMalformedSigns()
  {
    assertArrayEquals(new int[0], find("U+2FE0"));
    assertArrayEquals(new int[0], find("U+-1"));
    assertArrayEquals(new int[0], find("U++1"));
  }

  @Test public void punctuationOnlyQueryHasNoHits()
  {
    assertArrayEquals(new int[0], find("!!!"));
  }

  @Test public void exactAlgorithmicNamesRankTheirCodePointFirst()
  {
    assertEquals(0x4E00, find("CJK UNIFIED IDEOGRAPH-4E00")[0]);
    assertEquals(0x31350, find("CJK UNIFIED IDEOGRAPH-31350")[0]);
  }

  @Test public void familySearchDoesNotExpandAlgorithmicHexIntervals()
  {
    int[] matches = find("CJK UNIFIED IDEOGRAPH-4E00");
    assertArrayEquals(new int[] {0x4E00}, matches);
  }

  @Test public void ambiguousBareHexQueryAlsoFindsNames()
  {
    int[] results = find("face");
    assertEquals(0xFACE, results[0]);
    assertTrue(contains(results, 0x1F600));
  }

  @Test public void normalizedWordsAndTranspositionsFindNames()
  {
    assertTrue(contains(find("snowman"), 0x2603));
    assertTrue(contains(find("smiling face"), 0x1F642));
    assertTrue(contains(find("grinnign face"), 0x1F600));
  }

  @Test public void everyQueryTermMustMatchAndTiesAreAscendingByCodePoint()
  {
    assertArrayEquals(new int[0], find("smiling unrelated"));
    int[] matches = find("sno");
    for (int i = 1; i < matches.length; i++)
      assertTrue(matches[i - 1] < matches[i]);
  }

  @Test public void exactNameRanksAheadOfFuzzyMatches()
  {
    int[] results = find("GRINNING FACE");
    assertEquals(0x1F600, results[0]);
    assertTrue(results.length > 1);
  }

  @Test public void fullNameBeatsEarlierNamesWithTheSameWords()
  {
    assertEquals(0x1F5A4, find("black   heart")[0]);
    assertEquals(0x1F5A4, find("black-heart")[0]);
  }

  @Test public void typoInAnAlgorithmicNameCanStillMatchTheHexSuffix()
  {
    assertEquals(0x4E00, find("CJK UNIFED IDEOGRAPH-4E00")[0]);
  }

  @Test public void broadFamilySearchIncludesIdeographsFromAcrossTheCatalog()
  {
    int[] matches = find("CJK UNIFIED IDEOGRAPH");
    assertTrue(contains(matches, 0x4E00));
    assertTrue(contains(matches, 0x20000));
    assertTrue(contains(matches, 0x31350));
  }

  @Test public void broadQueryReturnsManyGloballyOrderedUniqueResults()
  {
    int[] results = find("letter");
    assertTrue(results.length > 100);
    java.util.HashSet<Integer> unique = new java.util.HashSet<>();
    for (int cp : results)
    {
      assertTrue(unique.add(cp));
      assertTrue(data.blockIndex(cp) >= 0);
    }
  }

  @Test public void noHitsAndCancellationReturnEmptyResults()
  {
    assertArrayEquals(new int[0], find("zzzxqv"));
    assertArrayEquals(new int[0], UnicodeSearch.find(data, "letter", () -> true));
  }

  @Test public void blockLookupIncludesEveryCodePointWithinOfficialBlocks()
  {
    assertEquals(0, data.blockIndex(0));
    assertEquals(blockIndex("Greek and Coptic"), data.blockIndex(0x0378));
    assertEquals(blockIndex("High Surrogates"), data.blockIndex(0xD800));
    assertEquals(-1, data.blockIndex(0x2FE0));
    assertEquals(-1, data.blockIndex(-1));
    assertEquals(-1, data.blockIndex(0x110000));
  }

  private static int[] find(String query)
  {
    return UnicodeSearch.find(data, query, () -> false);
  }

  private static boolean contains(int[] values, int target)
  {
    for (int value : values)
      if (value == target)
        return true;
    return false;
  }

  private static int blockIndex(String name)
  {
    for (int i = 0; i < data.blocks.size(); i++)
      if (data.blocks.get(i).name.equals(name)) return i;
    throw new AssertionError(name);
  }
}
