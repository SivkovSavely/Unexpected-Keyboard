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
    config.editor_config.refresh(info, context.getResources());
    autocap.started(config, ic);
    return ic;
  }
}
