package juloo.keyboard2;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Offline English and Russian CLDR search. Construct once and reuse. */
public final class EmojiSearch
{
  private static final Pattern SEPARATORS = Pattern.compile("[^a-zа-я0-9]+");
  private final List<Entry> entries = new ArrayList<>();

  public EmojiSearch(Context context)
  {
    Emoji.init(context.getResources());
    try { load(context.getAssets().open("emoji_search.tsv"), Emoji::getEmojiByString); }
    catch (IOException e) { throw new IllegalStateException("Cannot load emoji search", e); }
  }

  interface Lookup { Emoji get(String value); }

  EmojiSearch(InputStream input, Lookup lookup) throws IOException
  {
    load(input, lookup);
  }

  private void load(InputStream input, Lookup lookup) throws IOException
  {
    try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8)))
    {
      String line;
      while ((line = reader.readLine()) != null)
      {
        String[] fields = line.split("\t", -1);
        Emoji emoji = lookup.get(fields[0]);
        if (emoji != null)
          entries.add(new Entry(emoji, fields[1], fields[2], fields[3]));
      }
    }
  }

  /** All query words must match word prefixes. Ties retain keyboard order. */
  public List<Emoji> find(String query)
  {
    String text = SEPARATORS.matcher(query.toLowerCase(Locale.ROOT).replace('ё', 'е'))
      .replaceAll(" ").trim();
    List<Emoji> result = new ArrayList<>();
    if (text.isEmpty())
      return result;
    String[] terms = text.split(" ");
    String[] complete = new String[terms.length];
    for (int i = 0; i < terms.length; i++)
    {
      terms[i] = " " + terms[i];
      complete[i] = terms[i] + " ";
    }
    List<Emoji> whole = new ArrayList<>();
    List<Emoji> names = new ArrayList<>();
    List<Emoji> partial = new ArrayList<>();
    for (Entry entry : entries)
    {
      if (text.equals(entry.en) || text.equals(entry.ru))
        result.add(entry.emoji);
      else if (entry.matches(terms))
      {
        if (entry.namePrefix(terms))
          names.add(entry.emoji);
        else if (entry.matches(complete))
          whole.add(entry.emoji);
        else
          partial.add(entry.emoji);
      }
    }
    result.addAll(names);
    result.addAll(whole);
    result.addAll(partial);
    return result;
  }

  private static final class Entry
  {
    final Emoji emoji;
    final String en, ru, words;

    Entry(Emoji emoji, String en, String ru, String keywords)
    {
      this.emoji = emoji;
      this.en = en;
      this.ru = ru;
      words = " " + en + " " + ru + " " + keywords + " ";
    }

    boolean namePrefix(String[] terms)
    {
      for (String term : terms)
        if (term.regionMatches(1, en, 0, term.length() - 1) ||
            term.regionMatches(1, ru, 0, term.length() - 1))
          return true;
      return false;
    }

    boolean matches(String[] terms)
    {
      for (String term : terms)
        if (!words.contains(term))
          return false;
      return true;
    }
  }
}
