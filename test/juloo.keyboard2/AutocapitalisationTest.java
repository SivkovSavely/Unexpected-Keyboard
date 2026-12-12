package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class AutocapitalisationTest
{
  private static final int MESSAGE_INPUT = InputType.TYPE_CLASS_TEXT
      | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
  private Context context;
  private SharedPreferences prefs;
  private Config config;
  private Autocapitalisation autocap;
  private boolean shift;
  private boolean capsQueryAvailable = true;
  private boolean afterCursorAvailable = true;
  private boolean initialSelectionAvailable = true;

  @Before public void setUp()
  {
    context = RuntimeEnvironment.getApplication();
    prefs = context.getSharedPreferences("autocap_test", Context.MODE_PRIVATE);
    prefs.edit().putInt("version", 4).commit();
    Config.initGlobalConfig(prefs, context.getResources(), false, null);
    config = Config.globalConfig();
    autocap = new Autocapitalisation(new Handler(Looper.getMainLooper()),
        (enable, disable) -> {
          if (enable || disable)
            shift = enable;
        });
  }

  @Test public void emptyMessageStartsUppercaseUsingLiveContext()
  {
    capsQueryAvailable = false;
    startEditor(MESSAGE_INPUT, "", 0);
    assertTrue(shift);
  }

  @Test @org.robolectric.annotation.Config(sdk = 33)
  public void emptyMessageStartsUppercaseUsingInitialSurroundingText()
  {
    capsQueryAvailable = false;
    afterCursorAvailable = false;
    startEditor(MESSAGE_INPUT, "", 0);
    assertTrue(shift);
  }

  @Test public void missingLiveContextDoesNotProveEmptiness()
  {
    capsQueryAvailable = false;
    afterCursorAvailable = false;
    startEditor(MESSAGE_INPUT, "", 0);
    assertFalse(shift);
  }

  @Test public void messageThatReportsCapsLateNeedsNoBackspace()
  {
    capsQueryAvailable = false;
    afterCursorAvailable = false;
    startEditor(MESSAGE_INPUT, "", 0);
    assertFalse(shift);

    capsQueryAvailable = true;
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertTrue(shift);
  }

  @Test public void unknownSelectionUpdateDoesNotClearInitialShift()
  {
    startEditor(MESSAGE_INPUT, "", 0);
    assertTrue(shift);

    autocap.selection_updated(0, -1);
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertTrue(shift);
  }

  @Test public void pendingStartupCheckDoesNotCapitalizeSearch()
  {
    capsQueryAvailable = false;
    afterCursorAvailable = false;
    startEditor(MESSAGE_INPUT, "", 0);
    capsQueryAvailable = true;
    startEditor(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_FILTER, "", 0);
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertFalse(shift);
  }

  @Test public void shiftKeyCancelsThePendingStartupCheck()
  {
    capsQueryAvailable = false;
    afterCursorAvailable = false;
    startEditor(MESSAGE_INPUT, "", 0);

    capsQueryAvailable = true;
    turnShiftOff();
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertFalse(shift);
  }

  @Test public void cursorMoveCancelsThePendingStartupCheck()
  {
    capsQueryAvailable = false;
    InputConnection ic = startEditor(MESSAGE_INPUT, "line\n", 2);
    assertFalse(shift);

    capsQueryAvailable = true;
    ic.setSelection(5, 5);
    assertNotEquals(0, ic.getCursorCapsMode(InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));
    autocap.selection_updated(2, 5);
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertFalse(shift);
  }

  @Test public void reportedMoveCancelsTheRetryEvenWithUnknownInitialSelection()
  {
    initialSelectionAvailable = false;
    cursorMoveCancelsThePendingStartupCheck();
  }

  @Test public void textAfterCursorDoesNotProveEmptiness()
  {
    capsQueryAvailable = false;
    startEditor(MESSAGE_INPUT, "draft", 0);
    assertFalse(shift);
  }

  @Test public void midSentenceStaysLowercase()
  {
    startEditor(MESSAGE_INPUT, "a draft", 3);
    assertFalse(shift);
  }

  @Test public void emptyPasswordDoesNotUseStartupFallback()
  {
    capsQueryAvailable = false;
    startEditor(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, "", 0);
    assertFalse(shift);
  }

  @Test public void emptyFieldWithoutSentenceCapsRequestStaysLowercase()
  {
    capsQueryAvailable = false;
    startEditor(InputType.TYPE_CLASS_TEXT, "", 0);
    assertFalse(shift);
  }

  @Test public void preferenceOptOutDisablesStartupAutocapitalisation()
  {
    prefs.edit().putBoolean("autocapitalisation", false).commit();
    config.refresh(context.getResources(), false, null);
    startEditor(MESSAGE_INPUT, "", 0);
    assertFalse(shift);
  }

  @Test public void enterRechecksAfterTheEditorInsertsANewline()
  {
    InputConnection ic = startEditor(MESSAGE_INPUT, "line", 4);
    autocap.event_sent(KeyEvent.KEYCODE_ENTER, 0);
    ic.commitText("\n", 1);
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertTrue(shift);
  }

  @Test public void committedNewlineEnablesShiftAsSoonAsTheCursorAdvances()
  {
    InputConnection ic = startEditor(MESSAGE_INPUT, "line", 4);
    autocap.typed("\n");
    ic.commitText("\n", 1);
    autocap.selection_updated(4, 5);
    assertTrue(shift);
  }

  @Test public void enterWithoutANewlineKeepsMidSentenceLowercase()
  {
    startEditor(MESSAGE_INPUT, "line", 4);
    autocap.event_sent(KeyEvent.KEYCODE_ENTER, 0);
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertFalse(shift);
  }

  @Test public void deletingLastCharacterStillEnablesShift()
  {
    InputConnection ic = startEditor(MESSAGE_INPUT, "a", 1);
    assertFalse(shift);

    ic.deleteSurroundingText(1, 0);
    autocap.event_sent(KeyEvent.KEYCODE_DEL, 0);
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertTrue(shift);
  }

  @Test public void unchangedSelectionDoesNotReapplyShiftInNewEditor()
  {
    startEditor(MESSAGE_INPUT, "a draft", 3);
    autocap.selection_updated(3, 4);
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();

    startEditor(MESSAGE_INPUT, "", 0);
    assertTrue(shift);
    turnShiftOff();
    autocap.selection_updated(0, 0);
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertFalse(shift);
  }

  @Test public void pendingUpdateFromPreviousEditorDoesNotReapplyShift()
  {
    startEditor(MESSAGE_INPUT, "", 0);
    autocap.event_sent(KeyEvent.KEYCODE_DEL, 0);

    startEditor(MESSAGE_INPUT, "", 0);
    assertTrue(shift);
    turnShiftOff();
    shadowOf(Looper.getMainLooper()).runToEndOfTasks();
    assertFalse(shift);
  }

  private void turnShiftOff()
  {
    shift = false;
    autocap.event_sent(KeyEvent.KEYCODE_SHIFT_LEFT, 0);
  }

  private InputConnection startEditor(int inputType, String text, int cursor)
  {
    EditText editor = new EditText(context);
    editor.setInputType(inputType);
    editor.setText(text);
    editor.setSelection(cursor);
    EditorInfo info = new EditorInfo();
    info.packageName = context.getPackageName();
    InputConnection ic = new InputConnectionWrapper(editor.onCreateInputConnection(info), false) {
      @Override public int getCursorCapsMode(int mode)
      {
        return capsQueryAvailable ? super.getCursorCapsMode(mode) : 0;
      }

      @Override public CharSequence getTextAfterCursor(int n, int flags)
      {
        return afterCursorAvailable ? super.getTextAfterCursor(n, flags) : null;
      }
    };
    if (!initialSelectionAvailable)
      info.initialSelStart = info.initialSelEnd = -1;
    config.editor_config.refresh(info, context.getResources());
    autocap.started(config, ic);
    return ic;
  }
}
