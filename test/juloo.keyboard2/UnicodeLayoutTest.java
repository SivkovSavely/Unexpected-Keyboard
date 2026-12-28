package juloo.keyboard2;

import android.app.Application;
import android.content.SharedPreferences;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.os.SystemClock;
import android.os.Looper;
import java.util.concurrent.TimeUnit;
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

  @Test @org.robolectric.annotation.Config(qualifiers = "en-w640dp-h360dp-land")
  public void shortEmojiPaneKeepsControlsAndResultsVisible()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.new Receiver().handle_event_key(KeyValue.Event.SWITCH_EMOJI);
    ViewGroup pane = (ViewGroup)ime.input;
    android.util.DisplayMetrics dm = pane.getResources().getDisplayMetrics();
    for (int i = 0; i < 2; i++)
    {
      if (i == 1) pane.findViewById(R.id.emoji_query).performClick();
      pane.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(Math.round(240 * dm.density), View.MeasureSpec.AT_MOST));
      pane.layout(0, 0, pane.getMeasuredWidth(), pane.getMeasuredHeight());
      assertTrue(pane.findViewById(R.id.emoji_grid).getHeight() >= 48 * dm.density);
      View bottom = i == 0 ? pane.findViewById(R.id.emoji_footer) : pane.getChildAt(pane.getChildCount() - 1);
      assertTrue(bottom.getBottom() <= pane.getHeight());
    }
    KeyboardData layout = ReflectionHelpers.getField(pane.getChildAt(pane.getChildCount() - 1), "_keyboard");
    assertNull(layout.findKeyWithValue(KeyValue.getKeyByName("switch_forward")));
  }

  @Test @org.robolectric.annotation.Config(sdk = 33, qualifiers = "en-w640dp-h360dp-land")
  public void emojiSearchKeepsSideInsetsOffTheKeyboard()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.new Receiver().handle_event_key(KeyValue.Event.SWITCH_EMOJI);
    ViewGroup pane = (ViewGroup)ime.input;
    pane.findViewById(R.id.emoji_query).performClick();
    pane.dispatchApplyWindowInsets(new android.view.WindowInsets.Builder()
        .setInsets(android.view.WindowInsets.Type.navigationBars(), android.graphics.Insets.of(0, 0, 48, 0))
        .build());
    assertEquals(48, ((View)pane.findViewById(R.id.emoji_close).getParent()).getPaddingRight());
    assertEquals(48, pane.findViewById(R.id.emoji_grid).getPaddingRight());
    assertEquals(0, pane.getPaddingRight());
  }

  @Test public void openingSearchCancelsHeldEmojiFooterKey()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.new Receiver().handle_event_key(KeyValue.Event.SWITCH_EMOJI);
    View footer = ime.input.findViewById(R.id.emoji_footer);
    Pointers pointers = ReflectionHelpers.getField(footer, "_pointers");
    KeyboardData layout = ReflectionHelpers.getField(footer, "_keyboard");
    KeyboardData.Key backspace = layout.findKeyWithValue(KeyValue.getKeyByName("backspace"));
    long down = SystemClock.uptimeMillis();
    pointers.onTouchDown(0, 0, 0, backspace, down);
    assertTrue(pointers.isKeyDown(backspace));
    ime.input.findViewById(R.id.emoji_query).performClick();
    assertFalse(pointers.isKeyDown(backspace));
  }

  @Test public void openingSearchFromEmptyRecentsShowsDefaultEmoji()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.new Receiver().handle_event_key(KeyValue.Event.SWITCH_EMOJI);
    EmojiGridView grid = ime.input.findViewById(R.id.emoji_grid);
    grid.setEmojiGroup(EmojiGridView.GROUP_LAST_USE);
    assertEquals(0, grid.getCount());
    ime.input.findViewById(R.id.emoji_query).performClick();
    assertTrue(grid.getCount() > 0);
  }

  @Test public void emojiSearchUsesLocalLayoutsAndOnlyCommitsTheResult()
  {
    Config.globalPrefs().edit().putString("layouts", "[\"system\",\"unicode\",\"cyrl_jcuken_ru\"]").apply();
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.new Receiver().handle_event_key(KeyValue.Event.SWITCH_EMOJI);
    ViewGroup pane = (ViewGroup)ime.input;
    assertTrue(pane.getChildAt(0) instanceof ViewGroup);
    assertTrue(pane.getChildAt(1) instanceof EmojiGroupButtonsBar);
    TextView query = (TextView)((ViewGroup)pane.getChildAt(0)).getChildAt(0);
    query.performClick();
    Keyboard2View keys = (Keyboard2View)pane.getChildAt(pane.getChildCount() - 1);
    keys.tapKey(KeyValue.getKeyByName("switch_forward"));
    KeyboardData layout = ReflectionHelpers.getField(keys, "_keyboard");
    assertNotNull(layout.findKeyWithValue(KeyValue.getKeyByName("ш")));
    for (String k : new String[]{"к","о","ш","к","и","backspace","а"})
      keys.tapKey(KeyValue.getKeyByName(k));
    assertEquals("кошка", query.getText().toString());
    assertEquals("", ime.connection.getEditable().toString());
    EmojiGridView grid = pane.findViewById(R.id.emoji_grid);
    grid.performItemClick(null, 0, 0);
    assertEquals("🐈", ime.connection.getEditable().toString());
    assertEquals(0, Config.globalConfig().get_current_layout());
    ime.onFinishInputView(false);
    assertEquals("", query.getText().toString());
  }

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

  @Test public void unicodeReplacesNumberRowButNeverReservesTheSuggestionStrip()
  {
    Config.globalPrefs().edit().putString("number_row", "symbols")
        .putBoolean("suggestions", true).apply();
    startEditor(InputType.TYPE_CLASS_TEXT);
    int height = checkSwitch(true, true);
    assertEquals(height, checkSwitch(true, true));
    startEditor(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    assertEquals(height, checkSwitch(false, true));
    Config.globalPrefs().edit().putBoolean("suggestions", false).apply();
    startEditor(InputType.TYPE_CLASS_TEXT);
    assertEquals(height, checkSwitch(false, true));
    Config.globalPrefs().edit().putInt("keyboard_height", 45).apply();
    assertTrue(checkSwitch(false, true) > height);
  }

  @Test public void compactSelectorFitsWithoutANumberRow()
  {
    Config.globalPrefs().edit().putString("number_row", "no_number_row").apply();
    startEditor(InputType.TYPE_CLASS_TEXT);
    int height = checkSwitch(true, false);
    Config.globalPrefs().edit().putBoolean("suggestions", false).apply();
    assertEquals(height, checkSwitch(false, false));
  }

  @Test @org.robolectric.annotation.Config(qualifiers = "en-w640dp-h360dp-land")
  public void switchingPreservesLandscapeHeight()
  {
    Config.globalPrefs().edit().putString("number_row", "no_symbols")
        .putString("split_layout", "never").apply();
    startEditor(InputType.TYPE_CLASS_TEXT);
    checkSwitch(true, true);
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

  @Test public void pageOverlayLeavesNativeBackspaceAndSpaceTouchable()
  {
    Config.globalPrefs().edit().putString("number_row", "symbols").apply();
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    View footer = layoutFooter();
    android.graphics.Rect bounds = new android.graphics.Rect(0, 0, footer.getWidth(), footer.getHeight());
    ((ViewGroup)ime.input).offsetDescendantRectToMyCoords(footer, bounds);
    long time = SystemClock.uptimeMillis();
    float x = bounds.left + bounds.width() * .925f;
    float y = bounds.top + bounds.height() * .25f;
    touch(ime.input, time, MotionEvent.ACTION_DOWN, x, y);
    touch(ime.input, time, MotionEvent.ACTION_UP, x, y);
    assertEquals(1, downs(KeyEvent.KEYCODE_DEL));
    y = bounds.top + bounds.height() * .75f;
    touch(ime.input, time, MotionEvent.ACTION_DOWN, bounds.centerX(), y);
    touch(ime.input, time, MotionEvent.ACTION_UP, bounds.centerX(), y);
    assertEquals(" ", ime.connection.getEditable().toString());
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
    assertEquals(2, footer.rows.size());
    List<KeyboardData.Key> controls = footer.rows.get(0).keys;
    assertEquals(2, controls.size());
    List<KeyboardData.Key> us = data.rows.get(data.rows.size() - 2).keys;
    assertArrayEquals(us.get(0).keys, controls.get(0).keys);
    assertArrayEquals(us.get(us.size() - 1).keys, controls.get(1).keys);
    assertEquals(us.get(0).role, controls.get(0).role);
    assertEquals(us.get(us.size() - 1).role, controls.get(1).role);
    List<KeyboardData.Key> keys = footer.rows.get(1).keys;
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

  @Test public void backspaceTapsRepeatsAndSwipesToForwardDelete()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    gesture(.925f, .25f, 0, 0);
    assertEquals(1, downs(KeyEvent.KEYCODE_DEL));
    assertEquals("", ime.connection.getEditable().toString());
    gesture(.925f, .25f, 1, -1);
    assertEquals(1, downs(KeyEvent.KEYCODE_FORWARD_DEL));
    Config config = Config.globalConfig();
    controlTouch(.925f, MotionEvent.ACTION_DOWN);
    advance(config.longPressTimeout + 3 * config.longPressInterval);
    assertTrue(downs(KeyEvent.KEYCODE_DEL) >= 3);
    controlTouch(.925f, MotionEvent.ACTION_UP);
    long count = downs(KeyEvent.KEYCODE_DEL);
    advance(config.longPressTimeout);
    assertEquals(count, downs(KeyEvent.KEYCODE_DEL));
  }

  private long downs(int code)
  {
    return ime.connection.events.stream().filter(event -> event.getKeyCode() == code
        && event.getAction() == KeyEvent.ACTION_DOWN).count();
  }

  private View letterA()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    for (int i = 0; i < 3; i++)
      press(ime.input, "Next page");
    return find(ime.input, "U+0061,");
  }

  @Test public void shiftDoubleTapRespectsWindowAndLocksAcrossCharacters()
  {
    View a = letterA();
    shift();
    advance(501);
    shift();
    a.performClick();
    shift();
    advance(450);
    shift();
    a.performClick();
    a.performClick();
    shift();
    a.performClick();
    assertEquals("aAAa", ime.connection.getEditable().toString());
  }

  @Test public void heldShiftChordsAndLongPressLocks()
  {
    View a = letterA();
    controlTouch(.075f, MotionEvent.ACTION_DOWN);
    assertEquals("A", ((TextView)a).getText().toString());
    a.performClick();
    controlTouch(.075f, MotionEvent.ACTION_UP);
    a.performClick();
    controlTouch(.075f, MotionEvent.ACTION_DOWN);
    advance(Config.globalConfig().longPressTimeout + 50);
    controlTouch(.075f, MotionEvent.ACTION_UP);
    a.performClick();
    a.performClick();
    shift();
    a.performClick();
    assertEquals("AaAAa", ime.connection.getEditable().toString());
  }

  @Test public void bottomRowConsumesOneShotShiftAndUnicodeDoesNotShiftTwice()
  {
    View a = letterA();
    shift();
    assertEquals("A", ((TextView)a).getText().toString());
    touchBottomKey(.50f, 0, 0);
    assertEquals("a", ((TextView)a).getText().toString());
    press(ime.input, "Previous page");
    press(ime.input, "Previous page");
    shift();
    press(ime.input, "U+0031,");
    assertEquals(" 1", ime.connection.getEditable().toString());
  }

  @Test public void favoritesUseSimpleUnicodeCaseAndSearchJumpClearsLockedShift()
  {
    DirectBootAwarePreferences.get_protected_prefs(ime, "unicode_favorites").edit()
        .putString("codepoints", "631,223").apply(); // U+0277, U+00DF
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    press(ime.input, "Basic Latin.");
    press(ime.input, "Favorites");
    shift();
    shift();
    press(ime.input, "U+A7DD,");
    press(ime.input, "U+00DF,");
    assertEquals("\uA7DD\u00DF", ime.connection.getEditable().toString());
    jumpToA();
    press(ime.input, "U+0061,");
    assertEquals("\uA7DD\u00DFa", ime.connection.getEditable().toString());
  }

  @Test public void searchJumpClearsShiftButKeepsOneShotCtrl()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    shift();
    touchBottomKey(.085f, 0, 0);
    jumpToA();
    press(ime.input, "U+0061,");
    assertTrue(ime.connection.events.stream().anyMatch(event -> event.getKeyCode() == KeyEvent.KEYCODE_A
        && event.isCtrlPressed() && !event.isShiftPressed()));
    press(ime.input, "U+0061,");
    assertEquals("a", ime.connection.getEditable().toString());
  }

  @Test public void searchJumpPreservesLockedFn()
  {
    startEditor(InputType.TYPE_CLASS_TEXT);
    ime.incrTextLayout(1);
    View footer = layoutFooter();
    float x = footer.getWidth() * .225f, y = footer.getHeight() * .75f;
    long down = SystemClock.uptimeMillis();
    touch(footer, down, MotionEvent.ACTION_DOWN, x, y);
    advance(Config.globalConfig().longPressTimeout + 50);
    touch(footer, down, MotionEvent.ACTION_UP, x, y);
    touchBottomKey(.50f, 0, 0);
    assertEquals("\u00A0", ime.connection.getEditable().toString());
    jumpToA();
    touchBottomKey(.50f, 0, 0);
    assertEquals("\u00A0\u00A0", ime.connection.getEditable().toString());
  }

  private void jumpToA()
  {
    press(ime.input, "Search Unicode");
    ReflectionHelpers.callInstanceMethod(ime.input, "jumpTo",
        ReflectionHelpers.ClassParameter.from(int.class, 0x61));
  }

  private void advance(long ms)
  {
    shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
  }

  private void shift() { gesture(.075f, .25f, 0, 0); }

  private void controlTouch(float x, int action)
  {
    View footer = layoutFooter();
    touch(footer, SystemClock.uptimeMillis(), action, footer.getWidth() * x, footer.getHeight() / 4f);
  }

  private View layoutFooter()
  {
    measureHeight(ime.input);
    ime.input.layout(0, 0, ime.input.getMeasuredWidth(), ime.input.getMeasuredHeight());
    View footer = bottomRow(ime.input);
    assertNotNull("Unicode must use the shared keyboard view for its bottom row", footer);
    return footer;
  }

  private void touchBottomKey(float fraction, int dx, int dy) { gesture(fraction, .75f, dx, dy); }

  private void gesture(float fraction, float row, int dx, int dy)
  {
    View footer = layoutFooter();
    float x = footer.getWidth() * fraction;
    float y = footer.getHeight() * row;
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

  private int checkSwitch(boolean stripVisible, boolean numberRow)
  {
    int textHeight = measureHeight(ime.input);
    View ordinary = ime.input.findViewById(R.id.keyboard_view);
    View strip = ime.input.findViewById(R.id.candidates_view);
    assertEquals(stripVisible ? View.VISIBLE : View.GONE, strip.getVisibility());
    int stripHeight = stripVisible ? strip.getMeasuredHeight() : 0;
    assertEquals(stripVisible, stripHeight > 0);
    int keysHeight = ordinary.getMeasuredHeight();
    assertEquals(textHeight - stripHeight, keysHeight);
    KeyboardData data = ReflectionHelpers.getField(ordinary, "_keyboard");
    Theme.Computed theme = ReflectionHelpers.getField(ordinary, "_tc");
    ime.incrTextLayout(1);
    assertTrue(ime.input instanceof UnicodeKeyboardView);
    View footer = layoutFooter();
    assertEquals(keysHeight, ime.input.getHeight());
    assertEquals(ordinary.getMeasuredWidth(), footer.getWidth());
    assertNull(ime.input.findViewById(R.id.candidates_view));
    View selector = (View)find(ime.input, "Next block").getParent();
    View first = (View)find(ime.input, "U+0000,").getParent();
    View second = (View)find(ime.input, "U+000A,").getParent();
    View third = (View)find(ime.input, "U+0014,").getParent();
    assertEquals((int)Config.globalConfig().marginTop, selector.getTop());
    assertTrue(selector.getHeight() > 0 && selector.getHeight() < first.getHeight());
    assertEquals(first.getHeight(), second.getHeight(), 1);
    assertEquals(first.getHeight(), third.getHeight(), 1);
    assertEquals(third.getHeight() * 1.95f, footer.getHeight(), 1);
    if (numberRow)
    {
      assertEquals(data.rows.get(0).height * theme.row_height, selector.getHeight(), 1);
      assertEquals(theme.row_height, first.getHeight(), 1);
      assertEquals(theme.row_height * 1.95f, footer.getHeight(), 1);
    }
    ime.incrTextLayout(-1);
    assertEquals(textHeight, measureHeight(ime.input));
    return keysHeight;
  }

  private static int measureHeight(View view)
  {
    android.util.DisplayMetrics display = view.getResources().getDisplayMetrics();
    view.measure(View.MeasureSpec.makeMeasureSpec(display.widthPixels, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(display.heightPixels, View.MeasureSpec.AT_MOST));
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
    if (actual == null && view instanceof TextView)
      actual = ((TextView)view).getText();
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
