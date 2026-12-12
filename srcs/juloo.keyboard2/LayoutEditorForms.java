package juloo.keyboard2;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

final class LayoutEditorForms
{
  private static final int KEYBOARD = 0, ROW = 1, KEY = 2, MODMAP = 3;
  static final int[] FIELD_ORDER = {0, 7, 1, 5, 3, 8, 4, 6, 2};
  static final int[] DIRECTIONS = { R.string.layout_editor_center,
    R.string.layout_editor_nw, R.string.layout_editor_ne, R.string.layout_editor_sw, R.string.layout_editor_se,
    R.string.layout_editor_w, R.string.layout_editor_e, R.string.layout_editor_n, R.string.layout_editor_s };
  private static final List<String> BOOLS = Arrays.asList("", "true", "false");
  private static final List<String> ROLES = Arrays.asList("", "normal", "action", "space_bar", "suggestion");
  private static final List<String> MODS = Arrays.asList("shift", "fn", "ctrl");

  private final LayoutEditorActivity activity;
  private final LayoutEditorDraft draft;
  private LinearLayout host;
  private ScrollView scroll;
  private int section, hold, mapping;
  int row, key;

  LayoutEditorForms(LayoutEditorActivity activity, LayoutEditorDraft draft, Bundle state)
  {
    this.activity = activity;
    this.draft = draft;
    section = state == null ? KEY : state.getInt("section", KEY);
    row = state == null ? 0 : state.getInt("row");
    key = state == null ? 0 : state.getInt("key");
    hold = state == null ? 0 : state.getInt("hold");
    mapping = state == null ? 0 : state.getInt("mapping");
  }

  void saveState(Bundle out)
  {
    out.putInt("section", section);
    out.putInt("row", row);
    out.putInt("key", key);
    out.putInt("hold", hold);
    out.putInt("mapping", mapping);
  }

  View view()
  {
    scroll = new ScrollView(activity);
    host = activity.column();
    host.setPadding(activity.dp(6), 0, activity.dp(6), activity.dp(12));
    scroll.addView(host);
    render(false);
    return scroll;
  }

  void selectKey(int r, int c)
  {
    row = r;
    key = c;
    hold = 0;
    section = KEY;
    render(false);
  }

  private void render(boolean keepScroll)
  {
    int y = keepScroll ? scroll.getScrollY() : 0;
    host.removeAllViews();
    Element keyboard = draft.root();
    if (keyboard == null)
      label(host, R.string.layout_editor_fix_xml);
    else
    {
      List<Element> rows = LayoutEditorDraft.children(keyboard, "row");
      row = clamp(row, rows.size());
      Element selected = row < 0 ? null : rows.get(row);
      List<Element> keys = LayoutEditorDraft.children(selected, "key");
      key = clamp(key, keys.size());
      choose(host, R.string.layout_editor_section, Arrays.asList(
          text(R.string.layout_editor_keyboard), text(R.string.layout_editor_rows),
          text(R.string.layout_editor_keys), text(R.string.layout_editor_modmap)), section,
          i -> { section = i; render(false); });
      switch (section)
      {
        case KEYBOARD: keyboard(keyboard); break;
        case ROW: rows(keyboard, rows, selected, true); break;
        case KEY:
          rows(keyboard, rows, selected, false);
          if (selected != null)
            keys(rows, selected, keys);
          break;
        case MODMAP: modmap(keyboard); break;
      }
    }
    activity.refreshPreview();
    scroll.scrollTo(0, y);
  }

  private void keyboard(Element keyboard)
  {
    attribute(keyboard, "name", R.string.layout_editor_name);
    attribute(keyboard, "script", R.string.layout_editor_script);
    attribute(keyboard, "numpad_script", R.string.layout_editor_numpad_script);
    attribute(keyboard, "width", R.string.layout_editor_width);
    option(keyboard, "bottom_row", R.string.layout_editor_bottom, BOOLS);
    option(keyboard, "embedded_number_row", R.string.layout_editor_number, BOOLS);
    option(keyboard, "locale_extra_keys", R.string.layout_editor_locale, BOOLS);
    CheckBox disable = new CheckBox(activity);
    disable.setText(R.string.layout_editor_disable_caps);
    disable.setChecked("false".equals(keyboard.getAttribute("autocapitalisation")));
    disable.setOnCheckedChangeListener((v, checked) ->
        setAttribute(keyboard, "autocapitalisation", checked ? "false" : ""));
    host.addView(disable);
  }

  private void rows(Element keyboard, List<Element> rows, Element selected, boolean edit)
  {
    List<String> labels = new ArrayList<>();
    for (int i = 0; i < rows.size(); i++)
      labels.add(activity.getString(R.string.layout_editor_row_number, i + 1));
    choose(host, R.string.layout_editor_row, labels, row,
        i -> { row = i; key = hold = 0; render(false); });
    LinearLayout actions = actions();
    activity.action(actions, R.string.layout_editor_add_row, () -> {
      Element added = add(keyboard, "row");
      add(added, "key").setAttribute("c", "a");
      row = rows.size();
      key = hold = 0;
      restructure();
    });
    if (!edit || selected == null)
      return;
    movement(selected, rows, row, i -> row = i);
    attribute(selected, "height", R.string.layout_editor_height);
    attribute(selected, "shift", R.string.layout_editor_top_gap);
    attribute(selected, "scale", R.string.layout_editor_scale);
  }

  private void keys(List<Element> rows, Element parent, List<Element> keys)
  {
    List<String> labels = new ArrayList<>();
    for (int i = 0; i < keys.size(); i++)
      labels.add(numbered(i, keys.get(i).getAttribute(LayoutEditorDraft.slotAttribute(keys.get(i), 0))));
    choose(host, R.string.layout_editor_key, labels, key,
        i -> { key = i; hold = 0; render(false); });
    LinearLayout actions = actions();
    activity.action(actions, R.string.layout_editor_add_key, () -> {
      View focused = host.findFocus();
      Object field = focused instanceof EditText ? focused.getTag() : null;
      add(parent, "key").setAttribute("c", "a");
      key = keys.size();
      hold = 0;
      restructure();
      EditText next = field == null ? null : host.findViewWithTag(field);
      if (next != null && next.requestFocus()) next.selectAll();
    });
    if (key < 0)
      return;
    Element selected = keys.get(key);
    if (rows.size() > 1)
      activity.action(actions, R.string.layout_editor_move_to_row, () -> {
        List<String> labelsForRows = new ArrayList<>();
        List<Integer> targets = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++)
          if (i != row)
          {
            labelsForRows.add(activity.getString(R.string.layout_editor_row_number, i + 1));
            targets.add(i);
          }
        new android.app.AlertDialog.Builder(activity).setTitle(R.string.layout_editor_move_to_row)
            .setItems(labelsForRows.toArray(new String[0]), (d, which) -> {
              row = targets.get(which);
              Element target = rows.get(row);
              key = LayoutEditorDraft.children(target, "key").size();
              target.appendChild(selected);
              restructure();
            }).show();
      });
    movement(selected, keys, key, i -> key = i);
    for (int slot : FIELD_ORDER)
      slot(selected, slot);
    keyAttribute(selected, "anticircle", R.string.layout_editor_anticircle);
    attribute(selected, "width", R.string.layout_editor_width);
    attribute(selected, "shift", R.string.layout_editor_left_gap);
    attribute(selected, "indication", R.string.layout_editor_indication);
    option(selected, "role", R.string.layout_editor_role, ROLES);
    holds(selected);
  }

  private void slot(Element selected, int slot)
  {
    binding(selected, LayoutEditorDraft.slotAttribute(selected, slot), DIRECTIONS[slot], slot);
  }

  private void binding(Element selected, String attr, int label, int slot)
  {
    String displayAttr = slot >= 0 ? "display" + slot : attr + "_display";
    String value = selected.getAttribute(attr);
    String display = selected.getAttribute(displayAttr);
    LinearLayout line = actions();
    LinearLayout entry = activity.column();
    line.addView(entry, new LinearLayout.LayoutParams(0, -2, 1));
    CheckBox localized = new CheckBox(activity);
    localized.setText(R.string.layout_editor_loc);
    localized.setContentDescription(activity.getString(R.string.layout_editor_loc_for, text(label)));
    localized.setChecked(slot >= 0 && value.startsWith("loc "));
    if (localized.isChecked()) value = value.substring(4);
    // Split simple legacy labels, but keep macros and quoted actions intact.
    int colon = value.indexOf(':');
    if (display.isEmpty() && colon > 0 && value.substring(colon + 1).matches("[^,:\\\\']+"))
    {
      display = value.substring(0, colon);
      value = value.substring(colon + 1);
    }
    EditText input = field(entry, label, value, null);
    EditText legend = field(host, R.string.layout_editor_display, display, null);
    legend.setTag(-label);
    legend.setContentDescription(activity.getString(R.string.layout_editor_display_for, text(label)));
    LayoutEditorActivity.TextChanged update = ignored -> {
      String action = input.getText().toString();
      if (legend.length() == 0) selected.removeAttribute(displayAttr);
      else selected.setAttribute(displayAttr, legend.getText().toString());
      setAttribute(selected, attr, action.isEmpty() || !localized.isChecked() ? action : "loc " + action);
    };
    input.addTextChangedListener(LayoutEditorActivity.watch(update));
    legend.addTextChangedListener(LayoutEditorActivity.watch(update));
    localized.setOnCheckedChangeListener((v, on) -> update.set(""));
    picker(line, input, legend, label);
    if (slot >= 0) line.addView(localized);
  }

  private void keyAttribute(Element e, String attr, int label)
  {
    binding(e, attr, label, -1);
  }

  private void picker(LinearLayout line, EditText input, EditText legend, int label)
  {
    Button button = new Button(activity);
    button.setText("…");
    button.setContentDescription(activity.getString(R.string.layout_editor_special_for, text(label)));
    button.setOnClickListener(v -> LayoutEditorKeys.show(activity, input, legend));
    line.setGravity(android.view.Gravity.CENTER_VERTICAL);
    line.addView(button, new LinearLayout.LayoutParams(activity.dp(48), activity.dp(48)));
  }

  private void holds(Element selected)
  {
    List<Element> entries = LayoutEditorDraft.children(selected, "hold");
    hold = clamp(hold, entries.size());
    List<String> labels = new ArrayList<>();
    for (int i = 0; i < entries.size(); i++)
      labels.add(numbered(i, entries.get(i).getAttribute("value")));
    choose(host, R.string.layout_editor_holds, labels, hold, i -> { hold = i; render(true); });
    activity.action(actions(), R.string.layout_editor_add_hold, () -> {
      add(selected, "hold").setAttribute("value", "");
      hold = entries.size();
      restructure();
    });
    if (hold >= 0)
    {
      Element entry = entries.get(hold);
      movement(entry, entries, hold, i -> hold = i);
      keyAttribute(entry, "value", R.string.layout_editor_value);
    }
  }

  private void modmap(Element keyboard)
  {
    List<Element> maps = LayoutEditorDraft.children(keyboard, "modmap");
    Element map = maps.isEmpty() ? null : maps.get(0);
    List<Element> entries = LayoutEditorDraft.children(map, null);
    mapping = clamp(mapping, entries.size());
    List<String> labels = new ArrayList<>();
    for (int i = 0; i < entries.size(); i++)
    {
      Element entry = entries.get(i);
      labels.add(numbered(i, entry.getTagName() + ": " + entry.getAttribute("a") + " → " + entry.getAttribute("b")));
    }
    choose(host, R.string.layout_editor_mappings, labels, mapping, i -> { mapping = i; render(true); });
    activity.action(actions(), R.string.layout_editor_add_mapping, () -> {
      Element entry = add(map == null ? add(keyboard, "modmap") : map, "shift");
      entry.setAttribute("a", "a");
      entry.setAttribute("b", "A");
      mapping = entries.size();
      restructure();
    });
    if (mapping < 0)
      return;
    Element entry = entries.get(mapping);
    movement(entry, entries, mapping, i -> mapping = i);
    List<String> types = withCurrent(MODS, entry.getTagName());
    choose(host, R.string.layout_editor_modifier, types, types.indexOf(entry.getTagName()), i -> {
      Element renamed = entry.getOwnerDocument().createElement(types.get(i));
      for (int a = 0; a < entry.getAttributes().getLength(); a++)
      {
        Node attr = entry.getAttributes().item(a);
        renamed.setAttribute(attr.getNodeName(), attr.getNodeValue());
      }
      while (entry.hasChildNodes())
        renamed.appendChild(entry.getFirstChild());
      map.replaceChild(renamed, entry);
      restructure();
    });
    keyAttribute(entry, "a", R.string.layout_editor_from);
    keyAttribute(entry, "b", R.string.layout_editor_to);
  }

  private void movement(Element item, List<Element> entries, int index, Pick selection)
  {
    LinearLayout line = actions();
    Button earlier = activity.action(line, R.string.layout_editor_earlier, () -> {
      LayoutEditorDraft.move(item, entries, -1);
      selection.select(index - 1);
      restructure();
    });
    earlier.setEnabled(index > 0);
    Button later = activity.action(line, R.string.layout_editor_later, () -> {
      LayoutEditorDraft.move(item, entries, 1);
      selection.select(index + 1);
      restructure();
    });
    later.setEnabled(index + 1 < entries.size());
    activity.action(line, R.string.layout_editor_delete, () -> {
      item.getParentNode().removeChild(item);
      selection.select(clamp(index, entries.size() - 1));
      restructure();
    });
  }

  private void restructure()
  {
    if (!draft.changed())
      activity.showSizeLimit();
    render(true);
  }

  private void option(Element e, String attr, int label, List<String> values)
  {
    String current = e.getAttribute(attr);
    List<String> options = withCurrent(values, current);
    List<String> labels = new ArrayList<>(options);
    if (labels.get(0).isEmpty())
      labels.set(0, text(R.string.layout_editor_default));
    choose(host, label, labels, options.indexOf(current), i -> setAttribute(e, attr, options.get(i)));
  }

  private static List<String> withCurrent(List<String> values, String current)
  {
    List<String> options = new ArrayList<>(values);
    if (!options.contains(current))
      options.add(current);
    return options;
  }

  private void attribute(Element e, String attr, int label)
  {
    field(host, label, e.getAttribute(attr), value -> setAttribute(e, attr, value));
  }

  private void setAttribute(Element e, String attr, String value)
  {
    if (value.isEmpty())
      e.removeAttribute(attr);
    else
      e.setAttribute(attr, value);
    if (draft.changed())
      activity.refreshPreview();
    else
    {
      activity.showSizeLimit();
      render(true);
    }
  }

  private EditText field(LinearLayout parent, int label, String value, LayoutEditorActivity.TextChanged change)
  {
    TextView description = label(parent, label);
    EditText input = new EditText(activity);
    input.setTag(label);
    input.setId(View.generateViewId());
    input.setSaveEnabled(false);
    description.setLabelFor(input.getId());
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    input.setMinLines(1);
    input.setMaxLines(3);
    input.setText(value);
    if (change != null) input.addTextChangedListener(LayoutEditorActivity.watch(change));
    parent.addView(input, new LinearLayout.LayoutParams(-1, -2));
    return input;
  }

  interface Pick { void select(int index); }

  private void choose(LinearLayout parent, int label, List<String> labels, int index, Pick selection)
  {
    TextView description = label(parent, label);
    if (labels.isEmpty())
      return;
    Spinner control = new Spinner(activity, Spinner.MODE_DROPDOWN);
    control.setId(View.generateViewId());
    control.setSaveEnabled(false);
    description.setLabelFor(control.getId());
    ArrayAdapter<String> adapter = new ArrayAdapter<String>(activity, android.R.layout.simple_spinner_item, labels) {
      @Override public View getView(int position, View convert, ViewGroup parent)
      {
        TextView view = (TextView)super.getView(position, convert, parent);
        view.setSingleLine(true);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return view;
      }
    };
    adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    control.setAdapter(adapter);
    control.setMinimumHeight(activity.dp(48));
    control.setSelection(index);
    control.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
      private int current = index;
      public void onNothingSelected(AdapterView<?> parent) {}
      public void onItemSelected(AdapterView<?> parent, View v, int i, long id)
      {
        if (i != current && control.isAttachedToWindow())
        {
          current = i;
          selection.select(i);
        }
      }
    });
    parent.addView(control, new LinearLayout.LayoutParams(-1, -2));
  }

  private TextView label(LinearLayout parent, int text)
  {
    TextView view = new TextView(activity);
    view.setText(text);
    view.setPadding(0, activity.dp(6), 0, 0);
    parent.addView(view);
    return view;
  }

  private LinearLayout actions()
  {
    LinearLayout line = new LinearLayout(activity);
    host.addView(line);
    return line;
  }

  private static Element add(Element parent, String tag)
  {
    Element child = parent.getOwnerDocument().createElement(tag);
    parent.appendChild(child);
    return child;
  }

  private static int clamp(int i, int size) { return Math.min(Math.max(0, i), size - 1); }
  private String text(int id) { return activity.getString(id); }
  private String numbered(int i, String label)
  {
    return activity.getString(R.string.layout_editor_item_number, i + 1,
        label.replace('\n', ' ').replace('\r', ' '));
  }
}
