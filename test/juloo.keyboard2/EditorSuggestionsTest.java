package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import java.time.Duration;
import juloo.keyboard2.suggestions.Suggestions;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28, shadows = EditorSuggestionsTest.Results.class,
    instrumentedPackages = "juloo.keyboard2.suggestions")
public class EditorSuggestionsTest implements KeyEventHandler.IReceiver
{
  @Implements(value = Suggestions.class, isInAndroidSdk = false)
  public static class Results
  {
    @Implementation protected boolean active() { return eligible; }

    @Implementation protected boolean is_current(String word, String candidate)
    {
      return word.equals("Привкт") && candidate == "Привет"
          || word.equals("при") && (candidate == RESULT || candidate == PHRASE)
          || (word.equals("привлдит") || word.equals("привод")) && candidate == CORRECTION;
    }
  }

  private static final String RESULT = "привет";
  private static final String CORRECTION = "приводит";
  private static final String PHRASE = "привет мир";
  private static boolean eligible;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private Config config;
  private EditText field;
  private InputConnection connection;
  private KeyEventHandler keys;
  private Suggestions suggestions;
  private int reads, extractions;
  private boolean delayCommit, rejectCommit;
  private boolean unavailable;

  @Before public void setup()
  {
    Context app = RuntimeEnvironment.getApplication();
    SharedPreferences prefs = app.getSharedPreferences("editor_test", Context.MODE_PRIVATE);
    prefs.edit().putInt("version", 4).commit();
    Config.initGlobalConfig(prefs, app.getResources(), false, null);
    config = Config.globalConfig();
    config.suggestions_enabled = config.editor_config.should_show_candidates_view = true;
    config.autocapitalisation = false;
    eligible = true;
    field = new EditText(app);
    connection = new InputConnectionWrapper(field.onCreateInputConnection(new EditorInfo()), false) {
      @Override public ExtractedText getExtractedText(ExtractedTextRequest req, int flags)
      {
        extractions++;
        return super.getExtractedText(req, flags);
      }

      @Override public boolean commitText(CharSequence text, int position)
      {
        if (rejectCommit) return false;
        if (!delayCommit) return super.commitText(text, position);
        handler.post(() -> super.commitText(text, position));
        return true;
      }

      @Override public CharSequence getTextAfterCursor(int n, int flags)
      {
        reads++;
        return unavailable ? null : super.getTextAfterCursor(n, flags);
      }

      @Override public boolean sendKeyEvent(KeyEvent event)
      {
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_DEL)
          handler.post(() -> deleteSurroundingText(1, 0));
        return true;
      }
    };
    suggestions = new Suggestions(this, config);
    keys = new KeyEventHandler(config, this, suggestions);
    keys.started();
  }

  private void edit(String text)
  {
    field.setText(text);
    field.setSelection(text.length());
  }

  private void press(String key)
  {
    keys.key_up(TestUtils.key(key), Pointers.Modifiers.EMPTY);
  }

  @Test public void unreliableSelectionCannotAppendACorrection()
  {
    config.editor_config.should_move_cursor_force_fallback = true;
    keys.started();
    keys.send_text("при");
    keys.suggestion_entered(RESULT);
    assertEquals("при", field.getText().toString());
  }

  @Test public void failedCommitPreservesOriginalWordAndCursor()
  {
    keys.send_text("при");
    rejectCommit = true;
    keys.suggestion_entered(RESULT);
    assertEquals("при", field.getText().toString());
    assertEquals(3, field.getSelectionStart());
    assertEquals(3, field.getSelectionEnd());
  }

  @Test public void recoverAndReplaceWholeTokenWithTextOnRight()
  {
    config.suggestions_add_space = config.space_bar_auto_complete = false;
    edit("Еще  во");
    field.setSelection(4);
    keys.selection_updated(7, 4, 4);
    keys.send_text("привлдит");
    assertEquals("привлдит", keys._typedword.get());
    keys.handle_space_bar();
    assertEquals("", keys._typedword.get());
    keys.handle_backspace();
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals("привлдит", keys._typedword.get());
    for (int i = 0; i < 4; i++) keys.handle_backspace();
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals("прив", keys._typedword.get());
    keys.send_text("од");
    assertEquals("привод", keys._typedword.get());
    keys.suggestion_entered(CORRECTION);
    assertEquals("Еще приводит во", field.getText().toString());
    assertEquals(12, field.getSelectionStart());
  }

  @Test public void delayedHeldBackspaceRecoversPreviousRussianWord()
  {
    keys.send_text("привет мир");
    assertEquals("мир", keys._typedword.get());
    int before = reads;
    for (int i = 0; i < 4; i++) keys.handle_backspace();
    assertEquals("", keys._typedword.get());
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals(before + 1, reads);
    assertEquals("привет", keys._typedword.get());
    keys.send_text("ик");
    assertEquals("приветик", keys._typedword.get());
    keys.send_text(" снова");
    for (int i = 0; i < 11; i++) keys.handle_backspace();
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals("при", keys._typedword.get());
    keys.selection_updated(14, 3, 3);
    assertEquals(0, extractions);
    config.suggestions_add_space = true;
    keys.suggestion_entered(RESULT);
    assertEquals("привет ", field.getText().toString());
    keys.send_text("мир");
    assertEquals("мир", keys._typedword.get());
  }

  @Test public void delayedMultiwordCompletionUsesOrdinaryBackspace()
  {
    for (boolean space : new boolean[] { false, true })
    {
      edit("");
      keys.selection_updated(0, 0, 0);
      config.suggestions_add_space = space;
      keys.send_text("\uD83C\uDF0D при");
      delayCommit = true;
      keys.suggestion_entered(PHRASE);
      delayCommit = false;
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
      assertEquals("\uD83C\uDF0D привет мир" + (space ? " " : ""), field.getText().toString());
      keys.handle_backspace();
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
      assertEquals("\uD83C\uDF0D привет ми" + (space ? "р" : ""), field.getText().toString());
    }
  }

  @Test public void ineligibleModeBlocksStartupAndReactivationReads()
  {
    eligible = false;
    int before = reads;
    keys.started();
    keys.refresh_suggestions(true);
    keys.send_text("при");
    keys.selection_updated(0, 3, 3);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals(before, reads);
    assertEquals(0, extractions);
    eligible = true;
    keys.refresh_suggestions(true);
    assertEquals("при", keys._typedword.get());
  }

  @Test public void sliderAndSamePositionExternalEdit()
  {
    keys.send_text("дом кот");
    keys.handle_slider(KeyValue.Slider.Cursor_left, 1, true);
    assertEquals("кот", keys._typedword.get());
    keys.handle_slider(KeyValue.Slider.Cursor_left, 3, false);
    assertEquals("дом", keys._typedword.get());
    edit("лес");
    keys.selection_updated(3, 3, 3);
    assertEquals("лес", keys._typedword.get());
  }

  @Test public void noReplacementForStaleIdentityRangeSelectionOrConnection()
  {
    keys.send_text("при при");
    keys.suggestion_entered(new String(RESULT));
    assertEquals("при при", field.getText().toString());
    field.setSelection(3);
    keys.suggestion_entered(RESULT);
    assertEquals("при при", field.getText().toString());
    keys.refresh_suggestions(true);
    field.setSelection(3, 7);
    keys.suggestion_entered(RESULT);
    assertEquals("при при", field.getText().toString());
    edit("при");
    keys.selection_updated(3, 3, 3);
    keys.refresh_suggestions(true);
    connection = new InputConnectionWrapper(connection, false);
    keys.suggestion_entered(RESULT);
    assertEquals("при", field.getText().toString());
  }

  @Test public void sameLengthEditAndMissingContextCannotBeReplaced()
  {
    keys.send_text("при");
    edit("дом");
    keys.suggestion_entered(RESULT);
    assertEquals("дом", field.getText().toString());
    edit("при");
    keys.refresh_suggestions(true);
    unavailable = true;
    keys.suggestion_entered(RESULT);
    assertEquals("при", field.getText().toString());
    unavailable = false;
    edit(new String(new char[500]).replace('\0', 'a'));
    keys.refresh_suggestions(true);
    assertEquals("", keys._typedword.get());
    edit("\uD801\uDC00при");
    keys.refresh_suggestions(true);
    assertEquals(field.getText().toString(), keys._typedword.get());
    field.setSelection(1);
    keys.selection_updated(5, 1, 1);
    assertEquals("", keys._typedword.get());
  }

  @Test public void tapSpacePreferenceAndBackspace()
  {
    config.suggestions_add_space = false;
    keys.send_text("при");
    keys.suggestion_entered(RESULT);
    assertEquals(RESULT, field.getText().toString());
    config.suggestions_add_space = true;
    edit("при");
    keys.refresh_suggestions(true);
    keys.suggestion_entered(RESULT);
    assertEquals("привет ", field.getText().toString());
    keys.handle_backspace();
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals(RESULT, field.getText().toString());
  }

  @Test @org.robolectric.annotation.Config(sdk = {28, 33})
  public void correctionAtEveryInteriorPositionAndEndKeepsCorrectedSpelling()
  {
    config.suggestions_add_space = true;
    for (int i = 1; i <= 6; i++)
    {
      edit("Привкт");
      field.setSelection(i);
      keys.selection_updated(6, i, i);
      assertEquals("Привкт", keys._typedword.get());
      keys.suggestion_entered("Привет");
      assertEquals("Привет ", field.getText().toString());
      press("backspace");
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
      assertEquals("Привет", field.getText().toString());
    }
  }

  @Test public void midWordCorrectionPreservesAdjacentTextAndRestoresCursorOnFailure()
  {
    config.suggestions_add_space = true;
    edit("До при после");
    field.setSelection(4);
    keys.selection_updated(12, 4, 4);
    rejectCommit = true;
    keys.suggestion_entered(RESULT);
    assertEquals(4, field.getSelectionStart());
    assertEquals("До при после", field.getText().toString());
    rejectCommit = false;
    keys.refresh_suggestions(true);
    keys.suggestion_entered(RESULT);
    assertEquals("До привет после", field.getText().toString());
  }

  @Test public void spaceInsideWordSplitsInsteadOfAutocorrecting()
  {
    config.space_bar_auto_complete = true;
    press("п"); press("р"); press("и");
    field.setSelection(1);
    keys.selection_updated(3, 1, 1);
    suggestions.suggestions[0] = RESULT;
    suggestions.count = 1;
    press("space");
    assertEquals("п ри", field.getText().toString());
  }

  @Test public void spaceCompletionRequiresOptInAndUndoChecksLiveText()
  {
    for (boolean enabled : new boolean[] { false, true })
    {
      config.space_bar_auto_complete = enabled;
      config.suggestions_add_space = false;
      edit("");
      press("п"); press("р"); press("и");
      suggestions.suggestions[0] = RESULT;
      suggestions.count = 1;
      keys.handle_space_bar();
      assertEquals(enabled ? "привет " : "при ", field.getText().toString());
    }
    edit("другой ");
    keys.handle_backspace();
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals("другой", field.getText().toString());
  }

  @Test public void inactiveAndFinishedSessionsCancelPendingReads()
  {
    keys.send_text("при");
    keys.handle_backspace();
    keys.refresh_suggestions(false);
    int before = reads;
    keys.selection_updated(3, 2, 2);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals(before, reads);
    keys.selection_updated(2, 2, 2);
    keys.refresh_suggestions(true);
    assertEquals("пр", keys._typedword.get());
    keys.handle_backspace();
    keys.finishInputView();
    before = reads;
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals(before, reads);
    edit("дом");
    keys.started();
    assertEquals("дом", keys._typedword.get());
  }

  @Test public void automaticCorrectionCanBeUndoneUntilCursorMoves()
  {
    config.space_bar_auto_complete = true;
    for (boolean move : new boolean[] { false, true })
    {
      edit("");
      press("п"); press("р"); press("и");
      suggestions.suggestions[0] = RESULT;
      suggestions.count = 1;
      press("space");
      assertEquals(RESULT + " ", field.getText().toString());
      if (move)
      {
        keys.move_cursor(-1);
        keys.move_cursor(1);
      }
      press("backspace");
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
      assertEquals(move ? RESULT : "при ", field.getText().toString());
    }
  }

  @Test public void sensitiveSessionDoesNotReadOrReplace()
  {
    config.editor_config.should_show_candidates_view = false;
    int before = reads;
    keys.started();
    keys.send_text("при");
    keys.refresh_suggestions(true);
    keys.suggestion_entered(RESULT);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    assertEquals(before, reads);
    assertEquals("при", field.getText().toString());
  }

  public InputConnection getCurrentInputConnection() { return connection; }
  public Handler getHandler() { return handler; }
  public boolean is_text_layout_active() { return true; }
  public void set_suggestions(Suggestions s) {}
  public void handle_event_key(KeyValue.Event event) {}
  public void set_shift_state(boolean state, boolean lock) {}
  public void set_compose_pending(boolean pending) {}
  public void selection_state_changed(boolean active) {}
}
