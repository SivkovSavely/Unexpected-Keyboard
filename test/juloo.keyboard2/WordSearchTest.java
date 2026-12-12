package juloo.keyboard2.suggestions;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import juloo.keyboard2.KeyboardData;
import juloo.keyboard2.suggestions.WordSearch.Entry;
import org.junit.Test;
import org.kxml2.io.KXmlParser;
import static org.junit.Assert.*;

public class WordSearchTest
{
  private static class Dictionary implements WordSearch.Lexicon
  {
    final HashMap<String, Entry> words = new HashMap<>();
    Entry[] suffixes = {}, distances = {};
    int calls;

    Dictionary(String... entries)
    {
      for (String word : entries)
        words.put(word, new Entry(word, 8));
    }

    public Entry lookup(String key) { calls++; return words.get(key); }
    public Entry[] completions(String key, int limit) { calls++; return suffixes; }
    public Entry[] edits(String key, int limit) { calls++; return distances; }

    String[] search(KeyGeometry geometry, String input)
    {
      return WordSearch.find(this, geometry, input, 3, () -> false);
    }

    void best(KeyGeometry geometry, String input, String expected)
    {
      String[] results = search(geometry, input);
      assertTrue(input, results.length > 0);
      assertEquals(input + Arrays.toString(results), expected, results[0]);
    }
  }

  private static KeyGeometry layout(String... rows) throws Exception
  {
    ArrayList<KeyboardData.Row> data = new ArrayList<>();
    for (String row : rows)
    {
      StringBuilder xml = new StringBuilder("<row>");
      for (char c : row.toCharArray())
        xml.append(c == ' ' ? "<key c='space' shift='2' width='4'/>" : "<key c='" + c + "'/>");
      KXmlParser parser = new KXmlParser();
      parser.setInput(new StringReader(xml.append("</row>").toString()));
      parser.nextTag();
      data.add(KeyboardData.Row.parse(parser));
    }
    return KeyGeometry.from(KeyboardData.UNICODE_LAYOUT.with_rows(data), 50f, 50f);
  }

  private static KeyGeometry english() throws Exception
  {
    return layout("qwertyuiop", "asdfghjkl", "zxcvbnm", " ");
  }

  private static KeyGeometry russian() throws Exception
  {
    return layout("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю", " ");
  }

  @Test public void russianWithoutNativeEdits() throws Exception
  {
    Dictionary d = new Dictionary("привет", "которые", "прошлых", "ожидаю", "да",
        "иногда", "исправлениях", "потому", "подсказках", "приводит", "знаю",
        "опечаткой", "работало", "нет", "есть");
    KeyGeometry g = russian();
    for (String input : new String[]{"пирвет", "рпивет", "привте", "оривет",
        "привкт", "приве", "пивет", "приивет", "приветт"})
      d.best(g, input, "привет");
    d.best(g, "которвн", "которые");
    d.best(g, "Которвн", "Которые");
    d.best(g, "прослых", "прошлых");
    d.best(g, "тжидаю", "ожидаю");
    d.best(g, "дс", "да");
    d.best(g, "иногла", "иногда");
    d.best(g, "исправлкниях", "исправлениях");
    d.best(g, "потомв", "потому");
    d.best(g, "подсказкпх", "подсказках");
    d.best(g, "привлдит", "приводит");
    d.best(g, "знвю", "знаю");
    d.best(g, "опечатктй", "опечаткой");
    d.best(g, "рбаотало", "работало");
    d.best(g, "нте", "нет");
    d.best(g, "етсь", "есть");
  }

  @Test public void transpositionBeatsOrdinaryEdit() throws Exception
  {
    Dictionary d = new Dictionary("the", "ten", "tea", "hello", "world");
    KeyGeometry g = english();
    d.best(g, "teh", "the");
    d.best(g, "Hlelo", "Hello");
    d.best(g, "wrold", "world");
    d.best(g, "jello", "hello");
    d.best(g, "helo", "hello");
    d.best(g, "helllo", "hello");
  }

  @Test public void customLayoutReversesRanking() throws Exception
  {
    Dictionary d = new Dictionary("cat", "bat");
    d.best(layout("xcbefg"), "xat", "cat");
    d.best(layout("xbcefg"), "xat", "bat");
  }

  @Test public void mistypedSpacesOnly() throws Exception
  {
    Dictionary d = new Dictionary("hello", "world", "I", "am", "here",
        "привет", "мир", "я", "не", "знаю", "как", "дела", "ну", "короче",
        "тебя", "жду", "добрый", "день", "how", "are", "you");
    KeyGeometry en = english(), ru = russian();
    assertEquals(0, d.search(en, "helloworld").length);
    assertEquals(0, d.search(ru, "приветмир").length);
    d.best(en, "hellovworld", "hello world");
    d.best(en, "howbarebyou", "how are you");
    d.best(en, "HelloVworld", "Hello world");
    d.best(en, "hellobworld", "hello world");
    d.best(en, "Ivambhere", "I am here");
    d.best(ru, "нуикороче", "ну короче");
    d.best(ru, "нуИкороче", "ну короче");
    d.best(ru, "яитебямжду", "я тебя жду");
    d.best(ru, "какмдела", "как дела");
    d.best(ru, "добрыйтдень", "добрый день");
    d.best(ru, "приветМмир", "привет мир");
    d.best(ru, "приветимир", "привет мир");
    d.best(ru, "какИдела", "как дела");
    d.best(ru, "Ямнеизнаю", "Я не знаю");
    assertEquals(0, d.search(en, "helloqworld").length);
    assertEquals(0, d.search(ru, "приветмнеизвестно").length);
  }

  @Test public void segmentationDoesNotCommitToLongestPrefix() throws Exception
  {
    Dictionary d = new Dictionary("the", "thev", "band");
    d.best(english(), "thevband", "the band");
  }

  @Test public void exactWordBeatsSplitAndFrequentCompletion() throws Exception
  {
    Dictionary d = new Dictionary("in", "to", "into");
    d.suffixes = new Entry[]{new Entry("intolerant", 15)};
    d.best(english(), "Into", "Into");
  }

  @Test public void rankAndDeduplicateBeforeTruncating() throws Exception
  {
    Dictionary d = new Dictionary("елка");
    d.suffixes = new Entry[]{new Entry("елками", 3), new Entry("ёлка", 15),
        new Entry("елками", 3), new Entry("елках", 10)};
    d.distances = new Entry[]{new Entry("Елка", 14), new Entry("елках", 10)};
    assertArrayEquals(new String[]{"Елка", "Ёлка", "Елках", "Елками"},
        WordSearch.find(d, russian(), "Елка", 8, () -> false));
    assertArrayEquals(new String[]{"Елка", "Ёлка"},
        WordSearch.find(d, russian(), "Елка", 2, () -> false));
  }

  @Test public void exactCaseAndDistinctOutputs() throws Exception
  {
    Dictionary d = new Dictionary("iOS", "ios", "NASA");
    d.suffixes = new Entry[]{new Entry("ios", 15), new Entry("iOS", 10)};
    assertArrayEquals(new String[]{"iOS", "ios"}, d.search(english(), "iOS"));
    d.best(english(), "NASA", "NASA");
  }

  @Test public void frequentCompletionsLeaveRoomForShortCorrection() throws Exception
  {
    Dictionary d = new Dictionary("да");
    d.suffixes = new Entry[]{new Entry("дса", 15), new Entry("дсб", 14), new Entry("дсв", 13)};
    assertTrue(Arrays.asList(d.search(russian(), "дс")).contains("да"));
  }

  @Test public void nativeDistanceCannotUndercutGeometry() throws Exception
  {
    Dictionary d = new Dictionary("bat", "cat");
    d.distances = new Entry[]{new Entry("bat", 8), new Entry("bat", 8)};
    // Both substitutions cost more than the former flat native score of 1.15.
    d.best(layout("x", "y", "qwecb"), "xat", "cat");
  }

  @Test public void lowercaseOnlyAndNativeOnlyCandidate() throws Exception
  {
    assertEquals("café", WordSearch.normalize("CAFÉ"));
    assertEquals("ийчыяьъё", WordSearch.normalize("ИЙЧЫЯЬЪЁ"));
    assertEquals("кот", WordSearch.normalize("КОТ"));
    Dictionary d = new Dictionary();
    d.distances = new Entry[]{new Entry("dog", 10), new Entry("dog", 10)};
    assertArrayEquals(new String[]{"Dog"}, d.search(layout("xyz"), "Dug"));
  }

  @Test public void cancelDuringSearchAndBoundLookups() throws Exception
  {
    KeyGeometry g = english();
    Dictionary d = new Dictionary("testing");
    assertEquals(0, WordSearch.find(d, g, "testing", 3, () -> d.calls >= 10).length);
    assertEquals(10, d.calls);
    d.calls = 0;
    d.search(g, "abcdefghijklmnopqrstuvw");
    assertTrue(d.calls <= 2048);
  }
}
