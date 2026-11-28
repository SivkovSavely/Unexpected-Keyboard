package juloo.keyboard2.dict;

import android.content.SharedPreferences;
import java.util.Arrays;
import juloo.keyboard2.LayoutReorderTest;
import org.junit.Test;
import static org.junit.Assert.*;

public class DictionaryReorderTest
{
  @Test
  public void movesOverridesByOriginalSlotAcrossLocalesWithoutFillingGaps()
  {
    SharedPreferences prefs = LayoutReorderTest.preferences();
    prefs.edit().putString("selection:en-US-0", "first")
      .putString("selection:en-US-1", "second")
      .putString("selection:-2", "third")
      .putString("selection:fr-3", "outside")
      .putString("unrelated-0", "unrelated").apply();

    Dictionaries.reorder_layouts(prefs, Arrays.asList(2, 0, 1));

    assertFalse(prefs.contains("selection:en-US-0"));
    assertEquals("first", prefs.getString("selection:en-US-1", null));
    assertEquals("second", prefs.getString("selection:en-US-2", null));
    assertEquals("third", prefs.getString("selection:-0", null));
    assertFalse(prefs.contains("selection:-2"));
    assertEquals("outside", prefs.getString("selection:fr-3", null));
    assertEquals("unrelated", prefs.getString("unrelated-0", null));
  }
}
