package juloo.keyboard2;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;
import java.util.Collections;
import java.util.List;

public final class ClipboardHistoryView extends NonScrollListView
  implements ClipboardHistoryService.OnClipboardHistoryChange
{
  List<String> _history;
  ClipboardHistoryService _service;
  ClipboardEntriesAdapter _adapter;

  public ClipboardHistoryView(Context ctx, AttributeSet attrs)
  {
    super(ctx, attrs);
    _adapter = this.new ClipboardEntriesAdapter();
    _service = ClipboardHistoryService.get_service(ctx);
    _history = _service == null ? Collections.emptyList() : _service.clear_expired_and_get_history();
    setAdapter(_adapter);
  }

  @Override
  protected void onAttachedToWindow()
  {
    super.onAttachedToWindow();
    if (_service != null)
    {
      _service.set_on_clipboard_history_change(this);
      update_data();
    }
  }

  @Override
  protected void onDetachedFromWindow()
  {
    if (_service != null)
      _service.set_on_clipboard_history_change(null);
    _history = Collections.emptyList();
    _adapter.notifyDataSetChanged();
    super.onDetachedFromWindow();
  }

  private void pin_entry(String clip)
  {
    if (getParent() == null || !_history.contains(clip))
      return;
    ClipboardPinView pinned = ((ViewGroup)getParent()).findViewById(R.id.clipboard_pin_view);
    pinned.add_entry(clip);
    _service.remove_history_entry(clip);
  }

  @Override
  public void on_clipboard_history_change()
  {
    update_data();
  }

  @Override
  protected void onWindowVisibilityChanged(int visibility)
  {
    super.onWindowVisibilityChanged(visibility);
    if (visibility == View.VISIBLE && _service != null)
      update_data();
  }

  void update_data()
  {
    _history = _service.clear_expired_and_get_history();
    _adapter.notifyDataSetChanged();
    invalidate();
  }

  class ClipboardEntriesAdapter extends BaseAdapter
  {
    public ClipboardEntriesAdapter() {}

    @Override
    public int getCount() { return _history.size(); }
    @Override
    public Object getItem(int pos) { return _history.get(pos); }
    @Override
    public long getItemId(int pos) { return _history.get(pos).hashCode(); }

    @Override
    public View getView(final int pos, View v, ViewGroup _parent)
    {
      if (v == null)
        v = View.inflate(getContext(), R.layout.clipboard_history_entry, null);
      String clip = _history.get(pos);
      TextView preview = v.findViewById(R.id.clipboard_entry_text);
      preview.setText(clip);
      preview.setOnClickListener(view -> ClipboardHistoryService.paste(clip));
      v.findViewById(R.id.clipboard_entry_addpin).setOnClickListener(view -> pin_entry(clip));
      ClipboardPinView.bind_delete(v, () -> _service.dismiss(clip));
      return v;
    }
  }
}
