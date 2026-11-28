package juloo.keyboard2.prefs;

import android.app.AlertDialog;
import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import java.util.List;
import juloo.keyboard2.R;

final class LayoutPicker
{
  interface Selection { void select(String id); }

  static void show(Context ctx, String[] labels, List<String> ids, Selection callback)
  {
    View view = View.inflate(ctx, R.layout.dialog_layout_picker, null);
    EditText search = view.findViewById(R.id.layout_search);
    ListView results = view.findViewById(R.id.layout_results);
    ArrayAdapter<Integer> adapter = new ArrayAdapter<Integer>(ctx, android.R.layout.simple_list_item_1) {
      @Override
      public View getView(int position, View row, android.view.ViewGroup parent)
      {
        android.widget.TextView text = (android.widget.TextView)super.getView(position, row, parent);
        text.setText(labels[getItem(position)]);
        return text;
      }
    };
    results.setAdapter(adapter);
    results.setEmptyView(view.findViewById(R.id.layout_no_results));
    search.addTextChangedListener(new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      public void onTextChanged(CharSequence s, int start, int before, int count) {}
      public void afterTextChanged(Editable s)
      {
        adapter.setNotifyOnChange(false);
        adapter.clear();
        adapter.addAll(LayoutSearch.matching_indices(labels, ids, s.toString()));
        adapter.notifyDataSetChanged();
        results.setSelection(0);
      }
    });
    adapter.addAll(LayoutSearch.matching_indices(labels, ids, ""));
    AlertDialog dialog = new AlertDialog.Builder(ctx).setView(view).create();
    results.setOnItemClickListener((parent, row, position, itemId) -> {
      String id = ids.get(adapter.getItem(position));
      dialog.dismiss();
      callback.select(id);
    });
    dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    view.requestFocus();
    dialog.show();
  }
}
