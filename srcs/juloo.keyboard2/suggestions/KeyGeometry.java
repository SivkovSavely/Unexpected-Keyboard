package juloo.keyboard2.suggestions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import juloo.keyboard2.ComposeKey;
import juloo.keyboard2.ComposeKeyData;
import juloo.keyboard2.KeyValue;
import juloo.keyboard2.KeyboardData;
import juloo.keyboard2.Modmap;
import juloo.keyboard2.Utils;

/** Tap geometry of one resolved layout. Gesture-only outputs have no tap
 * center: they get generic substitution cost and cannot stand in for Space. */
public final class KeyGeometry
{
  private static final class Center
  {
    final double x, y;
    double space = Double.POSITIVE_INFINITY;

    Center(double x, double y)
    {
      this.x = x;
      this.y = y;
    }
  }

  private final Map<Integer, List<Center>> positions = new LinkedHashMap<>();

  private KeyGeometry() {}

  public static KeyGeometry from(KeyboardData layout, float keyWidth, float rowHeight)
  {
    KeyGeometry result = new KeyGeometry();
    // Keyboard2View offsets, in units of one physical key width.
    double aspect = keyWidth > 0 && rowHeight > 0 ? (double)rowHeight / keyWidth : 1;
    double top = 0;
    List<Center> previous = new ArrayList<>();
    for (KeyboardData.Row row : layout.rows)
    {
      top += row.shift * aspect;
      double height = row.height * aspect;
      double left = 0;
      double spaceWidth = 0;
      List<Center> current = new ArrayList<>();
      for (KeyboardData.Key key : row.keys)
      {
        left += key.shift;
        double right = left + key.width;
        KeyValue tap = key.getKeyValue(0);
        // Contiguous Space keys form a single touch target.
        if (key.shift != 0 || tap == null || !isSpace(tap))
          spaceWidth = 0;
        if (tap != null && key.width > 0 && height > 0)
        {
          Center center = new Center((left + right) / 2, top + height / 2);
          int base = letter(tap);
          int shift = letter(shifted(tap, layout.modmap));
          if (base >= 0 || shift >= 0)
          {
            current.add(center);
            if (base >= 0)
              result.add(base, center);
            if (shift >= 0 && shift != base)
              result.add(shift, center);
          }
          if (isSpace(tap))
            spaceWidth += key.width;
          if (spaceWidth >= 1.5 && row.shift <= .5)
          {
            // Only the row immediately above, allowing a near miss past
            // either end. Measure to the top edge, not the bar's center.
            for (Center c : previous)
            {
              double dx = Math.max(0, Math.max(right - spaceWidth - c.x, c.x - right));
              if (dx <= .75)
                c.space = Math.min(c.space, Math.min(1, .5 + .3 * Math.hypot(dx, top - c.y)));
            }
          }
        }
        left = right;
      }
      previous = current;
      top += height;
    }
    return result;
  }

  private static boolean isSpace(KeyValue key)
  {
    switch (key.getKind())
    {
      case Editing: return key.getEditing() == KeyValue.Editing.SPACE_BAR;
      case Char: return key.getChar() == ' ';
      case String: return key.getString().equals(" ");
      default: return false;
    }
  }

  // Match KeyModifier.apply_shift without reading or changing the active IME modmap.
  private static KeyValue shifted(KeyValue key, Modmap modmap)
  {
    KeyValue mapped = modmap == null ? null : modmap.get(Modmap.M.Shift, key);
    if (mapped == null)
      mapped = ComposeKey.apply(ComposeKeyData.shift, key);
    if (mapped != null)
      return mapped;
    switch (key.getKind())
    {
      case Char: return key.withChar(Character.toUpperCase(key.getChar()));
      case String: return KeyValue.makeStringKey(Utils.capitalize_string(key.getString()), key.getFlags());
      default: return key;
    }
  }

  private static int letter(KeyValue key)
  {
    switch (key.getKind())
    {
      case Char: return normalize(key.getChar());
      case String:
        String s = key.getString();
        return s.codePointCount(0, s.length()) == 1 ? normalize(s.codePointAt(0)) : -1;
      default: return -1;
    }
  }

  private static int normalize(int cp)
  {
    if (!Character.isLetter(cp))
      return -1;
    String s = WordSearch.normalize(new String(Character.toChars(cp)));
    return s.codePointCount(0, s.length()) == 1 ? s.codePointAt(0) : -1;
  }

  private void add(int cp, Center center)
  {
    List<Center> centers = positions.get(cp);
    if (centers == null)
      positions.put(cp, centers = new ArrayList<>());
    centers.add(center);
  }

  public int[] letters()
  {
    int[] letters = new int[positions.size()];
    int i = 0;
    for (int cp : positions.keySet())
      letters[i++] = cp;
    return letters;
  }

  private List<Center> lookup(int cp)
  {
    List<Center> centers = positions.get(cp);
    return centers != null ? centers : positions.get(normalize(cp));
  }

  public double substitution(int from, int to)
  {
    List<Center> a = lookup(from), b = lookup(to);
    if (a == null || b == null)
      return 1;
    double cost = 1.25;
    for (Center p : a)
      for (Center q : b)
        cost = Math.min(cost, .45 + .2 * Math.hypot(p.x - q.x, p.y - q.y));
    return cost;
  }

  public double spaceCost(int cp)
  {
    List<Center> centers = lookup(cp);
    double cost = Double.POSITIVE_INFINITY;
    if (centers != null)
      for (Center center : centers)
        cost = Math.min(cost, center.space);
    return cost;
  }
}
