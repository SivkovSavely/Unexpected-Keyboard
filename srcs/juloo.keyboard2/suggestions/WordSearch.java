package juloo.keyboard2.suggestions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;

/** One search owns its cache, ranking and query budget. Lower cost is better. */
final class WordSearch
{
  interface Cancellation { boolean cancelled(); }

  interface Lexicon
  {
    Entry lookup(String spelling);
    Entry[] completions(String normalized, int limit);
    Entry[] edits(String normalized, int limit);
  }

  static final class Entry
  {
    final String word;
    final int frequency;

    Entry(String word, int frequency)
    {
      this.word = word;
      this.frequency = frequency;
    }
  }

  // Reserve two of 2048 calls for the bounded native result lists.
  private static final int MAX_LOOKUPS = 2046, COMPLETIONS = 32, NATIVE_EDITS = 48;
  private static final int MAX_LENGTH = 32, MIN_PAIR_LENGTH = 5, MIN_NATIVE_LENGTH = 3;
  // Frequency (0..15) can offset at most .30 of one edit, never an exact match.
  private static final double FREQUENCY = .02, SEGMENT_RARITY = .012;
  private static final double SWAP = .38, COMPLETE = .72, DELETE = .9, INSERT = .92;
  // Pairs require two closer-than-generic keys. Unverified native suffixes
  // must cost more than even the most distant single substitution (1.25).
  private static final double NEAR_LIMIT = 1, NATIVE_FALLBACK = 1.6;
  private final Lexicon dict;
  private final KeyGeometry geometry;
  private final Cancellation cancel;
  private final HashMap<String, Entry> cache = new HashMap<>();
  private final HashMap<String, Candidate> results = new HashMap<>();
  private final String raw;
  private final String key;

  private WordSearch(Lexicon dict, KeyGeometry geometry, String word, Cancellation cancel)
  {
    this.dict = dict;
    this.geometry = geometry;
    this.cancel = cancel;
    raw = word;
    key = normalize(word);
  }

  static String normalize(String word)
  {
    StringBuilder b = new StringBuilder(word.length());
    for (int i = 0; i < word.length(); )
    {
      int cp = word.codePointAt(i);
      i += Character.charCount(cp);
      b.appendCodePoint(Character.toLowerCase(cp));
    }
    return b.toString();
  }

  static String[] find(Lexicon dict, KeyGeometry geometry, String word, int limit,
      Cancellation cancel)
  {
    if (limit <= 0 || word.isEmpty() || cancel.cancelled())
      return new String[0];
    WordSearch search = new WordSearch(dict, geometry, word, cancel);
    search.collect();
    if (cancel.cancelled()) return new String[0];
    ArrayList<Candidate> ranked = new ArrayList<>(search.results.values());
    Collections.sort(ranked, (a, b) -> {
      int order = Double.compare(a.cost, b.cost);
      return order != 0 ? order : a.text.compareTo(b.text);
    });
    String[] outputs = new String[Math.min(limit, ranked.size())];
    for (int i = 0; i < outputs.length; i++) outputs[i] = ranked.get(i).text;
    // Keep a correction visible when popular suffixes fill every slot.
    if (outputs.length > 0 && ranked.size() > outputs.length)
      for (int i = 0; i < ranked.size(); i++)
      {
        Candidate c = ranked.get(i);
        if (c.cost <= 0) break;
        if (!normalize(c.text).startsWith(search.key))
        {
          if (i >= outputs.length) outputs[outputs.length - 1] = c.text;
          break;
        }
      }
    return outputs;
  }

  private static final class Candidate
  {
    final String text;
    final double cost;

    Candidate(String text, double cost)
    {
      this.text = text;
      this.cost = cost;
    }
  }

  private Entry lookup(String s)
  {
    if (cache.containsKey(s)) return cache.get(s);
    if (cache.size() >= MAX_LOOKUPS || cancel.cancelled()) return null;
    Entry entry = dict.lookup(s);
    cache.put(s, entry);
    return entry;
  }

  private String capitalized(String word, int start)
  {
    if (!Character.isUpperCase(raw.codePointAt(raw.offsetByCodePoints(0, start))))
      return word;
    int first = word.codePointAt(0);
    return new StringBuilder().appendCodePoint(Character.toUpperCase(first))
      .append(word.substring(Character.charCount(first))).toString();
  }

  private void offer(Candidate candidate)
  {
    Candidate old = results.get(candidate.text);
    if (old == null || candidate.cost < old.cost) results.put(candidate.text, candidate);
  }

  private void offer(Entry entry, double cost)
  {
    if (entry != null)
      offer(new Candidate(capitalized(entry.word, 0), cost - FREQUENCY * entry.frequency));
  }

  private void collect()
  {
    Entry exact = lookup(raw);
    if (exact == null && !raw.equals(key)) exact = lookup(key);
    offer(exact, 0);
    if (cancel.cancelled()) return;
    for (Entry entry : dict.completions(key, COMPLETIONS)) offer(entry, COMPLETE);
    int n = key.codePointCount(0, key.length());
    if (n < 2 || n > MAX_LENGTH || cancel.cancelled()) return;
    int[] letters = new int[n];
    for (int i = 0, offset = 0; i < n; i++)
    {
      letters[i] = key.codePointAt(offset);
      offset += Character.charCount(letters[i]);
    }
    if (n >= MIN_NATIVE_LENGTH)
      for (Entry entry : dict.edits(key, NATIVE_EDITS))
        offer(entry, nativeCost(letters, normalize(entry.word)));
    if (exact == null) split(letters);
    edits(letters, geometry.letters(), exact == null);
  }

  private double nativeCost(int[] word, String s)
  {
    if (s.startsWith(key)) return COMPLETE;
    if (s.codePointCount(0, s.length()) != word.length) return NATIVE_FALLBACK;
    double cost = NATIVE_FALLBACK;
    int offset = 0;
    for (int cp : word)
    {
      int to = s.codePointAt(offset);
      offset += Character.charCount(to);
      if (cp == to) continue;
      if (cost != NATIVE_FALLBACK) return NATIVE_FALLBACK;
      cost = geometry.substitution(cp, to);
    }
    return cost;
  }

  private void edits(int[] word, int[] alphabet, boolean unknown)
  {
    int n = word.length;
    int[] longer = new int[n + 1];
    System.arraycopy(word, 0, longer, 1, n);
    for (int i = 0; i < n; i++)
    {
      if (cancel.cancelled()) return;
      int original = word[i];
      if (i + 1 < n && original != word[i + 1])
      {
        word[i] = word[i + 1];
        word[i + 1] = original;
        offer(lookup(new String(word, 0, n)), SWAP);
        word[i + 1] = word[i];
        word[i] = original;
      }
      offer(lookup(new String(word, 0, i) + new String(word, i + 1, n - i - 1)), DELETE);
    }
    // At position i, longer has the original prefix and a one-code-point gap.
    for (int i = 0; i <= n; i++)
    {
      int original = i < n ? word[i] : -1;
      for (int cp : alphabet)
      {
        if (cancel.cancelled() || cache.size() >= MAX_LOOKUPS) return;
        if (i < n && cp != original)
        {
          word[i] = cp;
          offer(lookup(new String(word, 0, n)), geometry.substitution(original, cp));
          word[i] = original;
        }
        longer[i] = cp;
        offer(lookup(new String(longer, 0, n + 1)), INSERT);
      }
      longer[i] = original;
    }
    if (!unknown || n < MIN_PAIR_LENGTH) return;
    // Restrict pairs to neighboring positions and nearby keys, suffix first.
    for (int i = n - 2; i >= 0; i--)
    {
      int a = word[i], b = word[i + 1];
      for (int x : alphabet)
      {
        if (cancel.cancelled() || cache.size() >= MAX_LOOKUPS) return;
        double dx = geometry.substitution(a, x);
        if (a == x || dx >= NEAR_LIMIT) continue;
        for (int y : alphabet)
        {
          if (cancel.cancelled() || cache.size() >= MAX_LOOKUPS) return;
          double dy = geometry.substitution(b, y);
          if (b == y || dy >= NEAR_LIMIT) continue;
          word[i] = x;
          word[i + 1] = y;
          offer(lookup(new String(word, 0, n)), dx + dy);
        }
      }
      word[i] = a;
      word[i + 1] = b;
    }
  }

  /** After the first segment each edge consumes exactly one space-adjacent key. */
  private void split(int[] word)
  {
    int n = word.length;
    Candidate[] best = new Candidate[n + 1];
    best[0] = new Candidate("", 0);
    for (int i = 0; i < n && !cancel.cancelled(); i++)
    {
      if (best[i] == null) continue;
      int start = i == 0 ? 0 : i + 1;
      double space = i == 0 ? 0 : geometry.spaceCost(word[i]);
      if (Double.isInfinite(space)) continue;
      for (int end = start + 1; end <= n; end++)
      {
        if (start == 0 && end == n) continue;
        String s = new String(word, start, end - start);
        Entry part = null;
        if (!raw.equals(key))
          part = lookup(raw.substring(raw.offsetByCodePoints(0, start), raw.offsetByCodePoints(0, end)));
        if (part == null) part = lookup(s);
        if (part == null) continue;
        double cost = best[i].cost + space + SEGMENT_RARITY * (15 - part.frequency);
        if (best[end] == null || cost < best[end].cost)
          best[end] = new Candidate(best[i].text + (i == 0 ? "" : " ") +
              capitalized(part.word, start), cost);
      }
    }
    if (best[n] != null) offer(best[n]);
  }
}
