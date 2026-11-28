package juloo.keyboard2.dict;

import android.content.SharedPreferences;
import juloo.keyboard2.LayoutReorderTest;
import org.junit.Test;
import static org.junit.Assert.*;

public class DictionarySelectionTest
{
  @Test
  public void fallsBackToLegacySelectionForTheSameLayout()
  {
    SharedPreferences prefs = LayoutReorderTest.preferences();
    prefs.edit().putString("selection:-2", "legacy").apply();

    assertEquals("legacy", Dictionaries.get_selected(prefs, "en-US", 2));
    assertNull(Dictionaries.get_selected(prefs, "en-US", 0));
  }

  @Test
  public void prefersExactLocaleSelectionOverLegacySelection()
  {
    SharedPreferences prefs = LayoutReorderTest.preferences();
    prefs.edit().putString("selection:-2", "legacy")
      .putString("selection:en-US-2", "specific").apply();

    assertEquals("specific", Dictionaries.get_selected(prefs, "en-US", 2));
  }
}
