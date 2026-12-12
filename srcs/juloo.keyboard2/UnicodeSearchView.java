package juloo.keyboard2;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class UnicodeSearchView extends LinearLayout
{
  interface Jump { void to(int cp); }

  private static final int PAGE_SIZE = 8;
  private static final int MAX_QUERY = 96;
  private static final long DEBOUNCE_MS = 120;
  private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 0,
      TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(1), r -> {
        Thread thread = new Thread(r, "unicode-search");
        thread.setDaemon(true);
        return thread;
      }, new ThreadPoolExecutor.DiscardOldestPolicy());

  private final UnicodeData data;
  private final Runnable closeAction;
  private final Jump jump;
  private final Handler main = new Handler(Looper.getMainLooper());
  private final EditText query;
  private final LinearLayout body, keypad, resultColumn, results;
  private final ScrollView scroll;
  private final TextView status;
  private final Button previous, next;
  private final Runnable debounce = this::startSearch;
  private volatile int generation;
  private int page, keyboardHeight;
  private int[] matches = new int[0];
  private Future<?> task;
  private boolean open;
  private final int keyboardColor, keyColor, actionColor, labelColor;

  UnicodeSearchView(Context context, UnicodeData data, Runnable close, Jump jump)
  {
    super(context);
    this.data = data;
    closeAction = close;
    this.jump = jump;
    int[] attrs = {R.attr.colorKeyboard, R.attr.colorKey, R.attr.colorKeyAction, R.attr.colorLabel};
    android.content.res.TypedArray colors = context.obtainStyledAttributes(attrs);
    keyboardColor = colors.getColor(0, Color.BLACK);
    keyColor = colors.getColor(1, keyboardColor);
    actionColor = colors.getColor(2, keyColor);
    labelColor = colors.getColor(3, Color.WHITE);
    colors.recycle();
    setOrientation(VERTICAL);
    setBackgroundColor(keyboardColor);

    LinearLayout heading = new LinearLayout(context);
    heading.setGravity(Gravity.CENTER_VERTICAL);
    addView(heading, new LayoutParams(LayoutParams.MATCH_PARENT, dp(42)));
    query = new EditText(context);
    query.setId(R.id.unicode_search_query);
    query.setSingleLine(true);
    query.setHint(R.string.unicode_search_hint);
    query.setTextColor(labelColor);
    query.setHintTextColor((labelColor & 0x00FFFFFF) | 0xB3000000);
    query.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    query.setFilters(new InputFilter[] { new InputFilter.LengthFilter(MAX_QUERY) });
    query.setShowSoftInputOnFocus(false);
    heading.addView(query, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
    addControl(heading, "×", R.string.unicode_search_close, closeAction::run, 0);

    body = new LinearLayout(context);
    body.setOrientation(HORIZONTAL);
    addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
    resultColumn = new LinearLayout(context);
    resultColumn.setOrientation(VERTICAL);
    body.addView(resultColumn, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
    LinearLayout pager = new LinearLayout(context);
    pager.setGravity(Gravity.CENTER_VERTICAL);
    resultColumn.addView(pager, new LayoutParams(LayoutParams.MATCH_PARENT, dp(38)));
    previous = addControl(pager, "‹", R.string.unicode_search_previous, () -> showPage(page - 1), 0);
    status = new TextView(context);
    status.setGravity(Gravity.CENTER);
    status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    status.setTextColor(labelColor);
    pager.addView(status, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
    next = addControl(pager, "›", R.string.unicode_search_next, () -> showPage(page + 1), 0);
    scroll = new ScrollView(context);
    scroll.setFillViewport(true);
    resultColumn.addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
    results = new LinearLayout(context);
    results.setOrientation(VERTICAL);
    scroll.addView(results, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

    keypad = new LinearLayout(context);
    keypad.setOrientation(VERTICAL);
    keypad.setLayoutDirection(LAYOUT_DIRECTION_LTR);
    body.addView(keypad, new LayoutParams(LayoutParams.MATCH_PARENT, dp(140)));
    String[] rows = {"1234567890", "qwertyuiop", "asdfghjkl+", "zxcvbnm"};
    for (String rowText : rows)
    {
      LinearLayout row = new LinearLayout(context);
      keypad.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
      for (int i = 0; i < rowText.length(); i++)
        row.addView(key(rowText.substring(i, i + 1)), new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
      if (rowText.equals("zxcvbnm"))
      {
        row.addView(key("U+"), new LayoutParams(0, LayoutParams.MATCH_PARENT, 1.4f));
        row.addView(key(" "), new LayoutParams(0, LayoutParams.MATCH_PARENT, 1.4f));
        Button backspace = addControl(row, "⌫", R.string.unicode_search_backspace, this::deletePreviousCodePoint, 1.4f);
        styleKey(backspace, actionColor);
      }
    }
    query.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) { queryChanged(); }
      @Override public void afterTextChanged(Editable e) { }
    });
    showMessage(R.string.unicode_search_initial);
  }

  void open()
  {
    cancelSearch();
    open = true;
    query.setText("");
    query.requestFocus();
  }

  void close()
  {
    open = false;
    cancelSearch();
    matches = new int[0];
    page = 0;
    query.setText("");
    query.clearFocus();
    showMessage(R.string.unicode_search_initial);
  }

  @Override protected void onDetachedFromWindow()
  {
    open = false;
    cancelSearch();
    matches = new int[0];
    super.onDetachedFromWindow();
  }

  @Override protected void onMeasure(int widthSpec, int heightSpec)
  {
    int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
        ? dp(420) : MeasureSpec.getSize(heightSpec);
    int width = MeasureSpec.getSize(widthSpec);
    boolean sideBySide = width >= dp(520) && (height < dp(320) || width > height * 2);
    LayoutParams resultsParams = (LayoutParams)resultColumn.getLayoutParams();
    LayoutParams keypadParams = (LayoutParams)keypad.getLayoutParams();
    if (sideBySide)
    {
      body.setOrientation(HORIZONTAL);
      resultsParams.width = 0;
      resultsParams.height = LayoutParams.MATCH_PARENT;
      keypadParams.width = Math.min(dp(420), width * 3 / 5);
      keypadParams.height = LayoutParams.MATCH_PARENT;
    }
    else
    {
      body.setOrientation(VERTICAL);
      resultsParams.width = LayoutParams.MATCH_PARENT;
      resultsParams.height = 0;
      keypadParams.width = LayoutParams.MATCH_PARENT;
      // Reserve heading, pager, and at least one result where possible.
      keypadParams.height = Math.min(dp(176), Math.max(height / 2, height - dp(152)));
    }
    super.onMeasure(widthSpec, heightSpec);
  }

  private void queryChanged()
  {
    cancelSearch();
    page = 0;
    scroll.scrollTo(0, 0);
    String text = query.getText().toString();
    if (!open || text.trim().isEmpty())
    {
      matches = new int[0];
      showMessage(R.string.unicode_search_initial);
      return;
    }
    matches = new int[0];
    showMessage(R.string.unicode_search_loading);
    main.postDelayed(debounce, DEBOUNCE_MS);
  }

  private void startSearch()
  {
    if (!open) return;
    int token = generation;
    String text = query.getText().toString();
    task = WORKER.submit(() -> {
      int[] found = UnicodeSearch.find(data, text, () -> token != generation);
      main.post(() -> {
        if (token != generation || !open) return;
        task = null;
        matches = found;
        showPage(0);
      });
    });
  }

  private void showPage(int target)
  {
    int pages = Math.max(1, (matches.length + PAGE_SIZE - 1) / PAGE_SIZE);
    if (target < 0 || target >= pages) return;
    page = target;
    scroll.scrollTo(0, 0);
    results.removeAllViews();
    if (matches.length == 0) { showMessage(R.string.unicode_search_empty); return; }
    int start = page * PAGE_SIZE, end = Math.min(start + PAGE_SIZE, matches.length);
    status.setText(getContext().getString(R.string.unicode_search_page, start + 1, end, matches.length));
    setAvailable(previous, page > 0);
    setAvailable(next, end < matches.length);
    for (int i = start; i < end; i++)
    {
      final int cp = matches[i], resultToken = generation;
      TextView glyph = label(data.label(cp), 26);
      glyph.setGravity(Gravity.CENTER);
      TextView details = label(getContext().getString(R.string.unicode_search_result,
          UnicodeData.notation(cp), data.name(cp), data.category(cp)), 14);
      details.setSingleLine(false);
      LinearLayout row = new LinearLayout(getContext());
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), surface(keyColor), null));
      row.addView(glyph, new LayoutParams(dp(54), LayoutParams.WRAP_CONTENT));
      row.addView(details, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
      row.setMinimumHeight(dp(48));
      row.setPadding(dp(4), dp(3), dp(4), dp(3));
      row.setContentDescription(details.getText());
      glyph.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
      details.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
      row.setOnClickListener(v -> {
        if (open && generation == resultToken) { cancelSearch(); jump.to(cp); }
      });
      results.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }
  }

  private void showMessage(int id)
  {
    results.removeAllViews();
    TextView message = label(getContext().getString(id), 14);
    message.setGravity(Gravity.CENTER);
    results.addView(message, new LayoutParams(LayoutParams.MATCH_PARENT, dp(44)));
    status.setText("");
    setAvailable(previous, false);
    setAvailable(next, false);
  }

  private static void setAvailable(Button button, boolean enabled)
  {
    button.setEnabled(enabled);
    button.setAlpha(enabled ? 1f : .45f);
  }

  private void cancelSearch()
  {
    generation++;
    main.removeCallbacks(debounce);
    if (task != null) { task.cancel(true); WORKER.remove((Runnable)task); task = null; }
  }

  private void deletePreviousCodePoint()
  {
    int start = query.getSelectionStart(), end = query.getSelectionEnd();
    if (start < 0 || end < 0) return;
    if (start != end) query.getText().delete(Math.min(start, end), Math.max(start, end));
    else if (start > 0)
    {
      int previous = Character.offsetByCodePoints(query.getText(), start, -1);
      query.getText().delete(previous, start);
    }
  }

  private Button key(String text)
  {
    Button button = addControl(null, text.equals(" ") ? "␠" : text,
        text.equals(" ") ? R.string.unicode_search_space : 0,
        () -> insert(text), 1);
    styleKey(button, keyColor);
    return button;
  }

  private void insert(String text)
  {
    int start = query.getSelectionStart(), end = query.getSelectionEnd();
    if (start < 0 || end < 0) { start = end = query.length(); }
    Editable editable = query.getText();
    if (editable.length() - Math.abs(end - start) + text.length() > MAX_QUERY) return;
    editable.replace(Math.min(start, end), Math.max(start, end), text);
  }

  private Button addControl(ViewGroup parent, String label, int description, Runnable action, float weight)
  {
    Button button = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
    button.setAllCaps(false);
    button.setMinWidth(0); button.setMinimumWidth(0); button.setMinHeight(0); button.setMinimumHeight(0);
    button.setPadding(0, 0, 0, 0);
    button.setText(label);
    button.setTextColor(labelColor);
    if (description != 0) button.setContentDescription(getContext().getString(description));
    button.setOnClickListener(v -> action.run());
    if (parent != null)
      parent.addView(button, new LayoutParams(weight == 0 ? dp(46) : 0, LayoutParams.MATCH_PARENT, weight));
    return button;
  }

  private void styleKey(Button button, int color)
  {
    button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), surface(color), null));
    button.setTextColor(labelColor);
  }

  private TextView label(CharSequence text, int size)
  {
    TextView view = new TextView(getContext());
    view.setText(text); view.setTextSize(size); view.setTextColor(labelColor);
    view.setGravity(Gravity.CENTER_VERTICAL); view.setPadding(dp(6), dp(3), dp(6), dp(3));
    return view;
  }

  private GradientDrawable surface(int color)
  {
    GradientDrawable drawable = new GradientDrawable();
    drawable.setColor(color); drawable.setCornerRadius(dp(4));
    return drawable;
  }

  private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
