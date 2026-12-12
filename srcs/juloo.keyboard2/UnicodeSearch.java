package juloo.keyboard2;

import java.util.Arrays;

/** Unicode code point and name search over the bundled UCD. */
final class UnicodeSearch
{
  interface Cancellation
  {
    boolean isCancelled();
  }

  private static final int SCORE_COUNT = 4;

  private static final class Results
  {
    final int[][] values = new int[SCORE_COUNT][];
    final int[] sizes = new int[SCORE_COUNT];

    Results()
    {
      for (int i = 0; i < SCORE_COUNT; i++) values[i] = new int[16];
    }

    void addRange(int score, int first, int last)
    {
      int size = sizes[score];
      int required = size + last - first + 1;
      if (required > values[score].length)
        values[score] = Arrays.copyOf(values[score], Math.max(required, values[score].length * 2));
      int[] bucket = values[score];
      for (int i = size; i < required; i++) bucket[i] = first++;
      sizes[score] = required;
    }

    int[] finish(int exactFirst)
    {
      int count = 0;
      for (int size : sizes) count += size;
      if (exactFirst >= 0) count++;
      int[] result = new int[count];
      int offset = 0;
      if (exactFirst >= 0) result[offset++] = exactFirst;
      for (int score = 0; score < SCORE_COUNT; score++)
      {
        int[] bucket = values[score];
        for (int i = 0; i < sizes[score]; i++)
          if (bucket[i] != exactFirst) result[offset++] = bucket[i];
      }
      return offset == result.length ? result : Arrays.copyOf(result, offset);
    }
  }

  static int[] find(UnicodeData data, String query, Cancellation cancelled)
  {
    if (cancelled.isCancelled()) return new int[0];
    String raw = query == null ? "" : query.trim();
    if (raw.isEmpty()) return new int[0];

    int explicit = explicitHex(raw);
    if (explicit == -2) return new int[0];
    if (explicit >= 0)
      return data.blockIndex(explicit) >= 0 ? new int[] {explicit} : new int[0];

    if (allDecimal(raw))
    {
      int cp = bareHex(raw);
      return cp >= 0 && data.blockIndex(cp) >= 0 ? new int[] {cp} : new int[0];
    }

    String normalized = normalize(raw);
    if (normalized.isEmpty()) return new int[0];
    int numeric = bareHex(raw);
    if (numeric >= 0 && data.blockIndex(numeric) < 0) numeric = -1;

    Results results = new Results();
    String[] terms = normalized.split(" ");
    int lastSpace = normalized.lastIndexOf(' ');
    int suffix = lastSpace >= 0 && normalized.length() - lastSpace - 1 >= 4
        ? parseHex(normalized, lastSpace + 1, normalized.length()) : -1;
    String[] stemTerms = suffix >= 0 ? Arrays.copyOf(terms, terms.length - 1) : null;
    for (int i = 0; i < data.nameIntervalCount(); i++)
    {
      if ((i & 0x3FF) == 0 && cancelled.isCancelled()) return new int[0];
      int start = data.nameIntervalStart(i), end = data.nameIntervalEnd(i);
      String pattern = data.namePattern(i);
      boolean algorithmic = pattern.endsWith("*");
      String stem = algorithmic ? pattern.substring(0, pattern.length() - 1) : pattern;
      String name = normalize(stem);
      int rank = !algorithmic && name.equals(normalized) ? 0 : score(name, terms);
      if (algorithmic && suffix >= start && suffix <= end && data.blockIndex(suffix) >= 0)
      {
        if (name.length() == lastSpace && normalized.startsWith(name))
          return new int[] {suffix};
        if (rank < 0)
        {
          int suffixRank = score(name, stemTerms);
          if (suffixRank >= 0) results.addRange(suffixRank, suffix, suffix);
        }
      }
      if (rank < 0) continue;
      for (int cp = start; cp <= end;)
      {
        int block = data.blockIndex(cp);
        if (block < 0) { cp++; continue; }
        int last = Math.min(end, data.blocks.get(block).end);
        results.addRange(rank, cp, last);
        cp = last + 1;
      }
    }

    if (cancelled.isCancelled()) return new int[0];
    return results.finish(numeric);
  }

  private static int explicitHex(String raw)
  {
    int offset = raw.startsWith("U+") || raw.startsWith("u+") ? 2
        : raw.startsWith("0x") || raw.startsWith("0X") ? 2 : 0;
    if (offset == 0) return -1;
    if (offset == raw.length()) return -2;
    int value = parseHex(raw, offset, raw.length());
    return value < 0 || !Character.isValidCodePoint(value) ? -2 : value;
  }

  private static int bareHex(String raw)
  {
    if (raw.length() > 6) return -1;
    int value = parseHex(raw, 0, raw.length());
    return value < 0 || !Character.isValidCodePoint(value) ? -1 : value;
  }

  private static boolean allDecimal(String raw)
  {
    for (int i = 0; i < raw.length(); i++)
      if (raw.charAt(i) < '0' || raw.charAt(i) > '9') return false;
    return true;
  }

  private static int parseHex(String s, int from, int to)
  {
    if (from == to) return -1;
    int value = 0;
    for (int i = from; i < to; i++)
    {
      int digit = Character.digit(s.charAt(i), 16);
      if (digit < 0) return -1;
      value = (value << 4) | digit;
      if (value > Character.MAX_CODE_POINT) return -1;
    }
    return value;
  }

  private static String normalize(String text)
  {
    StringBuilder result = new StringBuilder(text.length());
    boolean separator = true;
    for (int i = 0; i < text.length(); i++)
    {
      char c = text.charAt(i);
      if (c >= 'A' && c <= 'Z') c = (char)(c + ('a' - 'A'));
      if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9')
      {
        if (separator && result.length() > 0) result.append(' ');
        result.append(c);
        separator = false;
      }
      else
        separator = true;
    }
    return result.toString();
  }

  private static int score(String name, String[] queryTerms)
  {
    boolean allExact = true, allPrefix = true;
    int fuzzyTerms = 0;
    for (String queryTerm : queryTerms)
    {
      boolean exact = false, prefix = false, fuzzy = false;
      for (int start = 0; start < name.length();)
      {
        int end = name.indexOf(' ', start);
        if (end < 0) end = name.length();
        int length = end - start;
        boolean starts = length >= queryTerm.length()
            && name.regionMatches(start, queryTerm, 0, queryTerm.length());
        if (starts && length == queryTerm.length())
        {
          exact = prefix = fuzzy = true;
          break;
        }
        prefix |= starts;
        fuzzy |= starts || oneEdit(name, start, end, queryTerm);
        start = end + 1;
      }
      allExact &= exact;
      allPrefix &= prefix;
      if (!fuzzy) return -1;
      if (!exact && !prefix) fuzzyTerms++;
    }
    if (allExact) return 1;
    if (allPrefix) return 2;
    if (fuzzyTerms == 1) return 3;
    return -1;
  }

  private static boolean oneEdit(String source, int start, int end, String b)
  {
    int aLength = end - start;
    if (Math.abs(aLength - b.length()) > 1 || Math.min(aLength, b.length()) < 4)
      return false;
    int i = 0, j = 0, edits = 0;
    while (i < aLength && j < b.length())
    {
      if (source.charAt(start + i) == b.charAt(j)) { i++; j++; continue; }
      if (++edits > 1) return false;
      if (aLength == b.length() && i + 1 < aLength && j + 1 < b.length()
          && source.charAt(start + i) == b.charAt(j + 1)
          && source.charAt(start + i + 1) == b.charAt(j)) { i += 2; j += 2; }
      else if (aLength > b.length()) i++;
      else if (b.length() > aLength) j++;
      else { i++; j++; }
    }
    return edits + (i < aLength || j < b.length() ? 1 : 0) == 1;
  }
}
