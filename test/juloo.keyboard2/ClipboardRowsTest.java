package juloo.keyboard2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.text.TextUtils;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class ClipboardRowsTest
{
  private static final String CLIP = "one\ntwo\nthree\nfour\n  five  ";
  private final List<String> pasted = new ArrayList<>();
  private ActivityController<Activity> host;
  private LinearLayout pane;
  private ClipboardHistoryService service;
  private ClipboardHistoryView recent;
  private ClipboardPinView pinned;

  @Before public void attachLists()
  {
    host = Robolectric.buildActivity(Activity.class).setup();
    Context ctx = new ContextThemeWrapper(host.get(), R.style.Light);
    SharedPreferences prefs = ctx.getSharedPreferences("clipboard_rows", 0);
    Config.initGlobalConfig(prefs, ctx.getResources(), false, null);
    ClipboardHistoryService._service = null;
    ClipboardHistoryService.on_startup(ctx, pasted::add);
    service = ClipboardHistoryService.get_service(ctx);
    pane = new LinearLayout(ctx);
    recent = new ClipboardHistoryView(ctx, null);
    pinned = new ClipboardPinView(ctx, null);
    pinned.setId(R.id.clipboard_pin_view);
    pane.addView(recent);
    pane.addView(pinned);
    host.get().setContentView(pane);
  }

  @After public void destroyHost()
  {
    host.pause().stop().destroy();
  }

  private TextView preview(View row, int textId, int actionId)
  {
    TextView text = row.findViewById(textId);
    assertEquals(3, text.getMaxLines());
    assertEquals(TextUtils.TruncateAt.END, text.getEllipsize());
    View action = row.findViewById(actionId);
    assertEquals(actionId == R.id.clipboard_entry_addpin ? 2 : 1,
        ((ViewGroup)action.getParent()).getChildCount());
    return text;
  }

  @Test public void recentPreviewAndPinUseDisplayedClipAfterInsertion()
  {
    service.add_clip(CLIP);
    View row = recent.getAdapter().getView(0, null, recent);
    TextView text = preview(row, R.id.clipboard_entry_text, R.id.clipboard_entry_addpin);
    service.add_clip("newer");
    assertTrue(text.performClick());
    row.findViewById(R.id.clipboard_entry_addpin).performClick();
    assertEquals(Arrays.asList(CLIP), pasted);
    assertEquals(CLIP, pinned.getItemAtPosition(0));
    assertEquals(Arrays.asList("newer"), service.clear_expired_and_get_history());
  }

  @Test public void pinnedPreviewPastesFullClipAndRebindsOnReuse()
  {
    pinned.add_entry(CLIP);
    View row = pinned.getAdapter().getView(0, null, pinned);
    TextView text = preview(row, R.id.clipboard_pin_text, R.id.clipboard_pin_remove);
    pinned.add_entry("newer");
    assertTrue(text.performClick());
    row = pinned.getAdapter().getView(0, row, pinned);
    row.findViewById(R.id.clipboard_pin_text).performClick();
    assertEquals(Arrays.asList(CLIP, "newer"), pasted);
  }

  @Test public void recentDeletionRequiresConfirmationAndTargetsOnlyTheSelectedCopy()
  {
    pinned.add_entry(CLIP);
    service.add_clip(CLIP);
    View row = recent.getAdapter().getView(0, null, recent);
    pane.addView(row);
    View delete = row.findViewById(R.id.clipboard_pin_remove);
    assertNotNull(delete);
    delete.performClick();
    ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
    shadowOf(Looper.getMainLooper()).idle();
    assertEquals(1, recent.getCount());
    delete.performClick();
    AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
    service.add_clip("middle");
    service.add_clip(CLIP);
    assertEquals(3, recent.getCount());
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
    shadowOf(Looper.getMainLooper()).idle();
    assertEquals(Arrays.asList(CLIP, "middle"), service.clear_expired_and_get_history());
    assertEquals(CLIP, pinned.getItemAtPosition(0));
    assertTrue(pasted.isEmpty());
  }

  @Test public void confirmationDeletesOriginalPinAfterInsertion()
  {
    pinned.add_entry(CLIP);
    View row = pinned.getAdapter().getView(0, null, pinned);
    pane.addView(row);
    row.findViewById(R.id.clipboard_pin_remove).performClick();
    AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
    assertEquals(1, pinned.getCount());
    pinned.add_entry("newer");
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
    shadowOf(Looper.getMainLooper()).idle();
    assertEquals(1, pinned.getCount());
    assertEquals("newer", pinned.getItemAtPosition(0));
    assertTrue(pasted.isEmpty());
  }

  @Test public void reattachRefreshesMissedChangesAndResumesUpdates()
  {
    service.add_clip("before");
    pane.removeView(recent);
    service.add_clip("away");
    assertEquals(0, recent.getCount());
    pane.addView(recent);
    assertEquals("away", recent.getItemAtPosition(0));
    service.add_clip("after");
    assertEquals("after", recent.getItemAtPosition(0));
  }

  private void configure(boolean enabled, String limit)
  {
    host.get().getSharedPreferences("clipboard_rows", 0).edit()
      .putBoolean("clipboard_history_enabled", enabled)
      .putString("clipboard_history_duration", limit).commit();
    Config.globalConfig().refresh(host.get().getResources(), false, null);
    ClipboardHistoryService.refresh_config();
  }

  @Test public void settingsKeepExistingImeOptOut()
  {
    SharedPreferences ime = DirectBootAwarePreferences.get_protected_prefs(host.get());
    ime.edit().putBoolean("clipboard_history_enabled", false).commit();
    ActivityController<SettingsActivity> settings = Robolectric.buildActivity(SettingsActivity.class).setup();
    android.preference.CheckBoxPreference toggle = (android.preference.CheckBoxPreference)
      settings.get().findPreference("clipboard_history_enabled");
    assertFalse(toggle.isChecked());
    assertTrue(toggle.getOnPreferenceChangeListener().onPreferenceChange(toggle, true));
    assertTrue(ime.getBoolean("clipboard_history_enabled", false));
    assertTrue(toggle.getOnPreferenceChangeListener().onPreferenceChange(toggle, false));
    assertFalse(ime.getBoolean("clipboard_history_enabled", true));
    settings.pause().stop().destroy();
    assertFalse(ime.getBoolean("clipboard_history_enabled", true));
  }

  @Test public void durationExpiresWhileVisibleWithoutSixItemLimit()
  {
    for (int i = 0; i < 9; i++) service.add_clip("clip" + i);
    assertEquals(9, recent.getCount());
    shadowOf(Looper.getMainLooper()).idleFor(5, java.util.concurrent.TimeUnit.MINUTES);
    assertEquals(0, recent.getCount());
  }

  @Test public void countLimitAndDisableNeverAffectPins()
  {
    pinned.add_entry(CLIP);
    configure(true, "-10");
    for (int i = 0; i < 12; i++) service.add_clip("clip" + i);
    shadowOf(Looper.getMainLooper()).idleFor(1, java.util.concurrent.TimeUnit.HOURS);
    assertEquals(10, recent.getCount());
    configure(true, "-5");
    assertEquals(5, recent.getCount());
    assertEquals("clip7", recent.getItemAtPosition(4));
    configure(false, "-5");
    service.add_clip("disabled");
    assertEquals(0, recent.getCount());
    configure(true, "5");
    service.add_clip("enabled");
    assertEquals(Arrays.asList("enabled"), service.clear_expired_and_get_history());
    assertEquals(CLIP, new ClipboardPinView(host.get(), null).getItemAtPosition(0));
  }
}
