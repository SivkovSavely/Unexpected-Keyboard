package juloo.keyboard2.suggestions;

import java.util.ArrayList;
import juloo.cdict.Cdict;
import juloo.keyboard2.ComposeKey;
import juloo.keyboard2.ComposeKeyData;
import juloo.keyboard2.suggestions.WordSearch.Entry;

/** Keep dictionary aliases separate from physical key and output identity. */
final class NativeLexicon implements WordSearch.Lexicon
{
  private final Cdict dict;

  NativeLexicon(Cdict dict) { this.dict = dict; }

  private Entry entry(int index)
  {
    return new Entry(dict.word(index), dict.freq(index));
  }

  public Entry lookup(String word)
  {
    Cdict.Result r = dict.find(word);
    if (!r.found)
    {
      String alias = alias(word);
      if (!alias.equals(word)) r = dict.find(alias);
    }
    return r.found ? entry(r.index) : null;
  }

  public Entry[] completions(String word, int limit)
  {
    ArrayList<Entry> entries = new ArrayList<>();
    for (int i : dict.suffixes(dict.find(word), limit)) entries.add(entry(i));
    String alias = alias(word);
    if (!alias.equals(word))
      for (int i : dict.suffixes(dict.find(alias), limit)) entries.add(entry(i));
    return entries.toArray(new Entry[entries.size()]);
  }

  public Entry[] edits(String word, int limit)
  {
    int[] indices = dict.distance(word, 1, limit);
    Entry[] entries = new Entry[indices.length];
    for (int i = 0; i < indices.length; i++) entries[i] = entry(indices[i]);
    return entries;
  }

  static String alias(String word)
  {
    StringBuilder b = null;
    for (int i = 0; i < word.length(); i++)
    {
      char c = ComposeKey.transform_char(ComposeKeyData.substitutions, word.charAt(i));
      if (c == 0 || c == word.charAt(i)) continue;
      if (b == null) b = new StringBuilder(word);
      b.setCharAt(i, c);
    }
    return b == null ? word : b.toString();
  }
}
