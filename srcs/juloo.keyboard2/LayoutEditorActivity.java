package juloo.keyboard2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.XmlResourceParser;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Xml;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import java.io.InputStream;
import juloo.keyboard2.prefs.LayoutsPreference;

public final class LayoutEditorActivity extends Activity implements LayoutEditorPreview.Listener
{
  public static final int REQUEST = 41;
  private static final String SLOT = "slot", XML = "xml", ASSET = "asset", REMOVE = "remove";
  private static final int VISUAL = 0, SOURCE = 1, TRY = 2;

  private LayoutEditorDraft draft;
  private String original;
  private int tab;
  private LinearLayout root, pane;
  private TextView status, tryResult;
  private Button save, visualTab, sourceTab, tryTab;
  private LayoutEditorPreview preview;
  private LayoutEditorForms forms;
  private boolean discardOpen;

  /** A negative slot means append on save, including for either kind of clone. */
  static void open(Activity host, int slot, String xml, String builtIn, boolean remove)
  {
    host.startActivityForResult(new Intent(host, LayoutEditorActivity.class)
        .putExtra(SLOT, slot).putExtra(XML, xml).putExtra(ASSET, builtIn).putExtra(REMOVE, remove), REQUEST);
  }

  public static int resultSlot(Intent result) { return result.getIntExtra(SLOT, -1); }
  public static String resultXml(Intent result) { return result.getStringExtra(XML); }
  public static boolean resultRemoves(Intent result) { return result.getBooleanExtra(REMOVE, false); }

  @Override protected void onCreate(Bundle state)
  {
    super.onCreate(state);
    setTitle(R.string.layout_editor_title);
    original = getIntent().getStringExtra(XML);
    if (original == null)
    {
      String name = getIntent().getStringExtra(ASSET);
      try (InputStream file = getAssets().open("layout_sources/" + name + ".xml");
          XmlResourceParser compiled = getResources().getXml(LayoutsPreference.layout_id_of_name(getResources(), name)))
      {
        original = LayoutEditorDraft.cloneBuiltIn(Utils.read_all_utf8(file), compiled);
      }
      catch (Exception e)
      {
        Logs.exn("Opening layout source", e);
        new AlertDialog.Builder(this).setMessage(R.string.layout_editor_open_failed)
            .setPositiveButton(android.R.string.ok, (d, which) -> finish())
            .setOnCancelListener(d -> finish()).show();
        return;
      }
    }
    if (original.length() > LayoutEditorDraft.MAX_LENGTH)
    {
      new AlertDialog.Builder(this).setMessage(getString(R.string.layout_editor_too_large,
            LayoutEditorDraft.MAX_LENGTH))
          .setPositiveButton(android.R.string.ok, (d, which) -> finish())
          .setOnCancelListener(d -> finish()).show();
      return;
    }
    draft = (LayoutEditorDraft)getLastNonConfigurationInstance();
    if (draft == null)
      draft = new LayoutEditorDraft(Xml::newPullParser,
          state == null ? original : state.getString("draft", original),
          state == null ? null : state.getString("valid"));
    tab = state == null ? (draft.root() == null ? SOURCE : VISUAL) : state.getInt("tab");
    forms = new LayoutEditorForms(this, draft, state);

    root = column();
    root.setFocusableInTouchMode(true);
    WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    ViewCompat.setOnApplyWindowInsetsListener(root, (v, window) -> {
      Insets i = window.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
          | WindowInsetsCompat.Type.ime());
      v.setPadding(i.left + dp(8), i.top, i.right + dp(8), i.bottom);
      // The settings theme would otherwise apply the same insets to child views.
      return WindowInsetsCompat.CONSUMED;
    });
    setContentView(root);
    LinearLayout actions = new LinearLayout(this);
    root.addView(actions);
    action(actions, android.R.string.cancel, this::onBackPressed);
    if (getIntent().getBooleanExtra(REMOVE, false))
      action(actions, R.string.layout_editor_remove, () -> confirmRemove(this, () -> finishWith(true)));
    save = action(actions, R.string.layout_editor_save, () -> finishWith(false));

    LinearLayout tabs = new LinearLayout(this);
    root.addView(tabs);
    visualTab = action(tabs, R.string.layout_editor_visual, () -> switchTab(VISUAL));
    sourceTab = action(tabs, R.string.layout_editor_xml, () -> switchTab(SOURCE));
    tryTab = action(tabs, R.string.layout_editor_try, () -> switchTab(TRY));

    boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    body.setBaselineAligned(false);
    root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout display = column();
    body.addView(display, landscape ? new LinearLayout.LayoutParams(0, -1, 1)
        : new LinearLayout.LayoutParams(-1, 0, 1));
    status = new TextView(this);
    status.setMaxLines(4);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    status.setOnClickListener(v -> {
      if (draft.error != null)
        new AlertDialog.Builder(this).setMessage(draft.error).setPositiveButton(android.R.string.ok, null).show();
    });
    display.addView(status);
    preview = new LayoutEditorPreview(this, this);
    display.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));
    pane = column();
    body.addView(pane, landscape ? new LinearLayout.LayoutParams(0, -1, 1)
        : new LinearLayout.LayoutParams(-1, 0, 2));
    renderTab();
    root.requestFocus();
    if (state != null && state.getBoolean("discard"))
      onBackPressed();
  }

  private void switchTab(int next)
  {
    if (tab == next)
      return;
    ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE))
        .hideSoftInputFromWindow(root.getWindowToken(), 0);
    root.requestFocus();
    tab = next;
    renderTab();
  }

  private void renderTab()
  {
    visualTab.setEnabled(tab != VISUAL);
    sourceTab.setEnabled(tab != SOURCE);
    tryTab.setEnabled(tab != TRY);
    pane.removeAllViews();
    tryResult = null;
    switch (tab)
    {
      case VISUAL: pane.addView(forms.view(), new LinearLayout.LayoutParams(-1, -1)); break;
      case SOURCE:
        EditText xml = new EditText(this);
        xml.setContentDescription(getString(R.string.layout_editor_xml));
        xml.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        xml.setTypeface(android.graphics.Typeface.MONOSPACE);
        xml.setGravity(Gravity.TOP | Gravity.START);
        xml.setText(draft.source);
        xml.setSaveEnabled(false);
        xml.setFilters(new InputFilter[] { (text, start, end, dest, from, to) -> {
          if (dest.length() - (to - from) + (end - start) <= LayoutEditorDraft.MAX_LENGTH)
            return null;
          showSizeLimit();
          return dest.subSequence(from, to);
        } });
        xml.addTextChangedListener(watch(text -> { draft.replaceSource(text); refreshPreview(); }));
        pane.addView(xml, new LinearLayout.LayoutParams(-1, -1));
        break;
      case TRY:
        ScrollView scrolling = new ScrollView(this);
        LinearLayout controls = column();
        scrolling.addView(controls);
        pane.addView(scrolling);
        Button choose = new Button(this);
        choose.setAllCaps(false);
        choose.setText(R.string.layout_editor_try_choose_key);
        choose.setEnabled(draft.preview != null);
        choose.setOnClickListener(v -> preview.chooseTryKey());
        controls.addView(choose);
        TextView hint = new TextView(this);
        hint.setText(R.string.layout_editor_try_hint);
        hint.setPadding(dp(8), dp(8), dp(8), dp(8));
        controls.addView(hint);
        tryResult = new TextView(this);
        tryResult.setTextSize(19);
        tryResult.setPadding(dp(8), dp(8), dp(8), dp(8));
        tryResult.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        controls.addView(tryResult);
        break;
    }
    refreshPreview();
  }

  void refreshPreview()
  {
    save.setEnabled(draft.error == null);
    if (draft.error != null)
      status.setText(getString(draft.preview == null ? R.string.layout_editor_invalid
          : R.string.layout_editor_last_valid, draft.error));
    else
      status.setText(tab == VISUAL ? R.string.layout_editor_select_key : R.string.layout_editor_preview);
    preview.show(draft.preview, tab == TRY, tab == VISUAL && draft.error == null ? forms.row : -1,
        tab == VISUAL && draft.error == null ? forms.key : -1);
  }

  @Override public void selectKey(int row, int column)
  {
    if (draft.error == null)
    {
      switchTab(VISUAL);
      forms.selectKey(row, column);
    }
  }

  @Override public void showResult(KeyValue key)
  {
    if (tryResult == null)
      return;
    if (key == null)
      tryResult.setText(R.string.layout_editor_no_selection);
    else if (key.getKind() == KeyValue.Kind.Char || key.getKind() == KeyValue.Kind.String)
      tryResult.setText(getString(R.string.layout_editor_try_value, preview.valueLabel(key)));
    else
      tryResult.setText(getString(R.string.layout_editor_try_action, key.getKind().name(),
          preview.valueLabel(key)));
  }

  static AlertDialog confirmRemove(Activity host, Runnable remove)
  {
    return new AlertDialog.Builder(host).setMessage(R.string.layout_editor_confirm_remove)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.layout_editor_remove, (d, which) -> remove.run()).show();
  }

  private void finishWith(boolean remove)
  {
    if (!remove && draft.error != null)
      return;
    Intent result = new Intent().putExtra(SLOT, getIntent().getIntExtra(SLOT, -1)).putExtra(REMOVE, remove);
    if (!remove)
      result.putExtra(XML, draft.validSource);
    setResult(RESULT_OK, result);
    finish();
  }

  @Override public void onBackPressed()
  {
    if (draft == null || original.equals(draft.source))
    {
      finish();
      return;
    }
    if (discardOpen)
      return;
    discardOpen = true;
    new AlertDialog.Builder(this).setMessage(R.string.layout_editor_confirm_discard)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.layout_editor_discard, (d, which) -> finish())
        .setOnDismissListener(d -> discardOpen = false).show();
  }

  @Override public Object onRetainNonConfigurationInstance() { return draft; }

  @Override protected void onSaveInstanceState(Bundle out)
  {
    super.onSaveInstanceState(out);
    if (draft == null)
      return;
    // Edits are bounded before acceptance; both strings together fit in saved state.
    out.putString("draft", draft.source);
    if (draft.error != null)
      out.putString("valid", draft.validSource);
    out.putInt("tab", tab);
    out.putBoolean("discard", discardOpen);
    forms.saveState(out);
  }

  @Override protected void onStop()
  {
    if (preview != null)
      preview.cancelGestures();
    super.onStop();
  }

  LinearLayout column()
  {
    LinearLayout view = new LinearLayout(this);
    view.setOrientation(LinearLayout.VERTICAL);
    return view;
  }

  int dp(int dp) { return Math.round(dp * getResources().getDisplayMetrics().density); }

  void showSizeLimit()
  {
    Toast.makeText(this, getString(R.string.layout_editor_edit_too_large, LayoutEditorDraft.MAX_LENGTH),
        Toast.LENGTH_LONG).show();
  }

  Button action(LinearLayout parent, int label, Runnable onClick)
  {
    Button button = new Button(this);
    button.setAllCaps(false);
    button.setText(label);
    parent.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
    button.setOnClickListener(v -> onClick.run());
    return button;
  }

  interface TextChanged { void set(String value); }
  static TextWatcher watch(TextChanged change)
  {
    return new TextWatcher() {
      public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
      public void onTextChanged(CharSequence value, int start, int before, int count) {}
      public void afterTextChanged(Editable value) { change.set(value.toString()); }
    };
  }
}
