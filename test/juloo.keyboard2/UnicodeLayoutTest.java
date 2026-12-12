package juloo.keyboard2;

import android.app.Application;
import android.content.SharedPreferences;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28, qualifiers = "en-w360dp-h640dp-port")
public class UnicodeLayoutTest
{
  private ServiceController<TestKeyboard> service;
  private TestKeyboard ime;

  @Before public void createIme()
  {
    Application app = RuntimeEnvironment.getApplication();
    shadowOf(app).grantPermissions(app.getPackageName() + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
    service = Robolectric.buildService(TestKeyboard.class).create();
    ime = service.get();
    SharedPreferences prefs = Config.globalPrefs();
    prefs.edit().putString("layouts", "[\"system\",\"unicode\"]").apply();
    ime.connection = new RecordingConnection(new View(ime));
  }

  @After public void destroyIme() { service.destroy(); }

  @Test public void savedUnicodeSlotParticipatesInLayoutSwitchingAndTypesLiteralText()
  {
    startEditor(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    ime.incrTextLayout(1);
    assertTrue(ime.input instanceof UnicodeKeyboardView);
    press(ime.input, "U+0000,");
    assertEquals("\u0000", ime.connection.getEditable().toString());

    press(ime.input, "Next block");
    touchBottomKey(.50f, 0, -1);
    assertNotNull(ime.input.findViewById(R.id.keyboard_view));
    ime.incrTextLayout(1);
    assertNotNull(find(ime.input, "Latin-1 Supplement."));
  }

  @Test public void aNewNumericEditorUsesTheNumpadInsteadOfTheSavedUnicodeSlot()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    assertTrue(ime.input instanceof UnicodeKeyboardView);
    startEditor(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    assertNotNull(ime.input.findViewById(R.id.keyboard_view));
    assertNotNull(ime.current_layout_unmodified().findKeyWithValue(KeyValue.getKeyByName("1")));
    startEditor(InputType.TYPE_CLASS_TEXT);
    assertTrue(ime.input instanceof UnicodeKeyboardView);
  }

  @Test public void preferenceRefreshDoesNotReplaceAnOpenEmojiPane()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    Keyboard2.Receiver receiver = ime.new Receiver();
    receiver.handle_event_key(KeyValue.Event.SWITCH_EMOJI);
    View emoji = ime.input;
    Config.globalPrefs().edit().putBoolean("autocapitalisation", false).apply();
    assertSame(emoji, ime.input);
    receiver.handle_event_key(KeyValue.Event.SWITCH_BACK_EMOJI);
    assertTrue(ime.input instanceof UnicodeKeyboardView);
  }

  @Test public void styleChangesApplyToTheOpenUnicodeLayout()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    Config.globalPrefs().edit().putInt("keyboard_height", 15).apply();
    int compact = measureHeight(ime.input);
    Config.globalPrefs().edit().putInt("keyboard_height", 20)
        .putInt("keyboard_opacity", 40).putInt("label_brightness", 60)
        .putInt("key_opacity", 50).apply();
    assertTrue(measureHeight(ime.input) > compact);
    // ColorDrawable rounds the requested alpha on some Android versions.
    assertEquals(102, ime.input.getBackground().getAlpha(), 1);
    TextView key = (TextView)find(ime.input, "U+0000,");
    assertEquals(153, key.getCurrentTextColor() >>> 24);
    assertEquals(127, ((RippleDrawable)key.getBackground()).getDrawable(0).getAlpha());
  }

  @Test public void switchingPreservesHeightWithOrWithoutSuggestionsAndNumberRow()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    assertSameHeightAfterSwitching();
    Config.globalPrefs().edit().putBoolean("suggestions", false)
        .putString("number_row", "symbols").putInt("keyboard_height", 45).apply();
    assertSameHeightAfterSwitching();
  }

  @Test @org.robolectric.annotation.Config(qualifiers = "en-w640dp-h360dp-land")
  public void switchingPreservesLandscapeHeight()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    assertSameHeightAfterSwitching();
  }

  @Test public void spaceBarTypesALiteralSpaceWithoutChangingThePage()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    press(ime.input, "Next page");
    touchBottomKey(.50f, 0, 0);
    assertEquals(" ", ime.connection.getEditable().toString());
    assertNotNull(find(ime.input, "U+001A,"));
  }

  @Test public void unicodeDisplaysTheSameFiveBottomKeysAndSwipeBindings()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    View ordinary = ime.input.findViewById(R.id.keyboard_view);
    KeyboardData data = ReflectionHelpers.getField(ordinary, "_keyboard");
    KeyboardData.Row expected = data.rows.get(data.rows.size() - 1);
    ime.incrTextLayout(1);
    Keyboard2View view = bottomRow(ime.input);
    assertNotNull(view);
    KeyboardData footer = ReflectionHelpers.getField(view, "_keyboard");
    assertEquals(1, footer.rows.size());
    List<KeyboardData.Key> keys = footer.rows.get(0).keys;
    assertEquals(5, keys.size());
    for (int i = 0; i < keys.size(); i++)
    {
      assertArrayEquals(expected.keys.get(i).keys, keys.get(i).keys);
      assertEquals(expected.keys.get(i).width, keys.get(i).width, .001f);
      assertEquals(expected.keys.get(i).role, keys.get(i).role);
    }
    assertNull(find(ime.input, "Previous layout"));
    assertNull(find(ime.input, "Next layout"));
    assertNull(find(ime.input, "Settings"));
  }

  @Test public void ctrlFromTheBottomRowWorksOnAUnicodeCharacterAndUnlatches()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    for (int i = 0; i < 3; i++)
      press(ime.input, "Next page");
    touchBottomKey(.085f, 0, 0);
    press(ime.input, "U+0061,");
    assertTrue(ime.connection.events.stream().anyMatch(event ->
        event.getKeyCode() == KeyEvent.KEYCODE_A && event.isCtrlPressed()));
    assertEquals("", ime.connection.getEditable().toString());
    press(ime.input, "U+0061,");
    assertEquals("a", ime.connection.getEditable().toString());
  }

  @Test public void dpadSwipeAndEnterUseTheRealKeyEvents()
  {
    startEditor(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    ime.incrTextLayout(1);
    touchBottomKey(.775f, 1, 0);
    touchBottomKey(.915f, 0, 0);
    assertTrue(ime.connection.events.stream().anyMatch(event -> event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT));
    assertTrue(ime.connection.events.stream().anyMatch(event -> event.getKeyCode() == KeyEvent.KEYCODE_ENTER));
  }

  @Test public void fnAndSpaceTypeANonbreakingSpace()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    touchBottomKey(.225f, 0, 0);
    touchBottomKey(.50f, 0, 0);
    assertEquals("\u00A0", ime.connection.getEditable().toString());
  }

  @Test public void composeWorksAcrossUnicodePages()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    touchBottomKey(.775f, 0, 0);
    press(ime.input, "Next page");
    press(ime.input, "U+0027,");
    assertEquals("", ime.connection.getEditable().toString());
    press(ime.input, "Next page");
    press(ime.input, "Next page");
    press(ime.input, "U+0061,");
    assertEquals("\u00E1", ime.connection.getEditable().toString());
  }

  private void touchBottomKey(float fraction, int dx, int dy)
  {
    measureHeight(ime.input);
    ime.input.layout(0, 0, ime.input.getMeasuredWidth(), ime.input.getMeasuredHeight());
    View footer = bottomRow(ime.input);
    assertNotNull("Unicode must use the shared keyboard view for its bottom row", footer);
    float x = footer.getWidth() * fraction;
    float y = footer.getHeight() / 2f;
    float distance = Config.globalConfig().swipe_dist_px * 2f;
    long time = SystemClock.uptimeMillis();
    touch(footer, time, MotionEvent.ACTION_DOWN, x, y);
    if (dx != 0 || dy != 0)
      touch(footer, time, MotionEvent.ACTION_MOVE, x + dx * distance, y + dy * distance);
    touch(footer, time, MotionEvent.ACTION_UP, x + dx * distance, y + dy * distance);
  }

  private static void touch(View view, long time, int action, float x, float y)
  {
    MotionEvent event = MotionEvent.obtain(time, time, action, x, y, 0);
    view.dispatchTouchEvent(event);
    event.recycle();
  }

  private static Keyboard2View bottomRow(View view)
  {
    if (view instanceof Keyboard2View)
      return (Keyboard2View)view;
    if (view instanceof ViewGroup)
    {
      ViewGroup group = (ViewGroup)view;
      for (int i = 0; i < group.getChildCount(); i++)
      {
        Keyboard2View result = bottomRow(group.getChildAt(i));
        if (result != null)
          return result;
      }
    }
    return null;
  }

  private void assertSameHeightAfterSwitching()
  {
    assertNotNull(ime.input.findViewById(R.id.keyboard_view));
    int textHeight = measureHeight(ime.input);
    ime.incrTextLayout(1);
    assertTrue(ime.input instanceof UnicodeKeyboardView);
    assertEquals(textHeight, measureHeight(ime.input));
    ime.incrTextLayout(-1);
  }

  private static int measureHeight(View view)
  {
    view.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.AT_MOST));
    return view.getMeasuredHeight();
  }

  private void startEditor(int inputType)
  {
    EditorInfo info = new EditorInfo();
    info.packageName = RuntimeEnvironment.getApplication().getPackageName();
    info.inputType = inputType;
    ime.onStartInputView(info, false);
  }

  private static void press(View root, String description)
  {
    View key = find(root, description);
    assertNotNull(description, key);
    assertTrue(key.performClick());
  }

  private static View find(View view, String description)
  {
    CharSequence actual = view.getContentDescription();
    if (actual != null && actual.toString().startsWith(description))
      return view;
    if (view instanceof ViewGroup)
    {
      ViewGroup group = (ViewGroup)view;
      for (int i = 0; i < group.getChildCount(); i++)
      {
        View match = find(group.getChildAt(i), description);
        if (match != null)
          return match;
      }
    }
    return null;
  }

  public static class TestKeyboard extends Keyboard2
  {
    View input;
    RecordingConnection connection;

    @Override public InputConnection getCurrentInputConnection() { return connection; }
    @Override public void setInputView(View view)
    {
      super.setInputView(view);
      input = view;
    }
  }

  static class RecordingConnection extends BaseInputConnection
  {
    final List<KeyEvent> events = new ArrayList<>();

    RecordingConnection(View view) { super(view, true); }

    @Override public boolean sendKeyEvent(KeyEvent event)
    {
      events.add(event);
      return true;
    }
  }
}
