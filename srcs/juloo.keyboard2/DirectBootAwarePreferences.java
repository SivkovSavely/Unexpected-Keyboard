package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build.VERSION;
import android.preference.PreferenceManager;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class DirectBootAwarePreferences
{
  static final String CURRENT_LAYOUT_PORTRAIT = "current_layout_portrait";
  static final String CURRENT_LAYOUT_LANDSCAPE = "current_layout_landscape";

  /* On API >= 24, preferences are read from the device protected storage. This
   * storage is less protected than the default, no personnal or sensitive
   * information is stored there (only the keyboard settings). This storage is
   * accessible during boot and allow the keyboard to read its settings and
   * allow typing the storage password. */
  public static SharedPreferences get_shared_preferences(Context context)
  {
    if (VERSION.SDK_INT < 24)
      return PreferenceManager.getDefaultSharedPreferences(context);
    SharedPreferences prefs = get_protected_prefs(context);
    check_need_migration(context, prefs);
    return prefs;
  }

  /* Copy shared preferences to device protected storage. Not using
   * [Context.moveSharedPreferencesFrom] because the settings activity still
   * use [PreferenceActivity], which can't work on a non-default shared
   * preference file. */
  public static void copy_preferences_to_protected_storage(Context context,
      SharedPreferences src)
  {
    if (VERSION.SDK_INT >= 24)
      copy_shared_preferences(src, get_protected_prefs(context), false);
  }

  /** Persist the order and the remapped current slots together in the IME store. */
  public static void save_reordered_layouts(SharedPreferences settings,
      SharedPreferences ime, String layouts, List<Integer> old_slots)
  {
    SharedPreferences.Editor e = ime.edit().putString("layouts", layouts);
    for (String key : new String[] { CURRENT_LAYOUT_PORTRAIT, CURRENT_LAYOUT_LANDSCAPE })
    {
      int old_slot = ime.getInt(key, 0);
      // As after removal, an invalid index effectively selects the first layout.
      if (old_slot < 0 || old_slot >= old_slots.size())
        old_slot = 0;
      e.putInt(key, old_slots.indexOf(old_slot));
    }
    e.apply();
    if (settings != ime)
      settings.edit().putString("layouts", layouts).apply();
  }

  /** Load the default preferences. */
  static SharedPreferences get_protected_prefs(Context context)
  {
    String pref_name =
      PreferenceManager.getDefaultSharedPreferencesName(context);
    return get_protected_prefs(context, pref_name);
  }

  /** Load the specified preferences. */
  public static SharedPreferences get_protected_prefs(Context context,
      String pref_name)
  {
    if (VERSION.SDK_INT >= 24)
      context = context.createDeviceProtectedStorageContext();
    return context.getSharedPreferences(pref_name, Context.MODE_PRIVATE);
  }

  static void check_need_migration(Context app_context,
      SharedPreferences protected_prefs)
  {
    if (!protected_prefs.getBoolean("need_migration", true))
      return;
    SharedPreferences prefs;
    try
    {
      prefs = PreferenceManager.getDefaultSharedPreferences(app_context);
    }
    catch (Exception e)
    {
      // Device is locked, migrate later.
      return;
    }
    prefs.edit().putBoolean("need_migration", false).apply();
    copy_shared_preferences(prefs, protected_prefs, true);
  }

  static void copy_shared_preferences(SharedPreferences src, SharedPreferences dst,
      boolean migrating)
  {
    SharedPreferences.Editor e = dst.edit();
    Map<String, ?> entries = src.getAll();
    for (String k : entries.keySet())
    {
      // These indices belong to the IME, not the settings activity's copy.
      if ((k.equals(CURRENT_LAYOUT_PORTRAIT) || k.equals(CURRENT_LAYOUT_LANDSCAPE))
          && (!migrating || dst.contains(k)))
        continue;
      Object v = entries.get(k);
      if (v instanceof Boolean)
        e.putBoolean(k, (Boolean)v);
      else if (v instanceof Float)
        e.putFloat(k, (Float)v);
      else if (v instanceof Integer)
        e.putInt(k, (Integer)v);
      else if (v instanceof Long)
        e.putLong(k, (Long)v);
      else if (v instanceof String)
        e.putString(k, (String)v);
      else if (v instanceof Set)
        e.putStringSet(k, (Set<String>)v);
    }
    e.apply();
  }
}
