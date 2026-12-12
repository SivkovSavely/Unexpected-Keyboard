package juloo.keyboard2;

import android.os.Handler;
import android.view.inputmethod.InputConnection;
import android.view.KeyEvent;

public final class Autocapitalisation
{
  boolean _enabled = false;
  boolean _should_enable_shift = false;
  boolean _should_disable_shift = false;
  boolean _should_update_caps_mode = false;

  Handler _handler;
  InputConnection _ic;
  Callback _callback;
  int _caps_mode;
  private boolean _allow_empty_fallback;

  /** Keep track of the cursor to recognize cursor movements from typing. */
  int _cursor;
  private boolean _selection;

  public Autocapitalisation(Handler h, Callback cb)
  {
    _handler = h;
    _callback = cb;
  }

  /**
   * The events are: started, typed, event sent, selection updated
   * [started] does initialisation work and must be called before any other
   * event.
   */
  public void started(Config config, InputConnection ic)
  {
    cancel_startup_check();
    _handler.removeCallbacks(delayed_callback);
    _ic = ic;
    EditorConfig ec = config.editor_config;
    _cursor = ec.initial_sel_start;
    _selection = _cursor >= 0 && ec.initial_sel_end >= 0 && _cursor != ec.initial_sel_end;
    if (_selection)
      _cursor = Math.min(_cursor, ec.initial_sel_end);
    _caps_mode = ec.caps_mode;
    _allow_empty_fallback = ec.caps_initially_updated;
    _enabled = config.autocapitalisation && _caps_mode != 0;
    _should_update_caps_mode = false;
    _should_enable_shift = _enabled && ec.caps_initially_enabled;
    Logs.debug("autocap: enabled=" + _enabled + " initialShift=" + _should_enable_shift
        + " queryAtStartup=" + ec.caps_initially_updated + " selectionKnown=" + (_cursor >= 0));
    if (!_enabled)
      return;
    if (ec.caps_initially_updated && ic != null)
    {
      // Some connections report zero caps mode when input first starts.
      boolean cursor_caps = ic.getCursorCapsMode(_caps_mode) != 0;
      _should_enable_shift = cursor_caps
        || (_cursor == 0 && ec.initial_sel_end == 0 && initially_empty(ec, ic));
      Logs.debug("autocap: startup cursorCaps=" + cursor_caps + " shift=" + _should_enable_shift);
      // Some editors are not ready to answer until after the keyboard appears.
      if (!_should_enable_shift)
        _handler.postDelayed(startup_check, 150);
    }
    callback_now(true);
  }

  private final Runnable startup_check = () -> {
    boolean cursor_caps = _ic.getCursorCapsMode(_caps_mode) != 0;
    Logs.debug("autocap: startup recheck cursorCaps=" + cursor_caps);
    if (cursor_caps)
    {
      _should_enable_shift = true;
      callback_now(true);
    }
  };

  void cancel_startup_check()
  {
    _handler.removeCallbacks(startup_check);
  }

  void finished()
  {
    cancel_startup_check();
    _handler.removeCallbacks(delayed_callback);
    _ic = null;
    _enabled = false;
    _should_enable_shift = false;
    _should_update_caps_mode = false;
  }

  /** Recheck this editor, without restarting cursor tracking or using initial caps. */
  void recheck()
  {
    if (!can_recheck())
      return;
    cancel_startup_check();
    _handler.removeCallbacks(delayed_callback);
    _should_update_caps_mode = false;
    _should_enable_shift = _ic.getCursorCapsMode(_caps_mode) != 0
      || (_allow_empty_fallback && _cursor == 0 && live_editor_empty());
    callback_now(true);
  }

  boolean can_recheck()
  {
    return _enabled && _ic != null;
  }

  private static boolean initially_empty(EditorConfig ec, InputConnection ic)
  {
    if (ec.initial_text_before_cursor == null && ec.initial_text_after_cursor == null)
      return is_empty(ic.getTextBeforeCursor(1, 0)) && is_empty(ic.getTextAfterCursor(1, 0));
    return is_empty(ec.initial_text_before_cursor) && is_empty(ec.initial_text_after_cursor);
  }

  private static boolean is_empty(CharSequence text)
  {
    return text != null && text.length() == 0;
  }

  private boolean live_editor_empty()
  {
    if (!is_empty(_ic.getTextBeforeCursor(1, 0)) || !is_empty(_ic.getTextAfterCursor(1, 0)))
      return false;
    CharSequence selected = _ic.getSelectedText(0);
    return selected == null || is_empty(selected);
  }

  public void typed(CharSequence c)
  {
    cancel_startup_check();
    _selection = false;
    for (int i = 0; i < c.length(); i++)
      type_one_char(c.charAt(i));
    callback(false);
  }

  public void event_sent(int code, int meta)
  {
    cancel_startup_check();
    switch (code)
    {
      case KeyEvent.KEYCODE_DEL:
        if (_cursor > 0) _cursor--;
        _should_update_caps_mode = true;
        break;
      case KeyEvent.KEYCODE_ENTER:
        _selection = false;
        type_one_char('\n');
        break;
      // Ignore shift key events to avoid interferences when it is disabled.
      case KeyEvent.KEYCODE_SHIFT_LEFT:
        return;
      default:
        if (meta != 0)
        {
          _should_enable_shift = false;
          _should_update_caps_mode = false;
          return;
        }
        break;
    }
    callback(true);
  }

  public void stop()
  {
    cancel_startup_check();
    _should_enable_shift = false;
    _should_update_caps_mode = false;
    callback_now(true);
  }

  /** Pause auto capitalisation until [unpause()] is called. */
  public boolean pause()
  {
    boolean was_enabled = _enabled;
    stop();
    _enabled = false;
    return was_enabled;
  }

  /** Continue auto capitalisation after [pause()] was called. Argument is the
      output of [pause()]. */
  public void unpause(boolean was_enabled)
  {
    _enabled = was_enabled;
    _should_update_caps_mode = true;
    callback_now(true);
  }

  public static interface Callback
  {
    public void update_shift_state(boolean should_enable, boolean should_disable);
  }

  public void selection_updated(int old_cursor, int new_cursor)
  {
    selection_updated(old_cursor, new_cursor, new_cursor);
  }

  public void selection_updated(int old_cursor, int start, int end)
  {
    if (start < 0 || end < 0)
      return;
    int new_cursor = Math.min(start, end);
    boolean selection = start != end;
    if (_selection != selection || (selection && new_cursor != _cursor))
    {
      _selection = selection;
      _cursor = new_cursor;
      recheck(); // Resolve Shift before the first replacement key goes down.
      return;
    }
    if ((old_cursor >= 0 && old_cursor != new_cursor)
        || (_cursor >= 0 && _cursor != new_cursor))
      cancel_startup_check();
    if (new_cursor == _cursor) // Editor acknowledged the predicted edit.
    {
      if (_should_update_caps_mode && can_recheck())
        recheck();
      return;
    }
    if (new_cursor == 0 && _ic != null)
    {
      // Detect whether the input box has been cleared
      CharSequence t = _ic.getTextAfterCursor(1, 0);
      if (t != null && t.equals(""))
        _should_update_caps_mode = true;
    }
    _cursor = new_cursor;
    _should_enable_shift = false;
    callback(true);
  }

  Runnable delayed_callback = new Runnable()
  {
    public void run()
    {
      if (_should_update_caps_mode && _ic != null)
      {
        _should_enable_shift = _enabled && (_ic.getCursorCapsMode(_caps_mode) != 0);
        _should_update_caps_mode = false;
      }
      _callback.update_shift_state(_should_enable_shift, _should_disable_shift);
    }
  };

  /** Update the shift state if [_should_update_caps_mode] is true, then call
      [_callback.update_shift_state]. This is done after a short delay to wait
      for the editor to handle the events, as this might be called before the
      corresponding event is sent. */
  void callback(boolean might_disable)
  {
    _should_disable_shift = might_disable;
    // The callback must be delayed because [getCursorCapsMode] would sometimes
    // be called before the editor finished handling the previous event.
    _handler.postDelayed(delayed_callback, 50);
  }

  /** Like [callback] but runs immediately. */
  void callback_now(boolean might_disable)
  {
    _should_disable_shift = might_disable;
    delayed_callback.run();
  }

  void type_one_char(char c)
  {
    _cursor++;
    if (is_trigger_character(c))
      _should_update_caps_mode = true;
    else
      _should_enable_shift = false;
  }

  boolean is_trigger_character(char c)
  {
    switch (c)
    {
      case ' ':
      case '\n':
        return true;
      default:
        return false;
    }
  }
}
