package juloo.keyboard2.prefs;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class LayoutSearch
{
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");

  static List<Integer> matching_indices(String[] labels, List<String> ids, String query)
  {
    String term = normalize(query.trim());
    List<Integer> matches = new ArrayList<>();
    for (int i = 0; i < labels.length; i++)
      if (term.isEmpty() || normalize(labels[i]).contains(term) || ids.get(i).contains(term))
        matches.add(i);
    return matches;
  }

  private static String normalize(String value)
  {
    return MARKS.matcher(Normalizer.normalize(value.toLowerCase(Locale.ROOT),
          Normalizer.Form.NFD)).replaceAll("");
  }
}
