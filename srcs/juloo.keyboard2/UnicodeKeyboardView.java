package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build.VERSION;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

public final class UnicodeKeyboardView extends LinearLayout
{
  public interface Listener
  {
    void insert(String text);
    void clearShift();
  }

  private static final int COLUMNS = 10;
  private static final float FOOTER_UNITS = 1f + .95f;
  private static final float BODY_UNITS = 2f + FOOTER_UNITS;
  private static final int FAVORITES = -1;
  private static final int PAGE_SIZE = 3 * COLUMNS - 4;
  private static final String[] C0_LABELS = {
    "NUL", "SOH", "STX", "ETX", "EOT", "ENQ", "ACK", "BEL",
    "BS", "HT", "LF", "VT", "FF", "CR", "SO", "SI",
    "DLE", "DC1", "DC2", "DC3", "DC4", "NAK", "SYN", "ETB",
    "CAN", "EM", "SUB", "ESC", "FS", "GS", "RS", "US"
  };

  private final UnicodeData data;
  private final SharedPreferences favoritePrefs;
  private final List<Integer> favorites = new ArrayList<>();
  private final TextView emptyFavorites;
  private final LinearLayout picker;
  private final Listener listener;
  private final int keyColor, actionColor, labelColor;
  private final LinearLayout header;
  private final FrameLayout footer;
  private final LinearLayout pageRow;
  private final FrameLayout body;
  private final LinearLayout normal;
  private final GridView blocks;
  private final Drawable searchIcon;
  private final Button blockTitle, previousBlock, nextBlock, previousPage, nextPage;
  private final Button[] keys = new Button[PAGE_SIZE];
  private final List<Button> buttons = new ArrayList<>();
  private int keyOpacity = 255, labelBrightness = 255;
  private int topMargin, bottomMargin, keyboardHeight;
  private float selectorHeight, horizontalMargin;
  private int blockIndex, page;
  private boolean shifted;
  private PopupWindow info;
  private UnicodeSearchView search;
  private Button highlightedKey;
  private final Runnable clearHighlight = this::clearHighlight;

  public UnicodeKeyboardView(Context context, View bottomRow, Listener listener)
  {
    super(context);
    this.listener = listener;
    data = UnicodeData.load(context);
    favoritePrefs = DirectBootAwarePreferences.get_protected_prefs(context, "unicode_favorites");
    for (String value : TextUtils.split(favoritePrefs.getString("codepoints", ""), ","))
      favorites.add(Integer.valueOf(value));
    setOrientation(VERTICAL);
    setLayoutDirection(LAYOUT_DIRECTION_LTR);

    TypedArray colors = context.obtainStyledAttributes(new int[] {
        R.attr.colorKeyboard, R.attr.colorKey, R.attr.colorKeyAction, R.attr.colorLabel,
        android.R.attr.colorBackground, android.R.attr.textColorPrimary });
    int background = colors.getColor(0, colors.getColor(4, Color.WHITE));
    keyColor = colors.getColor(1, background);
    actionColor = colors.getColor(2, keyColor);
    labelColor = colors.getColor(3, colors.getColor(5, Color.BLACK));
    colors.recycle();
    setBackgroundColor(background);

    selectorHeight = dp(48) * .70f;
    keyboardHeight = Math.round(dp(48) * BODY_UNITS);
    header = new LinearLayout(context);
    addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, 0));
    previousBlock = button("\u25C0", R.string.unicode_previous_block, 16, actionColor,
        () -> selectBlock(blockIndex - 1));
    blockTitle = button("", 0, 16, actionColor, () -> showBlocks(!blocksVisible()));
    Button searchButton = button("", R.string.unicode_search, 16, actionColor, this::openSearch);
    FrameLayout searchCell = new FrameLayout(context);
    searchCell.addView(searchButton, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    searchIcon = context.getDrawable(R.drawable.ic_unicode_search).mutate();
    searchIcon.setTint(keyLabelColor());
    searchCell.setForeground(searchIcon);
    searchCell.setForegroundGravity(Gravity.CENTER);
    nextBlock = button("\u25B6", R.string.unicode_next_block, 16, actionColor,
        () -> selectBlock(blockIndex + 1));
    addCell(header, previousBlock, dp(48), 0);
    addCell(header, blockTitle, 0, 1);
    addCell(header, searchCell, dp(48), 0);
    addCell(header, nextBlock, dp(48), 0);

    body = new FrameLayout(context);
    addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, 0));
    normal = new LinearLayout(context);
    normal.setOrientation(VERTICAL);
    body.addView(normal, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    emptyFavorites = new TextView(context);
    emptyFavorites.setText(R.string.unicode_favorites_empty);
    emptyFavorites.setGravity(Gravity.CENTER);
    emptyFavorites.setPadding(dp(12), 0, dp(12), 0);
    normal.addView(emptyFavorites, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 2));

    footer = new FrameLayout(context);
    footer.addView(bottomRow, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    pageRow = new LinearLayout(context);
    footer.addView(pageRow, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0));
    previousPage = button("\u00AB", R.string.unicode_previous_page, 20, actionColor,
        () -> movePage(-1));
    nextPage = button("\u00BB", R.string.unicode_next_page, 20, actionColor,
        () -> movePage(1));
    for (int r = 0, slot = 0; r < 3; r++)
    {
      boolean lastRow = r == 2;
      LinearLayout row = lastRow ? pageRow : new LinearLayout(context);
      if (lastRow)
        addCell(row, previousPage, 0, 1);
      else
        normal.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
      for (int c = 0; c < (lastRow ? COLUMNS - 4 : COLUMNS); c++, slot++)
      {
        final int index = slot;
        Button key = button("", 0, 20, keyColor, () -> insert(index));
        key.setOnLongClickListener(anchor -> {
          // In Favorites the popup and its star refer to the saved entry, not its shifted output.
          showInfo(anchor, blockIndex == FAVORITES ? favorite(index) : codePoint(index));
          return true;
        });
        keys[slot] = key;
        addCell(row, key, 0, 1);
      }
      if (lastRow)
        addCell(row, nextPage, 0, 1);
    }

    normal.addView(footer, new LayoutParams(LayoutParams.MATCH_PARENT, 0));

    picker = new LinearLayout(context);
    picker.setOrientation(VERTICAL);
    Button favoritesButton = button(str(R.string.unicode_favorites), 0, 14, keyColor, () -> {
      showBlocks(false);
      selectBlock(FAVORITES);
    });
    picker.addView(favoritesButton, new LayoutParams(LayoutParams.MATCH_PARENT, dp(36)));
    blocks = new GridView(context);
    blocks.setLayoutDirection(LAYOUT_DIRECTION_LTR);
    blocks.setNumColumns(2);
    blocks.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
    blocks.setVerticalScrollBarEnabled(false);
    blocks.setHorizontalSpacing(dp(2));
    blocks.setVerticalSpacing(dp(2));
    blocks.setDrawSelectorOnTop(true);
    blocks.setContentDescription(context.getString(R.string.unicode_blocks));
    blocks.setAdapter(new BlockAdapter());
    blocks.setOnItemClickListener((parent, view, position, id) -> {
      showBlocks(false);
      selectBlock(position);
    });
    picker.addView(blocks, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
    picker.setVisibility(GONE);
    body.addView(picker, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

    render();
  }

  void refreshAppearance(Config config, float keysHeight)
  {
    float rowHeight = Theme.Computed.row_height(config, keysHeight);
    // Replace the resolved number row, or fit a compact selector inside the keys.
    selectorHeight = rowHeight * (keysHeight > BODY_UNITS ? keysHeight - BODY_UNITS : .70f);
    horizontalMargin = config.horizontal_margin;
    topMargin = (int)config.marginTop;
    bottomMargin = (int)config.margin_bottom;
    keyboardHeight = (int)(rowHeight * keysHeight + config.marginTop + config.margin_bottom);
    getBackground().setAlpha(config.keyboardOpacity);
    if (keyOpacity != config.keyOpacity || labelBrightness != config.labelBrightness)
    {
      keyOpacity = config.keyOpacity;
      labelBrightness = config.labelBrightness;
      for (Button button : buttons)
      {
        ((RippleDrawable)button.getBackground()).getDrawable(0).setAlpha(keyOpacity);
        button.setTextColor(keyLabelColor());
      }
      searchIcon.setTint(keyLabelColor());
      emptyFavorites.setTextColor(keyLabelColor());
      ((BlockAdapter)blocks.getAdapter()).notifyDataSetChanged();
      updateTitleDescription();
    }
    requestLayout();
  }

  private int keyLabelColor() { return (labelColor & 0x00FFFFFF) | (labelBrightness << 24); }

  @Override protected void onMeasure(int widthSpec, int heightSpec)
  {
    int height = Math.max(0, keyboardHeight);
    if (searchVisible())
    {
      int screenCap = getResources().getDisplayMetrics().heightPixels * 3 / 4;
      height = Math.max(height, Math.min(screenCap, Math.max(dp(400), height + dp(100))));
    }
    if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED)
      height = Math.min(height, Math.max(0, MeasureSpec.getSize(heightSpec)
          - getPaddingTop() - getPaddingBottom()));
    if (searchVisible())
    {
      search.getLayoutParams().height = height;
      super.onMeasure(widthSpec, heightSpec);
      return;
    }
    float scale = keyboardHeight > 0 ? (float)height / keyboardHeight : 0;
    LayoutParams headerParams = (LayoutParams)header.getLayoutParams();
    LayoutParams bodyParams = (LayoutParams)body.getLayoutParams();
    headerParams.topMargin = (int)(topMargin * scale);
    bodyParams.bottomMargin = (int)(bottomMargin * scale);
    int usable = Math.max(0, height - headerParams.topMargin - bodyParams.bottomMargin);
    headerParams.height = Math.min(Math.round(Math.max(0, selectorHeight) * scale), usable);
    bodyParams.height = usable - headerParams.height;
    // US action keys occupy 1.5 units on each side, above the 0.95-unit bottom row.
    int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
    int edge = Math.round(horizontalMargin + (width - 2 * horizontalMargin) * .15f);
    float unit = bodyParams.height / BODY_UNITS;
    int footerHeight = Math.round(unit * FOOTER_UNITS);
    footer.getLayoutParams().height = footerHeight;
    FrameLayout.LayoutParams pageParams = (FrameLayout.LayoutParams)pageRow.getLayoutParams();
    pageParams.height = Math.round(footerHeight / FOOTER_UNITS);
    pageParams.leftMargin = pageParams.rightMargin = edge;
    super.onMeasure(widthSpec, heightSpec);
  }

  @Override protected void onDetachedFromWindow()
  {
    closeOverlays();
    super.onDetachedFromWindow();
  }

  @Override public WindowInsets onApplyWindowInsets(WindowInsets wi)
  {
    if (VERSION.SDK_INT < 35)
      return wi;
    Insets insets = wi.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
    setPadding(insets.left, 0, insets.right, insets.bottom);
    return WindowInsets.CONSUMED;
  }

  void closeOverlays()
  {
    closeSearch();
    showBlocks(false);
    clearHighlight();
  }

  private boolean searchVisible() { return search != null && search.getVisibility() == VISIBLE; }

  private void openSearch()
  {
    showBlocks(false);
    clearHighlight();
    if (search == null)
    {
      search = new UnicodeSearchView(getContext(), data, this::closeSearch, this::jumpTo);
      addView(search, new LayoutParams(LayoutParams.MATCH_PARENT, 0));
    }
    header.setVisibility(GONE);
    body.setVisibility(GONE);
    search.setVisibility(VISIBLE);
    search.open();
  }

  boolean closeSearch()
  {
    if (!searchVisible())
      return false;
    search.setVisibility(GONE);
    search.close();
    header.setVisibility(VISIBLE);
    body.setVisibility(VISIBLE);
    return true;
  }

  private void jumpTo(int cp)
  {
    int block = data.blockIndex(cp);
    if (block < 0 || !closeSearch())
      return;
    blockIndex = block;
    int offset = cp - data.blocks.get(block).start;
    page = offset / PAGE_SIZE;
    // Reveal the exact code point, even when Shift previously mapped its slot.
    listener.clearShift();
    render();
    highlightedKey = keys[offset % PAGE_SIZE];
    highlightedKey.setActivated(true);
    keySurface(highlightedKey).setStroke(dp(3), labelColor);
    postDelayed(clearHighlight, 1800);
  }

  private void clearHighlight()
  {
    if (highlightedKey != null)
    {
      removeCallbacks(clearHighlight);
      highlightedKey.setActivated(false);
      keySurface(highlightedKey).setStroke(0, Color.TRANSPARENT);
      highlightedKey = null;
    }
  }

  private static GradientDrawable keySurface(Button button)
  {
    return (GradientDrawable)((RippleDrawable)button.getBackground()).getDrawable(0);
  }

  private void selectBlock(int index)
  {
    if (index < FAVORITES || index >= data.blocks.size())
      return;
    blockIndex = index;
    page = 0;
    if (blocksVisible())
      blocks.setSelection(index);
    render();
  }

  private void movePage(int delta)
  {
    int target = page + delta;
    if (target >= 0 && target <= lastPage())
    {
      page = target;
      render();
    }
  }

  private int lastPage()
  {
    if (blockIndex == FAVORITES)
      return Math.max(0, favorites.size() - 1) / PAGE_SIZE;
    if (data.blocks.isEmpty())
      return 0;
    UnicodeData.Block current = data.blocks.get(blockIndex);
    return (current.end - current.start) / PAGE_SIZE;
  }

  private int favorite(int slot)
  {
    int offset = page * PAGE_SIZE + slot;
    return offset < favorites.size() ? favorites.get(offset) : -1;
  }

  private int codePoint(int slot)
  {
    if (blockIndex == FAVORITES)
      return displayCodePoint(favorite(slot));
    if (data.blocks.isEmpty())
      return -1;
    UnicodeData.Block current = data.blocks.get(blockIndex);
    int cp = current.start + page * PAGE_SIZE + slot;
    if (cp > current.end)
      return -1;
    return displayCodePoint(cp);
  }

  private int displayCodePoint(int cp) { return shifted ? data.uppercase(cp) : cp; }

  void setShift(boolean state)
  {
    if (shifted == state)
      return;
    shifted = state;
    render();
  }

  private void insert(int index)
  {
    String text = UnicodeData.text(codePoint(index));
    if (text == null)
      return;
    listener.insert(text);
  }

  private void render()
  {
    clearHighlight();
    boolean available = !data.blocks.isEmpty();
    boolean saved = blockIndex == FAVORITES;
    boolean empty = saved && favorites.isEmpty();
    emptyFavorites.setTextColor(keyLabelColor());
    emptyFavorites.setVisibility(empty ? VISIBLE : GONE);
    for (int row = 0; row < 2; row++)
      ((View)keys[row * COLUMNS].getParent()).setVisibility(empty ? GONE : VISIBLE);
    blockTitle.setText(saved ? str(R.string.unicode_favorites) :
        available ? data.blocks.get(blockIndex).name : str(R.string.unicode_unavailable));
    setAvailable(blockTitle, available);
    setAvailable(previousBlock, blockIndex > 0);
    setAvailable(nextBlock, blockIndex + 1 < data.blocks.size());
    setAvailable(previousPage, page > 0);
    setAvailable(nextPage, page < lastPage());
    updateTitleDescription();

    for (int slot = 0; slot < keys.length; slot++)
    {
      int cp = codePoint(slot);
      Button key = keys[slot];
      key.setVisibility(cp < 0 ? INVISIBLE : VISIBLE);
      if (cp < 0)
        continue;
      boolean control = cp < C0_LABELS.length || cp == 0x7F;
      String label = control ? (cp == 0x7F ? "DEL" : C0_LABELS[cp]) : data.label(cp);
      key.setText(label);
      key.setTextSize(control ? 12 : label.startsWith("U+") ? 9 : 20);
      key.setContentDescription(getContext().getString(R.string.unicode_key_description,
          UnicodeData.notation(cp), data.name(cp)));
    }
  }

  private boolean blocksVisible() { return picker.getVisibility() == VISIBLE; }

  private void showBlocks(boolean show)
  {
    dismissInfo();
    picker.setVisibility(show ? VISIBLE : GONE);
    normal.setVisibility(show ? GONE : VISIBLE);
    if (show)
      blocks.setSelection(Math.max(0, blockIndex));
    updateTitleDescription();
  }

  private void updateTitleDescription()
  {
    boolean showing = blocksVisible();
    Drawable arrow = getContext().getDrawable(showing ? android.R.drawable.arrow_up_float
        : android.R.drawable.arrow_down_float).mutate();
    arrow.setTint(keyLabelColor());
    blockTitle.setCompoundDrawablesWithIntrinsicBounds(null, null, arrow, null);
    blockTitle.setContentDescription(getContext().getString(
        showing ? R.string.unicode_close_blocks : R.string.unicode_open_blocks,
        blockTitle.getText()));
  }

  private void showInfo(View anchor, int cp)
  {
    if (cp < 0 || !anchor.isAttachedToWindow())
      return;
    dismissInfo();
    TextView content = new TextView(getContext());
    content.setTextSize(16);
    content.setTextColor(labelColor);
    content.setPadding(dp(12), dp(10), dp(12), dp(10));
    content.setText(getContext().getString(R.string.unicode_character_details,
        UnicodeData.notation(cp), data.name(cp), data.category(cp)));

    LinearLayout details = new LinearLayout(getContext());
    details.setLayoutDirection(LAYOUT_DIRECTION_LTR);
    details.setBaselineAligned(false);
    details.addView(content, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
    Button star = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
    star.setPadding(0, 0, 0, 0);
    star.setTextSize(28);
    star.setShadowLayer(dp(2), 0, 0, Color.BLACK);
    updateStar(star, favorites.contains(cp));
    star.setOnClickListener(v -> {
      boolean added = !favorites.remove(Integer.valueOf(cp));
      if (added)
        favorites.add(cp);
      favoritePrefs.edit().putString("codepoints", TextUtils.join(",", favorites)).apply();
      updateStar(star, added);
      if (blockIndex == FAVORITES)
      {
        dismissInfo();
        page = Math.min(page, lastPage());
        render();
      }
    });
    details.addView(star, new LayoutParams(dp(48), dp(48)));
    int width = Math.min(dp(320), getWidth());
    info = new PopupWindow(details, width, LayoutParams.WRAP_CONTENT, false);
    info.setBackgroundDrawable(surface(actionColor));
    info.setElevation(dp(6));
    info.setOutsideTouchable(true);
    info.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
    info.showAsDropDown(anchor, (anchor.getWidth() - width) / 2, 0, Gravity.LEFT);
  }

  private void updateStar(Button star, boolean saved)
  {
    star.setText(saved ? "\u2605" : "\u2606");
    star.setTextColor(saved ? 0xFFFFD700 : Color.WHITE);
    star.setContentDescription(str(saved ? R.string.unicode_remove_favorite : R.string.unicode_add_favorite));
  }

  private void dismissInfo()
  {
    if (info != null)
    {
      info.dismiss();
      info = null;
    }
  }

  private Button button(String text, int description, int size, int color, Runnable action)
  {
    Button button = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
    button.setAllCaps(false);
    button.setSingleLine(true);
    button.setEllipsize(TextUtils.TruncateAt.END);
    button.setMinWidth(0);
    button.setMinHeight(0);
    button.setMinimumWidth(0);
    button.setMinimumHeight(0);
    button.setPadding(0, 0, 0, 0);
    button.setGravity(Gravity.CENTER);
    button.setLetterSpacing(0);
    button.setTextColor(keyLabelColor());
    button.setTextSize(size);
    button.setText(text);
    button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), surface(color), null));
    buttons.add(button);
    if (description != 0)
      button.setContentDescription(str(description));
    button.setOnClickListener(v -> {
      if (v.isEnabled())
      {
        dismissInfo();
        action.run();
      }
    });
    return button;
  }

  private GradientDrawable surface(int color)
  {
    GradientDrawable background = new GradientDrawable();
    background.setColor(color);
    background.setCornerRadius(dp(5));
    return background;
  }

  private void addCell(LinearLayout row, View view, int width, float weight)
  {
    row.addView(view, cellParams(width, weight));
  }

  private LayoutParams cellParams(int width, float weight)
  {
    LayoutParams params = new LayoutParams(width, LayoutParams.MATCH_PARENT, weight);
    int gap = dp(1);
    params.setMargins(gap, gap, gap, gap);
    return params;
  }

  private static void setAvailable(Button button, boolean enabled)
  {
    button.setEnabled(enabled);
    button.setAlpha(enabled ? 1f : .45f);
  }

  private int dp(int value)
  {
    return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
        getResources().getDisplayMetrics()));
  }

  private String str(int resource) { return getContext().getString(resource); }

  private class BlockAdapter extends BaseAdapter
  {
    @Override public int getCount() { return data.blocks.size(); }
    @Override public UnicodeData.Block getItem(int position) { return data.blocks.get(position); }
    @Override public long getItemId(int position) { return getItem(position).start; }

    @Override public View getView(int position, View recycled, ViewGroup parent)
    {
      BlockCell cell = recycled == null ? new BlockCell() : (BlockCell)recycled;
      UnicodeData.Block block = getItem(position);
      cell.title.setText(block.name);
      String preview = data.preview(block);
      cell.preview.setText(preview);
      cell.preview.setVisibility(preview.isEmpty() ? GONE : VISIBLE);
      cell.getBackground().setAlpha(keyOpacity);
      cell.title.setTextColor(keyLabelColor());
      cell.preview.setTextColor(keyLabelColor());
      cell.setContentDescription(block.name);
      return cell;
    }
  }

  private class BlockCell extends LinearLayout
  {
    final TextView title, preview;

    BlockCell()
    {
      super(UnicodeKeyboardView.this.getContext());
      setOrientation(HORIZONTAL);
      setGravity(Gravity.TOP);
      setPadding(dp(6), dp(4), dp(6), dp(4));
      setBackground(surface(keyColor));
      setMinimumHeight(dp(36));
      setLayoutParams(new AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
      title = label();
      preview = label();
      addView(title, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
      LayoutParams previewParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
      previewParams.leftMargin = dp(4);
      addView(preview, previewParams);
    }

    private TextView label()
    {
      TextView text = new TextView(getContext());
      text.setTextSize(14);
      text.setSingleLine(true);
      text.setEllipsize(TextUtils.TruncateAt.END);
      text.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
      return text;
    }
  }
}
