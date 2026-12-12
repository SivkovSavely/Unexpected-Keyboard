package juloo.keyboard2;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build.VERSION;
import java.util.ArrayList;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class ClipboardHistoryService
{
  /** Start the service on startup and start listening to clipboard changes. */
  public static void on_startup(Context ctx, ClipboardPasteCallback cb)
  {
    get_service(ctx);
    refresh_config();
    _paste_callback = cb;
  }

  /** Start the service if it hasn't been started before. Returns [null] if the
      feature is unsupported. */
  public static ClipboardHistoryService get_service(Context ctx)
  {
    if (VERSION.SDK_INT <= 11)
      return null;
    if (_service == null)
      _service = new ClipboardHistoryService(ctx);
    return _service;
  }

  public static void refresh_config()
  {
    if (_service != null)
      _service.update_history();
  }

  /** Send the given string to the editor. */
  public static void paste(String clip)
  {
    if (_paste_callback != null)
      _paste_callback.paste_from_clipboard_pane(clip);
  }

  private final Handler _handler = new Handler(Looper.getMainLooper());
  private final Runnable _expire = this::update_history;

  static ClipboardHistoryService _service = null;
  static ClipboardPasteCallback _paste_callback = null;

  ClipboardManager _cm;
  List<HistoryEntry> _history;
  OnClipboardHistoryChange _listener = null;

  ClipboardHistoryService(Context ctx)
  {
    _history = new ArrayList<HistoryEntry>();
    _cm = (ClipboardManager)ctx.getSystemService(Context.CLIPBOARD_SERVICE);
    _cm.addPrimaryClipChangedListener(this.new SystemListener());
  }

  public synchronized List<String> clear_expired_and_get_history()
  {
    prune();
    List<String> dst = new ArrayList<String>();
    for (HistoryEntry entry : _history)
      dst.add(entry.content);
    return dst;
  }

  private void prune()
  {
    _handler.removeCallbacks(_expire);
    Config config = Config.globalConfig();
    int limit = config.clipboard_history_limit;
    if (!config.clipboard_history_enabled)
      _history.clear();
    else if (limit < -1 && _history.size() > -limit)
      _history.subList(-limit, _history.size()).clear();
    else if (limit > 0)
    {
      long cutoff = SystemClock.elapsedRealtime() - TimeUnit.MINUTES.toMillis(limit);
      while (!_history.isEmpty())
      {
        int oldest = _history.size() - 1;
        long remaining = _history.get(oldest).copiedAt - cutoff;
        if (remaining > 0)
        {
          _handler.postDelayed(_expire, remaining);
          break;
        }
        _history.remove(oldest);
      }
    }
  }

  private synchronized void update_history()
  {
    prune();
    if (_listener != null)
      _listener.on_clipboard_history_change();
  }

  /** A confirmation may outlive the row or a later copy of the same text. */
  synchronized void dismiss(String clip)
  {
    for (int i = 0; i < _history.size(); i++)
      if (_history.get(i).content == clip)
      {
        _history.remove(i);
        update_history();
        return;
      }
  }

  /** Pinning removes all copies of the pinned text from recent history. */
  public synchronized void remove_history_entry(String clip)
  {
    for (int pos = _history.size() - 1; pos >= 0; pos--)
      if (_history.get(pos).content.equals(clip))
        _history.remove(pos);
    update_history();
  }

  /** Add clipboard entries to the history, skipping consecutive duplicates and
      empty strings. */
  public synchronized void add_clip(String clip)
  {
    if (!Config.globalConfig().clipboard_history_enabled || clip.isEmpty())
      return;
    if (!_history.isEmpty() && _history.get(0).content.equals(clip))
      _history.remove(0);
    _history.add(0, new HistoryEntry(clip));
    update_history();
  }

  public void set_on_clipboard_history_change(OnClipboardHistoryChange l) { _listener = l; }

  public static interface OnClipboardHistoryChange
  {
    public void on_clipboard_history_change();
  }

  /** Add what is currently in the system clipboard into the history. */
  void add_current_clip()
  {
    if (!Config.globalConfig().clipboard_history_enabled)
      return;
    ClipData clip = null;
    // getPrimaryClip might throw when the keyboard is disconnected.
    try { clip = _cm.getPrimaryClip(); } catch (Exception _e) {}
    if (clip == null)
      return;
    int count = clip.getItemCount();
    for (int i = 0; i < count; i++)
    {
      CharSequence text = clip.getItemAt(i).getText();
      if (text != null)
        add_clip(text.toString());
    }
  }

  final class SystemListener implements ClipboardManager.OnPrimaryClipChangedListener
  {
    public SystemListener() {}

    @Override
    public void onPrimaryClipChanged()
    {
      add_current_clip();
    }
  }

  static final class HistoryEntry
  {
    public final String content;

    public final long copiedAt = SystemClock.elapsedRealtime();

    public HistoryEntry(String c)
    {
      content = new String(c); // Distinct row identity for dismiss().
    }
  }

  public interface ClipboardPasteCallback
  {
    public void paste_from_clipboard_pane(String content);
  }
}
