package juloo.keyboard2;

import android.os.Build.VERSION;
import android.os.Handler;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.SurroundingText;

/** A candidate belongs to a particular editor window, not just a spelling. */
public final class CurrentlyTypedWord
{
  private static final int LIMIT = 64;
  private final Handler _handler;
  private final Callback _callback;
  private InputConnection _ic;
  private boolean _enabled, _has_selection;
  private int _cursor;
  private Snapshot _current;
  private final Runnable _retry = this::refresh;

  public CurrentlyTypedWord(Handler h, Callback cb)
  {
    _handler = h;
    _callback = cb;
  }

  public String get() { return _current == null ? "" : _current.word; }
  public boolean is_selection_not_empty() { return _has_selection; }

  public void started(Config conf, InputConnection ic, boolean active)
  {
    finished();
    _ic = ic;
    EditorConfig e = conf.editor_config;
    _has_selection = e.initial_sel_start != e.initial_sel_end;
    _cursor = Math.min(e.initial_sel_start, e.initial_sel_end);
    set_active(active);
  }

  public void finished()
  {
    _handler.removeCallbacks(_retry);
    _ic = null;
    _current = null;
    _enabled = _has_selection = false;
  }

  void set_active(boolean active)
  {
    _handler.removeCallbacks(_retry);
    _enabled = active && _ic != null;
    _current = null;
    if (_enabled)
      refresh();
    else if (_ic != null)
      _callback.currently_typed_word("");
  }

  public void selection_updated(int oldStart, int start, int end)
  {
    _has_selection = start != end;
    _cursor = Math.min(start, end);
    if (!_enabled) return;
    if (_has_selection || start < 0)
    {
      _handler.removeCallbacks(_retry);
      publish(null);
    }
    else
      refresh(); // Same coordinates can mean a completely different word.
  }

  void committed(int removed, int added)
  {
    _cursor = _cursor < removed ? -1 : _cursor - removed + added;
    _has_selection = false;
    edited(false);
  }

  /** Key events are dispatched asynchronously. Never predict a deletion. */
  void edited(boolean asynchronous)
  {
    if (!_enabled) return;
    if (asynchronous)
    {
      _cursor = -1;
      publish(null);
    }
    else
      refresh();
    _handler.removeCallbacks(_retry);
    _handler.postDelayed(_retry, 50);
  }

  void refresh()
  {
    if (_enabled) publish(_has_selection ? null : read(false));
  }

  private void publish(Snapshot next)
  {
    if (next != null && next.matches(_current)) return;
    _current = next;
    _callback.currently_typed_word(get());
  }

  Snapshot validated()
  {
    Snapshot live = read(true);
    if (live != null && live.matches(_current)) return live;
    if (_enabled) publish(live);
    return null;
  }

  Snapshot read(boolean validate)
  {
    if (!_enabled || _ic != _callback.getCurrentInputConnection()) return null;
    try
    {
      if (VERSION.SDK_INT >= 31)
      {
        SurroundingText st = _ic.getSurroundingText(LIMIT, LIMIT, 0);
        if (st == null) return null;
        int pos = st.getSelectionStart();
        _has_selection = pos != st.getSelectionEnd();
        CharSequence text = st.getText();
        if (_has_selection || pos < 0 || pos > LIMIT || pos > text.length()
            || text.length() - pos > LIMIT) return null;
        int cursor = st.getOffset() < 0 ? legacy_cursor(pos, validate) : st.getOffset() + pos;
        if (cursor < pos) return null;
        _cursor = cursor;
        return new Snapshot(cursor, text.subSequence(0, pos).toString(),
            text.subSequence(pos, text.length()).toString());
      }
      CharSequence before = _ic.getTextBeforeCursor(LIMIT, 0);
      CharSequence after = _ic.getTextAfterCursor(LIMIT, 0);
      if (before == null || after == null || before.length() > LIMIT || after.length() > LIMIT)
        return null;
      int cursor = legacy_cursor(before.length(), validate);
      if (cursor < before.length()) return null;
      _cursor = cursor;
      return new Snapshot(cursor, before.toString(), after.toString());
    }
    catch (RuntimeException unavailable)
    {
      // The remote editor can disappear during a read.
      return null;
    }
  }

  private int legacy_cursor(int before, boolean validate)
  {
    // Many editors return the entire document regardless of hintMaxChars.
    // Use this only to verify a destructive replacement, never while typing.
    if (!validate)
    {
      if (before < LIMIT) return before;
      return _cursor;
    }
    ExtractedTextRequest req = new ExtractedTextRequest();
    req.hintMaxChars = 1;
    ExtractedText et = _ic.getExtractedText(req, 0);
    if (et == null || et.startOffset < 0 || et.selectionStart < 0) return -1;
    _has_selection = et.selectionStart != et.selectionEnd;
    return _has_selection ? -1 : et.startOffset + et.selectionStart;
  }

  static final class Snapshot
  {
    final int cursor;
    final int suffixLength;
    final String before, after, word;

    Snapshot(int cursor, String before, String after)
    {
      this.cursor = cursor;
      this.before = before;
      this.after = after;
      int end = 0;
      while (end < after.length() && is_word_char(after.codePointAt(end)))
        end += Character.charCount(after.codePointAt(end));
      suffixLength = end;
      word = token();
    }

    boolean matches(Snapshot other)
    {
      return other != null && cursor == other.cursor && before.equals(other.before)
          && after.equals(other.after);
    }

    private String token()
    {
      if (suffixLength == LIMIT || (suffixLength < after.length()
          && !boundary(after.codePointAt(suffixLength)))) return "";
      int start = before.length();
      while (start > 0)
      {
        int cp = before.codePointBefore(start);
        if (boundary(cp)) break;
        if (!is_word_char(cp)) return "";
        start -= Character.charCount(cp);
      }
      // A slice starting inside a word cannot establish the replacement range.
      if (start == 0 && cursor != before.length()) return "";
      if (start == before.length()) return "";
      return before.substring(start) + after.substring(0, suffixLength);
    }

    private static boolean boundary(int cp)
    {
      return !is_word_char(cp) && Character.getType(cp) != Character.SURROGATE;
    }
  }

  public static boolean is_word_char(int c)
  {
    return Character.isLetterOrDigit(c) || c == '\'' || c == '’'
        || Character.getType(c) == Character.NON_SPACING_MARK
        || Character.getType(c) == Character.COMBINING_SPACING_MARK;
  }

  public interface Callback
  {
    void currently_typed_word(String word);
    InputConnection getCurrentInputConnection();
  }
}
