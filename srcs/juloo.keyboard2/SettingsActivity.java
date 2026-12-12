package juloo.keyboard2;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceActivity;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Xml;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.Toast;
import java.io.IOException;
import juloo.keyboard2.prefs.LayoutsPreference;

public class SettingsActivity extends PreferenceActivity
{
  private static final String RECOVERY_TOKEN = "layoutRecoveryToken";
  private static final String RECOVERY_SLOT = "layoutRecoverySlot";
  private static final String RECOVERY_REMOVE = "layoutRecoveryCanRemove";
  private AlertDialog recoveryDialog, recoveryRemoveDialog;
  private EditText recoveryInput;
  private String recoveryToken;
  private int recoverySlot;
  private boolean recoveryCanRemove;

  @Override
  public void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    // The preferences can't be read when in direct-boot mode. Avoid crashing
    // and don't allow changing the settings.
    // Run the config migration on this prefs as it might be different from the
    // one used by the keyboard, which have been migrated.
    try
    {
      SharedPreferences settings = getPreferenceManager().getSharedPreferences();
      Config.migrate(settings);
      // The former in-keyboard checkbox wrote only to the IME store.
      String key = "clipboard_history_enabled";
      if (Build.VERSION.SDK_INT >= 24 && !settings.contains(key))
        settings.edit().putBoolean(key, DirectBootAwarePreferences.get_protected_prefs(this)
            .getBoolean(key, true)).apply();
    }
    catch (Exception _e) { fallbackEncrypted(); return; }
    addPreferencesFromResource(R.xml.settings);
    if (Build.VERSION.SDK_INT >= 24)
      findPreference("clipboard_history_enabled").setOnPreferenceChangeListener((pref, value) -> {
        // Do not wait for onStop: disabling history must clear it immediately.
        DirectBootAwarePreferences.get_protected_prefs(this).edit()
          .putBoolean(pref.getKey(), (Boolean)value).apply();
        return true;
      });

    boolean foldableDevice = FoldStateTracker.isFoldableDevice(this);
    findPreference("margin_bottom_portrait_unfolded").setEnabled(foldableDevice);
    findPreference("margin_bottom_landscape_unfolded").setEnabled(foldableDevice);
    findPreference("horizontal_margin_portrait_unfolded").setEnabled(foldableDevice);
    findPreference("horizontal_margin_landscape_unfolded").setEnabled(foldableDevice);
    findPreference("keyboard_height_unfolded").setEnabled(foldableDevice);
    findPreference("keyboard_height_landscape_unfolded").setEnabled(foldableDevice);
    if (savedInstanceState != null)
      restoreLayoutRecovery(savedInstanceState);
  }

  public void openLayoutEditor(int slot, String xml, String builtIn, boolean remove)
  {
    if (xml != null && xml.length() > LayoutEditorDraft.MAX_LENGTH)
      showLayoutRecovery(slot, xml, remove);
    else
      LayoutEditorActivity.open(this, slot, xml, builtIn, remove);
  }

  private void showLayoutRecovery(int slot, String source, boolean remove)
  {
    recoverySlot = slot;
    recoveryCanRemove = remove;
    EditText input = new EditText(this) {
      @Override public boolean onTextContextMenuItem(int id)
      {
        if ((id == android.R.id.copy || id == android.R.id.cut || id == android.R.id.shareText)
            && Math.abs(getSelectionEnd() - getSelectionStart()) > LayoutEditorDraft.MAX_LENGTH)
        {
          Toast.makeText(getContext(), R.string.layout_editor_selection_too_large, Toast.LENGTH_SHORT).show();
          return true;
        }
        return super.onTextContextMenuItem(id);
      }
    };
    recoveryInput = input;
    input.setContentDescription(getString(R.string.layout_editor_xml));
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
    if (Build.VERSION.SDK_INT >= 26)
      input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    input.setTypeface(android.graphics.Typeface.MONOSPACE);
    input.setGravity(Gravity.TOP | Gravity.START);
    input.setMaxLines(8);
    input.setSaveEnabled(false);
    input.setText(source);
    input.setFilters(new InputFilter[] { (text, start, end, dest, from, to) ->
        LayoutEditorDraft.allowsSourceEdit(dest.length(), dest.length() - (to - from) + (end - start))
          ? null : dest.subSequence(from, to) });

    AlertDialog.Builder builder = new AlertDialog.Builder(this)
        .setTitle(R.string.layout_editor_title)
        .setMessage(getString(R.string.layout_editor_recover_source, LayoutEditorDraft.MAX_LENGTH))
        .setView(input)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.layout_editor_save, null);
    if (remove)
      builder.setNeutralButton(R.string.layout_editor_remove, null);
    AlertDialog dialog = recoveryDialog = builder.show();
    dialog.setOnDismissListener(d -> {
      discardLayoutRecovery();
      recoveryDialog = null;
      recoveryInput = null;
    });
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
      LayoutEditorDraft draft = new LayoutEditorDraft(Xml::newPullParser, input.getText().toString(), null);
      if (draft.error != null)
        input.setError(draft.error);
      else
      {
        applyLayoutRecovery(slot, draft.validSource, false);
        dialog.dismiss();
      }
    });
    if (remove)
      dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
          recoveryRemoveDialog = LayoutEditorActivity.confirmRemove(this, () -> {
            applyLayoutRecovery(slot, null, true);
            dialog.dismiss();
          }));
  }

  private void applyLayoutRecovery(int slot, String source, boolean remove)
  {
    LayoutsPreference layouts = (LayoutsPreference)findPreference("layouts");
    if (layouts != null)
      layouts.apply_editor_result(slot, source, remove);
  }

  private void restoreLayoutRecovery(Bundle state)
  {
    recoveryToken = state.getString(RECOVERY_TOKEN);
    if (recoveryToken == null)
      return;
    try
    {
      String source = LayoutRecoveryDraft.load(getCacheDir(), recoveryToken);
      showLayoutRecovery(state.getInt(RECOVERY_SLOT), source, state.getBoolean(RECOVERY_REMOVE));
    }
    catch (IOException e)
    {
      discardLayoutRecovery();
      Logs.exn("Restoring layout recovery draft", e);
      Toast.makeText(this, R.string.layout_editor_open_failed, Toast.LENGTH_LONG).show();
    }
  }

  @Override protected void onSaveInstanceState(Bundle out)
  {
    super.onSaveInstanceState(out);
    if (recoveryDialog == null || !recoveryDialog.isShowing())
      return;
    // Never place legacy source text in a Bundle or an Intent.
    try
    {
      String token = LayoutRecoveryDraft.save(getCacheDir(), recoveryInput.getText().toString());
      discardLayoutRecovery();
      recoveryToken = token;
    }
    catch (IOException e) { Logs.exn("Saving layout recovery draft", e); }
    if (recoveryToken != null)
    {
      out.putString(RECOVERY_TOKEN, recoveryToken);
      out.putInt(RECOVERY_SLOT, recoverySlot);
      out.putBoolean(RECOVERY_REMOVE, recoveryCanRemove);
    }
  }

  private void discardLayoutRecovery()
  {
    if (recoveryToken != null)
    {
      LayoutRecoveryDraft.discard(getCacheDir(), recoveryToken);
      recoveryToken = null;
    }
  }

  @Override protected void onDestroy()
  {
    if (recoveryRemoveDialog != null)
      recoveryRemoveDialog.dismiss();
    if (recoveryDialog != null)
    {
      if (isFinishing() || !recoveryDialog.isShowing())
        discardLayoutRecovery();
      // Window teardown during recreation is not a user dismissal.
      recoveryDialog.setOnDismissListener(null);
      recoveryDialog.dismiss();
    }
    super.onDestroy();
  }

  void fallbackEncrypted()
  {
    // Can't communicate with the user here.
    finish();
  }

  @Override protected void onActivityResult(int request, int result, Intent data)
  {
    super.onActivityResult(request, result, data);
    if (request == LayoutEditorActivity.REQUEST && result == RESULT_OK && data != null)
    {
      LayoutsPreference layouts = (LayoutsPreference)findPreference("layouts");
      if (layouts != null)
        layouts.apply_editor_result(data);
    }
  }

  protected void onStop()
  {
    DirectBootAwarePreferences
      .copy_preferences_to_protected_storage(this,
          getPreferenceManager().getSharedPreferences());
    super.onStop();
  }
}
