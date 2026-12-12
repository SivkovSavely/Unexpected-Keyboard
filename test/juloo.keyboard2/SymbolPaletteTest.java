package juloo.keyboard2;

import android.app.Application;
import android.content.SharedPreferences;
import android.preference.ListPreference;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import static juloo.keyboard2.TestUtils.key;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28, qualifiers = "en-port")
public class SymbolPaletteTest
{
  private SharedPreferences prefs;
  private ServiceController<Keyboard2> service;

  @Before public void setUp()
  {
    prefs = DirectBootAwarePreferences.get_shared_preferences(RuntimeEnvironment.getApplication());
  }

  @After public void tearDown()
  {
    if (service != null)
      service.destroy();
  }

  @Test public void layoutSettingsOfferClassicByDefaultAndGboardStyle()
  {
    SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class).create().get();
    ListPreference option = (ListPreference)settings.findPreference("symbol_palette");
    assertNotNull("Symbol palette preference", option);
    assertEquals("Layout", option.getParent().getTitle().toString());
    assertEquals("Symbol palette", option.getTitle().toString());
    assertArrayEquals(new String[] { "Classic", "Gboard-style" }, option.getEntries());
    assertArrayEquals(new String[] { "classic", "gboard" }, option.getEntryValues());
    assertEquals("classic", option.getValue());
  }

  @Test public void missingOrClassicPreferenceKeepsTheLegacy123PlusLayout()
  {
    Keyboard2 ime = startIme();
    startEditor(ime, InputType.TYPE_CLASS_TEXT, 0);
    press123PlusFromText(ime);
    assertEquals("(789*/", characters(ime.current_layout(), 0));

    prefs.edit().putString("symbol_palette", "classic").commit();
    startEditor(ime, InputType.TYPE_CLASS_TEXT, 0);
    press123PlusFromText(ime);
    assertEquals("(789*/", characters(ime.current_layout(), 0));
  }

  @Test public void gboardStyleDigitPageUsesExactCentersEvenWithLowFirstNumpad()
  {
    prefs.edit().putString("symbol_palette", "gboard").putString("numpad_layout", "low_first").commit();
    Keyboard2 ime = startIme();
    startEditor(ime, InputType.TYPE_CLASS_TEXT, 0);
    press123PlusFromText(ime);

    KeyboardData page = ime.current_layout();
    assertDigitPage(page);
    assertEquals(KeyValue.Modifier.SUPERSCRIPT, direct(page, "Sup").getModifier());
    assertEquals(KeyValue.Modifier.SUBSCRIPT, direct(page, "Sub").getModifier());
    assertMathKeys(page, "=<>\u2264\u2265\u2260\u2248");
    assertEditingKeys(page, KeyValue.ENTER);
  }

  @Test public void secondPageLoadsExactCentersAndReturnsToDigitsOrLetters()
  {
    Keyboard2 ime = startWithGboardSymbols(0);
    KeyValue next = direct(ime.current_layout(), "=\\<");
    press(ime, next);
    KeyboardData page = ime.current_layout();
    assertEquals("~`|\u2022\u221a\u03c0\u00f7\u00d7\u00a7\u2206", characters(page, 0));
    assertEquals("\u00a3\u00a2\u20ac\u00a5^\u00b0={}\\", characters(page, 1));
    assertEquals("%\u00a9\u00ae\u2122\u2713[]", characters(page, 2));
    assertMathKeys(page, "<>\u2264\u2265\u2260\u2248\u2261");
    assertEditingKeys(page, KeyValue.ENTER);

    press(ime, direct(page, "123+"));
    assertDigitPage(ime.current_layout());
    press(ime, next);
    press(ime, direct(ime.current_layout(), "ABC"));
    press123PlusFromText(ime);
    assertDigitPage(ime.current_layout());
  }

  @Test public void bothPagesExposeGreekMathAndHonorTheEditorEnterAction()
  {
    Keyboard2 ime = startWithGboardSymbols(EditorInfo.IME_ACTION_SEARCH);
    KeyValue next = direct(ime.current_layout(), "=\\<");
    for (boolean secondary : new boolean[] { false, true })
    {
      if (secondary)
        press(ime, next);
      KeyboardData page = ime.current_layout();
      assertEditingKeys(page, KeyValue.makeActionKey("Search"));
      press(ime, direct(page, key("switch_greekmath").getString()));
      assertEquals("\u03b8\u03c9\u03b5\u03c1\u03c4\u03c8\u03c5\u03b9\u03bf\u03c0", characters(ime.current_layout(), 0));
      press(ime, direct(ime.current_layout(), "123+"));
      assertDigitPage(ime.current_layout());
    }
  }

  @Test public void numericEditorsKeepTheirPinOrNumberEntryLayoutWithGboardStyleEnabled()
  {
    Keyboard2 ime = startWithGboardSymbols(0);
    press(ime, direct(ime.current_layout(), "=\\<"));
    int[] types = { InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
        InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD };
    for (int type : types)
    {
      prefs.edit().putString("number_entry_layout", "pin").commit();
      startEditor(ime, type, 0);
      KeyboardData pin = ime.current_layout();
      assertEquals("123", characters(pin, 0));
      assertEquals("456(", characters(pin, 1));
      assertEquals("789)", characters(pin, 2));
      // The PIN pad's existing 123+ swipe also keeps its legacy behavior.
      press(ime, pin.rows.get(3).keys.get(0).getKeyValue(3));
      assertEquals("(789*/", characters(ime.current_layout(), 0));

      prefs.edit().putString("number_entry_layout", "number").commit();
      startEditor(ime, type, 0);
      assertEquals("(789*/", characters(ime.current_layout(), 0));
    }
  }

  private Keyboard2 startIme()
  {
    Application app = RuntimeEnvironment.getApplication();
    // Robolectric does not grant the app's own signature permission on API 28.
    shadowOf(app).grantPermissions(app.getPackageName() + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
    service = Robolectric.buildService(Keyboard2.class).create();
    return service.get();
  }

  private Keyboard2 startWithGboardSymbols(int imeOptions)
  {
    prefs.edit().putString("symbol_palette", "gboard").commit();
    Keyboard2 ime = startIme();
    startEditor(ime, InputType.TYPE_CLASS_TEXT, imeOptions);
    press123PlusFromText(ime);
    return ime;
  }

  private static void startEditor(Keyboard2 ime, int inputType, int imeOptions)
  {
    EditorInfo info = new EditorInfo();
    info.packageName = "juloo.keyboard2.test";
    info.inputType = inputType;
    info.imeOptions = imeOptions;
    ime.onStartInputView(info, false);
  }

  private static void press(Keyboard2 ime, KeyValue value)
  {
    assertEquals(KeyValue.Kind.Event, value.getKind());
    ime.new Receiver().handle_event_key(value.getEvent());
  }

  private static void press123PlusFromText(Keyboard2 ime)
  {
    KeyboardData layout = ime.current_layout();
    KeyboardData.KeyPos pos = layout.getKeys().get(key("switch_numeric"));
    assertNotNull("Text layout's 123+ swipe", pos);
    press(ime, layout.rows.get(pos.row).keys.get(pos.col).getKeyValue(pos.dir));
  }

  private static void assertDigitPage(KeyboardData page)
  {
    assertEquals("1234567890", characters(page, 0));
    assertEquals("@#$_&-+()/", characters(page, 1));
    assertEquals("*\"':;!?", characters(page, 2));
  }

  private static void assertEditingKeys(KeyboardData page, KeyValue enter)
  {
    assertEquals(key("switch_text"), direct(page, "ABC"));
    for (KeyValue value : new KeyValue[] { key("space"), key("backspace"), enter })
      assertEquals(value, direct(page, value.getString()));
  }

  private static void assertMathKeys(KeyboardData page, String chars)
  {
    for (char c : chars.toCharArray())
      assertNotNull("Missing character: " + c, page.findKeyWithValue(key(String.valueOf(c))));
  }

  private static String characters(KeyboardData page, int row)
  {
    StringBuilder result = new StringBuilder();
    for (KeyboardData.Key cell : page.rows.get(row).keys)
    {
      KeyValue center = cell.getKeyValue(0);
      if (center != null && center.getKind() == KeyValue.Kind.Char)
        result.append(center.getChar());
    }
    return result.toString();
  }

  private static KeyValue direct(KeyboardData page, String label)
  {
    for (KeyboardData.Row row : page.rows)
      for (KeyboardData.Key cell : row.keys)
      {
        KeyValue center = cell.getKeyValue(0);
        if (center != null && label.equals(center.getString()))
          return center;
      }
    throw new AssertionError("Missing direct key: " + label);
  }
}
