package juloo.keyboard2;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.util.ReflectionHelpers;
import static juloo.keyboard2.TestUtils.key;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28, qualifiers = "en-port")
public class KeyboardStartupShiftTest
{
  private static final int MESSAGE = InputType.TYPE_CLASS_TEXT
      | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
  private static final int SEARCH = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_FILTER;

  private ServiceController<TestKeyboard> service;
  private ActivityController<Activity> host;
  private TestKeyboard ime;
  private Keyboard2View view;
  private Pointers pointers;
  private EditText field;
  private EditorInfo info;
  private int capsQueries;
  private boolean reportCaps = true;
  private final Map<KeyValue, KeyboardData.Key> testKeys = new HashMap<>();

  @Before public void createIme()
  {
    Application app = RuntimeEnvironment.getApplication();
    shadowOf(app).grantPermissions(app.getPackageName() + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
    service = Robolectric.buildService(TestKeyboard.class).create();
    host = Robolectric.buildActivity(Activity.class).setup();
    ime = service.get();
  }

  @After public void destroyIme()
  {
    host.pause().stop().destroy();
    service.destroy();
  }

  @Test public void reattachingKeyboardKeepsInitialSentenceShift()
  {
    assertEquals(key("A"), firstLetterAfterReattachment(MESSAGE));
  }

  @Test public void reattachingKeyboardDoesNotCapitalizeSearch()
  {
    assertEquals(key("a"), firstLetterAfterReattachment(SEARCH));
  }

  @Test public void ipaOptOutLeavesManualShiftAndOtherLayoutsAlone()
  {
    Config.globalPrefs().edit().putString("layouts", "[{\"kind\":\"custom\",\"xml\":\""
        + "<keyboard autocapitalisation='false'><row><key c='shift'/><key c='a'/></row></keyboard>"
        + "\"},\"system\"]").apply();
    startEditor(MESSAGE, "");
    assertFalse(ime.current_layout_unmodified().autocapitalisation);
    drainCapsCallbacks();
    assertEquals(key("a"), letter());
    tap("shift");
    assertEquals(key("A"), letter());
    ime.setTextLayout(1);
    assertEquals(key("A"), letter());
    ime.setTextLayout(0);
    drainCapsCallbacks();
    assertEquals(key("a"), letter());
    ime.setTextLayout(1);
    assertEquals(key("A"), letter());
  }

  @Test public void languageLayoutChangeRestoresSentenceShift()
  {
    startEditor(MESSAGE, "");
    KeyboardData next = ime.loadLayout(R.xml.latn_qwerty_us);
    Config.globalConfig().layouts = Arrays.asList(null, next);
    assertEquals(key("A"), letter());
    tap("switch_forward");
    assertSame(next, ime.current_layout_unmodified());
    drainCapsCallbacks();
    assertEquals(key("A"), letter());
  }

  @Test public void symbolsRoundTripRestoresSentenceShift()
  {
    startEditor(MESSAGE, "");
    tap("switch_numeric");
    tap("switch_text");
    tap("a");
    assertEquals("A", field.getText().toString());
  }

  @Test public void symbolsRoundTripKeepsTheEmptyEditorFallback()
  {
    reportCaps = false;
    startEditor(MESSAGE, "");
    assertEquals(key("A"), letter());
    tap("switch_numeric");
    tap("switch_text");
    drainCapsCallbacks();
    assertEquals(key("A"), letter());
  }

  @Test public void replacingASelectionAtSentenceStartCapitalizesImmediately()
  {
    startEditor(MESSAGE, "Hello. Draft");
    field.setSelection(7, 12);
    ime.onUpdateSelection(12, 12, 7, 12, -1, -1);
    tap("a");
    assertEquals("Hello. A", field.getText().toString());
    drainCapsCallbacks();
    assertEquals(key("a"), letter());
  }

  @Test public void reversedSelectionUsesReplacementStartEvenIfAnchorDidNotMove()
  {
    startEditor(MESSAGE, "Draft");
    field.setSelection(5, 0);
    ime.onUpdateSelection(5, 5, 5, 0, -1, -1);
    assertEquals(key("A"), letter());
    field.setSelection(5, 2);
    ime.onUpdateSelection(5, 0, 5, 2, -1, -1);
    assertEquals(key("a"), letter());
  }

  @Test public void aSelectedDraftIsNotAnEmptyEditorWhenReturningToText()
  {
    reportCaps = false;
    startEditor(MESSAGE, "draft");
    tap("switch_numeric");
    field.selectAll();
    ime.onUpdateSelection(5, 5, 0, 5, -1, -1);
    tap("switch_text");
    drainCapsCallbacks();
    assertEquals(key("a"), letter());
  }

  @Test public void emojiRoundTripRestoresSentenceShiftAfterDetach()
  {
    ime.inputViewHost = host.get();
    startEditor(MESSAGE, "");
    assertTrue(view.isAttachedToWindow());
    assertEquals(key("A"), letter());
    tap("switch_emoji");
    assertFalse(view.isAttachedToWindow());
    tap("switch_back_emoji");
    drainCapsCallbacks();
    assertEquals(key("A"), letter());
  }

  @Test public void returningFromSymbolsUsesTheEditedCursor()
  {
    startEditor(MESSAGE, "");
    tap("switch_numeric");
    tap("1");
    tap("switch_text");
    drainCapsCallbacks();
    assertEquals("1", field.getText().toString());
    assertEquals(key("a"), letter());
  }

  @Test public void returningFromEmojiDoesNotReuseShiftFromBeforeAnEdit()
  {
    startEditor(MESSAGE, "");
    tap("switch_emoji");
    view.onPointerUp(KeyValue.makeStringKey("\uD83D\uDE00", 0), Pointers.Modifiers.EMPTY);
    tap("switch_back_emoji");
    drainCapsCallbacks();
    assertEquals("\uD83D\uDE00", field.getText().toString());
    assertEquals(key("a"), letter());
  }

  @Test public void pendingEditDoesNotLatchShiftInTheDetachedTextLayout()
  {
    ime.inputViewHost = host.get();
    startEditor(MESSAGE, "");
    tap(" ");
    tap("switch_emoji");
    drainCapsCallbacks();
    assertFalse(modifiers().has(KeyValue.Modifier.SHIFT));
  }

  @Test public void shortcutToggleRestoresShiftOnlyAfterTheLastModifier()
  {
    startEditor(MESSAGE, "");
    tap("ctrl");
    tap("alt");
    tap("meta");
    KeyValue a = key("a");
    assertFalse(modifiers().has(KeyValue.Modifier.SHIFT));
    tap("ctrl");
    tap("meta");
    drainCapsCallbacks();
    assertFalse(modifiers().has(KeyValue.Modifier.SHIFT));
    assertNotEquals(a, letter()); // Alt still applies.
    tap("alt");
    assertEquals(key("A"), letter());
  }

  @Test public void shortcutChordDoesNotRestoreShiftFromTemporaryKeyUpModifiers()
  {
    startEditor(MESSAGE, "");
    down("esc", 2); // Its key-up snapshot will not include Ctrl.
    down("ctrl", 1);
    up(2);
    tap("a");
    drainCapsCallbacks();
    assertFalse(modifiers().has(KeyValue.Modifier.SHIFT));
    assertEquals(1, capsQueries);
    up(1);
    drainCapsCallbacks();
    assertEquals(key("A"), letter());
  }

  @Test public void consumingALatchedShortcutRestoresShift()
  {
    startEditor(MESSAGE, "");
    tap("ctrl");
    tap("a");
    drainCapsCallbacks();
    assertEquals(key("A"), letter());
  }

  @Test public void recheckingDoesNotUnlockManualShift()
  {
    startEditor(MESSAGE, "draft");
    tap("capslock");
    tap("ctrl");
    tap("ctrl");
    drainCapsCallbacks();
    assertEquals(key("A"), letter());
    tap("a");
    assertEquals(key("A"), letter());
  }

  @Test public void shortcutReleaseDoesNotEnableShiftDuringCompose()
  {
    startEditor(MESSAGE, "");
    tap("compose");
    tap("ctrl");
    tap("ctrl");
    drainCapsCallbacks();
    assertFalse(modifiers().has(KeyValue.Modifier.SHIFT));
    assertEquals(1, capsQueries);
  }

  @Test public void editorWithoutSentenceCapsIsNotQueriedOnRechecks()
  {
    startEditor(SEARCH, "");
    tap("switch_numeric");
    tap("switch_text");
    tap("ctrl");
    tap("ctrl");
    drainCapsCallbacks();
    assertEquals(key("a"), letter());
    assertEquals(0, capsQueries);
  }

  @Test public void pendingEditCallbackCannotQueryAfterFinishInputView()
  {
    startEditor(MESSAGE, "");
    tap(" ");
    ime.onFinishInputView(false);
    drainCapsCallbacks();
    assertEquals(1, capsQueries);
    assertEquals(key("a"), letter());
  }

  @Test public void inputStartCancelsPreviousEditorsStartupRetry()
  {
    reportCaps = false;
    startEditor(MESSAGE, "draft");
    ime.onStartInput(new EditorInfo(), false);
    drainCapsCallbacks();
    assertEquals(1, capsQueries);
  }

  private KeyValue firstLetterAfterReattachment(int inputType)
  {
    startEditor(inputType, "");
    attachAndRestart();
    return letter();
  }

  private void attachAndRestart()
  {
    ViewGroup container = ReflectionHelpers.getField(ime, "_keyboard_container_view");
    ((ViewGroup)container.getParent()).removeView(container);
    host.get().setContentView(container);
    assertTrue(view.isAttachedToWindow());
    ime.onStartInputView(info, true);
    assertFalse(view.isAttachedToWindow());
  }

  private void startEditor(int inputType, String text)
  {
    info = new EditorInfo();
    field = new EditText(host.get());
    field.setInputType(inputType);
    field.setText(text);
    field.setSelection(text.length());
    ime.connection = new InputConnectionWrapper(field.onCreateInputConnection(info), false)
    {
      @Override public int getCursorCapsMode(int mode)
      {
        capsQueries++;
        return reportCaps ? super.getCursorCapsMode(mode) : 0;
      }
    };
    info.packageName = RuntimeEnvironment.getApplication().getPackageName();
    ime.onStartInputView(info, false);
    view = ReflectionHelpers.getField(ime, "_keyboard_layout_view");
    pointers = ReflectionHelpers.getField(view, "_pointers");
  }

  private Pointers.Modifiers modifiers()
  {
    return pointers.getModifiers();
  }

  private KeyValue letter()
  {
    return view.modifyKey(key("a"), modifiers());
  }

  private void down(String name, int id)
  {
    KeyValue value = key(name);
    KeyboardData layout = ReflectionHelpers.getField(view, "_keyboard");
    KeyboardData.Key k = layout.findKeyWithValue(value);
    if (k == null || !value.equals(k.keys[0]))
      k = testKeys.computeIfAbsent(value, v -> KeyboardData.Key.EMPTY.withKeyValue(0, v));
    pointers.onTouchDown(0, 0, id, k, 0);
  }

  private void up(int id)
  {
    pointers.onTouchUp(id, 0, 0, false, 1);
  }

  private void tap(String name)
  {
    down(name, 0);
    up(0);
  }

  private void drainCapsCallbacks()
  {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
  }

  public static class TestKeyboard extends Keyboard2
  {
    InputConnection connection;
    Activity inputViewHost;

    @Override public InputConnection getCurrentInputConnection() { return connection; }

    @Override public void setInputView(View v)
    {
      super.setInputView(v);
      if (inputViewHost != null)
      {
        // Robolectric's IME window is not attached; use a real view hierarchy.
        ((ViewGroup)v.getParent()).removeView(v);
        inputViewHost.setContentView(v);
      }
    }
  }
}
