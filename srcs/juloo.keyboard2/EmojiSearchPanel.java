package juloo.keyboard2;

import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Local input destination. Search keys never dispatch to the editor. */
final class EmojiSearchPanel implements Config.IKeyEventHandler
{
  interface SystemLayout { KeyboardData get(); }

  private final SystemLayout system;
  private final ViewGroup pane;
  private final TextView query;
  private final EmojiGridView grid;
  private final Keyboard2View keys;
  private final List<KeyboardData> layouts = new ArrayList<>();
  private EmojiSearch search;
  private int index;

  EmojiSearchPanel(ViewGroup pane, SystemLayout system)
  {
    this.system = system;
    this.pane = pane;
    query = pane.findViewById(R.id.emoji_query);
    query.getCompoundDrawablesRelative()[0].mutate().setTint(query.getCurrentTextColor());
    grid = pane.findViewById(R.id.emoji_grid);
    keys = new Keyboard2View(pane.getContext(), null);
    keys.localHandler = this;
    keys.setVisibility(View.GONE);
    pane.addView(keys, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    if (android.os.Build.VERSION.SDK_INT >= 30)
      pane.setOnApplyWindowInsetsListener((v, window) -> {
        android.graphics.Insets safe = window.getInsets(WindowInsets.Type.systemBars()
            | WindowInsets.Type.displayCutout());
        for (int i = 0; i < pane.getChildCount(); i++)
        {
          View child = pane.getChildAt(i);
          if (!(child instanceof Keyboard2View))
            child.setPadding(safe.left, child.getPaddingTop(), safe.right, child.getPaddingBottom());
        }
        return window;
      });
    query.setOnClickListener(v -> { if (keys.getVisibility() != View.VISIBLE) open(); });
    pane.findViewById(R.id.emoji_close).setOnClickListener(v -> close());
    pane.findViewById(R.id.emoji_change_layout).setOnClickListener(v -> switchLayout(1));
  }

  private void open()
  {
    if (search == null) search = new EmojiSearch(pane.getContext());
    Config config = Config.globalConfig();
    layouts.clear();
    index = 0;
    for (int i = 0; i < config.layouts.size(); i++)
    {
      KeyboardData layout = config.layouts.get(i);
      if (layout == KeyboardData.UNICODE_LAYOUT) continue;
      if (i == config.get_current_layout()) index = layouts.size();
      layouts.add(layout == null ? system.get() : layout);
    }
    if (layouts.isEmpty()) layouts.add(system.get());
    switchLayout(0);
    pane.findViewById(R.id.emoji_change_layout).setVisibility(layouts.size() > 1 ? View.VISIBLE : View.GONE);
    pane.findViewById(R.id.emoji_close).setVisibility(View.VISIBLE);
    pane.findViewById(R.id.emoji_categories).setVisibility(View.GONE);
    Keyboard2View footer = pane.findViewById(R.id.emoji_footer);
    footer.reset();
    footer.setVisibility(View.GONE);
    keys.setVisibility(View.VISIBLE);
    android.util.DisplayMetrics dm = pane.getResources().getDisplayMetrics();
    int height = Math.round((dm.heightPixels < 500 * dm.density ? 52 : 104) * dm.density);
    grid.getLayoutParams().height = height;
    View empty = pane.findViewById(R.id.emoji_empty);
    empty.getLayoutParams().height = height;
    grid.setEmojiGroup(grid.getDefaultEmojiGroup());
    grid.setEmptyView(empty);
  }

  boolean close()
  {
    if (keys.getVisibility() != View.VISIBLE) return false;
    keys.reset();
    keys.setVisibility(View.GONE);
    query.setText("");
    grid.setEmptyView(null);
    pane.findViewById(R.id.emoji_empty).setVisibility(View.GONE);
    grid.getLayoutParams().height = pane.getResources().getDimensionPixelSize(R.dimen.emoji_grid_height);
    grid.setEmojiGroup(grid.getDefaultEmojiGroup());
    grid.setVisibility(View.VISIBLE);
    pane.findViewById(R.id.emoji_change_layout).setVisibility(View.GONE);
    pane.findViewById(R.id.emoji_close).setVisibility(View.GONE);
    pane.findViewById(R.id.emoji_categories).setVisibility(View.VISIBLE);
    pane.findViewById(R.id.emoji_footer).setVisibility(View.VISIBLE);
    return true;
  }

  private void switchLayout(int delta)
  {
    index = (index + delta + layouts.size()) % layouts.size();
    Config config = Config.globalConfig();
    keys.setKeyboard(LayoutModifier.modify_layout(layouts.get(index), config.split_layout,
          config.show_numpad, layouts.size()), true);
  }

  public void key_up(KeyValue key, Pointers.Modifiers mods)
  {
    if (key == null || keys.getVisibility() != View.VISIBLE) return;
    String text = query.getText().toString();
    switch (key.getKind())
    {
      case Char: text += key.getChar(); break;
      case String: text += key.getString(); break;
      case Editing:
        switch (key.getEditing())
        {
          case SPACE_BAR: text += " "; break;
          case BACKSPACE:
            if (text.isEmpty()) return;
            text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
            break;
          default: return;
        }
        break;
      case Event:
        switch (key.getEvent())
        {
          case SWITCH_FORWARD: switchLayout(1); break;
          case SWITCH_BACKWARD: switchLayout(-1); break;
          case SWITCH_EMOJI: close(); break;
        }
        return;
      default: return;
    }
    if (text.length() > 96) return;
    query.setText(text);
    if (text.trim().isEmpty()) grid.setEmojiGroup(grid.getDefaultEmojiGroup());
    else grid.showEmojis(search.find(text));
  }

  public void key_down(KeyValue key, boolean swipe) {}
  public void mods_changed(Pointers.Modifiers mods) {}
  public void suggestion_entered(String text) {}
}
